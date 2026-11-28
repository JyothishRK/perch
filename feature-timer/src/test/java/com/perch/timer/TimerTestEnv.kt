package com.perch.timer

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.perch.core.time.ClockTicker
import org.robolectric.Shadows.shadowOf

/** What AlarmManager holds, read back from Robolectric's shadow: (kind, request code) -> trigger time. */
internal data class Armed(val kind: String, val rc: Int, val at: Long)

/** In-memory Room + a real [AlarmScheduler] on Robolectric; the scheduler reads the real clock, so tests are relative to [now]. */
internal class TimerEnv {
    val app: Application = ApplicationProvider.getApplicationContext()
    val db: TimerDatabase = Room.inMemoryDatabaseBuilder(app, TimerDatabase::class.java).allowMainThreadQueries().build()
    val dao: TimerDao = db.dao()
    val scheduler = AlarmScheduler(app, dao, ClockTicker(app))
    private val am = app.getSystemService(AlarmManager::class.java)
    private val nm = app.getSystemService(NotificationManager::class.java)

    fun now() = System.currentTimeMillis()
    fun elapsed() = SystemClock.elapsedRealtime()

    fun armed(): List<Armed> = shadowOf(am).scheduledAlarms.map {
        val i = shadowOf(it.operation).savedIntent
        Armed(i.getStringExtra(EXTRA_KIND)!!, i.getIntExtra(EXTRA_ID, 0), it.triggerAtMs)
    }

    fun armed(kind: String, rc: Int) = armed().singleOrNull { it.kind == kind && it.rc == rc }

    /** Ids of the posted notifications (a missed alarm is 2000 + its alarm id). */
    fun notificationIds(): Set<Int> = shadowOf(nm).activeNotifications.map { it.id }.toSet()

    fun title(id: Int): String? = shadowOf(nm).activeNotifications.singleOrNull { it.id == id }
        ?.notification?.extras?.getString(android.app.Notification.EXTRA_TITLE)

    fun close() = db.close()
}

internal const val MISSED_BASE = 2000
internal const val MIN = 60_000L
