package com.perch.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class NextUpTest {
    private val now = ZonedDateTime.of(2026, 11, 27, 6, 0, 0, 0, ZoneId.of("Europe/Berlin"))
    private fun ms(min: Long) = now.plusMinutes(min).toInstant().toEpochMilli()
    private val alarm = AlarmEntity(id = 1, hour = 7, minute = 0, label = "Wake")

    @Test fun nothingSet() = assertNull(nextUp(emptyList(), null, now))

    @Test fun alarmOnly() = assertEquals("Wake", nextUp(listOf(alarm), null, now)?.label)

    @Test fun snoozeBeatsLaterAlarm() {
        val snoozed = alarm.copy(id = 2, enabled = false, snoozeUntil = ms(5))
        val next = nextUp(listOf(alarm, snoozed), null, now)
        assertEquals("Wake (snoozed)", next?.label)
        assertEquals(now.plusMinutes(5), next?.time)
    }

    @Test fun runningTimerCountsPausedDoesNot() {
        val running = TimerEntity(label = "Tea", totalMs = 1, endAt = ms(3), pausedRemainingMs = null)
        assertEquals("Tea", nextUp(listOf(alarm), running, now)?.label)
        val paused = running.copy(endAt = null, pausedRemainingMs = 1)
        assertEquals("Wake", nextUp(listOf(alarm), paused, now)?.label)
    }
}
