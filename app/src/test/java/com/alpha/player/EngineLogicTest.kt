package com.alpha.player

import androidx.media3.common.PlaybackException
import com.alpha.player.player.AutoTuner
import com.alpha.player.player.BufferLevel
import com.alpha.player.player.BufferPolicy
import com.alpha.player.player.Cancellable
import com.alpha.player.player.ErrorClassifier
import com.alpha.player.player.ErrorKind
import com.alpha.player.player.MetricsSnapshot
import com.alpha.player.player.NetworkSimulation
import com.alpha.player.player.PlaybackProfile
import com.alpha.player.player.ReconnectController
import com.alpha.player.player.ReconnectPolicy
import com.alpha.player.player.RecoveryAction
import com.alpha.player.player.RecoveryPlanner
import com.alpha.player.player.Scheduler
import com.alpha.player.player.SessionMetrics
import com.alpha.player.player.StabilityScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Planificateur manuel : le test décide quand le temps passe. */
private class FakeScheduler : Scheduler {
    class Task(val delay: Long, val action: () -> Unit) {
        var cancelled = false
    }

    val tasks = ArrayList<Task>()
    override fun schedule(delayMs: Long, action: () -> Unit): Cancellable {
        val t = Task(delayMs, action)
        tasks += t
        return Cancellable { t.cancelled = true }
    }

    val live get() = tasks.filter { !it.cancelled }
    fun runNext() {
        val t = live.first()
        tasks.remove(t)
        t.action()
    }
}

class BufferPolicyTest {
    @Test
    fun profiles_map_to_expected_levels() {
        // AUTO donne la priorité à la stabilité : grand tampon d'emblée.
        assertEquals(BufferLevel.LARGE, BufferPolicy.effectiveLevel(PlaybackProfile.AUTO, null, 0))
        assertEquals(BufferLevel.LARGE, BufferPolicy.effectiveLevel(PlaybackProfile.STABILITY, null, 0))
        assertEquals(BufferLevel.NORMAL, BufferPolicy.effectiveLevel(PlaybackProfile.QUALITY, null, 0))
    }

    @Test
    fun auto_boost_raises_level_but_never_past_xlarge() {
        assertEquals(BufferLevel.XLARGE, BufferPolicy.effectiveLevel(PlaybackProfile.AUTO, null, 1))
        assertEquals(BufferLevel.XLARGE, BufferPolicy.effectiveLevel(PlaybackProfile.AUTO, null, 2))
        assertEquals(BufferLevel.XLARGE, BufferPolicy.effectiveLevel(PlaybackProfile.AUTO, null, 9))
    }

    @Test
    fun user_level_always_wins() {
        assertEquals(BufferLevel.SMALL, BufferPolicy.effectiveLevel(PlaybackProfile.STABILITY, BufferLevel.SMALL, 2))
    }

    @Test
    fun boost_is_ignored_outside_auto() {
        assertEquals(BufferLevel.LARGE, BufferPolicy.effectiveLevel(PlaybackProfile.STABILITY, null, 2))
        assertEquals(BufferLevel.NORMAL, BufferPolicy.effectiveLevel(PlaybackProfile.QUALITY, null, 2))
    }

    @Test
    fun buffers_grow_with_level_and_stay_consistent() {
        var previous = 0
        for (level in BufferLevel.entries) {
            val p = BufferPolicy.params(level, 256)
            assertTrue(p.minMs > previous)
            assertTrue(p.maxMs >= p.minMs)
            assertTrue(p.rebufferMs >= p.playMs)
            assertTrue(p.playMs < p.minMs)
            previous = p.minMs
        }
    }

    @Test
    fun buffer_bytes_never_exceed_a_quarter_of_the_heap() {
        for (heap in listOf(64, 128, 192, 256, 512)) {
            for (level in BufferLevel.entries) {
                val bytes = BufferPolicy.params(level, heap).targetBytes
                assertTrue("heap=$heap level=$level", bytes <= maxOf(12, heap / 4) * 1024 * 1024)
                assertTrue(bytes <= 48 * 1024 * 1024)
            }
        }
    }

    @Test
    fun stability_profile_tolerates_slower_networks() {
        val quality = BufferPolicy.timeouts(PlaybackProfile.QUALITY)
        val stable = BufferPolicy.timeouts(PlaybackProfile.STABILITY)
        assertTrue(stable.connectMs > quality.connectMs)
        assertTrue(stable.readMs > quality.readMs)
        assertTrue(stable.stallMs > quality.stallMs)
        // AUTO est aussi tolérant que STABILITÉ.
        assertEquals(stable, BufferPolicy.timeouts(PlaybackProfile.AUTO))
    }

    @Test
    fun initial_bitrate_prefers_real_measurement() {
        assertEquals(3_300_000L, BufferPolicy.initialBitrate(PlaybackProfile.QUALITY, 3_300_000L))
        assertTrue(BufferPolicy.initialBitrate(PlaybackProfile.STABILITY, null) < BufferPolicy.initialBitrate(PlaybackProfile.QUALITY, null))
    }
}

class AutoTunerTest {
    @Test
    fun two_rebuffers_in_window_raise_boost() {
        val t = AutoTuner()
        assertFalse(t.onRebuffer(0))
        assertTrue(t.onRebuffer(60_000))
        assertEquals(1, t.boost)
    }

    @Test
    fun isolated_rebuffers_do_not_raise_boost() {
        val t = AutoTuner()
        assertFalse(t.onRebuffer(0))
        assertFalse(t.onRebuffer(6 * 60_000L))
        assertEquals(0, t.boost)
    }

    @Test
    fun boost_is_capped() {
        val t = AutoTuner()
        var now = 0L
        repeat(10) {
            t.onRebuffer(now)
            now += 1_000
        }
        assertEquals(2, t.boost)
    }

    @Test
    fun calm_period_lowers_boost_one_step_at_a_time() {
        val t = AutoTuner()
        t.onRebuffer(0); t.onRebuffer(1_000); t.onRebuffer(2_000); t.onRebuffer(3_000)
        assertEquals(2, t.boost)
        assertFalse(t.onTick(3_000 + 14 * 60_000L))
        assertTrue(t.onTick(3_000 + 15 * 60_000L))
        assertEquals(1, t.boost)
        assertFalse(t.onTick(3_000 + 20 * 60_000L))
        assertTrue(t.onTick(3_000 + 30 * 60_000L))
        assertEquals(0, t.boost)
        assertFalse(t.onTick(3_000 + 90 * 60_000L))
    }
}

class RecoveryTest {
    @Test
    fun error_codes_are_classified() {
        assertEquals(ErrorKind.NETWORK, ErrorClassifier.classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, null))
        assertEquals(ErrorKind.NETWORK, ErrorClassifier.classify(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, null))
        assertEquals(ErrorKind.AUTH, ErrorClassifier.classify(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 403))
        assertEquals(ErrorKind.NOT_FOUND, ErrorClassifier.classify(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 404))
        assertEquals(ErrorKind.SERVER, ErrorClassifier.classify(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, 502))
        assertEquals(ErrorKind.CLEARTEXT, ErrorClassifier.classify(PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED, null))
        assertEquals(ErrorKind.DECODER, ErrorClassifier.classify(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, null))
        assertEquals(ErrorKind.DECODER, ErrorClassifier.classify(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, null))
        assertEquals(ErrorKind.SOURCE, ErrorClassifier.classify(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, null))
        assertEquals(ErrorKind.BEHIND_LIVE, ErrorClassifier.classify(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW, null))
        assertEquals(ErrorKind.OTHER, ErrorClassifier.classify(PlaybackException.ERROR_CODE_UNSPECIFIED, null))
    }

    @Test
    fun live_network_errors_retry_forever() {
        for (n in listOf(1, 5, 50, 500)) {
            assertEquals(RecoveryAction.RETRY, RecoveryPlanner.decide(ErrorKind.NETWORK, true, true, n, false))
            assertEquals(RecoveryAction.RETRY, RecoveryPlanner.decide(ErrorKind.SERVER, true, true, n, false))
        }
    }

    @Test
    fun vod_network_errors_eventually_stop() {
        assertEquals(RecoveryAction.RETRY, RecoveryPlanner.decide(ErrorKind.NETWORK, false, true, 10, false))
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.NETWORK, false, true, 11, false))
    }

    @Test
    fun auto_reconnect_off_fails_immediately_except_live_window() {
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.NETWORK, true, false, 1, true))
        assertEquals(RecoveryAction.RESUME_LIVE, RecoveryPlanner.decide(ErrorKind.BEHIND_LIVE, true, false, 1, false))
    }

    @Test
    fun cleartext_never_retries() {
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.CLEARTEXT, true, true, 1, true))
    }

    @Test
    fun decoder_retries_once_then_switches_or_fails() {
        assertEquals(RecoveryAction.RETRY, RecoveryPlanner.decide(ErrorKind.DECODER, true, true, 1, true))
        assertEquals(RecoveryAction.SWITCH_SOURCE, RecoveryPlanner.decide(ErrorKind.DECODER, true, true, 2, true))
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.DECODER, true, true, 2, false))
    }

    @Test
    fun auth_errors_are_bounded_to_protect_the_account() {
        assertEquals(RecoveryAction.RETRY, RecoveryPlanner.decide(ErrorKind.AUTH, true, true, 3, false))
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.AUTH, true, true, 4, false))
    }

    @Test
    fun not_found_and_source_prefer_the_alternate_url() {
        assertEquals(RecoveryAction.SWITCH_SOURCE, RecoveryPlanner.decide(ErrorKind.NOT_FOUND, true, true, 1, true))
        assertEquals(RecoveryAction.SWITCH_SOURCE, RecoveryPlanner.decide(ErrorKind.SOURCE, true, true, 1, true))
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.NOT_FOUND, true, true, 3, false))
        assertEquals(RecoveryAction.RETRY, RecoveryPlanner.decide(ErrorKind.SOURCE, true, true, 6, false))
        assertEquals(RecoveryAction.FAIL, RecoveryPlanner.decide(ErrorKind.SOURCE, true, true, 7, false))
    }

    @Test
    fun backoff_is_exponential_and_capped() {
        val p = ReconnectPolicy(baseDelayMs = 2_000, maxDelayMs = 30_000)
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (1..6).map(p::delayFor))
        assertEquals(30_000L, p.delayFor(1_000))
    }
}

class ReconnectControllerTest {
    private val scheduler = FakeScheduler()
    private val attempts = ArrayList<Int>()
    private val controller = ReconnectController(scheduler, ReconnectPolicy(2_000)) { attempts += it }

    @Test
    fun simultaneous_requests_produce_a_single_reconnection() {
        assertEquals(2_000L, controller.request())
        assertNull(controller.request())
        assertNull(controller.request(immediate = true))
        assertEquals(1, scheduler.live.size)
        scheduler.runNext()
        assertEquals(listOf(1), attempts)
        assertEquals(ReconnectController.State.IDLE, controller.state)
    }

    @Test
    fun delays_grow_until_playback_is_healthy_again() {
        assertEquals(2_000L, controller.request()); scheduler.runNext()
        assertEquals(4_000L, controller.request()); scheduler.runNext()
        assertEquals(8_000L, controller.request()); scheduler.runNext()
        controller.onHealthy()
        assertEquals(2_000L, controller.request())
    }

    @Test
    fun network_loss_parks_the_retry_until_network_returns() {
        controller.request()
        controller.onNetworkLost()
        assertEquals(ReconnectController.State.WAITING_NETWORK, controller.state)
        assertTrue(scheduler.live.isEmpty())
        assertNull(controller.request())

        controller.onNetworkAvailable()
        assertEquals(ReconnectController.State.SCHEDULED, controller.state)
        assertEquals(800L, scheduler.live.single().delay)
        scheduler.runNext()
        assertEquals(1, attempts.size)
    }

    @Test
    fun network_events_are_ignored_when_nothing_is_pending() {
        controller.onNetworkLost()
        controller.onNetworkAvailable()
        assertEquals(ReconnectController.State.IDLE, controller.state)
        assertTrue(scheduler.tasks.isEmpty())
    }

    @Test
    fun waiting_for_network_from_idle_resumes_once() {
        controller.waitForNetwork()
        controller.onNetworkAvailable()
        controller.onNetworkAvailable()
        assertEquals(1, scheduler.live.size)
        scheduler.runNext()
        assertEquals(listOf(1), attempts)
    }

    @Test
    fun cancel_clears_everything() {
        controller.request()
        controller.cancel()
        assertTrue(scheduler.live.isEmpty())
        assertEquals(0, controller.attempt)
        assertEquals(2_000L, controller.request())
    }
}

class MetricsTest {
    private fun session() = SessionMetrics("t", true, PlaybackProfile.AUTO, null, startMs = 1_000)

    @Test
    fun startup_time_is_measured_once() {
        val m = session()
        m.onFirstFrame(1_850)
        m.onFirstFrame(9_999)
        assertEquals(850L, m.startupMs)
    }

    @Test
    fun buffering_before_first_frame_is_not_a_rebuffer() {
        val m = session()
        assertFalse(m.onBufferingStart(1_100))
        assertEquals(0, m.rebufferCount)
        assertEquals(0L, m.rebufferMs(5_000))
    }

    @Test
    fun rebuffer_time_accumulates_and_counts_once_per_stall() {
        val m = session()
        m.onFirstFrame(2_000)
        assertTrue(m.onBufferingStart(10_000))
        assertFalse(m.onBufferingStart(11_000))
        assertEquals(2_000L, m.rebufferMs(12_000))
        m.onBufferingEnd(13_000)
        assertTrue(m.onBufferingStart(20_000))
        m.onBufferingEnd(21_500)
        assertEquals(2, m.rebufferCount)
        assertEquals(4_500L, m.rebufferMs(99_000))
    }

    @Test
    fun error_log_is_bounded() {
        val m = session()
        repeat(50) { m.recordError(com.alpha.player.player.ErrorRecord(it.toLong(), ErrorKind.NETWORK, "c", "d")) }
        assertEquals(20, m.snapshot(0, true).errors.size)
        assertEquals(49L, m.snapshot(0, true).errors.last().atMs)
    }

    @Test
    fun stability_needs_a_minimum_of_real_measurements() {
        assertNull(StabilityScore.compute(MetricsSnapshot(watchMs = 30_000)))
        assertEquals(100, StabilityScore.compute(MetricsSnapshot(watchMs = 3_600_000)))
    }

    @Test
    fun stability_drops_with_interruptions() {
        val clean = StabilityScore.compute(MetricsSnapshot(watchMs = 3_600_000))!!
        val fewStalls = StabilityScore.compute(MetricsSnapshot(watchMs = 3_600_000, rebufferCount = 3, rebufferMs = 20_000))!!
        val bad = StabilityScore.compute(MetricsSnapshot(watchMs = 3_600_000, rebufferCount = 30, rebufferMs = 600_000, reconnectCount = 12))!!
        assertTrue(clean > fewStalls)
        assertTrue(fewStalls > bad)
        assertTrue(fewStalls >= 85)
        assertTrue(bad <= 30)
    }

    @Test
    fun stability_stays_within_bounds() {
        val worst = StabilityScore.compute(
            MetricsSnapshot(watchMs = 60_000, rebufferMs = 6_000_000, rebufferCount = 999, reconnectCount = 999, droppedFrames = 999_999),
        )!!
        assertTrue(worst in 0..100)
    }
}

class NetworkSimulationTest {
    @Test
    fun inactive_simulation_never_waits() {
        assertEquals(0L, NetworkSimulation().reserve(1_000_000, 0))
    }

    @Test
    fun throttle_matches_requested_rate() {
        val sim = NetworkSimulation().apply { maxKbps = 2_000 }
        // 250 000 octets = 2 Mbit => 1 s à 2 Mb/s.
        assertEquals(1_000L, sim.reserve(250_000, 0))
        // Une seconde lecture immédiate s'ajoute à la file : le seau est partagé.
        assertEquals(2_000L, sim.reserve(250_000, 0))
        assertEquals("2.0 Mb/s", sim.label())
    }

    @Test
    fun outage_window_is_scheduled_in_the_future() {
        val sim = NetworkSimulation()
        sim.scheduleOutage(nowMs = 1_000, startInMs = 20_000, durationMs = 15_000)
        assertFalse(sim.inOutage(1_000))
        assertTrue(sim.inOutage(21_000))
        assertTrue(sim.inOutage(35_999))
        assertFalse(sim.inOutage(36_000))
    }
}
