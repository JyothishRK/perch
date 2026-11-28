package com.perch.claude

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionKeyTest {
    @Test fun cleansWrappers() {
        assertEquals("sk-abc", normalizeSessionKey("  \"sessionKey=sk-abc; Path=/\"  "))
        assertEquals("sk-abc", normalizeSessionKey("“sk-abc”"))
    }

    @Test fun fullCookieString() {
        assertEquals("sk-abc", normalizeSessionKey("Cookie: a=1; sessionKey=sk-abc; b=2"))
        assertEquals("sk-abc", normalizeSessionKey("lastActiveOrg=x; sessionKey=\"sk-abc\""))
    }

    @Test fun matchesOnlyTheExactCookieName() {
        assertEquals("sk-fake", normalizeSessionKey("Cookie:sessionKey=sk-fake"))
        assertEquals("sk-fake", normalizeSessionKey("a=1;sessionKey=sk-fake"))
        assertEquals("sk-fake", normalizeSessionKey("xsessionKey=sk-wrong; sessionKey=sk-fake"))
        assertNull(normalizeSessionKey("xsessionKey=sk-wrong"))
        assertNull(normalizeSessionKey("a=1; xsessionKey=sk-wrong; b=2"))
    }

    @Test fun clipHoldsKeyOnlyWhenTheKeyIsOnTheClipboard() {
        assertTrue(clipHoldsKey("sk-fake", "sk-fake"))
        assertTrue(clipHoldsKey("my key: sk-fake", "sessionKey=sk-fake"))
        assertFalse(clipHoldsKey("something else", "sk-fake"))
        assertFalse(clipHoldsKey(null, "sk-fake"))
        assertFalse(clipHoldsKey("", ""))
    }

    @Test fun rejectsBadChars() {
        assertNull(normalizeSessionKey(""))
        assertNull(normalizeSessionKey("sk-a​bc"))
        assertNull(normalizeSessionKey("﻿sk-abc"))
        assertNull(normalizeSessionKey("sk-ab c"))
        assertNull(normalizeSessionKey("sk-abc…"))
    }
}
