package dev.ehsanfahad.darkchamber.app.share

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * When the app is woken to delete shared copies: in steps, each early enough that a wake run as late as the platform
 * allows — three quarters of its delay — still comes by the deadline.
 */
class DeletionWakeTest {
    /** The latest a wake set [delay] milliseconds ahead may run, measured: its delay plus three quarters of it. */
    private fun latest(delay: Long): Double = delay * 1.75

    @Test
    fun a_past_deadline_wakes_at_once() {
        assertEquals(0L, wakeDelay(now = NOW, deadline = NOW))
        assertEquals(0L, wakeDelay(now = NOW, deadline = NOW - 5_000))
    }

    /** Under a minute left, the wake is set at the deadline: late by at most three quarters of that minute. */
    @Test
    fun the_last_minute_wakes_at_the_deadline() {
        assertEquals(1L, wakeDelay(now = NOW, deadline = NOW + 1))
        assertEquals(30_000L, wakeDelay(now = NOW, deadline = NOW + 30_000))
        assertEquals(60_000L, wakeDelay(now = NOW, deadline = NOW + 60_000))
    }

    @Test
    fun more_than_a_minute_left_wakes_at_the_time_left_over_one_and_three_quarters() {
        assertEquals(34_286L, wakeDelay(now = NOW, deadline = NOW + 60_001))
        assertEquals(171_428L, wakeDelay(now = NOW, deadline = NOW + 300_000))
        assertEquals(1_028_571L, wakeDelay(now = NOW, deadline = NOW + 1_800_000))
    }

    /** Both sides, over every time a share keeps: at its latest a wake comes by the deadline, and no earlier needed. */
    @Test
    fun every_wake_at_its_latest_comes_by_the_deadline() {
        for (left in 60_001L..1_800_000L step 997) {
            val delay = wakeDelay(now = NOW, deadline = NOW + left)
            assertTrue(latest(delay) <= left, "left $left: $delay")
            assertTrue(latest(delay + 1) > left, "left $left: $delay is not the latest that fits")
        }
    }

    /** Waking again and again for what is left reaches the deadline in a handful of steps, not an endless crawl. */
    @Test
    fun the_steps_reach_the_deadline() {
        val deadline = NOW + 1_800_000L
        var now = NOW
        var steps = 0
        while (now < deadline) {
            now += wakeDelay(now, deadline)
            steps++
            assertTrue(steps <= 12, "still $steps steps in, ${deadline - now} ms left")
        }
        assertEquals(deadline, now)
    }

    private companion object {
        const val NOW = 1_796_750_000_000L
    }
}
