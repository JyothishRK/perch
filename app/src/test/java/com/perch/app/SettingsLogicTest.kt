package com.perch.app

import com.perch.core.settings.TimeFormatPref
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsLogicTest {
    @Test fun clockFormatRowCyclesThroughAllThree() {
        assertEquals(TimeFormatPref.H12, nextTimeFormat(TimeFormatPref.SYSTEM))
        assertEquals(TimeFormatPref.H24, nextTimeFormat(TimeFormatPref.H12))
        assertEquals(TimeFormatPref.SYSTEM, nextTimeFormat(TimeFormatPref.H24))
    }

    @Test fun idleReturnRowCyclesOffFiveFifteenThirty() {
        assertEquals(5, nextIdleReturn(0))
        assertEquals(15, nextIdleReturn(5))
        assertEquals(30, nextIdleReturn(15))
        assertEquals(0, nextIdleReturn(30))
        assertEquals(5, nextIdleReturn(7)) // an unknown stored value restarts the cycle
    }

}
