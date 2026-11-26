package com.perch.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.app.settings.SettingsState
import com.perch.app.settings.SettingsViewModel
import com.perch.claude.ClaudeSettingsSection
import com.perch.core.log.PerchLog
import com.perch.core.ui.PageScaffold
import com.perch.photos.PhotoSettingsSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime

/** Opened by long-press, never a pager page. Landscape: one scrollable column, sections in order. */
@Composable
fun SettingsScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val vm: SettingsViewModel = hiltViewModel()
    val state by vm.state.collectAsStateWithLifecycle()

    PageScaffold(showCornerClock = false) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("← Back") }
                Spacer(Modifier.width(12.dp))
                Text("Settings", style = MaterialTheme.typography.headlineMedium)
            }

            SettingsSection("Claude") { ClaudeSettingsSection() }
            SettingsSection("Photos") { PhotoSettingsSection() }
            AlarmSoundSection(state.alarmSoundUri, onChange = vm::setAlarmSoundUri)
            NightDimSection(state, vm)
            BatterySection()
            LogsSection()
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
private fun SettingRow(label: String, value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AlarmSoundSection(uri: String?, onChange: (String?) -> Unit) {
    val context = LocalContext.current
    val defaultUri = remember { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) }
    val title by produceState("…", uri) {
        value = withContext(Dispatchers.IO) { alarmTitle(context, uri) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        @Suppress("DEPRECATION")
        val picked = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            ?: return@rememberLauncherForActivityResult
        onChange(if (picked.toString() == defaultUri.toString()) null else picked.toString())
    }

    SettingRow("Alarm sound", title) {
        picker.launch(
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, defaultUri)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, uri?.let(Uri::parse) ?: defaultUri)
            },
        )
    }
}

/** null = system default; the label then names the default ringtone. */
private fun alarmTitle(context: Context, uri: String?): String {
    val defaultUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    val title = RingtoneManager.getRingtone(context, uri?.let(Uri::parse) ?: defaultUri)?.getTitle(context) ?: "Unknown"
    return if (uri == null) "Phone default ($title)" else title
}

private enum class NightEdit { START, END }

@Composable
private fun NightDimSection(state: SettingsState, vm: SettingsViewModel) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<NightEdit?>(null) }

    SettingsSection("Night dimming") {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Dim at night", style = MaterialTheme.typography.bodyLarge)
            Switch(checked = state.nightDimEnabled, onCheckedChange = { vm.setNightDimEnabled(it) })
        }
        SettingRow("Dim from", state.nightStart.hhmm(), enabled = state.nightDimEnabled) { editing = NightEdit.START }
        SettingRow("Dim until", state.nightEnd.hhmm(), enabled = state.nightDimEnabled) { editing = NightEdit.END }
    }

    editing?.let { which ->
        TimeDialog(
            title = if (which == NightEdit.START) "Dim from" else "Dim until",
            initial = if (which == NightEdit.START) state.nightStart else state.nightEnd,
            is24Hour = DateFormat.is24HourFormat(context),
            onDismiss = { editing = null },
            onConfirm = { time ->
                if (which == NightEdit.START) vm.setNightStart(time) else vm.setNightEnd(time)
                editing = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    title: String,
    initial: LocalTime,
    is24Hour: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (LocalTime) -> Unit,
) {
    val timeState = rememberTimePickerState(initial.hour, initial.minute, is24Hour)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = timeState) },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(timeState.hour, timeState.minute)) }) { Text("Set") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun LocalTime.hhmm(): String = "%02d:%02d".format(hour, minute)

@Composable
private fun BatterySection() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val powerManager = remember { context.getSystemService(PowerManager::class.java) }
    var exempt by remember { mutableStateOf(powerManager.isIgnoringBatteryOptimizations(context.packageName)) }

    // Re-check on every resume, so the status updates after the system dialog returns.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exempt = powerManager.isIgnoringBatteryOptimizations(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SettingsSection("Battery") {
        Text(
            if (exempt) {
                "Unrestricted. Battery optimisation will not delay alarms or photos."
            } else {
                "Battery optimisation may delay alarms and the photo frame in the background."
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        if (!exempt) {
            Button(onClick = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${context.packageName}"),
                    ),
                )
            }) { Text("Allow unrestricted battery") }
        }
    }
}

@Composable
private fun LogsSection() {
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var lines by remember { mutableStateOf(emptyList<String>()) }

    SettingsSection("Logs") {
        Button(onClick = {
            showLogs = !showLogs
            lines = PerchLog.entries()
        }) { Text(if (showLogs) "Hide logs" else "View logs") }

        if (showLogs) {
            val listState = rememberLazyListState()
            LaunchedEffect(lines.size) {
                if (lines.isNotEmpty()) listState.scrollToItem(lines.lastIndex)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(8.dp),
            ) {
                items(lines) { line ->
                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                }
            }
            OutlinedButton(onClick = {
                PerchLog.clear()
                lines = emptyList()
            }) { Text("Clear") }
        }
    }
}
