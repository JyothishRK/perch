package com.perch.core.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.time.ClockTicker
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.format.DateTimeFormatter

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PageScaffoldEntryPoint {
    fun clockTicker(): ClockTicker
}

/** Full-screen page container. Pages 2-5 pass showCornerClock = true. */
@Composable
fun PageScaffold(
    showCornerClock: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Text without an explicit colour would otherwise default to black on the black background.
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { content() }
        if (showCornerClock) CornerClock(Modifier.align(Alignment.TopEnd).padding(top = 20.dp, end = 28.dp))
    }
}

@Composable
private fun CornerClock(modifier: Modifier) {
    val context = LocalContext.current
    val ticker = remember {
        EntryPointAccessors.fromApplication(context.applicationContext, PageScaffoldEntryPoint::class.java).clockTicker()
    }
    val now by ticker.now.collectAsStateWithLifecycle()
    val formatter = remember { DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm") }
    Text(
        text = now.format(formatter),
        style = NumeralStyle.copy(fontSize = 28.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}
