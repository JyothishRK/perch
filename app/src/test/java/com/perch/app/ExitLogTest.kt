package com.perch.app

import android.app.ApplicationExitInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitLogTest {
    private fun exit(ts: Long, desc: String? = null) = ExitRecord(ts, ApplicationExitInfo.REASON_CRASH, 100, desc)

    @Test fun onlyNewerThanLastSeenOldestFirst() {
        val got = unseenExits(listOf(exit(30), exit(10), exit(20), exit(40)), lastSeen = 20)
        assertEquals(listOf(30L, 40L), got.map { it.timestamp })
    }

    @Test fun firstRunLogsAllAndRepeatLogsNone() {
        val all = listOf(exit(2), exit(1))
        assertEquals(2, unseenExits(all, 0).size)
        assertTrue(unseenExits(all, 2).isEmpty())
    }

    @Test fun lineHasReasonAndTruncatedDescription() {
        val line = exitLine(exit(0, "x".repeat(500)))
        assertTrue(line.startsWith("process exit: crash, importance 100, at 1970-01-01T00:00:00Z, "))
        assertFalse(line.contains("x".repeat(121)))
        assertEquals("process exit: crash, importance 100, at 1970-01-01T00:00:00Z", exitLine(exit(0, " ")))
    }
}
