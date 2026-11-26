package com.perch.claude

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import java.time.Instant
import java.time.OffsetDateTime

/** One rate-limit window. [percent] is 0..100. */
data class UsageWindow(val percent: Double, val resetsAt: Instant?)

/** A missing window is null and is not shown. */
data class Usage(val session: UsageWindow?, val weekly: UsageWindow?)

internal data class ClaudeOrg(val uuid: String, val name: String, val plan: String?, val chat: Boolean)

/**
 * Lenient parse of GET /api/organizations/{org}/usage (undocumented, community-reported shape).
 * Returns null for HTML, malformed JSON, or a body with no window we recognise.
 */
internal fun parseUsage(body: String): Usage? {
    val obj = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
    return Usage(session = window(obj["five_hour"]), weekly = window(obj["seven_day"]))
        .takeIf { it.session != null || it.weekly != null }
}

private fun window(el: JsonElement?): UsageWindow? {
    val obj = el as? JsonObject ?: return null
    // ponytail: treated as percent 0..100 and clamped. M0 must confirm on a real account that it is
    // never a 0..1 fraction; if it is, a value like 0.37 would show as "0%".
    val pct = (obj["utilization"] as? JsonPrimitive)?.doubleOrNull ?: return null
    if (pct.isNaN()) return null
    return UsageWindow(pct.coerceIn(0.0, 100.0), obj.str("resets_at")?.let(::parseInstant))
}

private fun parseInstant(s: String): Instant? = runCatching { OffsetDateTime.parse(s).toInstant() }.getOrNull()

/** Lenient parse of GET /api/organizations. Null if the body is not a JSON array. */
internal fun parseOrgs(body: String): List<ClaudeOrg>? {
    val arr = runCatching { Json.parseToJsonElement(body).jsonArray }.getOrNull() ?: return null
    return arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val uuid = o.str("uuid") ?: return@mapNotNull null
        val caps = (o["capabilities"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        ClaudeOrg(
            uuid = uuid,
            name = o.str("name") ?: uuid.take(8),
            plan = planName(caps + listOfNotNull(o.str("rate_limit_tier"), o.str("billing_type"))),
            chat = "chat" in caps,
        )
    }
}

/**
 * Plan label from org signals (capabilities, rate_limit_tier, ...). Null when nothing matches:
 * show nothing rather than guess. The org `name` is the user's org name, not the plan, so it is not used.
 */
internal fun planName(signals: List<String>): String? {
    val s = signals.joinToString(" ").lowercase()
    return when {
        "max_20x" in s -> "Max 20x"
        "max_5x" in s -> "Max 5x"
        "claude_max" in s -> "Max"
        "enterprise" in s -> "Enterprise"
        "claude_pro" in s -> "Pro"
        else -> null
    }
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
