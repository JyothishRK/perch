package com.perch.clock

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenTimeTest {
    @Test fun twelveHour() = assertEquals("10:30 PM", spokenTime("10:30", "pm"))
    @Test fun twentyFourHour() = assertEquals("22:30", spokenTime("22:30", null))
}
