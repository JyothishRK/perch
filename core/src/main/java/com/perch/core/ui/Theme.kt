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
    // Day palette: deep navy base, blue surfaces and progress, yellow highlights, coral for alerts.
    val Yellow = Color(0xFFFFD23F)
    val Blue = Color(0xFF3A86FF)
    val Coral = Color(0xFFFF6B5B)
    val Background = Color(0xFF0A1628)
    val Surface = Color(0xFF15284A)
    val OnBackground = Color(0xFFEEF2FA)
    val Muted = Color(0xFF8FA3C4)

    // Night variant: warmer and dimmer (no bright blue at night), for the night-dimming hours.
    val NightYellow = Color(0xFFB8862A)
    val NightBackground = Color(0xFF000000)
    val NightOnBackground = Color(0xFF8A6A4C)
    val NightMuted = Color(0xFF5A4736)
    val NightCoral = Color(0xFFA8503F)
}

@OptIn(ExperimentalTextApi::class)
private fun variable(res: Int, weight: FontWeight) =
    Font(res, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

/** Space Grotesk, for numerals (clock, timer, usage figures). */
val NumeralFontFamily = FontFamily(
    listOf(FontWeight.Light, FontWeight.Normal, FontWeight.Medium, FontWeight.Bold)
        .map { variable(R.font.space_grotesk, it) },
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

/** Always dark. [night] switches to the warm, dim palette. */
@Composable
fun PerchTheme(night: Boolean = false, content: @Composable () -> Unit) {
    val colors = if (night) {
        darkColorScheme(
            primary = PerchColors.NightYellow, onPrimary = Color.Black,
            secondary = PerchColors.NightYellow, onSecondary = Color.Black,
            tertiary = PerchColors.NightCoral, onTertiary = Color.Black,
            background = PerchColors.NightBackground, onBackground = PerchColors.NightOnBackground,
            surface = PerchColors.NightBackground, onSurface = PerchColors.NightOnBackground,
            surfaceVariant = PerchColors.NightBackground, onSurfaceVariant = PerchColors.NightMuted,
            outline = PerchColors.NightMuted, error = PerchColors.NightCoral,
        )
    } else {
        darkColorScheme(
            primary = PerchColors.Yellow, onPrimary = Color.Black,
            secondary = PerchColors.Blue, onSecondary = Color.White,
            tertiary = PerchColors.Coral, onTertiary = Color.Black,
            background = PerchColors.Background, onBackground = PerchColors.OnBackground,
            surface = PerchColors.Surface, onSurface = PerchColors.OnBackground,
            surfaceVariant = PerchColors.Surface, onSurfaceVariant = PerchColors.Muted,
            outline = PerchColors.Muted, error = PerchColors.Coral,
        )
    }
    MaterialTheme(colorScheme = colors, typography = PerchTypography, content = content)
}
