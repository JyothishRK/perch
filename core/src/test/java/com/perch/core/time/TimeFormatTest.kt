package com.perch.core.time

import org.junit.Assert.assertEquals
import com.perch.core.settings.TimeFormatPref
import org.junit.Test

import java.time.LocalTime

class TimeFormatTest {
    @Test fun followsTheSetting() {
        val t = LocalTime.of(7, 5)
        val pm = LocalTime.of(19, 5)
        assertEquals("07:05", formatTime(t, is24Hour = true))
        assertEquals("19:05", formatTime(pm, is24Hour = true))
        assertEquals("7:05", formatTime(pm, is24Hour = false))
        assertEquals("12:00", formatTime(LocalTime.NOON, is24Hour = false))
        assertEquals("00:00", formatTime(LocalTime.MIDNIGHT, is24Hour = true))
        assertEquals("h:mm a", timePattern(is24Hour = false, amPm = true))
        assertEquals("HH:mm", timePattern(is24Hour = true, amPm = true))
    }

    @Test fun perchChoiceBeatsThePhone() {
        assertEquals(true, resolveIs24Hour(TimeFormatPref.SYSTEM, system24 = true))
        assertEquals(false, resolveIs24Hour(TimeFormatPref.SYSTEM, system24 = false))
        assertEquals(false, resolveIs24Hour(TimeFormatPref.H12, system24 = true))
        assertEquals(true, resolveIs24Hour(TimeFormatPref.H24, system24 = false))
    }
}
