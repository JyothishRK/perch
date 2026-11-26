package com.perch.core.alarms

import kotlinx.coroutines.flow.Flow
import java.time.ZonedDateTime

data class NextAlarm(val time: ZonedDateTime, val label: String)

/** Next enabled alarm, or null. Implemented and bound by :feature-timer, read by :feature-clock. */
interface AlarmsReader {
    val nextAlarm: Flow<NextAlarm?>
}
