package com.perch.timer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReliabilityTest {
    @Test
    fun aggressiveOemIgnoresCaseAndSpaces() {
        assertTrue(isAggressiveOem("realme") && isAggressiveOem(" Xiaomi ") && isAggressiveOem("OnePlus"))
        assertFalse(isAggressiveOem("Google"))
    }

    @Test
    fun missingIsOrderedMostSeriousFirst() {
        // The Timer page shows only the first missing item, so ringing at all beats ringing on time.
        assertTrue(Missing.EXACT_ALARMS.ordinal < Missing.BATTERY.ordinal)
        assertTrue(Missing.BACKGROUND.ordinal < Missing.BATTERY.ordinal)
    }
}
