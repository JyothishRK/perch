package com.perch.claude

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.perch.core.time.rememberIs24Hour
import com.perch.core.time.timePattern
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.PageScaffold
import com.perch.core.ui.StatusMessage

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Page 4. [onOpenSettings] is optional: when the shell passes it, the "Connect" states show a
 * button; otherwise they point at the long-press that opens Settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClaudeUsagePage(onOpenSettings: (() -> Unit)? = null) {
    val vm: ClaudeViewModel = hiltViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val refresh = { vm.refresh { Toast.makeText(context, "Already up to date. Perch refreshes at most once a minute.", Toast.LENGTH_SHORT).show() }; Unit }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) { owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.pollWhileVisible() } }

    PageScaffold(showCornerClock = true) {
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = Modifier.fillMaxSize()) {
            // Scrollable so the pull gesture reaches PullToRefreshBox.
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                when (val s = state) {
                    ClaudeUiState.Loading -> Message("Loading usage…", "This takes a few seconds.")
                    ClaudeUiState.NotConnected ->
                        Message("Connect Claude", "Paste your claude.ai session key in Settings.", settingsLink = true, onOpenSettings)
                    ClaudeUiState.Disabled ->
                        Message("Claude usage is off", "Turn on \"Show Claude usage\" in Settings.", settingsLink = true, onOpenSettings)
                    ClaudeUiState.KeyRejected ->
                        Message("Claude didn't accept this key", "Paste the sessionKey again in Settings. Check that it is complete.", settingsLink = true, onOpenSettings)
                    ClaudeUiState.Reconnect ->
                        Message("Reconnect Claude", "Your Claude session has expired.", settingsLink = true, onOpenSettings)
                    ClaudeUiState.Unavailable -> Message("Can't show usage right now", "Claude didn't send it. Check your connection.", action = "Try again", onAction = refresh)
                    is ClaudeUiState.Shown -> UsageView(s, onTap = refresh, onLongPress = onOpenSettings)
                }
            }
        }
    }
}

@Composable
private fun Message(
    title: String,
    body: String? = null,
    settingsLink: Boolean = false,
    onOpenSettings: (() -> Unit)? = null,
    action: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxWidth().padding(top = 110.dp, start = 48.dp, end = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // UX13: one title, one line, one action.
        val settings = settingsLink && onOpenSettings != null
        StatusMessage(
            title,
            body = if (settingsLink && onOpenSettings == null) listOfNotNull(body, "Long-press to open Settings.").joinToString(" ") else body,
            action = if (settings) "Open Settings" else action,
            onAction = if (settings) onOpenSettings else onAction,
        )
        NotAffiliated()
    }
}

/** Perch reads claude.ai's own web endpoints; it is not an Anthropic product. */
@Composable
internal fun NotAffiliated() {
    Text(NOT_AFFILIATED, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

internal const val NOT_AFFILIATED = "Not affiliated with Anthropic."

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UsageView(s: ClaudeUiState.Shown, onTap: () -> Unit, onLongPress: (() -> Unit)?) {
    val now = s.now
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxSize().combinedClickable(onClick = onTap, onLongClick = onLongPress).padding(horizontal = 48.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            listOfNotNull("Claude", s.plan).joinToString(" · "),
            style = MaterialTheme.typography.titleLarge,
            color = muted,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            s.usage.session?.let { w ->
                WindowColumn("Current session", w, s.stale, now, resetLabel(w.resetsAt, now, weekly = false), Modifier.weight(1f))
            }
            s.usage.weekly?.let { w ->
                WindowColumn("This week", w, s.stale, now, resetLabel(w.resetsAt, now, weekly = true), Modifier.weight(1f))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Updated ${agoLabel(now - s.fetchedAt)}", style = MaterialTheme.typography.bodyLarge, color = muted)
            if (s.stale) Tag("Out of date", MaterialTheme.colorScheme.error)
            s.problem?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error) }
        }
        NotAffiliated()
    }
}

@Composable
private fun WindowColumn(label: String, w: UsageWindow, stale: Boolean, now: Long, reset: String?, modifier: Modifier) {
    // A window whose reset time has passed is outdated too, even if the fetch is recent.
    val grey = stale || (w.resetsAt?.let { it.toEpochMilli() <= now } == true)
    val color = if (grey) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground
    val bar = if (grey) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${w.percent.roundToInt()}%", style = NumeralStyle.copy(fontSize = 96.sp, lineHeight = 100.sp), color = color)
        Box(
            Modifier.fillMaxWidth().height(12.dp)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(w.percent.toFloat(), 0f..100f) }
                .clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surface),
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((w.percent / 100).toFloat()).background(bar))
        }
        reset?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun resetLabel(resetsAt: Instant?, now: Long, weekly: Boolean): String? {
    resetsAt ?: return null
    val left = resetsAt.toEpochMilli() - now
    if (left <= 0) return "Reset due, refresh pending"
    if (!weekly) return "Resets in ${durationLabel(left)}"
    val pattern = "EEE " + timePattern(rememberIs24Hour(), amPm = true)
    return "Resets ${DateTimeFormatter.ofPattern(pattern).format(resetsAt.atZone(ZoneId.systemDefault()))}"
}

/** "2h 14m", "14m", "under 1m". */
internal fun durationLabel(ms: Long): String {
    val min = ms / 60_000
    return when {
        min < 1 -> "under 1m"
        min < 60 -> "${min}m"
        else -> "${min / 60}h ${min % 60}m"
    }
}

internal fun agoLabel(ms: Long): String {
    val min = ms.coerceAtLeast(0) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 24 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} d ago"
    }
}
