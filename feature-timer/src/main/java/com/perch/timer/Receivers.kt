package com.perch.timer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import com.perch.core.log.PerchLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "AlarmReceiver"

/** setAlarmClock() target: alarm, timer or snooze fired. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        RingWakeLock.acquire(context) // C5: held until the service is playing (or 60 s), across goAsync's finish()
        val kind = intent.getStringExtra(EXTRA_KIND)
        val id = intent.getIntExtra(EXTRA_ID, 0)
        val scheduler = context.timerDeps().scheduler()
        runAsync {
            scheduler.reportLostRing() // M8: a ring cut off earlier, now that the process is back
            val ring = try {
                when (kind) {
                    KIND_ALARM -> scheduler.onAlarmFired(id)?.toRing()
                    KIND_TIMER -> scheduler.onTimerFired()?.let { Ring(it.label, null, snooze = false, isTimer = true) }
                    KIND_SNOOZE -> when (val alarmId = intent.getIntExtra(EXTRA_ALARM_ID, 0)) {
                        0 -> Ring(intent.getStringExtra(EXTRA_LABEL) ?: "Alarm", intent.getStringExtra(EXTRA_SOUND)) // pre-C4 snooze
                        else -> scheduler.onSnoozeFired(alarmId)?.toRing()
                    }
                    else -> null
                }
            } catch (e: Exception) {
                // Fail loud: if the database can't say whether this fire is stale, ring anyway.
                PerchLog.e(TAG, "couldn't resolve $kind fire, ringing anyway", e)
                Ring(if (kind == KIND_TIMER) "Timer" else "Alarm", null, snooze = false, isTimer = kind == KIND_TIMER)
            }
            if (ring != null) {
                RingService.start(context, ring)
            } else {
                PerchLog.i(TAG, "stale $kind fire ignored")
                RingWakeLock.release()
            }
        }
    }
}

/** Boot (incl. locked boot), clock / time-zone change, app update, exact-alarm permission regained: re-set everything. */
class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        PerchLog.i(TAG, "${intent.action}: rescheduling")
        val scheduler = context.timerDeps().scheduler()
        runAsync {
            scheduler.rescheduleAll(
                afterBoot = intent.action in BOOT_ACTIONS,
                clockChanged = intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED,
            )
        }
    }
}

private val BOOT_ACTIONS = setOf(
    Intent.ACTION_LOCKED_BOOT_COMPLETED,
    Intent.ACTION_BOOT_COMPLETED,
    "android.intent.action.QUICKBOOT_POWERON",
    "com.htc.intent.action.QUICKBOOT_POWERON",
)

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

/** C5: partial wakelock handed from [AlarmReceiver] to [RingService], so the device can't sleep in between. */
internal object RingWakeLock {
    private const val TIMEOUT_MS = 60_000L
    private var lock: PowerManager.WakeLock? = null

    @Synchronized
    fun acquire(context: Context) {
        val l = lock ?: context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "perch:ring").apply { setReferenceCounted(false) }
        l.acquire(TIMEOUT_MS) // re-acquiring restarts the timeout
        lock = l
    }

    @Synchronized
    fun release() {
        lock?.takeIf { it.isHeld }?.release()
    }
}
