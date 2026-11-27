package com.perch.timer

import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.ui.PerchTheme
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Full-screen ring UI over the lock screen. Finishes when the ring ends, returning to wherever the user was. */
class RingingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        // C6: Back must not leave the alarm ringing behind with no Stop on screen; use Stop or Snooze.
        onBackPressedDispatcher.addCallback(this) { }
        val fmt = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm")
        setContent {
            PerchTheme {
                val ring by RingService.current.collectAsStateWithLifecycle()
                LaunchedEffect(ring) { if (ring == null) finish() }
                val time by produceState(LocalTime.now().format(fmt)) {
                    while (true) {
                        value = LocalTime.now().format(fmt)
                        delay(1000)
                    }
                }
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Text(ring?.displayLabel.orEmpty(), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                    Text(time, style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
                    Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                        val big = Modifier.widthIn(min = 200.dp, max = 260.dp).height(88.dp)
                        if (ring?.canSnooze == true) {
                            OutlinedButton(onClick = { RingService.snooze(this@RingingActivity); finish() }, modifier = big) {
                                Text("Snooze 5", fontSize = 30.sp)
                            }
                        }
                        if (ring?.hasTimer == true) {
                            OutlinedButton(onClick = { RingService.plusMinute(this@RingingActivity); finish() }, modifier = big) {
                                Text("+1 min", fontSize = 30.sp)
                            }
                        }
                        Button(onClick = { RingService.stop(this@RingingActivity); finish() }, modifier = big) {
                            Text("Stop", fontSize = 30.sp)
                        }
                    }
                }
            }
        }
    }
}
