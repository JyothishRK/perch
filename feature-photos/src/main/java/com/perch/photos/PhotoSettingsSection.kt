package com.perch.photos

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.heightIn
import com.perch.core.ui.perchSwitchColors

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.perch.core.settings.PhotoSource
import com.perch.core.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PhotoSettingsViewModel @Inject constructor(
    @ApplicationContext private val app: Context,
    val settings: SettingsRepository,
    val google: GooglePhotosRepository,
    val privacy: PhotoPrivacy,
) : ViewModel() {
    fun pick(uri: Uri) { viewModelScope.launch { settings.saveFolder(app, uri) } }
    fun useDefaultFolder() { viewModelScope.launch { settings.saveFolder(app, null) } }
    fun setSource(s: PhotoSource) { viewModelScope.launch { settings.setPhotoSource(s) } }
    fun setInterval(sec: Int) { viewModelScope.launch { settings.setPhotoIntervalSec(sec) } }
    fun setShuffle(on: Boolean) { viewModelScope.launch { settings.setPhotoShuffle(on) } }
}

/** Settings block owned by this feature; hosted by the app's SettingsScreen. */
@Composable
fun PhotoSettingsSection(vm: PhotoSettingsViewModel = hiltViewModel()) {
    val s = vm.settings
    val source by s.photoSource.collectAsStateWithLifecycle(PhotoSource.LOCAL_FOLDER)
    val folder by s.photoFolderUri.collectAsStateWithLifecycle(null)
    val interval by s.photoIntervalSec.collectAsStateWithLifecycle(30)
    val shuffle by s.photoShuffle.collectAsStateWithLifecycle(true)
    val hidden by vm.privacy.hidden.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::pick) }
    val addFromGoogle = rememberGooglePhotosImport(vm.google)
    var sliding by remember { mutableStateOf<Float?>(null) }
    val shownSec = sliding?.toInt() ?: interval

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Photo frame", style = MaterialTheme.typography.titleMedium)

        Column(Modifier.selectableGroup()) {
            SourceRow("Local folder", source == PhotoSource.LOCAL_FOLDER) { vm.setSource(PhotoSource.LOCAL_FOLDER) }
            SourceRow("Google Photos", source == PhotoSource.AMBIENT) { vm.setSource(PhotoSource.AMBIENT) }
        }

        if (source == PhotoSource.AMBIENT) GoogleSection(vm.google, addFromGoogle)
        else FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton({ picker.launch(null) }) { Text("Pick folder") }
            Text(folderLabel(folder), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (folder != null) OutlinedButton({ vm.useDefaultFolder() }) { Text("Use Pictures/Perch") }
        }

        Text("Change photo every ${formatInterval(shownSec)}")
        Slider(
            value = sliding ?: interval.toFloat(),
            onValueChange = { sliding = it },
            onValueChangeFinished = { sliding?.let { vm.setInterval(it.toInt()) }; sliding = null },
            valueRange = SettingsRepository.PHOTO_INTERVAL_RANGE.first.toFloat()..SettingsRepository.PHOTO_INTERVAL_RANGE.last.toFloat(),
        )

        SwitchRow("Shuffle", shuffle, onChange = vm::setShuffle)
        SwitchRow("Hide photos (shows a plain tile)", hidden == true, enabled = hidden != null, onChange = vm.privacy::setHidden)
    }
}

/** UX12: the whole row is the switch, at least 48 dp tall. */
@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null, enabled = enabled, colors = perchSwitchColors())
    }
}

/** The whole row is the tap target, not just the 48 dp radio. */
@Composable
private fun SourceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick = null, modifier = Modifier.padding(12.dp))
        Text(label)
    }
}

internal fun formatInterval(sec: Int): String = if (sec < 60) "$sec s" else "${sec / 60} min" + if (sec % 60 != 0) " ${sec % 60} s" else ""

private fun folderLabel(uri: String?): String =
    if (uri == null) "Pictures/Perch" else runCatching { android.provider.DocumentsContract.getTreeDocumentId(Uri.parse(uri)).substringAfterLast(':') }.getOrNull().orEmpty().ifEmpty { "Selected folder" }

@Composable
private fun GoogleSection(google: GooglePhotosRepository, addFromGoogle: () -> Unit) {
    val context = LocalContext.current
    val status by google.status.collectAsStateWithLifecycle()
    val library by google.library.collectAsStateWithLifecycle()
    var confirmRemove by remember { mutableStateOf(false) }

    Text(
        "${library.count} photos downloaded · ${Formatter.formatShortFileSize(context, library.bytes)}",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (status.running) OutlinedButton(google::cancelImport) { Text("Stop") }
        else Button(addFromGoogle) { Text("Add photos from Google Photos") }
        if (library.count > 0 && !status.running) OutlinedButton({ confirmRemove = true }) { Text("Remove all downloaded photos") }
    }
    status.message?.let {
        Text(it, color = if (status.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(
        "Pick up to 2,000 photos at a time. They keep showing offline. $GOOGLE_PHOTOS_DISCLOSURE",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Remove ${library.count} photos?") },
        text = { Text("This deletes the copies on this phone. Your Google Photos library isn't touched.") },
        confirmButton = { TextButton({ confirmRemove = false; google.removeAll() }) { Text("Remove") } },
        dismissButton = { TextButton({ confirmRemove = false }) { Text("Cancel") } },
    )
}

/** Limited Use disclosure (Photos API policy), shown next to every button that opens the Google Photos picker. */
internal const val GOOGLE_PHOTOS_DISCLOSURE =
    "Perch downloads copies of the photos you pick to this phone only, and never uploads or shares them. " +
        "Perch's use of Google data follows the Google API Services User Data Policy, including the Limited Use requirements."

/** Authorizes (showing Google's account chooser/consent when needed), then starts the picker import. */
@Composable
internal fun rememberGooglePhotosImport(google: GooglePhotosRepository): () -> Unit {
    val scope = rememberCoroutineScope()
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) google.startImport()
        else google.reportError("Google sign-in was cancelled or access wasn't allowed.")
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { google.onResumed() }
    return remember(google) {
        {
            scope.launch {
                when (val a = google.authorize()) {
                    GooglePhotosRepository.Auth.Granted -> google.startImport()
                    is GooglePhotosRepository.Auth.NeedsConsent -> consent.launch(IntentSenderRequest.Builder(a.intent).build())
                    is GooglePhotosRepository.Auth.Failed -> google.reportError(a.message)
                }
            }
        }
    }
}
