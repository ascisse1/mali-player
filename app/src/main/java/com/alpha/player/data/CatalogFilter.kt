package com.alpha.player.data

/**
 * Étiquettes déduites du catalogue (langue, année). Fonctions pures, testées unitairement.
 *
 * Le fournisseur n'indique pas la langue d'un film : elle se lit dans le titre ou dans le nom de la
 * catégorie (« FR | Action », « Film (VF) », « TRUEFRENCH »…). C'est donc une déduction, juste
 * tant que le fournisseur nomme ses contenus de cette façon.
 */
object CatalogTags {
    // Mot entier uniquement : « VOSTFR » (version originale sous-titrée) ou « AFRICA » ne comptent pas.
    private val FRENCH = Regex(
        "(?<![\\p{L}])(FR|VF|VFF|VFQ|VFI|VF2|TRUEFRENCH|FRENCH|FRANCAIS|FRANÇAIS|FRANCAISE|FRANÇAISE|FRANCE|FRANCOPHONE|MULTI)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    )
    private val YEAR = Regex("(?<!\\d)(19[3-9]\\d|20[0-4]\\d)(?!\\d)")

    fun isFrench(text: String?): Boolean = !text.isNullOrBlank() && FRENCH.containsMatchIn(text)

    /** Année de sortie lue dans un texte (« Titre (2021) », « 2021-03-01 ») ; 0 si aucune. La dernière trouvée l'emporte. */
    fun year(text: String?): Int {
        if (text.isNullOrBlank()) return 0
        return YEAR.findAll(text).lastOrNull()?.value?.toInt() ?: 0
    }

    private val SPORT = Regex(
        "sport|(?<![\\p{L}])(foot|football|bein|dazn|espn|nba|nfl|nhl|ufc|wwe|tennis|rugby|basket|boxe|boxing|golf|" +
            "motogp|formula|f1|ligue 1|ligue 2|premier league|laliga|la liga|bundesliga|serie a|champions league|canal\\+ foot)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    )
    private val NOT_SPORT = Regex("transport|passport|sportswear", RegexOption.IGNORE_CASE)

    /** Catégorie ou chaîne de sport d'après son nom (« beIN SPORTS », « FR | FOOT », « Eurosport »…). */
    fun isSport(text: String?): Boolean =
        !text.isNullOrBlank() && SPORT.containsMatchIn(text) && !NOT_SPORT.containsMatchIn(text)

    private val YOUTUBE_ID = Regex("(?:v=|youtu\\.be/|embed/)([A-Za-z0-9_-]{11})")

    /** Identifiant YouTube d'une bande-annonce, donné seul ou dans une adresse ; null s'il n'est pas reconnaissable. */
    fun trailerId(text: String?): String? {
        val t = text?.trim().orEmpty()
        if (t.matches(Regex("[A-Za-z0-9_-]{11}"))) return t
        return YOUTUBE_ID.find(t)?.groupValues?.get(1)
    }

    /** Genres d'un champ « Action, Thriller / Drame » : découpés, nettoyés, sans doublon. */
    fun genres(text: String?): List<String> =
        text.orEmpty().split(',', '/', '|', ';').map { it.trim() }.filter { it.length in 2..30 }.distinctBy { it.lowercase() }

    /** Genres les plus fréquents d'un ensemble de champs, du plus courant au plus rare. */
    fun topGenres(fields: List<String>, limit: Int = 40): List<String> {
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        for (f in fields) for (g in genres(f)) {
            val key = g.lowercase()
            counts[key] = g to ((counts[key]?.second ?: 0) + 1)
        }
        return counts.values.sortedByDescending { it.second }.take(limit).map { it.first }
    }
}

/** Critères choisis par l'utilisateur dans Films ou Séries. */
data class CatalogFilter(
    val frenchOnly: Boolean = false,
    val year: Int = 0,
    val genre: String = "",
    val actor: String = "",
    val sort: Int = SORT_PROVIDER,
) {
    /** Nombre de critères actifs (le tri n'en est pas un). */
    val activeCount: Int get() = listOf(frenchOnly, year > 0, genre.isNotEmpty(), actor.isNotEmpty()).count { it }

    companion object {
        const val SORT_PROVIDER = 0
        const val SORT_RECENT = 1
        const val SORT_YEAR = 2
        const val SORT_RATING = 3
        const val SORT_NAME = 4
    }
}

/** Requête de catalogue construite selon les critères. Fonction pure, testée unitairement. */
object CatalogQuery {
    fun build(
        type: Int,
        category: String,
        text: String,
        showAdult: Boolean,
        filter: CatalogFilter,
        limit: Int,
        offset: Int,
        /** Mode Sport : sans catégorie choisie, on se limite à ces catégories et aux noms contenant « sport ». */
        sportCategories: List<String>? = null,
    ): Pair<String, List<Any>> {
        val sql = StringBuilder("SELECT * FROM streams WHERE type = ?")
        val args = ArrayList<Any>()
        args += type
        if (category.isNotEmpty()) {
            sql.append(" AND categoryId = ?")
            args += category
        }
        if (category.isEmpty() && sportCategories != null) {
            val cats = sportCategories.take(400)
            sql.append(" AND (name LIKE '%sport%'")
            if (cats.isNotEmpty()) {
                sql.append(" OR categoryId IN (").append(cats.joinToString(",") { "?" }).append(")")
                args.addAll(cats)
            }
            sql.append(")")
        }
        if (text.isNotEmpty()) {
            sql.append(" AND name LIKE ?")
            args += "%$text%"
        }
        if (!showAdult) sql.append(" AND adult = 0")
        if (filter.frenchOnly) sql.append(" AND french = 1")
        if (filter.year > 0) {
            sql.append(" AND year = ?")
            args += filter.year
        }
        if (filter.genre.isNotEmpty()) {
            sql.append(" AND genre LIKE ?")
            args += "%${filter.genre}%"
        }
        if (filter.actor.isNotEmpty()) {
            sql.append(" AND actors LIKE ?")
            args += "%${filter.actor}%"
        }
        sql.append(
            when (filter.sort) {
                CatalogFilter.SORT_RECENT -> " ORDER BY addedAt DESC, position"
                CatalogFilter.SORT_YEAR -> " ORDER BY year DESC, position"
                CatalogFilter.SORT_RATING -> " ORDER BY CAST(rating AS REAL) DESC, position"
                CatalogFilter.SORT_NAME -> " ORDER BY name COLLATE NOCASE"
                else -> " ORDER BY position"
            },
        )
        sql.append(" LIMIT ? OFFSET ?")
        args += limit
        args += offset
        return sql.toString() to args
    }
}
