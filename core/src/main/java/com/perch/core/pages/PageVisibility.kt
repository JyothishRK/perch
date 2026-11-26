package com.perch.core.pages

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Pager order. `ordinal` is the page index. */
enum class Page { CLOCK, TIMER, MEDIA, CLAUDE, PHOTOS }

/** Which pager page is on screen. Written by the pager in :app; polling features read it. */
@Singleton
class PageVisibility @Inject constructor() {
    private val _current = MutableStateFlow(0)
    val current: StateFlow<Int> = _current.asStateFlow()

    fun setCurrent(index: Int) { _current.value = index }

    fun isVisible(page: Page): Flow<Boolean> = current.map { it == page.ordinal }.distinctUntilChanged()
}
