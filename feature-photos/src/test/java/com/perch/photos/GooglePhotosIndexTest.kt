package com.perch.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GooglePhotosIndexTest {
    private val page = """
        {"mediaItems":[
          {"id":"a1","createTime":"2021-03-12T10:15:30.123Z","type":"PHOTO","extra":1,
           "mediaFile":{"baseUrl":"https://lh3.example/a1","mimeType":"image/jpeg","filename":"IMG_1.jpg","mediaFileMetadata":{"width":4000}}},
          {"id":"v1","createTime":"2022-01-01T00:00:00Z","type":"VIDEO","mediaFile":{"baseUrl":"https://lh3.example/v1"}},
          {"id":"b2","type":"PHOTO","mediaFile":{"baseUrl":"https://lh3.example/b2"}},
          {"type":"PHOTO"}
        ],"nextPageToken":"next"}
    """.trimIndent()

    @Test fun parsesMediaItemsLeniently() {
        val (items, next) = parseMediaItems(page)
        assertEquals("next", next)
        assertEquals(listOf("a1", "v1", "b2"), items.map { it.id })
        assertTrue(items[0].isPhoto)
        assertFalse(items[1].isPhoto)
        assertEquals("https://lh3.example/a1", items[0].baseUrl)
        assertEquals("IMG_1.jpg", items[0].filename)
        assertNull(parseMediaItems("{}").second)
        assertTrue(parseMediaItems("{}").first.isEmpty())
    }

    @Test fun parsesSessionAndDurations() {
        val s = parseSession("""{"id":"s1","pickerUri":"https://photos.google.com/picker/x","pollingConfig":{"pollInterval":"3.5s","timeoutIn":"1800s"},"mediaItemsSet":true}""")
        assertEquals("s1", s.id)
        assertTrue(s.mediaItemsSet)
        assertEquals(3500L, s.pollIntervalMs)
        assertEquals(1_800_000L, s.timeoutInMs)
        assertFalse(parseSession("""{"id":"s2"}""").mediaItemsSet)
    }

    @Test fun skipsVideosDuplicatesAndAlreadyDownloaded() {
        val (items, _) = parseMediaItems(page)
        val todo = itemsToDownload(items + items, have = setOf("b2"))
        assertEquals(listOf("a1"), todo.map { it.id })
    }

    @Test fun indexRoundTripsAndToleratesJunk() {
        val photos = listOf(GPhoto("a1", "2021-03-12T10:15:30Z", "IMG_1.jpg"), GPhoto("b2", null, null))
        assertEquals(photos, parseIndex(indexToJson(photos)))
        assertTrue(parseIndex("not json").isEmpty())
        assertEquals(null, parseIndexOrNull(""))
        assertEquals(1615544130000L, photos[0].takenMillis)
        assertEquals("a_b_c", safeId("a/b.c"))
    }

    @Test fun pollRetryRules() {
        assertEquals(listOf(5_000L, 10_000L, 20_000L, 40_000L, 60_000L, 60_000L), (1..6).map(::pollBackoffMs))
        assertTrue(isSessionGone(404) && isSessionGone(400) && !isSessionGone(500) && !isSessionGone(null))
        assertTrue(isTransient(429) && isTransient(503) && !isTransient(403) && !isTransient(null))
        assertTrue(pickWaitMessage(29 * 60_000L + 1).endsWith("30 min left."))
        assertTrue(pickWaitMessage(1).endsWith("1 min left."))
    }

    @Test fun agoLabels() {
        val today = LocalDate.of(2026, 11, 26)
        assertEquals("5 years ago", agoLabel(LocalDate.of(2021, 3, 12), today))
        assertEquals("1 year ago", agoLabel(LocalDate.of(2025, 11, 26), today))
        assertEquals("11 months ago", agoLabel(LocalDate.of(2025, 11, 27), today))
        assertEquals("1 month ago", agoLabel(LocalDate.of(2026, 10, 20), today))
        assertEquals("This month", agoLabel(LocalDate.of(2026, 11, 1), today))
        assertEquals("This month", agoLabel(LocalDate.of(2026, 11, 30), today)) // clock skew / future
    }

    @Test fun diskFullIsRecognisedThroughCauses() {
        assertTrue(isDiskFull(java.io.IOException("write failed: ENOSPC (No space left on device)")))
        assertTrue(isDiskFull(RuntimeException("wrapped", java.io.IOException("No space left on device"))))
        assertFalse(isDiskFull(java.io.IOException("Connection reset")))
        assertFalse(isDiskFull(java.io.IOException()))
    }

    @Test fun tokenGoesOnlyToGooglePhotosContentHosts() {
        assertTrue(isPhotosContentUrl("https://lh3.googleusercontent.com/ppa/abc"))
        assertTrue(isPhotosContentUrl("https://lh4.googleusercontent.com/x"))
        assertFalse(isPhotosContentUrl("http://lh3.googleusercontent.com/ppa/abc")) // not https
        assertFalse(isPhotosContentUrl("https://googleusercontent.com.evil.example/x"))
        assertFalse(isPhotosContentUrl("https://evilgoogleusercontent.com/x"))
        assertFalse(isPhotosContentUrl("https://lh3.googleusercontent.com@evil.example/x"))
        assertFalse(isPhotosContentUrl("https://user@lh3.googleusercontent.com/x"))
        assertFalse(isPhotosContentUrl("https://lh3.example/a1"))
        assertFalse(isPhotosContentUrl("not a url"))
        assertFalse(isPhotosContentUrl(null))
    }

    @Test fun pickerOpensOnlyOnPhotosGoogleCom() {
        assertTrue(isPickerUri("https://photos.google.com/picker/abc123"))
        assertFalse(isPickerUri("http://photos.google.com/picker/abc123"))
        assertFalse(isPickerUri("intent://photos.google.com/#Intent;end"))
        assertFalse(isPickerUri("https://sites.google.com/picker"))
        assertFalse(isPickerUri("https://photos.google.com.evil.example/picker"))
        assertFalse(isPickerUri("https://photos.google.com@evil.example/"))
        assertFalse(isPickerUri(null))
    }
}
