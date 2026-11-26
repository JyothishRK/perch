package com.perch.clock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.PageScaffold
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val TimeFormat = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun ClockPage(vm: ClockViewModel = hiltViewModel()) {
    val now by vm.now.collectAsStateWithLifecycle()
    val alarm by vm.nextAlarm.collectAsStateWithLifecycle()
    val date = remember(now.toLocalDate()) {
        // Locale-aware full date, e.g. "Thursday, 26 November 2026".
        DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).format(now)
    }
    PageScaffold(showCornerClock = false) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                now.format(TimeFormat),
                style = NumeralStyle.copy(fontSize = 200.sp, lineHeight = 200.sp, fontWeight = FontWeight.Light),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(date, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            alarm?.let {
                Text(
                    alarmText(it.time, now),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
