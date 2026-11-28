package com.perch.photos

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.SuccessResult
import com.perch.core.ui.NumeralStyle
import com.perch.core.ui.PageScaffold
import com.perch.core.time.rememberTimeFormatter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.LocalDate

@Composable
fun PhotoFramePage(vm: PhotoViewModel = hiltViewModel(), onLongPress: (() -> Unit)? = null) {
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.setResumed(true) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.setResumed(false) }
    val state by vm.state.collectAsStateWithLifecycle()
    val hidden by vm.hidden.collectAsStateWithLifecycle()
    val onScreen by vm.onScreen.collectAsStateWithLifecycle(false)

    PageScaffold(showCornerClock = false) {
        when (hidden) {
            null -> Unit // "Hide photos" not read yet: a blank page, never a photo
            true -> HiddenTile(vm)
            false -> when (val s = state) {
                PhotoUiState.Loading -> Loading(onScreen)
                is PhotoUiState.Empty -> if (s.google) GoogleEmptyTile(vm.google) else EmptyTile(s.noPermission, vm)
                is PhotoUiState.Showing -> Frame(s.photo, vm, onScreen, onLongPress)
            }
        }
        if (hidden != false || state !is PhotoUiState.Empty) ClockPill(vm, Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 24.dp))
    }
}

@Composable
private fun Frame(photo: Photo, vm: PhotoViewModel, onScreen: Boolean, onLongPress: (() -> Unit)?) {
    val context = LocalContext.current
    val loader = remember { photoImageLoader(context) }
    // Preload the next photo with the exact request AsyncImage uses (memory-cache hit), so the cross-fade never
    // starts blank; a photo that won't decode is skipped rather than shown as black.
    var shown by remember { mutableStateOf<Photo?>(null) }
    LaunchedEffect(photo) {
        if (loader.execute(photoRequest(context, photo)) is SuccessResult) { vm.onShown(); shown = photo }
        else if (!vm.onBroken()) shown = photo
    }
    var overlay by remember { mutableStateOf(true) }
    val importing by vm.google.status.collectAsStateWithLifecycle()
    val removed by vm.pendingRemoval.collectAsStateWithLifecycle()
    var drag by remember { mutableStateOf(0f) }

    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { onLongPress?.invoke() }, onTap = { overlay = !overlay }) }
            // Vertical only: horizontal swipes are left to the pager.
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = { if (drag < -80f) vm.next() else if (drag > 80f) vm.previous() },
                ) { _, dy -> drag += dy }
            },
    ) {
        Crossfade(shown, animationSpec = tween(1000), label = "photo") { p ->
            if (p == null) Loading(onScreen) else AsyncImage(model = remember(p) { photoRequest(context, p) }, contentDescription = null, imageLoader = loader, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (overlay) {
            val caption = listOfNotNull(photo.album.ifEmpty { null }, photo.dateTaken?.let(::formatDate), photo.place).joinToString(" · ")
            Column(
                Modifier.align(Alignment.BottomStart).fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000)), startY = 600f)),
                verticalArrangement = Arrangement.Bottom,
            ) {
                Row(
                    // UX4: end padding keeps the pills clear of the shell's 48 dp Settings gear in the corner.
                    Modifier.fillMaxWidth().padding(start = 28.dp, end = 72.dp, bottom = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        caption,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Pill("Hide photos") { vm.setHidden(true) }
                    // Removing rewrites the index, which a running import also does: offer it once that's done.
                    if (vm.canRemove(photo) && !importing.running && removed == null) Pill("Remove") { vm.remove(photo) }
                }
            }
        }
        if (removed != null) {
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 16.dp).clip(RoundedCornerShape(50)).background(Color(0xCC000000))
                    .padding(start = 20.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Photo removed", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
                TextButton(onClick = vm::undoRemove, modifier = Modifier.heightIn(min = 48.dp)) { Text("Undo") }
            }
        }
    }
}

/** A small button on the photo, styled like the clock pill. */
@Composable
private fun Pill(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0x99000000)) // 24 sp line + 2 x 12 dp = 48 dp
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

/** Neutral tile shown while "Hide photos" is on. */
@Composable
private fun HiddenTile(vm: PhotoViewModel) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 40.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Photos hidden", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(20.dp))
            Button({ vm.setHidden(false) }) { Text("Show photos") }
        }
    }
}

private val captionDate = DateTimeFormatter.ofPattern("d MMM yyyy")

/** "12 Mar 2021 · 5 years ago": the memory-lane caption. */
private fun formatDate(millis: Long): String {
    val day = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    return "${captionDate.format(day)} · ${agoLabel(day, LocalDate.now())}"
}

@Composable
private fun ClockPill(vm: PhotoViewModel, modifier: Modifier) {
    val now by vm.clock.now.collectAsStateWithLifecycle()
    val fmt = rememberTimeFormatter()
    Text(
        now.format(fmt),
        style = NumeralStyle.copy(fontSize = 22.sp),
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 4.dp),
    )
}

/** A quiet spinner instead of a black screen while the first photo loads; off-screen it isn't drawn, so its infinite animation stops. */
@Composable
private fun Loading(onScreen: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (onScreen) CircularProgressIndicator(Modifier.size(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, strokeWidth = 3.dp)
    }
}

@Composable
private fun EmptyTile(noPermission: Boolean, vm: PhotoViewModel) {
    val context = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        if (ok) vm.refresh()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::onFolderPicked) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 40.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Choose an album", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(8.dp))
            Text(
                if (noPermission) "Perch needs access to your photos." else "No photos found in this folder.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = {
                when {
                    !noPermission -> picker.launch(null)
                    denied -> context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    else -> permission.launch(readImagesPermission)
                }
            }) { Text(if (!noPermission) "Choose folder" else if (denied) "Open settings" else "Allow access") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(vm::useGoogle) { Text("Use Google Photos") }
        }
    }
}

@Composable
private fun GoogleEmptyTile(google: GooglePhotosRepository) {
    val add = rememberGooglePhotosImport(google)
    val status by google.status.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 40.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Add your memories", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(8.dp))
            Text(
                status.message ?: "Pick photos from Google Photos (up to 2,000 at a time).",
                style = MaterialTheme.typography.bodyLarge,
                color = if (status.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            if (status.running) {
                // Waiting on the picker or downloading: let the user give up instead of a dead, disabled button.
                OutlinedButton(google::cancelImport) { Text("Cancel") }
            } else {
                Button(onClick = add) { Text("Add photos from Google Photos") }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                GOOGLE_PHOTOS_DISCLOSURE,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 480.dp),
            )
        }
    }
}
