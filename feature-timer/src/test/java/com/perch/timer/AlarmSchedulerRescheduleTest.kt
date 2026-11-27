package com.perch.timer

import androidx.core.content.edit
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

/** T-01: what [AlarmScheduler.rescheduleAll] writes to Room and arms in AlarmManager. */
@RunWith(RobolectricTestRunner::class)
class AlarmSchedulerRescheduleTest {
    private lateinit var env: TimerEnv

    @Before fun setUp() { env = TimerEnv() }
    @After fun tearDown() = env.close()

    private fun alarm(nextAt: Long?, days: Int = 0, enabled: Boolean = true, snoozeUntil: Long? = null) =
        AlarmEntity(hour = 7, minute = 30, label = "Wake", days = days, enabled = enabled, nextAt = nextAt, snoozeUntil = snoozeUntil)

    private fun insert(a: AlarmEntity): Int = runBlocking { env.dao.insertAlarm(a).toInt() }
    private fun reload(id: Int) = runBlocking { env.dao.alarm(id)!! }

    @Test fun futureAlarm_isRecomputedAndArmed() {
        val id = insert(alarm(nextAt = env.now() + 60 * MIN))
        runBlocking { env.scheduler.rescheduleAll() }
        val a = reload(id)
        val armed = env.armed(KIND_ALARM, id)
        assertNotNull(armed)
        assertEquals(a.nextAt, armed!!.at)
        assertTrue(armed.at > env.now()) // recomputed to the next 07:30, not the stale nextAt
        assertTrue(a.enabled)
    }

    @Test fun slightlyLateAlarm_ringsNowByArmingThePast() {
        val due = env.now() - 2 * MIN
        val id = insert(alarm(nextAt = due))
        runBlocking { env.scheduler.rescheduleAll() }
        assertEquals(due, env.armed(KIND_ALARM, id)!!.at)
        assertEquals(due, reload(id).nextAt)
        assertFalse(env.notificationIds().contains(MISSED_BASE + id))
    }

    @Test fun missedOneShot_isDisabledAndReported() {
        val id = insert(alarm(nextAt = env.now() - 30 * MIN))
        runBlocking { env.scheduler.rescheduleAll() }
        val a = reload(id)
        assertFalse(a.enabled)
        assertNull(a.nextAt)
        assertNull(env.armed(KIND_ALARM, id))
        assertTrue(env.title(MISSED_BASE + id)!!.startsWith("Missed alarm: Wake"))
    }

    @Test fun missedRepeating_isReportedAndArmsTheNextOccurrence() {
        val id = insert(alarm(nextAt = env.now() - 30 * MIN, days = 0b0111111))
        runBlocking { env.scheduler.rescheduleAll() }
        val a = reload(id)
        assertTrue(a.enabled)
        assertTrue(a.nextAt!! > env.now())
        assertEquals(a.nextAt, env.armed(KIND_ALARM, id)!!.at)
        assertTrue(env.notificationIds().contains(MISSED_BASE + id))
    }

    @Test fun clockChange_ringsAMissedAlarmInsteadOfReportingIt() {
        val due = env.now() - 30 * MIN
        val id = insert(alarm(nextAt = due))
        runBlocking { env.scheduler.rescheduleAll(clockChanged = true) }
        assertEquals(due, env.armed(KIND_ALARM, id)!!.at)
        assertTrue(reload(id).enabled)
        assertFalse(env.notificationIds().contains(MISSED_BASE + id))
    }

    @Test fun pendingSnooze_isRearmed() {
        val until = env.now() + 4 * MIN
        val id = insert(alarm(nextAt = env.now() + 60 * MIN, snoozeUntil = until))
        runBlocking { env.scheduler.rescheduleAll() }
        assertEquals(until, env.armed(KIND_SNOOZE, -2 - id)!!.at)
        assertEquals(until, reload(id).snoozeUntil)
    }

    @Test fun disabledAlarm_snoozeIsStillRearmedButTheAlarmIsNot() {
        val until = env.now() + 4 * MIN
        val id = insert(alarm(nextAt = null, enabled = false, snoozeUntil = until))
        runBlocking { env.scheduler.rescheduleAll() }
        assertEquals(until, env.armed(KIND_SNOOZE, -2 - id)!!.at)
        assertNull(env.armed(KIND_ALARM, id))
    }

    @Test fun missedSnooze_isClearedAndReported() {
        val id = insert(alarm(nextAt = env.now() + 60 * MIN, snoozeUntil = env.now() - 30 * MIN))
        runBlocking { env.scheduler.rescheduleAll() }
        assertNull(reload(id).snoozeUntil)
        assertNull(env.armed(KIND_SNOOZE, -2 - id))
        assertTrue(env.notificationIds().contains(MISSED_BASE + id))
    }

    @Test fun timerAfterBoot_trustsTheWallClock() {
        val end = env.now() + 5 * MIN
        runBlocking { env.dao.setTimer(TimerEntity(label = "t", totalMs = 5 * MIN, endAt = end, pausedRemainingMs = null, endElapsed = 99_999_999L)) }
        runBlocking { env.scheduler.rescheduleAll(afterBoot = true) }
        assertEquals(end, env.armed(KIND_TIMER, -1)!!.at)
        assertEquals(end, runBlocking { env.dao.timer()!!.endAt })
    }

    @Test fun timerAfterClockJump_keepsTheElapsedDuration() {
        // 5 min left by elapsed time; the wall clock jumped an hour, so endAt is stale.
        val staleEnd = env.now() - 55 * MIN
        runBlocking { env.dao.setTimer(TimerEntity(label = "t", totalMs = 5 * MIN, endAt = staleEnd, pausedRemainingMs = null, endElapsed = env.elapsed() + 5 * MIN)) }
        runBlocking { env.scheduler.rescheduleAll(clockChanged = true) }
        val at = env.armed(KIND_TIMER, -1)!!.at
        assertTrue("armed $at vs now ${env.now()}", at - env.now() in 5 * MIN - 5_000..5 * MIN + 5_000)
    }

    @Test fun savedActiveRing_isReportedAsMissedOnceAndForgotten() {
        val prefs = env.app.createDeviceProtectedStorageContext().getSharedPreferences("active_ring", android.content.Context.MODE_PRIVATE)
        prefs.edit { putString("ring", SavedRing("Gym", 7, env.now() - MIN).encode()) }
        runBlocking { env.scheduler.rescheduleAll() }
        assertTrue(env.title(MISSED_BASE + 7)!!.startsWith("Missed alarm: Gym"))
        assertNull(prefs.getString("ring", null))
        // Second pass: the saved ring is gone, so nothing new is posted for it.
        val before = env.notificationIds()
        runBlocking { env.scheduler.rescheduleAll() }
        assertEquals(before, env.notificationIds())
    }
}
