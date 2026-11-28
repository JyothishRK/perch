package com.perch.timer

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.perch.core.ui.PerchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** T-22: set the wheels, pick repeat days, Save emits the AlarmEntity; Cancel emits nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w900dp-h480dp") // the desk display is landscape; the seven day chips need the width
class AlarmEditorSaveTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var saved: AlarmEntity? = null
    private var cancelled = false

    private fun open() = rule.setContent {
        PerchTheme { AlarmEditor(null, null, onSave = { saved = it }, onDelete = {}, onCancel = { cancelled = true }, is24h = true) }
    }

    private fun SemanticsNodeInteraction.act(label: String, times: Int) = repeat(times) {
        rule.runOnIdle {
            fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == label }.action()
        }
        rule.waitForIdle()
    }

    @Test fun saveProducesTheEntity() {
        open()
        rule.onNodeWithContentDescription("Hour").act("Increase", 2) // 07 -> 09
        rule.onNodeWithContentDescription("Minute").act("Increase", 5) // 00 -> 05
        rule.onNodeWithContentDescription("Monday").performClick()
        rule.onNodeWithContentDescription("Friday").performClick()
        rule.onNodeWithText("Save").performClick()
        assertEquals(AlarmEntity(hour = 9, minute = 5, days = 0b10001, enabled = true), saved)
    }

    @Test fun repeatPresetSetsTheMask() {
        open()
        rule.onNodeWithText("Weekdays").performClick()
        rule.onNodeWithText("Save").performClick()
        assertEquals(WEEKDAYS, saved?.days)
    }

    @Test fun cancelSavesNothing() {
        open()
        rule.onNodeWithContentDescription("Hour").act("Increase", 1)
        rule.onNodeWithText("Cancel").performClick()
        assertNull(saved)
        assertEquals(true, cancelled)
    }
}
