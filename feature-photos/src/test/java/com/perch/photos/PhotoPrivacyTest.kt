package com.perch.photos

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhotoPrivacyTest {
    private val scope = TestScope(StandardTestDispatcher())
    private val written = mutableListOf<Boolean>()

    @Test fun unknownUntilTheStoredValueIsRead() {
        val p = PhotoPrivacy(scope, { true }, written::add)
        assertNull(p.hidden.value) // the frame shows a blank tile, not a photo
        scope.advanceUntilIdle()
        assertEquals(true, p.hidden.value)
    }

    @Test fun aTapBeforeTheReadWinsAndIsSaved() {
        val p = PhotoPrivacy(scope, { true }, written::add)
        p.setHidden(false)
        scope.advanceUntilIdle()
        assertEquals(false, p.hidden.value)
        assertEquals(listOf(false), written)
    }

    @Test fun anUnreadableValueFailsClosed() {
        val p = PhotoPrivacy(scope, { error("disk") }, written::add)
        scope.advanceUntilIdle()
        assertEquals(true, p.hidden.value)
    }
}
