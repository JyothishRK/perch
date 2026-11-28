package com.perch.timer

import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.PageScaffold
import com.perch.core.ui.TextFontFamily
import com.perch.core.ui.perchSwitchColors
import com.perch.core.time.formatTime
import com.perch.core.time.rememberIs24Hour
import com.perch.core.time.rememberTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormatSymbols

private const val DEFAULT_LABEL = "Focus"
private const val DEFAULT_MINUTES = 25

/** [onOpenSettings] opens Perch's Settings (the reliability banner points there); null opens the system battery screen. */
@Composable
fun TimerPage(onOpenSettings: (() -> Unit)? = null, vm: TimerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current // UX16: primary actions confirm with a tap
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val timer by vm.timer.collectAsStateWithLifecycle()
    val ringing by RingService.current.collectAsStateWithLifecycle()
    val visible by vm.visible.collectAsStateWithLifecycle()
    val defaultSound by vm.defaultSound.collectAsStateWithLifecycle()
    val lastDeleted by vm.lastDeleted.collectAsStateWithLifecycle()
    /** C18: "Alarm in 7 h 23 min" after saving or switching an alarm on. */
    fun confirm(a: AlarmEntity) {
        val now = java.time.ZonedDateTime.now()
        Toast.makeText(context, untilText(now, a.next(now)), Toast.LENGTH_SHORT).show()
    }
    val started = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.STARTED)

    LaunchedEffect(vm) { vm.errors.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } } // M7
    val scope = rememberCoroutineScope()
    // Permissions: re-checked on every resume (the user may come back from Settings).
    var missing by remember { mutableStateOf(emptyList<Missing>()) }
    var reliabilityHint by remember { mutableStateOf(false) }
    var showSetupPrompt by remember { mutableStateOf(false) }
    /** M7: the checks are binder calls and the hint a prefs read from disk, so they run on IO. */
    fun refreshMissing() = scope.launch {
        val (m, hint) = withContext(Dispatchers.IO) { missingPermissions(context) to (isAggressiveOem() && !isOemStepConfirmed(context)) }
        missing = m
        reliabilityHint = hint
    }
    LifecycleResumeEffect(Unit) {
        refreshMissing()
        onPauseOrDispose {}
    }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    var askedFullScreen by rememberSaveable { mutableStateOf(false) }
    var showFullScreenPrompt by remember { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        scope.launch {
            refreshMissing().join()
            if (Missing.FULL_SCREEN in missing && !askedFullScreen) {
                askedFullScreen = true
                showFullScreenPrompt = true
            }
        }
    }
    /** Called on alarm / timer creation: ask once per page session for what's missing. */
    fun askPermissions() {
        val needsRuntime = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsRuntime && !askedNotifications) {
            askedNotifications = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (Missing.FULL_SCREEN in missing && !askedFullScreen) {
            askedFullScreen = true
            showFullScreenPrompt = true
        }
    }

    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    var addingAlarm by remember { mutableStateOf(false) }
    var customTimer by remember { mutableStateOf(false) }

    PageScaffold(showCornerClock = true) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
            val notice = Modifier.padding(end = 110.dp, bottom = 8.dp) // keep clear of the corner clock
            val ring = ringing
            val firstMissing = missing.firstOrNull()
            val hint = reliabilityHint
            val snoozed = alarms.filter { it.snoozeUntil != null }.minByOrNull { it.snoozeUntil!! } // C4
            val timeFmt = rememberTimeFormatter(amPm = true)
            val is24h = rememberIs24Hour()
            if (ring != null) {
                Notice("Ringing: ${ring.displayLabel}", notice) {
                    if (ring.canSnooze) TextButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); RingService.snooze(context) }) { Text("Snooze") }
                    if (ring.hasTimer) TextButton(onClick = { RingService.plusMinute(context) }) { Text("+1 min") }
                    TextButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); RingService.stop(context) }) { Text("Stop") }
                }
            } else if (lastDeleted != null) {
                val d = lastDeleted!!
                Notice("Deleted alarm ${d.label.ifBlank { formatTime(java.time.LocalTime.of(d.hour, d.minute), is24h, amPm = true) }}", notice) {
                    TextButton(onClick = vm::undoDelete) { Text("Undo") }
                }
            } else if (snoozed != null) {
                val until = java.time.Instant.ofEpochMilli(snoozed.snoozeUntil!!).atZone(java.time.ZoneId.systemDefault())
                Notice("Snoozed: ${snoozed.label.ifBlank { "Alarm" }} until ${timeFmt.format(until)}", notice) {
                    TextButton(onClick = { vm.cancelSnooze(snoozed.id) }) { Text("Cancel snooze") }
                }
            } else if (firstMissing != null) {
                Notice(firstMissing.message, notice) {
                    TextButton(onClick = {
                        firstMissing.fix(context)
                        refreshMissing()
                    }) { Text(firstMissing.action) }
                }
            } else if (hint) {
                // C1: this maker's auto-launch switch can't be read, so ask until the user confirms it in Settings or dismisses.
                Notice("This phone can stop Perch in the background. Allow auto launch so alarms ring.", notice) {
                    TextButton(onClick = {
                        onOpenSettings?.invoke() ?: context.openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
                    }) { Text("Set up") }
                    TextButton(onClick = {
                        scope.launch(Dispatchers.IO) { setOemStepConfirmed(context, true) }
                        reliabilityHint = false
                    }) { Text("Dismiss") }
                }
            }
            Row(Modifier.weight(1f)) {
                TimerPane(
                    timer = timer,
                    ticking = visible && started,
                    onQuick = { label, minutes -> haptics.performHapticFeedback(HapticFeedbackType.Confirm); askPermissions(); vm.startTimer(label, minutes) },
                    onCustom = { customTimer = true },
                    onStartPause = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        if (timer == null) {
                            askPermissions()
                            vm.startTimer(DEFAULT_LABEL, DEFAULT_MINUTES)
                        } else {
                            vm.pauseOrResume()
                        }
                    },
                    onCancel = vm::resetTimer,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                Spacer(Modifier.width(24.dp))
                AlarmsPane(
                    alarms = alarms,
                    onAdd = { addingAlarm = true },
                    onEdit = { editing = it },
                    onToggle = { a, on ->
                        if (on) askPermissions()
                        vm.saveAlarm(a.copy(enabled = on))
                        if (on) confirm(a)
                    },
                    onDelete = vm::deleteAlarm,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }

    if (addingAlarm || editing != null) {
        AlarmEditor(
            initial = editing,
            defaultSound = defaultSound,
            onSave = {
                askPermissions()
                vm.saveAlarm(it)
                confirm(it)
                scope.launch {
                    if (withContext(Dispatchers.IO) { takeSetupPrompt(context) }) {
                        refreshMissing().join()
                        showSetupPrompt = true
                    }
                }
                addingAlarm = false
                editing = null
            },
            onDelete = {
                editing?.let(vm::deleteAlarm)
                editing = null
            },
            onCancel = {
                addingAlarm = false
                editing = null
            },
        )
    }
    if (customTimer) {
        CustomTimerEditor(
            onStart = { label, minutes ->
                askPermissions()
                vm.startTimer(label, minutes)
                customTimer = false
            },
            onCancel = { customTimer = false },
        )
    }
    if (showSetupPrompt) {
        val items = missing.map { it.label } + if (reliabilityHint) listOf("Auto launch") else emptyList()
        AlertDialog(
            onDismissRequest = { showSetupPrompt = false },
            title = { Text("Make sure your alarms ring") },
            text = { Text("Perch needs a few phone settings to ring on time, even after a restart. Still to do: ${items.joinToString(", ")}.") },
            confirmButton = {
                TextButton(onClick = {
                    showSetupPrompt = false
                    onOpenSettings?.invoke() ?: missing.firstOrNull()?.fix(context)
                }) { Text("Set up") }
            },
            dismissButton = { TextButton(onClick = { showSetupPrompt = false }) { Text("Later") } },
        )
    } else if (showFullScreenPrompt) {
        AlertDialog(
            onDismissRequest = { showFullScreenPrompt = false },
            title = { Text("Allow full-screen alarms") },
            text = { Text("So alarms and timers can light up the screen over the lock screen, allow Perch to use full-screen notifications.") },
            confirmButton = {
                TextButton(onClick = {
                    showFullScreenPrompt = false
                    Missing.FULL_SCREEN.fix(context)
                }) { Text("Open settings") }
            },
            dismissButton = { TextButton(onClick = { showFullScreenPrompt = false }) { Text("Not now") } },
        )
    }
}

@Composable
private fun Notice(text: String, modifier: Modifier, actions: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun TimerPane(
    timer: TimerEntity?,
    ticking: Boolean,
    onQuick: (String, Int) -> Unit,
    onCustom: () -> Unit,
    onStartPause: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    val running = timer?.endAt != null
    val total = timer?.totalMs ?: DEFAULT_MINUTES * 60_000L
    // Always derived from the stored end time; the loop only refreshes the display, once per shown second (C19).
    // PF-03: read only in the ring's draw lambda and the Countdown leaf, so a tick doesn't recompose the pane.
    val remaining = produceState(timer?.remainingAt(System.currentTimeMillis()) ?: total, timer, ticking) {
        while (ticking && timer?.endAt != null) {
            val r = timer.remainingAt(System.currentTimeMillis())
            value = r
            if (r <= 0) break
            delay(nextSecondDelay(r))
        }
        value = timer?.remainingAt(System.currentTimeMillis()) ?: total
    }
    val colors = MaterialTheme.colorScheme
    val progress = colors.primary
    val track = colors.surface

    // C9: the ring takes what the pane has left beside the two 72 dp buttons (and above the pills).
    BoxWithConstraints(modifier) {
        val pills = if (timer == null) 120.dp else 0.dp // up to two rows of 48 dp pills
        // 176 dp = two 72 dp circle buttons plus two 16 dp gaps
        val ringSize = minOf(maxWidth - 176.dp, maxHeight - pills - 16.dp).coerceIn(120.dp, 320.dp)
        val scale = ringSize / 200.dp
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                CircleButton("Cancel", colors.surface, colors.onBackground, enabled = timer != null, onClick = onCancel)
                Box(Modifier.size(ringSize), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        val stroke = 6.dp.toPx()
                        inset(stroke / 2) {
                            drawArc(track, 0f, 360f, useCenter = false, style = Stroke(stroke))
                            val fraction = if (total > 0) remaining.value.toFloat() / total else 0f
                            drawArc(progress, -90f, 360f * fraction, useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            timer?.label ?: DEFAULT_LABEL,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp),
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Countdown(
                            remaining = { remaining.value },
                            scale = scale,
                            color = when {
                                running -> colors.primary
                                timer != null -> colors.onSurfaceVariant
                                else -> colors.onBackground
                            },
                        )
                        Text("of ${formatDuration(total)}", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                    }
                }
                when {
                    running -> CircleButton("Pause", colors.tertiary.copy(alpha = 0.2f), colors.tertiary, onClick = onStartPause)
                    else -> CircleButton(if (timer != null) "Resume" else "Start", colors.primary.copy(alpha = 0.2f), colors.primary, onClick = onStartPause)
                }
            }
            if (timer == null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Pill("5 min") { onQuick("Timer", 5) }
                    Pill("25 Focus") { onQuick(DEFAULT_LABEL, 25) }
                    Pill("50 min") { onQuick("Timer", 50) }
                    Pill("Custom", onClick = onCustom)
                }
            }
        }
    }
}

/** The ticking time: the only part of the timer pane that recomposes each second (PF-03). */
@Composable
private fun Countdown(remaining: () -> Long, scale: Float, color: Color) {
    val r = remaining()
    val big = r >= 3_600_000
    Text(
        formatDuration(r),
        style = NumeralStyle.copy(
            fontSize = (if (big) 56 else 72).sp * scale,
            lineHeight = (if (big) 64 else 80).sp * scale,
            fontWeight = FontWeight.SemiBold,
        ),
        color = color,
        maxLines = 1,
    )
}

/** Ms until [remainingMs] crosses the next whole second, which is when [formatDuration] (rounding up) changes. */
internal fun nextSecondDelay(remainingMs: Long): Long = (remainingMs - 1) % 1000 + 1

@Composable
private fun CircleButton(text: String, container: Color, content: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(72.dp).alpha(if (enabled) 1f else 0.4f),
        shape = CircleShape,
        color = container,
        contentColor = content,
    ) {
        Box(contentAlignment = Alignment.Center) { Text(text, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
private fun AlarmsPane(
    alarms: List<AlarmEntity>,
    onAdd: () -> Unit,
    onEdit: (AlarmEntity) -> Unit,
    onToggle: (AlarmEntity, Boolean) -> Unit,
    onDelete: (AlarmEntity) -> Unit,
    modifier: Modifier,
) {
    // Rows are keyed, so a new alarm sorted above the first visible row would land off-screen; scroll to it.
    val listState = rememberLazyListState()
    var knownIds by remember { mutableStateOf(alarms.map { it.id }.toSet()) }
    LaunchedEffect(alarms) {
        val added = alarms.indexOfFirst { it.id !in knownIds }
        knownIds = alarms.map { it.id }.toSet()
        if (added >= 0) listState.animateScrollToItem(added)
    }
    Column(modifier) {
        Row(Modifier.padding(end = 110.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Alarms", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Surface(
                onClick = onAdd,
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Add alarm" },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Box(contentAlignment = Alignment.Center) { Text("+", style = MaterialTheme.typography.titleLarge.copy(fontSize = 28.sp)) }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (alarms.isEmpty()) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Text("No alarms", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onAdd, Modifier.height(56.dp)) { Text("Add alarm", style = MaterialTheme.typography.titleMedium) }
            }
            return@Column
        }
        LazyColumn(state = listState, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)) {
            itemsIndexed(alarms, key = { _, a -> a.id }) { i, a ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                AlarmRow(a, onEdit = { onEdit(a) }, onToggle = { onToggle(a, it) }, onDelete = { onDelete(a) })
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlarmRow(a: AlarmEntity, onEdit: () -> Unit, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    val is24h = rememberIs24Hour()
    val locale = LocalConfiguration.current.locales[0]
    val amPm = remember(locale) { DateFormatSymbols.getInstance(locale).amPmStrings }
    var menu by remember { mutableStateOf(false) }
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val timeColor = if (a.enabled) MaterialTheme.colorScheme.primary else grey.copy(alpha = 0.6f)
    val subColor = if (a.enabled) grey else grey.copy(alpha = 0.6f)
    val mm = a.minute.toString().padStart(2, '0')
    val time = if (is24h) {
        buildAnnotatedString { append("${a.hour.toString().padStart(2, '0')}:$mm") }
    } else {
        val (h12, pm) = to12h(a.hour)
        buildAnnotatedString {
            append("$h12:$mm")
            withStyle(SpanStyle(fontFamily = TextFontFamily, fontSize = 20.sp, fontWeight = FontWeight.Normal)) { append(" ${amPm[if (pm) 1 else 0]}") }
        }
    }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 88.dp)
                .consumeDown()
                .combinedClickable(onClickLabel = "Edit alarm", onLongClickLabel = "Delete alarm", onLongClick = { menu = true }, onClick = onEdit)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(time, style = NumeralStyle.copy(fontSize = 48.sp, lineHeight = 52.sp, fontWeight = FontWeight.SemiBold), color = timeColor)
                Text(
                    listOf(a.label, daysText(a.days, locale)).filter { it.isNotBlank() }.joinToString(", "),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                    color = subColor,
                    maxLines = 1,
                )
            }
            // C16: name the switch, not just its state.
            val name = listOf("Alarm ${time.text}", a.label).filter { it.isNotBlank() }.joinToString(", ")
            Switch(
                checked = a.enabled,
                onCheckedChange = onToggle,
                colors = perchSwitchColors(),
                modifier = Modifier.semantics { contentDescription = name },
            )
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Delete alarm", color = MaterialTheme.colorScheme.error) },
                onClick = {
                    menu = false
                    onDelete()
                },
            )
        }
    }
}

/**
 * Consumes the down after the row's own clickable has seen it (this modifier is outside it), so the
 * pager's detectTapGestures long-press (opens Settings) skips the gesture. Scroll and pager drags read
 * downs with requireUnconsumed = false, so vertical scroll and page swipes still work.
 */
private fun Modifier.consumeDown() = pointerInput(Unit) {
    awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() }
}

/** Rounds up so the display reads 25:00 at start and 00:01 in the last second. */
internal fun formatDuration(ms: Long): String {
    val s = (ms + 999) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

/** Some OEMs lack the specific settings screens; fall back to the app's details page. */
/** C18: "Alarm in 7 h 23 min", "Alarm in 5 min", rounded up to the minute. */
internal fun untilText(from: java.time.ZonedDateTime, to: java.time.ZonedDateTime): String {
    val min = (java.time.Duration.between(from, to).seconds + 59) / 60
    return when {
        min < 1 -> "Alarm in less than 1 min"
        min < 60 -> "Alarm in $min min"
        min % 60 == 0L -> "Alarm in ${min / 60} h"
        else -> "Alarm in ${min / 60} h ${min % 60} min"
    }
}
