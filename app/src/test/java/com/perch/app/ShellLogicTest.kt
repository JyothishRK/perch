package com.perch.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import kotlin.math.abs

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

    @Test fun burnInStaysInBoundsMovesGentlyAndCoversTheBox() {
        val start = 29_000_000L // ~2025 in epoch minutes
        val range = -BURN_IN_MAX_DP..BURN_IN_MAX_DP
        var prev = burnInOffset(start)
        var minX = 0f; var maxX = 0f; var minY = 0f; var maxY = 0f
        for (m in start + 1..start + 37 * 53) {
            val p = burnInOffset(m)
            assertTrue(p.first in range && p.second in range)
            assertTrue(abs(p.first - prev.first) <= 2.5f && abs(p.second - prev.second) <= 2.5f)
            minX = minOf(minX, p.first); maxX = maxOf(maxX, p.first)
            minY = minOf(minY, p.second); maxY = maxOf(maxY, p.second)
            prev = p
        }
        assertTrue(minX < -11f && maxX > 11f && minY < -11f && maxY > 11f)
        assertTrue(burnInOffset(-1L).first in range) // floorMod: no surprise on odd inputs
    }
}

class OemReliabilityTest {
    @Test fun vendorsMapToTheirScreens() {
        assertTrue(isColorOs("realme") && isColorOs("OPPO") && isColorOs("OnePlus"))
        assertFalse(isColorOs("Google"))
        assertEquals("Allow auto-launch", reliabilityScreens("realme").first().label)
        assertEquals("com.miui.securitycenter", reliabilityScreens("Redmi").single().components.first().first)
        assertEquals(1, reliabilityScreens("samsung").size)
        assertTrue(reliabilityScreens("Google").isEmpty())
        assertEquals("https://dontkillmyapp.com/realme", dontKillMyAppUrl("realme"))
        assertEquals("https://dontkillmyapp.com/xiaomi", dontKillMyAppUrl("POCO"))
        assertEquals("https://dontkillmyapp.com/", dontKillMyAppUrl("Pixel"))
    }
}
