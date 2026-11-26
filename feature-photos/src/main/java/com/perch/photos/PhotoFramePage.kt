package com.perch.photos

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.perch.core.ui.PageScaffold

@Composable
fun PhotoFramePage() {
    PageScaffold(showCornerClock = true) {
        Text("Photo frame", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.Center))
    }
}
