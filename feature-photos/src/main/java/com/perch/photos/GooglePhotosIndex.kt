package com.perch.photos

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.Period

/** A photo downloaded from Google Photos into filesDir/gphotos/<id>.jpg. */
internal data class GPhoto(val id: String, val createTime: String?, val filename: String?) {
    val takenMillis: Long? get() = createTime?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
}

/** One item from GET v1/mediaItems. [baseUrl] expires after ~60 min. */
internal data class PickedItem(val id: String, val createTime: String?, val isPhoto: Boolean, val baseUrl: String?, val filename: String?)

internal data class PickerSession(val id: String, val pickerUri: String?, val mediaItemsSet: Boolean, val pollIntervalMs: Long?, val timeoutInMs: Long?)

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

/** Protobuf duration: "3.5s" -> 3500. */
internal fun parseDurationMs(s: String?): Long? = s?.removeSuffix("s")?.toDoubleOrNull()?.let { (it * 1000).toLong() }

internal fun parseSession(body: String): PickerSession {
    val o = json.parseToJsonElement(body).jsonObject
    val poll = o["pollingConfig"] as? JsonObject
    return PickerSession(
        id = o.str("id") ?: error("session without id"),
        pickerUri = o.str("pickerUri"),
        mediaItemsSet = o.str("mediaItemsSet") == "true",
        pollIntervalMs = parseDurationMs(poll?.str("pollInterval")),
        timeoutInMs = parseDurationMs(poll?.str("timeoutIn")),
    )
}

/** Returns the page's items and its nextPageToken. */
internal fun parseMediaItems(body: String): Pair<List<PickedItem>, String?> {
    val o = json.parseToJsonElement(body).jsonObject
    val items = (o["mediaItems"] as? JsonArray).orEmpty().mapNotNull { e ->
        val m = e as? JsonObject ?: return@mapNotNull null
        val file = m["mediaFile"] as? JsonObject
        PickedItem(
            id = m.str("id") ?: return@mapNotNull null,
            createTime = m.str("createTime"),
            isPhoto = m.str("type") == "PHOTO",
            baseUrl = file?.str("baseUrl"),
            filename = file?.str("filename"),
        )
    }
    return items to o.str("nextPageToken")?.ifEmpty { null }
}

internal fun parseIndex(text: String): List<GPhoto> = parseIndexOrNull(text).orEmpty()

/** null when [text] isn't a valid index (truncated or corrupt), so callers can tell it from an empty one. */
internal fun parseIndexOrNull(text: String): List<GPhoto>? = runCatching {
    (json.parseToJsonElement(text) as JsonArray).mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        GPhoto(o.str("id") ?: return@mapNotNull null, o.str("createTime"), o.str("filename"))
    }
}.getOrNull()

internal fun indexToJson(photos: List<GPhoto>): String = buildJsonArray {
    photos.forEach { p -> add(buildJsonObject { put("id", p.id); put("createTime", p.createTime); put("filename", p.filename) }) }
}.toString()

/** Photo items not already downloaded, deduplicated by id, in picked order. */
internal fun itemsToDownload(picked: List<PickedItem>, have: Set<String>): List<PickedItem> =
    picked.filter { it.isPhoto && it.baseUrl != null && it.id !in have }.distinctBy { it.id }

/** Poll wait after [failures] failed polls in a row: 5 s, 10 s, 20 s, ... capped at 60 s. */
internal fun pollBackoffMs(failures: Int): Long = (5_000L shl (failures - 1).coerceIn(0, 4)).coerceAtMost(60_000L)

/** A session call failed because the session is gone: closed, expired or deleted. */
internal fun isSessionGone(code: Int?): Boolean = code == 400 || code == 404 || code == 410

/** Worth retrying: rate limiting or a server-side error. */
internal fun isTransient(code: Int?): Boolean = code == 429 || (code != null && code in 500..599)

/** Shown while waiting for the user to finish picking, with the time the session has left. */
internal fun pickWaitMessage(remainingMs: Long): String {
    val min = ((remainingMs + 59_999) / 60_000).coerceAtLeast(1)
    return "Pick up to 2,000 photos in Google Photos, tap Done, then come back to Perch. $min min left."
}

/** True when [t] (or a cause) is the kernel's "No space left on device" (ENOSPC). */
internal fun isDiskFull(t: Throwable): Boolean = generateSequence(t) { it.cause }.take(8).any { e ->
    e.message.orEmpty().let { "ENOSPC" in it || "No space left" in it }
}

/**
 * The Bearer token may only go to a Google Photos content host. The Picker docs don't name the host; picked
 * items' baseUrls are https://lh3.googleusercontent.com/..., so any https *.googleusercontent.com is accepted.
 * Parsed with OkHttp's own parser, the one the request uses.
 */
internal fun isPhotosContentUrl(url: String?): Boolean {
    val u = url?.toHttpUrlOrNull() ?: return false
    return u.isHttps && u.host.endsWith(".googleusercontent.com") && u.username.isEmpty()
}

/** The picker link is opened in the browser: only https on photos.google.com, never another app's scheme. */
internal fun isPickerUri(url: String?): Boolean {
    val u = url?.toHttpUrlOrNull() ?: return false
    return u.isHttps && u.host == "photos.google.com" && u.username.isEmpty()
}

/** Ids become file names: keep them filesystem-safe. */
internal fun safeId(id: String): String = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

/** "5 years ago", "1 year ago", "3 months ago", or "This month". */
internal fun agoLabel(taken: LocalDate, today: LocalDate): String {
    val p = Period.between(taken, today)
    return when {
        p.years >= 1 -> if (p.years == 1) "1 year ago" else "${p.years} years ago"
        p.months >= 1 -> if (p.months == 1) "1 month ago" else "${p.months} months ago"
        else -> "This month"
    }
}

/** Reads filesDir/gphotos/index.json; only entries whose file exists. Blocking IO. */
class GooglePhotosProvider(private val dir: File) : PhotoProvider {
    override suspend fun list(): List<Photo> = readIndex(dir).mapNotNull { p ->
        val f = File(dir, "${safeId(p.id)}.jpg")
        if (f.exists()) Photo("file://${f.absolutePath}", p.takenMillis) else null
    }
}

internal fun readIndex(dir: File): List<GPhoto> = readIndexOrNull(dir).orEmpty()

/** The index, or null if it is missing or unreadable (then no file may be judged an orphan). */
internal fun readIndexOrNull(dir: File): List<GPhoto>? =
    File(dir, "index.json").takeIf { it.exists() }?.let { runCatching { parseIndexOrNull(it.readText()) }.getOrNull() }

internal fun writeIndex(dir: File, photos: List<GPhoto>) {
    dir.mkdirs()
    val tmp = File(dir, "index.json.tmp")
    // fsync before the rename, so power loss can't leave an empty index.json behind.
    java.io.FileOutputStream(tmp).use { out -> out.write(indexToJson(photos).toByteArray()); out.fd.sync() }
    tmp.renameTo(File(dir, "index.json"))
}
