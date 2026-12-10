package dev.fedebyes.miboxhdrfix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnBootstrapTest {

    private fun bootstrap(maxAttempts: Int = 3, retrySpacingMs: Long = 60_000L) =
        VpnBootstrap(maxAttempts = maxAttempts, retrySpacingMs = retrySpacingMs)

    @Test
    fun `first attempt of a boot is allowed`() {
        val d = bootstrap().decide(attemptsDone = 0, lastAttemptElapsedMs = 0L, nowElapsedMs = 70_000L)
        assertTrue(d.allowed)
        assertEquals(0, d.effectiveAttempts)
        assertFalse(d.rebooted)
        assertEquals(1, bootstrap().nextAttempts(d))
    }

    @Test
    fun `attempts are bounded per boot`() {
        val b = bootstrap(maxAttempts = 3)
        // Counter at the cap, long ago in this boot -> nothing more is allowed.
        val d = b.decide(attemptsDone = 3, lastAttemptElapsedMs = 100_000L, nowElapsedMs = 500_000L)
        assertFalse(d.allowed)
        assertEquals(3, d.effectiveAttempts)
    }

    @Test
    fun `reboot resets the counter when elapsed goes backwards`() {
        val b = bootstrap(maxAttempts = 3)
        // Previous boot spent all 3 attempts at ~600s; now we are 70s into a
        // fresh boot, so the counter starts again and the attempt is allowed.
        val d = b.decide(attemptsDone = 3, lastAttemptElapsedMs = 600_000L, nowElapsedMs = 70_000L)
        assertTrue(d.rebooted)
        assertTrue(d.allowed)
        assertEquals(0, d.effectiveAttempts)
        assertEquals(1, b.nextAttempts(d))
    }

    @Test
    fun `not yet time - spacing between attempts in the same boot`() {
        val b = bootstrap(retrySpacingMs = 60_000L)
        // One attempt 10s ago: too soon, even though the budget is not spent.
        val tooSoon = b.decide(attemptsDone = 1, lastAttemptElapsedMs = 100_000L, nowElapsedMs = 110_000L)
        assertFalse(tooSoon.allowed)
        assertEquals(1, tooSoon.effectiveAttempts)

        // 61s later the spacing has elapsed and the attempt is allowed again.
        val spaced = b.decide(attemptsDone = 1, lastAttemptElapsedMs = 100_000L, nowElapsedMs = 161_000L)
        assertTrue(spaced.allowed)
        assertEquals(2, b.nextAttempts(spaced))
    }

    @Test
    fun `cap wins over spacing and negative counters are treated as zero`() {
        val b = bootstrap(maxAttempts = 2)
        // Counter above the cap: never allowed, spacing irrelevant.
        assertFalse(b.decide(attemptsDone = 5, lastAttemptElapsedMs = 10_000L, nowElapsedMs = 900_000L).allowed)
        // Garbage negative counter from prefs must not unlock extra attempts.
        val d = b.decide(attemptsDone = -3, lastAttemptElapsedMs = 0L, nowElapsedMs = 5_000L)
        assertTrue(d.allowed)
        assertEquals(0, d.effectiveAttempts)
    }
}
