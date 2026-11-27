package com.perch.timer

import androidx.lifecycle.ViewModel
import com.perch.core.settings.SettingsRepository
import com.perch.core.log.PerchLog
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.perch.core.pages.Page
import com.perch.core.pages.PageVisibility
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val UNDO_MS = 6_000L

@HiltViewModel
class TimerViewModel @Inject constructor(
    dao: TimerDao,
    private val scheduler: AlarmScheduler,
    pages: PageVisibility,
    settings: SettingsRepository,
) : ViewModel() {
    /** C12: what "Default" means in the editor: the Settings alarm sound, or null for the system one. */
    val defaultSound: StateFlow<String?> = settings.alarmSoundUri.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 1)
    /** M7: a save that failed (disk full, database error), shown as a toast instead of crashing. */
    val errors: SharedFlow<String> = _errors.asSharedFlow()
    private val onError = CoroutineExceptionHandler { _, e ->
        PerchLog.e("TimerViewModel", "timer or alarm change failed", e)
        _errors.tryEmit("Couldn't save. Try again.")
    }

    private val _lastDeleted = MutableStateFlow<AlarmEntity?>(null)
    /** C15: the alarm just deleted, offered for Undo for a few seconds. */
    val lastDeleted: StateFlow<AlarmEntity?> = _lastDeleted.asStateFlow()
    private var undoExpiry: Job? = null
    /** C19: the pager keeps neighbours composed, so the countdown only ticks while this page is on screen. */
    val visible: StateFlow<Boolean> = pages.isVisible(Page.TIMER).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val alarms: StateFlow<List<AlarmEntity>> =
        dao.observeAlarms().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val timer: StateFlow<TimerEntity?> =
        dao.observeTimer().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun startTimer(label: String, minutes: Int) = io { scheduler.startTimer(label, minutes * 60_000L) }
    fun pauseOrResume() = io { if (timer.value?.endAt != null) scheduler.pauseTimer() else scheduler.resumeTimer() }
    fun resetTimer() = io { scheduler.resetTimer() }
    fun saveAlarm(alarm: AlarmEntity) = io { scheduler.saveAlarm(alarm) }
    fun deleteAlarm(alarm: AlarmEntity) = io {
        scheduler.deleteAlarm(alarm)
        _lastDeleted.value = alarm
        undoExpiry?.cancel()
        undoExpiry = viewModelScope.launch {
            delay(UNDO_MS)
            _lastDeleted.value = null
        }
    }

    fun undoDelete() {
        val a = _lastDeleted.value ?: return
        _lastDeleted.value = null
        undoExpiry?.cancel()
        io { scheduler.saveAlarm(a) } // same id, re-armed if it was on; a snooze it had stays cancelled
    }
    fun cancelSnooze(alarmId: Int) = io { scheduler.cancelSnooze(alarmId) }

    private fun io(block: suspend () -> Unit) {
        viewModelScope.launch(onError) { block() }
    }
}
