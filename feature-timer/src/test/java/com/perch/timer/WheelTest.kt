package com.perch.timer

import org.junit.Assert.assertEquals
import org.junit.Test

class WheelTest {
    @Test fun wrapIsFloorMod() {
        assertEquals(0, wrap(0, 12))
        assertEquals(11, wrap(-1, 12))
        assertEquals(0, wrap(12, 12))
        assertEquals(5, wrap(-55, 60))
        assertEquals(7, wrap(60 * 500 + 7, 60))
    }
}
