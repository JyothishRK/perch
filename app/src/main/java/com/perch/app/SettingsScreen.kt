package com.perch.app

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.perch.app.settings.SettingsState
import com.perch.app.settings.SettingsViewModel
import com.perch.claude.ClaudeSettingsSection
import com.perch.core.log.PerchLog
import com.perch.core.settings.KeepScreenOn
import com.perch.core.settings.TimeFormatPref
import com.perch.core.pages.Page

import com.perch.media.LITE_MUSIC_MESSAGE
import com.perch.media.NOTIFICATION_ACCESS_DISCLOSURE
import com.perch.media.hasNotificationAccess
import com.perch.media.isMusicAvailable
import com.perch.media.openNotificationAccessSettings

import com.perch.core.settings.SettingsRepository
import com.perch.core.time.rememberIs24Hour
import com.perch.core.time.rememberTimeFormatter
import com.perch.core.ui.PageScaffold
import com.perch.core.ui.alarmSoundTitle
import com.perch.core.ui.perchSwitchColors
import com.perch.core.ui.rememberAlarmSoundPicker
import com.perch.photos.PhotoSettingsSection
import com.perch.timer.Missing
import com.perch.timer.isAggressiveOem
import com.perch.timer.isOemStepConfirmed
import com.perch.timer.missingPermissions
import com.perch.timer.setOemStepConfirmed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime
import kotlin.math.roundToInt

/** Opened by long-press, never a pager page. Landscape: one scrollable column, sections in order. */
@Composable
fun SettingsScreen(scrollToReliability: Boolean = false, onOpenSetup: () -> Unit = {}, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val vm: SettingsViewModel = hiltViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    var showLicences by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState() // kept while the licences replace the list

    PageScaffold(showCornerClock = false) {
        if (showLicences) {
            LicencesSheet(onClose = { showLicences = false })
            return@PageScaffold
        }
        // Centred and capped so lines stay readable on tablets.
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .wrapContentWidth(Alignment.CenterHorizontally)
                .widthIn(max = 760.dp)
                .padding(horizontal = 24.dp, vertical = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("← Back") }
                Spacer(Modifier.width(12.dp))
                Text("Settings", style = MaterialTheme.typography.headlineMedium)
            }

            // UX7: everyday settings first, accounts and diagnostics last.
            SettingsSection("Display") {
                NightDimRows(state, vm)
                KeepScreenOnRow(state.keepScreenOn, vm::setKeepScreenOn)
                SettingRow("Clock format", timeFormatLabel(state.timeFormat)) { vm.setTimeFormat(nextTimeFormat(state.timeFormat)) }
            }
            SettingsSection("Pages") { PagesRows(state, vm) }
            val reliability = remember { BringIntoViewRequester() }
            SettingsSection("Alarms & reliability", Modifier.bringIntoViewRequester(reliability)) {
                SettingRow("Setup checklist", "Open", onClick = onOpenSetup)
                AlarmSoundRow(state.alarmSoundUri, onChange = vm::setAlarmSoundUri)

                ReliabilityRows()
            }
            LaunchedEffect(scrollToReliability) { if (scrollToReliability) reliability.bringIntoView() }
            SettingsSection("Music") { MusicRows() }
            SettingsSection("Photos") { PhotoSettingsSection() }
            SettingsSection("Claude") { ClaudeSettingsSection() }
            LogsSection()
            AboutSection(onShowLicences = { showLicences = true })
        }

    }
}

@Composable
private fun SettingsSection(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

/** A sub-heading inside a section. */
@Composable
private fun SubHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
}

/** UX10: show or hide each page (the Clock always shows) and the idle return to the Clock. */
@Composable
private fun PagesRows(state: SettingsState, vm: SettingsViewModel) {
    SettingRow("Clock", "Always shown", onClick = null)
    Page.entries.filter { it != Page.CLOCK }.forEach { page ->
        val shown = page !in state.hiddenPages
        val needsClaude = page == Page.CLAUDE && !state.claudeEnabled
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(value = shown, role = Role.Switch, onValueChange = { vm.setPageHidden(page, !it) }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(pageLabel(page), style = MaterialTheme.typography.bodyLarge)
                if (needsClaude && shown) Text(
                    "Shows once Claude is connected and Show Claude usage is on.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = shown, onCheckedChange = null, colors = perchSwitchColors())
        }
    }
    SettingRow("Return to Clock after idle", idleLabel(state.idleReturnMin)) { vm.setIdleReturnMin(nextIdleReturn(state.idleReturnMin)) }
}

private fun pageLabel(p: Page) = when (p) {
    Page.CLOCK -> "Clock"
    Page.TIMER -> "Timer and alarms"
    Page.MEDIA -> "Music"
    Page.CLAUDE -> "Claude usage"
    Page.PHOTOS -> "Photos"
}

private fun idleLabel(min: Int) = if (min <= 0) "Off" else "After $min min"

/** Off, 5, 15, 30 min, then Off again. */
internal fun nextIdleReturn(min: Int): Int {
    val choices = SettingsRepository.IDLE_RETURN_CHOICES
    return choices[(choices.indexOf(min).coerceAtLeast(0) + 1) % choices.size]
}

private fun timeFormatLabel(f: TimeFormatPref) = when (f) {
    TimeFormatPref.SYSTEM -> "System"
    TimeFormatPref.H12 -> "12-hour"
    TimeFormatPref.H24 -> "24-hour"
}

/** Tapping the row steps System, 12-hour, 24-hour, like the other one-row choices here. */
internal fun nextTimeFormat(f: TimeFormatPref) = TimeFormatPref.entries[(f.ordinal + 1) % TimeFormatPref.entries.size]

@Composable
private fun SettingRow(label: String, value: String, enabled: Boolean = true, onClick: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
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
private fun AlarmSoundRow(uri: String?, onChange: (String?) -> Unit) {
    val context = LocalContext.current
    val title by produceState("…", uri) {
        value = withContext(Dispatchers.IO) { alarmSoundTitle(context, uri, "Phone default") }
    }
    val pick = rememberAlarmSoundPicker(uri, onChange)

    SettingRow("Alarm sound", title, onClick = pick)
}

@Composable
private fun KeepScreenOnRow(mode: KeepScreenOn, onChange: (KeepScreenOn) -> Unit) {
    SettingRow(
        "Keep screen on",
        if (mode == KeepScreenOn.ALWAYS) "Always" else "Only while charging",
    ) { onChange(if (mode == KeepScreenOn.ALWAYS) KeepScreenOn.WHEN_CHARGING else KeepScreenOn.ALWAYS) }
}

/** Notification access for the Music page, with the PL3 disclosure before the system screen. */
@Composable
private fun MusicRows() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf<Boolean?>(null) }
    LifecycleResumeEffect(Unit) {
        granted = hasNotificationAccess(context)
        onPauseOrDispose {}
    }
    var disclose by rememberSaveable { mutableStateOf(false) }
    val musicAvailable = remember { isMusicAvailable(context) }
    if (!musicAvailable) {
        Text(LITE_MUSIC_MESSAGE, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val ok = granted ?: return
    StatusRow("Notification access (shows what's playing)", ok, if (ok) "On" else "Allow") { disclose = true }
    if (disclose) AlertDialog(
        onDismissRequest = { disclose = false },
        title = { Text("Notification access") },
        text = { Text(NOTIFICATION_ACCESS_DISCLOSURE) },
        confirmButton = { TextButton({ disclose = false; openNotificationAccessSettings(context) }) { Text("Continue") } },
        dismissButton = { TextButton({ disclose = false }) { Text("Not now") } },
    )
}

private enum class NightEdit { START, END }

@Composable
private fun NightDimRows(state: SettingsState, vm: SettingsViewModel) {
    var editing by remember { mutableStateOf<NightEdit?>(null) }
    val is24 = rememberIs24Hour()
    val fmt = rememberTimeFormatter(amPm = true)

    run {
        // The whole row is one switch for touch and TalkBack ("Dim at night, switch, on").
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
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

/** D6: the owner has not chosen a privacy policy URL yet. The "Privacy policy" row appears once this is set. */
private const val PRIVACY_POLICY_URL = ""

@Composable
private fun AboutSection(onShowLicences: () -> Unit) {
    val context = LocalContext.current
    val version by produceState("…") {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                "${info.versionName} (${info.longVersionCode})"
            }.getOrNull() ?: "?"
        }
    }
    SettingsSection("About & privacy") {
        SettingRow("Version", version, onClick = null)
        SettingRow("Open-source licences", "View", onClick = onShowLicences)
        if (PRIVACY_POLICY_URL.isNotBlank()) SettingRow("Privacy policy", "Open") {
            startFirst(context, Intent(Intent.ACTION_VIEW, PRIVACY_POLICY_URL.toUri()))
        }
        Text(
            "Perch is not affiliated with Apple or Anthropic.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

}

/** UX11: full-width, over Settings (not a narrow dialog): the notices, then the OFL text in full. */
@Composable
private fun LicencesSheet(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val text by produceState("…") {
        value = withContext(Dispatchers.IO) {
            LICENCE_FILES.joinToString("\n\n") { name ->
                runCatching { context.assets.open("licenses/$name").bufferedReader().use { it.readText() } }
                    .getOrElse { "($name is missing)" }
            }
        }
    }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(horizontal = 24.dp, vertical = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("← Back") }
            Spacer(Modifier.width(12.dp))
            Text("Open-source licences", style = MaterialTheme.typography.headlineMedium)
        }
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp),
        )
    }
}


private val LICENCE_FILES = listOf("THIRD_PARTY_NOTICES.txt", "OFL.txt")

/**
 * C1: everything that can stop an alarm, each with a live status and a button to the right screen.
 * Android can't report a maker's auto-launch switch (realme, Xiaomi...), so the user confirms that one.
 */
@Composable
private fun ReliabilityRows() {
    val context = LocalContext.current
    val maker = Build.MANUFACTURER
    val screens = remember(maker) { reliabilityScreens(maker) }
    val oem = remember(maker) { isAggressiveOem(maker) }
    // M7: the checks are binder calls and a SharedPreferences load, so they run on IO, never in composition.
    var checks by remember { mutableStateOf<Pair<List<Missing>, Boolean>?>(null) }
    val scope = rememberCoroutineScope()
    val reload = {
        scope.launch { checks = withContext(Dispatchers.IO) { missingPermissions(context) to isOemStepConfirmed(context) } }
    }
    LifecycleResumeEffect(Unit) {
        val job = reload()
        onPauseOrDispose { job.cancel() }
    }
    val setOemConfirmed = { confirmed: Boolean ->
        scope.launch {
            withContext(Dispatchers.IO) { setOemStepConfirmed(context, confirmed) }
            reload()
        }
    }
    val (missing, oemConfirmed) = checks ?: return // first resume reloads within a frame or two
    val allSet = missing.isEmpty() && (!oem || oemConfirmed)

    run {
        SubHeading("Keep alarms reliable")
        Text(
            if (allSet) "All set. Alarms should ring on time, even after a restart." else "Perch needs these to ring on time, even after a restart:",
            style = MaterialTheme.typography.bodyLarge,
        )
        Missing.entries.forEach { m ->
            val ok = m !in missing
            StatusRow(m.label, ok, if (ok) "On" else m.action) {
                m.fix(context)
                reload() // Turn up changes the volume in place, with no resume
            }
        }
        if (oem) {
            StatusRow(
                "Auto launch and background activity",
                oemConfirmed,
                if (oemConfirmed) "Turned on" else "Phone maker setting, check below",
                onFix = null,
            )
            Text(
                if (isColorOs(maker)) {
                    // realme UI blocks other apps from its auto-launch screen, so these buttons often land on App info.
                    "Open App info › Battery usage, then turn on Allow auto launch and Allow background activity. " +
                        "Also lock Perch in Recent apps; swiping it away can stop its alarms."
                } else {
                    "Your phone maker adds its own switch that can stop Perch in the background. Allow Perch to start automatically and run in the background."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // realme UI blocks these vendor screens for other apps, so its buttons would all land on App info.
                if (!isColorOs(maker)) screens.forEach { screen ->
                    OutlinedButton(onClick = {
                        val vendorIntents = screen.components.map { (pkg, cls) -> Intent().setClassName(pkg, cls) }
                        startFirst(context, *vendorIntents.toTypedArray(), appDetailsIntent(context))
                    }) { Text(screen.label) }
                }
                OutlinedButton(onClick = { startFirst(context, appDetailsIntent(context)) }) { Text("Open App info") }
                if (oemConfirmed) {
                    TextButton(onClick = { setOemConfirmed(false) }) { Text("Not done yet") }
                } else {
                    Button(onClick = { setOemConfirmed(true) }) { Text("I've turned these on") }
                }
            }
            TextButton(onClick = {
                startFirst(context, Intent(Intent.ACTION_VIEW, dontKillMyAppUrl(maker).toUri()))
            }) { Text("More help for your phone (dontkillmyapp.com)") }
        }
    }
}

/** One check: a mark, its name, and either its state or a button that fixes it. */
@Composable
private fun StatusRow(label: String, ok: Boolean, trailing: String, onFix: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (ok) "✓" else "!",
            style = MaterialTheme.typography.titleMedium,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.width(28.dp).semantics { contentDescription = if (ok) "Done" else "Needs attention" },
        )
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (!ok && onFix != null) {
            OutlinedButton(onClick = onFix) { Text(trailing) }
        } else {
            Text(trailing, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
