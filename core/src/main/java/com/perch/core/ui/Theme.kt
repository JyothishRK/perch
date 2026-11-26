package com.perch.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.perch.core.R

object PerchColors {
    // StandBy-style day palette: pure black, soft blue numerals, white text, iOS grey and orange accents.
    val Blue = Color(0xFF7FADF2)
    val Orange = Color(0xFFFF9F0A)
    val Red = Color(0xFFFF453A)
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF1C1C1E)
    val OnBackground = Color(0xFFFFFFFF)
    val Muted = Color(0xFF8E8E93)

    // Night: StandBy-style red monochrome, dim, no blue light.
    val NightRed = Color(0xFFB3261E)
    val NightBackground = Color(0xFF000000)
    val NightSurface = Color(0xFF140605)
    val NightOnBackground = Color(0xFF8A2A24)
    val NightMuted = Color(0xFF5A1D19)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: FontWeight) =
    Font(res, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

/** Oswald (condensed), for numerals (clock, timer, usage figures). */
val NumeralFontFamily = FontFamily(
    listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
        .map { variable(R.font.oswald, it) },
)

/** Inter, for all other text. */
val TextFontFamily = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
        .map { variable(R.font.inter, it) },
)

/** Base numeral style with tabular figures so digits don't jitter. Use `.copy(fontSize = ...)`. */
val NumeralStyle = TextStyle(fontFamily = NumeralFontFamily, fontWeight = FontWeight.Normal, fontFeatureSettings = "tnum")

/** Base text style. Use `.copy(fontSize = ...)`. */
val TextStyleBase = TextStyle(fontFamily = TextFontFamily, fontWeight = FontWeight.Normal)

// Sized for reading from ~1 m: display* = numerals, the rest = Inter.
private val PerchTypography = Typography(
    displayLarge = NumeralStyle.copy(fontSize = 160.sp, lineHeight = 160.sp, fontWeight = FontWeight.Light),
    displayMedium = NumeralStyle.copy(fontSize = 96.sp, lineHeight = 100.sp),
    displaySmall = NumeralStyle.copy(fontSize = 56.sp, lineHeight = 60.sp),
    headlineLarge = TextStyleBase.copy(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Medium),
    headlineMedium = TextStyleBase.copy(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Medium),
    headlineSmall = TextStyleBase.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium),
    titleLarge = TextStyleBase.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyleBase.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyleBase.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyleBase.copy(fontSize = 20.sp, lineHeight = 28.sp),
    bodyMedium = TextStyleBase.copy(fontSize = 18.sp, lineHeight = 24.sp),
    bodySmall = TextStyleBase.copy(fontSize = 16.sp, lineHeight = 22.sp),
    labelLarge = TextStyleBase.copy(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyleBase.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyleBase.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
)

/** Always dark. [night] switches to the dim red StandBy-style palette. */
@Composable
fun PerchTheme(night: Boolean = false, content: @Composable () -> Unit) {
    val colors = if (night) {
        darkColorScheme(
            primary = PerchColors.NightRed, onPrimary = Color.Black,
            secondary = PerchColors.NightRed, onSecondary = Color.Black,
            tertiary = PerchColors.NightRed, onTertiary = Color.Black,
            background = PerchColors.NightBackground, onBackground = PerchColors.NightOnBackground,
            surface = PerchColors.NightSurface, onSurface = PerchColors.NightOnBackground,
            surfaceVariant = PerchColors.NightSurface, onSurfaceVariant = PerchColors.NightMuted,
            outline = PerchColors.NightMuted, error = PerchColors.NightRed,
        )
    } else {
        darkColorScheme(
            primary = PerchColors.Blue, onPrimary = Color.Black,
            secondary = PerchColors.Blue, onSecondary = Color.Black,
            tertiary = PerchColors.Orange, onTertiary = Color.Black,
            background = PerchColors.Background, onBackground = PerchColors.OnBackground,
            surface = PerchColors.Surface, onSurface = PerchColors.OnBackground,
            surfaceVariant = PerchColors.Surface, onSurfaceVariant = PerchColors.Muted,
            outline = PerchColors.Muted, error = PerchColors.Red,
        )
    }
    MaterialTheme(colorScheme = colors, typography = PerchTypography, content = content)
}
