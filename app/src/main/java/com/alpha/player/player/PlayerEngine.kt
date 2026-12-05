package com.alpha.player.player

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.AdaptiveTrackSelection
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.PlayerView
import com.alpha.player.R
import com.alpha.player.core.Redact
import com.alpha.player.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

sealed class EngineState {
    data object Idle : EngineState()
    data object Loading : EngineState()
    data object Playing : EngineState()
    data object Paused : EngineState()
    data object Buffering : EngineState()
    data class Reconnecting(val attempt: Int, val delayMs: Long) : EngineState()
    data object WaitingNetwork : EngineState()
    data object Ended : EngineState()
    data class Failed(val kind: ErrorKind, val message: String) : EngineState()
}

/** Applique les contraintes du banc d'essai réseau (débit plafonné, latence, coupure). */
private class ThrottlingDataSource(private val upstream: DataSource, private val sim: NetworkSimulation) : DataSource {
    private fun checkOutage() {
        if (sim.inOutage(SystemClock.elapsedRealtime())) throw IOException("Simulated network outage")
    }

    override fun open(dataSpec: DataSpec): Long {
        checkOutage()
        val latency = sim.extraLatencyMs
        if (latency > 0) Thread.sleep(latency.toLong())
        return upstream.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        checkOutage()
        if (sim.maxKbps <= 0) return upstream.read(buffer, offset, length)
        val n = upstream.read(buffer, offset, minOf(length, 16 * 1024))
        if (n > 0) {
            val wait = sim.reserve(n, SystemClock.elapsedRealtime())
            if (wait > 0) Thread.sleep(minOf(wait, 2_000L))
        }
        return n
    }

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)
    override fun getUri(): Uri? = upstream.uri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
    override fun close() = upstream.close()
}

/**
 * SMART ADAPTIVE ENGINE.
 *
 * Une seule instance d'ExoPlayer, réutilisée d'une chaîne à l'autre (zapping rapide) et
 * reconstruite uniquement quand le profil ou le niveau de tampon change. Toute la logique
 * de décision est déléguée aux classes pures ([BufferPolicy], [RecoveryPlanner],
 * [ReconnectController], [AutoTuner]) ; cette classe les branche sur Media3.
 *
 * À utiliser exclusivement depuis le thread principal.
 */
class PlayerEngine(
    private val ctx: Context,
    private val settings: Settings,
    private val hub: PlaybackStatsHub,
    private val sim: NetworkSimulation,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val memoryClass = (ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).memoryClass
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    var player: ExoPlayer? = null
        private set
    private var selector: DefaultTrackSelector? = null
    private var builtLevel: BufferLevel? = null
    private var builtProfile: PlaybackProfile? = null
    private var view: PlayerView? = null

    private var request: PlayRequest? = null
    private var candidate = 0
    private var metrics: SessionMetrics? = null
    private var lastPosition = 0L
    private var lastTick = 0L
    private var bufferingSince: Long? = null
    private var healthySince: Long? = null
    private var consecutiveKind: ErrorKind? = null
    private var consecutive = 0
    private var networkAvailable = cm.activeNetwork != null
    private var memoryPressure = false
    private var ticking = false
    private var weakWifiPrecaution = false
    private var lastVideoHeight = 0

    /** Vrai quand l'adresse en cours de lecture est en HTTPS (lu par les sources de données). */
    @Volatile
    private var secureSource = false
    private val guard = LoopGuard()
    private val pilot get() = settings.autoPilot

    private fun log(type: InterventionType, arg1: String = "", arg2: String = "") {
        hub.intervene(Intervention(System.currentTimeMillis(), type, arg1, arg2))
    }

    /** Signal Wi-Fi courant en dBm, ou null (Ethernet, permission absente, valeur invalide). */
    private fun wifiRssi(): Int? = try {
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        if (caps?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) != true) {
            null
        } else {
            val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
            @Suppress("DEPRECATION")
            wm.connectionInfo?.rssi?.takeIf { it in -126..0 }
        }
    } catch (_: Throwable) {
        null
    }

    private val _state = MutableStateFlow<EngineState>(EngineState.Idle)
    val state: StateFlow<EngineState> = _state

    val currentRequest: PlayRequest? get() = request

    private fun now() = SystemClock.elapsedRealtime()

    private val scheduler = object : Scheduler {
        override fun schedule(delayMs: Long, action: () -> Unit): Cancellable {
            val r = Runnable(action)
            handler.postDelayed(r, delayMs)
            return Cancellable { handler.removeCallbacks(r) }
        }
    }

    private val reconnect = ReconnectController(scheduler, ReconnectPolicy()) { doReconnect() }

    private val netCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handler.post {
                networkAvailable = true
                if (reconnect.state == ReconnectController.State.WAITING_NETWORK) {
                    log(InterventionType.NETWORK_BACK)
                    reconnect.onNetworkAvailable()
                    _state.value = EngineState.Reconnecting(reconnect.attempt, reconnect.policy.networkBackDelayMs)
                }
            }
        }

        override fun onLost(network: Network) {
            handler.post {
                networkAvailable = cm.activeNetwork != null
                if (!networkAvailable) {
                    reconnect.onNetworkLost()
                    if (reconnect.state == ReconnectController.State.WAITING_NETWORK) _state.value = EngineState.WaitingNetwork
                }
            }
        }
    }

    init {
        runCatching { cm.registerDefaultNetworkCallback(netCallback) }
    }

    // --- API publique ----------------------------------------------------------------------

    fun attach(playerView: PlayerView) {
        view = playerView
        playerView.player = player
    }

    fun play(req: PlayRequest) {
        finishSession()
        reconnect.cancel()
        reconnect.policy = ReconnectPolicy(baseDelayMs = settings.retryDelaySec.coerceIn(1, 30) * 1000L)
        request = req
        candidate = 0
        consecutive = 0
        consecutiveKind = null
        healthySince = null
        lastPosition = req.startPositionMs
        lastVideoHeight = 0
        guard.reset()
        val profile = settings.profile
        // AUTO PILOT anticipe : avec un signal Wi-Fi faible mesuré au lancement, on part
        // d'emblée avec un tampon renforcé au lieu d'attendre les premières coupures.
        val rssi = if (pilot && profile == PlaybackProfile.AUTO && settings.bufferLevel == null) wifiRssi() else null
        weakWifiPrecaution = rssi != null && rssi <= WEAK_RSSI_DBM
        if (weakWifiPrecaution && hub.tuner.boost == 0) log(InterventionType.WEAK_WIFI_PRECAUTION, rssi.toString())
        val level = currentLevel(profile)
        metrics = SessionMetrics(req.title, req.isLive, profile, sim.label(), now()).also { it.bufferLevel = level }
        ensurePlayer(profile, level)
        _state.value = EngineState.Loading
        prepare(req.startPositionMs)
        startTicker()
    }

    fun togglePlayPause() {
        val p = player ?: return
        if (_state.value is EngineState.Failed) {
            retryNow()
            return
        }
        p.playWhenReady = !p.playWhenReady
    }

    fun setPlaying(playing: Boolean) {
        player?.playWhenReady = playing
    }

    fun seekTo(positionMs: Long) {
        val p = player ?: return
        if (request?.isLive != false || !p.isCurrentMediaItemSeekable) return
        p.seekTo(positionMs.coerceAtLeast(0))
    }

    val canSeek: Boolean get() = request?.isLive == false && player?.isCurrentMediaItemSeekable == true

    fun seekBy(deltaMs: Long) {
        val p = player ?: return
        if (request?.isLive != false || !p.isCurrentMediaItemSeekable) return
        val duration = p.duration
        var target = p.currentPosition + deltaMs
        if (duration != C.TIME_UNSET) target = target.coerceAtMost(duration - 1_000)
        p.seekTo(target.coerceAtLeast(0))
    }

    /** Relance manuelle (touche OK sur un écran d'erreur). */
    fun retryNow() {
        if (request == null) return
        reconnect.cancel()
        consecutive = 0
        guard.reset()
        scheduleReconnect("MANUAL", immediate = true)
    }

    /** Position et durée courantes, pour l'historique et la reprise. */
    fun position(): Pair<Long, Long> {
        val p = player ?: return lastPosition to 0L
        val d = p.duration
        return p.currentPosition to (if (d == C.TIME_UNSET) 0L else d)
    }

    /** Mémoire critique : on libère le tampon et on plafonne le niveau pour la suite. */
    fun onMemoryCritical() {
        if (!memoryPressure) log(InterventionType.MEMORY_PRESSURE)
        memoryPressure = true
    }

    /** Arrêt complet : libère décodeurs, surface et tampon. Appelé quand l'écran lecteur disparaît. */
    fun stop() {
        finishSession()
        reconnect.cancel()
        stopTicker()
        releasePlayer()
        request = null
        _state.value = EngineState.Idle
    }

    fun release() {
        stop()
        runCatching { cm.unregisterNetworkCallback(netCallback) }
        view = null
    }

    // --- Construction du lecteur -----------------------------------------------------------

    private fun currentLevel(profile: PlaybackProfile): BufferLevel {
        var level = BufferPolicy.effectiveLevel(profile, settings.bufferLevel, if (pilot) hub.tuner.boost else 0)
        if (weakWifiPrecaution && pilot && level.ordinal < BufferLevel.LARGE.ordinal) level = BufferLevel.LARGE
        return if (memoryPressure && level.ordinal > BufferLevel.NORMAL.ordinal) BufferLevel.NORMAL else level
    }

    private fun ensurePlayer(profile: PlaybackProfile, level: BufferLevel) {
        if (player != null && builtLevel == level && builtProfile == profile) {
            applyTrackPreferences(profile)
            return
        }
        releasePlayer()

        val bp = BufferPolicy.params(level, memoryClass)
        val timeouts = BufferPolicy.timeouts(profile)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(bp.minMs, bp.maxMs, bp.playMs, bp.rebufferMs)
            .setTargetBufferBytes(bp.targetBytes)
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(0, false)
            .build()

        // STABILITÉ : n'utilise que 55 % du débit mesuré et monte en qualité plus prudemment.
        val adaptive = if (profile == PlaybackProfile.STABILITY) {
            AdaptiveTrackSelection.Factory(15_000, 20_000, 25_000, 0.55f)
        } else {
            AdaptiveTrackSelection.Factory()
        }
        val trackSelector = DefaultTrackSelector(ctx, adaptive)
        selector = trackSelector

        val bandwidthMeter = DefaultBandwidthMeter.Builder(ctx)
            .setInitialBitrateEstimate(BufferPolicy.initialBitrate(profile, hub.lastBitrateEstimate))
            .build()

        // Vidéo : décodage matériel, repli automatique sur un autre décodeur du boîtier.
        // Audio : décodeurs du boîtier d'abord, décodeur logiciel FFmpeg quand le boîtier n'en a pas
        // (AC-3, E-AC-3, DTS, MP2…) — ou en premier si l'utilisateur le demande.
        val passthrough = settings.audioPassthrough
        val renderers = object : DefaultRenderersFactory(ctx) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink? {
                val sink = super.buildAudioSink(context, enableFloatOutput, enableAudioTrackPlaybackParams) ?: return null
                return if (passthrough) sink else PcmOnlyAudioSink(sink)
            }
        }
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(
                if (settings.audioSoftwareFirst) {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
                } else {
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                },
            )

        // Un flux demandé en HTTPS ne doit jamais être redirigé vers du HTTP en clair : pour lui,
        // les redirections changeant de protocole sont refusées. Un flux HTTP peut, lui, monter en HTTPS.
        fun httpFactory(crossProtocol: Boolean) = DefaultDataSource.Factory(
            ctx,
            DefaultHttpDataSource.Factory()
                .setUserAgent(USER_AGENT)
                .setAllowCrossProtocolRedirects(crossProtocol)
                .setConnectTimeoutMs(timeouts.connectMs)
                .setReadTimeoutMs(timeouts.readMs),
        )
        val open = httpFactory(true)
        val strict = httpFactory(false)
        val dataSources = DataSource.Factory {
            ThrottlingDataSource((if (secureSource) strict else open).createDataSource(), sim)
        }

        // MPEG-TS IPTV : démarrage sur image non-IDR et détection des unités d'accès,
        // pour un zapping plus rapide sur les flux mal segmentés.
        val extractors = DefaultExtractorsFactory()
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
            )
            .setConstantBitrateSeekingEnabled(true)

        // Peu de réessais internes : c'est le ReconnectController qui orchestre la reprise.
        val sources = DefaultMediaSourceFactory(dataSources, extractors)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(2))

        val p = ExoPlayer.Builder(ctx, renderers)
            .setMediaSourceFactory(sources)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setBandwidthMeter(bandwidthMeter)
            .build()
        p.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        p.addListener(playerListener)
        p.addAnalyticsListener(analyticsListener)
        player = p
        builtLevel = level
        builtProfile = profile
        applyTrackPreferences(profile)
        view?.player = p
    }

    private fun applyTrackPreferences(profile: PlaybackProfile) {
        val s = selector ?: return
        val b = s.buildUponParameters()
            .setForceHighestSupportedBitrate(profile == PlaybackProfile.QUALITY)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !settings.subtitlesEnabled)
            .setPreferredAudioLanguage(settings.audioLanguage.ifEmpty { null })
            .setPreferredTextLanguage(settings.subtitleLanguage.ifEmpty { null })
            .clearOverrides()
        s.setParameters(b)
    }

    private fun releasePlayer() {
        val p = player ?: return
        view?.player = null
        p.removeListener(playerListener)
        p.removeAnalyticsListener(analyticsListener)
        p.release()
        player = null
        selector = null
        builtLevel = null
        builtProfile = null
    }

    private fun prepare(positionMs: Long) {
        val r = request ?: return
        val p = player ?: return
        val c = r.candidates[candidate.coerceAtMost(r.candidates.size - 1)]
        secureSource = c.url.startsWith("https://", ignoreCase = true)
        val item = MediaItem.Builder().setUri(c.url).apply { if (c.mime != null) setMimeType(c.mime) }.build()
        if (c.mime == SOURCE_HLS || c.url.substringBefore('?').endsWith(".m3u8", true)) metrics?.streamType = "HLS"
        bufferingSince = now()
        if (!r.isLive && positionMs > 0) p.setMediaItem(item, positionMs) else p.setMediaItem(item)
        p.prepare()
        p.playWhenReady = true
    }

    // --- Écoute du lecteur -----------------------------------------------------------------

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val m = metrics ?: return
            val r = request ?: return
            val t = now()
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    if (bufferingSince == null) bufferingSince = t
                    healthySince = null
                    noteInterruption(t, player?.totalBufferedDuration ?: 0L)
                    _state.value = if (m.hasFirstFrame) EngineState.Buffering else EngineState.Loading
                }
                Player.STATE_READY -> {
                    bufferingSince = null
                    m.onBufferingEnd(t)
                    healthySince = t
                    _state.value = if (player?.playWhenReady == true) EngineState.Playing else EngineState.Paused
                }
                Player.STATE_ENDED -> {
                    m.onBufferingEnd(t)
                    // Un direct qui « se termine » est une coupure côté serveur.
                    if (r.isLive && settings.autoReconnect) scheduleReconnect("END") else _state.value = EngineState.Ended
                }
                else -> Unit
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (player?.playbackState == Player.STATE_READY) {
                _state.value = if (playWhenReady) EngineState.Playing else EngineState.Paused
            }
        }

        override fun onPlayerError(error: PlaybackException) = handleError(error)

        override fun onRenderedFirstFrame() {
            val m = metrics ?: return
            if (!m.hasFirstFrame) {
                m.onFirstFrame(now())
                m.startupMs?.let { hub.recordZap(it) }
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0) {
                metrics?.width = videoSize.width
                metrics?.height = videoSize.height
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            metrics?.variantCount = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.sumOf { it.length }
        }
    }

    private val analyticsListener = object : AnalyticsListener {
        override fun onBandwidthEstimate(eventTime: AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
            metrics?.bitrateEstimate = bitrateEstimate
        }

        override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            metrics?.let { it.droppedFrames += droppedFrames }
        }

        override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
            metrics?.videoDecoder = decoderName
        }

        override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
            metrics?.audioDecoder = decoderName
        }

        override fun onVideoInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
            val m = metrics ?: return
            m.videoCodec = format.sampleMimeType
            if (format.frameRate > 0) m.frameRate = format.frameRate
            if (format.bitrate > 0) m.videoBitrate = format.bitrate
            // Changement de variante décidé par la sélection adaptative (flux multi-qualités uniquement).
            if (m.variantCount > 1 && format.height > 0 && lastVideoHeight > 0 && format.height != lastVideoHeight) {
                log(InterventionType.QUALITY_CHANGED, "${format.height}p")
            }
            if (format.height > 0) lastVideoHeight = format.height
            if (m.streamType == null) m.streamType = containerLabel(format.containerMimeType)
        }

        override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
            val m = metrics ?: return
            m.audioCodec = format.sampleMimeType
            if (m.streamType == null) m.streamType = containerLabel(format.containerMimeType)
        }
    }

    private fun containerLabel(mime: String?): String? = when (mime) {
        null -> null
        "video/mp2t" -> "MPEG-TS"
        "video/mp4", "audio/mp4" -> "MP4"
        "video/x-matroska", "video/webm" -> "Matroska/WebM"
        SOURCE_HLS, "application/vnd.apple.mpegurl" -> "HLS"
        else -> mime
    }

    // --- Coupures, erreurs, reprise --------------------------------------------------------

    /** Comptabilise une coupure réelle (après la première image) et informe le réglage AUTO. */
    private fun noteInterruption(t: Long, bufferedAheadMs: Long = 0L) {
        val m = metrics ?: return
        if (m.onBufferingStart(t, bufferedAheadMs) && pilot && settings.profile == PlaybackProfile.AUTO && settings.bufferLevel == null) {
            if (hub.tuner.onRebuffer(t)) {
                log(InterventionType.BUFFER_RAISED, currentLevel(PlaybackProfile.AUTO).name)
                // Le tampon AUTO vient d'être relevé : puisque la lecture est déjà interrompue,
                // on applique le nouveau niveau tout de suite (direct uniquement).
                if (request?.isLive == true) handler.post { applyLevelChange() }
            }
        }
    }

    private fun applyLevelChange() {
        val r = request ?: return
        if (reconnect.state != ReconnectController.State.IDLE) return
        val p = player ?: return
        if (p.playbackState != Player.STATE_BUFFERING) return
        val profile = settings.profile
        val level = currentLevel(profile)
        if (level == builtLevel) return
        metrics?.bufferLevel = level
        ensurePlayer(profile, level)
        prepare(if (r.isLive) 0 else lastPosition)
    }

    private fun handleError(error: PlaybackException) {
        val r = request ?: return
        val m = metrics ?: return
        val t = now()
        var cause: Throwable? = error.cause
        var http: Int? = null
        var depth = 0
        while (cause != null && depth++ < 6) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                http = cause.responseCode
                break
            }
            cause = cause.cause
        }
        val kind = ErrorClassifier.classify(error.errorCode, http)
        val detail = buildString {
            if (http != null) append("HTTP ").append(http).append(' ')
            append(Redact.message(error.cause?.message ?: error.message).take(160))
        }
        m.recordError(ErrorRecord(System.currentTimeMillis(), kind, error.errorCodeName, detail))
        noteInterruption(t)
        healthySince = null
        bufferingSince = null
        player?.let { if (!r.isLive && it.currentPosition > 0) lastPosition = it.currentPosition }

        if (kind == consecutiveKind) consecutive++ else {
            consecutiveKind = kind
            consecutive = 1
        }
        val hasAlternate = candidate < r.candidates.size - 1
        when (RecoveryPlanner.decide(kind, r.isLive, settings.autoReconnect, consecutive, hasAlternate)) {
            RecoveryAction.RESUME_LIVE -> player?.let {
                log(InterventionType.LIVE_RESYNC)
                it.seekToDefaultPosition()
                it.prepare()
            }
            RecoveryAction.RETRY -> scheduleReconnect(kind.name)
            RecoveryAction.SWITCH_SOURCE -> {
                candidate++
                consecutive = 0
                log(InterventionType.SWITCH_SOURCE)
                scheduleReconnect(kind.name, immediate = true)
            }
            RecoveryAction.FAIL -> {
                reconnect.cancel()
                _state.value = EngineState.Failed(kind, failureMessage(kind, http, r, error))
                publish(true)
            }
        }
    }

    private fun failureMessage(kind: ErrorKind, http: Int?, r: PlayRequest, error: Throwable? = null): String = when (kind) {
        ErrorKind.NETWORK -> ctx.getString(R.string.err_network)
        ErrorKind.SERVER -> ctx.getString(R.string.err_server, http ?: 0)
        ErrorKind.AUTH -> ctx.getString(R.string.err_auth, http ?: 0)
        ErrorKind.NOT_FOUND -> ctx.getString(R.string.err_not_found)
        ErrorKind.PROVIDER_LIMIT -> ctx.getString(R.string.err_provider_limit, http ?: 0)
        ErrorKind.CLEARTEXT -> ctx.getString(
            R.string.err_cleartext,
            ErrorClassifier.blockedCleartextHost(error) ?: Redact.host(r.candidates.getOrNull(candidate)?.url),
        )
        ErrorKind.SOURCE -> ctx.getString(R.string.err_source)
        ErrorKind.DECODER -> ctx.getString(R.string.err_decoder, metrics?.videoCodec ?: "?")
        else -> ctx.getString(R.string.err_other)
    }

    /** Point d'entrée unique de toute reconnexion (erreur, blocage, fin de flux, relance manuelle). */
    private fun scheduleReconnect(reason: String, immediate: Boolean = false) {
        if (!networkAvailable) {
            if (reconnect.state != ReconnectController.State.WAITING_NETWORK) log(InterventionType.WAIT_NETWORK)
            reconnect.waitForNetwork()
            _state.value = EngineState.WaitingNetwork
            return
        }
        // Garde-fou anti-boucle : trop de reconnexions rapprochées => cadence plancher imposée.
        val floor = if (pilot) guard.minDelay(now()) else 0L
        val delay = reconnect.request(immediate, floor) ?: return
        if (floor > 0 && delay == floor) {
            log(InterventionType.RECONNECT_SLOWED, (floor / 1000).toString())
        } else {
            log(InterventionType.RECONNECT, reason, reconnect.attempt.toString())
        }
        _state.value = EngineState.Reconnecting(reconnect.attempt, delay)
    }

    private fun doReconnect() {
        val r = request ?: return
        if (!networkAvailable) {
            reconnect.waitForNetwork()
            _state.value = EngineState.WaitingNetwork
            return
        }
        val m = metrics ?: return
        m.reconnectCount++
        guard.onReconnect(now())
        val profile = settings.profile
        val level = currentLevel(profile)
        m.bufferLevel = level
        ensurePlayer(profile, level)
        _state.value = EngineState.Reconnecting(reconnect.attempt, 0)
        prepare(if (r.isLive) 0 else lastPosition)
    }

    // --- Surveillance périodique -----------------------------------------------------------

    private val tick = object : Runnable {
        override fun run() {
            if (!ticking) return
            onTick()
            handler.postDelayed(this, 1_000)
        }
    }

    private fun startTicker() {
        lastTick = now()
        if (ticking) return
        ticking = true
        handler.postDelayed(tick, 1_000)
    }

    private fun stopTicker() {
        ticking = false
        handler.removeCallbacks(tick)
    }

    private fun onTick() {
        val p = player ?: return
        val m = metrics ?: return
        val t = now()
        val dt = t - lastTick
        lastTick = t
        if (p.isPlaying) {
            m.addWatch(dt)
            lastPosition = p.currentPosition
        }
        m.bufferedMs = p.totalBufferedDuration

        // 10 s de lecture saine : l'incident est clos, les compteurs de tentatives repartent de zéro.
        val healthy = healthySince
        if (healthy != null && t - healthy >= 10_000 && p.isPlaying) {
            reconnect.onHealthy()
            consecutive = 0
            consecutiveKind = null
        }

        // Watchdog : tampon vide trop longtemps sans erreur remontée => flux figé côté serveur.
        val since = bufferingSince
        val stallMs = BufferPolicy.timeouts(settings.profile).stallMs
        if (pilot && settings.autoReconnect && since != null && p.playbackState == Player.STATE_BUFFERING &&
            p.playWhenReady && t - since > stallMs
        ) {
            bufferingSince = t
            m.recordError(ErrorRecord(System.currentTimeMillis(), ErrorKind.NETWORK, "STALL_WATCHDOG", "${stallMs / 1000}s"))
            log(InterventionType.STALL_RESTART, (stallMs / 1000).toString())
            scheduleReconnect("STALL")
        }

        if (pilot && settings.profile == PlaybackProfile.AUTO && hub.tuner.onTick(t)) {
            log(InterventionType.BUFFER_LOWERED, BufferPolicy.effectiveLevel(PlaybackProfile.AUTO, null, hub.tuner.boost).name)
        }
        publish(true)
    }

    private fun publish(active: Boolean) {
        metrics?.let { hub.publish(it.snapshot(now(), active)) }
    }

    private fun finishSession() {
        val m = metrics ?: return
        m.onBufferingEnd(now())
        publish(false)
        metrics = null
    }

    private companion object {
        const val USER_AGENT = "AlphaPlayer/1.0 (Android; Media3)"
        const val SOURCE_HLS = "application/x-mpegURL"
        const val WEAK_RSSI_DBM = -72
    }
}

/**
 * Sortie audio qui refuse le son encodé (passthrough) : tout est décodé en PCM dans le boîtier.
 * Évite le cas fréquent « image sans son » quand la box envoie du Dolby/DTS brut à une TV qui
 * ne sait pas le décoder.
 */
private class PcmOnlyAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private fun isPcm(format: Format) = format.sampleMimeType == MimeTypes.AUDIO_RAW

    override fun supportsFormat(format: Format): Boolean = isPcm(format) && super.supportsFormat(format)

    override fun getFormatSupport(format: Format): Int =
        if (isPcm(format)) super.getFormatSupport(format) else AudioSink.SINK_FORMAT_UNSUPPORTED
}
