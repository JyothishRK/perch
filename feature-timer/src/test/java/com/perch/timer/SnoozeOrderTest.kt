package com.perch.timer

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SnoozeOrderTest {
    @Test fun recordsBeforeArming() = runTest {
        val calls = mutableListOf<String>()
        val failure = recordThenArm({ calls += "record" }, { calls += "arm" })
        assertEquals(listOf("record", "arm"), calls)
        assertNull(failure)
    }

    @Test fun failedWriteStillArms() = runTest {
        val boom = IllegalStateException("disk full")
        var armed = false
        val failure = recordThenArm({ throw boom }, { armed = true })
        assertEquals(true, armed)
        assertSame(boom, failure)
    }

    @Test fun cancelledCallerStillArms() = runTest {
        val writing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var armed = false
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            recordThenArm({ writing.complete(Unit); release.await() }, { armed = true })
        }
        writing.await()
        job.cancel() // e.g. the ring service is destroyed mid-write
        release.complete(Unit)
        job.join()
        yield()
        assertEquals(true, armed)
    }
}
