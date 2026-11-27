package com.perch.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class RescheduleTest {
    private val now = 1_000_000_000L

    @Test fun futureOrUnknownIsOnTime() {
        assertEquals(Lateness.ON_TIME, lateness(null, now))
        assertEquals(Lateness.ON_TIME, lateness(now + 1, now))
    }

    @Test fun slightlyLateRingsNow() {
        assertEquals(Lateness.RING_NOW, lateness(now, now))
        assertEquals(Lateness.RING_NOW, lateness(now - MISSED_GRACE_MS, now))
    }

    @Test fun lateBeyondGraceIsMissed() = assertEquals(Lateness.MISSED, lateness(now - MISSED_GRACE_MS - 1, now))

    @Test fun clockChangeKeepsRemainingDuration() {
        // 5 min left by elapsed time; the wall clock jumped an hour forward, so endAt is stale.
        val end = timerEndAfterReschedule(endAtMs = now - 3_300_000, endElapsed = 800_000, nowMs = now, elapsedNow = 500_000, afterBoot = false)
        assertEquals(now + 300_000, end)
    }

    @Test fun afterBootTrustsWallClock() =
        assertEquals(now + 42, timerEndAfterReschedule(now + 42, endElapsed = 9_999_999, nowMs = now, elapsedNow = 10, afterBoot = true))

    @Test fun elapsedEndInThePastRingsNow() =
        assertEquals(now, timerEndAfterReschedule(now + 99, endElapsed = 100, nowMs = now, elapsedNow = 200, afterBoot = false))

    @Test fun missedBootBroadcastFallsBackToWallClock() =
        // Up 3 days, rebooted, no BOOT_COMPLETED: the old elapsed end would push a 5 min timer out by days.
        assertEquals(now + 300_000, timerEndAfterReschedule(now + 300_000, endElapsed = 259_500_000, nowMs = now, elapsedNow = 60_000, afterBoot = false, totalMs = 1_500_000))
}
