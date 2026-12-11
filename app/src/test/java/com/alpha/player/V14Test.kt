package com.alpha.player

import com.alpha.player.data.CatalogFilter
import com.alpha.player.data.CatalogQuery
import com.alpha.player.data.CatalogTags
import com.alpha.player.data.xtream.RawStream
import com.alpha.player.data.xtream.XtreamParser
import com.google.gson.stream.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class CatalogTagsTest {
    @Test
    fun french_is_read_from_usual_provider_labels() {
        for (t in listOf("FR | Action", "|FR| Films 2024", "Le Film (VF)", "Titre TRUEFRENCH 1080p", "FRANCE - Cinéma", "Films Français", "Film MULTI 4K", "[fr] Comédie")) {
            assertTrue(t, CatalogTags.isFrench(t))
        }
    }

    @Test
    fun other_languages_and_lookalikes_are_not_french() {
        for (t in listOf("EN | Action", "Film VOSTFR", "AFRICA Cinema", "Frozen", "Freaks", "Fréquence", "", "Movie 2021")) {
            assertFalse(t, CatalogTags.isFrench(t))
        }
        assertFalse(CatalogTags.isFrench(null))
    }

    @Test
    fun year_is_read_from_titles_and_dates() {
        assertEquals(2021, CatalogTags.year("Titre (2021)"))
        assertEquals(1999, CatalogTags.year("1999-03-31"))
        assertEquals(2019, CatalogTags.year("2019"))
        // « 2012 » est le titre, 2009 l'année : la dernière l'emporte.
        assertEquals(2009, CatalogTags.year("2012 (2009)"))
        assertEquals(0, CatalogTags.year("Film 12345"))
        assertEquals(0, CatalogTags.year("Sans année"))
        assertEquals(0, CatalogTags.year(null))
    }

    @Test
    fun genres_are_split_and_ranked() {
        assertEquals(listOf("Action", "Thriller", "Drame"), CatalogTags.genres("Action, Thriller / Drame"))
        val top = CatalogTags.topGenres(listOf("Action, Drame", "action", "Comédie, Action", "Drame"))
        assertEquals(listOf("Action", "Drame", "Comédie"), top)
    }
}

class CatalogQueryTest {
    @Test
    fun no_filter_keeps_provider_order() {
        val (sql, args) = CatalogQuery.build(1, "", "", true, CatalogFilter(), 80, 0)
        assertEquals("SELECT * FROM streams WHERE type = ? ORDER BY position LIMIT ? OFFSET ?", sql)
        assertEquals(listOf<Any>(1, 80, 0), args)
    }

    @Test
    fun every_criterion_adds_a_clause_and_its_value() {
        val f = CatalogFilter(frenchOnly = true, year = 2020, genre = "Action", actor = "Sy", sort = CatalogFilter.SORT_YEAR)
        val (sql, args) = CatalogQuery.build(1, "12", "film", false, f, 80, 160)
        assertEquals(
            "SELECT * FROM streams WHERE type = ? AND categoryId = ? AND name LIKE ? AND adult = 0 AND french = 1 " +
                "AND year = ? AND genre LIKE ? AND actors LIKE ? ORDER BY year DESC, position LIMIT ? OFFSET ?",
            sql,
        )
        assertEquals(listOf<Any>(1, "12", "%film%", 2020, "%Action%", "%Sy%", 80, 160), args)
        assertEquals(4, f.activeCount)
        assertEquals(0, CatalogFilter(sort = CatalogFilter.SORT_NAME).activeCount)
    }
}

class CatalogParsingTest {
    @Test
    fun optional_fields_are_read_when_the_provider_sends_them() {
        val json = """[
            {"stream_id":1,"name":"A","year":"2018","genre":"Action","cast":"Omar Sy, X"},
            {"series_id":2,"name":"B","releaseDate":"2021-05-01","genre":"","cast":" "},
            {"stream_id":3,"name":"C"}
        ]"""
        val out = ArrayList<RawStream>()
        XtreamParser.parseStreams(JsonReader(StringReader(json))) { out += it }
        assertEquals(2018, out[0].year)
        assertEquals("Action", out[0].genre)
        assertEquals("Omar Sy, X", out[0].actors)
        assertEquals(2021, out[1].year)
        assertNull(out[1].genre)
        assertNull(out[1].actors)
        assertEquals(0, out[2].year)
        assertNull(out[2].genre)
    }
}

class V15Test {
    @Test
    fun sport_names_are_recognised() {
        for (t in listOf("FR | SPORTS", "beIN SPORTS 1", "Eurosport 2", "CANAL+ FOOT", "DAZN 1", "NBA TV", "Ligue 1 Pass", "F1 TV")) {
            assertTrue(t, CatalogTags.isSport(t))
        }
        for (t in listOf("FR | CINEMA", "Transport TV", "Infos", "Golfe Persique", "", "Footloose")) {
            assertFalse(t, CatalogTags.isSport(t))
        }
    }

    @Test
    fun trailer_id_is_extracted_from_id_or_address() {
        assertEquals("dQw4w9WgXcQ", CatalogTags.trailerId("dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", CatalogTags.trailerId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=3"))
        assertEquals("dQw4w9WgXcQ", CatalogTags.trailerId("https://youtu.be/dQw4w9WgXcQ"))
        assertNull(CatalogTags.trailerId(""))
        assertNull(CatalogTags.trailerId("pas une adresse"))
        assertNull(CatalogTags.trailerId(null))
    }

    @Test
    fun sport_mode_limits_all_to_sport_categories() {
        val (sql, args) = CatalogQuery.build(0, "", "", true, CatalogFilter(), 80, 0, listOf("3", "9"))
        assertEquals(
            "SELECT * FROM streams WHERE type = ? AND (name LIKE '%sport%' OR categoryId IN (?,?)) ORDER BY position LIMIT ? OFFSET ?",
            sql,
        )
        assertEquals(listOf<Any>(0, "3", "9", 80, 0), args)
        // Une catégorie choisie l'emporte : pas de clause sport.
        val (sql2, _) = CatalogQuery.build(0, "3", "", true, CatalogFilter(), 80, 0, listOf("3"))
        assertEquals("SELECT * FROM streams WHERE type = ? AND categoryId = ? ORDER BY position LIMIT ? OFFSET ?", sql2)
    }

    @Test
    fun archive_days_are_read_only_when_announced() {
        val json = """[
            {"stream_id":1,"name":"A","tv_archive":1,"tv_archive_duration":"3"},
            {"stream_id":2,"name":"B","tv_archive":0,"tv_archive_duration":"7"},
            {"stream_id":3,"name":"C","tv_archive":1}
        ]"""
        val out = ArrayList<RawStream>()
        XtreamParser.parseStreams(JsonReader(StringReader(json))) { out += it }
        assertEquals(listOf(3, 0, 1), out.map { it.archiveDays })
    }
}
