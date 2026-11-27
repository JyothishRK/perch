package com.perch.timer

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.perch.core.log.PerchLog
import com.perch.core.time.ClockTicker
import com.perch.core.time.formatTime
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AlarmScheduler"

/**
 * M8: runs [record] and then [arm], even if [record] fails or the caller is cancelled meanwhile, since an
 * unarmed snooze would never ring. Returns the [record] failure, or null.
 */
internal suspend fun recordThenArm(record: suspend () -> Unit, arm: () -> Unit): Throwable? = withContext(NonCancellable) {
    val failure = runCatching { record() }.exceptionOrNull()
    arm()
    failure
}
internal const val ACTION_FIRE = "com.perch.timer.FIRE"
internal const val EXTRA_KIND = "kind"
internal const val EXTRA_ID = "id"
internal const val EXTRA_ALARM_ID = "alarm_id"
internal const val EXTRA_LABEL = "label"
internal const val EXTRA_SOUND = "sound"
internal const val EXTRA_SNOOZE = "snooze"
internal const val EXTRA_TIMER = "timer"
internal const val KIND_ALARM = "alarm"
internal const val KIND_TIMER = "timer"
internal const val KIND_SNOOZE = "snooze"
private const val TIMER_RC = -1 // alarm ids are positive, so these request codes never collide
private const val LEGACY_SNOOZE_RC = -2 // snooze without an alarm id (builds before C4)
private fun snoozeRc(alarmId: Int) = -2 - alarmId // -3, -4, ...
private const val SNOOZE_MS = 5 * 60_000L
private const val CHANNEL_MISSED = "missed_alarms"
private const val MISSED_ID_BASE = 2000

internal fun AlarmEntity.toRing() = Ring(label.ifBlank { "Alarm" }, soundUri, snooze, alarmId = id)

/** Room writes + AlarmManager.setAlarmClock() for alarms, the timer and snoozes. */
@Singleton
class AlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: TimerDao,
    private val ticker: ClockTicker,
) {
    private val am = context.getSystemService(AlarmManager::class.java)

    /** For writes that must outlive the caller: the ring service stops right after Snooze / +1 min. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Serialises re-arming and fires (LOCKED_BOOT and BOOT arrive close together). */
    private val lock = Mutex()

    /** Saving (an edit or a toggle) also cancels a pending snooze of that alarm (C4). */
    suspend fun saveAlarm(alarm: AlarmEntity): AlarmEntity {
        if (alarm.id != 0) cancel(snoozePi(alarm.id))
        val at = if (alarm.enabled) alarm.next(ZonedDateTime.now()).toInstant().toEpochMilli() else null
        val toSave = alarm.copy(nextAt = at, snoozeUntil = null)
        val saved = toSave.copy(id = dao.insertAlarm(toSave).toInt())
        if (at != null) set(at, alarmPi(saved.id)) else cancel(alarmPi(saved.id))
        return saved
    }

    suspend fun deleteAlarm(alarm: AlarmEntity) {
        dao.deleteAlarm(alarm)
        cancel(alarmPi(alarm.id))
        cancel(snoozePi(alarm.id))
    }

    suspend fun startTimer(label: String, totalMs: Long) = runTimer(
        TimerEntity(label = label, totalMs = totalMs, endAt = now() + totalMs, pausedRemainingMs = null, endElapsed = elapsed() + totalMs),
    )

    suspend fun pauseTimer() {
        val t = dao.timer() ?: return
        val end = t.endAt ?: return
        cancel(timerPi())
        dao.setTimer(t.copy(endAt = null, endElapsed = null, pausedRemainingMs = remainingMs(end, now())))
    }

    suspend fun resumeTimer() {
        val t = dao.timer()?.takeIf { it.endAt == null } ?: return
        val left = t.remainingAt(now())
        runTimer(t.copy(endAt = now() + left, endElapsed = elapsed() + left, pausedRemainingMs = null))
    }

    suspend fun resetTimer() {
        cancel(timerPi())
        dao.clearTimer()
    }

    /**
     * After boot, a clock or time-zone change, an app update or the exact-alarm permission coming back.
     * An alarm or snooze up to [MISSED_GRACE_MS] late rings at once; later than that is reported as missed
     * (C3: a one-shot is turned off instead of silently moving to tomorrow). An expired timer rings at once.
     */
    suspend fun rescheduleAll(afterBoot: Boolean = false, clockChanged: Boolean = false) = lock.withLock {
        reportLostRing()
        val now = now()
        // A clock change clears nothing: AlarmManager still delivers alarms that are now in the past, so ring them.
        fun late(at: Long?) = lateness(at, now).let { if (clockChanged && it == Lateness.MISSED) Lateness.RING_NOW else it }
        for (a in dao.alarms()) {
            a.snoozeUntil?.let { s ->
                if (late(s) == Lateness.MISSED) {
                    dao.setSnoozeUntil(a.id, null)
                    notifyMissed(a.id, a.label, s)
                } else {
                    set(s, snoozePi(a.id))
                }
            }
            if (!a.enabled) continue
            when (late(a.nextAt)) {
                Lateness.ON_TIME -> schedule(a) // recomputed, so a time-zone change moves it to the new local time
                Lateness.RING_NOW -> set(a.nextAt!!, alarmPi(a.id)) // in the past: fires immediately
                Lateness.MISSED -> {
                    notifyMissed(a.id, a.label, a.nextAt!!)
                    if (a.days == 0) {
                        dao.disableAlarm(a.id)
                        cancel(alarmPi(a.id))
                    } else {
                        schedule(a)
                    }
                }
            }
        }
        val t = dao.timer()
        val end = t?.endAt
        if (t != null && end != null) {
            val newEnd = timerEndAfterReschedule(end, t.endElapsed, now, elapsed(), afterBoot, t.totalMs)
            dao.setTimer(t.copy(endAt = newEnd, endElapsed = elapsed() + (newEnd - now).coerceAtLeast(0)))
            set(newEnd, timerPi())
        }
    }

    /** M8: a ring cut off by process death (OEM killer, low memory, reboot) is reported instead of lost silently. */
    fun reportLostRing() {
        val lost = runCatching { RingService.takeLostRing(context) }.onFailure { PerchLog.e(TAG, "reading the saved ring failed", it) }.getOrNull()
        lost?.let { notifyMissed(it.alarmId, it.label, it.startedAt, "It stopped ringing because Perch was stopped.") }
    }

    /** Called when an alarm fires: repeating -> schedule next, one-shot -> disable. null = stale, don't ring. */
    suspend fun onAlarmFired(id: Int): AlarmEntity? = lock.withLock {
        val a = dao.alarm(id)?.takeIf { it.enabled } ?: return@withLock null
        if (isAlreadyHandledFire(a.nextAt, now())) {
            PerchLog.i(TAG, "alarm $id fired again after it moved on to ${Instant.ofEpochMilli(a.nextAt!!)}; not ringing twice")
            return@withLock null
        }
        if (a.days == 0) dao.disableAlarm(id) else schedule(a)
        a
    }

    /** Called when a snooze fires. null = cancelled or the alarm was deleted, don't ring. */
    suspend fun onSnoozeFired(alarmId: Int): AlarmEntity? {
        // Not gated on snoozeUntil: that write can be lost if the process dies right after Snooze, and
        // cancel, edit and delete already cancel this PendingIntent.
        val a = dao.alarm(alarmId) ?: return null
        dao.setSnoozeUntil(alarmId, null)
        return a
    }

    /** Called when the timer fires: clears it. null = stale (reset or paused), don't ring. */
    suspend fun onTimerFired(): TimerEntity? {
        val t = dao.timer()?.takeIf { it.endAt != null } ?: return null
        dao.clearTimer()
        return t
    }

    /**
     * M8: records the snooze (so it shows and survives a reboot), then arms it. The ring service stays up
     * until this returns, so the write isn't lost with the process; a failed write still arms the snooze.
     */
    suspend fun snooze(ring: Ring) {
        val at = now() + SNOOZE_MS
        val id = ring.alarmId
        if (id == null) {
            set(at, firePi(KIND_SNOOZE, LEGACY_SNOOZE_RC) { putExtra(EXTRA_LABEL, ring.label).putExtra(EXTRA_SOUND, ring.soundUri) })
            return
        }
        recordThenArm({ dao.setSnoozeUntil(id, at) }, { set(at, snoozePi(id)) })
            ?.let { PerchLog.e(TAG, "couldn't record the snooze of alarm $id; armed anyway", it) }
    }

    /** C11: "+1 min" on a finished timer. Leaves a timer the user started meanwhile alone. */
    fun addMinute(label: String) {
        appScope.launch { if (dao.timer() == null) startTimer(label, 60_000) }
    }

    suspend fun cancelSnooze(alarmId: Int) {
        cancel(snoozePi(alarmId))
        dao.setSnoozeUntil(alarmId, null)
    }

    private suspend fun runTimer(t: TimerEntity) {
        dao.setTimer(t)
        set(t.endAt!!, timerPi())
    }

    private suspend fun schedule(a: AlarmEntity) {
        val at = a.next(ZonedDateTime.now()).toInstant().toEpochMilli()
        dao.setNextAt(a.id, at)
        set(at, alarmPi(a.id))
    }

    private fun alarmPi(id: Int) = firePi(KIND_ALARM, id)
    private fun timerPi() = firePi(KIND_TIMER, TIMER_RC)
    private fun snoozePi(alarmId: Int) = firePi(KIND_SNOOZE, snoozeRc(alarmId)) { putExtra(EXTRA_ALARM_ID, alarmId) }

    private fun firePi(kind: String, requestCode: Int, extras: Intent.() -> Unit = {}): PendingIntent {
        val i = Intent(context, AlarmReceiver::class.java).setAction(ACTION_FIRE)
            .putExtra(EXTRA_KIND, kind).putExtra(EXTRA_ID, requestCode).apply(extras)
        return PendingIntent.getBroadcast(context, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun set(atMs: Long, operation: PendingIntent) {
        val show = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(atMs, show), operation)
            PerchLog.i(TAG, "alarm clock set for ${Instant.ofEpochMilli(atMs)}")
        } catch (e: SecurityException) {
            PerchLog.e(TAG, "exact alarm not allowed", e) // page banner shows this case
        }
    }

    private fun cancel(pi: PendingIntent) {
        am.cancel(pi)
        pi.cancel()
    }

    /** C3: the alarm could not ring (phone off, or Perch stopped by the system); say so instead of staying silent. */
    @SuppressLint("MissingPermission") // checked by areNotificationsEnabled; a failure is logged
    private fun notifyMissed(
        id: Int,
        label: String,
        atMs: Long,
        why: String = "It couldn't ring because the phone was off or Perch was stopped.",
    ) {
        PerchLog.w(TAG, "alarm $id missed (was due ${Instant.ofEpochMilli(atMs)})")
        try {
            val nm = NotificationManagerCompat.from(context)
            if (!nm.areNotificationsEnabled()) return
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_MISSED, "Missed alarms", NotificationManager.IMPORTANCE_HIGH),
            )
            val time = formatTime(Instant.ofEpochMilli(atMs).atZone(ZoneId.systemDefault()), ticker.is24Hour.value, amPm = true)
            val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?.let { PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE) }
            val n = NotificationCompat.Builder(context, CHANNEL_MISSED)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setColor(com.perch.core.ui.PerchColors.Blue.toArgb())
                .setContentTitle("Missed alarm: ${label.ifBlank { "Alarm" }} at $time")
                .setContentText(why)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            nm.notify(MISSED_ID_BASE + id, n) // a timer's saved ring has id 0
        } catch (e: Exception) {
            PerchLog.e(TAG, "missed-alarm notification failed", e)
        }
    }

    private fun now() = System.currentTimeMillis()
    private fun elapsed() = SystemClock.elapsedRealtime()
}
