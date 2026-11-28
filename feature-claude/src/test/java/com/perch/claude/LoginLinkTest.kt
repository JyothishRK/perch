package com.perch.claude

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginLinkTest {
    @Test fun readsSessionKeyFromCookieHeader() {
        assertEquals("sk-ant-1", sessionKeyFrom("a=1; sessionKey=sk-ant-1; b=2"))
        assertEquals("sk-ant-1", sessionKeyFrom("sessionKey=sk-ant-1"))
        assertNull(sessionKeyFrom("a=1; xsessionKey=nope"))
        assertNull(sessionKeyFrom("sessionKey="))
        assertNull(sessionKeyFrom(null))
    }

    @Test fun acceptsClaudeLinks() {
        val link = "https://claude.ai/magic-link#abc:def"
        assertEquals(link, loginLinkFrom("  $link \n"))
        assertEquals(link, loginLinkFrom("Sign in: $link"))
        assertEquals("https://www.claude.ai/x", loginLinkFrom("https://www.claude.ai/x"))
        assertEquals("https://links.anthropic.com/t?u=1", loginLinkFrom("https://links.anthropic.com/t?u=1"))
    }

    @Test fun refusesOtherLinks() {
        assertNull(loginLinkFrom("http://claude.ai/magic-link"))
        assertNull(loginLinkFrom("https://evilclaude.ai/x"))
        assertNull(loginLinkFrom("https://claude.ai.evil.com/x"))
        assertNull(loginLinkFrom("https://evil.com/?claude.ai"))
        assertNull(loginLinkFrom("intent://claude.ai#Intent;end"))
        assertNull(loginLinkFrom("not a link"))
    }

    @Test fun classifiesUrls() {
        assertTrue(isGoogleSignIn("https://accounts.google.com/o/oauth2/v2/auth?client_id=x"))
        assertFalse(isGoogleSignIn("https://claude.ai/login"))
        assertFalse(isGoogleSignIn(null))
        assertTrue(isWebUrl("https://claude.ai/new"))
        assertFalse(isWebUrl("intent://claude.ai/#Intent;scheme=https;package=com.anthropic.claude;end"))
        assertFalse(isWebUrl("mailto:a@b.c"))
    }

    @Test fun allowsOnlyLoginHostsOverHttps() {
        assertTrue(isAllowedLoginUrl("https://claude.ai/login"))
        assertTrue(isAllowedLoginUrl("https://www.anthropic.com/legal"))
        assertTrue(isAllowedLoginUrl("https://accounts.google.com/o/oauth2/v2/auth"))
        assertFalse(isAllowedLoginUrl("http://claude.ai/login"))
        assertFalse(isAllowedLoginUrl("https://evil.com/claude.ai"))
        assertFalse(isAllowedLoginUrl("https://notgoogle.com/"))
        assertFalse(isAllowedLoginUrl(null))
    }

    @Test fun navigationHostsAreExact() {
        assertTrue(isAllowedLoginUrl("https://www.claude.ai/login"))
        assertTrue(isAllowedLoginUrl("https://CLAUDE.AI/login"))
        assertFalse(isAllowedLoginUrl("https://evil.claude.ai/login"))
        assertFalse(isAllowedLoginUrl("https://sites.google.com/x"))
        assertFalse(isAllowedLoginUrl("https://google.com/"))
        assertFalse(isAllowedLoginUrl("https://user-content.anthropic.com/x"))
        assertFalse(isAllowedLoginUrl("https://claude.ai.evil.com/"))
        assertFalse(isAllowedLoginUrl("https://evil.com@claude.ai.evil.com/"))
    }
}
