package com.perch.core.pages

import com.perch.core.pages.Page.CLAUDE
import com.perch.core.pages.Page.CLOCK
import com.perch.core.pages.Page.MEDIA
import com.perch.core.pages.Page.PHOTOS
import com.perch.core.pages.Page.TIMER
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagesTest {
    @Test fun allPagesInOrderWhenNothingHidden() {
        assertEquals(listOf(CLOCK, TIMER, MEDIA, CLAUDE, PHOTOS), visiblePages(emptySet(), claudeEnabled = true))
    }

    @Test fun claudeUsageOffLeavesThePager() {
        assertEquals(listOf(CLOCK, TIMER, MEDIA, PHOTOS), visiblePages(emptySet(), claudeEnabled = false))
    }

    @Test fun hiddenPagesLeaveTheClockCannot() {
        assertEquals(listOf(CLOCK, PHOTOS), visiblePages(setOf(CLOCK, TIMER, MEDIA), claudeEnabled = false))
        assertEquals(listOf(CLOCK), visiblePages(Page.entries.toSet(), claudeEnabled = true))
    }

    @Test fun savedPageFallsBackToTheClock() {
        val pages = listOf(CLOCK, MEDIA, PHOTOS)
        assertEquals(2, initialPageIndex(PHOTOS, pages))
        assertEquals(0, initialPageIndex(TIMER, pages)) // hidden since it was saved
        assertEquals(0, initialPageIndex(null, pages))
    }

    @Test fun savedPageReadsTheNameThenTheOldIndex() {
        assertEquals(PHOTOS, savedPage("PHOTOS", 1))
        assertEquals(TIMER, savedPage(null, 1))
        assertEquals(CLOCK, savedPage("GONE", 9))
        assertEquals(CLOCK, savedPage(null, null))
    }

    @Test fun idleReturnOnlyAwayFromTheClockAndWhenOn() {

        assertNull(idleReturnDelayMs(0, PHOTOS))
        assertNull(idleReturnDelayMs(15, CLOCK))
        assertEquals(5 * 60_000L, idleReturnDelayMs(5, MEDIA))
        assertEquals(30 * 60_000L, idleReturnDelayMs(30, TIMER))
    }
}
