package com.perch.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.claude.ClaudeUsagePage
import com.perch.clock.ClockPage
import com.perch.core.pages.Page
import com.perch.core.pages.PageVisibility
import com.perch.core.settings.SettingsRepository
import com.perch.core.time.ClockTicker
import com.perch.core.ui.PerchTheme
import com.perch.media.NowPlayingPage
import com.perch.photos.PhotoFramePage
import com.perch.timer.TimerPage

private const val CHROME_IDLE_MS = 8_000L

/** Root composable: theme (night), burn-in shift, pager, dots, settings overlay. [initialPage] is read before first frame. */
@Composable
fun PerchShell(
    initialPage: Int,
    settings: SettingsRepository,
    ticker: ClockTicker,
    pageVisibility: PageVisibility,
    night: Boolean,
) {
    val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, Page.entries.lastIndex)) { Page.entries.size }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // The Timer page's reliability banner opens Settings scrolled to that card.
    var settingsAtReliability by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Back on the pager returns to the Clock; on the Clock it is swallowed (a desk display never exits). Q3.
    // Settings registers its own BackHandler later, so it wins while open.
    BackHandler(enabled = !showSettings) {
        if (pagerState.currentPage != Page.CLOCK.ordinal) scope.launch { pagerState.animateScrollToPage(Page.CLOCK.ordinal) }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect {
            pageVisibility.setCurrent(it)
            settings.setLastPage(it)
        }
    }

    // Burn-in: a slow deterministic path of up to +-12 dp, one step a minute.
    // PF-01: read only in the offset's layout lambda, so a new minute re-places one node instead of recomposing the shell.
    val now = ticker.now.collectAsStateWithLifecycle()

    // Dots and gear fade out after a few idle seconds so no static pixels sit on the OLED; any touch or page change brings them back.
    // PF-02: touches and the fade are read in a snapshotFlow and in graphicsLayer, so neither a touch nor a
    // fade frame recomposes the shell; only the two chromeShown flips do.
    var touches by remember { mutableIntStateOf(0) }
    var chromeShown by remember { mutableStateOf(true) }
    LaunchedEffect(pagerState) {
        snapshotFlow { Triple(touches, pagerState.currentPage, showSettings) }.collectLatest {
            chromeShown = true
            delay(CHROME_IDLE_MS)
            chromeShown = false
        }
    }
    val chromeAlpha = animateFloatAsState(if (chromeShown) 1f else 0f, tween(600), label = "chrome")
    // A tap that lands while the chrome is faded only wakes it: the invisible gear must not open Settings.
    // TalkBack activates by accessibility action (no touch reaches here), so it always works.
    val downWhileHidden = remember { booleanArrayOf(false) }

    PerchTheme(night = night) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                // Observe every touch without consuming it.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        downWhileHidden[0] = chromeAlpha.value < 0.5f
                        touches++
                    }
                },
        ) {
            Box(
                Modifier.fillMaxSize().offset {
                    val (x, y) = burnInOffset(now.value.toEpochSecond() / 60)
                    IntOffset(x.dp.roundToPx(), y.dp.roundToPx())
                },
            ) {
                if (showSettings) {
                    SettingsScreen(scrollToReliability = settingsAtReliability, onClose = { showSettings = false })
                } else {
                    Pager(
                        pagerState,
                        onLongPress = { settingsAtReliability = false; showSettings = true },
                        onOpenReliability = { settingsAtReliability = true; showSettings = true },
                    )
                    PageDots(
                        pagerState,
                        Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).graphicsLayer { alpha = chromeAlpha.value },
                    )
                    // AX-05: stays composed while faded, so TalkBack (hover events, no touches) can always reach it.
                    if (pagerState.currentPage != Page.CLOCK.ordinal) IconButton(
                        onClick = {
                            if (!downWhileHidden[0]) { settingsAtReliability = false; showSettings = true }
                            downWhileHidden[0] = false
                        },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(48.dp)
                            .graphicsLayer { alpha = chromeAlpha.value },
                    ) {
                        Icon(
                            painterResource(com.perch.core.R.drawable.ic_settings),
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Pager(state: PagerState, onLongPress: () -> Unit, onOpenReliability: () -> Unit) {
    HorizontalPager(
        state = state,
        // Keep the neighbours composed so a swipe never starts on a blank page. Polling is gated on PageVisibility, not composition.
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
    ) { index ->
        when (Page.entries[index]) {
            Page.CLOCK -> ClockPage(onOpenSettings = onLongPress)
            Page.TIMER -> TimerPage(onOpenSettings = onOpenReliability)
            Page.MEDIA -> NowPlayingPage()
            Page.CLAUDE -> ClaudeUsagePage(onOpenSettings = onLongPress)
            Page.PHOTOS -> PhotoFramePage(onLongPress = onLongPress)
        }
    }
}

@Composable
private fun PageDots(state: PagerState, modifier: Modifier) {
    Row(
        modifier.clearAndSetSemantics { contentDescription = "Page ${state.currentPage + 1} of ${Page.entries.size}" },
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        repeat(Page.entries.size) { i ->
            val active = state.targetPage == i
            val w by animateDpAsState(if (active) 28.dp else 8.dp, label = "dotW")
            val c by animateColorAsState(
                if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "dotC",
            )
            Box(Modifier.width(w).height(8.dp).clip(CircleShape).background(c))
        }
    }
}
