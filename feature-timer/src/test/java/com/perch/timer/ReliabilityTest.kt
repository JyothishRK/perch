package com.perch.timer

import org.junit.Assert.assertEquals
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

    @Test
    fun silentProblemIsVolumeOrNotifications() {
        assertEquals(null, silentAlarmProblem(listOf(Missing.EXACT_ALARMS, Missing.BATTERY, Missing.FULL_SCREEN)))
        assertEquals(Missing.ALARM_VOLUME, silentAlarmProblem(listOf(Missing.BATTERY, Missing.ALARM_VOLUME, Missing.NOTIFICATIONS)))
        assertEquals(Missing.RING_CHANNEL, silentAlarmProblem(listOf(Missing.RING_CHANNEL)))
        assertEquals(Missing.NOTIFICATIONS, silentAlarmProblem(listOf(Missing.NOTIFICATIONS)))
    }
}
