package com.perch.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RingTest {
    private val wake = Ring("Wake", null, alarmId = 1)
    private val tea = Ring("Tea", null, snooze = false, isTimer = true)

    @Test fun collisionKeepsBothLabelsAndActions() {
        val both = tea.mergedWith(wake)
        assertEquals("Wake · Tea", both.displayLabel)
        assertTrue(both.canSnooze)
        assertTrue(both.hasTimer)
        assertEquals(listOf(1, null), both.rings.map { it.alarmId })
    }

    @Test fun timerAloneOffersPlusMinuteNotSnooze() {
        assertFalse(tea.canSnooze)
        assertTrue(tea.hasTimer)
    }

    @Test fun sameLabelTwiceShowsOnce() = assertEquals("Wake", wake.mergedWith(wake).displayLabel)

    @Test fun threeRingsFlatten() = assertEquals(3, wake.mergedWith(tea.mergedWith(wake.copy(label = "Gym"))).rings.size)
}
