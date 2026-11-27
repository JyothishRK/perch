package com.perch.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedRingTest {
    private val wake = SavedRing("Wake, gym", alarmId = 3, startedAt = 1_700_000_000_000L)

    @Test fun roundTripKeepsCommasInTheLabel() = assertEquals(wake, SavedRing.decode(wake.encode()))

    @Test fun garbageDecodesToNull() {
        assertNull(SavedRing.decode(null))
        assertNull(SavedRing.decode(""))
        assertNull(SavedRing.decode("x,1,Wake"))
        assertNull(SavedRing.decode("1,Wake"))
    }

    @Test fun mergedRingSavesAllLabelsAndTheAlarmId() {
        val saved = Ring("Tea", null, snooze = false, isTimer = true).mergedWith(Ring("Wake", null, alarmId = 7)).toSaved(5L)
        assertEquals(SavedRing("Wake · Tea", 7, 5L), saved)
    }

    @Test fun timerAloneSavesIdZero() = assertEquals(0, Ring("Tea", null, isTimer = true).toSaved(0).alarmId)

    @Test fun savedRingWithNothingRingingIsLost() = assertEquals(wake, lostRing(wake, ringingNow = false))

    @Test fun savedRingStillGoingIsNotLost() = assertNull(lostRing(wake, ringingNow = true))

    @Test fun nothingSavedIsNothingLost() = assertNull(lostRing(null, ringingNow = false))
}
