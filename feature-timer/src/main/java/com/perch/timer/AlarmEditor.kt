package com.perch.timer

import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.lifecycle.compose.LifecycleResumeEffect

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.perch.core.time.rememberIs24Hour
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.alarmSoundTitle
import com.perch.core.ui.perchSwitchColors
import com.perch.core.ui.rememberAlarmSoundPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormatSymbols
import java.time.DayOfWeek
import java.time.format.TextStyle

/** Full-screen editor window: Cancel / title / confirm bar over a row body. Back = cancel. */
@Composable
internal fun EditorScaffold(
    title: String,
    confirmText: String,
    confirmEnabled: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current // UX16: Save / Start confirm with a tap
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // The dialog is its own window, so the activity's immersive mode doesn't reach it.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(window) {
            window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // UX3: OEMs can leave the bars up (or bring them back on focus); never draw Cancel / Save under them.
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
                Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp)) {
                    TextButton(onClick = onCancel, Modifier.align(Alignment.CenterStart).height(48.dp)) {
                        Text("Cancel", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal))
                    }
                    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.Center))
                    TextButton(onClick = { haptics.performHapticFeedback(HapticFeedbackType.Confirm); onConfirm() }, Modifier.align(Alignment.CenterEnd).height(48.dp), enabled = confirmEnabled) {
                        Text(confirmText, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp), content = content)
            }
        }
    }
}

/** New alarm when [initial] is null: 07:00, once, snooze on, default sound. */
@Composable
internal fun AlarmEditor(
    initial: AlarmEntity?,
    defaultSound: String?,
    onSave: (AlarmEntity) -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    is24h: Boolean = rememberIs24Hour(), // T-22 seam: tests pass it instead of standing up the Hilt ClockTicker
) {
    var hour by remember { mutableIntStateOf(initial?.hour ?: 7) }
    var minute by remember { mutableIntStateOf(initial?.minute ?: 0) }
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    var days by remember { mutableIntStateOf(initial?.days ?: 0) }
    var sound by remember { mutableStateOf(initial?.soundUri) }
    var snooze by remember { mutableStateOf(initial?.snooze ?: true) }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]

    EditorScaffold(
        title = if (initial == null) "Add alarm" else "Edit alarm",
        confirmText = "Save",
        confirmEnabled = true,
        onCancel = onCancel,
        onConfirm = {
            val base = initial ?: AlarmEntity(hour = 0, minute = 0)
            onSave(base.copy(hour = hour, minute = minute, label = label.trim(), days = days, soundUri = sound, snooze = snooze, enabled = true))
        },
    ) {
        // AX-11: a time reads hour then minute in every locale; don't mirror the wheels in RTL.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.weight(0.45f).fillMaxHeight(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (is24h) {
                    Wheel(24, hour, { hour = it }, ::twoDigits, "Hour")
                } else {
                    val (h12, pm) = to12h(hour)
                    Wheel(12, h12 - 1, { hour = to24h(it + 1, pm) }, { "${it + 1}" }, "Hour")
                }
                Colon()
                Wheel(60, minute, { minute = it }, ::twoDigits, "Minute")
                if (!is24h) {
                    val amPm = remember(locale) { DateFormatSymbols.getInstance(locale).amPmStrings }
                    val (h12, pm) = to12h(hour)
                    Wheel(2, if (pm) 1 else 0, { hour = to24h(h12, it == 1) }, { amPm[it] }, "AM or PM", loop = false)
                }
            }
        }
        Column(
            Modifier.weight(0.55f).fillMaxHeight().imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LabelField(label, { label = it }, placeholder = "Alarm")

            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Repeat", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(daysText(days, locale), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DayOfWeek.entries.forEach { d ->
                    val bit = 1 shl (d.value - 1)
                    DayChip(d.getDisplayName(TextStyle.NARROW, locale), d.getDisplayName(TextStyle.FULL, locale), days and bit != 0) {
                        days = days xor bit
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Once", WEEKDAYS to "Weekdays", WEEKENDS to "Weekends", EVERY_DAY to "Every day").forEach { (mask, name) ->
                    Pill(name, selected = days == mask) { days = mask }
                }
            }

            Column(Modifier.padding(top = 4.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface)) {
                val pick = rememberAlarmSoundPicker(sound) { sound = it }
                // C12: "Default" is the Settings sound when one is set there.
                val title by produceState("", sound, defaultSound) {
                    value = withContext(Dispatchers.IO) {
                        when {
                            sound != null -> alarmSoundTitle(context, sound, "Default")
                            defaultSound != null -> "Default (${alarmSoundTitle(context, defaultSound, "Default")})"
                            else -> alarmSoundTitle(context, null, "Default")
                        }
                    }
                }
                CardRow(Modifier.clickable(onClickLabel = "Choose sound", onClick = pick)) {
                    Text("Sound", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text("$title  ›", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                CardRow(Modifier.toggleable(snooze, role = Role.Switch) { snooze = it }) {
                    Text("Snooze", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(checked = snooze, onCheckedChange = null, colors = perchSwitchColors())
                }
            }

            // C8: a tone on shared storage can be unreadable (moved, revoked, or before first unlock); say so now.
            val playable by produceState(true, sound) {
                value = withContext(Dispatchers.IO) { sound == null || canOpen(context, sound!!) }
            }
            if (!playable) {
                Text(
                    "Perch can't open this sound, so the alarm will use the default tone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // UX6: hear it before relying on it, and say so when it would ring silently.
            var testing by remember { mutableStateOf(false) }
            LaunchedEffect(testing) {
                if (!testing) return@LaunchedEffect
                try { previewSound(context, previewCandidates(context, sound, defaultSound)) } finally { testing = false }
            }
            LifecycleResumeEffect(Unit) { onPauseOrDispose { testing = false } }
            var recheck by remember { mutableIntStateOf(0) }
            LifecycleResumeEffect(Unit) { recheck++; onPauseOrDispose {} }
            val silent by produceState<Missing?>(null, recheck) {
                value = withContext(Dispatchers.IO) { silentAlarmProblem(missingPermissions(context)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { testing = !testing }, modifier = Modifier.height(48.dp)) {
                    Text(if (testing) "Stop" else "Test sound", style = MaterialTheme.typography.bodyLarge)
                }
            }
            silent?.let { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(m.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
                    TextButton(onClick = { m.fix(context); recheck++ }, modifier = Modifier.height(48.dp)) { Text(m.action) }
                }
            }

            if (initial != null) {
                TextButton(onClick = onDelete, Modifier.fillMaxWidth().height(56.dp)) {
                    Text("Delete alarm", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

/** Duration picker: hours 0-23, minutes 0-59. Start is disabled at zero. */
@Composable
internal fun CustomTimerEditor(onStart: (label: String, minutes: Int) -> Unit, onCancel: () -> Unit) {
    var hours by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(10) }
    var label by remember { mutableStateOf("Timer") }
    val total = hours * 60 + minutes
    EditorScaffold(
        title = "Custom timer",
        confirmText = "Start",
        confirmEnabled = total > 0,
        onCancel = onCancel,
        onConfirm = { onStart(label.trim().ifBlank { "Timer" }, total) },
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { // AX-11
            Row(Modifier.weight(0.45f).fillMaxHeight(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Wheel(24, hours, { hours = it }, { "$it" }, "Hours")
                UnitLabel("h")
                Wheel(60, minutes, { minutes = it }, ::twoDigits, "Minutes")
                UnitLabel("min")
            }
        }
        Column(Modifier.weight(0.55f).fillMaxHeight().imePadding().verticalScroll(rememberScrollState())) {
            LabelField(label, { label = it }, placeholder = "Timer")
        }
    }
}

/** Rounded pill button, 48dp tall; [selected] tints it blue. Shared by repeat presets and timer presets. */
@Composable
internal fun Pill(text: String, modifier: Modifier = Modifier, selected: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(48.dp),
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
        contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
    ) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            // One line always: on narrow panes "Custom" wrapped to "Custo/m".
            Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun LabelField(value: String, onChange: (String) -> Unit, placeholder: String) {
    val focus = LocalFocusManager.current
    TextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surface),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        leadingIcon = { Text("Label", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp)) },
        placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyLarge) },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun DayChip(letter: String, name: String, selected: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
            .semantics(mergeDescendants = true) { contentDescription = name }
            .toggleable(selected, role = Role.Checkbox) { onToggle() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            letter,
            style = MaterialTheme.typography.titleMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun CardRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun Colon() {
    Text(":", style = NumeralStyle.copy(fontSize = 44.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
}

@Composable
private fun UnitLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
}

private fun twoDigits(n: Int) = n.toString().padStart(2, '0')

private fun canOpen(context: Context, uri: String): Boolean =
    runCatching { context.contentResolver.openAssetFileDescriptor(uri.toUri(), "r")?.use { true } ?: false }.getOrDefault(false)
