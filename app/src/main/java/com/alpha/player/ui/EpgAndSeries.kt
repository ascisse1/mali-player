package com.alpha.player.ui

import android.app.Application
import android.os.Bundle
import android.view.View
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
import com.alpha.player.data.xtream.SeriesInfo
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
                            // Émission en cours : repérée et accompagnée de son avancement.
                            title = if (live) {
                                "● ${p.title}  ·  ${(now - p.startMs) * 100 / (p.endMs - p.startMs).coerceAtLeast(1)} %"
                            } else {
                                p.title
                            },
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
