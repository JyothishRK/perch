package com.perch.app

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.perch.core.settings.KeepScreenOn
import com.perch.core.settings.SettingsRepository
import com.perch.core.time.rememberIs24Hour
import com.perch.core.time.rememberTimeFormatter
import com.perch.core.ui.PageScaffold
import com.perch.core.ui.alarmSoundTitle
import com.perch.core.ui.perchSwitchColors
import com.perch.core.ui.rememberAlarmSoundPicker
import com.perch.photos.PhotoSettingsSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime
import kotlin.math.roundToInt

/** Opened by long-press, never a pager page. Landscape: one scrollable column, sections in order. */
@Composable
fun SettingsScreen(scrollToReliability: Boolean = false, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val vm: SettingsViewModel = hiltViewModel()
    val state by vm.state.collectAsStateWithLifecycle()

    PageScaffold(showCornerClock = false) {
        // Centred and capped so lines stay readable on tablets.
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 760.dp)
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
            ScreenSection(state.keepScreenOn, vm::setKeepScreenOn)
            NightDimSection(state, vm)
            val reliability = remember { BringIntoViewRequester() }
            Box(Modifier.bringIntoViewRequester(reliability)) { ReliabilitySection() }
            LaunchedEffect(scrollToReliability) { if (scrollToReliability) reliability.bringIntoView() }
            BatterySection()
            LogsSection()
            AboutSection()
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
private fun SettingRow(label: String, value: String, enabled: Boolean = true, onClick: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, onClick = onClick) else Modifier)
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
    val title by produceState("…", uri) {
        value = withContext(Dispatchers.IO) { alarmSoundTitle(context, uri, "Phone default") }
    }
    val pick = rememberAlarmSoundPicker(uri, onChange)

    SettingRow("Alarm sound", title, onClick = pick)
}

@Composable
private fun ScreenSection(mode: KeepScreenOn, onChange: (KeepScreenOn) -> Unit) {
    SettingsSection("Screen") {
        SettingRow(
            "Keep screen on",
            if (mode == KeepScreenOn.ALWAYS) "Always" else "Only while charging",
        ) { onChange(if (mode == KeepScreenOn.ALWAYS) KeepScreenOn.WHEN_CHARGING else KeepScreenOn.ALWAYS) }
    }
}

private enum class NightEdit { START, END }

@Composable
private fun NightDimSection(state: SettingsState, vm: SettingsViewModel) {
    var editing by remember { mutableStateOf<NightEdit?>(null) }
    val is24 = rememberIs24Hour()
    val fmt = rememberTimeFormatter(amPm = true)

    SettingsSection("Night dimming") {
        // The whole row is one switch for touch and TalkBack ("Dim at night, switch, on").
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = state.nightDimEnabled, role = Role.Switch, onValueChange = vm::setNightDimEnabled)
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Dim at night", style = MaterialTheme.typography.bodyLarge)
            Switch(checked = state.nightDimEnabled, onCheckedChange = null, colors = perchSwitchColors())
        }
        SettingRow("Dim from", fmt.format(state.nightStart), enabled = state.nightDimEnabled) { editing = NightEdit.START }
        SettingRow("Dim until", fmt.format(state.nightEnd), enabled = state.nightDimEnabled) { editing = NightEdit.END }
        if (state.nightDimEnabled && state.nightStart == state.nightEnd) {
            Text(
                "Start and end are the same time, so dimming never turns on.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        // Local while dragging; saved once on release so DataStore isn't written on every frame.
        var level by remember(state.nightBrightness) { mutableFloatStateOf(state.nightBrightness) }
        Text(
            "Night brightness  ${(level * 100).roundToInt()}%",
            style = MaterialTheme.typography.bodyLarge,
            color = if (state.nightDimEnabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = level,
            onValueChange = { level = it },
            onValueChangeFinished = { vm.setNightBrightness(level) },
            valueRange = SettingsRepository.NIGHT_BRIGHTNESS_RANGE,
            enabled = state.nightDimEnabled,
            modifier = Modifier.semantics { contentDescription = "Night brightness" },
        )
    }

    editing?.let { which ->
        TimeDialog(
            title = if (which == NightEdit.START) "Dim from" else "Dim until",
            initial = if (which == NightEdit.START) state.nightStart else state.nightEnd,
            is24Hour = is24,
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
                startFirst(
                    context,
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:${context.packageName}".toUri()),
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
                    appDetailsIntent(context),
                )
            }) { Text("Allow unrestricted battery") }
        }
    }
}

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    SettingsSection("About") { SettingRow("Version", version, onClick = null) }
}

/** C1: OEM background killers (ColorOS, MIUI, One UI) can stop alarms after a reboot or a swipe-away. */
@Composable
private fun ReliabilitySection() {
    val context = LocalContext.current
    val maker = Build.MANUFACTURER
    val screens = remember(maker) { reliabilityScreens(maker) }
    SettingsSection("Keep alarms reliable") {
        Text(
            if (screens.isEmpty()) {
                "Some phones stop apps in the background, which can keep alarms from ringing. Check that Perch can run without battery limits."
            } else {
                "Your phone may stop Perch in the background, so alarms might not ring after a restart. Allow these for Perch:"
            },
            style = MaterialTheme.typography.bodyLarge,
        )
        if (isColorOs(maker)) {
            Text(
                // realme UI blocks other apps from its auto-launch screen, so these buttons often land on App info.
                "If a button opens App info, tap Battery usage and turn on Allow auto launch and Allow background activity. " +
                    "Also lock Perch in Recent apps; swiping it away stops its alarms on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            screens.forEach { screen ->
                OutlinedButton(onClick = {
                    val vendorIntents = screen.components.map { (pkg, cls) -> Intent().setClassName(pkg, cls) }
                    startFirst(context, *vendorIntents.toTypedArray(), appDetailsIntent(context))
                }) { Text(screen.label) }
            }
            OutlinedButton(onClick = { startFirst(context, appDetailsIntent(context)) }) { Text("App info") }
        }
        TextButton(onClick = {
            startFirst(context, Intent(Intent.ACTION_VIEW, dontKillMyAppUrl(maker).toUri()))
        }) { Text("More help for your phone (dontkillmyapp.com)") }
    }
}

private fun appDetailsIntent(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())

/** Starts the first intent the device accepts; OEM builds often lack or block some settings screens. */
private fun startFirst(context: Context, vararg intents: Intent): Boolean = intents.any { intent ->
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { PerchLog.w("Settings", "can't open ${intent.component ?: intent.action}", it) }
        .isSuccess
}

@Composable
private fun LogsSection() {
    val context = LocalContext.current
    var showLogs by rememberSaveable { mutableStateOf(false) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    // Reload whenever the viewer is shown, including after the activity is recreated with it open.
    LaunchedEffect(showLogs) { if (showLogs) lines = PerchLog.entries() }

    SettingsSection("Logs") {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { showLogs = !showLogs }) { Text(if (showLogs) "Hide logs" else "View logs") }
            // PerchLog already redacts secrets; the share sheet lets the user pick where it goes.
            OutlinedButton(onClick = {
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "Perch logs")
                    .putExtra(Intent.EXTRA_TEXT, PerchLog.entries().joinToString("\n"))
                runCatching { context.startActivity(Intent.createChooser(send, "Share logs")) }
            }) { Text("Share") }
        }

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
