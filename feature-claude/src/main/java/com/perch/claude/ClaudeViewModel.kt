package com.perch.claude

import android.webkit.CookieManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.perch.core.log.PerchLog
import com.perch.core.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class ClaudeSettingsState(
    val connected: Boolean = false,
    val enabled: Boolean = false,
    val orgUuid: String? = null,
    val orgs: List<ClaudeOrg> = emptyList(),
)

/** Shared by the usage page and the settings section; all real state lives in [ClaudeRepository]. */
@HiltViewModel
internal class ClaudeViewModel @Inject constructor(
    private val repo: ClaudeRepository,
    settings: SettingsRepository,
) : ViewModel() {
    val state: StateFlow<ClaudeUiState> = repo.state
    val refreshing: StateFlow<Boolean> = repo.refreshing

    val settingsState: StateFlow<ClaudeSettingsState> =
        combine(repo.connected, settings.claudeEnabled, settings.claudeOrgUuid, repo.orgs, ::ClaudeSettingsState)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ClaudeSettingsState())

    suspend fun pollWhileVisible() = repo.pollWhileVisible()

    /** [onTooSoon] runs when the 1/min floor swallowed the request. */
    fun refresh(onTooSoon: () -> Unit = {}) = viewModelScope.launch { if (!repo.refresh(manual = true)) onTooSoon() }

    fun loadOrgs() = viewModelScope.launch { repo.refreshOrgs() }

    fun selectOrg(org: ClaudeOrg) = viewModelScope.launch { repo.selectOrg(org) }

    fun setEnabled(enabled: Boolean) = viewModelScope.launch { repo.setEnabled(enabled) }

    fun connect(raw: String, onResult: (ConnectResult) -> Unit = {}) = viewModelScope.launch { onResult(repo.connect(raw)) }

    fun disconnect() = viewModelScope.launch {
        repo.disconnect()
        // CookieManager throws while the WebView package is updating; the key itself is already gone.
        runCatching {
            CookieManager.getInstance().run {
                removeAllCookies(null)
                flush()
            }
        }.onFailure { PerchLog.w("Claude", "clearing WebView cookies failed: ${it.javaClass.simpleName}") }
    }
}
