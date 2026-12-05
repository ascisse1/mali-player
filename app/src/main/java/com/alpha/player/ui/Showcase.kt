package com.alpha.player.ui

import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.dispose
import coil.load
import com.alpha.player.R
import com.alpha.player.data.db.HistoryEntity
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.xtream.ApiException
import com.alpha.player.databinding.FragmentShowcaseBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Une rangée horizontale de la vitrine. Son contenu est chargé par pages, à l'affichage seulement. */
class ShowRow(
    val id: String,
    val title: String,
    val locked: Boolean,
    val load: suspend (offset: Int) -> List<Tile>,
) {
    val tiles = ArrayList<Tile>()
    var loaded = false
    var end = false
    var loading = false
    var unlocked = false
    var scroll: Parcelable? = null

    /** Rangée personnelle (reprise, ma liste) : contenu fourni d'un bloc. */
    fun fill(list: List<Tile>) {
        tiles.clear()
        tiles.addAll(list)
        loaded = true
        end = true
    }
}

data class ShowcaseUi(
    val rows: List<ShowRow> = emptyList(),
    val loading: Boolean = true,
    val syncing: Boolean = false,
    val error: ApiException? = null,
)

class ShowcaseViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.graph.repo
    private val settings = app.graph.settings

    var type = -1
        private set
    val ui = MutableStateFlow(ShowcaseUi())

    /** Identifiants des rangées dont le contenu vient de changer (retour du lecteur). */
    val changed = MutableSharedFlow<String>(extraBufferCapacity = 8)
    var categoryNames: Map<String, String> = emptyMap()
        private set

    /** Titre mis en avant en haut de l'écran : conservé quand la vue est reconstruite. */
    var hero: Tile? = null

    fun start(type: Int) {
        if (this.type == type) {
            refreshPersonal()
            return
        }
        this.type = type
        viewModelScope.launch {
            if (repo.dao.count(type) == 0 && settings.lastSync(type) == 0L) sync() else build()
        }
    }

    fun refresh() {
        viewModelScope.launch { sync() }
    }

    private suspend fun sync() {
        ui.value = ui.value.copy(syncing = true, error = null)
        try {
            repo.sync(type)
            build()
        } catch (e: ApiException) {
            ui.value = ui.value.copy(syncing = false, loading = false, error = e)
        }
    }

    private fun str(id: Int) = getApplication<Application>().getString(id)

    private suspend fun personal(locked: Set<String>): List<Pair<ShowRow, List<Tile>>> {
        val dao = repo.dao
        val showAdult = !settings.hideAdult
        val out = ArrayList<Pair<ShowRow, List<Tile>>>()
        val historyType = if (type == StreamType.VOD) StreamType.VOD else StreamType.EPISODE
        val resume = dao.inProgress(40).filter { it.type == historyType }.map { it.tile() }
        if (resume.isNotEmpty()) out += ShowRow(ROW_RESUME, str(R.string.row_resume), false) { emptyList() } to resume
        val favorites = dao.favorites(type, showAdult, 80, 0).filterNot { it.categoryId in locked }.map { it.tile() }
        if (favorites.isNotEmpty()) out += ShowRow(ROW_LIST, str(R.string.row_my_list), false) { emptyList() } to favorites
        val recent = dao.recentlyAdded(type, showAdult, 40).filterNot { it.categoryId in locked }.map { it.tile() }
        if (recent.isNotEmpty()) out += ShowRow(ROW_NEW, str(R.string.row_new), false) { emptyList() } to recent
        return out
    }

    private suspend fun build() {
        val dao = repo.dao
        val showAdult = !settings.hideAdult
        val locked = dao.lockedCategoryIds(type).toSet()
        val rows = ArrayList<ShowRow>()
        for ((row, tiles) in personal(locked)) {
            row.fill(tiles)
            rows += row
        }
        val categories = repo.visibleCategories(type)
        categoryNames = categories.associate { it.id to it.name }
        val t = type
        for (c in categories) {
            val isLocked = c.id in locked
            rows += ShowRow("c:" + c.id, if (isLocked) "🔒 ${c.name}" else c.name, isLocked) { offset ->
                dao.page(t, c.id, "", showAdult, PAGE, offset).map { it.tile() }
            }
        }
        ui.value = ShowcaseUi(rows = rows, loading = false)
    }

    /** Au retour sur l'écran : met à jour « Reprendre » et « Ma liste » sans reconstruire les autres rangées. */
    fun refreshPersonal() {
        val current = ui.value.rows
        if (ui.value.loading || ui.value.syncing) return
        viewModelScope.launch {
            val locked = repo.dao.lockedCategoryIds(type).toSet()
            val fresh = personal(locked)
            val oldIds = current.filter { !it.id.startsWith("c:") }.map { it.id }
            if (oldIds != fresh.map { it.first.id }) {
                build()
                return@launch
            }
            for ((row, tiles) in fresh) {
                val existing = current.first { it.id == row.id }
                if (existing.tiles != tiles) {
                    existing.fill(tiles)
                    changed.emit(existing.id)
                }
            }
        }
    }

    fun toggleFavorite(type: Int, id: Long, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            onDone(repo.toggleFavorite(type, id))
            refreshPersonal()
        }
    }

    companion object {
        const val PAGE = 30
        const val ROW_RESUME = "resume"
        const val ROW_LIST = "list"
        const val ROW_NEW = "new"
        const val LOCK_TILE = -99L
    }
}

class ShowRowAdapter(
    private val scope: CoroutineScope,
    private val lockLabel: String,
    private val onClick: (Tile, ShowRow) -> Unit,
    private val onLongClick: (Tile) -> Unit,
    private val onFocus: (Tile) -> Unit,
) : RecyclerView.Adapter<ShowRowAdapter.Holder>() {

    val rows = ArrayList<ShowRow>()

    /** Rangée contenant l'affiche ciblée en dernier (pour rendre le focus après un rechargement). */
    var focusedRowId: String? = null
        private set

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.title)
        val list: RecyclerView = view.findViewById(R.id.rowList)
        var row: ShowRow? = null
        val tiles = TileAdapter(
            R.layout.item_poster_card,
            onClick = { tile -> row?.let { onClick(tile, it) } },
            onLongClick = { tile -> if (tile.id != ShowcaseViewModel.LOCK_TILE) onLongClick(tile) },
            onFocus = { tile ->
                focusedRowId = row?.id
                onFocus(tile)
            },
            focusScale = 1.07f,
        )

        init {
            list.layoutManager = LinearLayoutManager(view.context, LinearLayoutManager.HORIZONTAL, false)
            // Pas de réserve de vues partagée : une affiche garde les écouteurs de la rangée qui l'a créée.
            list.itemAnimator = null
            list.setHasFixedSize(true)
            list.adapter = tiles
        }
    }

    fun submit(list: List<ShowRow>) {
        rows.clear()
        rows.addAll(list)
        notifyDataSetChanged()
    }

    fun indexOf(id: String) = rows.indexOfFirst { it.id == id }

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_showcase_row, parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val row = rows[position]
        holder.row = row
        holder.title.text = row.title
        holder.tiles.onNearEnd = { holder.list.post { loadMore(row, holder) } }
        holder.tiles.submit(row.tiles)
        row.scroll?.let { holder.list.layoutManager?.onRestoreInstanceState(it) } ?: holder.list.scrollToPosition(0)
        if (!row.loaded) loadMore(row, holder)
    }

    override fun onViewRecycled(holder: Holder) {
        holder.row?.scroll = holder.list.layoutManager?.onSaveInstanceState()
        holder.row = null
    }

    private fun loadMore(row: ShowRow, holder: Holder) {
        if (row.loading || row.end) return
        if (row.locked && !row.unlocked) {
            row.fill(listOf(Tile(-1, ShowcaseViewModel.LOCK_TILE, lockLabel, null, ref = row)))
            if (holder.row === row) holder.tiles.submit(row.tiles)
            return
        }
        row.loading = true
        scope.launch {
            val page = row.load(row.tiles.size)
            row.tiles.addAll(page)
            row.loaded = true
            row.end = page.size < ShowcaseViewModel.PAGE
            row.loading = false
            if (holder.row === row) holder.tiles.append(page)
        }
    }

    /** Catégorie déverrouillée par le code parental : son contenu peut être chargé. */
    fun unlock(row: ShowRow) {
        row.unlocked = true
        row.tiles.clear()
        row.loaded = false
        row.end = false
        val index = rows.indexOf(row)
        if (index >= 0) notifyItemChanged(index)
    }
}

/**
 * Films et Séries en vitrine : une mise en avant du titre ciblé en haut, puis des rangées
 * horizontales d'affiches (reprise, ma liste, nouveautés, une rangée par catégorie).
 */
class ShowcaseFragment : Fragment(R.layout.fragment_showcase) {

    private val vm: ShowcaseViewModel by viewModels()
    private val handler = Handler(Looper.getMainLooper())
    private var pendingHero: Runnable? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentShowcaseBinding.bind(view)
        val type = requireArguments().getInt(ARG_TYPE)
        val ctx = requireContext()

        fun showHero(tile: Tile) {
            vm.hero = tile
            pendingHero?.let(handler::removeCallbacks)
            b.heroTitle.text = tile.title
            b.heroMeta.text = when (val ref = tile.ref) {
                is StreamEntity -> listOfNotNull(
                    ref.rating?.let { "★ $it" },
                    vm.categoryNames[ref.categoryId],
                ).joinToString("  ·  ")
                is HistoryEntity -> tile.subtitle.orEmpty()
                else -> ""
            }
            if (tile.icon.isNullOrBlank()) {
                b.heroImage.dispose()
                b.heroImage.setImageDrawable(null)
            } else {
                b.heroImage.load(tile.icon)
            }
        }

        lateinit var adapter: ShowRowAdapter
        var jumpTo: (Int) -> Unit = {}
        adapter = ShowRowAdapter(
            scope = viewLifecycleOwner.lifecycleScope,
            lockLabel = getString(R.string.row_unlock),
            onClick = { tile, row ->
                if (tile.id == ShowcaseViewModel.LOCK_TILE) {
                    Dialogs.requirePin(requireActivity()) { adapter.unlock(row) }
                } else {
                    requireActivity().openTile(tile)
                }
            },
            onLongClick = { tile ->
                val favType = if (tile.type == StreamType.EPISODE) -1 else tile.type
                if (favType >= 0) {
                    vm.toggleFavorite(favType, tile.id) { added ->
                        ctx.toast(getString(if (added) R.string.fav_added else R.string.fav_removed))
                    }
                }
            },
            onFocus = { tile ->
                // Temporisé : traverser une rangée ne recharge pas l'image à chaque affiche.
                pendingHero?.let(handler::removeCallbacks)
                pendingHero = Runnable { if (view.isAttachedToWindow) showHero(tile) }.also { handler.postDelayed(it, 160) }
            },
        )
        b.rows.layoutManager = LinearLayoutManager(ctx)
        b.rows.adapter = adapter
        b.rows.itemAnimator = null
        b.rows.setItemViewCacheSize(2)

        b.btnSearch.setOnClickListener { (activity as? MainActivity)?.openSearch() }
        b.btnCategories.setOnClickListener {
            val rows = adapter.rows
            if (rows.isNotEmpty()) {
                Dialogs.choose(ctx, getString(R.string.showcase_categories), rows.map { it.title }, -1) { which ->
                    jumpTo(which)
                }
            }
        }
        b.retry.setOnClickListener { vm.refresh() }

        /** Rend le focus à la première affiche d'une rangée (après un rechargement qui l'a fait disparaître). */
        fun focusRow(index: Int) {
            if (index < 0) return
            (b.rows.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(index, 0)
            b.rows.post {
                val holder = b.rows.findViewHolderForAdapterPosition(index) as? ShowRowAdapter.Holder
                val list = holder?.list ?: return@post
                list.post {
                    // De préférence l'affiche déjà mise en avant, sinon la première de la rangée.
                    val wanted = vm.hero?.id
                    var target: View? = null
                    for (i in 0 until list.childCount) {
                        val child = list.getChildAt(i)
                        val pos = list.getChildAdapterPosition(child)
                        if (holder.tiles.items.getOrNull(pos)?.id == wanted) target = child
                    }
                    val child = target ?: list.getChildAt(0)
                    (child ?: list).requestFocus()
                    // Le focus peut ne pas changer de vue : la mise en avant est alignée explicitement.
                    child?.let { holder.tiles.items.getOrNull(list.getChildAdapterPosition(it)) }?.let(::showHero)
                }
            }
        }
        vm.hero?.let(::showHero)

        jumpTo = ::focusRow

        var shown: List<ShowRow>? = null
        viewLifecycleOwner.lifecycleScope.launch {
            vm.ui.collect { ui ->
                if (ui.rows !== shown) {
                    val first = shown.isNullOrEmpty()
                    val hadFocus = b.rows.hasFocus()
                    val focusedId = adapter.focusedRowId
                    shown = ui.rows
                    adapter.submit(ui.rows)
                    if (first && vm.hero == null) ui.rows.firstOrNull()?.tiles?.firstOrNull()?.let(::showHero)
                    // La liste vient d'être reconstruite : le focus revient sur la rangée où il était.
                    if (hadFocus && ui.rows.isNotEmpty()) focusRow(adapter.indexOf(focusedId.orEmpty()).coerceAtLeast(0))
                }
                val busy = ui.loading || ui.syncing
                b.progress.visibility = if (busy) View.VISIBLE else View.GONE
                b.retry.visibility = if (ui.error != null) View.VISIBLE else View.GONE
                b.status.text = when {
                    ui.error != null -> ctx.apiMessage(ui.error)
                    ui.syncing -> getString(R.string.browse_sync, graph.repo.sync.value?.count ?: 0)
                    !busy && ui.rows.isEmpty() -> getString(R.string.browse_empty)
                    else -> ""
                }
                b.statusRow.visibility = if (busy || ui.error != null || ui.rows.isEmpty()) View.VISIBLE else View.GONE
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            vm.changed.collect { id ->
                val index = adapter.indexOf(id)
                if (index >= 0) {
                    val refocus = b.rows.hasFocus() && adapter.focusedRowId == id
                    adapter.notifyItemChanged(index)
                    if (refocus) focusRow(index)
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            graph.repo.sync.collect { s ->
                if (s != null && s.running && s.type == type && vm.ui.value.syncing) {
                    b.status.text = getString(R.string.browse_sync, s.count)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.start(requireArguments().getInt(ARG_TYPE))
    }

    override fun onDestroyView() {
        super.onDestroyView()
        handler.removeCallbacksAndMessages(null)
    }

    companion object {
        private const val ARG_TYPE = "type"
        fun create(type: Int) = ShowcaseFragment().apply { arguments = bundleOf(ARG_TYPE to type) }
    }
}
