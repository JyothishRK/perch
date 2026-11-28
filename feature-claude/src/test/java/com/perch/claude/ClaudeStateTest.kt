package com.perch.claude

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeStateTest {
    private val usage = Usage(UsageWindow(37.0, null), null)
    private val min = 60_000L

    private fun state(hasKey: Boolean? = true, enabled: Boolean = true, cachedAt: Long? = 0, error: FetchError? = null, now: Long = 0) =
        deriveState(hasKey, enabled, cachedAt?.let { CachedUsage(usage, it) }, error, "Pro", now)

    @Test fun connectionStates() {
        assertEquals(ClaudeUiState.Loading, state(hasKey = null))
        assertEquals(ClaudeUiState.NotConnected, state(hasKey = false))
        assertEquals(ClaudeUiState.Disabled, state(enabled = false)) // kill switch
        assertEquals(ClaudeUiState.NotConnected, state(hasKey = false, enabled = false))
        assertEquals(ClaudeUiState.Reconnect, state(error = FetchError.AUTH)) // numbers hidden
        assertEquals(ClaudeUiState.KeyRejected, state(cachedAt = null, error = FetchError.AUTH)) // never worked
        assertEquals(ClaudeUiState.Loading, state(cachedAt = null))
        assertEquals(ClaudeUiState.Unavailable, state(cachedAt = null, error = FetchError.UNAVAILABLE))
    }

    @Test fun freshVsStale() {
        val fresh = state(now = 15 * min) as ClaudeUiState.Shown
        assertFalse(fresh.stale)
        val stale = state(now = 15 * min + 1) as ClaudeUiState.Shown
        assertTrue(stale.stale)
        val failed = state(now = min, error = FetchError.UNAVAILABLE) as ClaudeUiState.Shown
        assertEquals("Couldn't update. Pull down to try again.", failed.problem)
    }

    @Test fun scheduleFloorAndBackoff() {
        var now = 0L
        val s = FetchSchedule { now }
        assertTrue(s.autoDue()) // never fetched
        assertTrue(s.manualAllowed())

        s.record(success = true)
        now = 59_999
        assertFalse(s.manualAllowed()) // 1/min floor
        now = min
        assertTrue(s.manualAllowed())
        assertFalse(s.autoDue())
        now = 5 * min
        assertTrue(s.autoDue()) // 5 min poll

        // failures: 2, 4, 8 ... capped at 60 min, never under 1 min
        val waits = (1..8).map { s.record(success = false); s.nextAutoAt() - now }
        assertEquals(listOf(2L, 4, 8, 15, 15, 15, 15, 15).map { it * min }, waits)

        s.record(success = true)
        assertEquals(now + 5 * min, s.nextAutoAt())

        // page becomes visible while backing off: retry now, but never inside the 1-min floor
        s.record(success = false)
        s.resumed()
        assertFalse(s.autoDue() && s.failures == 0)
        now += min
        s.resumed()
        assertTrue(s.autoDue())
        s.record(success = true)

        s.reset(lastAttemptAt = now - 4 * min) // restart with 4-min-old cached data
        assertFalse(s.autoDue())
        now += min
        assertTrue(s.autoDue())
    }
}
