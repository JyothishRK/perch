package com.perch.claude

internal enum class FetchError {
    /** 401, or 403 without Cloudflare markers: the session key is no longer accepted. */
    AUTH,

    /** Cloudflare challenge, HTML body, or a response we cannot parse. */
    UNAVAILABLE,

    /** 429, 5xx, network: retried with backoff. */
    TRANSIENT,
}

internal data class CachedUsage(val usage: Usage, val fetchedAt: Long)

sealed interface ClaudeUiState {
    data object Loading : ClaudeUiState
    data object NotConnected : ClaudeUiState

    /** Connected but "Show Claude usage" is off. */
    data object Disabled : ClaudeUiState
    data object Reconnect : ClaudeUiState

    /** The key was refused before it ever worked: likely a wrong or truncated paste. */
    data object KeyRejected : ClaudeUiState
    data object Unavailable : ClaudeUiState

    /** [problem] is set when the latest refresh failed but an older good result is still shown. */
    data class Shown(
        val usage: Usage,
        val fetchedAt: Long,
        val stale: Boolean,
        val plan: String?,
        val problem: String?,
        /** Derivation time; changes every minute so "updated X ago" recomposes. */
        val now: Long,
    ) : ClaudeUiState
}

internal const val STALE_AFTER_MS = 15 * 60_000L

/** [hasKey] null = not loaded yet. Pure, so it is unit-tested with a fixed [now]. */
internal fun deriveState(
    hasKey: Boolean?,
    enabled: Boolean,
    cached: CachedUsage?,
    error: FetchError?,
    plan: String?,
    now: Long,
): ClaudeUiState = when {
    hasKey == null -> ClaudeUiState.Loading
    !hasKey -> ClaudeUiState.NotConnected
    !enabled -> ClaudeUiState.Disabled
    error == FetchError.AUTH -> if (cached == null) ClaudeUiState.KeyRejected else ClaudeUiState.Reconnect
    cached == null -> if (error != null) ClaudeUiState.Unavailable else ClaudeUiState.Loading
    else -> ClaudeUiState.Shown(
        usage = cached.usage,
        fetchedAt = cached.fetchedAt,
        stale = now - cached.fetchedAt > STALE_AFTER_MS,
        plan = plan,
        problem = when (error) {
            FetchError.UNAVAILABLE -> "Couldn't update. Pull down to try again."
            FetchError.TRANSIENT -> "Couldn't update. Trying again soon."

            else -> null
        },
        now = now,
    )
}

/**
 * When the next fetch may run. Auto: every 5 min after the last attempt, or exponential backoff
 * (2, 4, 8, 15 min, capped) after failures. Manual: at most once per minute. Nothing ever runs faster
 * than once per minute.
 */
internal class FetchSchedule(private val clock: () -> Long) {
    var lastAttemptAt: Long? = null
        private set
    var failures = 0
        private set

    fun nextAutoAt(): Long {
        val last = lastAttemptAt ?: return clock()
        return last + if (failures == 0) POLL_MS else backoffMs(failures)
    }

    fun autoDue(): Boolean = clock() >= nextAutoAt()

    fun manualAllowed(): Boolean = lastAttemptAt?.let { clock() - it >= FLOOR_MS } ?: true

    /** Page became visible: drop the backoff so a fetch runs now, unless one ran in the last minute. */
    fun resumed() {
        val last = lastAttemptAt ?: return
        if (failures > 0 && clock() - last >= FLOOR_MS) {
            failures = 0
            lastAttemptAt = last - POLL_MS
        }
    }

    fun record(success: Boolean) {
        lastAttemptAt = clock()
        failures = if (success) 0 else failures + 1
    }

    /** Seed from a cached result so a restart does not refetch data that is still fresh. */
    fun reset(lastAttemptAt: Long? = null) {
        this.lastAttemptAt = lastAttemptAt
        failures = 0
    }

    companion object {
        const val FLOOR_MS = 60_000L
        const val POLL_MS = 5 * 60_000L
        const val MAX_BACKOFF_MS = 15 * 60_000L

        fun backoffMs(failures: Int): Long =
            (FLOOR_MS shl failures.coerceIn(1, 6)).coerceAtMost(MAX_BACKOFF_MS)
    }
}
