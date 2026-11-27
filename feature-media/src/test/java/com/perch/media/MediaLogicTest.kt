package com.perch.media

import android.media.session.PlaybackState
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

class MediaLogicActiveTest {
    @Test fun bufferingAndSkippingAreActive() {
        listOf(
            PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
        ).forEach { org.junit.Assert.assertTrue(isActiveState(it)) }
        listOf(PlaybackState.STATE_PAUSED, PlaybackState.STATE_STOPPED, PlaybackState.STATE_NONE, null)
            .forEach { org.junit.Assert.assertFalse(isActiveState(it)) }
    }

    @Test fun actionsMask() {
        assertEquals(true, canSkipNext(PlaybackState.ACTION_SKIP_TO_NEXT))
        assertEquals(false, canSkipPrevious(PlaybackState.ACTION_SKIP_TO_NEXT))
        assertEquals(true, shouldPause(true, PlaybackState.ACTION_PAUSE))
        assertEquals(false, shouldPause(true, PlaybackState.ACTION_PLAY))
        assertEquals(false, shouldPause(false, PlaybackState.ACTION_PAUSE))
    }

    @Test fun volumeAndArt() {
        assertEquals(0.5f, volumeFraction(5, 10), 0f)
        assertEquals(0f, volumeFraction(1, 0), 0f)
        assertEquals(8, volumeSteps(0.8f, 10))
        assertEquals(0.5f, artScale(2048, 1000), 0f)
        assertEquals(1f, artScale(500, 500), 0f)
    }
}
