package com.perch.core.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PerchLogSanitizeTest {
    private fun clean(s: String) = PerchLog.sanitize(s)

    @Test fun redactsCookieHeader() =
        assertFalse(clean("Cookie: sessionKey=abc123; other=1").contains("abc123"))

    @Test fun redactsSessionKeyPair() =
        assertFalse(clean("got sessionKey=sk-ant-sid01-xyz").contains("xyz"))

    @Test fun redactsBearer() =
        assertFalse(clean("Authorization: Bearer eyJhbGciOi.payload.sig").contains("eyJ"))

    @Test fun redactsBareAnthropicKey() =
        assertFalse(clean("value sk-ant-sid01-AbCdEf_123").contains("AbCdEf"))

    @Test fun redactsLongTokenLikeRun() =
        assertFalse(clean("refresh 1//0gAbCdEfGhIjKlMnOpQrStUvWxYz0123456789").contains("AbCdEf"))

    @Test fun redactsJsonToken() =
        assertFalse(clean("""{"refresh_token": "secretvalue"}""").contains("secretvalue"))

    @Test fun keepsOrdinaryText() =
        assertEquals("usage fetch ok in 230 ms, status 200", clean("usage fetch ok in 230 ms, status 200"))

    @Test fun redactsUriPathKeepsHost() {
        assertEquals("sound content://media/[redacted] unplayable", clean("sound content://media/external/audio/media/42 unplayable"))
        assertEquals("GET https://photospicker.googleapis.com/[redacted] failed", clean("GET https://photospicker.googleapis.com/v1/sessions?x=1 failed"))
    }
}
