package com.perch.clock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.perch.core.alarms.AlarmsReader
import com.perch.core.time.ClockTicker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import java.time.Duration
import java.time.ZonedDateTime
import javax.inject.Inject

@HiltViewModel
class ClockViewModel @Inject constructor(ticker: ClockTicker, alarms: AlarmsReader) : ViewModel() {
    val now = ticker.now
    val nextAlarm = alarms.nextAlarm.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Time until an alarm, split for display. Days only appear from 24 h up. */
data class TimeLeft(val days: Long, val hours: Long, val minutes: Long)

fun timeLeft(alarm: ZonedDateTime, now: ZonedDateTime): TimeLeft {
    val mins = Duration.between(now, alarm).toMinutes().coerceAtLeast(0)
    return TimeLeft(mins / 1440, mins / 60 % 24, mins % 60)
}
