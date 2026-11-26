package com.perch.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.perch.core.log.PerchLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "AlarmReceiver"

/** setAlarmClock() target: alarm, timer or snooze fired. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra(EXTRA_KIND)
        val id = intent.getIntExtra(EXTRA_ID, 0)
        val scheduler = context.timerDeps().scheduler()
        runAsync {
            val ring = when (kind) {
                KIND_ALARM -> scheduler.onAlarmFired(id)?.let { Ring(it.label.ifBlank { "Alarm" }, it.soundUri, it.snooze) }
                KIND_TIMER -> scheduler.onTimerFired()?.let { Ring(it.label, null) }
                KIND_SNOOZE -> Ring(intent.getStringExtra(EXTRA_LABEL) ?: "Alarm", intent.getStringExtra(EXTRA_SOUND))
                else -> null
            }
            if (ring != null) RingService.start(context, ring) else PerchLog.i(TAG, "stale $kind fire ignored")
        }
    }
}

/** Boot (incl. locked boot), clock / time-zone change, app update, exact-alarm permission regained: re-set everything. */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PerchLog.i(TAG, "${intent.action}: rescheduling")
        val scheduler = context.timerDeps().scheduler()
        runAsync { scheduler.rescheduleAll() }
    }
}

private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            block()
        } catch (e: Exception) {
            PerchLog.e(TAG, "receiver failed", e)
        } finally {
            pending.finish()
        }
    }
}
