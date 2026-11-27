package com.perch.timer

import androidx.lifecycle.ViewModel
import com.perch.core.pages.Page
import com.perch.core.pages.PageVisibility
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class TimerViewModel @Inject constructor(
    dao: TimerDao,
    private val scheduler: AlarmScheduler,
    pages: PageVisibility,
) : ViewModel() {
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
    fun deleteAlarm(alarm: AlarmEntity) = io { scheduler.deleteAlarm(alarm) }
    fun cancelSnooze(alarmId: Int) = io { scheduler.cancelSnooze(alarmId) }

    private fun io(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
