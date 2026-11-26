package com.perch.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PhotoRotationTest {
    @Test fun sequentialWraps() {
        val r = PhotoRotation(3, shuffle = false)
        assertEquals(listOf(0, 1, 2, 0, 1), List(5) { r.next() })
    }

    @Test fun shuffleCoversAllPerCycleAndNeverRepeatsImmediately() {
        val r = PhotoRotation(5, shuffle = true, random = Random(1))
        val seq = List(500) { r.next()!! }
        seq.chunked(5).forEach { assertEquals((0 until 5).toSet(), it.toSet()) }
        seq.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
    }

    @Test fun previousReplaysHistoryThenNextRepeatsIt() {
        val r = PhotoRotation(10, shuffle = true, random = Random(7))
        val seen = List(4) { r.next()!! }
        assertEquals(seen[2], r.previous())
        assertEquals(seen[1], r.previous())
        assertEquals(seen[2], r.next())
        assertEquals(seen[3], r.next())
        assertNotEquals(seen[3], r.next())
    }

    @Test fun previousStopsAtStartAndHistoryIsCapped() {
        val r = PhotoRotation(100, shuffle = true, random = Random(3))
        val first = r.next()
        assertEquals(first, r.previous())
        repeat(200) { r.next() }
        var steps = 0
        var last = r.current
        while (true) { val p = r.previous(); if (p == last && steps > 0) break; last = p; steps++; if (steps > 100) break }
        assertTrue(steps <= PhotoRotation.MAX_HISTORY)
    }

    @Test fun emptyAndSingle() {
        assertEquals(null, PhotoRotation(0, true).next())
        val r = PhotoRotation(1, true)
        assertEquals(0, r.next()); assertEquals(0, r.next())
    }

    @Test fun growKeepsHistoryAndAddsNewPhotos() {
        val seq = PhotoRotation(3, shuffle = false)
        assertEquals(listOf(0, 1), List(2) { seq.next() })
        seq.grow(5)
        assertEquals(listOf(2, 3, 4, 0), List(4) { seq.next() })

        val r = PhotoRotation(4, shuffle = true, random = Random(5))
        val first = List(2) { r.next()!! }
        r.grow(6)
        val restOfCycle = List(4) { r.next()!! }
        assertEquals((0 until 6).toSet(), (first + restOfCycle).toSet())
        repeat(3) { r.previous() }
        assertEquals(first[1], r.previous()) // history from before grow() is intact
    }
}
