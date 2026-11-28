package com.perch.photos

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * UX4: holds one pending destructive action for [windowMs] so it can be undone; [commit] runs when the
 * window ends, when a new item is offered, or on [flush]. One item at a time, like a snackbar.
 */
internal class UndoWindow<T : Any>(
    private val scope: CoroutineScope,
    private val windowMs: Long,
    private val commit: (T) -> Unit,
) {
    private val _pending = MutableStateFlow<T?>(null)
    val pending: StateFlow<T?> = _pending.asStateFlow()
    private var timer: Job? = null

    fun offer(item: T) {
        flush()
        _pending.value = item
        timer = scope.launch {
            delay(windowMs)
            flush()
        }
    }

    /** Drops the pending item without committing it. */
    fun undo(): T? {
        timer?.cancel()
        return _pending.value.also { _pending.value = null }
    }

    /** Commits the pending item now, if any. */
    fun flush() {
        timer?.cancel()
        val item = _pending.value ?: return
        _pending.value = null
        commit(item)
    }
}
