package com.perch.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.perch.media.NOTIFICATION_ACCESS_DISCLOSURE
import com.perch.media.hasNotificationAccess
import com.perch.media.isMusicAvailable
import com.perch.media.openNotificationAccessSettings
import com.perch.photos.readImagesPermission
import com.perch.timer.Missing
import com.perch.timer.missingPermissions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STEPS = 3
const val CHECKLIST_STEP = 2

/**
 * UX1: first-run setup over the clock, three landscape screens: what Perch is, the two gestures, and a
 * permissions checklist. Skip is always one tap away; nothing here is required for the clock to run.
 * Settings re-opens it at [startStep] = [CHECKLIST_STEP] as "Setup checklist".
 */
// These sheets draw straight over the pager, outside any Surface, so LocalContentColor would default to black
// and every Text without an explicit color would vanish on the black background.
@Composable
fun Onboarding(startStep: Int = 0, onDone: () -> Unit) =
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { OnboardingContent(startStep, onDone) }

@Composable
fun GestureHint(onDismiss: () -> Unit) =
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) { GestureHintContent(onDismiss) }

@Composable
private fun OnboardingContent(startStep: Int, onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(startStep.coerceIn(0, STEPS - 1)) }
    BackHandler { if (step > startStep) step-- else onDone() }
    val haptics = LocalHapticFeedback.current
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 40.dp, vertical = 20.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (startStep == CHECKLIST_STEP) "Setup checklist" else "Step ${step + 1} of $STEPS",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (step < STEPS - 1) TextButton(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text("Skip") }
        }
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            when (step) {
                0 -> Welcome()
                1 -> Gestures()
                else -> Checklist()
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (step > startStep) TextButton(onClick = { step-- }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back") }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    if (step < STEPS - 1) step++ else onDone()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (step < STEPS - 1) "Next" else "Done") }
        }
    }
}

@Composable
private fun Welcome() {
    Column(Modifier.widthIn(max = 640.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Welcome to Perch", style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        Text(
            "Perch turns this phone into a desk display: a big clock, timers and alarms, what's playing, your photos " +
                "and your Claude usage, readable from across the room.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Gestures() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Two gestures run everything", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        GestureDemos()
    }
}

/** UX1 / UX2: the two gestures as small looping demos. */
@Composable
fun GestureDemos() {
    Row(horizontalArrangement = Arrangement.spacedBy(40.dp)) {
        Demo("Swipe left or right for more pages") { SwipeDemo() }
        Demo("Long-press anywhere for Settings") { LongPressDemo() }
    }
}

@Composable
private fun Demo(label: String, art: @Composable () -> Unit) {
    Column(
        Modifier.width(220.dp).semantics(mergeDescendants = true) { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(200.dp, 112.dp).clip(RoundedCornerShape(16.dp)).border(2.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
        ) { art() }
        Text(label, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}


@Composable
private fun SwipeDemo() {
    val t by rememberInfiniteTransition(label = "swipe").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "swipeT",
    )
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val finger = MaterialTheme.colorScheme.onBackground
    Canvas(Modifier.fillMaxSize()) {
        // Finger travels right to left over the first 70%, then the next page's dot lights up.
        val move = (t / 0.7f).coerceAtMost(1f)
        val x = size.width * (0.78f - 0.56f * move)
        if (t < 0.85f) drawCircle(finger.copy(alpha = 0.85f), radius = 12.dp.toPx(), center = Offset(x, size.height * 0.45f))
        val active = if (t >= 0.7f) 1 else 0
        repeat(3) { i ->
            val cx = size.width / 2 + (i - 1) * 14.dp.toPx()
            drawCircle(if (i == active) primary else muted, radius = 4.dp.toPx(), center = Offset(cx, size.height - 14.dp.toPx()))
        }
    }
}

@Composable
private fun LongPressDemo() {
    val t by rememberInfiniteTransition(label = "press").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "pressT",
    )
    val finger = MaterialTheme.colorScheme.onBackground
    val primary = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2, size.height / 2)
        // Hold: a ring grows around the finger, then the Settings gear dot appears in the corner.
        val hold = (t / 0.6f).coerceAtMost(1f)
        drawCircle(finger.copy(alpha = 0.85f), radius = 12.dp.toPx(), center = c)
        drawCircle(primary.copy(alpha = 1f - hold * 0.7f), radius = (14 + 22 * hold).dp.toPx(), center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        if (t >= 0.6f) drawCircle(primary, radius = 8.dp.toPx(), center = Offset(size.width - 18.dp.toPx(), 18.dp.toPx()))
    }
}

/** One permission in the checklist: why Perch wants it, its live state, Grant and Skip. */
private data class SetupItem(val title: String, val why: String, val done: Boolean, val grant: () -> Unit)

private data class SetupStatus(val missing: List<Missing>, val music: Boolean, val photos: Boolean, val musicAvailable: Boolean)

@Composable
private fun Checklist() {
    val context = LocalContext.current
    var recheck by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        recheck++
        onPauseOrDispose {}
    }
    // Binder calls: off the main thread (M7).
    val status by produceState<SetupStatus?>(null, recheck) {
        value = withContext(Dispatchers.IO) {
            SetupStatus(
                missingPermissions(context),
                hasNotificationAccess(context),
                ContextCompat.checkSelfPermission(context, readImagesPermission) == PackageManager.PERMISSION_GRANTED,
                isMusicAvailable(context),
            )
        }
    }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    var askedPhotos by rememberSaveable { mutableStateOf(false) }
    var disclose by rememberSaveable { mutableStateOf(false) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { recheck++ }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { recheck++ }
    var skipped by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val s = status ?: return

    val items = buildList {
        add(
            SetupItem("Notifications", "So a ringing alarm or timer shows Stop and Snooze.", Missing.NOTIFICATIONS !in s.missing) {
                // The system asks once; after a refusal only the app's notification settings can turn it on.
                if (Build.VERSION.SDK_INT >= 33 && !askedNotifications) {
                    askedNotifications = true
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    Missing.NOTIFICATIONS.fix(context)
                }
            },
        )
        add(SetupItem("Alarms on time", "So alarms and timers ring at the exact minute.", Missing.EXACT_ALARMS !in s.missing) { Missing.EXACT_ALARMS.fix(context) })
        if (Build.VERSION.SDK_INT >= 34) {
            add(SetupItem("Full-screen alarms", "So a ringing alarm lights up the screen, even when locked.", Missing.FULL_SCREEN !in s.missing) { Missing.FULL_SCREEN.fix(context) })
        }
        if (s.musicAvailable) add(SetupItem("Music controls", "So the Music page can show and control what's playing.", s.music) { disclose = true })
        add(
            SetupItem("Photos (optional)", "So the Photos page can show a folder from this phone.", s.photos) {
                if (!askedPhotos) {
                    askedPhotos = true
                    photos.launch(readImagesPermission)
                } else {
                    openAppInfo(context)
                }
            },
        )
    }

    Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().wrapContentWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Allow what you want to use", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Each one is optional. You can come back to this in Settings > Setup checklist.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        items.forEach { item -> ChecklistRow(item, item.title in skipped) { skipped = skipped + item.title } }
    }

    if (disclose) AlertDialog(
        onDismissRequest = { disclose = false },
        title = { Text("Notification access") },
        text = { Text(NOTIFICATION_ACCESS_DISCLOSURE) },
        confirmButton = { TextButton({ disclose = false; openNotificationAccessSettings(context) }) { Text("Continue") } },
        dismissButton = { TextButton({ disclose = false }) { Text("Not now") } },
    )
}

@Composable
private fun ChecklistRow(item: SetupItem, skipped: Boolean, onSkip: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (item.done) "✓" else "•",
            style = MaterialTheme.typography.titleMedium,
            color = if (item.done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(32.dp).semantics { contentDescription = if (item.done) "Done" else "Not set up" },
        )
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.bodyLarge)
            Text(item.why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            item.done -> Text("On", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                if (skipped) {
                    Text("Skipped", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    TextButton(onClick = onSkip, modifier = Modifier.heightIn(min = 48.dp)) { Text("Skip") }
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); item.grant() },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text("Grant") }
            }
        }
    }
}

private fun openAppInfo(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** UX2: the one-time hint after setup. Any tap dismisses it. */
@Composable
private fun GestureHintContent(onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.9f)).clickable(onClickLabel = "Dismiss", onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            GestureDemos()
            Text("Tap to continue", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** UX17: what changed in this release, shown once after an update (never on a first install). */
@Composable
fun WhatsNewDialog(onOpenSetup: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("What's new in Perch") },
        text = {
            Text(
                WHATS_NEW.joinToString("\n") { "•  $it" },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
        dismissButton = { TextButton(onClick = onOpenSetup) { Text("Open setup checklist") } },
    )
}

/** Release notes for the current versionCode. Update with each release that has user-visible changes. */
private val WHATS_NEW = listOf(
    "A setup checklist for alarms, music and photos (Settings > Setup checklist).",
    "Settings regrouped: Display, Pages, Alarms & reliability, then the rest. Hide pages you don't use.",
    "Safer alarms: Test sound, a warning when an alarm would be silent, and fixes so alarms ring on time.",
    "Photos copied from Google Photos are now encrypted on this phone.",
)

