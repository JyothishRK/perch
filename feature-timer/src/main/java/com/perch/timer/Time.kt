package com.perch.timer

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Next time strictly after [now] that [time] occurs on one of [days] (empty = any day, i.e. one-shot).
 * Built with ZonedDateTime.of, so a time in a DST gap moves forward by the gap and a time in an
 * overlap uses the earlier offset (rings once).
 */
fun nextOccurrence(time: LocalTime, days: Set<DayOfWeek>, now: ZonedDateTime): ZonedDateTime {
    for (i in 0L..7L) {
        val date = now.toLocalDate().plusDays(i)
        if (days.isNotEmpty() && date.dayOfWeek !in days) continue
        val at = ZonedDateTime.of(date, time, now.zone)
        if (at.isAfter(now)) return at
    }
    error("unreachable: some day within 8 matches")
}

/** Timer remaining from its stored end time; never negative. */
fun remainingMs(endAtMs: Long, nowMs: Long): Long = (endAtMs - nowMs).coerceAtLeast(0)

/** Repeat days as a bitmask: bit 0 = Monday ... bit 6 = Sunday. */
fun daysOf(mask: Int): Set<DayOfWeek> = DayOfWeek.entries.filterTo(mutableSetOf()) { mask and bit(it) != 0 }
fun maskOf(days: Set<DayOfWeek>): Int = days.fold(0) { m, d -> m or bit(d) }
private fun bit(d: DayOfWeek) = 1 shl (d.value - 1)
