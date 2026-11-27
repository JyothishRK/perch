package com.perch.core.time

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import com.perch.core.log.PerchLog
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Current wall-clock time truncated to the minute. Emits on each minute boundary, immediately on
 * time / time-zone / 12-24 h changes, on screen-on and unlock, and whenever [refresh] is called.
 * Lives for the whole process.
 */
@Singleton
class ClockTicker @Inject constructor(@ApplicationContext private val context: Context) {
    private val _now = MutableStateFlow(currentMinute())
    val now: StateFlow<ZonedDateTime> = _now.asStateFlow()

    private val _is24Hour = MutableStateFlow(DateFormat.is24HourFormat(context))
    /** The phone's 12/24 h setting. Changing it sends ACTION_TIME_CHANGED, so this follows it live. */
    val is24Hour: StateFlow<Boolean> = _is24Hour.asStateFlow()

    init {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            // The minute loop below pauses in deep sleep; these catch the wake-up right away.
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // java.time reads the cached JVM default; drop it so the new zone is picked up now.
                if (i.action == Intent.ACTION_TIMEZONE_CHANGED) TimeZone.setDefault(null)
                refresh()
            }
        }
        // System broadcasts still reach NOT_EXPORTED receivers.
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        // TIME_TICK can lag a few seconds; this loop lands on the boundary itself.
        // TIME_TICK and refresh() keep the clock right even if this loop dies; log instead of crashing.
        val onError = CoroutineExceptionHandler { _, t -> PerchLog.e("ClockTicker", "minute loop failed", t) }
        CoroutineScope(SupervisorJob() + Dispatchers.Default + onError).launch {
            while (true) {
                val now = ZonedDateTime.now()
                val next = now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)
                delay(ChronoUnit.MILLIS.between(now, next) + 5)
                _now.value = currentMinute()
            }
        }
    }

    /** Re-reads the time and the 12/24 h setting. Call on activity start / resume. */
    fun refresh() {
        _now.value = currentMinute()
        _is24Hour.value = DateFormat.is24HourFormat(context)
    }

    private fun currentMinute(): ZonedDateTime = ZonedDateTime.now().truncatedTo(ChronoUnit.MINUTES)
}
