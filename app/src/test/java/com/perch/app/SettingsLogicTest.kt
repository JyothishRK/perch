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
}
