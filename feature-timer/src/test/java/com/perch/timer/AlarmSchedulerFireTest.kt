package com.perch.timer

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

/** T-02: the fire paths and the cancel-on-edit rules. */
@RunWith(RobolectricTestRunner::class)
class AlarmSchedulerFireTest {
    private lateinit var env: TimerEnv

    @Before fun setUp() { env = TimerEnv() }
    @After fun tearDown() = env.close()

    private fun insert(a: AlarmEntity): Int = runBlocking { env.dao.insertAlarm(a).toInt() }
    private fun reload(id: Int) = runBlocking { env.dao.alarm(id) }
    private fun alarm(nextAt: Long?, days: Int = 0, enabled: Boolean = true, snoozeUntil: Long? = null) =
        AlarmEntity(hour = 7, minute = 30, label = "Wake", days = days, enabled = enabled, nextAt = nextAt, snoozeUntil = snoozeUntil)

    @Test fun oneShotFire_ringsAndDisables() {
        val id = insert(alarm(nextAt = env.now()))
        assertEquals(id, runBlocking { env.scheduler.onAlarmFired(id) }?.id)
        assertFalse(reload(id)!!.enabled)
        assertNull(reload(id)!!.nextAt)
    }

    @Test fun repeatingFire_ringsAndArmsTheNextOccurrence() {
        val id = insert(alarm(nextAt = env.now(), days = 0b1111111))
        assertNotNull(runBlocking { env.scheduler.onAlarmFired(id) })
        val next = reload(id)!!.nextAt!!
        assertTrue(next > env.now())
        assertEquals(next, env.armed(KIND_ALARM, id)!!.at)
    }

    @Test fun secondFireAfterItMovedOn_isDeduped() {
        val tomorrow = env.now() + 24 * 60 * MIN
        val id = insert(alarm(nextAt = tomorrow, days = 0b1111111))
        assertNull(runBlocking { env.scheduler.onAlarmFired(id) })
        assertEquals(tomorrow, reload(id)!!.nextAt) // untouched
        assertNull(env.armed(KIND_ALARM, id))
    }

    @Test fun lateFire_stillRings() {
        val id = insert(alarm(nextAt = env.now() - 5 * MIN, days = 0b1111111))
        assertNotNull(runBlocking { env.scheduler.onAlarmFired(id) })
    }

    @Test fun disabledOrDeletedFire_isStale() {
        val off = insert(alarm(nextAt = null, enabled = false))
        assertNull(runBlocking { env.scheduler.onAlarmFired(off) })
        assertNull(runBlocking { env.scheduler.onAlarmFired(12345) })
    }

    @Test fun snoozeFire_clearsTheSnoozeAndRings() {
        val id = insert(alarm(nextAt = env.now() + 60 * MIN, snoozeUntil = env.now()))
        assertEquals(id, runBlocking { env.scheduler.onSnoozeFired(id) }?.id)
        assertNull(reload(id)!!.snoozeUntil)
    }

    @Test fun snoozeFire_afterDelete_isStale() = assertNull(runBlocking { env.scheduler.onSnoozeFired(777) })

    @Test fun timerFire_clearsARunningTimer() {
        runBlocking { env.dao.setTimer(TimerEntity(label = "t", totalMs = MIN, endAt = env.now(), pausedRemainingMs = null)) }
        assertEquals("t", runBlocking { env.scheduler.onTimerFired() }?.label)
        assertNull(runBlocking { env.dao.timer() })
    }

    @Test fun timerFire_pausedOrResetIsStale() {
        assertNull(runBlocking { env.scheduler.onTimerFired() })
        runBlocking { env.dao.setTimer(TimerEntity(label = "t", totalMs = MIN, endAt = null, pausedRemainingMs = 1_000)) }
        assertNull(runBlocking { env.scheduler.onTimerFired() })
        assertNotNull(runBlocking { env.dao.timer() }) // a paused timer is kept
    }

    @Test fun snooze_recordsAndArms_thenSaveCancelsIt() {
        val id = insert(alarm(nextAt = env.now() + 60 * MIN))
        runBlocking { env.scheduler.snooze(Ring("Wake", null, alarmId = id)) }
        val until = reload(id)!!.snoozeUntil!!
        assertEquals(until, env.armed(KIND_SNOOZE, -2 - id)!!.at)
        runBlocking { env.scheduler.saveAlarm(reload(id)!!) }
        assertNull(env.armed(KIND_SNOOZE, -2 - id))
        assertNull(reload(id)!!.snoozeUntil)
    }

    @Test fun deleteAlarm_cancelsTheAlarmAndItsSnooze() {
        val a = runBlocking { env.scheduler.saveAlarm(alarm(nextAt = null)) }
        runBlocking { env.scheduler.snooze(Ring("Wake", null, alarmId = a.id)) }
        runBlocking { env.scheduler.deleteAlarm(reload(a.id)!!) }
        assertTrue(env.armed().isEmpty())
        assertNull(reload(a.id))
    }

    @Test fun addMinute_skipsWhenATimerIsRunning() {
        runBlocking { env.scheduler.startTimer("first", 10 * MIN) }
        runBlocking { env.scheduler.addMinute("Timer") }
        assertEquals("first", runBlocking { env.dao.timer()!!.label })
    }
}
