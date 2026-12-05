package com.alpha.player.data.xtream

import com.alpha.player.core.Redact
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

/** Compte Xtream. Ne jamais journaliser cet objet. */
data class XtreamAccount(val baseUrl: String, val username: String, val password: String) {
    override fun toString() = "XtreamAccount(${Redact.host(baseUrl)}, ***)"
}

class ApiException(val reason: Reason, message: String, val httpCode: Int = 0) : IOException(message) {
    enum class Reason { NETWORK, HTTP, AUTH, FORMAT, CLEARTEXT }
}

/** Construction des URLs Xtream. Pure, testée unitairement. */
object XtreamUrls {
    /**
     * Reconnaît un lien de liste Xtream (« …/get.php?username=…&password=… ») et en extrait le compte.
     * Ces listes complètes peuvent dépasser 250 Mo ; l'API Xtream du même serveur fournit le même
     * catalogue par morceaux. Retourne null pour tout autre lien M3U.
     */
    fun accountFromPlaylistUrl(url: String): XtreamAccount? = try {
        val u = java.net.URI(url.trim())
        val scheme = u.scheme?.lowercase()
        val params = (u.rawQuery ?: "").split('&').mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i).lowercase() to java.net.URLDecoder.decode(it.substring(i + 1), "UTF-8")
        }.toMap()
        val user = params["username"]
        val pass = params["password"]
        if ((scheme == "http" || scheme == "https") && u.host != null && u.path.orEmpty().endsWith("/get.php") &&
            !user.isNullOrEmpty() && !pass.isNullOrEmpty()
        ) {
            val port = if (u.port > 0) ":${u.port}" else ""
            XtreamAccount("$scheme://${u.host}$port", user, pass)
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    /** Normalise ce que l'utilisateur a saisi : schéma par défaut, pas de slash final ni de chemin d'API. */
    fun normalizeBase(input: String): String {
        var s = input.trim()
        if (s.isEmpty()) return s
        if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
        s = s.substringBefore("/player_api.php").substringBefore("/get.php")
        return s.trimEnd('/')
    }

    fun api(a: XtreamAccount, action: String? = null, extra: String = ""): String {
        val act = if (action != null) "&action=$action" else ""
        return "${a.baseUrl}/player_api.php?username=${enc(a.username)}&password=${enc(a.password)}$act$extra"
    }

    fun live(a: XtreamAccount, id: Long, ext: String) = "${a.baseUrl}/live/${enc(a.username)}/${enc(a.password)}/$id.$ext"
    fun movie(a: XtreamAccount, id: Long, ext: String?) = "${a.baseUrl}/movie/${enc(a.username)}/${enc(a.password)}/$id.${ext ?: "mp4"}"
    fun episode(a: XtreamAccount, id: Long, ext: String?) = "${a.baseUrl}/series/${enc(a.username)}/${enc(a.password)}/$id.${ext ?: "mp4"}"

    /**
     * Variantes HTTPS à essayer avant l'URL saisie, pour privilégier le chiffrement
     * quand le fournisseur le propose.
     */
    fun httpsCandidates(base: String): List<String> {
        val url = base.toHttpUrlOrNull() ?: return emptyList()
        if (url.isHttps) return emptyList()
        val host = if (url.host.contains(':')) "[${url.host}]" else url.host
        val out = ArrayList<String>()
        if (url.port != 80) out += "https://$host:${url.port}"
        out += "https://$host"
        return out
    }
}

class XtreamApi(baseClient: OkHttpClient) {
    /** Les appels portant les identifiants ne suivent que des redirections sûres (voir RedirectGuard). */
    private val client: OkHttpClient = baseClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addInterceptor(com.alpha.player.core.RedirectGuardInterceptor())
        .build()

    /**
     * Listes et catalogues complets : certains serveurs mettent plus de 30 s à produire le premier
     * octet (34 s mesurés sur une liste M3U réelle). Délai de lecture élargi pour ces seuls appels.
     */
    private val bulkClient: OkHttpClient = client.newBuilder()
        .readTimeout(BULK_READ_TIMEOUT_S, java.util.concurrent.TimeUnit.SECONDS)
        .build()


    private suspend fun <T> get(url: String, quick: Boolean = false, parse: (JsonReader) -> T): T = withContext(Dispatchers.IO) {
        val http = if (quick) {
            client.newBuilder()
                .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(6, java.util.concurrent.TimeUnit.SECONDS)
                .build()
        } else {
            client
        }
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        try {
            http.newCall(request).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) throw ApiException(ApiException.Reason.AUTH, "HTTP ${resp.code}", resp.code)
                if (!resp.isSuccessful) throw ApiException(ApiException.Reason.HTTP, "HTTP ${resp.code}", resp.code)
                val body = resp.body ?: throw ApiException(ApiException.Reason.FORMAT, "empty body")
                JsonReader(body.charStream()).use { reader ->
                    reader.isLenient = true
                    try {
                        parse(reader)
                    } catch (e: ApiException) {
                        throw e
                    } catch (e: IOException) {
                        if (e is java.net.SocketTimeoutException || e is java.net.SocketException) throw e
                        throw ApiException(ApiException.Reason.FORMAT, "invalid JSON")
                    } catch (e: RuntimeException) {
                        throw ApiException(ApiException.Reason.FORMAT, "invalid JSON")
                    }
                }
            }
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            val msg = e.message.orEmpty()
            if (msg.contains("CLEARTEXT", true)) {
                throw ApiException(ApiException.Reason.CLEARTEXT, Redact.host(url))
            }
            if (msg.startsWith("REDIRECT_BLOCKED")) throw ApiException(ApiException.Reason.NETWORK, msg)
            throw ApiException(ApiException.Reason.NETWORK, e.javaClass.simpleName + ": " + Redact.message(msg))
        }
    }

    /**
     * Télécharge une réponse volumineuse vers un fichier temporaire (mémoire constante).
     * Le catalogue est ensuite analysé depuis le disque dans une transaction courte.
     */
    suspend fun download(url: String, target: java.io.File): Long = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).build()
        try {
            bulkClient.newCall(request).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) throw ApiException(ApiException.Reason.AUTH, "HTTP ${resp.code}", resp.code)
                if (!resp.isSuccessful) throw ApiException(ApiException.Reason.HTTP, "HTTP ${resp.code}", resp.code)
                val body = resp.body ?: throw ApiException(ApiException.Reason.FORMAT, "empty body")
                target.outputStream().use { out -> body.byteStream().copyTo(out, 64 * 1024) }
            }
        } catch (e: ApiException) {
            throw e
        } catch (e: IOException) {
            target.delete()
            val msg = e.message.orEmpty()
            if (msg.contains("CLEARTEXT", true)) throw ApiException(ApiException.Reason.CLEARTEXT, Redact.host(url))
            if (msg.startsWith("REDIRECT_BLOCKED")) throw ApiException(ApiException.Reason.NETWORK, msg)
            throw ApiException(ApiException.Reason.NETWORK, e.javaClass.simpleName + ": " + Redact.message(msg))
        }
    }

    suspend fun authenticate(a: XtreamAccount, quick: Boolean = false): XtreamAuth {
        val auth = get(XtreamUrls.api(a), quick) { XtreamParser.parseAuth(it) }
        if (!auth.authenticated) throw ApiException(ApiException.Reason.AUTH, auth.status ?: "auth=0")
        return auth
    }

    suspend fun categories(a: XtreamAccount, action: String, onItem: (RawCategory) -> Unit): Int =
        get(XtreamUrls.api(a, action)) { XtreamParser.parseCategories(it, onItem) }

    suspend fun seriesInfo(a: XtreamAccount, seriesId: Long): SeriesInfo =
        get(XtreamUrls.api(a, "get_series_info", "&series_id=$seriesId")) { XtreamParser.parseSeriesInfo(it) }

    suspend fun vodInfo(a: XtreamAccount, vodId: Long): VodInfo =
        get(XtreamUrls.api(a, "get_vod_info", "&vod_id=$vodId")) { XtreamParser.parseVodInfo(it) }

    suspend fun shortEpg(a: XtreamAccount, streamId: Long, limit: Int): List<EpgListing> =
        get(XtreamUrls.api(a, "get_short_epg", "&stream_id=$streamId&limit=$limit")) { XtreamParser.parseShortEpg(it) }

    private companion object {
        const val BULK_READ_TIMEOUT_S = 120L
    }
}
