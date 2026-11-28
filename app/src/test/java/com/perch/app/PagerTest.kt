package com.perch.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.perch.core.pages.Page
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-23 / T-24 on the real [Pager] and [PageDots] with fake page bodies (no Hilt). */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PagerTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var state: PagerState
    private var longPresses = 0
    private val composed = mutableSetOf<Page>()

    private fun show(pages: List<Page>) = rule.setContent {
        state = rememberPagerState { pages.size }
        Box {
            Pager(state, pages, onLongPress = { longPresses++ }, onOpenReliability = {}) { page ->
                composed += page
                Text(page.name)
            }
            PageDots(state, pages.size, Modifier)
        }
    }

    private fun swipeLeft() {
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitForIdle()
    }

    @Test fun swipingMovesThroughEveryVisiblePage() {
        val pages = Page.entries
        show(pages)
        pages.indices.forEach { i ->
            assertEquals(i, state.currentPage)
            rule.onNodeWithContentDescription("Page ${i + 1} of ${pages.size}").assertExists()
            if (i < pages.lastIndex) swipeLeft()
        }
    }

    @Test fun hiddenPagesAreNotReachable() {
        show(visiblePagesFor(hidden = setOf(Page.TIMER, Page.CLAUDE, Page.PHOTOS)))
        repeat(4) { swipeLeft() } // more swipes than pages
        assertEquals(1, state.currentPage) // Clock, Media
        assertEquals(setOf(Page.CLOCK, Page.MEDIA), composed)
    }

    @Test fun longPressOpensSettings() {
        show(listOf(Page.CLOCK, Page.MEDIA))
        rule.onRoot().performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals(1, longPresses)
    }

    private fun visiblePagesFor(hidden: Set<Page>) = com.perch.core.pages.visiblePages(hidden, claudeEnabled = true)
}
