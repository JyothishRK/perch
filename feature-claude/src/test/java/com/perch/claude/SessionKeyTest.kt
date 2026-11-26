package com.perch.claude

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionKeyTest {
    @Test fun cleansWrappers() {
        assertEquals("sk-abc", normalizeSessionKey("  \"sessionKey=sk-abc; Path=/\"  "))
        assertEquals("sk-abc", normalizeSessionKey("“sk-abc”"))
    }

    @Test fun rejectsBadChars() {
        assertNull(normalizeSessionKey(""))
        assertNull(normalizeSessionKey("sk-a​bc"))
        assertNull(normalizeSessionKey("﻿sk-abc"))
        assertNull(normalizeSessionKey("sk-ab c"))
        assertNull(normalizeSessionKey("sk-abc…"))
    }
}
