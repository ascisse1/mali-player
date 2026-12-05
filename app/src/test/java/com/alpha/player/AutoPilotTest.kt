package com.alpha.player

import com.alpha.player.diag.DiagCode
import com.alpha.player.diag.NetInputs
import com.alpha.player.diag.Severity
import com.alpha.player.diag.SmartDoctor
import com.alpha.player.player.Cancellable
import com.alpha.player.player.ErrorKind
import com.alpha.player.player.ErrorRecord
import com.alpha.player.player.LoopGuard
import com.alpha.player.player.MetricsSnapshot
import com.alpha.player.player.ReconnectController
import com.alpha.player.player.ReconnectPolicy
import com.alpha.player.player.Scheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoopGuardTest {
    @Test
    fun occasional_reconnections_are_not_slowed() {
        val g = LoopGuard()
        g.onReconnect(0)
        g.onReconnect(60_000)
        g.onReconnect(400_000)
        assertEquals(0L, g.minDelay(400_000))
    }

    @Test
    fun a_burst_imposes_a_floor_delay() {
        val g = LoopGuard()
        for (i in 0 until 5) g.onReconnect(i * 12_000L)
        assertEquals(g.burstDelayMs, g.minDelay(60_000))
    }

    @Test
    fun the_floor_is_lifted_once_the_burst_is_over() {
        val g = LoopGuard()
        for (i in 0 until 5) g.onReconnect(i * 12_000L)
        assertEquals(0L, g.minDelay(48_000 + 3 * 60_000L + 1))
    }

    @Test
    fun a_flapping_stream_ends_up_at_storm_cadence() {
        val g = LoopGuard()
        // Flux qui retombe toutes les 40 s pendant 10 minutes : 12 reconnexions en fenêtre.
        for (i in 0 until 12) g.onReconnect(i * 40_000L)
        assertEquals(g.stormDelayMs, g.minDelay(12 * 40_000L))
    }

    @Test
    fun guard_caps_the_reconnection_rate() {
        // Simulation : le flux reprend puis échoue immédiatement, indéfiniment, pendant 30 minutes.
        val g = LoopGuard()
        var now = 0L
        var count = 0
        while (now < 30 * 60_000L) {
            now += maxOf(2_000L, g.minDelay(now))
            g.onReconnect(now)
            count++
        }
        // Sans garde-fou : 900 tentatives. Avec : au plus ~1 par minute une fois la tempête détectée.
        assertTrue("count=$count", count <= 45)
    }

    @Test
    fun reset_forgets_history() {
        val g = LoopGuard()
        for (i in 0 until 12) g.onReconnect(i * 1_000L)
        g.reset()
        assertEquals(0L, g.minDelay(13_000))
    }
}

class ReconnectFloorTest {
    private class OneShot : Scheduler {
        var delay = -1L
        override fun schedule(delayMs: Long, action: () -> Unit): Cancellable {
            delay = delayMs
            return Cancellable { }
        }
    }

    @Test
    fun floor_delay_overrides_backoff_and_immediate_requests() {
        val s = OneShot()
        val c = ReconnectController(s, ReconnectPolicy(2_000)) { }
        assertEquals(30_000L, c.request(immediate = true, minDelayMs = 30_000))
        assertEquals(30_000L, s.delay)
        assertNull(c.request())
    }

    @Test
    fun backoff_wins_when_longer_than_the_floor() {
        val c = ReconnectController(OneShot(), ReconnectPolicy(8_000)) { }
        assertEquals(8_000L, c.request(minDelayMs = 1_000))
    }
}

class SmartDoctorTest {
    private val goodNet = NetInputs(
        connected = true, isWifi = true, rssiDbm = -52, linkSpeedMbps = 150, gatewayLossPct = 0f, gatewayRttMs = 4f,
        serverReachable = true, serverRttMs = 90f, serverLossPct = 0f, referenceMbps = 35f,
    )

    private fun session(vararg kinds: ErrorKind, watchMs: Long = 600_000, rebuffers: Int = 0, rebufferMs: Long = 0, reconnects: Int = 0) =
        MetricsSnapshot(
            title = "Chaîne", watchMs = watchMs, rebufferCount = rebuffers, rebufferMs = rebufferMs, reconnectCount = reconnects,
            videoCodec = "video/hevc", videoDecoder = "OMX.x.hevc", startupMs = 1_200,
            errors = kinds.mapIndexed { i, k -> ErrorRecord(i.toLong(), k, "code", "detail") },
        )

    private fun codes(net: NetInputs?, m: MetricsSnapshot?) = SmartDoctor.diagnose(net, m).map { it.code }

    @Test
    fun nothing_measured_gives_no_conclusion() {
        assertEquals(listOf(DiagCode.NOT_ENOUGH_DATA), codes(null, null))
        assertNull(SmartDoctor.connectionQuality(null))
    }

    @Test
    fun clean_session_and_network_are_reported_stable() {
        val c = codes(goodNet, session())
        assertTrue(DiagCode.STREAM_STABLE in c)
        assertTrue(DiagCode.NETWORK_OK in c)
        assertEquals(Severity.OK, SmartDoctor.connectionQuality(goodNet))
    }

    @Test
    fun weak_wifi_is_diagnosed_with_its_evidence() {
        val d = SmartDoctor.diagnose(goodNet.copy(rssiDbm = -81, gatewayLossPct = 12f), session(rebuffers = 6, rebufferMs = 40_000))
        val wifi = d.first { it.code == DiagCode.WIFI_WEAK }
        assertTrue(wifi.evidence.any { it.contains("-81") })
        assertTrue(wifi.evidence.any { it.contains("12") })
        assertFalse(d.any { it.code == DiagCode.SERVER_SLOW })
        assertFalse(d.any { it.code == DiagCode.STREAM_STABLE })
    }

    @Test
    fun provider_is_never_blamed_without_a_reference_measurement() {
        // Coupures + erreurs serveur, mais aucune mesure Internet de référence : pas de mise en cause.
        val net = goodNet.copy(referenceMbps = null, serverErrors = 5, streamEstimateMbps = 1f, streamBitrateMbps = 6f)
        val c = codes(net, session(ErrorKind.SERVER, ErrorKind.SERVER, reconnects = 2, rebuffers = 4, rebufferMs = 30_000))
        assertFalse(DiagCode.SERVER_SLOW in c)
        assertTrue(DiagCode.CONNECTION_UNSTABLE in c)
    }

    @Test
    fun provider_is_not_blamed_when_wifi_or_internet_is_the_problem() {
        val starving = goodNet.copy(streamEstimateMbps = 1f, streamBitrateMbps = 6f, serverErrors = 4)
        assertFalse(DiagCode.SERVER_SLOW in codes(starving.copy(rssiDbm = -85), session()))
        assertFalse(DiagCode.SERVER_SLOW in codes(starving.copy(referenceMbps = 1.5f), session()))
    }

    @Test
    fun slow_server_requires_and_reports_full_evidence() {
        val net = goodNet.copy(streamEstimateMbps = 2f, streamBitrateMbps = 6f)
        val d = SmartDoctor.diagnose(net, session(rebuffers = 5, rebufferMs = 60_000)).first { it.code == DiagCode.SERVER_SLOW }
        assertEquals(Severity.WARNING, d.severity)
        assertTrue(d.evidence.any { it.startsWith("Internet") })
        assertTrue(d.evidence.any { it.startsWith("flux") })
    }

    @Test
    fun playback_errors_map_to_specific_diagnoses() {
        assertTrue(DiagCode.STREAM_UNAVAILABLE in codes(null, session(ErrorKind.NOT_FOUND)))
        assertTrue(DiagCode.ACCESS_DENIED in codes(null, session(ErrorKind.AUTH)))
        assertTrue(DiagCode.CLEARTEXT_BLOCKED in codes(null, session(ErrorKind.CLEARTEXT)))
        val codec = SmartDoctor.diagnose(null, session(ErrorKind.DECODER)).first { it.code == DiagCode.CODEC_INCOMPATIBLE }
        assertEquals(Severity.CRITICAL, codec.severity)
        assertTrue("video/hevc" in codec.evidence)
    }

    @Test
    fun no_connectivity_is_critical_and_listed_first() {
        val d = SmartDoctor.diagnose(goodNet.copy(connected = false), session(ErrorKind.NETWORK, reconnects = 3))
        assertEquals(DiagCode.CONNECTION_INTERRUPTED, d.first().code)
        assertEquals(Severity.CRITICAL, SmartDoctor.connectionQuality(goodNet.copy(connected = false)))
    }

    @Test
    fun interruptions_without_identified_cause_stay_neutral() {
        val c = codes(null, session(ErrorKind.NETWORK, reconnects = 2))
        assertTrue(DiagCode.CONNECTION_UNSTABLE in c)
        assertFalse(DiagCode.SERVER_SLOW in c)
        assertFalse(DiagCode.WIFI_WEAK in c)
    }

    @Test
    fun frequent_buffering_and_slow_start_are_flagged() {
        val c = codes(null, session(rebuffers = 12, rebufferMs = 90_000).copy(startupMs = 9_000))
        assertTrue(DiagCode.FREQUENT_BUFFERING in c)
        assertTrue(DiagCode.SLOW_START in c)
        assertFalse(DiagCode.STREAM_STABLE in c)
    }

    @Test
    fun dropped_frames_point_to_decoding_only_without_decoder_error() {
        val heavy = session().copy(droppedFrames = 3_000, frameRate = 25f)
        assertTrue(DiagCode.DECODING_OVERLOAD in codes(goodNet, heavy))
    }

    @Test
    fun short_sessions_are_not_declared_stable() {
        assertEquals(listOf(DiagCode.NOT_ENOUGH_DATA), codes(null, session(watchMs = 20_000)))
    }

    @Test
    fun diagnoses_are_sorted_by_severity_and_unique() {
        val d = SmartDoctor.diagnose(goodNet.copy(rssiDbm = -85), session(ErrorKind.DECODER, ErrorKind.DECODER).copy(startupMs = 8_000))
        assertEquals(d.map { it.severity }, d.map { it.severity }.sortedDescending())
        assertEquals(d.size, d.map { it.code }.toSet().size)
    }
}

class CleartextHostTest {
    @org.junit.Test
    fun blocked_host_is_read_from_the_cause_chain() {
        val root = java.io.IOException("Cleartext HTTP traffic to relay1.example.click not permitted")
        val top = RuntimeException("Source error", RuntimeException("Cleartext HTTP traffic not permitted. See doc", root))
        org.junit.Assert.assertEquals("relay1.example.click", com.alpha.player.player.ErrorClassifier.blockedCleartextHost(top))
        org.junit.Assert.assertNull(com.alpha.player.player.ErrorClassifier.blockedCleartextHost(RuntimeException("timeout")))
        org.junit.Assert.assertNull(com.alpha.player.player.ErrorClassifier.blockedCleartextHost(null))
    }
}

class ProviderLimitTest {
    @org.junit.Test
    fun provider_refusal_is_never_retried() {
        val bad = androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
        for (code in listOf(429, 458)) {
            val kind = com.alpha.player.player.ErrorClassifier.classify(bad, code)
            org.junit.Assert.assertEquals(com.alpha.player.player.ErrorKind.PROVIDER_LIMIT, kind)
            for (live in listOf(true, false)) {
                org.junit.Assert.assertEquals(
                    com.alpha.player.player.RecoveryAction.FAIL,
                    com.alpha.player.player.RecoveryPlanner.decide(kind, live, autoReconnect = true, consecutive = 1, hasAlternate = true),
                )
            }
        }
        org.junit.Assert.assertEquals(
            com.alpha.player.player.ErrorKind.SERVER,
            com.alpha.player.player.ErrorClassifier.classify(bad, 503),
        )
    }
}

class DecoderStallTest {
    private fun session() = com.alpha.player.player.SessionMetrics(
        "t", true, com.alpha.player.player.PlaybackProfile.AUTO, null, startMs = 1_000,
    ).also { it.onFirstFrame(2_000) }

    @org.junit.Test
    fun stall_with_full_buffer_is_counted_as_decoding_not_network() {
        val m = session()
        org.junit.Assert.assertFalse(m.onBufferingStart(5_000, bufferedAheadMs = 12_000))
        m.onBufferingEnd(5_400)
        val s = m.snapshot(6_000, true)
        org.junit.Assert.assertEquals(0, s.rebufferCount)
        org.junit.Assert.assertEquals(0L, s.rebufferMs)
        org.junit.Assert.assertEquals(1, s.decoderStalls)
    }

    @org.junit.Test
    fun stall_with_empty_buffer_is_still_a_network_rebuffer() {
        val m = session()
        org.junit.Assert.assertTrue(m.onBufferingStart(5_000, bufferedAheadMs = 200))
        m.onBufferingEnd(7_000)
        val s = m.snapshot(8_000, true)
        org.junit.Assert.assertEquals(1, s.rebufferCount)
        org.junit.Assert.assertEquals(2_000L, s.rebufferMs)
        org.junit.Assert.assertEquals(0, s.decoderStalls)
    }
}

class RedirectGuardTest {
    private val g = com.alpha.player.core.RedirectGuard
    private val api = "http://tv.example.com/player_api.php?username=u&password=p"

    @org.junit.Test
    fun credentials_never_follow_a_redirect_to_another_host() {
        org.junit.Assert.assertTrue(g.carriesCredentials(api))
        org.junit.Assert.assertFalse(g.allowed(api, "http://evil.example.net/player_api.php?username=u&password=p"))
        org.junit.Assert.assertTrue(g.allowed(api, "https://tv.example.com/player_api.php?username=u&password=p"))
        org.junit.Assert.assertTrue(g.allowed(api, "http://TV.example.com:8080/other"))
    }

    @org.junit.Test
    fun https_is_never_downgraded_and_only_http_schemes_are_followed() {
        org.junit.Assert.assertFalse(g.allowed("https://tv.example.com/list.m3u", "http://tv.example.com/list.m3u"))
        org.junit.Assert.assertFalse(g.allowed("http://tv.example.com/list.m3u", "file:///sdcard/x"))
        org.junit.Assert.assertFalse(g.allowed("http://tv.example.com/list.m3u", "not a url"))
    }

    @org.junit.Test
    fun a_plain_playlist_link_may_be_redirected_elsewhere() {
        org.junit.Assert.assertFalse(g.carriesCredentials("http://short.example.com/abc"))
        org.junit.Assert.assertTrue(g.allowed("http://short.example.com/abc", "https://cdn.example.org/list.m3u"))
        org.junit.Assert.assertTrue(g.carriesCredentials("http://u:p@tv.example.com/list.m3u"))
    }
}

class PlaylistUrlTest {
    private fun parse(u: String) = com.alpha.player.data.xtream.XtreamUrls.accountFromPlaylistUrl(u)

    @org.junit.Test
    fun xtream_playlist_link_is_recognised() {
        val a = parse(" http://tv.example.com:8080/get.php?username=jo%40x&password=p%26w&type=m3u_plus&output=ts ")!!
        org.junit.Assert.assertEquals("http://tv.example.com:8080", a.baseUrl)
        org.junit.Assert.assertEquals("jo@x", a.username)
        org.junit.Assert.assertEquals("p&w", a.password)
        org.junit.Assert.assertEquals("https://tv.example.com", parse("https://tv.example.com/get.php?password=b&username=a")!!.baseUrl)
    }

    @org.junit.Test
    fun other_links_stay_plain_m3u() {
        org.junit.Assert.assertNull(parse("http://tv.example.com/list.m3u"))
        org.junit.Assert.assertNull(parse("http://tv.example.com/get.php?username=a"))
        org.junit.Assert.assertNull(parse("http://tv.example.com/get.php?username=&password=b"))
        org.junit.Assert.assertNull(parse("ftp://tv.example.com/get.php?username=a&password=b"))
        org.junit.Assert.assertNull(parse("pas une url"))
    }

    @org.junit.Test
    fun parsed_account_never_prints_credentials() {
        val text = parse("http://tv.example.com/get.php?username=secretuser&password=secretpass").toString()
        org.junit.Assert.assertFalse(text.contains("secretuser") || text.contains("secretpass"))
    }
}

class SeekStepsTest {
    private val s = com.alpha.player.player.SeekSteps

    @org.junit.Test
    fun holding_the_key_grows_the_step() {
        org.junit.Assert.assertEquals(10_000L, s.stepMs(0))
        org.junit.Assert.assertEquals(30_000L, s.stepMs(5))
        org.junit.Assert.assertEquals(60_000L, s.stepMs(15))
        org.junit.Assert.assertEquals(180_000L, s.stepMs(30))
        var last = 0L
        for (i in 0..100) { org.junit.Assert.assertTrue(s.stepMs(i) >= last); last = s.stepMs(i) }
    }

    @org.junit.Test
    fun bar_target_stays_inside_the_film() {
        val twoHours = 7_200_000L
        org.junit.Assert.assertEquals(0L, s.barTarget(0, twoHours))
        org.junit.Assert.assertEquals(3_600_000L, s.barTarget(500, twoHours))
        org.junit.Assert.assertEquals(twoHours - 1_000, s.barTarget(1000, twoHours))
        org.junit.Assert.assertEquals(twoHours - 1_000, s.barTarget(5000, twoHours))
        org.junit.Assert.assertEquals(0L, s.barTarget(500, 0))
        org.junit.Assert.assertEquals(0L, s.barTarget(-3, twoHours))
    }
}
