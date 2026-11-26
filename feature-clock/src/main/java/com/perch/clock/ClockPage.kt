package com.perch.clock

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.perch.core.ui.PageScaffold

@Composable
fun ClockPage() {
    PageScaffold(showCornerClock = false) {
        Text("Clock", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.Center))
    }
}
