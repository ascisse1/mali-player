package com.alpha.player.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.alpha.player.R
import com.alpha.player.data.db.CategoryEntity
import com.alpha.player.data.db.EpgEntity
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.xtream.ApiException
import com.alpha.player.data.xtream.Episode
import com.alpha.player.data.xtream.SeriesInfo
import com.alpha.player.databinding.ActivitySeriesBinding
import com.alpha.player.databinding.FragmentEpgBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class EpgUi(
    val supported: Boolean = true,
    val categories: List<CategoryEntity> = emptyList(),
    val category: CategoryEntity? = null,
    val channels: List<StreamEntity> = emptyList(),
    val channel: StreamEntity? = null,
    val programs: List<EpgEntity>? = null,
)

class EpgViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    private val repo = graph.repo
    val ui = MutableStateFlow(EpgUi(supported = repo.isXtream))
    private var epgJob: Job? = null

    init {
        if (repo.isXtream) {
            viewModelScope.launch {
                val locked = repo.dao.lockedCategoryIds(StreamType.LIVE).toSet()
                val cats = repo.visibleCategories(StreamType.LIVE).filterNot { it.id in locked }
                ui.value = ui.value.copy(categories = cats)
                cats.firstOrNull()?.let { pickCategory(it) }
            }
        }
    }

    fun pickCategory(c: CategoryEntity) {
        viewModelScope.launch {
            val channels = repo.dao.page(StreamType.LIVE, c.id, "", !graph.settings.hideAdult, 300, 0)
            ui.value = ui.value.copy(category = c, channels = channels, channel = null, programs = null)
        }
    }

    /** Le guide d'une chaîne n'est demandé qu'après 450 ms de focus stable : pas de rafale de requêtes. */
    fun focusChannel(s: StreamEntity) {
        if (ui.value.channel?.id == s.id) return
        epgJob?.cancel()
        ui.value = ui.value.copy(channel = s, programs = null)
        epgJob = viewModelScope.launch {
            delay(450)
            val programs = repo.epg(s.id, 12)
            if (ui.value.channel?.id == s.id) ui.value = ui.value.copy(programs = programs)
        }
    }
}

/** Écran 4 — Guide EPG (chaînes à gauche, programmes de la chaîne ciblée à droite). */
class EpgFragment : Fragment(R.layout.fragment_epg) {
    private val vm: EpgViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentEpgBinding.bind(view)
        val ctx = requireContext()
        val time = SimpleDateFormat("EEE HH:mm", Locale.getDefault())
        val hour = SimpleDateFormat("HH:mm", Locale.getDefault())

        val channelsAdapter = TileAdapter(
            R.layout.item_channel,
            onClick = { tile -> startActivity(PlayerActivity.intent(ctx, tile.type, tile.id)) },
            onFocus = { tile -> (tile.ref as? StreamEntity)?.let(vm::focusChannel) },
        )
        b.channels.layoutManager = LinearLayoutManager(ctx)
        b.channels.adapter = channelsAdapter
        b.channels.itemAnimator = null

        val programsAdapter = TextRowAdapter(R.layout.item_program, onClick = {})
        b.programs.layoutManager = LinearLayoutManager(ctx)
        b.programs.adapter = programsAdapter

        b.category.setOnClickListener {
            val cats = vm.ui.value.categories
            if (cats.isNotEmpty()) {
                Dialogs.choose(ctx, getString(R.string.nav_live), cats.map { it.name }, cats.indexOf(vm.ui.value.category)) {
                    vm.pickCategory(cats[it])
                }
            }
        }

        var shownChannels: List<StreamEntity>? = null
        viewLifecycleOwner.lifecycleScope.launch {
            vm.ui.collect { ui ->
                if (!ui.supported) {
                    b.category.visibility = View.GONE
                    b.message.visibility = View.VISIBLE
                    b.message.setText(R.string.epg_m3u)
                    return@collect
                }
                b.category.text = getString(R.string.epg_category, ui.category?.name ?: "—")
                if (ui.channels !== shownChannels) {
                    shownChannels = ui.channels
                    channelsAdapter.submit(ui.channels.map { it.tile() })
                }
                b.channelTitle.text = ui.channel?.name.orEmpty()
                val programs = ui.programs
                val now = System.currentTimeMillis()
                programsAdapter.submit(
                    programs.orEmpty().map { p ->
                        val live = p.startMs <= now && p.endMs > now
                        TextRow(
                            title = (if (live) "● " else "") + p.title,
                            value = "${time.format(Date(p.startMs))} – ${hour.format(Date(p.endMs))}" +
                                (p.description?.let { "\n$it" } ?: ""),
                        )
                    },
                )
                b.message.visibility = if (ui.channel != null && programs != null && programs.isEmpty()) View.VISIBLE else View.GONE
                b.message.setText(R.string.epg_none)
                b.progress.visibility = if (ui.channel != null && programs == null) View.VISIBLE else View.GONE
            }
        }
    }
}

sealed class SeriesUi {
    data object Loading : SeriesUi()
    data class Failed(val error: ApiException) : SeriesUi()
    data class Ready(val info: SeriesInfo, val seasons: List<Int>, val season: Int) : SeriesUi()
}

class SeriesViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.graph.repo
    val ui = MutableStateFlow<SeriesUi>(SeriesUi.Loading)
    private var loadedId = -1L

    fun load(seriesId: Long) {
        if (loadedId == seriesId) return
        loadedId = seriesId
        viewModelScope.launch {
            ui.value = try {
                val info = repo.seriesInfo(seriesId)
                val seasons = info.episodes.map { it.season }.distinct().sorted()
                SeriesUi.Ready(info, seasons, seasons.firstOrNull() ?: 0)
            } catch (e: ApiException) {
                loadedId = -1
                SeriesUi.Failed(e)
            }
        }
    }

    fun pickSeason(season: Int) {
        (ui.value as? SeriesUi.Ready)?.let { ui.value = it.copy(season = season) }
    }
}

/** Écran 9 (détail) — saisons et épisodes d'une série, chargés à la demande. */
class SeriesActivity : AppCompatActivity() {
    private val vm: SeriesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivitySeriesBinding.inflate(layoutInflater)
        setContentView(b.root)
        val seriesId = intent.getLongExtra(EXTRA_ID, -1)
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val icon = intent.getStringExtra(EXTRA_ICON)
        b.title.text = name

        val seasonsAdapter = TextRowAdapter(R.layout.item_category, onClick = { row -> vm.pickSeason(row.id.toInt()) })
        b.seasons.layoutManager = LinearLayoutManager(this)
        b.seasons.adapter = seasonsAdapter

        val episodesAdapter = TextRowAdapter(R.layout.item_program, onClick = { row ->
            (row.ref as? Episode)?.let { ep ->
                val label = "$name · S%02dE%02d".format(ep.season, ep.number)
                startActivity(PlayerActivity.intent(this, StreamType.EPISODE, ep.id, label, ep.image ?: icon, ep.ext))
            }
        })
        b.episodes.layoutManager = LinearLayoutManager(this)
        b.episodes.adapter = episodesAdapter

        var shownSeasons: List<Int>? = null
        lifecycleScope.launch {
            vm.ui.collect { ui ->
                b.progress.visibility = if (ui is SeriesUi.Loading) View.VISIBLE else View.GONE
                when (ui) {
                    is SeriesUi.Failed -> b.plot.text = apiMessage(ui.error)
                    is SeriesUi.Ready -> {
                        b.plot.text = ui.info.plot?.takeIf { it.isNotBlank() }
                            ?: if (ui.info.episodes.isEmpty()) getString(R.string.series_empty) else ""
                        if (ui.seasons !== shownSeasons) {
                            shownSeasons = ui.seasons
                            seasonsAdapter.selectedId = ui.season.toString()
                            seasonsAdapter.submit(ui.seasons.map { TextRow(getString(R.string.season, it), id = it.toString()) })
                            b.seasons.post { b.seasons.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus() }
                        } else {
                            seasonsAdapter.select(ui.season.toString())
                        }
                        episodesAdapter.submit(
                            ui.info.episodes.filter { it.season == ui.season }.map { ep ->
                                TextRow(
                                    title = "${ep.number}. ${ep.title}",
                                    value = listOfNotNull(
                                        ep.durationSecs?.takeIf { it > 0 }?.let { formatDuration(it * 1000) },
                                        ep.plot?.takeIf { it.isNotBlank() },
                                    ).joinToString(" — ").ifEmpty { null },
                                    ref = ep,
                                )
                            },
                        )
                    }
                    else -> Unit
                }
            }
        }
        vm.load(seriesId)
    }

    companion object {
        private const val EXTRA_ID = "id"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_ICON = "icon"
        fun intent(ctx: Context, id: Long, name: String, icon: String?) =
            Intent(ctx, SeriesActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_NAME, name).putExtra(EXTRA_ICON, icon)
    }
}
