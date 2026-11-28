package com.perch.core.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue

/**
 * Launches the system alarm-tone picker. [onPicked] gets null when the default tone is chosen,
 * otherwise the picked URI string. [current] null means the default tone.
 */
@Composable
fun rememberAlarmSoundPicker(current: String?, onPicked: (String?) -> Unit): () -> Unit {
    val defaultUri = remember { RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) }
    val latestOnPicked by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        @Suppress("DEPRECATION")
        val picked = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            ?: return@rememberLauncherForActivityResult
        latestOnPicked(if (picked.toString() == defaultUri.toString()) null else picked.toString())
    }
    return {
        launcher.launch(
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, defaultUri)
                putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current?.let(Uri::parse) ?: defaultUri)
            },
        )
    }
}

/** Display title of the tone. null [uri] = default tone, shown as "$nullLabel (title)". Blocking: call off the main thread. */
fun alarmSoundTitle(context: Context, uri: String?, nullLabel: String): String {
    // The "default" alias titles itself "Default (X)"; resolve the actual tone so the label isn't doubled.
    val target = uri?.let(Uri::parse)
        ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    val title = readableToneTitle(runCatching { RingtoneManager.getRingtone(context, target)?.getTitle(context) }.getOrNull())
    return when {
        uri == null -> if (title == null) nullLabel else "$nullLabel ($title)"
        else -> title ?: "Chosen sound"
    }
}

/**
 * UX8: some phones title their tones by file name ("ringtone_008", "alarm-02.ogg"). Turn those into words
 * ("Ringtone 8"); a real title is kept as it is. null for nothing usable.
 */
fun readableToneTitle(raw: String?): String? {
    val t = raw?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
    if (' ' in t || !Regex("""[_\-.\d]""").containsMatchIn(t)) return t
    val words = t.substringBeforeLast('.').takeIf { '.' in t && t.substringAfterLast('.').length in 2..4 && !t.substringAfterLast('.').all(Char::isDigit) }
        .let { it ?: t }
        .split('_', '-', '.')
        .flatMap { Regex("""\d+|\D+""").findAll(it).map { m -> m.value }.toList() }
        .filter { it.isNotEmpty() }
        .map { w -> if (w.all(Char::isDigit)) w.trimStart('0').ifEmpty { "0" } else w.lowercase() }
    if (words.isEmpty()) return null
    return words.joinToString(" ").replaceFirstChar { it.uppercase() }
}

