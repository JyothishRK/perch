package com.perch.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import kotlin.random.Random

class ShellLogicTest {
    private val s = LocalTime.of(23, 0)
    private val e = LocalTime.of(7, 0)

    @Test fun nightCrossingMidnight() {
        assertTrue(isNight(LocalTime.of(23, 0), s, e))
        assertTrue(isNight(LocalTime.of(0, 30), s, e))
        assertTrue(isNight(LocalTime.of(6, 59), s, e))
        assertFalse(isNight(LocalTime.of(7, 0), s, e))
        assertFalse(isNight(LocalTime.of(12, 0), s, e))
        assertFalse(isNight(LocalTime.of(22, 59), s, e))
    }

    @Test fun nightSameDayAndEmpty() {
        assertTrue(isNight(LocalTime.of(2, 0), LocalTime.of(1, 0), LocalTime.of(5, 0)))
        assertFalse(isNight(LocalTime.of(5, 0), LocalTime.of(1, 0), LocalTime.of(5, 0)))
        assertFalse(isNight(LocalTime.of(3, 0), s, s))
    }

    @Test fun burnInStaysInBounds() {
        val r = Random(42)
        var p = 0 to 0
        repeat(10_000) {
            p = burnInStep(p.first, p.second, r)
            assertTrue(p.first in -BURN_IN_MAX_PX..BURN_IN_MAX_PX && p.second in -BURN_IN_MAX_PX..BURN_IN_MAX_PX)
        }
    }
}
