package com.perch.core.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test fun nightTextIsReadable() {
        assertTrue(contrast(PerchColors.NightOnBackground, PerchColors.NightBackground) >= 4.5f)
        assertTrue(contrast(PerchColors.NightMuted, PerchColors.NightBackground) >= 4.5f)
    }
}
