package com.perch.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToneTitleTest {
    @Test fun fileIdsBecomeWords() {
        assertEquals("Ringtone 8", readableToneTitle("ringtone_008"))
        assertEquals("Alarm 2", readableToneTitle("alarm-02.ogg"))
        assertEquals("Alarm 3", readableToneTitle("Alarm03"))
    }

    @Test fun realTitlesAreKept() {
        assertEquals("Cesium", readableToneTitle("Cesium"))
        assertEquals("Morning Glory", readableToneTitle("Morning Glory"))
        assertEquals("Version 1.2 mix", readableToneTitle("Version 1.2 mix"))
    }

    @Test fun blankIsNull() {
        assertNull(readableToneTitle(null))
        assertNull(readableToneTitle("  "))
        assertNull(readableToneTitle("___"))
    }
}
