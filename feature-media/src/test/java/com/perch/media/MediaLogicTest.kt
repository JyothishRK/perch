package com.perch.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaLogicTest {
    @Test fun positionAdvancesWhilePlayingAtSpeed() =
        assertEquals(10_000L + 4_000L, computePosition(10_000, 1_000, 3_000, 2f, true, 100_000))

    @Test fun positionFrozenWhenPaused() =
        assertEquals(10_000L, computePosition(10_000, 1_000, 9_000, 1f, false, 100_000))

    @Test fun positionClampedToDurationAndUnknownIsZero() {
        assertEquals(100_000L, computePosition(99_000, 0, 5_000, 1f, true, 100_000))
        assertEquals(500L, computePosition(-1, 0, 500, 1f, true, 0))
    }

    @Test fun picksPlayingElseFirst() {
        val s = listOf("a", "b", "c")
        assertEquals("b", pickSession(s) { it == "b" })
        assertEquals("a", pickSession(s) { false })
        assertNull(pickSession(emptyList<String>()) { true })
    }

    @Test fun formatsTime() {
        assertEquals("3:05", formatTime(185_000))
        assertEquals("1:01:01", formatTime(3_661_000))
    }
}
