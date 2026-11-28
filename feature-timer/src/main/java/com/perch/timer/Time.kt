package com.perch.timer

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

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

/** Repeat presets as masks (bit 0 = Monday). */
const val WEEKDAYS = 0b0011111
const val WEEKENDS = 0b1100000
const val EVERY_DAY = 0b1111111

/** "Once" for no repeat, preset names, otherwise short day names: "Mon Wed Fri". */
fun daysText(mask: Int, locale: Locale): String = when (mask) {
    0 -> "Once"
    EVERY_DAY -> "Every day"
    WEEKDAYS -> "Weekdays"
    WEEKENDS -> "Weekends"
    else -> daysOf(mask).sorted().joinToString(" ") { it.getDisplayName(TextStyle.SHORT, locale) }
}

/** 24h hour (0..23) to 12h display hour (1..12) and whether it is PM. */
fun to12h(h24: Int): Pair<Int, Boolean> = (if (h24 % 12 == 0) 12 else h24 % 12) to (h24 >= 12)

/** Inverse of [to12h]: 12h display hour (1..12) plus AM/PM to 24h hour (0..23). */
fun to24h(h12: Int, pm: Boolean): Int = h12 % 12 + if (pm) 12 else 0

/** How late an alarm or snooze is found when re-arming after boot, a clock change or an app update (C3). */
enum class Lateness { ON_TIME, RING_NOW, MISSED }

/** Up to this late, ring at once (e.g. the phone rebooted over the alarm time); later counts as missed. */
const val MISSED_GRACE_MS = 10 * 60_000L

fun lateness(atMs: Long?, nowMs: Long, graceMs: Long = MISSED_GRACE_MS): Lateness = when {
    atMs == null || atMs > nowMs -> Lateness.ON_TIME
    nowMs - atMs <= graceMs -> Lateness.RING_NOW
    else -> Lateness.MISSED
}

/**
 * C13: where a running timer should end after re-arming. Within one boot the elapsed-time end is the
 * truth (a wall-clock change must not stretch or cut the timer); after a reboot only the wall clock is left.
 */
fun timerEndAfterReschedule(
    endAtMs: Long,
    endElapsed: Long?,
    nowMs: Long,
    elapsedNow: Long,
    afterBoot: Boolean,
    totalMs: Long = Long.MAX_VALUE,
): Long {
    val left = endElapsed?.let { it - elapsedNow }
    // More left than the whole timer means endElapsed is from an earlier boot whose broadcast never arrived
    // (force-stopped, or an OEM blocking auto-launch): only the wall clock is left then.
    return if (afterBoot || left == null || left > totalMs) endAtMs else nowMs + left.coerceAtLeast(0)
}

/** Slack for [isAlreadyHandledFire]: AlarmManager delivers on time or late, never this early. */
const val FIRE_SLACK_MS = 60_000L

/**
 * M8: a fire for an alarm whose [nextAt] is already well in the future was handled before (it moved on to
 * the next day). This happens when LOCKED_BOOT_COMPLETED and BOOT_COMPLETED both re-arm a just-due repeating
 * alarm in the past. A null [nextAt] (rows from before C3) is not known to be handled, so it rings.
 */
fun isAlreadyHandledFire(nextAt: Long?, nowMs: Long, slackMs: Long = FIRE_SLACK_MS): Boolean =
    nextAt != null && nextAt > nowMs + slackMs

/** Ms until the next whole wall-clock minute (time-zone offsets are whole minutes). Never 0, so a loop can't spin. */
fun msToNextMinute(nowMs: Long): Long = 60_000 - Math.floorMod(nowMs, 60_000L)
