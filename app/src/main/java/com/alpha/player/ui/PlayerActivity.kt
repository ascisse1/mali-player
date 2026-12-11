package com.alpha.player.ui

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.recyclerview.widget.LinearLayoutManager
import com.alpha.player.R
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.databinding.ActivityPlayerBinding
import com.alpha.player.diag.DeviceDiagnostics
import com.alpha.player.player.EngineState
import com.alpha.player.player.MetricsSnapshot
import com.alpha.player.player.PlayRequest
import com.alpha.player.player.SeekSteps
import com.alpha.player.player.EpisodeOrder
import com.alpha.player.data.xtream.Episode
import com.alpha.player.player.PlayerEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Écran de lecture. Possède l'unique [PlayerEngine] de l'application ; le lecteur est libéré
 * dès que l'écran n'est plus visible (onStop), donc aucun flux ne tourne en arrière-plan.
 */
class PlayerActivity : AppCompatActivity() {

    private lateinit var b: ActivityPlayerBinding
    private lateinit var engine: PlayerEngine
    private val handler = Handler(Looper.getMainLooper())
    private val repo get() = graph.repo
    private val settings get() = graph.settings

    private var request: PlayRequest? = null
    private var stream: StreamEntity? = null
    private var zapTarget: StreamEntity? = null
    private var isFavorite = false
    private var statsVisible = false
    private var epgJob: Job? = null
    private var panelLoading = false
    private var panelStart = 0
    private var panelEnd = 0
    private var stoppedWhilePlaying = false

    // Format d'image, zapping par numéro, épisode suivant, santé de la chaîne.
    private var resizeMode = 0
    private var digits = ""
    private var nextEpisode: Episode? = null
    private var countdown = 0
    private var outcomeRecorded = false
    private var sleepWarned = false

    // SMART ZAPPING
    private enum class PanelMode { CATEGORY, RECENT, FAVORITES }

    private var panelMode = PanelMode.CATEGORY
    private var previous: StreamEntity? = null

    /** Liste de zapping active quand la chaîne vient de l'onglet Favoris ; null = catégorie. */
    private var zapList: List<StreamEntity>? = null
    private var pilotShownAt = 0L
    private val hidePilot = Runnable { b.pilot.visibility = View.GONE }
    private val clock = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val panelAdapter = TileAdapter(R.layout.item_channel, onClick = { tile ->
        (tile.ref as? StreamEntity)?.let {
            // Choisir une chaîne dans l'onglet Favoris fait du zapping haut/bas un zapping de favoris.
            zapList = if (panelMode == PanelMode.FAVORITES) panelFavorites else null
            hidePanel()
            if (it.id != stream?.id) switchTo(it)
        }
    })

    private val hideBanner = Runnable { b.banner.visibility = View.GONE }
    private val commitZap = Runnable {
        val target = zapTarget ?: return@Runnable
        zapTarget = null
        switchTo(target)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        b = ActivityPlayerBinding.inflate(layoutInflater)
        setContentView(b.root)

        engine = PlayerEngine(applicationContext, settings, graph.stats, graph.simulation)
        engine.attach(b.playerView)
        // Les statistiques sont un outil de diagnostic : jamais affichées d'office au lancement d'une lecture.
        statsVisible = false
        settings.showStatsOverlay = false
        renderStatsButton()

        b.panelList.layoutManager = LinearLayoutManager(this)
        b.panelList.adapter = panelAdapter
        b.panelList.itemAnimator = null
        panelAdapter.onNearEnd = { loadPanelPage(forward = true) }
        panelAdapter.onNearStart = { loadPanelPage(forward = false) }

        b.tabCategory.setOnClickListener { setPanelMode(PanelMode.CATEGORY) }
        b.tabRecent.setOnClickListener { setPanelMode(PanelMode.RECENT) }
        b.tabFavorites.setOnClickListener { setPanelMode(PanelMode.FAVORITES) }
        b.btnPrevious.setOnClickListener {
            hideOptions()
            backToPrevious()
        }
        pilotShownAt = System.currentTimeMillis()
        lifecycleScope.launch {
            graph.stats.interventions.collect { list ->
                val last = list.lastOrNull() ?: return@collect
                if (last.atMs > pilotShownAt && settings.autoPilot) {
                    pilotShownAt = last.atMs
                    b.pilot.text = getString(R.string.pilot_prefix, PilotText.intervention(this@PlayerActivity, last))
                    b.pilot.visibility = View.VISIBLE
                    handler.removeCallbacks(hidePilot)
                    handler.postDelayed(hidePilot, 6_000)
                }
            }
        }
        b.btnFavorite.setOnClickListener { toggleFavorite() }
        setupSeekBar()
        b.btnAudio.setOnClickListener { pickTrack(C.TRACK_TYPE_AUDIO) }
        b.btnSubtitles.setOnClickListener { pickTrack(C.TRACK_TYPE_TEXT) }
        b.btnStats.setOnClickListener {
            statsVisible = !statsVisible
            renderStatsButton()
            renderStats(graph.stats.session.value)
        }
        b.btnRestart.setOnClickListener {
            engine.player?.seekTo(0)
            hideOptions()
        }
        b.btnAspect.setOnClickListener { cycleResizeMode() }
        b.btnSpeed.setOnClickListener { pickSpeed() }
        b.btnSleep.setOnClickListener { pickSleep() }
        b.btnNext.setOnClickListener {
            hideOptions()
            playNextEpisode()
        }
        renderSleep()

        lifecycleScope.launch { engine.state.collect(::renderState) }
        lifecycleScope.launch {
            graph.stats.session.collect {
                renderStats(it)
                renderProgress()
            }
        }
        lifecycleScope.launch { openFromIntent() }
    }

    private suspend fun openFromIntent() {
        val type = intent.getIntExtra(EXTRA_TYPE, StreamType.LIVE)
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val resume = intent.getBooleanExtra(EXTRA_RESUME, true)
        val history = repo.dao.historyItem(type, id)
        val resumeAt = history?.takeIf {
            resume && type != StreamType.LIVE && it.positionMs > 60_000 &&
                (it.durationMs <= 0 || it.positionMs < it.durationMs - 60_000)
        }?.positionMs ?: 0L

        val s = if (type == StreamType.LIVE || type == StreamType.VOD) repo.dao.stream(type, id) else null
        val req = when {
            s != null -> repo.requestFor(s, resumeAt)
            type == StreamType.EPISODE && intent.hasExtra(EXTRA_NAME) -> repo.buildRequest(
                type, id, intent.getStringExtra(EXTRA_NAME).orEmpty(), intent.getStringExtra(EXTRA_ICON),
                intent.getStringExtra(EXTRA_EXT), null, resumeAt, intent.getLongExtra(EXTRA_PARENT, 0),
            )
            history != null -> repo.requestFor(history, resume)
            else -> null
        }
        if (req == null) {
            toast(getString(R.string.err_not_found))
            finish()
            return
        }
        stream = s
        // Retour chaîne précédente disponible dès l'ouverture : la dernière chaîne regardée.
        val lastId = settings.lastChannelId
        if (type == StreamType.LIVE && lastId > 0 && lastId != id) previous = repo.dao.stream(StreamType.LIVE, lastId)
        if (resumeAt > 0 && !req.isLive && intent.getBooleanExtra(EXTRA_PROMPT, true)) askResume(req, resumeAt) else start(req)
    }

    /** Film ou épisode déjà commencé : l'utilisateur choisit de reprendre ou de recommencer. */
    private fun askResume(req: PlayRequest, resumeAt: Long) {
        var decided = false
        fun go(fromStart: Boolean) {
            if (decided) return
            decided = true
            start(if (fromStart) req.copy(startPositionMs = 0) else req)
        }
        androidx.appcompat.app.AlertDialog.Builder(this, R.style.AlphaDialog)
            .setTitle(req.title)
            .setItems(
                arrayOf(getString(R.string.resume_continue, formatDuration(resumeAt)), getString(R.string.resume_restart)),
            ) { _, which -> go(fromStart = which == 1) }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun start(req: PlayRequest) {
        request = req
        b.btnRestart.visibility = if (req.isLive) View.GONE else View.VISIBLE
        b.btnPrevious.visibility = if (req.isLive && previous != null) View.VISIBLE else View.GONE
        b.vodBar.visibility = View.GONE
        cancelCountdown()
        nextEpisode = null
        outcomeRecorded = false
        b.btnNext.visibility = View.GONE
        b.btnSpeed.visibility = if (req.isLive) View.GONE else View.VISIBLE
        engine.play(req)
        engine.player?.setPlaybackSpeed(1f)
        renderSpeed(1f)
        showBanner(bannerTitle(req), null)
        lifecycleScope.launch {
            // Format d'image mémorisé pour cette chaîne, ce film ou cette série.
            val (prefType, prefId) = prefKey(req)
            applyResizeMode(repo.resizeMode(prefType, prefId) ?: settings.defaultResizeMode)
        }
        if (req.type == StreamType.EPISODE && req.parentId > 0) {
            lifecycleScope.launch {
                val info = runCatching { repo.seriesInfo(req.parentId) }.getOrNull() ?: return@launch
                val next = EpisodeOrder.after(info.episodes, req.id) { it.id }
                if (request?.id == req.id) {
                    nextEpisode = next
                    b.btnNext.visibility = if (next != null) View.VISIBLE else View.GONE
                }
            }
        }
        lifecycleScope.launch {
            isFavorite = req.type != StreamType.EPISODE && repo.dao.isFavorite(req.type, req.id)
            b.btnFavorite.visibility = if (req.type == StreamType.EPISODE) View.GONE else View.VISIBLE
            b.btnFavorite.setText(if (isFavorite) R.string.opt_favorite_remove else R.string.opt_favorite_add)
            if (req.isLive) repo.recordHistory(req, 0, 0)
        }
        loadEpgLater(req)
    }

    /** Le guide n'est demandé qu'une fois la chaîne stabilisée (pas pendant un zapping rapide). */
    private fun loadEpgLater(req: PlayRequest) {
        epgJob?.cancel()
        if (!req.isLive || !repo.isXtream) return
        epgJob = lifecycleScope.launch {
            delay(1_500)
            val now = System.currentTimeMillis()
            val items = repo.epg(req.id, 4)
            val current = items.firstOrNull { it.startMs <= now && it.endMs > now }
            val next = items.firstOrNull { it.startMs > now }
            if (request?.id == req.id && (current != null || next != null)) {
                val text = buildString {
                    current?.let { append(clock.format(Date(it.startMs))).append("  ").append(it.title) }
                    next?.let {
                        if (isNotEmpty()) append("   ›   ")
                        append(clock.format(Date(it.startMs))).append("  ").append(it.title)
                    }
                }
                val percent = current?.let { ((now - it.startMs) * 100 / (it.endMs - it.startMs).coerceAtLeast(1)).toInt() }
                showBanner(bannerTitle(req), text, percent)
            }
        }
    }

    // --- Cycle de vie : un seul flux, libéré dès que l'écran est quitté ----------------------

    override fun onStart() {
        super.onStart()
        if (stoppedWhilePlaying) {
            stoppedWhilePlaying = false
            request?.let { old ->
                val (pos, _) = lastPosition
                start(old.copy(startPositionMs = if (old.isLive) 0 else pos))
            }
        }
    }

    private var lastPosition = 0L to 0L

    /** Sauvegarde régulière de la position d'un film : survit à une coupure de courant ou à un plantage. */
    private val periodicSave = object : Runnable {
        override fun run() {
            if (request?.isLive == false && engine.state.value is EngineState.Playing) saveProgress()
            checkSleep()
            if (optionsVisible) renderSleep()
            handler.postDelayed(this, PROGRESS_SAVE_INTERVAL_MS)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(periodicSave)
        handler.postDelayed(periodicSave, PROGRESS_SAVE_INTERVAL_MS)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(periodicSave)
        // Dès la mise en pause de l'écran (et non à l'arrêt, qui peut survenir plusieurs secondes
        // plus tard) : rouvrir aussitôt le même film doit proposer la bonne position.
        saveProgress()
    }

    override fun onStop() {
        super.onStop()
        saveProgress()
        if (request != null) stoppedWhilePlaying = true
        epgJob?.cancel()
        handler.removeCallbacks(commitZap)
        engine.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        engine.release()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL) engine.onMemoryCritical()
    }

    private fun saveProgress() {
        val req = request ?: return
        lastPosition = engine.position()
        if (req.isLive) return
        val (pos, dur) = lastPosition
        if (pos <= 0) return
        // GlobalScope volontairement évité : l'écriture est courte et liée au graphe applicatif.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            repo.recordHistory(req, pos, dur)
        }
    }

    // --- Zapping ---------------------------------------------------------------------------

    private fun zap(direction: Int) {
        val base = zapTarget ?: stream ?: return
        if (base.type != StreamType.LIVE) return
        lifecycleScope.launch {
            val showAdult = !settings.hideAdult
            val dao = repo.dao
            val list = zapList
            val inList = list?.indexOfFirst { it.id == base.id } ?: -1
            val target = if (list != null && list.size > 1 && inList >= 0) {
                list[(inList + direction + list.size) % list.size]
            } else if (direction > 0) {
                dao.next(base.type, base.categoryId, base.position, showAdult)
                    ?: dao.next(base.type, base.categoryId, -1, showAdult)
            } else {
                dao.previous(base.type, base.categoryId, base.position, showAdult)
                    ?: dao.previous(base.type, base.categoryId, Int.MAX_VALUE, showAdult)
            } ?: return@launch
            if (target.id == stream?.id && zapTarget == null) return@launch
            // Appuis rapprochés : seul le dernier ouvre une connexion (350 ms de temporisation),
            // ce qui évite de saturer le quota de connexions du fournisseur.
            zapTarget = target
            showBanner("${target.position + 1}  ·  ${target.name}", null)
            handler.removeCallbacks(commitZap)
            handler.postDelayed(commitZap, 350)
        }
    }

    private fun switchTo(target: StreamEntity) {
        val req = repo.requestFor(target) ?: return
        saveProgress()
        stream?.let { if (it.id != target.id && it.type == StreamType.LIVE) previous = it }
        stream = target
        start(req)
    }

    /** Aller-retour entre les deux dernières chaînes (touche 0 / « Dernière chaîne » / bouton). */
    private fun backToPrevious() {
        val target = previous ?: return
        if (request?.isLive != true) return
        handler.removeCallbacks(commitZap)
        zapTarget = null
        switchTo(target)
    }

    private var panelFavorites: List<StreamEntity> = emptyList()

    private fun setPanelMode(mode: PanelMode) {
        panelMode = mode
        showPanel()
    }

    // --- Superpositions --------------------------------------------------------------------

    /** Titre du bandeau : le numéro de chaîne précède le nom en direct. */
    private fun bannerTitle(req: PlayRequest): String {
        val s = stream
        return if (req.isLive && s != null && s.id == req.id) "${s.position + 1}  ·  ${req.title}" else req.title
    }

    private fun showBanner(title: String, epg: String?, epgPercent: Int? = null) {
        b.bannerProgress.visibility = if (epgPercent != null) View.VISIBLE else View.GONE
        b.bannerProgress.progress = epgPercent ?: 0
        b.bannerTitle.text = title
        b.bannerEpg.text = epg.orEmpty()
        b.bannerEpg.visibility = if (epg.isNullOrEmpty()) View.GONE else View.VISIBLE
        b.bannerClock.text = clock.format(Date())
        b.banner.visibility = View.VISIBLE
        handler.removeCallbacks(hideBanner)
        handler.postDelayed(hideBanner, 5_000)
    }

    private val panelVisible get() = b.panel.visibility == View.VISIBLE
    private val optionsVisible get() = b.options.visibility == View.VISIBLE

    private fun showPanel() {
        val s = stream ?: return
        if (s.type != StreamType.LIVE) return
        b.panel.visibility = View.VISIBLE
        panelAdapter.selectedId = s.id
        b.tabCategory.isSelected = panelMode == PanelMode.CATEGORY
        b.tabRecent.isSelected = panelMode == PanelMode.RECENT
        b.tabFavorites.isSelected = panelMode == PanelMode.FAVORITES
        lifecycleScope.launch {
            val showAdult = !settings.hideAdult
            if (panelMode != PanelMode.CATEGORY) {
                val list = if (panelMode == PanelMode.FAVORITES) {
                    repo.dao.favorites(StreamType.LIVE, showAdult, 300, 0).also { panelFavorites = it }
                } else {
                    // Dernières chaînes regardées, la plus récente en premier (hors chaîne en cours).
                    repo.dao.recentLive(12).mapNotNull { repo.dao.stream(StreamType.LIVE, it) }
                        .filter { it.id != s.id && (showAdult || !it.adult) }
                }
                panelStart = 0
                panelEnd = list.size
                panelAdapter.submit(list.map { it.tile() })
                b.panelEmpty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                val local = list.indexOfFirst { it.id == s.id }.coerceAtLeast(0)
                b.panelList.scrollToPosition(local)
                b.panelList.post {
                    (b.panelList.findViewHolderForAdapterPosition(local)?.itemView ?: selectedTab()).requestFocus()
                }
                return@launch
            }
            b.panelEmpty.visibility = View.GONE
            val index = repo.dao.indexInCategory(s.type, s.categoryId, s.position, showAdult)
            panelStart = (index - 30).coerceAtLeast(0)
            val items = repo.dao.page(s.type, s.categoryId, "", showAdult, PAGE, panelStart)
            panelEnd = panelStart + items.size
            panelAdapter.submit(items.map { it.tile() })
            val local = (index - panelStart).coerceIn(0, (items.size - 1).coerceAtLeast(0))
            (b.panelList.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(local, b.panelList.height / 3)
            b.panelList.post { b.panelList.findViewHolderForAdapterPosition(local)?.itemView?.requestFocus() }
        }
    }

    private fun loadPanelPage(forward: Boolean) {
        val s = stream ?: return
        if (panelLoading || !panelVisible || panelMode != PanelMode.CATEGORY) return
        if (!forward && panelStart == 0) return
        panelLoading = true
        lifecycleScope.launch {
            val showAdult = !settings.hideAdult
            if (forward) {
                val items = repo.dao.page(s.type, s.categoryId, "", showAdult, PAGE, panelEnd)
                panelEnd += items.size
                panelAdapter.append(items.map { it.tile() })
            } else {
                val from = (panelStart - PAGE).coerceAtLeast(0)
                val items = repo.dao.page(s.type, s.categoryId, "", showAdult, panelStart - from, from)
                panelStart = from
                panelAdapter.prepend(items.map { it.tile() })
            }
            panelLoading = false
        }
    }

    private fun selectedTab(): View = when (panelMode) {
        PanelMode.CATEGORY -> b.tabCategory
        PanelMode.RECENT -> b.tabRecent
        PanelMode.FAVORITES -> b.tabFavorites
    }

    private fun hidePanel() {
        b.panel.visibility = View.GONE
        panelAdapter.submit(emptyList())
    }

    private fun showOptions() {
        b.options.visibility = View.VISIBLE
        renderSleep()
        when {
            b.btnNext.visibility == View.VISIBLE -> b.btnNext
            b.btnPrevious.visibility == View.VISIBLE -> b.btnPrevious
            b.btnFavorite.visibility == View.VISIBLE -> b.btnFavorite
            else -> b.btnAudio
        }.requestFocus()
    }

    private fun hideOptions() {
        b.options.visibility = View.GONE
    }

    private fun toggleFavorite() {
        val req = request ?: return
        lifecycleScope.launch {
            isFavorite = repo.toggleFavorite(req.type, req.id)
            b.btnFavorite.setText(if (isFavorite) R.string.opt_favorite_remove else R.string.opt_favorite_add)
            toast(getString(if (isFavorite) R.string.fav_added else R.string.fav_removed))
        }
    }

    /** Choix d'une piste audio ou de sous-titres parmi celles réellement présentes dans le flux. */
    private fun pickTrack(trackType: Int) {
        val player = engine.player ?: return
        val groups = player.currentTracks.groups.filter { it.type == trackType }
        val labels = ArrayList<String>()
        val picks = ArrayList<Pair<Int, Int>>()
        var checked = 0
        labels += getString(if (trackType == C.TRACK_TYPE_TEXT) R.string.track_off else R.string.track_auto)
        groups.forEachIndexed { gi, group ->
            for (ti in 0 until group.length) {
                if (!group.isTrackSupported(ti)) continue
                val f = group.getTrackFormat(ti)
                val name = listOfNotNull(
                    f.label,
                    f.language?.let { Locale.forLanguageTag(it).displayLanguage.ifBlank { it } },
                    f.sampleMimeType?.substringAfter('/'),
                    if (f.channelCount > 0) "${f.channelCount} ch" else null,
                ).joinToString(" · ").ifBlank { "#${picks.size + 1}" }
                labels += name
                picks += gi to ti
                if (group.isTrackSelected(ti) && (trackType == C.TRACK_TYPE_TEXT || player.trackSelectionParameters.overrides.isNotEmpty())) {
                    checked = labels.size - 1
                }
            }
        }
        if (picks.isEmpty()) {
            toast(getString(R.string.track_none))
            return
        }
        val title = getString(if (trackType == C.TRACK_TYPE_TEXT) R.string.opt_subtitles else R.string.opt_audio)
        Dialogs.choose(this, title, labels, checked) { which ->
            val builder = player.trackSelectionParameters.buildUpon().clearOverridesOfType(trackType)
            if (which == 0) {
                builder.setTrackTypeDisabled(trackType, trackType == C.TRACK_TYPE_TEXT)
            } else {
                val (gi, ti) = picks[which - 1]
                builder.setTrackTypeDisabled(trackType, false)
                builder.setOverrideForType(TrackSelectionOverride(groups[gi].mediaTrackGroup, ti))
            }
            player.trackSelectionParameters = builder.build()
        }
    }

    // --- Rendu de l'état -------------------------------------------------------------------

    /** Pendant une attente : dit ce qui est réellement mesuré (débit reçu, débit nécessaire). */
    private fun bufferingText(state: EngineState.Buffering): String {
        fun mbps(kbps: Int) = "%.1f".format(kbps / 1000f)
        return when {
            state.receivedKbps < 0 -> getString(R.string.state_buffering)
            state.receivedKbps < 50 -> getString(R.string.state_no_data)
            state.neededKbps > 0 && state.receivedKbps < state.neededKbps ->
                getString(R.string.state_slow, mbps(state.receivedKbps), mbps(state.neededKbps))
            else -> getString(R.string.state_buffering_rate, mbps(state.receivedKbps))
        }
    }

    private fun renderState(state: EngineState) {
        val (text, spinner) = when (state) {
            is EngineState.Loading -> getString(R.string.state_loading) to true
            is EngineState.Buffering -> bufferingText(state) to true
            is EngineState.Reconnecting ->
                if (state.delayMs >= 1000) {
                    getString(R.string.state_reconnecting_in, state.attempt, (state.delayMs / 1000).toInt()) to true
                } else {
                    getString(R.string.state_reconnecting, state.attempt) to true
                }
            is EngineState.WaitingNetwork -> getString(R.string.state_waiting_network) to true
            is EngineState.Ended -> getString(R.string.state_ended) to false
            is EngineState.Paused -> getString(R.string.state_paused) to false
            is EngineState.Failed -> (state.message + "\n" + getString(R.string.state_retry_hint)) to false
            else -> null to false
        }
        b.status.visibility = if (text == null) View.GONE else View.VISIBLE
        b.statusText.text = text.orEmpty()
        b.statusSpinner.visibility = if (spinner) View.VISIBLE else View.GONE
        if (state is EngineState.Paused && request?.isLive == false) showVodBar()
        recordOutcome(state)
        if (state is EngineState.Ended && nextEpisode != null && settings.autoNextEpisode && countdown == 0) startCountdown()
    }

    private fun renderStatsButton() {
        b.btnStats.setText(if (statsVisible) R.string.opt_stats_hide else R.string.opt_stats)
    }

    private fun renderStats(m: MetricsSnapshot?) {
        if (!statsVisible || m == null) {
            b.stats.visibility = View.GONE
            return
        }
        b.stats.visibility = View.VISIBLE
        b.stats.text = buildString {
            append("PROFIL   ").append(m.profile).append(" · tampon ").append(m.bufferLevel).append('\n')
            append("FLUX     ").append(m.streamType ?: "…")
            if (m.variantCount > 1) append(" · ").append(m.variantCount).append(" variantes")
            append('\n')
            append("VIDÉO    ").append(m.videoCodec ?: "…").append(' ').append(m.width).append('x').append(m.height)
            if (m.frameRate > 0) append(" @").append("%.0f".format(m.frameRate))
            append('\n')
            append("DÉCODEUR ").append(m.videoDecoder ?: "…").append('\n')
            append("AUDIO    ").append(m.audioCodec ?: "…").append(" · ").append(m.audioDecoder ?: "aucun décodeur").append('\n')
            append("DÉBIT    ").append(if (m.bitrateEstimate > 0) "%.1f Mb/s".format(m.bitrateEstimate / 1e6) else "…").append('\n')
            append("TAMPON   ").append("%.1f s".format(m.bufferedMs / 1000f)).append('\n')
            append("DÉMARRAGE ").append(m.startupMs?.let { "$it ms" } ?: "…").append('\n')
            append("COUPURES ").append(m.rebufferCount).append(" (").append("%.1f s".format(m.rebufferMs / 1000f)).append(")\n")
            append("RECONNEX ").append(m.reconnectCount).append(" · images perdues ").append(m.droppedFrames).append('\n')
            append("STABILITÉ ").append(m.stability?.let { "$it/100" } ?: "mesure en cours").append('\n')
            append("RAM APP  ").append(DeviceDiagnostics.mb(DeviceDiagnostics.appPssBytes()))
            m.simulation?.let { append("\nSIMULATION ").append(it) }
        }
    }

    private var scrubbing = false
    private val hideVodBar = Runnable {
        if (scrubbing || engine.state.value is EngineState.Paused) scheduleHideVodBar() else b.vodBar.visibility = View.GONE
    }

    private fun scheduleHideVodBar() {
        handler.removeCallbacks(hideVodBar)
        handler.postDelayed(hideVodBar, 5_000)
    }

    /** Barre de navigation : glisser (souris, doigt) ou cliquer pour aller directement à un moment du film. */
    private fun setupSeekBar() {
        b.vodProgress.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: android.widget.SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) b.vodPosition.text = formatDuration(SeekSteps.barTarget(progress, engine.position().second))
            }

            override fun onStartTrackingTouch(bar: android.widget.SeekBar) {
                scrubbing = true
            }

            override fun onStopTrackingTouch(bar: android.widget.SeekBar) {
                scrubbing = false
                val duration = engine.position().second
                if (duration > 0) engine.seekTo(SeekSteps.barTarget(bar.progress, duration))
                scheduleHideVodBar()
            }
        })
    }

    private fun showVodBar() {
        if (request?.isLive != false) return
        b.vodBar.visibility = View.VISIBLE
        renderProgress()
        scheduleHideVodBar()
    }

    private fun renderProgress() {
        if (b.vodBar.visibility != View.VISIBLE || scrubbing) return
        val (pos, dur) = engine.position()
        b.vodPosition.text = formatDuration(pos)
        b.vodDuration.text = if (dur > 0) formatDuration(dur) else "--:--"
        b.vodProgress.progress = if (dur > 0) (pos * 1000 / dur).toInt() else 0
    }

    // --- Format d'image, vitesse, minuterie ------------------------------------------------

    /** Clé de mémorisation du format : la série entière pour un épisode, sinon le flux lui-même. */
    private fun prefKey(req: PlayRequest): Pair<Int, Long> =
        if (req.type == StreamType.EPISODE && req.parentId > 0) StreamType.SERIES to req.parentId else req.type to req.id

    private fun applyResizeMode(mode: Int) {
        resizeMode = if (mode in RESIZE_MODES) mode else 0
        b.playerView.resizeMode = resizeMode
        val label = when (resizeMode) {
            3 -> R.string.aspect_fill
            4 -> R.string.aspect_zoom
            else -> R.string.aspect_fit
        }
        b.btnAspect.text = getString(R.string.opt_aspect, getString(label))
    }

    private fun cycleResizeMode() {
        val next = RESIZE_MODES[(RESIZE_MODES.indexOf(resizeMode) + 1) % RESIZE_MODES.size]
        applyResizeMode(next)
        val req = request ?: return
        val (type, id) = prefKey(req)
        lifecycleScope.launch { repo.saveResizeMode(type, id, next) }
    }

    private fun renderSpeed(speed: Float) {
        b.btnSpeed.text = getString(R.string.opt_speed, speedLabel(speed))
    }

    private fun speedLabel(speed: Float) = (if (speed % 1f == 0f) "%.0f" else "%.2f").format(speed).trimEnd('0').trimEnd('.', ',') + "×"

    private fun pickSpeed() {
        val player = engine.player ?: return
        val current = SPEEDS.indexOfFirst { it == player.playbackParameters.speed }
        Dialogs.choose(this, getString(R.string.opt_speed_title), SPEEDS.map(::speedLabel), current) { which ->
            player.setPlaybackSpeed(SPEEDS[which])
            renderSpeed(SPEEDS[which])
        }
    }

    private fun renderSleep() {
        val left = graph.sleepAt - android.os.SystemClock.elapsedRealtime()
        b.btnSleep.text = if (graph.sleepAt > 0 && left > 0) {
            getString(R.string.opt_sleep_on, ((left + 59_999) / 60_000).toInt())
        } else {
            getString(R.string.opt_sleep_off)
        }
    }

    private fun pickSleep() {
        val labels = SLEEP_MINUTES.map { if (it == 0) getString(R.string.sleep_none) else getString(R.string.sleep_minutes, it) }
        Dialogs.choose(this, getString(R.string.opt_sleep_title), labels, -1) { which ->
            val minutes = SLEEP_MINUTES[which]
            graph.sleepAt = if (minutes == 0) 0 else android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
            sleepWarned = false
            renderSleep()
            if (minutes > 0) toast(getString(R.string.sleep_set, minutes))
        }
    }

    /** Vérifiée toutes les 15 s avec la sauvegarde de position : arrête la lecture à l'heure choisie. */
    private fun checkSleep() {
        val at = graph.sleepAt
        if (at <= 0) return
        val left = at - android.os.SystemClock.elapsedRealtime()
        when {
            left <= 0 -> {
                graph.sleepAt = 0
                toast(getString(R.string.sleep_done))
                finish()
            }
            left <= 60_000 && !sleepWarned -> {
                sleepWarned = true
                toast(getString(R.string.sleep_soon))
            }
        }
    }

    // --- Zapping par numéro ----------------------------------------------------------------

    private val commitDigits = Runnable {
        val number = digits.toIntOrNull()
        digits = ""
        b.zapNumber.visibility = View.GONE
        if (number != null && number > 0) {
            lifecycleScope.launch {
                val target = repo.dao.liveAtPosition(number - 1, !settings.hideAdult)
                when {
                    target == null -> toast(getString(R.string.zap_number_unknown, number))
                    target.id != stream?.id -> {
                        zapList = null
                        switchTo(target)
                    }
                }
            }
        }
    }

    private fun onDigit(d: Int) {
        if (digits.length >= 5) return
        digits += d
        b.zapNumber.text = digits
        b.zapNumber.visibility = View.VISIBLE
        handler.removeCallbacks(commitDigits)
        handler.postDelayed(commitDigits, 1_700)
    }

    // --- Épisode suivant -------------------------------------------------------------------

    private val countdownTick = object : Runnable {
        override fun run() {
            val next = nextEpisode
            if (next == null || countdown <= 0) return
            countdown--
            if (countdown == 0) {
                playNextEpisode()
            } else {
                renderCountdown(next)
                handler.postDelayed(this, 1_000)
            }
        }
    }

    private fun renderCountdown(next: Episode) {
        b.nextUp.text = getString(R.string.next_up, "S%02dE%02d".format(next.season, next.number), next.title, countdown)
        b.nextUp.visibility = View.VISIBLE
    }

    private fun startCountdown() {
        val next = nextEpisode ?: return
        countdown = NEXT_COUNTDOWN_S
        renderCountdown(next)
        handler.removeCallbacks(countdownTick)
        handler.postDelayed(countdownTick, 1_000)
    }

    private fun cancelCountdown() {
        countdown = 0
        handler.removeCallbacks(countdownTick)
        b.nextUp.visibility = View.GONE
    }

    private fun playNextEpisode() {
        val next = nextEpisode ?: return
        val old = request ?: return
        cancelCountdown()
        saveProgress()
        val series = old.title.substringBeforeLast(" · S", old.title)
        val req = repo.buildRequest(
            StreamType.EPISODE, next.id, SeriesActivity.episodeLabel(series, next), next.image ?: old.icon, next.ext, null, 0, old.parentId,
        ) ?: return
        start(req)
    }

    /** Santé de la chaîne : une lecture en direct est comptée une fois, réussie ou échouée. */
    private fun recordOutcome(state: EngineState) {
        val req = request ?: return
        if (!req.isLive || outcomeRecorded) return
        val ok = when (state) {
            is EngineState.Playing -> true
            is EngineState.Failed -> false
            else -> return
        }
        outcomeRecorded = true
        val startup = graph.stats.session.value?.startupMs ?: 0L
        lifecycleScope.launch { repo.recordChannelOutcome(req.id, ok, startup) }
    }

    // --- Télécommande ----------------------------------------------------------------------

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val live = request?.isLive != false
        // Touches média : valables quel que soit l'état des superpositions.
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> {
                engine.togglePlayPause(); showVodBar(); return true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                engine.setPlaying(true); return true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                engine.setPlaying(false); return true
            }
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                finish(); return true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                engine.seekBy(30_000); showVodBar(); return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                engine.seekBy(-10_000); showVodBar(); return true
            }
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_PAGE_UP -> {
                zap(+1); return true
            }
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_PAGE_DOWN -> {
                zap(-1); return true
            }
            KeyEvent.KEYCODE_LAST_CHANNEL -> {
                backToPrevious(); return true
            }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> {
                if (optionsVisible) hideOptions() else {
                    hidePanel(); showOptions()
                }
                return true
            }
        }
        // Une superposition est ouverte : la navigation au focus fait le travail.
        if (panelVisible || optionsVisible) return super.onKeyDown(keyCode, event)

        // Compte à rebours de l'épisode suivant : OK le lance tout de suite.
        if (countdown > 0 && (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            playNextEpisode()
            return true
        }
        // Chiffres : numéro de chaîne. Un « 0 » seul garde son rôle de retour à la chaîne précédente.
        val digit = when (keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_0
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - KeyEvent.KEYCODE_NUMPAD_0
            else -> -1
        }
        if (live && digit >= 0 && stream != null && !(digit == 0 && digits.isEmpty())) {
            onDigit(digit)
            return true
        }

        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                when {
                    engine.state.value is EngineState.Failed -> engine.retryNow()
                    live && stream != null -> showPanel()
                    else -> {
                        engine.togglePlayPause(); showVodBar()
                    }
                }
                return true
            }
            KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> {
                if (live && previous != null) {
                    backToPrevious(); return true
                }
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (live) zap(+1) else showOptions()
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (live) zap(-1) else showOptions()
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (live) showPanel() else {
                    engine.seekBy(-SeekSteps.stepMs(event.repeatCount)); showVodBar()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (live) showOptions() else {
                    engine.seekBy(SeekSteps.stepMs(event.repeatCount)); showVodBar()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            countdown > 0 -> cancelCountdown()
            panelVisible -> hidePanel()
            optionsVisible -> hideOptions()
            else -> {
                @Suppress("DEPRECATION")
                super.onBackPressed()
            }
        }
    }

    companion object {
        private const val PAGE = 80
        const val EXTRA_TYPE = "type"
        const val EXTRA_ID = "id"
        const val EXTRA_NAME = "name"
        const val EXTRA_ICON = "icon"
        const val EXTRA_EXT = "ext"
        const val EXTRA_RESUME = "resume"
        const val EXTRA_PROMPT = "prompt"
        const val EXTRA_PARENT = "parent"
        private val RESIZE_MODES = intArrayOf(0, 3, 4)
        private val SPEEDS = floatArrayOf(0.75f, 1f, 1.25f, 1.5f, 2f)
        private val SLEEP_MINUTES = intArrayOf(0, 15, 30, 60, 90, 120)
        private const val NEXT_COUNTDOWN_S = 10
        private const val PROGRESS_SAVE_INTERVAL_MS = 15_000L

        /**
         * @param prompt si vrai, un film déjà commencé demande « reprendre ou recommencer » ; si faux,
         * le choix a déjà été fait sur la fiche et [resume] s'applique directement.
         */
        fun intent(
            ctx: Context, type: Int, id: Long, name: String? = null, icon: String? = null, ext: String? = null,
            resume: Boolean = true, prompt: Boolean = true, parentId: Long = 0,
        ) =
            Intent(ctx, PlayerActivity::class.java)
                .putExtra(EXTRA_TYPE, type).putExtra(EXTRA_ID, id).putExtra(EXTRA_RESUME, resume)
                .putExtra(EXTRA_PROMPT, prompt).putExtra(EXTRA_PARENT, parentId)
                .apply {
                    if (name != null) putExtra(EXTRA_NAME, name)
                    if (icon != null) putExtra(EXTRA_ICON, icon)
                    if (ext != null) putExtra(EXTRA_EXT, ext)
                }
    }
}
