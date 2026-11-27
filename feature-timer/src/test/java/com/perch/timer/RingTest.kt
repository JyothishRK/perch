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

class TickTest {
    @Test fun waitsUntilTheShownSecondChanges() {
        assertEquals(1000, nextSecondDelay(25 * 60_000L)) // "25:00" until 24:59.000
        assertEquals(1, nextSecondDelay(59_001)) // "01:00" -> "00:59" in 1 ms
        assertEquals(500, nextSecondDelay(1_500))
    }
}

class UntilTextTest {
    private val now = java.time.ZonedDateTime.of(2026, 11, 27, 23, 37, 0, 0, java.time.ZoneId.of("UTC"))

    @Test fun hoursAndMinutes() = assertEquals("Alarm in 7 h 23 min", untilText(now, now.plusHours(7).plusMinutes(23)))
    @Test fun roundsUp() = assertEquals("Alarm in 5 min", untilText(now, now.plusMinutes(4).plusSeconds(1)))
    @Test fun wholeHours() = assertEquals("Alarm in 24 h", untilText(now, now.plusDays(1)))
    @Test fun underAMinute() = assertEquals("Alarm in less than 1 min", untilText(now, now))
}
