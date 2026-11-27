package com.perch.timer

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Intent
import com.perch.core.settings.SettingsRepository
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBroadcastPendingResult
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Stands in for the Hilt application: [timerDeps] resolves the entry point through [GeneratedComponentManager]. */
class FakeHiltApp : Application(), GeneratedComponentManager<Any> {
    override fun generatedComponent(): Any = entryPoint

    companion object {
        lateinit var entryPoint: Any
    }
}

/** T-03: [AlarmReceiver] and [SystemEventsReceiver] against a real scheduler on in-memory Room. */
@RunWith(RobolectricTestRunner::class)
@Config(application = FakeHiltApp::class)
class ReceiversTest {
    private lateinit var env: TimerEnv

    @Before fun setUp() {
        env = TimerEnv()
        useScheduler(env.scheduler)
        // RingWakeLock caches its WakeLock in a static; each Robolectric test has a fresh PowerManager.
        ReflectionHelpers.setField(RingWakeLock::class.java, RingWakeLock, "lock", null)
    }

    @After fun tearDown() = env.close()

    private fun useScheduler(s: AlarmScheduler) {
        FakeHiltApp.entryPoint = object : TimerEntryPoint, GeneratedComponent {
            override fun scheduler() = s
            override fun settings(): SettingsRepository = error("not used")
        }
    }

    /** Runs the receiver with the pending result a system dispatch would give it, then waits for its IO coroutine. */
    private fun deliver(receiver: BroadcastReceiver, intent: Intent, done: () -> Boolean) {
        val pending = ReflectionHelpers.callStaticMethod<BroadcastReceiver.PendingResult>(
            ShadowBroadcastPendingResult::class.java, "create",
            ClassParameter.from(Int::class.javaPrimitiveType, 0), ClassParameter.from(String::class.java, null),
            ClassParameter.from(android.os.Bundle::class.java, null), ClassParameter.from(Boolean::class.javaPrimitiveType, false),
        )
        ReflectionHelpers.callInstanceMethod<Any>(receiver, "setPendingResult", ClassParameter.from(BroadcastReceiver.PendingResult::class.java, pending))
        receiver.onReceive(env.app, intent)
        val deadline = System.currentTimeMillis() + 5_000
        while (!done() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue("receiver did not finish in 5 s", done())
    }

    private fun fire(kind: String, id: Int, extras: Intent.() -> Unit = {}) =
        Intent(env.app, AlarmReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_KIND, kind).putExtra(EXTRA_ID, id).apply(extras)

    private fun wakeLockHeld() = ShadowPowerManager.getLatestWakeLock()?.isHeld == true
    private fun startedRing(): Intent? = shadowOf(env.app).nextStartedService
    private fun insert(a: AlarmEntity): Int = runBlocking { env.dao.insertAlarm(a).toInt() }

    private fun alarm(nextAt: Long?, days: Int = 0, enabled: Boolean = true) =
        AlarmEntity(hour = 7, minute = 30, label = "Wake", days = days, enabled = enabled, nextAt = nextAt)

    @Test fun alarmFire_startsTheRingServiceAndHoldsTheWakeLock() {
        val id = insert(alarm(nextAt = env.now()))
        deliver(AlarmReceiver(), fire(KIND_ALARM, id)) { shadowOf(env.app).peekNextStartedService() != null }
        val i = startedRing()!!
        assertEquals(RingService::class.java.name, i.component!!.className)
        assertEquals("Wake", i.getStringExtra(EXTRA_LABEL))
        assertEquals(id, i.getIntExtra(EXTRA_ALARM_ID, 0))
        assertTrue(wakeLockHeld()) // released later by RingService once it plays
    }

    @Test fun staleFire_releasesTheWakeLockAndDoesNotRing() {
        val id = insert(alarm(nextAt = null, enabled = false))
        deliver(AlarmReceiver(), fire(KIND_ALARM, id)) { ShadowPowerManager.getLatestWakeLock() != null && !wakeLockHeld() }
        assertNull(shadowOf(env.app).peekNextStartedService())
    }

    @Test fun dbThrows_ringsAnyway() {
        val broken = object : TimerDao by env.dao {
            override suspend fun alarm(id: Int): AlarmEntity? = error("db unavailable")
        }
        useScheduler(AlarmScheduler(env.app, broken, com.perch.core.time.ClockTicker(env.app)))
        deliver(AlarmReceiver(), fire(KIND_ALARM, 5)) { shadowOf(env.app).peekNextStartedService() != null }
        assertEquals("Alarm", startedRing()!!.getStringExtra(EXTRA_LABEL))
    }

    @Test fun timerFire_ringsAsATimer() {
        runBlocking { env.dao.setTimer(TimerEntity(label = "Tea", totalMs = MIN, endAt = env.now(), pausedRemainingMs = null)) }
        deliver(AlarmReceiver(), fire(KIND_TIMER, -1)) { shadowOf(env.app).peekNextStartedService() != null }
        val i = startedRing()!!
        assertEquals("Tea", i.getStringExtra(EXTRA_LABEL))
        assertTrue(i.getBooleanExtra(EXTRA_TIMER, false))
    }

    @Test fun legacySnooze_usesTheExtrasInTheIntent() {
        deliver(AlarmReceiver(), fire(KIND_SNOOZE, -2) { putExtra(EXTRA_LABEL, "Old").putExtra(EXTRA_SOUND, "content://s") }) {
            shadowOf(env.app).peekNextStartedService() != null
        }
        val i = startedRing()!!
        assertEquals("Old", i.getStringExtra(EXTRA_LABEL))
        assertEquals("content://s", i.getStringExtra(EXTRA_SOUND))
    }

    @Test fun snoozeFire_withAlarmId_clearsTheSnoozeAndRings() {
        val id = insert(alarm(nextAt = env.now() + 60 * MIN).copy(snoozeUntil = env.now()))
        deliver(AlarmReceiver(), fire(KIND_SNOOZE, -2 - id) { putExtra(EXTRA_ALARM_ID, id) }) { shadowOf(env.app).peekNextStartedService() != null }
        assertNull(runBlocking { env.dao.alarm(id)!!.snoozeUntil })
    }

    @Test fun bootBroadcast_trustsTheWallClockForARunningTimer() {
        val end = env.now() + 5 * MIN
        runBlocking { env.dao.setTimer(TimerEntity(label = "t", totalMs = 5 * MIN, endAt = end, pausedRemainingMs = null, endElapsed = 99_999_999L)) }
        deliver(SystemEventsReceiver(), Intent(Intent.ACTION_BOOT_COMPLETED)) { env.armed(KIND_TIMER, -1) != null }
        assertEquals(end, env.armed(KIND_TIMER, -1)!!.at)
    }

    @Test fun timeChange_ringsAMissedAlarm_butBootReportsIt() {
        val due = env.now() - 30 * MIN
        val a = insert(alarm(nextAt = due))
        deliver(SystemEventsReceiver(), Intent(Intent.ACTION_TIME_CHANGED)) { env.armed(KIND_ALARM, a) != null }
        assertEquals(due, env.armed(KIND_ALARM, a)!!.at)

        val b = insert(alarm(nextAt = due))
        deliver(SystemEventsReceiver(), Intent(Intent.ACTION_BOOT_COMPLETED)) { env.notificationIds().contains(MISSED_BASE + b) }
        assertNull(env.armed(KIND_ALARM, b))
        assertFalse(runBlocking { env.dao.alarm(b)!!.enabled })
        assertNotNull(env.title(MISSED_BASE + b))
    }
}
