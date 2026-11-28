package com.perch.core.log

import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PerchLogSafetyTest {
    /** B1: an unwritable log file (here a directory in its place, like a full disk) must not crash the app. */
    @Test fun unwritableLogFileNeverThrowsOnTheWriterThread() {
        val dir = Files.createTempDirectory("perchlog").toFile()
        java.io.File(dir, "perch.log").mkdir() // reading or appending to it throws
        val crash = AtomicReference<Throwable?>(null)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> crash.set(e) }
        try {
            PerchLog.init(dir, logcat = false)
            repeat(3) { PerchLog.i("Test", "line $it") }
            val done = CountDownLatch(1)
            PerchLog.clear() // queued behind the writes
            Thread { Thread.sleep(300); done.countDown() }.start()
            done.await(2, TimeUnit.SECONDS)
            assertNull(crash.get())
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
            dir.deleteRecursively()
        }
    }
}
