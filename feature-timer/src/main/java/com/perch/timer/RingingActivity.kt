package com.perch.timer

import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.time.rememberTimeFormatter
import com.perch.core.ui.PerchTheme
import kotlinx.coroutines.delay
import java.time.LocalTime

/** Full-screen ring UI over the lock screen. Finishes when the ring ends, returning to wherever the user was. */
class RingingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        // C6: Back must not leave the alarm ringing behind with no Stop on screen; use Stop or Snooze.
        onBackPressedDispatcher.addCallback(this) { }
        setContent {
            PerchTheme {
                val ring by RingService.current.collectAsStateWithLifecycle()
                LaunchedEffect(ring) { if (ring == null) finish() }
                val fmt = rememberTimeFormatter()
                val time by produceState(LocalTime.now().format(fmt), fmt) {
                    while (true) {
                        value = LocalTime.now().format(fmt)
                        delay(msToNextMinute(System.currentTimeMillis())) // PF-12: it shows minutes only
                    }
                }
                // M13 / AX-01: label and time scroll if they don't fit (largest font plus display size);
                // the buttons stay pinned at the bottom, clear of the system bars, so Stop is always reachable.
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
                        .windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            Text(
                                ring?.displayLabel.orEmpty(),
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(time, style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
                    ) {
                        // Share the width instead of a fixed minimum, so a third button can't push Stop off screen.
                        val big = Modifier.weight(1f).widthIn(max = 260.dp).heightIn(min = 88.dp)
                        val haptics = LocalHapticFeedback.current // UX16
                        if (ring?.canSnooze == true) {
                            OutlinedButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); RingService.snooze(this@RingingActivity); finish() }, modifier = big) {
                                Text("Snooze 5", fontSize = 30.sp, textAlign = TextAlign.Center)
                            }
                        }
                        if (ring?.hasTimer == true) {
                            OutlinedButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); RingService.plusMinute(this@RingingActivity); finish() }, modifier = big) {
                                Text("+1 min", fontSize = 30.sp, textAlign = TextAlign.Center)
                            }
                        }
                        Button(onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); RingService.stop(this@RingingActivity); finish() }, modifier = big) {
                            Text("Stop", fontSize = 30.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
