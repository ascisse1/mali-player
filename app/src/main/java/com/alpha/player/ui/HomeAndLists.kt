package com.alpha.player.ui

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.alpha.player.R
import com.alpha.player.data.db.HistoryEntity
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.xtream.ApiException
import com.alpha.player.databinding.FragmentHomeBinding
import com.alpha.player.databinding.FragmentListBinding
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Ouvre un élément en respectant le contrôle parental (catégorie verrouillée => PIN). */
fun Activity.openTile(tile: Tile) {
    when (val ref = tile.ref) {
        is StreamEntity -> {
            val go = {
                when (ref.type) {
                    StreamType.SERIES -> startActivity(SeriesActivity.intent(this, ref.id, ref.name, ref.icon))
                    StreamType.VOD -> startActivity(DetailActivity.intent(this, ref.id))
                    else -> startActivity(PlayerActivity.intent(this, ref.type, ref.id))
                }
            }
            (this as androidx.lifecycle.LifecycleOwner).lifecycleScope.launch {
                val locked = graph.repo.dao.lockedCategoryIds(ref.type)
                if (ref.categoryId in locked) Dialogs.requirePin(this@openTile) { go() } else go()
            }
        }
        is HistoryEntity -> startActivity(
            PlayerActivity.intent(this, ref.type, ref.id, ref.name, ref.icon, ref.ext, resume = true, parentId = ref.parentId),
        )
    }
}

data class HomeUi(
    val account: String = "",
    val counts: IntArray = IntArray(3),
    /** Rangées de l'accueil : titre, type de carte (vrai = affiche), contenu. */
    val rows: List<HomeRow> = emptyList(),
    val update: String = "",
    val hasLastChannel: Boolean = false,
    val categories: List<Pair<String, String>> = emptyList(),
    val syncing: Boolean = false,
    val message: String? = null,
)

data class HomeRow(val title: Int, val posters: Boolean, val tiles: List<Tile>)

class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    private val repo = graph.repo
    val ui = MutableStateFlow(HomeUi())
    private var autoSynced = false

    fun load() {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val s = graph.settings
            val account = if (repo.isXtream) {
                if (s.accountExpirySec > 0) {
                    val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(s.accountExpirySec * 1000))
                    ctx.getString(R.string.home_account_xtream, date, s.accountMaxConnections)
                } else {
                    ctx.getString(R.string.home_account_noexp, s.accountMaxConnections)
                }
            } else {
                ctx.getString(R.string.home_account_m3u)
            }
            val dao = repo.dao
            val showAdult = !s.hideAdult
            val counts = intArrayOf(dao.count(StreamType.LIVE), dao.count(StreamType.VOD), dao.count(StreamType.SERIES))
            // Compte tout juste ajouté : son catalogue est chargé dès l'arrivée sur l'accueil.
            if (counts.sum() == 0 && s.lastSync(StreamType.LIVE) == 0L && !autoSynced) {
                autoSynced = true
                refreshCatalog()
                return@launch
            }
            val locked = HashSet<Pair<Int, String>>()
            for (t in 0..2) dao.lockedCategoryIds(t).forEach { locked += t to it }
            fun List<StreamEntity>.open() = filterNot { (it.type to it.categoryId) in locked }.map { it.tile() }
            val rows = ArrayList<HomeRow>()
            dao.inProgress(20).map { it.tile() }.takeIf { it.isNotEmpty() }?.let { rows += HomeRow(R.string.row_resume, true, it) }
            dao.recentLive(12).mapNotNull { dao.stream(StreamType.LIVE, it) }.filter { showAdult || !it.adult }.open()
                .takeIf { it.isNotEmpty() }?.let { rows += HomeRow(R.string.row_recent_channels, false, it) }
            dao.favorites(StreamType.LIVE, showAdult, 20, 0).open().takeIf { it.isNotEmpty() }?.let { rows += HomeRow(R.string.row_fav_channels, false, it) }
            (dao.favorites(StreamType.VOD, showAdult, 20, 0) + dao.favorites(StreamType.SERIES, showAdult, 20, 0)).open()
                .takeIf { it.isNotEmpty() }?.let { rows += HomeRow(R.string.row_my_list, true, it) }
            dao.recentlyAdded(StreamType.VOD, showAdult, 20).open().takeIf { it.isNotEmpty() }?.let { rows += HomeRow(R.string.row_new_movies, true, it) }
            dao.recentlyAdded(StreamType.SERIES, showAdult, 20).open().takeIf { it.isNotEmpty() }?.let { rows += HomeRow(R.string.row_new_series, true, it) }
            val newer = s.availableVersion.takeIf { it.isNotEmpty() && com.alpha.player.core.VersionCompare.isNewer(it, com.alpha.player.BuildConfig.VERSION_NAME) }
            ui.value = ui.value.copy(
                account = account,
                counts = counts,
                rows = rows,
                update = newer.orEmpty(),
                hasLastChannel = s.lastChannelId > 0 && dao.stream(StreamType.LIVE, s.lastChannelId) != null,
                categories = repo.visibleCategories(StreamType.LIVE).take(14).map { it.id to it.name },
            )
        }
    }

    /** Actualisation manuelle : chaînes, puis films et séries s'ils ont déjà été chargés une fois. */
    fun refreshCatalog() {
        if (ui.value.syncing) return
        ui.value = ui.value.copy(syncing = true, message = null)
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val message = try {
                var total = repo.sync(StreamType.LIVE)
                if (repo.isXtream) {
                    for (t in listOf(StreamType.VOD, StreamType.SERIES)) {
                        if (graph.settings.lastSync(t) > 0) total += repo.sync(t)
                    }
                }
                ctx.getString(R.string.sync_done, total)
            } catch (e: ApiException) {
                ctx.apiMessage(e)
            }
            ui.value = ui.value.copy(syncing = false, message = message)
            load()
        }
    }
}

/** Écran 2 — Accueil. */
class HomeFragment : Fragment(R.layout.fragment_home) {
    private val vm: HomeViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentHomeBinding.bind(view)
        val ctx = requireContext()
        val open: (Tile) -> Unit = { requireActivity().openTile(it) }
        b.update.setOnClickListener { UpdateUi.run(requireActivity() as androidx.appcompat.app.AppCompatActivity) }

        b.resumeLast.setOnClickListener {
            val id = graph.settings.lastChannelId
            if (id > 0) startActivity(PlayerActivity.intent(ctx, StreamType.LIVE, id))
        }
        b.refresh.setOnClickListener { vm.refreshCatalog() }
        b.homeSearch.setOnEditorActionListener { v, actionId, event ->
            val enter = event?.keyCode == android.view.KeyEvent.KEYCODE_ENTER && event.action == android.view.KeyEvent.ACTION_DOWN
            val text = v.text.toString().trim()
            if ((actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH || enter) && text.isNotEmpty()) {
                (activity as? MainActivity)?.openSearch(text)
                true
            } else {
                false
            }
        }
        var shownCategories: List<Pair<String, String>>? = null
        var shownRows: List<HomeRow>? = null

        viewLifecycleOwner.lifecycleScope.launch {
            vm.ui.collect { ui ->
                b.account.text = ui.account
                b.counts.text = getString(R.string.home_counts, ui.counts[0], ui.counts[1], ui.counts[2])
                b.resumeLast.visibility = if (ui.hasLastChannel) View.VISIBLE else View.GONE
                b.refresh.isEnabled = !ui.syncing
                b.progress.visibility = if (ui.syncing) View.VISIBLE else View.GONE
                b.message.text = ui.message.orEmpty()
                if (ui.categories != shownCategories) {
                    shownCategories = ui.categories
                    b.categoryChips.removeAllViews()
                    for ((id, name) in ui.categories) {
                        val chip = layoutInflater.inflate(R.layout.item_chip, b.categoryChips, false) as android.widget.TextView
                        chip.text = name
                        chip.setOnClickListener { (activity as? MainActivity)?.openLive(category = id) }
                        b.categoryChips.addView(chip)
                    }
                    b.categoriesTitle.visibility = if (ui.categories.isEmpty()) View.GONE else View.VISIBLE
                }
                b.update.visibility = if (ui.update.isEmpty()) View.GONE else View.VISIBLE
                b.update.text = getString(R.string.update_available_short, ui.update)
                // Les rangées ne sont reconstruites que si leur contenu a changé (le focus est préservé).
                if (ui.rows != shownRows) {
                    shownRows = ui.rows
                    b.rows.removeAllViews()
                    for (row in ui.rows) {
                        val v = layoutInflater.inflate(R.layout.item_showcase_row, b.rows, false)
                        v.findViewById<android.widget.TextView>(R.id.title).apply {
                            setText(row.title)
                            (layoutParams as ViewGroup.MarginLayoutParams).marginStart = 0
                        }
                        val list = v.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.rowList)
                        list.setPadding(0, 0, 0, 0)
                        if (!row.posters) list.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                        list.layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
                        list.itemAnimator = null
                        list.adapter = TileAdapter(
                            if (row.posters) R.layout.item_poster_card else R.layout.item_card,
                            onClick = open,
                            focusScale = if (row.posters) 1.07f else 1.05f,
                        ).also { it.submit(row.tiles) }
                        b.rows.addView(v)
                    }
                    b.rowsEmpty.visibility = if (ui.rows.isEmpty() && !ui.syncing) View.VISIBLE else View.GONE
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.load()
    }
}

class ListViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = app.graph
    val tiles = MutableStateFlow<List<Tile>?>(null)

    fun load(mode: Int) {
        viewModelScope.launch {
            val dao = graph.repo.dao
            tiles.value = if (mode == ListFragment.FAVORITES) {
                dao.favorites(-1, !graph.settings.hideAdult, 500, 0).map { it.tile() }
            } else {
                dao.history(200, 0).map { it.tile() }
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            graph.repo.dao.clearHistory()
            load(ListFragment.HISTORY)
        }
    }

    fun removeFavorite(tile: Tile) {
        viewModelScope.launch {
            graph.repo.dao.deleteFavorite(tile.type, tile.id)
            load(ListFragment.FAVORITES)
        }
    }
}

/** Écrans 6 et 7 — Favoris et Historique. */
class ListFragment : Fragment(R.layout.fragment_list) {
    private val vm: ListViewModel by viewModels()
    private val mode get() = requireArguments().getInt(ARG_MODE)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentListBinding.bind(view)
        val ctx = requireContext()
        val favorites = mode == FAVORITES
        val adapter = TileAdapter(
            R.layout.item_channel,
            onClick = { requireActivity().openTile(it) },
            onLongClick = { tile ->
                if (favorites) {
                    vm.removeFavorite(tile)
                    ctx.toast(getString(R.string.fav_removed))
                }
            },
        )
        val metrics = resources.displayMetrics
        val span = if (metrics.widthPixels / metrics.density - 220 >= 640) 2 else 1
        b.list.layoutManager = GridLayoutManager(ctx, span)
        b.list.adapter = adapter
        b.list.itemAnimator = null
        b.title.setText(if (favorites) R.string.nav_favorites else R.string.nav_history)
        b.action.visibility = if (favorites) View.GONE else View.VISIBLE
        b.action.setText(R.string.history_clear)
        b.action.setOnClickListener { Dialogs.confirm(ctx, getString(R.string.history_clear)) { vm.clearHistory() } }
        b.hint.setText(if (favorites) R.string.favorites_hint else R.string.history_hint)

        viewLifecycleOwner.lifecycleScope.launch {
            vm.tiles.collect { tiles ->
                if (tiles != null) {
                    adapter.submit(tiles)
                    b.empty.visibility = if (tiles.isEmpty()) View.VISIBLE else View.GONE
                    b.empty.setText(if (favorites) R.string.favorites_empty else R.string.history_empty)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.load(mode)
    }

    companion object {
        const val FAVORITES = 0
        const val HISTORY = 1
        private const val ARG_MODE = "mode"
        fun create(mode: Int) = ListFragment().apply { arguments = bundleOf(ARG_MODE to mode) }
    }
}
