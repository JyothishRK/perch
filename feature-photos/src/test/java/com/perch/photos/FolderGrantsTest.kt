package com.perch.photos

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderGrantsTest {
    private val old = "content://com.android.externalstorage.documents/tree/primary%3AOld"
    private val new = "content://com.android.externalstorage.documents/tree/primary%3ANew"

    @Test fun keepsOnlyTheCurrentFolder() {
        assertEquals(listOf(old), grantsToRelease(listOf(old, new), new))
        assertEquals(listOf(old, new), grantsToRelease(listOf(old, new), null)) // back to Pictures/Perch
        assertEquals(emptyList<String>(), grantsToRelease(listOf(new), new))
    }
}
