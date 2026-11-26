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
import java.time.format.DateTimeFormatter
import javax.inject.Inject

@HiltViewModel
class ClockViewModel @Inject constructor(ticker: ClockTicker, alarms: AlarmsReader) : ViewModel() {
    val now = ticker.now
    val nextAlarm = alarms.nextAlarm.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** "Alarm 07:30 · in 8 h 12 min" */
fun alarmText(alarm: ZonedDateTime, now: ZonedDateTime): String {
    val mins = Duration.between(now, alarm).toMinutes().coerceAtLeast(0)
    val h = mins / 60
    val m = mins % 60
    val left = if (h > 0) "$h h $m min" else "$m min"
    return "Alarm ${alarm.format(DateTimeFormatter.ofPattern("HH:mm"))} · in $left"
}
