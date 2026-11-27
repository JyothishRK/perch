package com.perch.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class MinuteTickTest {
    @Test fun onTheMinuteWaitsAFullMinute() = assertEquals(60_000L, msToNextMinute(1_700_000_040_000L))

    @Test fun midMinuteWaitsForTheRest() = assertEquals(59_999L, msToNextMinute(1_700_000_040_001L))
}
