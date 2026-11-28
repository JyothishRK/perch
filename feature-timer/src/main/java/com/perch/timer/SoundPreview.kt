package com.perch.timer

import android.content.Context
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import androidx.core.net.toUri
import com.perch.core.log.PerchLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What an alarm with [sound] would play, in RingService's order: its own, the Settings one, the system default, the bundled tone. */
internal fun previewCandidates(context: Context, sound: String?, settingsSound: String?): List<Uri> =
    listOfNotNull(sound, settingsSound).map { it.toUri() } +
        listOfNotNull(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)) + RingService.bundledToneUri(context)

/** UX6: plays the first playable of [uris] for [ms] on the alarm stream, at alarm volume. Cancel to stop early. */
internal suspend fun previewSound(context: Context, uris: List<Uri>, ms: Long = 3_000) {
    for (uri in uris) {
        val p = MediaPlayer()
        try {
            p.setAudioAttributes(RingService.ALARM_ATTRS)
            withContext(Dispatchers.IO) {
                p.setDataSource(context, uri)
                p.prepare()
            }
            p.start()
            delay(ms)
            return
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PerchLog.w("SoundPreview", "sound $uri unplayable, trying next", e)
        } finally {
            p.release()
        }
    }
}

/** UX6: the first reason an alarm would ring silently or without its ringing screen, or null. */
internal fun silentAlarmProblem(missing: List<Missing>): Missing? =
    missing.firstOrNull { it == Missing.ALARM_VOLUME || it == Missing.NOTIFICATIONS || it == Missing.RING_CHANNEL }
