package com.perch.timer

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SATURDAY
import java.time.DayOfWeek.SUNDAY
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class TimeTest {
    private val ny = ZoneId.of("America/New_York")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, ny)

    @Test fun oneShotLaterToday() =
        assertEquals(at(2026, 11, 26, 7, 0), nextOccurrence(LocalTime.of(7, 0), emptySet(), at(2026, 11, 26, 6, 0)))

    @Test fun oneShotCrossesMidnight() =
        assertEquals(at(2026, 11, 27, 7, 0), nextOccurrence(LocalTime.of(7, 0), emptySet(), at(2026, 11, 26, 23, 30)))

    @Test fun exactlyNowMeansNextTime() =
        assertEquals(at(2026, 11, 27, 7, 0), nextOccurrence(LocalTime.of(7, 0), emptySet(), at(2026, 11, 26, 7, 0)))

    @Test fun repeatSkipsToNextSelectedDay() {
        // 2026-11-26 is a Thursday; next of Mon/Fri after Fri 08:00 is Monday.
        assertEquals(at(2026, 11, 27, 7, 0), nextOccurrence(LocalTime.of(7, 0), setOf(MONDAY, FRIDAY), at(2026, 11, 26, 9, 0)))
        assertEquals(at(2026, 11, 30, 7, 0), nextOccurrence(LocalTime.of(7, 0), setOf(MONDAY, FRIDAY), at(2026, 11, 27, 8, 0)))
    }

    @Test fun repeatSameDayNextWeek() =
        assertEquals(at(2026, 12, 3, 7, 0), nextOccurrence(LocalTime.of(7, 0), setOf(now().dayOfWeek), now()))

    private fun now() = at(2026, 11, 26, 8, 0)

    @Test fun dstGapShiftsForward() {
        // 2026-03-08 02:30 does not exist in New York; rings at 03:30 EDT, which is the same instant gap-adjusted.
        val next = nextOccurrence(LocalTime.of(2, 30), setOf(SUNDAY), at(2026, 3, 7, 12, 0))
        assertEquals(ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0, ny), next)
    }

    @Test fun dstOverlapRingsOnce() {
        // 2026-11-01 01:30 happens twice; first is used, and after it rings the next one is a day later.
        val first = nextOccurrence(LocalTime.of(1, 30), emptySet(), at(2026, 10, 31, 22, 0))
        assertEquals(ZonedDateTime.of(2026, 11, 1, 1, 30, 0, 0, ny).withEarlierOffsetAtOverlap(), first)
        val afterRing = nextOccurrence(LocalTime.of(1, 30), emptySet(), first.plusSeconds(1))
        assertEquals(at(2026, 11, 2, 1, 30), afterRing)
    }

    @Test fun daysMaskRoundTrip() {
        val days = setOf(MONDAY, SATURDAY, SUNDAY)
        assertEquals(days, daysOf(maskOf(days)))
        assertEquals(0b1100001, maskOf(days))
    }

    @Test fun daysTextPresetsAndCustom() {
        assertEquals("Once", daysText(0, Locale.US))
        assertEquals("Every day", daysText(EVERY_DAY, Locale.US))
        assertEquals("Weekdays", daysText(WEEKDAYS, Locale.US))
        assertEquals("Weekends", daysText(WEEKENDS, Locale.US))
        assertEquals("Mon Wed", daysText(maskOf(setOf(MONDAY, java.time.DayOfWeek.WEDNESDAY)), Locale.US))
    }

    @Test fun twelveHourRoundTrip() {
        for (h in 0..23) assertEquals(h, to24h(to12h(h).first, to12h(h).second))
        assertEquals(12 to false, to12h(0))
        assertEquals(12 to true, to12h(12))
        assertEquals(1 to true, to12h(13))
        assertEquals(0, to24h(12, false))
        assertEquals(12, to24h(12, true))
    }

    @Test fun timerRemainingFromEndTime() {
        val running = TimerEntity(label = "Focus", totalMs = 25 * 60_000L, endAt = 1_000_000L, pausedRemainingMs = null)
        assertEquals(60_000L, running.remainingAt(940_000L))
        assertEquals(0L, running.remainingAt(2_000_000L)) // never negative after expiry / process death
        val paused = running.copy(endAt = null, pausedRemainingMs = 90_000L)
        assertEquals(90_000L, paused.remainingAt(5_000_000L)) // paused ignores the clock
    }

    @Test fun durationFormat() {
        assertEquals("25:00", formatDuration(25 * 60_000L))
        assertEquals("00:01", formatDuration(1))
        assertEquals("1:00:00", formatDuration(3_600_000L))
    }
}
