package com.perch.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.perch.core.log.PerchLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZonedDateTime
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AlarmScheduler"
internal const val ACTION_FIRE = "com.perch.timer.FIRE"
internal const val EXTRA_KIND = "kind"
internal const val EXTRA_ID = "id"
internal const val EXTRA_LABEL = "label"
internal const val EXTRA_SOUND = "sound"
internal const val EXTRA_SNOOZE = "snooze"
internal const val KIND_ALARM = "alarm"
internal const val KIND_TIMER = "timer"
internal const val KIND_SNOOZE = "snooze"
private const val TIMER_RC = -1 // alarm ids are positive, so these request codes never collide
private const val SNOOZE_RC = -2
private const val SNOOZE_MS = 5 * 60_000L

/** Room writes + AlarmManager.setAlarmClock() for alarms, the timer and snooze. */
@Singleton
class AlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: TimerDao,
) {
    private val am = context.getSystemService(AlarmManager::class.java)

    suspend fun saveAlarm(alarm: AlarmEntity) {
        val saved = alarm.copy(id = dao.insertAlarm(alarm).toInt())
        if (saved.enabled) schedule(saved) else cancel(alarmPi(saved.id))
    }

    suspend fun deleteAlarm(alarm: AlarmEntity) {
        dao.deleteAlarm(alarm)
        cancel(alarmPi(alarm.id))
    }

    suspend fun startTimer(label: String, totalMs: Long) =
        runTimer(TimerEntity(label = label, totalMs = totalMs, endAt = now() + totalMs, pausedRemainingMs = null))

    suspend fun pauseTimer() {
        val t = dao.timer() ?: return
        val end = t.endAt ?: return
        cancel(timerPi())
        dao.setTimer(t.copy(endAt = null, pausedRemainingMs = remainingMs(end, now())))
    }

    suspend fun resumeTimer() {
        val t = dao.timer()?.takeIf { it.endAt == null } ?: return
        runTimer(t.copy(endAt = now() + t.remainingAt(now()), pausedRemainingMs = null))
    }

    suspend fun resetTimer() {
        cancel(timerPi())
        dao.clearTimer()
    }

    /** After boot, clock or time-zone change. An expired timer is set in the past, so it rings at once. */
    suspend fun rescheduleAll() {
        dao.alarms().filter { it.enabled }.forEach(::schedule)
        dao.timer()?.endAt?.let { set(it, timerPi()) }
    }

    /** Called when an alarm fires: repeating -> schedule next, one-shot -> disable. null = stale, don't ring. */
    suspend fun onAlarmFired(id: Int): AlarmEntity? {
        val a = dao.alarm(id)?.takeIf { it.enabled } ?: return null
        if (a.days == 0) dao.insertAlarm(a.copy(enabled = false)) else schedule(a)
        return a
    }

    /** Called when the timer fires: clears it. null = stale (reset or paused), don't ring. */
    suspend fun onTimerFired(): TimerEntity? {
        val t = dao.timer()?.takeIf { it.endAt != null } ?: return null
        dao.clearTimer()
        return t
    }

    // ponytail: one pending snooze, not persisted, so a reboot during snooze drops it.
    fun snooze(ring: Ring) = set(
        now() + SNOOZE_MS,
        firePi(KIND_SNOOZE, SNOOZE_RC) { putExtra(EXTRA_LABEL, ring.label).putExtra(EXTRA_SOUND, ring.soundUri) },
    )

    private suspend fun runTimer(t: TimerEntity) {
        dao.setTimer(t)
        set(t.endAt!!, timerPi())
    }

    private fun schedule(a: AlarmEntity) = set(a.next(ZonedDateTime.now()).toInstant().toEpochMilli(), alarmPi(a.id))

    private fun alarmPi(id: Int) = firePi(KIND_ALARM, id)
    private fun timerPi() = firePi(KIND_TIMER, TIMER_RC)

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

    private fun now() = System.currentTimeMillis()
}
