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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.PageScaffold
import kotlinx.coroutines.delay
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.time.format.TextStyle as DayStyle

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
        Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp)) {
            val notices = Modifier.padding(end = 110.dp, bottom = 8.dp) // keep clear of the corner clock
            ringing?.let { ring ->
                Notice("Ringing: ${ring.label}", notices) {
                    TextButton(onClick = { RingService.snooze(context) }) { Text("Snooze") }
                    Button(onClick = { RingService.stop(context) }) { Text("Stop") }
                }
            }
            missing.forEach { m ->
                Notice(m.message, notices) {
                    TextButton(onClick = { context.openSettings(m.fixIntent(context)) }) { Text("Fix") }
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
                    onReset = vm::resetTimer,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
                Spacer(Modifier.width(28.dp))
                AlarmsPane(
                    alarms = alarms,
                    onAdd = { addingAlarm = true },
                    onEdit = { editing = it },
                    onToggle = { a, on ->
                        if (on) askPermissions()
                        vm.saveAlarm(a.copy(enabled = on))
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }

    if (addingAlarm || editing != null) {
        AlarmDialog(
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
            onDismiss = {
                addingAlarm = false
                editing = null
            },
        )
    }
    if (customTimer) {
        CustomTimerDialog(
            onStart = { label, minutes ->
                askPermissions()
                vm.startTimer(label, minutes)
                customTimer = false
            },
            onDismiss = { customTimer = false },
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
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun TimerPane(
    timer: TimerEntity?,
    onQuick: (String, Int) -> Unit,
    onCustom: () -> Unit,
    onStartPause: () -> Unit,
    onReset: () -> Unit,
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
    val ringColor = MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.surface

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Box(Modifier.weight(1f, fill = false).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 10.dp.toPx()
                inset(stroke / 2) {
                    drawArc(track, 0f, 360f, useCenter = false, style = Stroke(stroke))
                    drawArc(ringColor, -90f, 360f * fraction, useCenter = false, style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(timer?.label ?: DEFAULT_LABEL, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    formatDuration(remaining),
                    style = NumeralStyle.copy(fontSize = if (remaining >= 3_600_000) 40.sp else 56.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text("of ${formatDuration(total)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val h = Modifier.height(52.dp)
            OutlinedButton(onClick = { onQuick("Timer", 5) }, h) { Text("5") }
            OutlinedButton(onClick = { onQuick(DEFAULT_LABEL, 25) }, h) { Text("25 Focus") }
            OutlinedButton(onClick = { onQuick("Timer", 50) }, h) { Text("50") }
            OutlinedButton(onClick = onCustom, h) { Text("+") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val h = Modifier.height(56.dp).width(140.dp)
            Button(onClick = onStartPause, h) { Text(if (running) "Pause" else if (timer != null) "Resume" else "Start") }
            OutlinedButton(onClick = onReset, h, enabled = timer != null) { Text("Reset") }
        }
    }
}

@Composable
private fun AlarmsPane(
    alarms: List<AlarmEntity>,
    onAdd: () -> Unit,
    onEdit: (AlarmEntity) -> Unit,
    onToggle: (AlarmEntity, Boolean) -> Unit,
    modifier: Modifier,
) {
    val is24h = DateFormat.is24HourFormat(LocalContext.current)
    val locale = LocalConfiguration.current.locales[0]
    val fmt = remember(is24h, locale) { DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", locale) }
    Column(modifier) {
        Row(Modifier.padding(end = 110.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Alarms", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = onAdd) { Text("+ Add") }
        }
        if (alarms.isEmpty()) {
            Text("No alarms", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(alarms, key = { it.id }) { a ->
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surface)
                        .clickable { onEdit(a) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            LocalTime.of(a.hour, a.minute).format(fmt),
                            style = NumeralStyle.copy(fontSize = 36.sp),
                            color = if (a.enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            listOf(a.label, daysText(a.days, locale)).filter { it.isNotBlank() }.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = a.enabled, onCheckedChange = { onToggle(a, it) })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmDialog(initial: AlarmEntity?, onSave: (AlarmEntity) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initial?.hour ?: 7, initial?.minute ?: 0, DateFormat.is24HourFormat(LocalContext.current))
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    var days by remember { mutableStateOf(daysOf(initial?.days ?: 0)) }
    val locale = LocalConfiguration.current.locales[0]
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val base = initial ?: AlarmEntity(hour = 0, minute = 0)
                onSave(base.copy(hour = state.hour, minute = state.minute, label = label.trim(), days = maskOf(days), enabled = true))
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (initial != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeInput(state)
                OutlinedTextField(label, { label = it }, label = { Text("Label") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    DayOfWeek.entries.forEach { d ->
                        FilterChip(
                            selected = d in days,
                            onClick = { days = if (d in days) days - d else days + d },
                            label = { Text(d.getDisplayName(DayStyle.NARROW, locale)) },
                        )
                    }
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomTimerDialog(onStart: (String, Int) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(0, 10, is24Hour = true) // read as hours : minutes
    var label by remember { mutableStateOf("Timer") }
    val minutes = state.hour * 60 + state.minute
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom timer (hours : minutes)") },
        confirmButton = {
            TextButton(onClick = { onStart(label.trim().ifBlank { "Timer" }, minutes) }, enabled = minutes > 0) { Text("Start") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeInput(state)
                OutlinedTextField(label, { label = it }, label = { Text("Label") }, singleLine = true)
            }
        },
    )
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

private fun daysText(mask: Int, locale: Locale): String = when (mask) {
    0 -> "Once"
    0b1111111 -> "Every day"
    0b0011111 -> "Weekdays"
    0b1100000 -> "Weekends"
    else -> daysOf(mask).sorted().joinToString(" ") { it.getDisplayName(DayStyle.SHORT, locale) }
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
