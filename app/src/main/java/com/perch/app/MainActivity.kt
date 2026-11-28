package com.perch.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat

import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.collectAsState
import com.perch.core.pages.Page
import com.perch.core.pages.PageVisibility

import com.perch.core.settings.KeepScreenOn
import com.perch.core.settings.SettingsRepository
import com.perch.core.time.ClockTicker
import com.perch.core.log.PerchLog
import com.perch.timer.AlarmScheduler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var pageVisibility: PageVisibility
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var ticker: ClockTicker
    @Inject lateinit var alarmScheduler: AlarmScheduler

    private var charging = false
    private var keepMode = KeepScreenOn.WHEN_CHARGING

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            charging = i.action == Intent.ACTION_POWER_CONNECTED
            applyKeepOn()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen() // UX14: before super, so the starting theme hands over to Theme.Perch
        super.onCreate(savedInstanceState)
        // Self-heal after force-stop or a revoked-then-regranted exact-alarm permission. Only on a user launch,
        // never on a receiver cold start, where it would race the fire handling.
        if (savedInstanceState == null) lifecycleScope.launch(Dispatchers.IO) {
            runCatching { alarmScheduler.rescheduleAll() }.onFailure { PerchLog.e("MainActivity", "rescheduleAll failed", it) }
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Draw into the camera cutout in landscape too, so the black canvas reaches the edge.
        window.attributes = window.attributes.also {
            it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        hideSystemBars()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                settings.keepScreenOn.collect { keepMode = it; applyKeepOn() }
            }
        }
        // ponytail: one tiny DataStore read on the main thread so the saved page is there on frame 1.
        // Bounded and guarded: a slow or broken store opens on the Clock page instead of hanging or crashing.
        val (initialPage, initialPages) = runCatching {
            runBlocking { withTimeoutOrNull(FIRST_READ_TIMEOUT_MS) { settings.lastPage.first() to settings.visiblePages.first() } }
        }
            .onFailure { PerchLog.e("MainActivity", "lastPage read failed", it) }
            .getOrNull() ?: (Page.CLOCK to listOf(Page.CLOCK))
        setContent {
            val night = nightState()
            val nightLevel by settings.nightBrightness.collectAsState(initial = SettingsRepository.DEFAULT_NIGHT_BRIGHTNESS)
            LaunchedEffect(night, nightLevel) { setBrightness(if (night) nightLevel else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
            PerchShell(initialPage, initialPages, settings, ticker, pageVisibility, night)
        }
    }

    // Dialogs, the notification shade and permission screens bring the bars back; hide them again on return.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    @androidx.compose.runtime.Composable
    private fun nightState(): Boolean {
        val now by ticker.now.collectAsState()
        val start by settings.nightStart.collectAsState(initial = java.time.LocalTime.of(23, 0))
        val end by settings.nightEnd.collectAsState(initial = java.time.LocalTime.of(7, 0))
        val enabled by settings.nightDimEnabled.collectAsState(initial = true)
        return enabled && isNight(now.toLocalTime(), start, end)
    }

    override fun onStart() {
        super.onStart()
        ticker.refresh() // the minute loop may have slept; never show a stale time on return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        registerReceiver(powerReceiver, filter) // system broadcast; no export flag needed
        // isCharging is false when plugged at 100% / held at 80%; EXTRA_PLUGGED covers those.
        val sticky = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        charging = (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        applyKeepOn()
    }

    override fun onStop() {
        unregisterReceiver(powerReceiver)
        super.onStop()
    }

    /** Owner decision Q2: sleep when unplugged by default; "Always" keeps it on regardless. */
    private fun applyKeepOn() {
        if (keepMode == KeepScreenOn.ALWAYS || charging) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun setBrightness(value: Float) {
        window.attributes = window.attributes.also { it.screenBrightness = value }
    }

    private companion object {
        const val FIRST_READ_TIMEOUT_MS = 500L
    }
}
