package com.alpha.player.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.alpha.player.AlphaApp
import com.alpha.player.R
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.xtream.ApiException
import com.alpha.player.databinding.FragmentListBinding
import com.alpha.player.player.BufferLevel
import com.alpha.player.player.PlaybackProfile
import kotlinx.coroutines.launch

/**
 * Écran 10 — Paramètres. Les réglages courants sont visibles d'emblée ; les réglages
 * avancés (tampon, délai de reconnexion, format du direct) restent repliés par défaut.
 */
class SettingsFragment : Fragment(R.layout.fragment_list) {

    private lateinit var adapter: TextRowAdapter
    private var advanced = false
    private val s get() = graph.settings

    private val languages = listOf("" to R.string.lang_default, "fr" to R.string.lang_fr, "en" to R.string.lang_en, "ar" to R.string.lang_ar, "es" to R.string.lang_es, "de" to R.string.lang_de)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentListBinding.bind(view)
        advanced = savedInstanceState?.getBoolean("advanced") ?: false
        adapter = TextRowAdapter(R.layout.item_row, onClick = { onRow(it.id) })
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = adapter
        b.list.itemAnimator = null
        b.title.setText(R.string.nav_settings)
        b.action.visibility = View.GONE
        b.hint.visibility = View.GONE
        render()
        viewLifecycleOwner.lifecycleScope.launch {
            hiddenCount = graph.repo.dao.hiddenCategoryCount()
            archiveCount = graph.repo.dao.countWithArchive()
            if (hiddenCount > 0 || archiveCount > 0) render()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("advanced", advanced)
    }

    private fun onOff(v: Boolean) = getString(if (v) R.string.on else R.string.off)

    private fun profileLabel(p: PlaybackProfile) = getString(
        when (p) {
            PlaybackProfile.AUTO -> R.string.profile_auto
            PlaybackProfile.STABILITY -> R.string.profile_stability
            PlaybackProfile.QUALITY -> R.string.profile_quality
        },
    )

    private fun bufferLabel(l: BufferLevel?) = getString(
        when (l) {
            null -> R.string.buffer_auto
            BufferLevel.SMALL -> R.string.buffer_small
            BufferLevel.NORMAL -> R.string.buffer_normal
            BufferLevel.LARGE -> R.string.buffer_large
            BufferLevel.XLARGE -> R.string.buffer_xlarge
        },
    )

    private fun formatLabel(f: String) = getString(
        when (f) {
            "ts" -> R.string.format_ts
            "hls" -> R.string.format_hls
            else -> R.string.format_auto
        },
    )

    private var hiddenCount = 0
    private var archiveCount = 0

    private fun vodLayoutLabel(showcase: Boolean) =
        getString(if (showcase) R.string.vod_layout_showcase else R.string.vod_layout_grid)

    private fun aspectLabel(mode: Int) = getString(
        when (mode) {
            3 -> R.string.aspect_fill
            4 -> R.string.aspect_zoom
            else -> R.string.aspect_fit
        },
    )

    private fun langLabel(tag: String) = getString(languages.firstOrNull { it.first == tag }?.second ?: R.string.lang_default)

    private fun render() {
        val rows = ArrayList<TextRow>()
        rows += TextRow(getString(R.string.set_profile), profileLabel(s.profile), "profile")
        rows += TextRow(getString(R.string.set_autopilot), onOff(s.autoPilot), "autopilot")
        rows += TextRow(getString(R.string.set_reconnect), onOff(s.autoReconnect), "reconnect")
        rows += TextRow(getString(R.string.set_audio_passthrough), onOff(s.audioPassthrough), "audio_passthrough")
        rows += TextRow(getString(R.string.set_audio_software), onOff(s.audioSoftwareFirst), "audio_software")
        rows += TextRow(getString(R.string.set_resume_last), onOff(s.resumeLastChannel), "resume")
        rows += TextRow(getString(R.string.set_audio), langLabel(s.audioLanguage), "audio")
        rows += TextRow(getString(R.string.set_subs), onOff(s.subtitlesEnabled), "subs")
        rows += TextRow(getString(R.string.set_subs_lang), langLabel(s.subtitleLanguage), "subs_lang")
        rows += TextRow(
            getString(R.string.set_language),
            getString(
                when (s.language) {
                    "fr" -> R.string.lang_fr
                    "en" -> R.string.lang_en
                    else -> R.string.lang_system
                },
            ),
            "language",
        )
        rows += TextRow(getString(R.string.set_auto_next), onOff(s.autoNextEpisode), "auto_next")
        rows += TextRow(getString(R.string.set_vod_layout), vodLayoutLabel(s.showcaseLayout), "vod_layout")
        rows += TextRow(getString(R.string.set_aspect), aspectLabel(s.defaultResizeMode), "aspect")
        rows += TextRow(getString(R.string.set_parental), getString(if (s.hasPin) R.string.pin_set else R.string.pin_unset), "pin")
        rows += TextRow(getString(R.string.set_hide_adult), onOff(s.hideAdult), "adult")
        rows += TextRow(getString(R.string.set_hidden), getString(R.string.set_hidden_count, hiddenCount), "hidden")
        rows += TextRow(
            getString(R.string.set_replay),
            if (archiveCount > 0) getString(R.string.set_replay_count, archiveCount) else getString(R.string.set_replay_none),
            "replay",
        )
        rows += TextRow(getString(R.string.set_clear_fav), null, "clear_fav")
        rows += TextRow(getString(R.string.set_refresh), null, "refresh")
        rows += TextRow(getString(R.string.set_section_advanced), if (advanced) "▲" else "▼", "advanced")
        if (advanced) {
            rows += TextRow(getString(R.string.set_buffer), bufferLabel(s.bufferLevel), "buffer")
            rows += TextRow(getString(R.string.set_retry_delay), getString(R.string.seconds, s.retryDelaySec), "retry")
            rows += TextRow(getString(R.string.set_live_format), formatLabel(s.liveFormat), "format")
        }
        rows += TextRow(
            getString(R.string.set_accounts),
            graph.repo.savedAccounts().firstOrNull { it.id == graph.repo.activeAccountId }?.label,
            "accounts",
        )
        rows += TextRow(getString(R.string.set_update), getString(R.string.set_update_value, com.alpha.player.BuildConfig.VERSION_NAME), "update")
        rows += TextRow(getString(R.string.set_logout), null, "logout")
        adapter.submit(rows)
    }

    /** Relie la liste puis rend le focus à la ligne modifiée. */
    private fun refresh(id: String) {
        render()
        val list = view?.findViewById<androidx.recyclerview.widget.RecyclerView>(R.id.list) ?: return
        list.post {
            for (i in 0 until adapter.itemCount) {
                val holder = list.findViewHolderForAdapterPosition(i) ?: continue
                if ((holder as TextRowAdapter.Holder).title.text == rowTitle(id)) {
                    holder.itemView.requestFocus()
                    break
                }
            }
        }
    }

    private fun rowTitle(id: String): String = getString(
        when (id) {
            "profile" -> R.string.set_profile
            "reconnect" -> R.string.set_reconnect
            "autopilot" -> R.string.set_autopilot
            "resume" -> R.string.set_resume_last
            "audio" -> R.string.set_audio
            "subs" -> R.string.set_subs
            "subs_lang" -> R.string.set_subs_lang
            "language" -> R.string.set_language
            "pin" -> R.string.set_parental
            "adult" -> R.string.set_hide_adult
            "buffer" -> R.string.set_buffer
            "retry" -> R.string.set_retry_delay
            "format" -> R.string.set_live_format
            "advanced" -> R.string.set_section_advanced
            "clear_fav" -> R.string.set_clear_fav
            "auto_next" -> R.string.set_auto_next
            "aspect" -> R.string.set_aspect
            "vod_layout" -> R.string.set_vod_layout
            "replay" -> R.string.set_replay
            "hidden" -> R.string.set_hidden
            "accounts" -> R.string.set_accounts
            "update" -> R.string.set_update
            "audio_passthrough" -> R.string.set_audio_passthrough
            "audio_software" -> R.string.set_audio_software
            else -> R.string.set_refresh
        },
    )

    private fun onRow(id: String) {
        val ctx = requireContext()
        when (id) {
            "profile" -> {
                val values = PlaybackProfile.entries
                Dialogs.choose(ctx, getString(R.string.set_profile), values.map(::profileLabel), values.indexOf(s.profile)) {
                    s.profile = values[it]
                    refresh(id)
                }
            }
            "buffer" -> {
                val values = listOf<BufferLevel?>(null) + BufferLevel.entries
                Dialogs.choose(ctx, getString(R.string.set_buffer), values.map(::bufferLabel), values.indexOf(s.bufferLevel)) {
                    s.bufferLevel = values[it]
                    refresh(id)
                }
            }
            "retry" -> {
                val values = listOf(1, 2, 3, 5, 10)
                Dialogs.choose(ctx, getString(R.string.set_retry_delay), values.map { getString(R.string.seconds, it) }, values.indexOf(s.retryDelaySec)) {
                    s.retryDelaySec = values[it]
                    refresh(id)
                }
            }
            "format" -> {
                val values = listOf("auto", "ts", "hls")
                Dialogs.choose(ctx, getString(R.string.set_live_format), values.map(::formatLabel), values.indexOf(s.liveFormat)) {
                    s.liveFormat = values[it]
                    refresh(id)
                }
            }
            "auto_next" -> {
                s.autoNextEpisode = !s.autoNextEpisode
                refresh(id)
            }
            "aspect" -> {
                val values = listOf(0, 3, 4)
                Dialogs.choose(ctx, getString(R.string.set_aspect), values.map(::aspectLabel), values.indexOf(s.defaultResizeMode)) {
                    s.defaultResizeMode = values[it]
                    refresh(id)
                }
            }
            "hidden" -> if (hiddenCount > 0) {
                Dialogs.confirm(ctx, getString(R.string.set_hidden_restore)) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        graph.repo.dao.clearHiddenCategories()
                        hiddenCount = 0
                        refresh(id)
                    }
                }
            } else {
                ctx.toast(getString(R.string.set_hidden_none))
            }
            "update" -> UpdateUi.run(requireActivity() as androidx.appcompat.app.AppCompatActivity)
            "accounts" -> AccountsUi.show(requireActivity())
            "replay" -> ctx.toast(getString(if (archiveCount > 0) R.string.set_replay_info_yes else R.string.set_replay_info_no))
            "vod_layout" -> {
                s.showcaseLayout = !s.showcaseLayout
                refresh(id)
            }
            "audio_passthrough" -> {
                s.audioPassthrough = !s.audioPassthrough
                refresh(id)
            }
            "audio_software" -> {
                s.audioSoftwareFirst = !s.audioSoftwareFirst
                refresh(id)
            }
            "reconnect" -> {
                s.autoReconnect = !s.autoReconnect
                refresh(id)
            }
            "autopilot" -> {
                s.autoPilot = !s.autoPilot
                refresh(id)
            }
            "resume" -> {
                s.resumeLastChannel = !s.resumeLastChannel
                refresh(id)
            }
            "subs" -> {
                s.subtitlesEnabled = !s.subtitlesEnabled
                refresh(id)
            }
            "audio", "subs_lang" -> {
                val current = if (id == "audio") s.audioLanguage else s.subtitleLanguage
                Dialogs.choose(ctx, rowTitle(id), languages.map { getString(it.second) }, languages.indexOfFirst { it.first == current }) {
                    if (id == "audio") s.audioLanguage = languages[it].first else s.subtitleLanguage = languages[it].first
                    refresh(id)
                }
            }
            "language" -> {
                val values = listOf("", "fr", "en")
                val labels = listOf(R.string.lang_system, R.string.lang_fr, R.string.lang_en).map(::getString)
                Dialogs.choose(ctx, getString(R.string.set_language), labels, values.indexOf(s.language)) {
                    s.language = values[it]
                    (ctx.applicationContext as AlphaApp).applyLanguage(values[it])
                }
            }
            "pin" -> Dialogs.requirePin(requireActivity()) {
                Dialogs.pin(ctx, getString(R.string.pin_new)) { entered ->
                    when {
                        entered.isEmpty() -> {
                            s.setPin(null)
                            ctx.toast(getString(R.string.pin_removed))
                        }
                        entered.length < 4 -> ctx.toast(getString(R.string.pin_too_short))
                        else -> {
                            s.setPin(entered)
                            ctx.toast(getString(R.string.pin_saved))
                        }
                    }
                    refresh(id)
                }
            }
            "adult" -> Dialogs.requirePin(requireActivity()) {
                s.hideAdult = !s.hideAdult
                refresh(id)
            }
            "clear_fav" -> Dialogs.confirm(ctx, getString(R.string.set_clear_fav)) {
                viewLifecycleOwner.lifecycleScope.launch {
                    graph.repo.dao.clearFavorites()
                    ctx.toast(getString(R.string.done))
                }
            }
            "refresh" -> viewLifecycleOwner.lifecycleScope.launch {
                ctx.toast(getString(R.string.browse_sync, 0))
                try {
                    var total = graph.repo.sync(StreamType.LIVE)
                    if (graph.repo.isXtream) {
                        for (t in listOf(StreamType.VOD, StreamType.SERIES)) {
                            if (s.lastSync(t) > 0) total += graph.repo.sync(t)
                        }
                    }
                    ctx.toast(getString(R.string.sync_done, total))
                } catch (e: ApiException) {
                    ctx.toast(ctx.apiMessage(e))
                }
            }
            "advanced" -> {
                advanced = !advanced
                refresh(id)
            }
            "logout" -> Dialogs.requirePin(requireActivity()) {
                Dialogs.confirm(ctx, getString(R.string.logout_confirm)) {
                    requireActivity().lifecycleScope.launch {
                        graph.repo.logout()
                        // Redémarrage : l'écran de connexion s'ouvre s'il ne reste aucun compte,
                        // sinon l'application bascule sur le compte restant.
                        (ctx.applicationContext as AlphaApp).restart()
                    }
                }
            }
        }
    }
}
