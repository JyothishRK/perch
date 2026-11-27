package com.perch.timer

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.PageScaffold
import com.perch.core.ui.TextFontFamily
import com.perch.core.ui.perchSwitchColors
import com.perch.core.time.rememberTimeFormatter
import kotlinx.coroutines.delay
import java.text.DateFormatSymbols

private const val DEFAULT_LABEL = "Focus"
private const val DEFAULT_MINUTES = 25

@Composable
fun TimerPage(vm: TimerViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val timer by vm.timer.collectAsStateWithLifecycle()
    val ringing by RingService.current.collectAsStateWithLifecycle()

    // Permissions: re-checked on every resume (the user may come back from Settings).
    var missing by remember { mutableStateOf(missingPermissions(context)) }
    LifecycleResumeEffect(Unit) {
        missing = missingPermissions(context)
        onPauseOrDispose {}
    }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    var askedFullScreen by rememberSaveable { mutableStateOf(false) }
    var showFullScreenPrompt by remember { mutableStateOf(false) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        missing = missingPermissions(context)
        if (Missing.FULL_SCREEN in missing && !askedFullScreen) {
            askedFullScreen = true
            showFullScreenPrompt = true
        }
    }
    /** Called on alarm / timer creation: ask once per page session for what's missing. */
    fun askPermissions() {
        val needsRuntime = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsRuntime && !askedNotifications) {
            askedNotifications = true
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (Missing.FULL_SCREEN in missingPermissions(context) && !askedFullScreen) {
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
            val snoozed = alarms.filter { it.snoozeUntil != null }.minByOrNull { it.snoozeUntil!! } // C4
            val timeFmt = rememberTimeFormatter(amPm = true)
            if (ring != null) {
                Notice("Ringing: ${ring.displayLabel}", notice) {
                    if (ring.canSnooze) TextButton(onClick = { RingService.snooze(context) }) { Text("Snooze") }
                    if (ring.hasTimer) TextButton(onClick = { RingService.plusMinute(context) }) { Text("+1 min") }
                    TextButton(onClick = { RingService.stop(context) }) { Text("Stop") }
                }
            } else if (snoozed != null) {
                val until = java.time.Instant.ofEpochMilli(snoozed.snoozeUntil!!).atZone(java.time.ZoneId.systemDefault())
                Notice("Snoozed: ${snoozed.label.ifBlank { "Alarm" }} until ${timeFmt.format(until)}", notice) {
                    TextButton(onClick = { vm.cancelSnooze(snoozed.id) }) { Text("Cancel snooze") }
                }
            } else if (firstMissing != null) {
                Notice(firstMissing.message, notice) {
                    TextButton(onClick = { context.openSettings(firstMissing.fixIntent(context)) }) { Text("Fix") }
                }
            }
            Row(Modifier.weight(1f)) {
                TimerPane(
                    timer = timer,
                    onQuick = { label, minutes -> askPermissions(); vm.startTimer(label, minutes) },
                    onCustom = { customTimer = true },
                    onStartPause = {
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
            onSave = {
                askPermissions()
                vm.saveAlarm(it)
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
    if (showFullScreenPrompt) {
        AlertDialog(
            onDismissRequest = { showFullScreenPrompt = false },
            title = { Text("Allow full-screen alarms") },
            text = { Text("So alarms and timers can light up the screen over the lock screen, allow Perch to use full-screen notifications.") },
            confirmButton = {
                TextButton(onClick = {
                    showFullScreenPrompt = false
                    context.openSettings(Missing.FULL_SCREEN.fixIntent(context))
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
    onQuick: (String, Int) -> Unit,
    onCustom: () -> Unit,
    onStartPause: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    val running = timer?.endAt != null
    val total = timer?.totalMs ?: DEFAULT_MINUTES * 60_000L
    // Always derived from the stored end time; the loop only refreshes the display.
    val remaining by produceState(timer?.remainingAt(System.currentTimeMillis()) ?: total, timer) {
        while (timer?.endAt != null) {
            value = timer.remainingAt(System.currentTimeMillis())
            delay(200)
        }
        value = timer?.remainingAt(System.currentTimeMillis()) ?: total
    }
    val fraction = if (total > 0) remaining.toFloat() / total else 0f
    val colors = MaterialTheme.colorScheme
    val progress = colors.primary
    val track = colors.surface

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CircleButton("Cancel", colors.surface, colors.onBackground, enabled = timer != null, onClick = onCancel)
            Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 6.dp.toPx()
                    inset(stroke / 2) {
                        drawArc(track, 0f, 360f, useCenter = false, style = Stroke(stroke))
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
                    val big = remaining >= 3_600_000
                    Text(
                        formatDuration(remaining),
                        style = NumeralStyle.copy(
                            fontSize = if (big) 56.sp else 72.sp,
                            lineHeight = if (big) 64.sp else 80.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("5 min") { onQuick("Timer", 5) }
                Pill("25 Focus") { onQuick(DEFAULT_LABEL, 25) }
                Pill("50 min") { onQuick("Timer", 50) }
                Pill("Custom", onClick = onCustom)
            }
        }
    }
}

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
        LazyColumn(Modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)) {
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
    val is24h = DateFormat.is24HourFormat(LocalContext.current)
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
            Switch(checked = a.enabled, onCheckedChange = onToggle, colors = perchSwitchColors())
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

private enum class Missing(val message: String) {
    NOTIFICATIONS("Notifications are off: alarms can't show Stop / Snooze."),
    FULL_SCREEN("Full-screen alarms are off: alarms only show as a notification."),
    EXACT_ALARMS("Exact alarms are off: alarms may ring late."),
    ;

    @SuppressLint("InlinedApi") // each entry is only listed on the SDK that has its screen
    fun fixIntent(context: Context): Intent = when (this) {
        NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        FULL_SCREEN -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
        EXACT_ALARMS -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
    }
}

private fun missingPermissions(context: Context): List<Missing> = buildList {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) add(Missing.NOTIFICATIONS)
    if (Build.VERSION.SDK_INT >= 34 && !context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
        add(Missing.FULL_SCREEN)
    }
    if (Build.VERSION.SDK_INT >= 31 && !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
        add(Missing.EXACT_ALARMS)
    }
}

/** Rounds up so the display reads 25:00 at start and 00:01 in the last second. */
internal fun formatDuration(ms: Long): String {
    val s = (ms + 999) / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

/** Some OEMs lack the specific settings screens; fall back to the app's details page. */
private fun Context.openSettings(intent: Intent) {
    runCatching { startActivity(intent) }.onFailure {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))) }
    }
}
