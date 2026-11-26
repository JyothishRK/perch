package com.perch.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.perch.claude.ClaudeUsagePage
import com.perch.clock.ClockPage
import com.perch.core.pages.Page
import com.perch.core.pages.PageVisibility
import com.perch.core.ui.PerchTheme
import com.perch.media.NowPlayingPage
import com.perch.photos.PhotoFramePage
import com.perch.timer.TimerPage
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var pageVisibility: PageVisibility

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PerchTheme {
                var showSettings by rememberSaveable { mutableStateOf(false) }
                if (showSettings) {
                    SettingsScreen(onClose = { showSettings = false })
                } else {
                    PerchPager(pageVisibility, onLongPress = { showSettings = true })
                }
            }
        }
    }
}

@Composable
private fun PerchPager(pageVisibility: PageVisibility, onLongPress: () -> Unit) {
    val pagerState = rememberPagerState(initialPage = pageVisibility.current.value) { Page.entries.size }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect(pageVisibility::setCurrent)
    }
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress() }) },
    ) { index ->
        when (Page.entries[index]) {
            Page.CLOCK -> ClockPage()
            Page.TIMER -> TimerPage()
            Page.MEDIA -> NowPlayingPage()
            Page.CLAUDE -> ClaudeUsagePage()
            Page.PHOTOS -> PhotoFramePage()
        }
    }
}
