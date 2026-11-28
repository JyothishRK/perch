package com.perch.app.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.perch.core.settings.KeepScreenOn
import com.perch.core.settings.SettingsRepository
import com.perch.core.settings.TimeFormatPref
import com.perch.core.pages.Page


import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

data class SettingsState(
    val alarmSoundUri: String?,
    val nightDimEnabled: Boolean,
    val nightStart: LocalTime,
    val nightEnd: LocalTime,
    val keepScreenOn: KeepScreenOn = KeepScreenOn.WHEN_CHARGING,
    val nightBrightness: Float = SettingsRepository.DEFAULT_NIGHT_BRIGHTNESS,
    val timeFormat: TimeFormatPref = TimeFormatPref.SYSTEM,
    val hiddenPages: Set<Page> = emptySet(),
    val claudeEnabled: Boolean = false,
    val idleReturnMin: Int = 0,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(private val repo: SettingsRepository) : ViewModel() {
    val state: StateFlow<SettingsState> = combine(
        repo.alarmSoundUri,
        repo.nightDimEnabled,
        repo.nightStart,
        repo.nightEnd,
        repo.keepScreenOn,
    ) { alarm, dim, start, end, keep -> SettingsState(alarm, dim, start, end, keep) }
        .combine(repo.nightBrightness) { s, level -> s.copy(nightBrightness = level) }
        .combine(repo.timeFormat) { s, f -> s.copy(timeFormat = f) }
        .combine(combine(repo.hiddenPages, repo.claudeEnabled, repo.idleReturnMin, ::Triple)) { s, (hidden, claude, idle) ->
            s.copy(hiddenPages = hidden, claudeEnabled = claude, idleReturnMin = idle)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            SettingsState(null, true, LocalTime.of(23, 0), LocalTime.of(7, 0)),
        )

    fun setAlarmSoundUri(uri: String?) {
        viewModelScope.launch { repo.setAlarmSoundUri(uri) }
    }

    fun setNightDimEnabled(on: Boolean) {
        viewModelScope.launch { repo.setNightDimEnabled(on) }
    }

    fun setNightStart(time: LocalTime) {
        viewModelScope.launch { repo.setNightStart(time) }
    }

    fun setNightEnd(time: LocalTime) {
        viewModelScope.launch { repo.setNightEnd(time) }
    }

    fun setNightBrightness(value: Float) {
        viewModelScope.launch { repo.setNightBrightness(value) }
    }

    fun setPageHidden(page: Page, hidden: Boolean) {
        viewModelScope.launch { repo.setPageHidden(page, hidden) }
    }

    fun setIdleReturnMin(value: Int) {
        viewModelScope.launch { repo.setIdleReturnMin(value) }
    }

    fun setTimeFormat(value: TimeFormatPref) {
        viewModelScope.launch { repo.setTimeFormat(value) }
    }

    fun setKeepScreenOn(value: KeepScreenOn) {
        viewModelScope.launch { repo.setKeepScreenOn(value) }
    }
}
