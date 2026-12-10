package com.alpha.player

import com.alpha.player.diag.SpeedResult
import com.alpha.player.diag.SpeedTier
import com.alpha.player.diag.SpeedVerdict
import com.alpha.player.player.StallPolicy
import com.alpha.player.player.StallVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StallPolicyTest {
    private val stall = 20_000L

    @Test
    fun short_wait_is_left_alone() {
        assertEquals(StallVerdict.WAIT, StallPolicy.judge(5_000, 5_000, stall))
        assertEquals(StallVerdict.WAIT, StallPolicy.judge(19_999, 19_999, stall))
    }

    @Test
    fun silent_server_is_restarted() {
        assertEquals(StallVerdict.FROZEN, StallPolicy.judge(20_000, 20_000, stall))
        assertEquals(StallVerdict.FROZEN, StallPolicy.judge(45_000, 21_000, stall))
    }

    @Test
    fun slow_but_alive_stream_is_not_restarted() {
        // Des octets sont arrivés il y a une seconde : la connexion est lente, pas figée.
        assertEquals(StallVerdict.SLOW, StallPolicy.judge(20_000, 1_000, stall))
        assertEquals(StallVerdict.SLOW, StallPolicy.judge(79_000, 500, stall))
    }

    @Test
    fun endless_wait_with_data_is_eventually_restarted() {
        assertEquals(StallVerdict.STUCK, StallPolicy.judge(80_000, 500, stall))
    }
}

class SpeedVerdictTest {
    @Test
    fun tiers_follow_measured_rate() {
        assertEquals(SpeedTier.INSUFFICIENT, SpeedVerdict.tier(1.2f))
        assertEquals(SpeedTier.SD, SpeedVerdict.tier(4f))
        assertEquals(SpeedTier.HD, SpeedVerdict.tier(8f))
        assertEquals(SpeedTier.FULL_HD, SpeedVerdict.tier(20f))
        assertEquals(SpeedTier.UHD, SpeedVerdict.tier(60f))
    }

    @Test
    fun enough_needs_headroom_and_both_values() {
        assertEquals(true, SpeedVerdict.enoughFor(12f, 6f))
        assertEquals(false, SpeedVerdict.enoughFor(7f, 6f))
        assertNull(SpeedVerdict.enoughFor(null, 6f))
        assertNull(SpeedVerdict.enoughFor(12f, null))
        assertNull(SpeedVerdict.enoughFor(12f, 0f))
    }

    @Test
    fun rate_ignores_warmup_when_test_is_long_enough() {
        // 1 Mo pendant la première seconde, puis 2,5 Mo/s : 20 Mb/s après la montée en charge.
        val samples = listOf(0L to 0L, 1_000L to 1_000_000L, 2_000L to 3_500_000L, 3_000L to 6_000_000L)
        assertEquals(20f, SpeedVerdict.rate(samples)!!, 0.01f)
    }

    @Test
    fun rate_uses_everything_on_a_short_test() {
        val samples = listOf(0L to 0L, 500L to 500_000L, 1_200L to 1_200_000L)
        assertEquals(8f, SpeedVerdict.rate(samples)!!, 0.01f)
        assertNull(SpeedVerdict.rate(listOf(0L to 0L)))
        assertNull(SpeedVerdict.rate(listOf(0L to 0L, 1_000L to 0L)))
    }

    @Test
    fun latency_is_median_with_jitter() {
        val (median, jitter) = SpeedVerdict.latency(listOf(40f, 50f, 45f, 300f, 42f))!!
        assertEquals(45f, median, 0.01f)
        assertTrue(jitter > 50f)
        assertNull(SpeedVerdict.latency(emptyList()))
    }

    @Test
    fun result_survives_storage() {
        val r = SpeedResult(1_700_000_000_000, 23.4f, null, 41f, 3.5f, 30_000_000)
        assertEquals(r, SpeedResult.decode(r.encode()))
        assertNull(SpeedResult.decode(null))
        assertNull(SpeedResult.decode("abc"))
    }
}
