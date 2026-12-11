package com.alpha.player.ui

import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.alpha.player.R
import com.alpha.player.data.CatalogFilter
import com.alpha.player.data.CatalogQuery
import com.alpha.player.data.CatalogTags
import com.alpha.player.data.db.CategoryEntity
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.xtream.ApiException
import com.alpha.player.databinding.FragmentBrowseBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class BrowseUi(
    val categories: List<CategoryEntity> = emptyList(),
    val locked: Set<String> = emptySet(),
    val selected: String = "",
    val loading: Boolean = true,
    val syncing: Boolean = false,
    val error: ApiException? = null,
    val empty: Boolean = false,
)

class BrowseViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.graph.repo
    private val settings = app.graph.settings

    var type = -1
        private set
    val ui = MutableStateFlow(BrowseUi())

    /** Fenêtre courante du catalogue ; le fragment la reflète dans son adaptateur. */
    val items = ArrayList<StreamEntity>()
    val pages = MutableSharedFlow<Pair<Boolean, List<StreamEntity>>>(extraBufferCapacity = 16)

    private var query = ""

    /** Mode Sport : seules les catégories et chaînes de sport sont proposées. */
    var sportOnly = false
    private var sportCategories: List<String> = emptyList()

    /** Critères Films/Séries ; « français uniquement » est conservé d'une session à l'autre. */
    var filter = CatalogFilter(frenchOnly = settings.frenchOnly)
        private set

    /** Ce que le catalogue permet réellement de filtrer (dépend de ce que le fournisseur envoie). */
    class Facets(val years: List<Int>, val genres: List<String>, val hasActors: Boolean, val frenchCount: Int)

    suspend fun facets(): Facets {
        val dao = repo.dao
        return Facets(dao.years(type), CatalogTags.topGenres(dao.genreFields(type)), dao.countWithActors(type) > 0, dao.countFrench(type))
    }

    fun applyFilter(f: CatalogFilter) {
        if (f == filter) return
        filter = f
        settings.frenchOnly = f.frenchOnly
        reload()
    }

    /** Chaînes dont la dernière lecture réelle a échoué (signalées dans la liste). */
    var failing: Set<Long> = emptySet()
        private set
    private var endReached = false
    private var loadJob: Job? = null

    fun start(type: Int) {
        if (this.type == type) return
        this.type = type
        viewModelScope.launch {
            if (type == StreamType.LIVE) failing = repo.dao.failingChannelIds().toHashSet()
            when {
                repo.dao.count(type) == 0 && settings.lastSync(type) == 0L -> sync()
                // Catalogue chargé avant la version 1.5 : une actualisation le complète (année, genre,
                // acteurs, langue, archives des chaînes).
                !settings.filtersIndexed(type) -> sync()
                else -> reloadCategories()
            }
        }
    }

    /** Relit l'état des chaînes après une lecture ; vrai si la liste des chaînes en échec a changé. */
    suspend fun reloadFailing(): Boolean {
        if (type != StreamType.LIVE) return false
        val fresh = repo.dao.failingChannelIds().toHashSet()
        if (fresh == failing) return false
        failing = fresh
        return true
    }

    private suspend fun reloadCategories() {
        var cats = repo.visibleCategories(type)
        if (sportOnly) {
            cats = cats.filter { CatalogTags.isSport(it.name) }
            sportCategories = cats.map { it.id }
        }
        val locked = repo.dao.lockedCategoryIds(type).toSet()
        ui.value = ui.value.copy(categories = cats, locked = locked, loading = false, syncing = false, error = null)
        select(ui.value.selected.takeIf { id -> id.isEmpty() || cats.any { it.id == id } } ?: "")
    }

    fun refresh() {
        viewModelScope.launch { sync() }
    }

    private suspend fun sync() {
        ui.value = ui.value.copy(syncing = true, error = null)
        try {
            repo.sync(type)
            reloadCategories()
        } catch (e: ApiException) {
            ui.value = ui.value.copy(syncing = false, loading = false, error = e)
        }
    }

    fun isLocked(categoryId: String) = categoryId in ui.value.locked

    /** Catégorie à ouvrir d'emblée (choisie depuis l'accueil) ; appliquée au chargement des catégories. */
    fun preselect(categoryId: String) {
        if (type == -1) ui.value = ui.value.copy(selected = categoryId)
    }

    fun select(categoryId: String) {
        ui.value = ui.value.copy(selected = categoryId)
        reload()
    }

    fun search(text: String) {
        if (text == query) return
        query = text
        reload()
    }

    private fun reload() {
        loadJob?.cancel()
        endReached = false
        loadJob = viewModelScope.launch {
            val page = fetch(0)
            items.clear()
            items.addAll(page)
            endReached = page.size < PAGE
            ui.value = ui.value.copy(empty = page.isEmpty())
            pages.emit(true to page)
        }
    }

    fun loadMore() {
        if (endReached || loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            val page = fetch(items.size)
            items.addAll(page)
            endReached = page.size < PAGE
            pages.emit(false to page)
        }
    }

    private suspend fun fetch(offset: Int): List<StreamEntity> {
        val state = ui.value
        // « Toutes » ne doit jamais révéler le contenu des catégories verrouillées.
        val all = if (type == StreamType.LIVE && !sportOnly) {
            repo.dao.page(type, state.selected, query, !settings.hideAdult, PAGE, offset)
        } else {
            val (sql, args) = CatalogQuery.build(
                type, state.selected, query, !settings.hideAdult,
                if (type == StreamType.LIVE) CatalogFilter() else filter, PAGE, offset,
                if (sportOnly) sportCategories else null,
            )
            repo.dao.pageFiltered(androidx.sqlite.db.SimpleSQLiteQuery(sql, args.toTypedArray()))
        }
        return if (state.selected.isEmpty() && state.locked.isNotEmpty()) all.filterNot { it.categoryId in state.locked } else all
    }

    fun toggleLock(categoryId: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val lock = !isLocked(categoryId)
            repo.setCategoryLocked(type, categoryId, lock)
            ui.value = ui.value.copy(locked = repo.dao.lockedCategoryIds(type).toSet())
            onDone(lock)
        }
    }

    /** Masque une catégorie (réaffichable depuis les paramètres). */
    fun hide(categoryId: String) {
        viewModelScope.launch {
            repo.hideCategory(type, categoryId)
            if (ui.value.selected == categoryId) ui.value = ui.value.copy(selected = "")
            reloadCategories()
        }
    }

    fun toggleFavorite(s: StreamEntity, onDone: (Boolean) -> Unit) {
        viewModelScope.launch { onDone(repo.toggleFavorite(s.type, s.id)) }
    }

    private companion object {
        const val PAGE = 80
    }
}

/** Écrans Live TV / Films / Séries : catégories à gauche, contenus paginés à droite. */
class BrowseFragment : Fragment(R.layout.fragment_browse) {

    private val vm: BrowseViewModel by viewModels()
    private val handler = Handler(Looper.getMainLooper())
    private var pendingSelect: Runnable? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentBrowseBinding.bind(view)
        val type = requireArguments().getInt(ARG_TYPE)
        vm.sportOnly = requireArguments().getBoolean(ARG_SPORT)
        val ctx = requireContext()

        val metrics = resources.displayMetrics
        val contentDp = metrics.widthPixels / metrics.density - 250
        val layoutId: Int
        val span: Int
        if (type == StreamType.LIVE) {
            layoutId = R.layout.item_channel
            span = if (contentDp >= 640) 2 else 1
        } else {
            layoutId = R.layout.item_poster
            span = (contentDp / 132).toInt().coerceIn(3, 8)
        }

        val itemsAdapter = TileAdapter(
            layoutId,
            onClick = { tile -> (tile.ref as? StreamEntity)?.let(::open) },
            onLongClick = { tile ->
                (tile.ref as? StreamEntity)?.let { s ->
                    vm.toggleFavorite(s) { added ->
                        ctx.toast(getString(if (added) R.string.fav_added else R.string.fav_removed))
                    }
                }
            },
        )
        itemsAdapter.onNearEnd = { vm.loadMore() }
        b.items.layoutManager = GridLayoutManager(ctx, span)
        b.items.adapter = itemsAdapter
        b.items.itemAnimator = null
        b.items.setHasFixedSize(true)

        fun choose(id: String) {
            if (id == vm.ui.value.selected) return
            if (vm.isLocked(id)) Dialogs.requirePin(requireActivity()) { vm.select(id) } else vm.select(id)
        }

        var shownCategories: List<CategoryEntity>? = null
        var entered = false
        if (type != StreamType.LIVE) b.hint.setText(R.string.browse_hint_vod)

        // --- Filtres Films / Séries -----------------------------------------------------------
        fun renderFilterButton() {
            val n = vm.filter.activeCount
            b.filters.text = if (n == 0) getString(R.string.filters) else getString(R.string.filters_active, n)
            b.filters.isSelected = n > 0
        }
        val sortLabels = listOf(
            R.string.sort_provider, R.string.sort_recent, R.string.sort_year, R.string.sort_rating, R.string.sort_name,
        ).map { getString(it) }

        fun showFilters() {
            viewLifecycleOwner.lifecycleScope.launch {
                val facets = vm.facets()
                val f = vm.filter
                val none = getString(R.string.filter_unavailable)
                val all = getString(R.string.filter_all)
                fun set(next: CatalogFilter, reopen: Boolean = true) {
                    vm.applyFilter(next)
                    renderFilterButton()
                    if (reopen) showFilters()
                }
                val labels = listOf(
                    getString(R.string.filter_language, if (f.frenchOnly) getString(R.string.filter_french, facets.frenchCount) else all),
                    getString(R.string.filter_year, if (facets.years.isEmpty()) none else if (f.year > 0) f.year.toString() else all),
                    getString(R.string.filter_genre, if (facets.genres.isEmpty()) none else f.genre.ifEmpty { all }),
                    getString(R.string.filter_actor, if (!facets.hasActors) none else f.actor.ifEmpty { all }),
                    getString(R.string.filter_sort, sortLabels[f.sort]),
                    getString(R.string.filter_reset),
                )
                Dialogs.choose(ctx, getString(R.string.filters), labels, -1) { which ->
                    when (which) {
                        0 -> set(f.copy(frenchOnly = !f.frenchOnly))
                        1 -> if (facets.years.isEmpty()) ctx.toast(getString(R.string.filter_unavailable_long)) else {
                            val years = facets.years
                            Dialogs.choose(ctx, getString(R.string.filter_year_title), listOf(all) + years.map { it.toString() }, years.indexOf(f.year) + 1) {
                                set(f.copy(year = if (it == 0) 0 else years[it - 1]))
                            }
                        }
                        2 -> if (facets.genres.isEmpty()) ctx.toast(getString(R.string.filter_unavailable_long)) else {
                            val genres = facets.genres
                            Dialogs.choose(ctx, getString(R.string.filter_genre_title), listOf(all) + genres, genres.indexOf(f.genre) + 1) {
                                set(f.copy(genre = if (it == 0) "" else genres[it - 1]))
                            }
                        }
                        3 -> if (!facets.hasActors) ctx.toast(getString(R.string.filter_unavailable_long)) else {
                            Dialogs.text(ctx, getString(R.string.filter_actor_title), f.actor) { name -> set(f.copy(actor = name)) }
                        }
                        4 -> Dialogs.choose(ctx, getString(R.string.filter_sort_title), sortLabels, f.sort) { set(f.copy(sort = it)) }
                        5 -> set(CatalogFilter(), reopen = false)
                    }
                }
            }
        }
        b.filters.visibility = if (type == StreamType.LIVE) View.GONE else View.VISIBLE
        b.filters.setOnClickListener { showFilters() }
        renderFilterButton()
        var shownLocked: Set<String>? = null
        val categoriesAdapter = TextRowAdapter(
            R.layout.item_category,
            onClick = { row -> choose(row.id) },
            onLongClick = { row ->
                if (row.id.isNotEmpty()) {
                    val lockLabel = getString(if (vm.isLocked(row.id)) R.string.cat_unlock else R.string.cat_lock)
                    Dialogs.choose(ctx, row.title, listOf(lockLabel, getString(R.string.cat_hide)), -1) { which ->
                        when {
                            which == 1 -> Dialogs.confirm(ctx, getString(R.string.cat_hide_confirm, row.title)) {
                                vm.hide(row.id)
                                ctx.toast(getString(R.string.cat_hidden))
                            }
                            !graph.settings.hasPin -> ctx.toast(getString(R.string.pin_required_first))
                            else -> Dialogs.requirePin(requireActivity()) {
                                vm.toggleLock(row.id) { locked ->
                                    ctx.toast(getString(if (locked) R.string.locked else R.string.unlocked))
                                }
                            }
                        }
                    }
                }
            },
            onFocus = { row ->
                // Sélection au focus, temporisée ; les catégories verrouillées exigent un appui OK.
                pendingSelect?.let(handler::removeCallbacks)
                if (!vm.isLocked(row.id)) {
                    pendingSelect = Runnable { choose(row.id) }.also { handler.postDelayed(it, 320) }
                }
            },
        )
        b.categories.layoutManager = LinearLayoutManager(ctx)
        b.categories.adapter = categoriesAdapter
        b.categories.itemAnimator = null

        b.search.doAfterTextChanged { vm.search(it?.toString().orEmpty().trim()) }
        b.search.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_DONE) {
                b.items.requestFocus()
            }
            false
        }
        b.retry.setOnClickListener { vm.refresh() }

        fun StreamEntity.asTile() = if (type == StreamType.LIVE) liveTile(ctx, vm.failing) else tile()

        itemsAdapter.submit(vm.items.map { it.asTile() })

        // Au retour du lecteur : le marqueur « en échec » suit le résultat de la dernière lecture.
        refreshHealth = {
            viewLifecycleOwner.lifecycleScope.launch {
                if (vm.reloadFailing()) {
                    itemsAdapter.items.forEachIndexed { i, old ->
                        val fresh = (old.ref as? StreamEntity)?.asTile() ?: return@forEachIndexed
                        if (fresh != old) {
                            itemsAdapter.items[i] = fresh
                            itemsAdapter.notifyItemChanged(i)
                        }
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            vm.pages.collect { (reset, page) ->
                if (reset) {
                    // La grille est remplacée : si le focus y était, il y revient (sinon il se perdrait).
                    val hadFocus = b.items.hasFocus()
                    itemsAdapter.submit(page.map { it.asTile() })
                    b.items.scrollToPosition(0)
                    if (hadFocus) b.items.post { (b.items.getChildAt(0) ?: b.categories).requestFocus() }
                } else {
                    itemsAdapter.append(page.map { it.asTile() })
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            vm.ui.collect { ui ->
                // La liste n'est reliée que si son contenu change : sinon le focus serait perdu.
                if (ui.categories !== shownCategories || ui.locked != shownLocked) {
                    shownCategories = ui.categories
                    shownLocked = ui.locked
                    val rows = ArrayList<TextRow>(ui.categories.size + 1)
                    rows += TextRow(getString(R.string.browse_all), id = "")
                    ui.categories.mapTo(rows) { TextRow(if (it.id in ui.locked) "🔒 ${it.name}" else it.name, id = it.id) }
                    categoriesAdapter.selectedId = ui.selected
                    categoriesAdapter.submit(rows)
                    // À l'ouverture, le focus va sur les catégories et non sur le champ de recherche
                    // (qui ouvrirait le clavier au premier appui sur OK).
                    if (!entered && ui.categories.isNotEmpty()) {
                        entered = true
                        b.categories.post {
                            if (!b.items.hasFocus() && b.categories.focusedChild == null && b.search.text.isNullOrEmpty()) {
                                val index = rows.indexOfFirst { it.id == ui.selected }.coerceAtLeast(0)
                                (b.categories.findViewHolderForAdapterPosition(index)?.itemView ?: b.categories).requestFocus()
                            }
                        }
                    }
                } else {
                    categoriesAdapter.select(ui.selected)
                }

                b.progress.visibility = if (ui.loading || ui.syncing) View.VISIBLE else View.GONE
                b.retry.visibility = if (ui.error != null) View.VISIBLE else View.GONE
                b.status.text = when {
                    ui.error != null -> ctx.apiMessage(ui.error)
                    ui.syncing -> getString(R.string.browse_sync, graph.repo.sync.value?.count ?: 0)
                    ui.empty && !ui.loading && vm.sportOnly -> getString(R.string.sport_empty)
                    ui.empty && !ui.loading -> getString(R.string.browse_empty)
                    else -> ""
                }
                b.status.visibility = if (b.status.text.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            graph.repo.sync.collect { s ->
                if (s != null && s.running && s.type == type && vm.ui.value.syncing) {
                    b.status.text = getString(R.string.browse_sync, s.count)
                    b.status.visibility = View.VISIBLE
                }
            }
        }
        if (savedInstanceState == null) {
            requireArguments().getString(ARG_CATEGORY)?.let(vm::preselect)
            requireArguments().getString(ARG_QUERY)?.takeIf { it.isNotBlank() }?.let { b.search.setText(it) }
        }
        vm.start(type)
    }

    private fun open(s: StreamEntity) {
        val ctx = requireContext()
        when (s.type) {
            StreamType.SERIES -> startActivity(SeriesActivity.intent(ctx, s.id, s.name, s.icon))
            StreamType.VOD -> startActivity(DetailActivity.intent(ctx, s.id))
            else -> startActivity(PlayerActivity.intent(ctx, s.type, s.id))
        }
    }

    private var refreshHealth: (() -> Unit)? = null

    override fun onStart() {
        super.onStart()
        refreshHealth?.invoke()
    }

    override fun onDestroyView() {
        refreshHealth = null
        super.onDestroyView()
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val ARG_TYPE = "type"
private const val ARG_QUERY = "query"
        private const val ARG_CATEGORY = "category"
        private const val ARG_SPORT = "sport"
        fun create(type: Int, query: String? = null, category: String? = null, sport: Boolean = false) = BrowseFragment().apply {
            arguments = bundleOf(ARG_TYPE to type, ARG_QUERY to query, ARG_CATEGORY to category, ARG_SPORT to sport)
        }
    }
}
