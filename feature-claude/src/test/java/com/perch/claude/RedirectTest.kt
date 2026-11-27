package com.perch.claude

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.TimeUnit

class RedirectTest {
    private val claude = MockWebServer()
    private val other = MockWebServer()

    @After fun tearDown() {
        claude.shutdown()
        other.shutdown()
    }

    @Test fun redirectToAnotherHostNeverGetsTheCookie() = runBlocking {
        other.start()
        other.enqueue(MockResponse().setBody("{}"))
        claude.enqueue(MockResponse().setResponseCode(302).setHeader("Location", other.url("/steal")))
        claude.start()

        val api = ClaudeApi(claudeHttpClient(), claude.url("/"), { "test-agent" })
        val result = api.organizations("FAKE-SESSION-KEY")

        assertEquals(ApiResult.Err(FetchError.UNAVAILABLE, 302), result)
        assertEquals("sessionKey=FAKE-SESSION-KEY", claude.takeRequest().getHeader("Cookie"))
        assertEquals(0, other.requestCount)
        assertNull(other.takeRequest(100, TimeUnit.MILLISECONDS))
    }
}
