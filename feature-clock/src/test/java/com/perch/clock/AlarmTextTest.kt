package com.perch.clock

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class AlarmTextTest {
    private val z = ZoneId.of("UTC")
    private fun t(h: Int, m: Int) = ZonedDateTime.of(2026, 11, 26, h, m, 0, 0, z)

    @Test fun hoursAndMinutes() = assertEquals(TimeLeft(0, 8, 12), timeLeft(t(7, 30), t(23, 18).minusDays(1)))
    @Test fun minutesOnly() = assertEquals(TimeLeft(0, 0, 5), timeLeft(t(7, 30), t(7, 25)))
    @Test fun daysFrom24h() = assertEquals(TimeLeft(4, 12, 0), timeLeft(t(7, 30).plusDays(4).plusHours(12), t(7, 30)))
    @Test fun pastIsZero() = assertEquals(TimeLeft(0, 0, 0), timeLeft(t(7, 0), t(8, 0)))
}
