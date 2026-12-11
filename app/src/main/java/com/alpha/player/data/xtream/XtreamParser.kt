package com.alpha.player.data.xtream

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.util.Base64

data class XtreamAuth(
    val authenticated: Boolean,
    val status: String?,
    val expiresAtSec: Long?,
    val isTrial: Boolean,
    val activeConnections: Int?,
    val maxConnections: Int?,
    val allowedFormats: List<String>,
    val serverProtocol: String?,
    val httpsPort: String?,
    val timezone: String?,
)

data class RawCategory(val id: String, val name: String)

data class RawStream(
    val id: Long,
    val name: String,
    val icon: String?,
    val categoryId: String,
    val epgChannelId: String?,
    val ext: String?,
    val adult: Boolean,
    val rating: String?,
    val addedAt: Long = 0,
    val year: Int = 0,
    val genre: String? = null,
    val actors: String? = null,
    /** Nombre de jours d'archives (rattrapage) annoncés pour une chaîne ; 0 si aucun. */
    val archiveDays: Int = 0,
)

data class Episode(
    val id: Long,
    val season: Int,
    val number: Int,
    val title: String,
    val ext: String?,
    val durationSecs: Long?,
    val image: String?,
    val plot: String?,
)

data class SeriesInfo(
    val name: String?,
    val plot: String?,
    val cover: String?,
    val episodes: List<Episode>,
    val backdrop: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val trailer: String? = null,
)

/** Fiche d'un film (get_vod_info). Tous les champs sont facultatifs : les panneaux en omettent beaucoup. */
data class VodInfo(
    val plot: String? = null,
    val cover: String? = null,
    val backdrop: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val year: String? = null,
    val rating: String? = null,
    val durationSecs: Long? = null,
    val trailer: String? = null,
)

data class EpgListing(val startMs: Long, val endMs: Long, val title: String, val description: String?)

/**
 * Analyse en flux (JsonReader) des réponses de l'API Xtream Codes.
 * Aucune réponse n'est chargée entièrement en mémoire : un catalogue de 30 000 chaînes
 * est traité élément par élément. Les panneaux Xtream étant peu rigoureux sur les types
 * (nombres en chaînes, null, objets vides), chaque lecture est tolérante.
 */
object XtreamParser {

    fun JsonReader.str(): String? = when (peek()) {
        JsonToken.NULL -> {
            nextNull(); null
        }
        JsonToken.STRING, JsonToken.NUMBER -> nextString()
        JsonToken.BOOLEAN -> nextBoolean().toString()
        else -> {
            skipValue(); null
        }
    }

    private fun JsonReader.long(): Long? = str()?.trim()?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }

    private fun JsonReader.flag(): Boolean = str()?.trim()?.let { it == "1" || it.equals("true", true) } ?: false

    private inline fun JsonReader.obj(onField: (String) -> Unit): Boolean {
        if (peek() != JsonToken.BEGIN_OBJECT) {
            skipValue(); return false
        }
        beginObject()
        while (hasNext()) onField(nextName())
        endObject()
        return true
    }

    private inline fun JsonReader.array(onItem: () -> Unit): Boolean {
        if (peek() != JsonToken.BEGIN_ARRAY) {
            skipValue(); return false
        }
        beginArray()
        while (hasNext()) onItem()
        endArray()
        return true
    }

    fun parseAuth(r: JsonReader): XtreamAuth {
        var auth = false
        var status: String? = null
        var exp: Long? = null
        var trial = false
        var active: Int? = null
        var max: Int? = null
        val formats = ArrayList<String>()
        var protocol: String? = null
        var httpsPort: String? = null
        var tz: String? = null
        // Une réponse qui n'est pas un objet JSON (page HTML, texte) n'est pas une API Xtream :
        // on le signale comme tel plutôt que de conclure à tort à des identifiants refusés.
        if (r.peek() != JsonToken.BEGIN_OBJECT) throw IllegalStateException("not an Xtream API answer")
        r.obj { top ->
            when (top) {
                "user_info" -> r.obj { f ->
                    when (f) {
                        "auth" -> auth = r.flag()
                        "status" -> status = r.str()
                        "exp_date" -> exp = r.long()
                        "is_trial" -> trial = r.flag()
                        "active_cons" -> active = r.long()?.toInt()
                        "max_connections" -> max = r.long()?.toInt()
                        "allowed_output_formats" -> r.array { r.str()?.let { formats += it.lowercase() } }
                        else -> r.skipValue()
                    }
                }
                "server_info" -> r.obj { f ->
                    when (f) {
                        "server_protocol" -> protocol = r.str()
                        "https_port" -> httpsPort = r.str()
                        "timezone" -> tz = r.str()
                        else -> r.skipValue()
                    }
                }
                else -> r.skipValue()
            }
        }
        return XtreamAuth(auth, status, exp, trial, active, max, formats, protocol, httpsPort, tz)
    }

    fun parseCategories(r: JsonReader, onItem: (RawCategory) -> Unit): Int {
        var n = 0
        r.array {
            var id: String? = null
            var name: String? = null
            r.obj { f ->
                when (f) {
                    "category_id" -> id = r.str()
                    "category_name" -> name = r.str()
                    else -> r.skipValue()
                }
            }
            if (id != null) {
                onItem(RawCategory(id!!, name?.trim().orEmpty().ifEmpty { id!! }))
                n++
            }
        }
        return n
    }

    /** Valable pour get_live_streams, get_vod_streams et get_series. */
    fun parseStreams(r: JsonReader, onItem: (RawStream) -> Unit): Int {
        var n = 0
        r.array {
            var id: Long? = null
            var name: String? = null
            var icon: String? = null
            var cat: String? = null
            var epg: String? = null
            var ext: String? = null
            var adult = false
            var rating: String? = null
            var added = 0L
            var year = 0
            var genre: String? = null
            var actors: String? = null
            var archive = false
            var archiveDays = 0
            r.obj { f ->
                when (f) {
                    "tv_archive" -> archive = r.flag()
                    "tv_archive_duration" -> archiveDays = r.long()?.toInt()?.coerceIn(0, 365) ?: archiveDays
                    // Présents dans le catalogue de certains fournisseurs seulement (toujours pour les séries).
                    "year", "releaseDate", "release_date", "releasedate" ->
                        com.alpha.player.data.CatalogTags.year(r.str()).takeIf { it > 0 }?.let { year = it }
                    "genre" -> genre = r.str()?.trim()?.takeIf { it.isNotEmpty() } ?: genre
                    "cast" -> actors = r.str()?.trim()?.takeIf { it.isNotEmpty() } ?: actors
                    "stream_id", "series_id" -> id = r.long() ?: id
                    "name" -> name = r.str()
                    "stream_icon", "cover" -> icon = r.str()?.takeIf { it.isNotBlank() } ?: icon
                    "category_id" -> cat = r.str()
                    "epg_channel_id" -> epg = r.str()?.takeIf { it.isNotBlank() }
                    "container_extension" -> ext = r.str()?.takeIf { it.isNotBlank() }
                    "is_adult" -> adult = r.flag()
                    "rating" -> rating = r.str()?.takeIf { it.isNotBlank() && it != "0" }
                    "added", "last_modified" -> added = r.long()?.takeIf { it > 0 } ?: added
                    else -> r.skipValue()
                }
            }
            val sid = id
            if (sid != null) {
                onItem(RawStream(sid, name?.trim().orEmpty().ifEmpty { "#$sid" }, icon, cat.orEmpty(), epg, ext, adult, rating, added, year, genre, actors, if (archive) archiveDays.coerceAtLeast(1) else 0))
                n++
            }
        }
        return n
    }

    fun parseSeriesInfo(r: JsonReader): SeriesInfo {
        var name: String? = null
        var plot: String? = null
        var cover: String? = null
        var backdrop: String? = null
        var genre: String? = null
        var cast: String? = null
        var year: String? = null
        var rating: String? = null
        var trailer: String? = null
        val episodes = ArrayList<Episode>()
        r.obj { top ->
            when (top) {
                "info" -> r.obj { f ->
                    when (f) {
                        "name" -> name = r.str()
                        "plot" -> plot = r.str()
                        "cover" -> cover = r.str()
                        "backdrop_path" -> backdrop = firstText(r) ?: backdrop
                        "genre" -> genre = r.str()?.takeIf { it.isNotBlank() }
                        "cast" -> cast = r.str()?.takeIf { it.isNotBlank() }
                        "youtube_trailer" -> trailer = r.str()?.takeIf { it.isNotBlank() }
                        "releaseDate", "release_date", "year" -> year = r.str()?.take(4)?.takeIf { it.toIntOrNull() != null } ?: year
                        "rating" -> rating = r.str()?.takeIf { it.isNotBlank() && it != "0" }
                        else -> r.skipValue()
                    }
                }
                "episodes" -> when (r.peek()) {
                    // Forme courante : {"1":[...],"2":[...]}
                    JsonToken.BEGIN_OBJECT -> r.obj { season ->
                        val fallback = season.toIntOrNull() ?: 0
                        r.array { parseEpisode(r, fallback)?.let { episodes += it } }
                    }
                    // Variante : [[...],[...]]
                    JsonToken.BEGIN_ARRAY -> {
                        var idx = 0
                        r.array {
                            idx++
                            val fallback = idx
                            r.array { parseEpisode(r, fallback)?.let { episodes += it } }
                        }
                    }
                    else -> r.skipValue()
                }
                else -> r.skipValue()
            }
        }
        episodes.sortWith(compareBy({ it.season }, { it.number }))
        return SeriesInfo(name, plot, cover, episodes, backdrop, genre, cast, year, rating, trailer)
    }

    /** Champ tantôt texte, tantôt tableau de textes (backdrop_path) : retourne le premier texte non vide. */
    private fun firstText(r: JsonReader): String? = when (r.peek()) {
        JsonToken.BEGIN_ARRAY -> {
            var first: String? = null
            r.array { val v = r.str(); if (first == null && !v.isNullOrBlank()) first = v }
            first
        }
        else -> r.str()?.takeIf { it.isNotBlank() }
    }

    fun parseVodInfo(r: JsonReader): VodInfo {
        var v = VodInfo()
        r.obj { top ->
            when (top) {
                "info" -> r.obj { f ->
                    when (f) {
                        "plot", "description" -> v = v.copy(plot = r.str()?.takeIf { it.isNotBlank() } ?: v.plot)
                        "movie_image", "cover_big" -> v = v.copy(cover = r.str()?.takeIf { it.isNotBlank() } ?: v.cover)
                        "backdrop_path" -> v = v.copy(backdrop = firstText(r) ?: v.backdrop)
                        "genre" -> v = v.copy(genre = r.str()?.takeIf { it.isNotBlank() })
                        "cast", "actors" -> v = v.copy(cast = r.str()?.takeIf { it.isNotBlank() } ?: v.cast)
                        "director" -> v = v.copy(director = r.str()?.takeIf { it.isNotBlank() })
                        "youtube_trailer" -> v = v.copy(trailer = r.str()?.takeIf { it.isNotBlank() } ?: v.trailer)
                        "releasedate", "release_date", "releaseDate", "year" ->
                            v = v.copy(year = r.str()?.take(4)?.takeIf { it.toIntOrNull() != null } ?: v.year)
                        "rating" -> v = v.copy(rating = r.str()?.takeIf { it.isNotBlank() && it != "0" })
                        "duration_secs" -> v = v.copy(durationSecs = r.long()?.takeIf { it > 0 })
                        else -> r.skipValue()
                    }
                }
                else -> r.skipValue()
            }
        }
        return v
    }

    private fun parseEpisode(r: JsonReader, fallbackSeason: Int): Episode? {
        var id: Long? = null
        var season: Int? = null
        var num = 0
        var title: String? = null
        var ext: String? = null
        var duration: Long? = null
        var image: String? = null
        var plot: String? = null
        val ok = r.obj { f ->
            when (f) {
                "id" -> id = r.long()
                "season" -> season = r.long()?.toInt()
                "episode_num" -> num = r.long()?.toInt() ?: 0
                "title" -> title = r.str()
                "container_extension" -> ext = r.str()?.takeIf { it.isNotBlank() }
                "info" -> r.obj { g ->
                    when (g) {
                        "duration_secs" -> duration = r.long()
                        "movie_image" -> image = r.str()?.takeIf { it.isNotBlank() }
                        "plot" -> plot = r.str()
                        else -> r.skipValue()
                    }
                }
                else -> r.skipValue()
            }
        }
        val eid = id
        if (!ok || eid == null) return null
        return Episode(eid, season ?: fallbackSeason, num, title?.trim().orEmpty().ifEmpty { "Episode $num" }, ext, duration, image, plot)
    }

    fun parseShortEpg(r: JsonReader): List<EpgListing> {
        val out = ArrayList<EpgListing>()
        r.obj { top ->
            if (top == "epg_listings") {
                r.array {
                    var title: String? = null
                    var desc: String? = null
                    var start: Long? = null
                    var stop: Long? = null
                    r.obj { f ->
                        when (f) {
                            "title" -> title = r.str()
                            "description" -> desc = r.str()
                            "start_timestamp" -> start = r.long()
                            "stop_timestamp" -> stop = r.long()
                            else -> r.skipValue()
                        }
                    }
                    val s = start
                    val e = stop
                    if (s != null && e != null && e > s) {
                        out += EpgListing(s * 1000, e * 1000, decode(title).ifBlank { "—" }, decode(desc).ifBlank { null })
                    }
                }
            } else {
                r.skipValue()
            }
        }
        return out.sortedBy { it.startMs }
    }

    /** Les titres EPG Xtream sont encodés en Base64 ; certains panneaux les envoient en clair. */
    fun decode(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return try {
            val text = String(Base64.getMimeDecoder().decode(value.trim()), Charsets.UTF_8)
            if (text.any { it == '�' }) value else text.trim()
        } catch (_: IllegalArgumentException) {
            value
        }
    }
}
