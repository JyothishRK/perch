package com.perch.core.pages

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/** Every page, in pager order. Which ones show is [visiblePages]. */
enum class Page { CLOCK, TIMER, MEDIA, CLAUDE, PHOTOS }

/**
 * UX10: the pages in the pager, in order. Clock always shows; a hidden page or a feature that is off
 * (Claude usage) is left out entirely.
 */
fun visiblePages(hidden: Set<Page>, claudeEnabled: Boolean): List<Page> =
    Page.entries.filter { it == Page.CLOCK || (it !in hidden && (it != Page.CLAUDE || claudeEnabled)) }

/** The saved page: by [name] (3.0+), else the old pager [legacyIndex], which matched [Page] order. */
fun savedPage(name: String?, legacyIndex: Int?): Page =
    name?.let { n -> Page.entries.firstOrNull { it.name == n } } ?: Page.entries.getOrNull(legacyIndex ?: 0) ?: Page.CLOCK

/** Where the pager opens: the saved page if it still shows, else the Clock (always first). */

fun initialPageIndex(saved: Page?, pages: List<Page>): Int = pages.indexOf(saved).coerceAtLeast(0)

/** UX10: how long to wait before going back to the Clock, or null when it shouldn't (off, or already there). */
fun idleReturnDelayMs(minutes: Int, page: Page): Long? = if (minutes <= 0 || page == Page.CLOCK) null else minutes * 60_000L

/** Which pager page is on screen. Written by the pager in :app; polling features read it. */
@Singleton
class PageVisibility @Inject constructor() {
    private val _current = MutableStateFlow(Page.CLOCK)
    val current: StateFlow<Page> = _current.asStateFlow()

    fun setCurrent(page: Page) { _current.value = page }

    fun isVisible(page: Page): Flow<Boolean> = current.map { it == page }.distinctUntilChanged()
}
