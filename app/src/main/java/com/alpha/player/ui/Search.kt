package com.alpha.player.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.alpha.player.R
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.databinding.FragmentSearchBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class SearchUi(
    val query: String = "",
    val searching: Boolean = false,
    val live: List<StreamEntity> = emptyList(),
    val vod: List<StreamEntity> = emptyList(),
    val series: List<StreamEntity> = emptyList(),
) {
    val empty get() = live.isEmpty() && vod.isEmpty() && series.isEmpty()
}

class SearchViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = app.graph.repo
    private val settings = app.graph.settings
    val ui = MutableStateFlow(SearchUi())
    private var job: Job? = null

    /** Recherche dans le catalogue local (aucune requête au fournisseur), 450 ms après la dernière frappe. */
    fun search(text: String) {
        val q = text.trim()
        if (q == ui.value.query) return
        job?.cancel()
        if (q.length < MIN_LENGTH) {
            ui.value = SearchUi(query = q)
            return
        }
        ui.value = ui.value.copy(query = q, searching = true)
        job = viewModelScope.launch {
            delay(450)
            val dao = repo.dao
            val showAdult = !settings.hideAdult
            suspend fun find(type: Int): List<StreamEntity> {
                val locked = dao.lockedCategoryIds(type).toHashSet()
                val hidden = dao.hiddenCategoryIds(type).toHashSet()
                return dao.page(type, "", q, showAdult, LIMIT, 0).filterNot { it.categoryId in locked || it.categoryId in hidden }
            }
            ui.value = SearchUi(q, false, find(StreamType.LIVE), find(StreamType.VOD), find(StreamType.SERIES))
        }
    }

    companion object {
        const val MIN_LENGTH = 2
        const val LIMIT = 40
    }
}

/** Recherche globale : chaînes, films et séries dans un même écran, au clavier ou à la voix. */
class SearchFragment : Fragment(R.layout.fragment_search) {
    private val vm: SearchViewModel by viewModels()
    private var binding: FragmentSearchBinding? = null

    private val voice = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!text.isNullOrBlank()) binding?.query?.setText(text)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentSearchBinding.bind(view)
        // ScrollView se rend focalisable dans son constructeur : sans ceci, la télécommande s'arrête sur la zone vide.
        b.results.isFocusable = false
        binding = b
        val ctx = requireContext()
        val open: (Tile) -> Unit = { requireActivity().openTile(it) }
        val live = TileAdapter(R.layout.item_card, onClick = open, focusScale = 1.05f)
        val vod = TileAdapter(R.layout.item_poster_card, onClick = open, focusScale = 1.07f)
        val series = TileAdapter(R.layout.item_poster_card, onClick = open, focusScale = 1.07f)
        for ((list, adapter) in listOf(b.liveRow to live, b.vodRow to vod, b.seriesRow to series)) {
            list.layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
            list.adapter = adapter
            list.itemAnimator = null
        }

        b.query.doAfterTextChanged { vm.search(it?.toString().orEmpty()) }
        b.query.setOnEditorActionListener { _, action, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (action == EditorInfo.IME_ACTION_SEARCH || enter) {
                listOf(b.liveRow, b.vodRow, b.seriesRow).firstOrNull { it.childCount > 0 }?.getChildAt(0)?.requestFocus()
                true
            } else {
                false
            }
        }

        val speech = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        // Le bouton n'apparaît que si le boîtier sait réellement reconnaître la parole.
        if (speech.resolveActivity(ctx.packageManager) != null) {
            b.voice.visibility = View.VISIBLE
            b.voice.setOnClickListener {
                try {
                    voice.launch(speech)
                } catch (_: Exception) {
                    ctx.toast(getString(R.string.search_voice_unavailable))
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            vm.ui.collect { ui ->
                live.submit(ui.live.map { it.tile() })
                vod.submit(ui.vod.map { it.tile() })
                series.submit(ui.series.map { it.tile() })
                b.liveTitle.visibility = if (ui.live.isEmpty()) View.GONE else View.VISIBLE
                b.vodTitle.visibility = if (ui.vod.isEmpty()) View.GONE else View.VISIBLE
                b.seriesTitle.visibility = if (ui.series.isEmpty()) View.GONE else View.VISIBLE
                b.progress.visibility = if (ui.searching) View.VISIBLE else View.GONE
                b.message.text = when {
                    ui.query.length < SearchViewModel.MIN_LENGTH -> getString(R.string.search_prompt)
                    ui.searching -> ""
                    ui.empty -> getString(R.string.search_none, ui.query)
                    else -> ""
                }
                b.message.visibility = if (b.message.text.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
        }
        if (savedInstanceState == null) {
            requireArguments().getString(ARG_QUERY)?.takeIf { it.isNotBlank() }?.let { b.query.setText(it) }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding = null
    }

    companion object {
        private const val ARG_QUERY = "query"
        fun create(query: String? = null) = SearchFragment().apply { arguments = bundleOf(ARG_QUERY to query) }
    }
}
