package com.perch.photos

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UndoWindowTest {
    @Test fun commitsOnlyAfterTheWindow() = runTest {
        val done = mutableListOf<String>()
        val w = UndoWindow<String>(backgroundScope, 8_000) { done += it }
        w.offer("a")
        advanceTimeBy(7_999); runCurrent()
        assertEquals(emptyList<String>(), done)
        assertEquals("a", w.pending.value)
        advanceTimeBy(2); runCurrent()
        assertEquals(listOf("a"), done)
        assertNull(w.pending.value)
    }

    @Test fun undoNeverCommits() = runTest {
        val done = mutableListOf<String>()
        val w = UndoWindow<String>(backgroundScope, 8_000) { done += it }
        w.offer("a")
        assertEquals("a", w.undo())
        advanceTimeBy(20_000); runCurrent()
        assertEquals(emptyList<String>(), done)
    }

    @Test fun aSecondOfferCommitsTheFirstAtOnce() = runTest {
        val done = mutableListOf<String>()
        val w = UndoWindow<String>(backgroundScope, 8_000) { done += it }
        w.offer("a")
        w.offer("b")
        assertEquals(listOf("a"), done)
        w.flush()
        assertEquals(listOf("a", "b"), done)
    }
}
