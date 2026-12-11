package com.alpha.player.ui

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.alpha.player.R
import com.alpha.player.databinding.FragmentDashboardBinding
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * Accueil en tableau de bord : une grande tuile par univers (TV en direct, Films, Séries) et une
 * tuile par outil. Chaque tuile ouvre une fonction qui existe réellement dans l'application.
 */
class DashboardFragment : Fragment(R.layout.fragment_dashboard) {
    private val vm: HomeViewModel by viewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentDashboardBinding.bind(view)
        val main = activity as? MainActivity

        val tiles = linkedMapOf(
            R.string.nav_live to b.tileLive,
            R.string.nav_movies to b.tileMovies,
            R.string.nav_series to b.tileSeries,
            R.string.nav_epg to b.tileGuide,
            R.string.nav_favorites to b.tileFavorites,
            R.string.nav_search to b.tileSearch,
            R.string.nav_history to b.tileHistory,
            R.string.nav_pilot to b.tilePilot,
            R.string.nav_diag to b.tileDiag,
            R.string.nav_settings to b.tileSettings,
        )
        for ((title, tile) in tiles) tile.setOnClickListener { main?.openTab(title) }
        b.tileSport.setOnClickListener { main?.openLive(sport = true) }
        b.accounts.setOnClickListener { AccountsUi.show(requireActivity()) }
        b.update.setOnClickListener { UpdateUi.run(requireActivity() as androidx.appcompat.app.AppCompatActivity) }

        // La tuile ciblée grossit légèrement : repère visible de loin sur un téléviseur.
        for (tile in tiles.values + b.tileSport) {
            tile.setOnFocusChangeListener { v, focused ->
                val to = if (focused) 1.04f else 1f
                v.animate().scaleX(to).scaleY(to).setDuration(110).start()
            }
        }

        // Au retour d'une rubrique, le focus revient sur sa tuile ; sinon sur la TV en direct.
        view.post {
            val back = if (main?.sportOpened == true && main.lastSectionTitle == R.string.nav_live) b.tileSport else tiles[main?.lastSectionTitle]
            (back ?: b.tileLive).requestFocus()
        }

        viewLifecycleOwner.lifecycleScope.launch {
            vm.ui.collect { ui ->
                b.countLive.text = getString(R.string.dash_count_live, ui.counts[0])
                b.countMovies.text = getString(R.string.dash_count_movies, ui.counts[1])
                b.countSeries.text = getString(R.string.dash_count_series, ui.counts[2])
                b.expiry.text = when {
                    !ui.xtream -> getString(R.string.dash_expiry_m3u)
                    ui.expirySec > 0 -> getString(
                        R.string.dash_expiry,
                        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ui.expirySec * 1000)),
                    )
                    else -> getString(R.string.dash_expiry_none)
                }
                b.account.text = if (ui.accountLabel.isEmpty()) "" else getString(R.string.dash_account, ui.accountLabel)
                b.progress.visibility = if (ui.syncing) View.VISIBLE else View.GONE
                b.message.text = when {
                    ui.syncing -> getString(R.string.browse_sync, graph.repo.sync.value?.count ?: 0)
                    else -> ui.message.orEmpty()
                }
                b.update.visibility = if (ui.update.isEmpty()) View.GONE else View.VISIBLE
                b.update.text = getString(R.string.update_available_short, ui.update)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            graph.repo.sync.collect { s ->
                if (s != null && s.running && vm.ui.value.syncing) b.message.text = getString(R.string.browse_sync, s.count)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.load()
    }
}
