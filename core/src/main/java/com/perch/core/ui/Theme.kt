package com.perch.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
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
    val Raised = Color(0xFF2C2C2E) // dialogs, menus, chips: one step above Surface
    val Hairline = Color(0xFF38383A)
    val BlueContainer = Color(0xFF1F3552) // tonal blue: selected chips, slider track, pressed fills

    // Night: StandBy-style red monochrome, dim, no blue light.
    val NightRed = Color(0xFFD9443A)
    val NightBackground = Color(0xFF000000)
    val NightSurface = Color(0xFF140605)
    // Against black: about 5.9:1 and 4.6:1, so text stays readable at the dimmed night brightness.
    val NightOnBackground = Color(0xFFE8584C)
    val NightMuted = Color(0xFFCC4A40)
    val NightRaised = Color(0xFF1E0A08)
    val NightHairline = Color(0xFF3A1512)
    val NightContainer = Color(0xFF3A1512)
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

/** Switch colours from the scheme roles: blue track when on, grey thumb when off. */
@Composable
fun perchSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
    uncheckedBorderColor = Color.Transparent,
)

/** Always dark. [night] switches to the dim red StandBy-style palette. */
@Composable
fun PerchTheme(night: Boolean = false, content: @Composable () -> Unit) {
    val colors = if (night) {
        darkColorScheme(
            primary = PerchColors.NightRed, onPrimary = Color.Black,
            primaryContainer = PerchColors.NightContainer, onPrimaryContainer = PerchColors.NightOnBackground,
            secondary = PerchColors.NightRed, onSecondary = Color.Black,
            secondaryContainer = PerchColors.NightContainer, onSecondaryContainer = PerchColors.NightOnBackground,
            tertiary = PerchColors.NightRed, onTertiary = Color.Black,
            tertiaryContainer = PerchColors.NightContainer, onTertiaryContainer = PerchColors.NightOnBackground,
            background = PerchColors.NightBackground, onBackground = PerchColors.NightOnBackground,
            surface = PerchColors.NightSurface, onSurface = PerchColors.NightOnBackground,
            surfaceVariant = PerchColors.NightSurface, onSurfaceVariant = PerchColors.NightMuted,
            surfaceTint = PerchColors.NightRed,
            inverseSurface = PerchColors.NightOnBackground, inverseOnSurface = Color.Black, inversePrimary = PerchColors.NightRed,
            error = PerchColors.NightRed, onError = Color.Black,
            errorContainer = PerchColors.NightContainer, onErrorContainer = PerchColors.NightOnBackground,
            outline = PerchColors.NightMuted, outlineVariant = PerchColors.NightHairline, scrim = Color.Black,
            surfaceBright = PerchColors.NightRaised, surfaceDim = PerchColors.NightBackground,
            surfaceContainerLowest = PerchColors.NightBackground, surfaceContainerLow = PerchColors.NightSurface,
            surfaceContainer = PerchColors.NightSurface, surfaceContainerHigh = PerchColors.NightRaised,
            surfaceContainerHighest = PerchColors.NightRaised,
        )
    } else {
        darkColorScheme(
            primary = PerchColors.Blue, onPrimary = Color.Black,
            primaryContainer = PerchColors.BlueContainer, onPrimaryContainer = PerchColors.OnBackground,
            secondary = PerchColors.Blue, onSecondary = Color.Black,
            secondaryContainer = PerchColors.BlueContainer, onSecondaryContainer = PerchColors.OnBackground,
            tertiary = PerchColors.Orange, onTertiary = Color.Black,
            tertiaryContainer = PerchColors.Raised, onTertiaryContainer = PerchColors.Orange,
            background = PerchColors.Background, onBackground = PerchColors.OnBackground,
            surface = PerchColors.Surface, onSurface = PerchColors.OnBackground,
            surfaceVariant = PerchColors.Surface, onSurfaceVariant = PerchColors.Muted,
            surfaceTint = PerchColors.Blue,
            inverseSurface = PerchColors.OnBackground, inverseOnSurface = Color.Black, inversePrimary = PerchColors.Blue,
            error = PerchColors.Red, onError = Color.Black,
            errorContainer = PerchColors.Raised, onErrorContainer = PerchColors.Red,
            outline = PerchColors.Muted, outlineVariant = PerchColors.Hairline, scrim = Color.Black,
            surfaceBright = PerchColors.Raised, surfaceDim = PerchColors.Background,
            surfaceContainerLowest = PerchColors.Background, surfaceContainerLow = PerchColors.Surface,
            surfaceContainer = PerchColors.Surface, surfaceContainerHigh = PerchColors.Raised,
            surfaceContainerHighest = PerchColors.Raised,
        )
    }
    MaterialTheme(colorScheme = colors, typography = PerchTypography, content = content)
}
