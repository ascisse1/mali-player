package com.alpha.player.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import coil.load
import com.alpha.player.R
import com.alpha.player.data.db.HistoryEntity
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.xtream.Episode
import com.alpha.player.databinding.ActivityDetailBinding
import com.alpha.player.player.EpisodeOrder
import kotlinx.coroutines.launch

private fun metaLine(vararg parts: String?) = parts.filterNot { it.isNullOrBlank() }.joinToString("  ·  ")

/** Fiche d'un film : affiche, résumé, puis Lire / Reprendre, Recommencer, Ma liste. */
class DetailActivity : AppCompatActivity() {

    private lateinit var b: ActivityDetailBinding
    private var stream: StreamEntity? = null
    private var favorite = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(b.root)
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val repo = graph.repo

        b.play.setOnClickListener { play(resume = true) }
        b.restart.setOnClickListener { play(resume = false) }
        b.favorite.setOnClickListener {
            val s = stream ?: return@setOnClickListener
            lifecycleScope.launch {
                favorite = repo.toggleFavorite(s.type, s.id)
                renderFavorite()
            }
        }
        b.play.requestFocus()

        lifecycleScope.launch {
            val s = repo.dao.stream(StreamType.VOD, id)
            if (s == null) {
                toast(getString(R.string.err_not_found))
                finish()
                return@launch
            }
            stream = s
            b.title.text = s.name
            b.meta.text = metaLine(s.rating?.let { "★ $it" })
            if (!s.icon.isNullOrBlank()) b.backdrop.load(s.icon)
            favorite = repo.dao.isFavorite(s.type, s.id)
            renderFavorite()
            renderProgress()

            // Résumé et distribution : demandés une seule fois, à l'ouverture de la fiche.
            b.progress.visibility = View.VISIBLE
            val info = repo.vodInfo(id)
            b.progress.visibility = View.GONE
            if (info != null) {
                TrailerUi.bind(this@DetailActivity, b.trailer, info.trailer)
                b.meta.text = metaLine(
                    info.year,
                    info.durationSecs?.let { formatDuration(it * 1000) },
                    (info.rating ?: s.rating)?.let { "★ $it" },
                    info.genre,
                )
                b.plot.text = info.plot.orEmpty()
                b.cast.text = metaLine(
                    info.cast?.let { getString(R.string.detail_cast, it) },
                    info.director?.let { getString(R.string.detail_director, it) },
                )
                (info.backdrop ?: info.cover)?.let { url ->
                    val current = b.backdrop.drawable
                    b.backdrop.load(url) {
                        placeholder(current)
                        error(current)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (stream != null) lifecycleScope.launch { renderProgress() }
    }

    private suspend fun renderProgress() {
        val s = stream ?: return
        val h = graph.repo.dao.historyItem(s.type, s.id)
        val resumable = h != null && h.positionMs > 60_000 && !EpisodeOrder.finished(h.positionMs, h.durationMs)
        b.play.text = if (resumable) getString(R.string.detail_resume, formatDuration(h!!.positionMs)) else getString(R.string.detail_play)
        b.restart.visibility = if (resumable) View.VISIBLE else View.GONE
    }

    private fun renderFavorite() {
        b.favorite.setText(if (favorite) R.string.detail_list_remove else R.string.detail_list_add)
    }

    private fun play(resume: Boolean) {
        val s = stream ?: return
        startActivity(PlayerActivity.intent(this, s.type, s.id, resume = resume, prompt = false))
    }

    companion object {
        private const val EXTRA_ID = "id"
        fun intent(ctx: Context, id: Long) = Intent(ctx, DetailActivity::class.java).putExtra(EXTRA_ID, id)
    }
}

/** Fiche d'une série : même présentation, avec les saisons et les épisodes (chargés à la demande). */
class SeriesActivity : AppCompatActivity() {
    private val vm: SeriesViewModel by viewModels()
    private lateinit var b: ActivityDetailBinding
    private var seriesId = -1L
    private var name = ""
    private var icon: String? = null
    private var favorite = false
    private var episodes: List<Episode> = emptyList()
    private var watched: Map<Long, HistoryEntity> = emptyMap()
    private var upNext: Episode? = null
    private var shownSeason: Int? = null

    private val episodesAdapter = TileAdapter(R.layout.item_episode, onClick = { tile -> (tile.ref as? Episode)?.let { play(it, prompt = true) } })

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(b.root)
        seriesId = intent.getLongExtra(EXTRA_ID, -1)
        name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        icon = intent.getStringExtra(EXTRA_ICON)
        b.title.text = name
        if (!icon.isNullOrBlank()) b.backdrop.load(icon)
        b.plot.maxLines = 3
        b.cast.visibility = View.GONE
        b.restart.visibility = View.GONE
        b.play.isEnabled = false
        b.seasonsScroll.visibility = View.VISIBLE
        b.episodes.visibility = View.VISIBLE
        b.episodes.layoutManager = LinearLayoutManager(this)
        b.episodes.adapter = episodesAdapter
        b.episodes.itemAnimator = null

        b.play.setOnClickListener { upNext?.let { play(it, prompt = false) } }
        b.favorite.setOnClickListener {
            lifecycleScope.launch {
                favorite = graph.repo.toggleFavorite(StreamType.SERIES, seriesId)
                renderFavorite()
            }
        }
        lifecycleScope.launch {
            favorite = graph.repo.dao.isFavorite(StreamType.SERIES, seriesId)
            renderFavorite()
        }

        lifecycleScope.launch {
            vm.ui.collect { ui ->
                b.progress.visibility = if (ui is SeriesUi.Loading) View.VISIBLE else View.GONE
                when (ui) {
                    is SeriesUi.Failed -> b.plot.text = apiMessage(ui.error)
                    is SeriesUi.Ready -> {
                        val info = ui.info
                        TrailerUi.bind(this@SeriesActivity, b.trailer, info.trailer)
                        episodes = info.episodes
                        b.plot.text = info.plot?.takeIf { it.isNotBlank() }
                            ?: if (episodes.isEmpty()) getString(R.string.series_empty) else ""
                        b.meta.text = metaLine(
                            info.year,
                            getString(R.string.detail_seasons, ui.seasons.size),
                            info.rating?.let { "★ $it" },
                            info.genre,
                        )
                        (info.backdrop ?: info.cover)?.takeIf { it.isNotBlank() }?.let { b.backdrop.load(it) }
                        if (b.seasons.childCount == 0) buildSeasons(ui.seasons)
                        markSeason(ui.season)
                        refreshProgress(ui.season, force = shownSeason != ui.season)
                    }
                    else -> Unit
                }
            }
        }
        vm.load(seriesId)
        b.favorite.requestFocus()
    }

    override fun onStart() {
        super.onStart()
        (vm.ui.value as? SeriesUi.Ready)?.let { refreshProgress(it.season, force = true) }
    }

    private var playFocused = false

    private fun buildSeasons(seasons: List<Int>) {
        for (season in seasons) {
            val chip = layoutInflater.inflate(R.layout.item_chip, b.seasons, false) as TextView
            chip.text = getString(R.string.season, season)
            chip.tag = season
            chip.setOnClickListener { vm.pickSeason(season) }
            b.seasons.addView(chip)
        }
    }

    private fun markSeason(season: Int) {
        for (i in 0 until b.seasons.childCount) b.seasons.getChildAt(i).let { it.isSelected = it.tag == season }
    }

    /** Relit l'avancement des épisodes (au retour du lecteur) et met à jour le bouton principal. */
    private fun refreshProgress(season: Int, force: Boolean) {
        lifecycleScope.launch {
            val dao = graph.repo.dao
            val fresh = dao.episodesWatched(seriesId).associateBy { it.id }
            val last = dao.lastEpisodeOf(seriesId)
            upNext = EpisodeOrder.upNext(
                episodes, last?.id, last != null && EpisodeOrder.finished(last.positionMs, last.durationMs),
            ) { it.id }
            val next = upNext
            b.play.isEnabled = next != null
            if (next != null) {
                val code = "S%02dE%02d".format(next.season, next.number)
                b.play.text = getString(if (last != null) R.string.detail_resume_episode else R.string.detail_play_episode, code)
                // À l'ouverture de la fiche, le bouton de lecture reçoit le focus (une seule fois).
                if (!playFocused) {
                    playFocused = true
                    b.play.requestFocus()
                }
            }
            if (!force && fresh == watched) return@launch
            watched = fresh
            shownSeason = season
            episodesAdapter.submit(
                episodes.filter { it.season == season }.map { ep ->
                    val h = watched[ep.id]
                    Tile(
                        StreamType.EPISODE, ep.id, "${ep.number}. ${ep.title}", ep.image ?: icon,
                        subtitle = listOfNotNull(
                            ep.durationSecs?.takeIf { it > 0 }?.let { formatDuration(it * 1000) },
                            ep.plot?.takeIf { it.isNotBlank() },
                        ).joinToString(" — ").ifEmpty { null },
                        ref = ep,
                        progress = if (h != null && h.durationMs > 0) (h.positionMs * 100 / h.durationMs).toInt().coerceIn(1, 100) else -1,
                    )
                },
            )
        }
    }

    private fun renderFavorite() {
        b.favorite.setText(if (favorite) R.string.detail_list_remove else R.string.detail_list_add)
    }

    private fun play(ep: Episode, prompt: Boolean) {
        startActivity(
            PlayerActivity.intent(
                this, StreamType.EPISODE, ep.id, episodeLabel(name, ep), ep.image ?: icon, ep.ext,
                prompt = prompt, parentId = seriesId,
            ),
        )
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_ICON = "icon"
        fun intent(ctx: Context, id: Long, name: String, icon: String?) =
            Intent(ctx, SeriesActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_NAME, name).putExtra(EXTRA_ICON, icon)

        fun episodeLabel(series: String, ep: Episode) = "$series · S%02dE%02d".format(ep.season, ep.number)
    }
}

/** Bande-annonce : le bouton n'apparaît que si le fournisseur en référence une ; elle s'ouvre dans YouTube. */
object TrailerUi {
    fun bind(activity: AppCompatActivity, button: android.widget.Button, trailer: String?) {
        val id = com.alpha.player.data.CatalogTags.trailerId(trailer)
        button.visibility = if (id == null) View.GONE else View.VISIBLE
        if (id == null) return
        button.setOnClickListener {
            val app = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("vnd.youtube:$id"))
            val web = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/watch?v=$id"))
            try {
                activity.startActivity(app)
            } catch (_: android.content.ActivityNotFoundException) {
                try {
                    activity.startActivity(web)
                } catch (_: android.content.ActivityNotFoundException) {
                    activity.toast(activity.getString(R.string.detail_trailer_no_app))
                }
            }
        }
    }
}
