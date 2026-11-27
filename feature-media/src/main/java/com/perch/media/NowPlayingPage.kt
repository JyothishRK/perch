package com.perch.media

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.State
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.OutlinedButton
import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.PageScaffold
import kotlinx.coroutines.delay

@Composable
fun NowPlayingPage() {
    val vm: NowPlayingViewModel = hiltViewModel()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val visible by vm.visible.collectAsStateWithLifecycle()

    LifecycleResumeEffect(Unit) {
        vm.setResumed(true)
        onPauseOrDispose { vm.setResumed(false) }
    }

    // One-second redraw for the progress bar only, while the page is visible.
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now.longValue = SystemClock.elapsedRealtime()
                delay(1000)
            }
        }
    }

    // Hardware-key and other external volume changes arrive as Settings.System writes; no polling.
    val resolver = LocalContext.current.contentResolver
    LifecycleResumeEffect(visible) {
        var observer: ContentObserver? = null
        if (visible) {
            observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = vm.refreshVolume()
            }
            resolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
            vm.refreshVolume()
        }
        onPauseOrDispose { observer?.let(resolver::unregisterContentObserver) }
    }

    var showDisclosure by remember { mutableStateOf(false) }
    if (showDisclosure) {
        AlertDialog(
            onDismissRequest = { showDisclosure = false },
            title = { Text("Notification access") },
            text = {
                Text(
                    "Android has no separate permission for media controls, so it grants notification access to all notifications. " +
                        "Perch only reads the media session to show and control what's playing. It ignores notifications and never stores them.",
                )
            },
            confirmButton = { TextButton({ showDisclosure = false; vm.openAccessSettings() }) { Text("Continue") } },
            dismissButton = { TextButton({ showDisclosure = false }) { Text("Not now") } },
        )
    }

    PageScaffold(showCornerClock = true) {
        val t = ui.track
        when {
            !ui.accessGranted -> Message(
                "Perch needs notification access to show and control what's playing",
                "Open settings", { showDisclosure = true },
                // Android 13+ blocks this toggle for sideloaded apps until "Allow restricted settings" is on.
                hint = if (vm.showRestrictedHint) RESTRICTED_HINT else null,
                secondButton = if (vm.showRestrictedHint) "App info" else null,
                onSecond = vm::openAppInfo,
            )
            !ui.loaded -> Unit
            t == null -> Message(
                "Nothing playing",
                if (vm.canLaunch(ui.lastApp)) "Open music app" else null,
                onClick = { ui.lastApp?.let(vm::launchApp) },
            )
            else -> Player(t, ui.pendingPlaying ?: t.playing, ui.volume, now, vm)
        }
    }
}

private const val RESTRICTED_HINT =
    "Toggle greyed out or \"Restricted setting\"?\n1. Tap App info below.\n2. Tap \u22EE (top right).\n3. Choose Allow restricted settings.\n4. Come back and open settings again."

@Composable
private fun BoxScope.Message(
    text: String,
    button: String?,
    onClick: () -> Unit,
    hint: String? = null,
    secondButton: String? = null,
    onSecond: () -> Unit = {},
) {
    Column(
        Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).padding(horizontal = 64.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(text, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Start)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (button != null) Button(onClick) { Text(button, style = MaterialTheme.typography.labelLarge) }
            if (secondButton != null) OutlinedButton(onSecond) { Text(secondButton, style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun Player(t: Track, playing: Boolean, volume: Float, now: State<Long>, vm: NowPlayingViewModel) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Usable height after font scaling; short phones and large fonts drop the extras instead of overflowing.
        val h = maxHeight / LocalDensity.current.fontScale
        val compact = h < 400.dp
        val tiny = h < 300.dp
        Row(Modifier.fillMaxSize().padding(start = 28.dp, top = 24.dp, bottom = 24.dp, end = 28.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            Art(t, Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).clickable(onClickLabel = "Open ${t.appName}", role = Role.Button) { vm.openSource(t) })
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = if (compact) 0.dp else 44.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text(t.title.ifEmpty { "Unknown title" }, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onBackground, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!compact) Text(t.album, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        t.appIcon?.let { Image(it.asImageBitmap(), null, Modifier.size(20.dp).clip(CircleShape)) }
                        Spacer(Modifier.width(8.dp))
                        Text(t.appName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // Live streams and unknown durations have nothing to show.
                if (t.durationMs > 0 && !tiny) Progress(t, playing, now)
                Controls(t, playing, vm)
                if (!compact) VolumeSlider(volume, vm::setVolume)
            }
        }
    }
}

@Composable
private fun Art(t: Track, modifier: Modifier) {
    val bmp = remember(t.artBitmap) { t.artBitmap?.asImageBitmap() }
    var failed by remember(t.artUri) { mutableStateOf(false) }
    Box(modifier.background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
        when {
            bmp != null -> Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            t.artUri != null && !failed -> AsyncImage(t.artUri, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { failed = true })
            else -> Glyph(Glyphs.Note, Modifier.size(72.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Progress(t: Track, playing: Boolean, now: State<Long>) {
    val pos = computePosition(t.position, t.updateTime, now.value, t.speed, playing, t.durationMs)
    val timeStyle = NumeralStyle.copy(fontSize = 18.sp)
    Column {
        LinearProgressIndicator(
            progress = { pos.toFloat() / t.durationMs },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surface,
        )
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(pos), style = timeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatTime(t.durationMs), style = timeStyle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Controls(t: Track, playing: Boolean, vm: NowPlayingViewModel) {
    // Transport controls are never mirrored (convention for media), and the Canvas glyphs don't mirror either.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Glyphs.Prev, "Previous", 56.dp, vm::previous, enabled = t.canPrev)
            RoundButton(if (playing) Glyphs.Pause else Glyphs.Play, if (playing) "Pause" else "Play", 72.dp, vm::playPause, filled = true)
            RoundButton(Glyphs.Next, "Next", 56.dp, vm::next, enabled = t.canNext)
        }
    }
}

@Composable
private fun RoundButton(glyph: Glyphs, label: String, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit, filled: Boolean = false, enabled: Boolean = true) {
    val bg = if (filled) MaterialTheme.colorScheme.primary else Color.Transparent
    val fg = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground
    Box(
        Modifier.size(size).alpha(if (enabled) 1f else 0.38f).clip(CircleShape).background(bg)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(glyph, Modifier.size(size * 0.45f), fg)
    }
}

@Composable
private fun VolumeSlider(volume: Float, onChange: (Float) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Glyph(Glyphs.Speaker, Modifier.size(24.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = dragging ?: volume,
            onValueChange = { dragging = it; onChange(it) },
            onValueChangeFinished = { dragging = null },
            modifier = Modifier.weight(1f).padding(start = 12.dp).semantics { contentDescription = "Volume" },
        )
    }
}

private enum class Glyphs { Prev, Next, Play, Pause, Speaker, Note }

/** Simple Canvas glyphs, drawn in a unit square, so we don't need material-icons-extended. */
@Composable
private fun Glyph(g: Glyphs, modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun tri(x0: Float, x1: Float) = Path().apply {
            // points right when x1 > x0
            moveTo(x0 * w, 0f); lineTo(x1 * w, h / 2); lineTo(x0 * w, h); close()
        }
        when (g) {
            Glyphs.Play -> drawPath(tri(0.1f, 1f), color)
            Glyphs.Pause -> {
                drawRect(color, Offset(0.1f * w, 0f), androidx.compose.ui.geometry.Size(0.3f * w, h))
                drawRect(color, Offset(0.6f * w, 0f), androidx.compose.ui.geometry.Size(0.3f * w, h))
            }
            Glyphs.Next -> {
                drawPath(tri(0f, 0.75f), color)
                drawRect(color, Offset(0.8f * w, 0f), androidx.compose.ui.geometry.Size(0.2f * w, h))
            }
            Glyphs.Prev -> {
                drawRect(color, Offset(0f, 0f), androidx.compose.ui.geometry.Size(0.2f * w, h))
                drawPath(Path().apply { moveTo(w, 0f); lineTo(0.25f * w, h / 2); lineTo(w, h); close() }, color)
            }
            Glyphs.Speaker -> {
                drawPath(Path().apply {
                    moveTo(0f, 0.35f * h); lineTo(0.3f * w, 0.35f * h); lineTo(0.6f * w, 0.1f * h)
                    lineTo(0.6f * w, 0.9f * h); lineTo(0.3f * w, 0.65f * h); lineTo(0f, 0.65f * h); close()
                }, color)
                drawArc(color, -45f, 90f, false, Offset(0.45f * w, 0.25f * h), androidx.compose.ui.geometry.Size(0.5f * w, 0.5f * h),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 0.08f))
            }
            Glyphs.Note -> {
                drawCircle(color, w * 0.2f, Offset(0.3f * w, 0.8f * h))
                drawRect(color, Offset(0.42f * w, 0.1f * h), androidx.compose.ui.geometry.Size(0.1f * w, 0.7f * h))
                drawPath(Path().apply {
                    moveTo(0.52f * w, 0.1f * h); lineTo(0.9f * w, 0.3f * h); lineTo(0.9f * w, 0.5f * h); lineTo(0.52f * w, 0.3f * h); close()
                }, color)
            }
        }
    }
}
