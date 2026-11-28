package com.perch.timer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.perch.core.ui.PerchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** T-21: the ringing UI with fake callbacks (no service). */
@RunWith(RobolectricTestRunner::class)
class RingingScreenTest {
    @get:Rule val rule = createComposeRule()
    private val calls = mutableListOf<String>()

    private fun show(ring: Ring?) = rule.setContent {
        PerchTheme { RingingScreen(ring, "07:00", { calls += "snooze" }, { calls += "plus" }, { calls += "stop" }) }
    }

    @Test fun stopAndSnoozeAreClickableAndInvokeCallbacks() {
        show(Ring("Wake", null, alarmId = 1))
        rule.onNodeWithText("Wake").assertIsDisplayed()
        rule.onNodeWithText("Stop").assertIsDisplayed().assertIsEnabled().performClick()
        rule.onNodeWithText("Snooze 5").assertIsDisplayed().assertIsEnabled().performClick()
        assertEquals(listOf("stop", "snooze"), calls)
    }

    @Test fun timerOffersPlusMinuteNotSnooze() {
        show(Ring("Tea", null, snooze = false, isTimer = true))
        rule.onNodeWithText("Snooze 5").assertDoesNotExist()
        rule.onNodeWithText("+1 min").assertIsDisplayed().performClick()
        assertEquals(listOf("plus"), calls)
    }

    @Test fun alarmWithSnoozeOffHidesSnooze() {
        show(Ring("Wake", null, snooze = false, alarmId = 1))
        rule.onNodeWithText("Snooze 5").assertDoesNotExist()
        rule.onNodeWithText("Stop").assertIsDisplayed()
    }
}
