package com.alpha.player.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ErrorRecord(val atMs: Long, val kind: ErrorKind, val code: String, val detail: String)

/** Photographie immuable des mesures d'une session de lecture. Uniquement des valeurs mesurées. */
data class MetricsSnapshot(
    val title: String = "",
    val isLive: Boolean = true,
    val profile: PlaybackProfile = PlaybackProfile.AUTO,
    val bufferLevel: BufferLevel = BufferLevel.NORMAL,
    val streamType: String? = null,
    val videoCodec: String? = null,
    val videoDecoder: String? = null,
    val audioCodec: String? = null,
    val audioDecoder: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: Float = 0f,
    val videoBitrate: Int = 0,
    val variantCount: Int = 0,
    val bitrateEstimate: Long = 0,
    val startupMs: Long? = null,
    val watchMs: Long = 0,
    val rebufferCount: Int = 0,
    val rebufferMs: Long = 0,
    val reconnectCount: Int = 0,
    val droppedFrames: Long = 0,
    val bufferedMs: Long = 0,
    val errors: List<ErrorRecord> = emptyList(),
    val simulation: String? = null,
    val active: Boolean = false,
    /** Blocages survenus tampon plein : le décodage ne suit pas, le réseau n'est pas en cause. */
    val decoderStalls: Int = 0,
) {
    val stability: Int? get() = StabilityScore.compute(this)
}

/**
 * Indicateur de stabilité 0..100, calculé exclusivement à partir de mesures réelles.
 * Retourne null tant que la session est trop courte pour être significative (< 60 s).
 *
 *   100 - pénalité(temps passé en coupure) - pénalité(coupures/heure)
 *       - pénalité(reconnexions/heure) - pénalité(images perdues)
 */
object StabilityScore {
    const val MIN_WATCH_MS = 60_000L

    fun compute(m: MetricsSnapshot): Int? {
        val total = m.watchMs + m.rebufferMs
        if (total < MIN_WATCH_MS) return null
        val hours = total / 3_600_000.0
        val rebufferRatio = m.rebufferMs.toDouble() / total
        val pRatio = min(50.0, rebufferRatio * 400.0)
        val pRebuffers = min(20.0, (m.rebufferCount / hours) * 2.0)
        val pReconnects = min(20.0, (m.reconnectCount / hours) * 4.0)
        val fps = if (m.frameRate > 1f) m.frameRate else 25f
        val frames = max(1.0, m.watchMs / 1000.0 * fps)
        val pDropped = min(10.0, (m.droppedFrames / frames) * 200.0)
        return (100.0 - pRatio - pRebuffers - pReconnects - pDropped).roundToInt().coerceIn(0, 100)
    }
}

/** Compteurs mutables d'une session. Utilisé uniquement sur le thread principal. */
class SessionMetrics(
    private val title: String,
    private val isLive: Boolean,
    private val profile: PlaybackProfile,
    private val simulation: String?,
    startMs: Long,
) {
    var bufferLevel = BufferLevel.NORMAL
    var streamType: String? = null
    var videoCodec: String? = null
    var videoDecoder: String? = null
    var audioCodec: String? = null
    var audioDecoder: String? = null
    var width = 0
    var height = 0
    var frameRate = 0f
    var videoBitrate = 0
    var variantCount = 0
    var bitrateEstimate = 0L
    var bufferedMs = 0L
    var reconnectCount = 0
    var droppedFrames = 0L
    var watchMs = 0L
        private set
    var rebufferCount = 0
        private set
    var decoderStalls = 0
        private set
    var startupMs: Long? = null
        private set
    private var requestAt = startMs
    private var rebufferSince: Long? = null
    private var rebufferAccum = 0L
    private val errors = ArrayList<ErrorRecord>()

    val hasFirstFrame get() = startupMs != null

    fun onFirstFrame(nowMs: Long) {
        if (startupMs == null) startupMs = nowMs - requestAt
    }

    /** Une coupure n'est comptée qu'après la première image : avant, c'est du temps de démarrage. */
    fun onBufferingStart(nowMs: Long, bufferedAheadMs: Long = 0L): Boolean {
        if (!hasFirstFrame || rebufferSince != null) return false
        // Le lecteur s'interrompt alors que plusieurs secondes sont déjà téléchargées : ce n'est pas
        // une coupure réseau mais un décodeur qui ne suit pas. Compté à part, sans effet sur le tampon.
        if (bufferedAheadMs >= DECODER_STALL_BUFFER_MS) {
            decoderStalls++
            return false
        }
        rebufferSince = nowMs
        rebufferCount++
        return true
    }

    fun onBufferingEnd(nowMs: Long) {
        rebufferSince?.let { rebufferAccum += nowMs - it }
        rebufferSince = null
    }

    fun addWatch(deltaMs: Long) {
        if (deltaMs > 0) watchMs += deltaMs
    }

    fun recordError(record: ErrorRecord) {
        errors.add(record)
        if (errors.size > 20) errors.removeAt(0)
    }

    fun rebufferMs(nowMs: Long): Long = rebufferAccum + (rebufferSince?.let { nowMs - it } ?: 0L)

    fun snapshot(nowMs: Long, active: Boolean) = MetricsSnapshot(
        title, isLive, profile, bufferLevel, streamType, videoCodec, videoDecoder, audioCodec, audioDecoder,
        width, height, frameRate, videoBitrate, variantCount, bitrateEstimate, startupMs, watchMs,
        rebufferCount, rebufferMs(nowMs), reconnectCount, droppedFrames, bufferedMs, errors.toList(),
        simulation, active, decoderStalls,
    )

    companion object {
        const val DECODER_STALL_BUFFER_MS = 3_000L
    }
}

/**
 * Point de rencontre entre le lecteur et le tableau de bord technique.
 * Conserve la dernière session, les temps de zapping récents et l'état du réglage AUTO.
 */
class PlaybackStatsHub {
    private val _session = MutableStateFlow<MetricsSnapshot?>(null)
    val session: StateFlow<MetricsSnapshot?> = _session

    val tuner = AutoTuner()
    var lastBitrateEstimate: Long? = null
    val zapTimes = ArrayDeque<Long>()
    var appLaunchMs: Long? = null
    var lowMemoryEvents = 0

    private val _interventions = MutableStateFlow<List<Intervention>>(emptyList())

    /** Journal AUTO PILOT (40 dernières interventions). */
    val interventions: StateFlow<List<Intervention>> = _interventions

    fun intervene(intervention: Intervention) {
        _interventions.value = (_interventions.value + intervention).takeLast(40)
    }

    fun publish(snapshot: MetricsSnapshot) {
        _session.value = snapshot
        if (snapshot.bitrateEstimate > 0) lastBitrateEstimate = snapshot.bitrateEstimate
    }

    fun recordZap(startupMs: Long) {
        zapTimes.addLast(startupMs)
        while (zapTimes.size > 30) zapTimes.removeFirst()
    }

    fun averageZapMs(): Long? = if (zapTimes.isEmpty()) null else zapTimes.sum() / zapTimes.size
}
