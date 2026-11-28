package com.perch.core.time

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import com.perch.core.settings.TimeFormatPref
import java.time.format.DateTimeFormatter

import java.time.temporal.TemporalAccessor

/*
 * The one place that decides how a wall-clock time is written. It follows Settings > Display > Clock format
 * (UX7), which defaults to the phone's 12/24 h
 * setting (owner decision Q1). Outside Compose, read [ClockTicker.is24Hour]; inside, use
 * [rememberIs24Hour] / [rememberTimeFormatter], which recompose when the setting changes.
 */

/** UX7: Perch's 12/24 h choice wins; SYSTEM falls back to the phone's setting. */
fun resolveIs24Hour(pref: TimeFormatPref, system24: Boolean): Boolean = when (pref) {
    TimeFormatPref.SYSTEM -> system24
    TimeFormatPref.H12 -> false
    TimeFormatPref.H24 -> true
}

/** "HH:mm" in 24 h; "h:mm" in 12 h, or "h:mm a" when [amPm] is true. */
fun timePattern(is24Hour: Boolean, amPm: Boolean = false): String = when {
    is24Hour -> "HH:mm"
    amPm -> "h:mm a"
    else -> "h:mm"
}

fun timeFormatter(is24Hour: Boolean, amPm: Boolean = false): DateTimeFormatter =
    DateTimeFormatter.ofPattern(timePattern(is24Hour, amPm))

/** [time] is anything with hour and minute: LocalTime, ZonedDateTime, LocalDateTime. */
fun formatTime(time: TemporalAccessor, is24Hour: Boolean, amPm: Boolean = false): String =
    timeFormatter(is24Hour, amPm).format(time)

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface TimeFormatEntryPoint {
    fun clockTicker(): ClockTicker
}

@Composable
internal fun rememberClockTicker(): ClockTicker {
    val context = LocalContext.current
    return remember {
        EntryPointAccessors.fromApplication(context.applicationContext, TimeFormatEntryPoint::class.java).clockTicker()
    }
}

/** The phone's 12/24 h setting; recomposes when it changes. */
@Composable
fun rememberIs24Hour(): Boolean {
    val is24 by rememberClockTicker().is24Hour.collectAsStateWithLifecycle()
    return is24
}

/** A formatter for hours:minutes that follows the phone's 12/24 h setting and the current locale. */
@Composable
fun rememberTimeFormatter(amPm: Boolean = false): DateTimeFormatter {
    val is24 = rememberIs24Hour()
    val config = LocalConfiguration.current
    return remember(is24, amPm, config) { timeFormatter(is24, amPm) }
}
