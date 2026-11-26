package com.perch.timer

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.perch.core.ui.PageScaffold

@Composable
fun TimerPage() {
    PageScaffold(showCornerClock = true) {
        Text("Timer & alarms", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.Center))
    }
}
