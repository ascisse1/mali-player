package com.alpha.player

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.room.Room
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.alpha.player.data.CredentialStore
import com.alpha.player.data.Repository
import com.alpha.player.data.Settings
import com.alpha.player.data.db.AlphaDb
import com.alpha.player.data.xtream.XtreamApi
import com.alpha.player.diag.NetworkProbe
import com.alpha.player.player.NetworkSimulation
import com.alpha.player.player.PlaybackStatsHub
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/** Graphe d'objets de l'application (injection manuelle : aucun framework, aucun coût mémoire). */
class AppGraph(app: Application) {
    val credentials = CredentialStore(app)
    val settings = Settings(app).also { it.scope = credentials.activeId }
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    val db: AlphaDb by lazy {
        // Les mises à jour conservent les données (migrations explicites). L'effacement n'est permis
        // que pour un retour à une version plus ancienne de l'application.
        // Une base par compte : favoris, historique et catalogue de chaque compte restent séparés.
        Room.databaseBuilder(app, AlphaDb::class.java, CredentialStore.databaseName(credentials.activeId))
            .addMigrations(AlphaDb.MIGRATION_1_2, AlphaDb.MIGRATION_2_3, AlphaDb.MIGRATION_3_4)
            .fallbackToDestructiveMigrationOnDowngrade(true)
            .build()
    }
    val api = XtreamApi(http)
    val repo: Repository by lazy { Repository(app, db, api, credentials, settings) }
    val stats = PlaybackStatsHub()
    val simulation = NetworkSimulation()
    val probe = NetworkProbe(app, http)
    val speedTest = com.alpha.player.diag.SpeedTest(http)
    val updater = com.alpha.player.core.Updater(app, http)

    /** Dernier test réseau, partagé entre Diagnostic et le tableau de bord AUTO PILOT. */
    @Volatile
    var lastProbe: com.alpha.player.diag.ProbeResult? = null

    @Volatile
    var lastProbeAt: Long = 0

    /** Minuterie de sommeil : instant (SystemClock.elapsedRealtime) où la lecture s'arrête ; 0 = désactivée. */
    @Volatile
    var sleepAt: Long = 0
}

class AlphaApp : Application(), ImageLoaderFactory {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        applyLanguage(graph.settings.language)
    }

    /**
     * Redémarre l'application sur le compte actif. Le graphe d'objets (base de données, réglages
     * du compte) est construit au lancement : changer de compte passe donc par un redémarrage.
     */
    fun restart() {
        val intent = android.content.Intent(this, com.alpha.player.ui.MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(intent)
        Runtime.getRuntime().exit(0)
    }

    fun applyLanguage(tag: String) {
        val locales = if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    /**
     * Cache d'images strictement borné pour un appareil 2 Go :
     * 8 % du tas en mémoire, 40 Mo sur disque, bitmaps RGB_565 (moitié moins de RAM), pas de fondu.
     */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(graph.http)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.08).build() }
        .diskCache { DiskCache.Builder().directory(File(cacheDir, "images")).maxSizeBytes(40L * 1024 * 1024).build() }
        .allowRgb565(true)
        .crossfade(false)
        .respectCacheHeaders(false)
        .build()

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            graph.stats.lowMemoryEvents++
            coil.Coil.imageLoader(this).memoryCache?.clear()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        graph.stats.lowMemoryEvents++
        coil.Coil.imageLoader(this).memoryCache?.clear()
    }
}
