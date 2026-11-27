package com.perch.claude

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.perch.core.log.PerchLog
import com.perch.core.pages.Page
import com.perch.core.pages.PageVisibility
import com.perch.core.secret.SecretKey
import com.perch.core.secret.SecretStore
import com.perch.core.settings.SettingsRepository
import com.perch.core.time.ClockTicker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

// Only a cache: a corrupt file is dropped instead of crashing every read.
private val Context.claudeCache by preferencesDataStore(
    "claude_usage_cache",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

internal enum class ConnectResult { OK, INVALID, STORE_FAILED }

/**
 * Owns the Claude connection: session key (SecretStore), org selection, usage fetch + schedule,
 * last good result (memory + non-secret DataStore cache so it can show as stale after restart).
 */
@Singleton
internal class ClaudeRepository @Inject internal constructor(
    @ApplicationContext context: Context,
    private val api: ClaudeApi,
    private val secrets: SecretStore,
    private val settings: SettingsRepository,
    private val visibility: PageVisibility,
    ticker: ClockTicker,
) {
    private data class Mem(val hasKey: Boolean? = null, val cached: CachedUsage? = null, val error: FetchError? = null)

    private val cache = context.claudeCache
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            CoroutineExceptionHandler { _, e -> PerchLog.e(TAG, "background task failed: ${e.javaClass.simpleName}") }, // never log the key
    )
    private val clock = System::currentTimeMillis
    private val schedule = FetchSchedule(clock)
    private val mutex = Mutex()
    private val mem = MutableStateFlow(Mem())

    private val _orgs = MutableStateFlow<List<ClaudeOrg>>(emptyList())
    internal val orgs: StateFlow<List<ClaudeOrg>> = _orgs.asStateFlow()

    /** True once a session key is stored. */
    val connected: Flow<Boolean> = mem.map { it.hasKey == true }.distinctUntilChanged()

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    // ClockTicker only re-triggers the derivation each minute ("updated X ago", staleness).
    val state: StateFlow<ClaudeUiState> =
        combine(mem, settings.claudeEnabled, settings.claudePlanName, ticker.now) { m, enabled, plan, _ ->
            deriveState(m.hasKey, enabled, m.cached, m.error, plan, clock())
        }.stateIn(scope, SharingStarted.Eagerly, ClaudeUiState.Loading)

    init {
        scope.launch {
            val cached = loadCache()
            schedule.reset(cached?.fetchedAt)
            mem.update { it.copy(hasKey = secrets.get(SecretKey.CLAUDE_SESSION_KEY) != null, cached = cached) }
        }
    }

    /** Runs while the caller is STARTED: polls only while page 4 is on screen. */
    suspend fun pollWhileVisible() {
        visibility.isVisible(Page.CLAUDE).collectLatest { visible ->
            if (visible) schedule.resumed()
            while (visible) {
                refresh()
                delay((schedule.nextAutoAt() - clock()).coerceAtLeast(IDLE_CHECK_MS))
            }
        }
    }

    /** [manual] = tap / pull; [force] = after connect or org change. False = a manual refresh hit the 1/min floor. */
    suspend fun refresh(manual: Boolean = false, force: Boolean = false): Boolean = mutex.withLock {
        if (mem.value.hasKey == null) return true // init not done; poll loop comes back
        if (!force) {
            if (manual && !schedule.manualAllowed()) return false
            if (!manual && (!schedule.autoDue() || mem.value.error == FetchError.AUTH)) return true
        }
        // get() is null for "no key" and for a transient Keystore failure: only a key that is really
        // gone (e.g. cleared as undecryptable) counts as disconnected; otherwise try again next poll.
        val key = secrets.get(SecretKey.CLAUDE_SESSION_KEY) ?: run {
            if (!secrets.contains(SecretKey.CLAUDE_SESSION_KEY)) mem.update { it.copy(hasKey = false) }
            return true
        }
        if (mem.value.hasKey != true) mem.update { it.copy(hasKey = true) }
        if (!settings.claudeEnabled.first()) return true
        if (!isValidSessionKey(key)) { // corrupt stored key: ask for a new one instead of crashing
            mem.update { it.copy(error = FetchError.AUTH) }
            return true
        }

        _refreshing.value = true
        try {
            val error = fetch(key)
            schedule.record(success = error == null)
            mem.update { it.copy(error = error) }
        } finally {
            _refreshing.value = false
        }
        true
    }

    /** Returns null on success. */
    private suspend fun fetch(key: String): FetchError? {
        var org = settings.claudeOrgUuid.first()
        if (org == null) {
            loadOrgs(key)?.let { return it }
            org = settings.claudeOrgUuid.first() ?: return FetchError.UNAVAILABLE
        }
        var result = api.usage(key, org)
        if (result is ApiResult.Err && (result.code == 403 || result.code == 404)) {
            // The saved org may be gone (left a team, plan change): reload the list and retry once.
            loadOrgs(key)?.let { return it }
            val fresh = settings.claudeOrgUuid.first()
            if (fresh != null && fresh != org) result = api.usage(key, fresh)
        }
        return when (val r = result) {
            is ApiResult.Err -> r.error.also { PerchLog.w(TAG, "usage fetch failed: $it (HTTP ${r.code})") }
            is ApiResult.Ok -> {
                val usage = parseUsage(r.body)
                    ?: return FetchError.UNAVAILABLE.also { PerchLog.w(TAG, "usage response not understood (${r.body.length} chars)") }
                val cached = CachedUsage(usage, clock())
                mem.update { it.copy(cached = cached) }
                saveCache(r.body, cached.fetchedAt)
                null
            }
        }
    }

    /** Fetches the org list and keeps the saved org if still present, else picks one. Null on success. */
    private suspend fun loadOrgs(key: String): FetchError? {
        val r = api.organizations(key)
        if (r is ApiResult.Err) {
            PerchLog.w(TAG, "org fetch failed: ${r.error} (HTTP ${r.code})")
            return r.error
        }
        val list = parseOrgs((r as ApiResult.Ok).body)
        if (list.isNullOrEmpty()) {
            PerchLog.w(TAG, "org response not understood")
            return FetchError.UNAVAILABLE
        }
        _orgs.value = list
        val saved = settings.claudeOrgUuid.first()
        val pick = list.firstOrNull { it.uuid == saved } ?: list.firstOrNull { it.chat } ?: list.first()
        settings.setClaudeOrgUuid(pick.uuid)
        settings.setClaudePlanName(pick.plan)
        return null
    }

    /** For the settings picker; no-op if not connected. */
    internal suspend fun refreshOrgs() {
        val key = secrets.get(SecretKey.CLAUDE_SESSION_KEY) ?: return
        val err = loadOrgs(key)
        if (err == FetchError.AUTH) mem.update { it.copy(error = err) }
        else if (err == null && mem.value.error == FetchError.AUTH) mem.update { it.copy(error = null) } // key works again
    }

    internal suspend fun selectOrg(org: ClaudeOrg) {
        if (org.uuid == settings.claudeOrgUuid.first()) return
        settings.setClaudeOrgUuid(org.uuid)
        settings.setClaudePlanName(org.plan)
        dropUsage()
        scope.launch { refresh(force = true) }
    }

    /** Accepts the raw cookie value, a "sessionKey=..." pair or a whole cookie string. */
    suspend fun connect(raw: String): ConnectResult {
        val key = normalizeSessionKey(raw) ?: return ConnectResult.INVALID
        try {
            secrets.put(SecretKey.CLAUDE_SESSION_KEY, key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PerchLog.w(TAG, "saving the key failed: ${e.javaClass.simpleName}") // never log the key
            return ConnectResult.STORE_FAILED
        }
        settings.setClaudeOrgUuid(null)
        settings.setClaudePlanName(null)
        dropUsage()
        mem.update { it.copy(hasKey = true, error = null) }
        settings.setClaudeEnabled(true)
        PerchLog.i(TAG, "connected")
        scope.launch { refresh(force = true) }
        return ConnectResult.OK
    }

    /** Clears the key, org settings and cache. WebView cookies are cleared by the caller (main thread). */
    suspend fun disconnect() {
        secrets.clear(SecretKey.CLAUDE_SESSION_KEY)
        settings.setClaudeOrgUuid(null)
        settings.setClaudePlanName(null)
        settings.setClaudeEnabled(false)
        _orgs.value = emptyList()
        dropUsage()
        mem.update { Mem(hasKey = false) }
        PerchLog.i(TAG, "disconnected")
    }

    suspend fun setEnabled(enabled: Boolean) {
        settings.setClaudeEnabled(enabled)
        if (enabled) scope.launch { refresh() }
    }

    private suspend fun dropUsage() {
        mem.update { it.copy(cached = null, error = null) }
        schedule.reset()
        cache.edit { it.clear() }
    }

    private suspend fun loadCache(): CachedUsage? {
        val p = cache.data.first()
        val body = p[CACHE_BODY] ?: return null
        val at = p[CACHE_AT] ?: return null
        return parseUsage(body)?.let { CachedUsage(it, at) }
    }

    private suspend fun saveCache(body: String, at: Long) {
        cache.edit {
            it[CACHE_BODY] = body
            it[CACHE_AT] = at
        }
    }

    private companion object {
        const val TAG = "Claude"
        const val IDLE_CHECK_MS = 15_000L
        val CACHE_BODY = stringPreferencesKey("usage_body")
        val CACHE_AT = longPreferencesKey("fetched_at")
    }
}
