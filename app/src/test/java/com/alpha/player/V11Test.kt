package com.alpha.player

import com.alpha.player.core.Updater
import com.alpha.player.core.VersionCompare
import com.alpha.player.data.Account
import com.alpha.player.data.CredentialStore
import com.alpha.player.data.xtream.XtreamAccount
import com.alpha.player.data.xtream.XtreamParser
import com.alpha.player.player.EpisodeOrder
import com.alpha.player.player.ErrorKind
import com.alpha.player.player.RecoveryAction
import com.alpha.player.player.RecoveryPlanner
import com.google.gson.stream.JsonReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class V11Test {
    private fun reader(json: String) = JsonReader(StringReader(json)).apply { isLenient = true }

    @Test
    fun version_comparison() {
        assertTrue(VersionCompare.isNewer("v1.1.0", "1.0.0"))
        assertTrue(VersionCompare.isNewer("1.10.0", "1.9.3"))
        assertTrue(VersionCompare.isNewer("2.0", "1.9.9"))
        assertFalse(VersionCompare.isNewer("1.0.0", "1.0.0"))
        assertFalse(VersionCompare.isNewer("1.0.0", "1.1.0"))
        assertFalse(VersionCompare.isNewer("v1.0", "1.0.0"))
        // Une préversion est plus ancienne que sa version finale, et ne remplace pas une finale.
        assertTrue(VersionCompare.isNewer("1.1.0", "1.1.0-beta2"))
        assertFalse(VersionCompare.isNewer("1.1.0-beta2", "1.1.0"))
        assertFalse(VersionCompare.isNewer("n'importe quoi", "1.0.0"))
    }

    @Test
    fun release_json_gives_the_apk_asset() {
        val json = """{"tag_name":"v1.2.0","body":"notes","assets":[
            {"name":"notes.txt","browser_download_url":"https://github.com/o/r/releases/download/v1.2.0/notes.txt","size":10},
            {"name":"AlphaPlayer-1.2.0.apk","browser_download_url":"https://github.com/o/r/releases/download/v1.2.0/AlphaPlayer-1.2.0.apk","size":5000000}]}"""
        val info = Updater.parseRelease(json)!!
        assertEquals("1.2.0", info.version)
        assertTrue(info.apkUrl.endsWith("AlphaPlayer-1.2.0.apk"))
        assertEquals(5_000_000L, info.sizeBytes)
        assertNull(Updater.parseRelease("""{"tag_name":"v1.2.0","assets":[]}"""))
        assertNull(Updater.parseRelease("""{"assets":[]}"""))
    }

    @Test
    fun episode_order() {
        val eps = listOf(11L, 12L, 21L)
        assertEquals(12L, EpisodeOrder.after(eps, 11L) { it })
        assertNull(EpisodeOrder.after(eps, 21L) { it })
        assertNull(EpisodeOrder.after(eps, 99L) { it })
        // Rien regardé : premier épisode. En cours : le même. Terminé : le suivant. Dernier terminé : on y reste.
        assertEquals(11L, EpisodeOrder.upNext(eps, null, false) { it })
        assertEquals(12L, EpisodeOrder.upNext(eps, 12L, false) { it })
        assertEquals(21L, EpisodeOrder.upNext(eps, 12L, true) { it })
        assertEquals(21L, EpisodeOrder.upNext(eps, 21L, true) { it })
        assertEquals(11L, EpisodeOrder.upNext(eps, 99L, true) { it })
        assertNull(EpisodeOrder.upNext(emptyList<Long>(), null, false) { it })
        assertTrue(EpisodeOrder.finished(59 * 60_000L + 30_000, 60 * 60_000L))
        assertFalse(EpisodeOrder.finished(30 * 60_000L, 60 * 60_000L))
        assertFalse(EpisodeOrder.finished(30 * 60_000L, 0))
    }

    @Test
    fun missing_content_is_not_retried() {
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.NOT_FOUND, true, true, 1, false))
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.NOT_FOUND, false, true, 1, false))
        assertEquals(RecoveryAction.SWITCH_SOURCE, RecoveryPlanner.decide(ErrorKind.NOT_FOUND, true, true, 1, true))
    }

    @Test
    fun vod_info_is_tolerant() {
        val info = XtreamParser.parseVodInfo(
            reader(
                """{"info":{"plot":"Résumé","genre":"Drame","cast":"A, B","director":"C","releasedate":"2019-05-01",
                "rating":"7.4","duration_secs":"5400","backdrop_path":["http://h/b1.jpg","http://h/b2.jpg"],"movie_image":"http://h/c.jpg",
                "video":{"x":1}},"movie_data":{"stream_id":5}}""",
            ),
        )
        assertEquals("Résumé", info.plot)
        assertEquals("2019", info.year)
        assertEquals(5400L, info.durationSecs)
        assertEquals("http://h/b1.jpg", info.backdrop)
        assertEquals("http://h/c.jpg", info.cover)
        assertEquals("7.4", info.rating)
        // Champs absents, vides ou de type inattendu : aucune exception, valeurs nulles.
        val empty = XtreamParser.parseVodInfo(reader("""{"info":[],"movie_data":{}}"""))
        assertNull(empty.plot)
        val odd = XtreamParser.parseVodInfo(reader("""{"info":{"backdrop_path":"","rating":"0","plot":null,"duration_secs":0}}"""))
        assertNull(odd.backdrop)
        assertNull(odd.rating)
        assertNull(odd.durationSecs)
    }

    @Test
    fun streams_carry_the_added_date() {
        val seen = ArrayList<Long>()
        XtreamParser.parseStreams(reader("""[{"stream_id":1,"name":"a","added":"1700000000"},{"series_id":2,"name":"b","last_modified":1700000500},{"stream_id":3,"name":"c"}]""")) {
            seen += it.addedAt
        }
        assertEquals(listOf(1700000000L, 1700000500L, 0L), seen)
    }

    @Test
    fun series_info_has_backdrop_and_year() {
        val info = XtreamParser.parseSeriesInfo(reader("""{"info":{"name":"S","backdrop_path":["http://h/b.jpg"],"releaseDate":"2021-01-02","genre":"Action"},"episodes":{}}"""))
        assertEquals("http://h/b.jpg", info.backdrop)
        assertEquals("2021", info.year)
        assertEquals("Action", info.genre)
    }

    @Test
    fun account_labels_never_show_the_password() {
        val label = CredentialStore.labelFor(Account.Xtream(XtreamAccount("http://tv.example.com:8080", "bob", "s3cret")))
        assertEquals("bob @ tv.example.com", label)
        val m3u = CredentialStore.labelFor(Account.M3u("http://lists.example.org/get.php?username=bob&password=s3cret"))
        assertEquals("M3U @ lists.example.org", m3u)
        assertFalse(m3u.contains("s3cret"))
        assertEquals("alpha.db", CredentialStore.databaseName(""))
        assertEquals("alpha_ab12.db", CredentialStore.databaseName("ab12"))
    }
}
