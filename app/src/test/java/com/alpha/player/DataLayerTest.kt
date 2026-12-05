package com.alpha.player

import com.alpha.player.core.Redact
import com.alpha.player.data.SourceResolver
import com.alpha.player.data.db.StreamType
import com.alpha.player.data.m3u.M3uEntry
import com.alpha.player.data.m3u.M3uParser
import com.alpha.player.data.xtream.ApiException
import com.alpha.player.data.xtream.RawCategory
import com.alpha.player.data.xtream.RawStream
import com.alpha.player.data.xtream.XtreamAccount
import com.alpha.player.data.xtream.XtreamApi
import com.alpha.player.data.xtream.XtreamParser
import com.alpha.player.data.xtream.XtreamUrls
import com.alpha.player.diag.Finding
import com.alpha.player.diag.NetInputs
import com.alpha.player.diag.NetworkVerdict
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedReader
import java.io.StringReader
import java.util.Base64

private fun reader(json: String) = JsonReader(StringReader(json)).apply { isLenient = true }
private fun b64(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())

class RedactTest {
    @Test
    fun xtream_path_credentials_are_masked() {
        assertEquals("http://h.tv:8080/live/***/***/123.ts", Redact.url("http://h.tv:8080/live/bob/s3cret/123.ts"))
        assertEquals("http://h.tv/movie/***/***/9.mkv", Redact.url("http://h.tv/movie/bob/s3cret/9.mkv"))
        assertEquals("http://h.tv/***/***/55.ts", Redact.url("http://h.tv/bob/s3cret/55.ts"))
    }

    @Test
    fun query_and_userinfo_credentials_are_masked() {
        val masked = Redact.url("http://h.tv/player_api.php?username=bob&password=s3cret&action=get_live_streams")
        assertFalse(masked.contains("bob"))
        assertFalse(masked.contains("s3cret"))
        assertTrue(masked.contains("action=get_live_streams"))
        assertEquals("http://***@h.tv/x", Redact.url("http://bob:s3cret@h.tv/x"))
    }

    @Test
    fun messages_containing_urls_are_cleaned() {
        val msg = Redact.message("Unable to connect to http://h.tv/live/bob/s3cret/1.ts after 3 tries")
        assertFalse(msg.contains("s3cret"))
        assertTrue(msg.startsWith("Unable to connect"))
    }

    @Test
    fun account_never_prints_its_password() {
        assertFalse(XtreamAccount("http://h.tv", "bob", "s3cret").toString().contains("s3cret"))
    }
}

class XtreamUrlsTest {
    private val acc = XtreamAccount("http://h.tv:8080", "bob", "p@ss word")

    @Test
    fun base_url_is_normalized() {
        assertEquals("http://h.tv", XtreamUrls.normalizeBase(" h.tv/ "))
        assertEquals("http://h.tv:8080", XtreamUrls.normalizeBase("http://h.tv:8080/player_api.php?username=a"))
        assertEquals("https://h.tv", XtreamUrls.normalizeBase("https://h.tv/"))
    }

    @Test
    fun stream_urls_are_built_and_encoded() {
        assertEquals("http://h.tv:8080/live/bob/p%40ss%20word/42.ts", XtreamUrls.live(acc, 42, "ts"))
        assertEquals("http://h.tv:8080/movie/bob/p%40ss%20word/7.mkv", XtreamUrls.movie(acc, 7, "mkv"))
        assertEquals("http://h.tv:8080/series/bob/p%40ss%20word/8.mp4", XtreamUrls.episode(acc, 8, null))
        assertTrue(XtreamUrls.api(acc, "get_live_streams").endsWith("&action=get_live_streams"))
    }

    @Test
    fun https_is_tried_before_cleartext() {
        assertEquals(listOf("https://h.tv"), XtreamUrls.httpsCandidates("http://h.tv"))
        assertEquals(listOf("https://h.tv:8080", "https://h.tv"), XtreamUrls.httpsCandidates("http://h.tv:8080"))
        assertTrue(XtreamUrls.httpsCandidates("https://h.tv").isEmpty())
    }
}

class SourceResolverTest {
    private val acc = XtreamAccount("http://h.tv", "u", "p")

    @Test
    fun live_defaults_to_ts_with_hls_fallback() {
        val c = SourceResolver.forXtreamLive(acc, 5, "auto", emptyList())
        assertEquals(listOf("http://h.tv/live/u/p/5.ts", "http://h.tv/live/u/p/5.m3u8"), c.map { it.url })
        assertNull(c[0].mime)
        assertEquals(SourceResolver.HLS_MIME, c[1].mime)
    }

    @Test
    fun only_formats_allowed_by_the_provider_are_offered() {
        assertEquals(1, SourceResolver.forXtreamLive(acc, 5, "auto", listOf("ts")).size)
        assertTrue(SourceResolver.forXtreamLive(acc, 5, "auto", listOf("m3u8")).single().url.endsWith(".m3u8"))
        assertTrue(SourceResolver.forXtreamLive(acc, 5, "hls", listOf("m3u8", "ts")).first().url.endsWith(".m3u8"))
        assertEquals(1, SourceResolver.forXtreamLive(acc, 5, "auto", listOf("rtmp")).size)
    }

    @Test
    fun direct_urls_get_a_hls_fallback_only_when_the_type_is_unknown() {
        assertEquals(1, SourceResolver.forDirectUrl("https://a/b/stream.m3u8?x=1").size)
        assertEquals(SourceResolver.HLS_MIME, SourceResolver.forDirectUrl("https://a/b/stream.m3u8?x=1")[0].mime)
        assertEquals(1, SourceResolver.forDirectUrl("http://a/b/1.ts").size)
        assertEquals(2, SourceResolver.forDirectUrl("http://a/play/abc").size)
    }

    @Test
    fun adult_names_are_detected() {
        assertTrue(SourceResolver.isAdultName("XXX | Adults"))
        assertTrue(SourceResolver.isAdultName("FR +18"))
        assertFalse(SourceResolver.isAdultName("FR | Sport"))
    }

    @Test
    fun stable_ids_are_deterministic_and_positive() {
        val a = SourceResolver.stableId("http://a/1.ts")
        assertEquals(a, SourceResolver.stableId("http://a/1.ts"))
        assertTrue(a >= 0)
        assertFalse(a == SourceResolver.stableId("http://a/2.ts"))
    }
}

class XtreamParserTest {
    @Test
    fun auth_is_parsed_with_loose_types() {
        val json = """{"user_info":{"username":"u","auth":1,"status":"Active","exp_date":"1767225600","is_trial":"0",
            "active_cons":"0","max_connections":"2","allowed_output_formats":["m3u8","ts","rtmp"]},
            "server_info":{"url":"h.tv","port":"80","https_port":"443","server_protocol":"http","timezone":"Europe/Paris"}}"""
        val a = XtreamParser.parseAuth(reader(json))
        assertTrue(a.authenticated)
        assertEquals("Active", a.status)
        assertEquals(1767225600L, a.expiresAtSec)
        assertEquals(2, a.maxConnections)
        assertEquals(listOf("m3u8", "ts", "rtmp"), a.allowedFormats)
        assertEquals("443", a.httpsPort)
    }

    @Test
    fun rejected_auth_and_null_fields_are_handled() {
        val a = XtreamParser.parseAuth(reader("""{"user_info":{"auth":0,"exp_date":null,"max_connections":null}}"""))
        assertFalse(a.authenticated)
        assertNull(a.expiresAtSec)
        try {
            XtreamParser.parseAuth(reader("<html>portal</html>"))
            fail("a non-JSON answer must not be read as an authentication result")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun categories_are_streamed() {
        val out = ArrayList<RawCategory>()
        val n = XtreamParser.parseCategories(reader("""[{"category_id":"12","category_name":" FR | Sport ","parent_id":0},{"category_id":7,"category_name":null}]""")) { out += it }
        assertEquals(2, n)
        assertEquals(RawCategory("12", "FR | Sport"), out[0])
        assertEquals(RawCategory("7", "7"), out[1])
    }

    @Test
    fun live_vod_and_series_streams_share_one_parser() {
        val json = """[
          {"num":1,"name":"TF1 HD","stream_type":"live","stream_id":101,"stream_icon":"http://l/tf1.png","epg_channel_id":"tf1.fr","category_id":"12","is_adult":"0","tv_archive":0},
          {"num":2,"name":"Film","stream_id":"202","stream_icon":"","rating":"7.5","category_id":"3","container_extension":"mkv","is_adult":1},
          {"num":3,"name":"Serie","series_id":303,"cover":"http://l/c.jpg","category_id":"9","backdrop_path":["a","b"],"rating":"0"},
          {"name":"sans identifiant"}
        ]"""
        val out = ArrayList<RawStream>()
        assertEquals(3, XtreamParser.parseStreams(reader(json)) { out += it })
        assertEquals(RawStream(101, "TF1 HD", "http://l/tf1.png", "12", "tf1.fr", null, false, null), out[0])
        assertEquals(RawStream(202, "Film", null, "3", null, "mkv", true, "7.5"), out[1])
        assertEquals(RawStream(303, "Serie", "http://l/c.jpg", "9", null, null, false, null), out[2])
    }

    @Test
    fun non_array_catalog_is_treated_as_empty() {
        assertEquals(0, XtreamParser.parseStreams(reader("""{"error":"x"}""")) { fail("no item expected") })
    }

    @Test
    fun large_catalog_is_parsed_incrementally() {
        val sb = StringBuilder("[")
        for (i in 1..20_000) {
            if (i > 1) sb.append(',')
            sb.append("""{"stream_id":$i,"name":"Ch $i","category_id":"1"}""")
        }
        sb.append(']')
        var count = 0
        var last = 0L
        XtreamParser.parseStreams(reader(sb.toString())) { count++; last = it.id }
        assertEquals(20_000, count)
        assertEquals(20_000L, last)
    }

    @Test
    fun series_episodes_object_form() {
        val json = """{"seasons":[],"info":{"name":"S","plot":"p","cover":"c"},
          "episodes":{"2":[{"id":"21","episode_num":1,"title":"B1","container_extension":"mp4","info":{"duration_secs":1500}}],
                      "1":[{"id":"12","episode_num":"2","title":"A2","season":1},{"id":11,"episode_num":1,"title":"A1","info":[]}]}}"""
        val info = XtreamParser.parseSeriesInfo(reader(json))
        assertEquals("S", info.name)
        assertEquals(listOf(11L, 12L, 21L), info.episodes.map { it.id })
        assertEquals(listOf(1, 1, 2), info.episodes.map { it.season })
        assertEquals(1500L, info.episodes[2].durationSecs)
    }

    @Test
    fun series_episodes_array_form() {
        val info = XtreamParser.parseSeriesInfo(reader("""{"episodes":[[{"id":1,"episode_num":1,"title":"x"}],[{"id":2,"episode_num":1,"title":"y"}]]}"""))
        assertEquals(listOf(1, 2), info.episodes.map { it.season })
    }

    @Test
    fun short_epg_decodes_base64_titles() {
        val json = """{"epg_listings":[
          {"id":"2","title":"${b64("Le Journal")}","description":"${b64("Infos é")}","start_timestamp":"2000","stop_timestamp":"3000"},
          {"id":"1","title":"${b64("Météo")}","description":"","start_timestamp":1000,"stop_timestamp":2000},
          {"id":"0","title":"x","start_timestamp":5,"stop_timestamp":5}]}"""
        val list = XtreamParser.parseShortEpg(reader(json))
        assertEquals(2, list.size)
        assertEquals("Météo", list[0].title)
        assertEquals(1_000_000L, list[0].startMs)
        assertNull(list[0].description)
        assertEquals("Infos é", list[1].description)
    }

    @Test
    fun plain_text_titles_survive_decoding() {
        assertEquals("Journal de 20h !", XtreamParser.decode("Journal de 20h !"))
        assertEquals("", XtreamParser.decode(null))
    }
}

class M3uParserTest {
    private fun parse(text: String): List<M3uEntry> {
        val out = ArrayList<M3uEntry>()
        M3uParser.parse(BufferedReader(StringReader(text))) { out += it }
        return out
    }

    @Test
    fun extended_playlist_is_parsed() {
        val list = parse(
            """
            #EXTM3U url-tvg="http://epg"
            #EXTINF:-1 tvg-id="tf1.fr" tvg-name="TF1" tvg-logo="http://l/tf1.png" group-title="FR, Généraliste",TF1 HD
            http://h.tv/live/u/p/1.ts

            #EXTINF:-1 group-title="Films",Le Film (2020)
            #EXTVLCOPT:http-user-agent=x
            http://h.tv/movie/u/p/2.mkv
            #EXTINF:-1,Sans groupe
            #EXTGRP:Divers
            https://cdn/x/master.m3u8
            """.trimIndent(),
        )
        assertEquals(3, list.size)
        assertEquals(M3uEntry("TF1 HD", "http://h.tv/live/u/p/1.ts", "http://l/tf1.png", "FR, Généraliste", "tf1.fr", StreamType.LIVE), list[0])
        assertEquals(StreamType.VOD, list[1].type)
        assertEquals("Le Film (2020)", list[1].name)
        assertEquals("Divers", list[2].group)
        assertEquals(StreamType.LIVE, list[2].type)
    }

    @Test
    fun junk_lines_and_orphan_urls_are_ignored() {
        val list = parse("random text\nhttp://orphan/1.ts\n#EXTINF:-1,OK\nrtmp://unsupported\n#EXTINF:-1,Good\nhttp://ok/2.ts\n")
        assertEquals(listOf("Good"), list.map { it.name })
    }

    @Test
    fun bom_and_crlf_are_tolerated() {
        val list = parse("﻿#EXTM3U\r\n#EXTINF:-1 tvg-name=\"N\",\r\nhttp://ok/1.ts\r\n")
        assertEquals("N", list.single().name)
    }

    @Test
    fun type_is_inferred_from_url() {
        assertEquals(StreamType.VOD, M3uParser.inferType("http://h/series/u/p/3.mp4"))
        assertEquals(StreamType.VOD, M3uParser.inferType("http://h/x/film.MKV?token=1"))
        assertEquals(StreamType.LIVE, M3uParser.inferType("http://h/u/p/3"))
    }
}

class XtreamApiTest {
    private fun withServer(block: suspend (MockWebServer, XtreamApi, XtreamAccount) -> Unit) {
        val server = MockWebServer()
        server.start()
        try {
            val base = server.url("/").toString().trimEnd('/')
            runBlocking { block(server, XtreamApi(OkHttpClient()), XtreamAccount(base, "bob", "s3cret")) }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun authenticate_sends_credentials_and_parses_the_answer() = withServer { server, api, acc ->
        server.enqueue(MockResponse().setBody("""{"user_info":{"auth":1,"status":"Active","max_connections":"1"},"server_info":{}}"""))
        val auth = api.authenticate(acc)
        assertTrue(auth.authenticated)
        val path = server.takeRequest().path!!
        assertTrue(path.startsWith("/player_api.php?username=bob&password=s3cret"))
    }

    @Test
    fun rejected_credentials_raise_auth() = withServer { server, api, acc ->
        server.enqueue(MockResponse().setBody("""{"user_info":{"auth":0}}"""))
        try {
            api.authenticate(acc)
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiException.Reason.AUTH, e.reason)
        }
    }

    @Test
    fun http_errors_and_garbage_are_reported_without_leaking_credentials() = withServer { server, api, acc ->
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setBody("<html>Not an API</html>"))
        server.enqueue(MockResponse().setResponseCode(403))
        val reasons = ArrayList<ApiException.Reason>()
        repeat(3) {
            try {
                api.authenticate(acc)
            } catch (e: ApiException) {
                reasons += e.reason
                assertFalse(e.message.orEmpty().contains("s3cret"))
            }
        }
        assertEquals(listOf(ApiException.Reason.HTTP, ApiException.Reason.FORMAT, ApiException.Reason.AUTH), reasons)
    }

    @Test
    fun unreachable_server_is_a_network_error_with_masked_message() {
        val api = XtreamApi(OkHttpClient())
        try {
            runBlocking { api.authenticate(XtreamAccount("http://127.0.0.1:1", "bob", "s3cret"), quick = true) }
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(ApiException.Reason.NETWORK, e.reason)
            assertFalse(e.message.orEmpty().contains("s3cret"))
        }
    }

    @Test
    fun short_epg_and_series_requests_carry_their_parameters() = withServer { server, api, acc ->
        server.enqueue(MockResponse().setBody("""{"epg_listings":[]}"""))
        server.enqueue(MockResponse().setBody("""{"info":{"name":"S"},"episodes":{}}"""))
        assertTrue(api.shortEpg(acc, 55, 4).isEmpty())
        assertEquals("S", api.seriesInfo(acc, 9).name)
        assertTrue(server.takeRequest().path!!.endsWith("&action=get_short_epg&stream_id=55&limit=4"))
        assertTrue(server.takeRequest().path!!.endsWith("&action=get_series_info&series_id=9"))
    }

    @Test
    fun download_streams_to_disk() = withServer { server, api, acc ->
        val body = "[" + (1..5000).joinToString(",") { """{"stream_id":$it,"name":"c$it","category_id":"1"}""" } + "]"
        server.enqueue(MockResponse().setBody(body))
        val file = java.io.File.createTempFile("alpha", ".json")
        try {
            api.download(XtreamUrls.api(acc, "get_live_streams"), file)
            var n = 0
            JsonReader(file.bufferedReader()).use { r -> XtreamParser.parseStreams(r) { n++ } }
            assertEquals(5000, n)
        } finally {
            file.delete()
        }
    }
}

class NetworkVerdictTest {
    private val healthy = NetInputs(
        connected = true, isWifi = true, rssiDbm = -55, linkSpeedMbps = 144, gatewayLossPct = 0f, gatewayRttMs = 3f,
        serverReachable = true, serverRttMs = 40f, serverLossPct = 0f, referenceMbps = 38f,
        streamEstimateMbps = 12f, streamBitrateMbps = 6f,
    )

    @Test
    fun healthy_network_is_all_good() {
        assertEquals(listOf(Finding.ALL_GOOD), NetworkVerdict.classify(healthy))
    }

    @Test
    fun no_connectivity_short_circuits() {
        assertEquals(listOf(Finding.NO_CONNECTIVITY), NetworkVerdict.classify(healthy.copy(connected = false)))
    }

    @Test
    fun weak_signal_or_gateway_loss_points_to_wifi() {
        assertTrue(Finding.WEAK_WIFI in NetworkVerdict.classify(healthy.copy(rssiDbm = -80)))
        assertTrue(Finding.WEAK_WIFI in NetworkVerdict.classify(healthy.copy(gatewayLossPct = 20f)))
    }

    @Test
    fun wifi_problems_are_not_blamed_on_the_internet_path_or_server() {
        val f = NetworkVerdict.classify(healthy.copy(rssiDbm = -82, gatewayLossPct = 15f, serverLossPct = 15f, streamEstimateMbps = 1f))
        assertTrue(Finding.WEAK_WIFI in f)
        assertFalse(Finding.PACKET_LOSS in f)
        assertFalse(Finding.SERVER_SATURATION in f)
    }

    @Test
    fun loss_beyond_a_clean_wifi_is_internet_packet_loss() {
        assertEquals(listOf(Finding.PACKET_LOSS), NetworkVerdict.classify(healthy.copy(serverLossPct = 12f)))
    }

    @Test
    fun high_latency_is_reported() {
        assertEquals(listOf(Finding.HIGH_LATENCY), NetworkVerdict.classify(healthy.copy(serverRttMs = 420f)))
    }

    @Test
    fun local_link_speed_is_never_confused_with_internet_rate() {
        // Lien Wi-Fi à 433 Mb/s mais Internet à 2 Mb/s : c'est bien le débit Internet qui est en cause.
        val f = NetworkVerdict.classify(healthy.copy(linkSpeedMbps = 433, referenceMbps = 2f, streamEstimateMbps = 1.8f))
        assertEquals(listOf(Finding.LOW_INTERNET_RATE), f)
    }

    @Test
    fun good_internet_but_starving_stream_means_server_saturation() {
        assertEquals(listOf(Finding.SERVER_SATURATION), NetworkVerdict.classify(healthy.copy(streamEstimateMbps = 3f)))
        assertEquals(listOf(Finding.SERVER_SATURATION), NetworkVerdict.classify(healthy.copy(streamBitrateMbps = null, serverErrors = 3)))
    }

    @Test
    fun saturation_is_not_claimed_without_a_reference_measurement() {
        assertFalse(Finding.SERVER_SATURATION in NetworkVerdict.classify(healthy.copy(referenceMbps = null, streamEstimateMbps = 3f)))
    }

    @Test
    fun unreachable_server_is_reported() {
        assertEquals(listOf(Finding.SERVER_UNREACHABLE), NetworkVerdict.classify(healthy.copy(serverReachable = false, serverRttMs = null)))
    }

    @Test
    fun decoding_is_blamed_only_when_the_network_is_clean() {
        assertEquals(listOf(Finding.DECODING_PROBLEM), NetworkVerdict.classify(healthy.copy(droppedFrameRatio = 0.2f)))
        assertEquals(listOf(Finding.WEAK_WIFI), NetworkVerdict.classify(healthy.copy(rssiDbm = -85, droppedFrameRatio = 0.2f)))
        assertTrue(Finding.DECODING_PROBLEM in NetworkVerdict.classify(healthy.copy(rssiDbm = -85, decoderErrors = 1)))
    }

    @Test
    fun nothing_measured_means_no_conclusion() {
        assertEquals(listOf(Finding.INSUFFICIENT_DATA), NetworkVerdict.classify(NetInputs(connected = true, isWifi = true)))
    }
}
