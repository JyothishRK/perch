package com.perch.claude

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class UsageParsingTest {
    @Test fun goodBody() {
        val u = parseUsage(
            """{"five_hour":{"utilization":37.0,"resets_at":"2026-11-26T15:00:00.123+00:00"},
               "seven_day":{"utilization":12,"resets_at":"2026-12-01T09:00:00Z"}}""",
        )!!
        assertEquals(UsageWindow(37.0, Instant.parse("2026-11-26T15:00:00.123Z")), u.session)
        assertEquals(UsageWindow(12.0, Instant.parse("2026-12-01T09:00:00Z")), u.weekly)
    }

    // Shape reported by the community (E2). Real accounts must confirm utilization is a percent
    // (37.0 = 37%), not a 0..1 fraction: check once against claude.ai > Usage on the device.
    @Test fun communityReportedBody() {
        val u = parseUsage(
            """{"five_hour":{"utilization":37.0,"resets_at":"2025-11-04T04:59:59.943648+00:00"},
               "seven_day":{"utilization":26.0,"resets_at":"2025-11-06T03:59:59.943679+00:00"},
               "seven_day_oauth_apps":null,"seven_day_opus":{"utilization":0.0,"resets_at":null},
               "iguana_necktie":null,"extra_usage":null}""",
        )!!
        assertEquals(37.0, u.session!!.percent, 0.0)
        assertEquals(26.0, u.weekly!!.percent, 0.0)
    }

    @Test fun missingAndNullFields() {
        val u = parseUsage("""{"five_hour":{"utilization":5,"resets_at":null},"seven_day":null}""")!!
        assertEquals(UsageWindow(5.0, null), u.session)
        assertNull(u.weekly)
        // window without utilization is dropped; nothing left -> null
        assertNull(parseUsage("""{"five_hour":{"resets_at":"2026-11-26T15:00:00Z"}}"""))
        assertNull(parseUsage("{}"))
    }

    @Test fun extraFieldsIgnoredAndClamped() {
        val u = parseUsage(
            """{"five_hour":{"utilization":140,"resets_at":"garbage","x":1},"seven_day_opus":{"utilization":3},"new":[1,2]}""",
        )!!
        assertEquals(UsageWindow(100.0, null), u.session)
        assertNull(u.weekly)
    }

    @Test fun htmlAndJunk() {
        assertNull(parseUsage("<!DOCTYPE html><html><title>Just a moment...</title></html>"))
        assertNull(parseUsage(""))
        assertNull(parseUsage("[]"))
    }

    @Test fun orgsAndPlan() {
        val orgs = parseOrgs(
            """[{"uuid":"a","name":"API org","capabilities":["api"]},
                {"uuid":"b","name":"Me","capabilities":["chat","claude_max"],"rate_limit_tier":"default_claude_max_5x","extra":{}},
                {"name":"no uuid"}]""",
        )!!
        assertEquals(listOf("a", "b"), orgs.map { it.uuid })
        assertNull(orgs[0].plan)
        assertEquals("Max 5x", orgs[1].plan)
        assertTrue(orgs[1].chat)
        assertEquals("Pro", planName(listOf("chat", "claude_pro")))
        assertNull(planName(listOf("chat")))
        assertNull(parseOrgs("<html>"))
    }

    @Test fun classifyResponses() {
        assertEquals(ApiResult.Ok("{}"), classify(200, "application/json", false, "{}"))
        assertEquals(FetchError.AUTH, (classify(401, "application/json", false, "{}") as ApiResult.Err).error)
        assertEquals(FetchError.AUTH, (classify(403, "application/json", false, "{}") as ApiResult.Err).error)
        assertEquals(FetchError.UNAVAILABLE, (classify(403, "text/html", false, "<html>") as ApiResult.Err).error)
        assertEquals(FetchError.UNAVAILABLE, (classify(403, null, true, "") as ApiResult.Err).error)
        assertEquals(FetchError.UNAVAILABLE, (classify(200, "text/html; charset=UTF-8", false, "<html>") as ApiResult.Err).error)
        assertEquals(FetchError.TRANSIENT, (classify(429, "application/json", false, "{}") as ApiResult.Err).error)
        assertEquals(FetchError.TRANSIENT, (classify(503, "application/json", false, "{}") as ApiResult.Err).error)
    }

    @Test fun cookieExtraction() {
        assertEquals("sk-ant-sid01-abc", sessionKeyFrom("a=1; sessionKey=sk-ant-sid01-abc; b=2"))
        assertNull(sessionKeyFrom("a=1"))
        assertNull(sessionKeyFrom(null))
    }
}
