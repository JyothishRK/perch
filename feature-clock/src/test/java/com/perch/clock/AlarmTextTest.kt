package com.perch.clock

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmTextTest {
    private val z = ZoneId.of("UTC")
    private fun t(h: Int, m: Int) = ZonedDateTime.of(2026, 11, 26, h, m, 0, 0, z)

    @Test fun hoursAndMinutes() = assertEquals("Alarm 07:30 · in 8 h 12 min", alarmText(t(7, 30).plusDays(1).minusDays(1), t(23, 18).minusDays(1)))
    @Test fun minutesOnly() = assertEquals("Alarm 07:30 · in 5 min", alarmText(t(7, 30), t(7, 25)))
}
