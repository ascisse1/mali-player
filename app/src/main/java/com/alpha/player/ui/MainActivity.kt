package com.alpha.player.ui

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.alpha.player.R
import com.alpha.player.data.db.StreamType
import com.alpha.player.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

/** Coquille principale : rail de navigation à gauche, un seul fragment de contenu à la fois. */
class MainActivity : AppCompatActivity() {

    private class Tab(val title: Int, val icon: Int, val create: () -> Fragment)

    private val tabs = listOf(
        Tab(R.string.nav_home, R.drawable.ic_nav_home) { DashboardFragment() },
        Tab(R.string.nav_search, R.drawable.ic_nav_search) { SearchFragment.create(searchQuery) },
        Tab(R.string.nav_live, R.drawable.ic_nav_live) { BrowseFragment.create(StreamType.LIVE, liveQuery, liveCategory, liveSport) },
        Tab(R.string.nav_epg, R.drawable.ic_nav_guide) { EpgFragment() },
        Tab(R.string.nav_favorites, R.drawable.ic_nav_star) { ListFragment.create(ListFragment.FAVORITES) },
        Tab(R.string.nav_movies, R.drawable.ic_nav_movie) { vodScreen(StreamType.VOD) },
        Tab(R.string.nav_series, R.drawable.ic_nav_series) { vodScreen(StreamType.SERIES) },
        Tab(R.string.nav_history, R.drawable.ic_nav_history) { ListFragment.create(ListFragment.HISTORY) },
        Tab(R.string.nav_pilot, R.drawable.ic_nav_pilot) { AutoPilotFragment() },
        Tab(R.string.nav_settings, R.drawable.ic_nav_settings) { SettingsFragment() },
        Tab(R.string.nav_diag, R.drawable.ic_nav_diag) { DiagnosticsFragment() },
    )

    /** Films et séries : catégories et grille d'affiches, ou vitrine en rangées selon le réglage. */
    private fun vodScreen(type: Int): Fragment =
        if (graph.settings.showcaseLayout) ShowcaseFragment.create(type) else BrowseFragment.create(type)

    /** Titre de la rubrique quittée en dernier : l'accueil y replace le focus. */
    var lastSection = -1
        private set
    val lastSectionTitle: Int? get() = tabs.getOrNull(lastSection)?.title

    // Recherche ou catégorie demandée depuis l'accueil : consommée à l'ouverture de l'onglet Chaînes.
    private var liveQuery: String? = null
    private var liveCategory: String? = null

    /** Depuis l'accueil : ouvre les chaînes en direct sur une recherche ou une catégorie. */
    fun openLive(query: String? = null, category: String? = null, sport: Boolean = false) {
        liveQuery = query
        liveCategory = category
        liveSport = sport
        sportOpened = sport
        if (current == LIVE_TAB) current = -1
        show(LIVE_TAB)
        liveQuery = null
        liveCategory = null
        liveSport = false
    }

    private var liveSport = false

    /** La rubrique TV en direct a été ouverte par la tuile Sport (pour y replacer le focus au retour). */
    var sportOpened = false
        private set

    private var searchQuery: String? = null

    /** Ouvre la recherche globale (chaînes, films, séries), éventuellement sur un texte déjà saisi. */
    fun openSearch(query: String? = null) {
        searchQuery = query
        if (current == SEARCH_TAB) current = -1
        show(SEARCH_TAB)
        searchQuery = null
    }

    /** Ouvre un onglet par son titre (raccourcis de l'accueil). */
    fun openTab(title: Int) {
        sportOpened = false
        val index = tabs.indexOfFirst { it.title == title }
        if (index >= 0) show(index)
    }

    // --- État de connexion du menu : uniquement des valeurs lues ou mesurées ---------------

    private val netTick = object : Runnable {
        override fun run() {
            renderNetwork()
            handler.postDelayed(this, 5_000)
        }
    }

    private fun renderNetwork() {
        val cm = getSystemService(android.net.ConnectivityManager::class.java)
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        var color = R.color.good
        var signal = ""
        val title = when {
            caps == null -> { color = R.color.error; getString(R.string.net_offline) }
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> getString(R.string.net_ethernet)
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> {
                @Suppress("DEPRECATION")
                val rssi = applicationContext.getSystemService(android.net.wifi.WifiManager::class.java)?.connectionInfo?.rssi ?: -127
                val label = when {
                    rssi >= -55 -> R.string.sig_excellent
                    rssi >= -67 -> R.string.sig_good
                    rssi >= -75 -> { color = R.color.warn; R.string.sig_fair }
                    else -> { color = R.color.error; R.string.sig_weak }
                }
                if (rssi > -127) signal = "$rssi dBm · "
                getString(R.string.net_wifi, getString(label))
            }
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> getString(R.string.net_mobile)
            else -> getString(R.string.net_other)
        }
        b.netTitle.text = title
        val tint = androidx.core.content.ContextCompat.getColor(this, color)
        b.netTitle.setTextColor(tint)
        androidx.core.widget.TextViewCompat.setCompoundDrawableTintList(b.netTitle, android.content.res.ColorStateList.valueOf(tint))
        val rate = graph.stats.lastBitrateEstimate
        val tested = graph.settings.lastSpeed?.downMbps
        b.netDetail.text = signal + when {
            rate != null && rate > 0 -> getString(R.string.net_rate, "%.1f".format(rate / 1e6))
            tested != null -> getString(R.string.net_speed, "%.1f".format(tested))
            else -> getString(R.string.net_rate_none)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::b.isInitialized) {
            handler.removeCallbacks(netTick)
            netTick.run()
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(netTick)
    }

    private lateinit var b: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private val navViews = ArrayList<TextView>()
    private var current = -1
    private var pending: Runnable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (graph.repo.account() == null) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        val inflater = LayoutInflater.from(this)
        tabs.forEachIndexed { index, tab ->
            val view = inflater.inflate(R.layout.item_nav, b.nav, false) as TextView
            view.setText(tab.title)
            view.setCompoundDrawablesRelativeWithIntrinsicBounds(tab.icon, 0, 0, 0)
            view.setOnClickListener { show(index) }
            // Changement d'onglet au focus, temporisé : traverser le menu ne charge rien.
            view.setOnFocusChangeListener { _, focused ->
                pending?.let(handler::removeCallbacks)
                if (focused && index != current) {
                    // Vérifié à l'échéance : le focus a pu être renvoyé aussitôt sur l'onglet en cours
                    // (liste rechargée, boîte de dialogue fermée) sans que cet onglet soit demandé.
                    pending = Runnable { if (view.isFocused) show(index) }.also { handler.postDelayed(it, 280) }
                }
            }
            b.nav.addView(view)
            navViews += view
        }

        // Quitter le contenu vers la gauche ramène toujours sur l'onglet en cours, jamais sur
        // l'onglet voisin (ce qui changerait d'écran sans que l'utilisateur l'ait demandé).
        b.root.viewTreeObserver.addOnGlobalFocusChangeListener { old, new ->
            // (old == null : le focus avait disparu, par exemple après le rechargement d'une liste.)
            // Un autre onglet ne prend le focus que par une touche de la télécommande dans le menu.
            val byKey = old in navViews && SystemClock.uptimeMillis() - lastNavKeyAt < 400
            if (new in navViews && !byKey && current in navViews.indices && new !== navViews[current]) {
                navViews[current].requestFocus()
            }
        }

        val restored = savedInstanceState?.getInt(KEY_TAB, -1) ?: -1
        if (restored >= 0) {
            current = restored
            markSelected()
        } else {
            show(0)
        }
        b.content.post { if (!b.content.hasFocus()) b.content.restoreDefaultFocus() }

        // Temps de lancement réel : du démarrage du processus à la première image de l'interface.
        b.root.post {
            if (graph.stats.appLaunchMs == null) {
                graph.stats.appLaunchMs = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
            }
        }

        if (savedInstanceState == null) {
            lifecycleScope.launch { graph.repo.purgeOldEpg() }
            checkUpdateQuietly()
            val last = graph.settings.lastChannelId
            if (graph.settings.resumeLastChannel && last > 0) {
                startActivity(PlayerActivity.intent(this, StreamType.LIVE, last))
            }
        }
    }

    /** Une fois par jour au plus : note la version disponible, sans rien télécharger ni interrompre. */
    private fun checkUpdateQuietly() {
        val s = graph.settings
        if (System.currentTimeMillis() - s.lastUpdateCheck < DAY_MS) return
        lifecycleScope.launch {
            val info = runCatching { graph.updater.latest() }.getOrNull() ?: return@launch
            s.lastUpdateCheck = System.currentTimeMillis()
            s.availableVersion = info.version
        }
    }

    fun show(index: Int) {
        if (index == current) return
        lastSection = current
        current = index
        markSelected()
        supportFragmentManager.beginTransaction()
            .replace(R.id.content, tabs[index].create())
            // Sans menu latéral, le focus doit entrer dans l'écran qui vient de s'ouvrir.
            .runOnCommit { b.content.post { if (!b.content.hasFocus()) b.content.restoreDefaultFocus() } }
            .commitAllowingStateLoss()
    }

    private fun markSelected() {
        navViews.forEachIndexed { i, v -> v.isSelected = i == current }
    }

    private var lastNavKeyAt = 0L

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (event.action == android.view.KeyEvent.ACTION_DOWN) lastNavKeyAt = SystemClock.uptimeMillis()
        return super.dispatchKeyEvent(event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_TAB, current)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // Retour depuis une rubrique : accueil. Retour depuis l'accueil : quitter.
        if (current != 0) {
            show(0)
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private companion object {
        const val KEY_TAB = "tab"
        const val SEARCH_TAB = 1
        const val LIVE_TAB = 2
        const val DAY_MS = 24 * 3_600_000L
    }
}
