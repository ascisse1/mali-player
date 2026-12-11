package com.alpha.player.data

import android.content.Context
import com.alpha.player.data.db.AlphaDb
import com.alpha.player.data.db.CategoryEntity
import com.alpha.player.data.db.EpgEntity
import com.alpha.player.data.db.FavoriteEntity
import com.alpha.player.data.db.ChannelHealthEntity
import com.alpha.player.data.db.HiddenCategoryEntity
import com.alpha.player.data.db.HistoryEntity
import com.alpha.player.data.db.StreamPrefEntity
import com.alpha.player.data.db.LockedCategoryEntity
import com.alpha.player.data.db.StreamEntity
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.m3u.M3uParser
import com.alpha.player.data.xtream.ApiException
import com.alpha.player.data.xtream.SeriesInfo
import com.alpha.player.data.xtream.VodInfo
import com.alpha.player.data.xtream.XtreamAccount
import com.alpha.player.data.xtream.XtreamApi
import com.alpha.player.data.xtream.XtreamAuth
import com.alpha.player.data.xtream.XtreamParser
import com.alpha.player.data.xtream.XtreamUrls
import com.alpha.player.player.PlayRequest
import com.alpha.player.player.SourceCandidate
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

data class SyncState(val type: Int, val count: Int, val running: Boolean, val error: ApiException? = null)

/** Calcul des URLs candidates pour un flux. Pur, testé unitairement. */
object SourceResolver {
    const val HLS_MIME = "application/x-mpegURL"
    private val knownExt = setOf("ts", "mp4", "mkv", "avi", "mov", "flv", "mpg", "mpeg", "webm", "m4v", "mp3", "aac", "wmv")

    fun forDirectUrl(url: String): List<SourceCandidate> {
        val ext = url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()
        return when {
            ext == "m3u8" || ext == "m3u" -> listOf(SourceCandidate(url, HLS_MIME))
            ext in knownExt -> listOf(SourceCandidate(url, null))
            // Extension inconnue : on laisse Media3 détecter, puis on tente HLS en secours.
            else -> listOf(SourceCandidate(url, null), SourceCandidate(url, HLS_MIME))
        }
    }

    /**
     * Direct Xtream : MPEG-TS d'abord (zapping le plus rapide), HLS en secours — ou l'inverse
     * selon le réglage. Seuls les formats autorisés par le fournisseur sont proposés.
     */
    fun forXtreamLive(a: XtreamAccount, id: Long, preference: String, allowed: List<String>): List<SourceCandidate> {
        val ts = SourceCandidate(XtreamUrls.live(a, id, "ts"), null)
        val hls = SourceCandidate(XtreamUrls.live(a, id, "m3u8"), HLS_MIME)
        val tsOk = allowed.isEmpty() || "ts" in allowed
        val hlsOk = allowed.isEmpty() || "m3u8" in allowed
        val order = if (preference == "hls") listOf(hls to hlsOk, ts to tsOk) else listOf(ts to tsOk, hls to hlsOk)
        return order.filter { it.second }.map { it.first }.ifEmpty { listOf(ts) }
    }

    private val adult = Regex("(?i)(adult|xxx|porn|\\+ ?18|18 ?\\+)")
    fun isAdultName(name: String) = adult.containsMatchIn(name)

    /** Identifiant stable pour une entrée M3U (FNV-1a 64 bits de l'URL). */
    fun stableId(url: String): Long {
        var h = -0x340d631b7bdddcdbL
        for (c in url) {
            h = h xor c.code.toLong()
            h *= 0x100000001b3L
        }
        return h and Long.MAX_VALUE
    }
}

class Repository(
    private val ctx: Context,
    private val db: AlphaDb,
    private val api: XtreamApi,
    private val credentials: CredentialStore,
    private val settings: Settings,
) {
    val dao = db.dao()

    private var cached: Account? = null
    private var loaded = false

    private val _sync = MutableStateFlow<SyncState?>(null)
    val sync: StateFlow<SyncState?> = _sync
    private val syncMutex = Mutex()

    @Synchronized
    fun account(): Account? {
        if (!loaded) {
            cached = credentials.load()
            loaded = true
        }
        return cached
    }

    val isXtream: Boolean get() = account() is Account.Xtream
    private val xtream: XtreamAccount? get() = (account() as? Account.Xtream)?.account

    @Synchronized
    private fun setAccount(a: Account?) {
        cached = a
        loaded = true
        if (a == null) credentials.clear() else credentials.save(a)
    }

    // --- Connexion -------------------------------------------------------------------------

    /**
     * Authentifie le compte. HTTPS est essayé en premier (délai court) ; l'URL saisie n'est
     * utilisée qu'en repli. Retourne les informations de compte du fournisseur.
     */
    suspend fun loginXtream(server: String, username: String, password: String, addNew: Boolean = false): XtreamAuth {
        val base = XtreamUrls.normalizeBase(server)
        var chosen: XtreamAccount? = null
        var auth: XtreamAuth? = null
        for (candidate in XtreamUrls.httpsCandidates(base)) {
            val acc = XtreamAccount(candidate, username.trim(), password)
            try {
                auth = api.authenticate(acc, quick = true)
                chosen = acc
                break
            } catch (e: ApiException) {
                // Identifiants refusés en HTTPS : inutile de les renvoyer en clair.
                if (e.reason == ApiException.Reason.AUTH) throw e
            }
        }
        if (chosen == null) {
            val acc = XtreamAccount(base, username.trim(), password)
            auth = api.authenticate(acc)
            chosen = acc
        }
        val info = auth!!
        activate(Account.Xtream(chosen), addNew)
        settings.accountExpirySec = info.expiresAtSec ?: 0
        settings.accountMaxConnections = info.maxConnections ?: 0
        settings.allowedFormats = info.allowedFormats
        return info
    }

    /**
     * @return true si le lien était un accès Xtream et que la connexion a été faite par l'API
     * (catalogue chargé par morceaux) ; false si la liste M3U sera téléchargée telle quelle.
     */
    suspend fun loginM3u(url: String, addNew: Boolean = false): Boolean {
        XtreamUrls.accountFromPlaylistUrl(url)?.let { acc ->
            try {
                loginXtream(acc.baseUrl, acc.username, acc.password, addNew)
                return true
            } catch (_: ApiException) {
                // Le serveur n'offre pas l'API : on retombe sur la liste M3U.
            }
        }
        activate(Account.M3u(url.trim()), addNew)
        return false
    }

    /**
     * Enregistre le compte validé. [addNew] : compte supplémentaire, avec sa propre base — l'appelant
     * doit redémarrer l'application ([com.alpha.player.AlphaApp.restart]) pour basculer dessus.
     * Sinon le compte actif est remplacé et son catalogue vidé.
     */
    private suspend fun activate(account: Account, addNew: Boolean) {
        if (addNew && credentials.accounts().isNotEmpty()) {
            val id = credentials.add(account)
            synchronized(this) {
                cached = account
                loaded = true
            }
            settings.scope = id
        } else {
            clearCatalog()
            setAccount(account)
        }
    }

    /** Connexion abandonnée (liste M3U illisible) : le compte tout juste enregistré est retiré. */
    suspend fun cancelLogin() {
        clearCatalog()
        credentials.remove(credentials.activeId)
        synchronized(this) {
            cached = null
            loaded = false
        }
    }

    fun savedAccounts() = credentials.accounts()
    val activeAccountId: String get() = credentials.activeId

    /** Bascule sur un autre compte enregistré ; l'appelant redémarre ensuite l'application. */
    fun switchAccount(id: String) = credentials.setActive(id)

    /**
     * Déconnecte le compte actif et efface ses données locales. S'il reste d'autres comptes, le
     * premier devient actif. L'appelant redémarre ensuite l'application.
     */
    suspend fun logout() {
        val id = credentials.activeId
        clearCatalog()
        withContext(Dispatchers.IO) { db.close() }
        if (id.isNotEmpty()) ctx.deleteDatabase(CredentialStore.databaseName(id))
        credentials.remove(id)
        synchronized(this) {
            cached = null
            loaded = false
        }
    }

    private suspend fun clearCatalog() = withContext(Dispatchers.IO) {
        db.clearAllTables()
        settings.clearAccountData()
    }

    // --- Synchronisation -------------------------------------------------------------------

    /**
     * Synchronise un type de contenu. Déclenchée uniquement à la demande (première ouverture
     * d'une rubrique ou bouton « Actualiser ») : aucune synchronisation en arrière-plan.
     */
    suspend fun sync(type: Int): Int = syncMutex.withLock {
        _sync.value = SyncState(type, 0, true)
        try {
            val n = when (val acc = account()) {
                is Account.Xtream -> syncXtream(acc.account, type)
                is Account.M3u -> syncM3u(acc.url, type)
                null -> 0
            }
            _sync.value = SyncState(type, n, false)
            n
        } catch (e: ApiException) {
            _sync.value = SyncState(type, 0, false, e)
            throw e
        }
    }

    private suspend fun syncXtream(a: XtreamAccount, type: Int): Int = withContext(Dispatchers.IO) {
        val (catAction, streamAction) = when (type) {
            StreamType.LIVE -> "get_live_categories" to "get_live_streams"
            StreamType.VOD -> "get_vod_categories" to "get_vod_streams"
            else -> "get_series_categories" to "get_series"
        }
        val cats = ArrayList<CategoryEntity>()
        api.categories(a, catAction) { cats += CategoryEntity(type, it.id, it.name, cats.size) }
        val adultCats = cats.filter { SourceResolver.isAdultName(it.name) }.mapTo(HashSet()) { it.id }

        val tmp = File(ctx.cacheDir, "sync_$type.json")
        try {
            api.download(XtreamUrls.api(a, streamAction), tmp)
            val frenchCats = cats.filter { CatalogTags.isFrench(it.name) }.mapTo(HashSet()) { it.id }
            var count = 0
            // Transaction unique : en cas d'échec, l'ancien catalogue reste intact.
            db.runInTransaction {
                dao.deleteCategoriesSync(type)
                dao.deleteStreamsSync(type)
                dao.insertCategoriesSync(cats)
                val batch = ArrayList<StreamEntity>(BATCH)
                JsonReader(tmp.bufferedReader()).use { reader ->
                    reader.isLenient = true
                    XtreamParser.parseStreams(reader) { s ->
                        batch += StreamEntity(
                            type, s.id, s.name, s.icon, s.categoryId, count, s.epgChannelId, s.ext, null,
                            s.adult || s.categoryId in adultCats, s.rating, s.addedAt,
                            year = if (s.year > 0) s.year else CatalogTags.year(s.name),
                            genre = s.genre,
                            actors = s.actors,
                            french = s.categoryId in frenchCats || CatalogTags.isFrench(s.name),
                            archiveDays = s.archiveDays,
                        )
                        count++
                        if (batch.size >= BATCH) {
                            dao.insertStreamsSync(batch)
                            batch.clear()
                            _sync.value = SyncState(type, count, true)
                        }
                    }
                }
                if (batch.isNotEmpty()) dao.insertStreamsSync(batch)
            }
            settings.setLastSync(type, System.currentTimeMillis())
            settings.setFiltersIndexed(type)
            count
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException(ApiException.Reason.FORMAT, e.javaClass.simpleName)
        } finally {
            tmp.delete()
        }
    }

    /** Une liste M3U contient tous les types : une seule passe les répartit. */
    private suspend fun syncM3u(url: String, requestedType: Int): Int = withContext(Dispatchers.IO) {
        val tmp = File(ctx.cacheDir, "sync_m3u.m3u")
        try {
            if (url.startsWith("content://")) {
                ctx.contentResolver.openInputStream(android.net.Uri.parse(url))?.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                } ?: throw ApiException(ApiException.Reason.NETWORK, "content unavailable")
            } else {
                api.download(url, tmp)
            }
            val counts = IntArray(3)
            db.runInTransaction {
                val groups = Array(3) { LinkedHashMap<String, String>() }
                for (t in 0..2) {
                    dao.deleteCategoriesSync(t)
                    dao.deleteStreamsSync(t)
                }
                val batch = ArrayList<StreamEntity>(BATCH)
                var position = 0
                tmp.bufferedReader().use { reader ->
                    M3uParser.parse(reader) { e ->
                        val g = groups[e.type]
                        val groupName = e.group.ifBlank { "—" }
                        val catId = g.getOrPut(groupName) { "g${g.size}" }
                        batch += StreamEntity(
                            e.type, SourceResolver.stableId(e.url), e.name, e.logo, catId, position++, e.tvgId, null, e.url,
                            SourceResolver.isAdultName(groupName), null,
                            year = CatalogTags.year(e.name),
                            french = CatalogTags.isFrench(groupName) || CatalogTags.isFrench(e.name),
                        )
                        counts[e.type]++
                        if (batch.size >= BATCH) {
                            dao.insertStreamsSync(batch)
                            batch.clear()
                            _sync.value = SyncState(requestedType, position, true)
                        }
                    }
                }
                if (batch.isNotEmpty()) dao.insertStreamsSync(batch)
                for (t in 0..2) {
                    var i = 0
                    dao.insertCategoriesSync(groups[t].map { (name, id) -> CategoryEntity(t, id, name, i++) })
                }
            }
            if (counts.sum() == 0) throw ApiException(ApiException.Reason.FORMAT, "empty playlist")
            val now = System.currentTimeMillis()
            for (t in 0..2) {
                settings.setLastSync(t, now)
                settings.setFiltersIndexed(t)
            }
            counts[requestedType.coerceIn(0, 2)]
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException(ApiException.Reason.FORMAT, e.javaClass.simpleName)
        } finally {
            tmp.delete()
        }
    }

    // --- Lecture ---------------------------------------------------------------------------

    fun requestFor(s: StreamEntity, startPositionMs: Long = 0): PlayRequest? =
        buildRequest(s.type, s.id, s.name, s.icon, s.ext, s.directUrl, startPositionMs)

    fun requestFor(h: HistoryEntity, resume: Boolean): PlayRequest? =
        buildRequest(h.type, h.id, h.name, h.icon, h.ext, h.directUrl, if (resume) h.positionMs else 0, h.parentId)

    fun buildRequest(
        type: Int, id: Long, name: String, icon: String?, ext: String?, directUrl: String?, startMs: Long, parentId: Long = 0,
    ): PlayRequest? {
        val live = type == StreamType.LIVE
        val candidates = if (directUrl != null) {
            SourceResolver.forDirectUrl(directUrl)
        } else {
            val a = xtream ?: return null
            when (type) {
                StreamType.LIVE -> SourceResolver.forXtreamLive(a, id, settings.liveFormat, settings.allowedFormats)
                StreamType.VOD -> listOf(SourceCandidate(XtreamUrls.movie(a, id, ext), null))
                StreamType.EPISODE -> listOf(SourceCandidate(XtreamUrls.episode(a, id, ext), null))
                else -> return null
            }
        }
        return PlayRequest(type, id, name, icon, ext, directUrl, live, candidates, if (live) 0 else startMs, parentId)
    }

    suspend fun recordHistory(r: PlayRequest, positionMs: Long, durationMs: Long) {
        dao.upsertHistory(
            HistoryEntity(r.type, r.id, r.title, r.icon, r.ext, r.directUrl, positionMs, durationMs, System.currentTimeMillis(), r.parentId),
        )
        dao.trimHistory(200)
        if (r.type == StreamType.LIVE) settings.lastChannelId = r.id
    }

    suspend fun toggleFavorite(type: Int, id: Long): Boolean {
        val fav = dao.isFavorite(type, id)
        if (fav) dao.deleteFavorite(type, id) else dao.insertFavorite(FavoriteEntity(type, id, System.currentTimeMillis()))
        return !fav
    }

    // --- Catégories / contrôle parental ----------------------------------------------------

    /**
     * Catégories affichées : sans les catégories vides, sans celles que l'utilisateur a masquées,
     * et sans les catégories pour adultes quand le filtre est actif.
     */
    suspend fun visibleCategories(type: Int): List<CategoryEntity> {
        val used = dao.usedCategoryIds(type).toHashSet()
        val hidden = dao.hiddenCategoryIds(type).toHashSet()
        val hideAdult = settings.hideAdult
        return dao.categories(type).filter {
            it.id in used && it.id !in hidden && !(hideAdult && SourceResolver.isAdultName(it.name))
        }
    }

    suspend fun hideCategory(type: Int, id: String) = dao.hideCategory(HiddenCategoryEntity(type, id))

    // --- Préférences par flux / santé des chaînes ------------------------------------------

    suspend fun resizeMode(type: Int, id: Long): Int? = dao.resizeMode(type, id)

    suspend fun saveResizeMode(type: Int, id: Long, mode: Int) = dao.savePref(StreamPrefEntity(type, id, mode))

    /** Résultat réel d'une ouverture de chaîne : première image obtenue ([ok]) ou échec définitif. */
    suspend fun recordChannelOutcome(id: Long, ok: Boolean, startupMs: Long) {
        val old = dao.health(id)
        dao.saveHealth(
            ChannelHealthEntity(
                id,
                (old?.plays ?: 0) + 1,
                (old?.failures ?: 0) + if (ok) 0 else 1,
                ok,
                if (ok) startupMs else old?.lastStartupMs ?: 0,
                System.currentTimeMillis(),
            ),
        )
    }

    suspend fun setCategoryLocked(type: Int, id: String, locked: Boolean) {
        if (locked) dao.lockCategory(LockedCategoryEntity(type, id)) else dao.unlockCategory(type, id)
    }

    // --- Séries / EPG ----------------------------------------------------------------------

    // Fiches déjà consultées : gardées en mémoire (quelques-unes) pour ne pas redemander au serveur.
    private val seriesCache = object : LinkedHashMap<Long, SeriesInfo>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, SeriesInfo>?) = size > 6
    }
    private val vodCache = object : LinkedHashMap<Long, VodInfo>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, VodInfo>?) = size > 30
    }

    suspend fun seriesInfo(seriesId: Long): SeriesInfo {
        val a = xtream ?: throw ApiException(ApiException.Reason.FORMAT, "not xtream")
        synchronized(seriesCache) { seriesCache[seriesId] }?.let { return it }
        return api.seriesInfo(a, seriesId).also { synchronized(seriesCache) { seriesCache[seriesId] = it } }
    }

    /** Fiche d'un film ; null pour une liste M3U ou si le serveur ne la fournit pas. */
    suspend fun vodInfo(vodId: Long): VodInfo? {
        val a = xtream ?: return null
        synchronized(vodCache) { vodCache[vodId] }?.let { return it }
        return try {
            api.vodInfo(a, vodId).also { synchronized(vodCache) { vodCache[vodId] = it } }
        } catch (_: ApiException) {
            null
        }
    }

    private val epgMutex = Mutex()
    private val epgFetchedAt = object : LinkedHashMap<Long, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Long>?) = size > 300
    }

    /**
     * EPG progressif : le guide d'UNE chaîne est demandé quand elle est consultée, mis en cache
     * 30 minutes, et une seule requête EPG circule à la fois. Jamais de téléchargement XMLTV global.
     */
    suspend fun epg(streamId: Long, limit: Int = 12): List<EpgEntity> {
        val a = xtream ?: return emptyList()
        val now = System.currentTimeMillis()
        epgMutex.withLock {
            val last = epgFetchedAt[streamId] ?: 0
            if (now - last > 30 * 60_000L) {
                try {
                    val items = api.shortEpg(a, streamId, limit)
                    epgFetchedAt[streamId] = now
                    if (items.isNotEmpty()) {
                        dao.insertEpg(items.map { EpgEntity(streamId, it.startMs, it.endMs, it.title, it.description) })
                    }
                } catch (_: ApiException) {
                    // On retombe sur le cache local.
                }
            }
        }
        return dao.epg(streamId, now, limit)
    }

    suspend fun purgeOldEpg() = dao.purgeEpg(System.currentTimeMillis() - 6 * 3_600_000L)

    private companion object {
        const val BATCH = 500
    }
}
