package com.perch.claude

import android.content.Context
import android.webkit.WebSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import com.perch.core.log.PerchLog
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

internal sealed interface ApiResult {
    data class Ok(val body: String) : ApiResult
    data class Err(val error: FetchError, val code: Int) : ApiResult
}

/** claude.ai web endpoints, authenticated by the sessionKey cookie. No logging interceptor on purpose. */
@Singleton
internal class ClaudeApi(
    private val client: OkHttpClient,
    private val base: HttpUrl,
    private val userAgent: () -> String,
) {
    @Inject constructor(@ApplicationContext context: Context) : this(
        claudeHttpClient(),
        "https://claude.ai".toHttpUrl(),
        { runCatching { WebSettings.getDefaultUserAgent(context) }.getOrDefault(FALLBACK_UA) },
    )

    suspend fun organizations(sessionKey: String): ApiResult = get(sessionKey, "api/organizations")

    suspend fun usage(sessionKey: String, orgUuid: String): ApiResult =
        get(sessionKey, "api/organizations/$orgUuid/usage")

    private suspend fun get(sessionKey: String, path: String): ApiResult = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(base.newBuilder().addPathSegments(path).build())
                .header("Cookie", "sessionKey=$sessionKey")
                .header("User-Agent", userAgent())
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { r ->
                val body = r.body.string()
                classify(r.code, r.header("Content-Type"), r.header("cf-mitigated") != null, body)
            }
        } catch (e: java.io.IOException) {
            ApiResult.Err(FetchError.TRANSIENT, 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PerchLog.w("ClaudeApi", "request failed: ${e.javaClass.simpleName}") // never log the key
            ApiResult.Err(FetchError.UNAVAILABLE, 0)
        }
    }

    private companion object {
        const val FALLBACK_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"
    }
}

/**
 * Redirects are never followed: the hand-set sessionKey Cookie header would go to wherever a 3xx
 * points. A 3xx is classified as UNAVAILABLE instead.
 */
internal fun claudeHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .callTimeout(20, TimeUnit.SECONDS)
    .followRedirects(false)
    .followSslRedirects(false)
    .build()

/** Pure mapping of an HTTP response to a result; unit-tested. */
internal fun classify(code: Int, contentType: String?, cfMitigated: Boolean, body: String): ApiResult {
    val html = contentType?.contains("html", ignoreCase = true) == true ||
        body.trimStart().startsWith("<")
    val error = when {
        cfMitigated || html -> FetchError.UNAVAILABLE // Cloudflare challenge page, whatever the code
        code == 401 || code == 403 -> FetchError.AUTH
        code == 429 || code >= 500 -> FetchError.TRANSIENT
        code in 200..299 -> return ApiResult.Ok(body)
        else -> FetchError.UNAVAILABLE
    }
    return ApiResult.Err(error, code)
}

/** Cleans a pasted key (whitespace, quotes, "sessionKey=" prefix); null if blank or not printable ASCII (0x21..0x7E). */
internal fun normalizeSessionKey(raw: String): String? {
    val quotes = charArrayOf('"', '\'', '\u201C', '\u201D', '\u2018', '\u2019')
    val cleaned = raw.trim().trim(*quotes).trim()
    // A whole "a=1; sessionKey=...; b=2" cookie string (or Cookie: header) works too. The name must
    // start the string or follow ';', whitespace or "Cookie:", so "xsessionKey=" is not the key.
    val match = SESSION_KEY_NAME.find(cleaned)
    val key = when {
        match != null -> cleaned.substring(match.range.last + 1)
        "sessionKey=" in cleaned || ';' in cleaned -> return null // a cookie string without the key
        else -> cleaned
    }.substringBefore(';').trim().trim(*quotes)
    return key.takeIf { isValidSessionKey(it) }
}

private val SESSION_KEY_NAME = Regex("""(?:^|[;\s]|(?i:cookie):)sessionKey=""")

internal fun isValidSessionKey(key: String): Boolean = key.isNotEmpty() && key.all { it.code in 0x21..0x7E }
