package com.perch.timer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FireDedupeTest {
    private val now = 1_700_000_000_000L

    @Test fun onTimeFireRings() = assertFalse(isAlreadyHandledFire(now, now))

    @Test fun lateFireRings() = assertFalse(isAlreadyHandledFire(now - 5 * 60_000, now)) // re-armed in the past after boot

    @Test fun fireWithinSlackRings() = assertFalse(isAlreadyHandledFire(now + FIRE_SLACK_MS, now))

    @Test fun secondFireAfterMovingToTomorrowIsSkipped() = assertTrue(isAlreadyHandledFire(now + 24 * 3_600_000L, now))

    @Test fun legacyRowWithoutNextAtRings() = assertFalse(isAlreadyHandledFire(null, now))
}
