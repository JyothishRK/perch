package com.perch.timer

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.UserManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import com.perch.core.log.PerchLog
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "RingService"

/** [alarmId] is set for alarms and their snoozes (C4); [isTimer] for a finished timer, which offers +1 min (C11). */
data class Ring(
    val label: String,
    val soundUri: String?,
    val snooze: Boolean = true,
    val alarmId: Int? = null,
    val isTimer: Boolean = false,
    /** C10: rings that were already going when this one started; all of them end together. */
    val earlier: List<Ring> = emptyList(),
) {
    val rings: List<Ring> get() = earlier + copy(earlier = emptyList())
    val displayLabel: String get() = rings.map { it.label }.distinct().joinToString(" · ")
    val canSnooze: Boolean get() = rings.any { it.snooze && !it.isTimer }
    val hasTimer: Boolean get() = rings.any { it.isTimer }

    /** This ring started while [current] was still going: keep both labels. */
    fun mergedWith(current: Ring?): Ring = if (current == null) this else copy(earlier = current.rings)

    internal fun toSaved(startedAt: Long) = SavedRing(displayLabel, rings.firstNotNullOfOrNull { it.alarmId } ?: 0, startedAt)
}

/** M8: the ring that is going, kept in device-protected prefs so one cut off by process death is reported. */
internal data class SavedRing(val label: String, val alarmId: Int, val startedAt: Long) {
    fun encode() = "$alarmId,$startedAt,$label"

    companion object {
        fun decode(s: String?): SavedRing? {
            val parts = s?.split(',', limit = 3)?.takeIf { it.size == 3 } ?: return null
            return SavedRing(parts[2], parts[0].toIntOrNull() ?: return null, parts[1].toLongOrNull() ?: return null)
        }
    }
}

/** A ring saved as going while nothing rings in this process was cut off (the process died mid-ring). */
internal fun lostRing(saved: SavedRing?, ringingNow: Boolean): SavedRing? = saved?.takeIf { !ringingNow }

/**
 * Owns the ring: foreground service (type systemExempted), looping sound on the alarm stream,
 * vibration, the heads-up notification with full-screen intent and Stop / Snooze actions, and
 * the 10 minute auto-stop. If the service cannot start, a fallback notification rings on its own.
 */
class RingService : Service() {
    // M7: a failure in one job is logged; it must not take the process (and the ring) down.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CoroutineExceptionHandler { _, e -> PerchLog.e(TAG, "ring job failed", e) })
    private var player: MediaPlayer? = null
    private var autoStop: Job? = null
    private var playJob: Job? = null
    private var fallbackActive = false
    private val vibrator: Vibrator by lazy {
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(
                Ring(
                    intent.getStringExtra(EXTRA_LABEL) ?: "Alarm",
                    intent.getStringExtra(EXTRA_SOUND),
                    intent.getBooleanExtra(EXTRA_SNOOZE, true),
                    intent.getIntExtra(EXTRA_ALARM_ID, 0).takeIf { it != 0 },
                    intent.getBooleanExtra(EXTRA_TIMER, false),
                ),
            )
            ACTION_SNOOZE -> finishAfter { ring ->
                ring.rings.filter { it.snooze && !it.isTimer }.forEach { timerDeps().scheduler().snooze(it) }
            }
            ACTION_REPOST -> repost()
            ACTION_PLUS_MINUTE -> finishAfter { ring ->
                ring.rings.firstOrNull { it.isTimer }?.let { timerDeps().scheduler().addMinute(it.label) }
            }
            else -> stop()
        }
        return START_NOT_STICKY
    }

    private fun start(newRing: Ring) {
        val ring = newRing.mergedWith(_current.value)
        releasePlayback()
        fallbackActive = false
        publish(this, ring)
        // M3: armed before anything can fail, so every path (fallback included) ends within 10 min.
        autoStop = scope.launch {
            delay(AUTO_STOP_MS)
            PerchLog.i(TAG, "auto-stop after 10 min")
            stop()
        }
        try {
            ensureChannels(this)
            val notification = notification(this, ring, CHANNEL_RING)
            if (Build.VERSION.SDK_INT >= 34) {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            PerchLog.e(TAG, "startForeground failed (${e.javaClass.simpleName}), using fallback notification", e)
            fallback(this, ring) // releases the wakelock: the notification rings by itself
            fallbackActive = true
            publish(this, ring, persist = false) // the notification outlives the process; nothing to report
            // startForegroundService() still requires a startForeground() call or the system kills the process.
            // Retry once without the explicit type; if that also fails, stop the service (the insistent fallback
            // notification keeps ringing and times out by itself) instead of waiting for the system to crash us.
            runCatching { startForeground(NOTIFICATION_ID, notification(this, ring, CHANNEL_FALLBACK)) }
                .onFailure {
                    PerchLog.e(TAG, "startForeground retry failed (${it.javaClass.simpleName}), stopping the service", it)
                    stopSelf() // onDestroy cancels the auto-stop; the notification's own timeout ends it
                }
            return
        }
        // Works when Perch is on screen (desk mode); otherwise background starts are blocked and the FSI takes over.
        runCatching { startActivity(Intent(this, RingingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 800), 0), ALARM_ATTRS)
        playJob = scope.launch {
            try {
                play(ring.soundUri) // the player holds its own wakelock once started
            } finally {
                RingWakeLock.release()
            }
        }
    }

    private suspend fun play(alarmSound: String?) {
        // Settings DataStore is credential-protected: before first unlock, skip it (reading would cache empty
        // prefs for this process) and fall back to the default alarm sound.
        val unlocked = getSystemService(UserManager::class.java).isUserUnlocked
        val settingsSound = if (!unlocked) null else runCatching { timerDeps().settings().alarmSoundUri.first() }.getOrNull()
        // C8: the bundled tone is last; it lives in the APK, so it plays even before first unlock.
        val candidates = listOfNotNull(alarmSound, settingsSound).map(Uri::parse) +
            listOfNotNull(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)) +
            bundledToneUri(this)
        for (uri in candidates) {
            if (!currentCoroutineContext().isActive || _current.value == null) return // stopped or restarted meanwhile
            val p = MediaPlayer()
            try {
                p.setAudioAttributes(ALARM_ATTRS)
                p.isLooping = true
                p.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
                // C17: setDataSource / prepare can block on a slow provider; keep them off the main thread.
                withContext(Dispatchers.IO) {
                    p.setDataSource(this@RingService, uri)
                    p.prepare()
                }
                if (!currentCoroutineContext().isActive) {
                    p.release()
                    return
                }
                p.start()
                player?.release()
                player = p
                return
            } catch (e: CancellationException) {
                p.release()
                throw e
            } catch (e: Exception) {
                PerchLog.w(TAG, "sound $uri unplayable, trying next", e)
                p.release()
            }
        }
        PerchLog.e(TAG, "no playable alarm sound; vibration and notification only")
    }

    /**
     * C6: on 14+ the user can swipe the service notification away while the alarm keeps ringing, leaving no
     * Stop. Put it back, without the full-screen intent so an OEM that clears it on FSI can't loop.
     */
    @SuppressLint("MissingPermission") // without the permission there was no notification to dismiss
    private fun repost() {
        val ring = _current.value
        if (ring == null || fallbackActive) {
            if (ring == null) stop()
            return
        }
        runCatching { NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification(this, ring, CHANNEL_RING, fullScreen = false)) }
            .onFailure { PerchLog.e(TAG, "re-posting the ring notification failed", it) }
    }

    /**
     * Silences at once, but keeps the service (and so the process) up until [work] has written its state (M8),
     * then stops, unless a new ring started meanwhile.
     */
    private fun finishAfter(work: suspend (Ring) -> Unit) {
        val ring = _current.value ?: return stop()
        releasePlayback()
        scope.launch {
            try {
                work(ring)
            } catch (e: Exception) {
                PerchLog.e(TAG, "finishing the ring failed", e)
            }
            if (_current.value === ring) stop()
        }
    }

    private fun releasePlayback() {
        autoStop?.cancel()
        playJob?.cancel()
        player?.release()
        player = null
        vibrator.cancel()
    }

    private fun stop() {
        fallbackActive = false
        releasePlayback()
        publish(this, null)
        NotificationManagerCompat.from(this).cancel(FALLBACK_ID)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
        RingWakeLock.release()
    }

    override fun onDestroy() {
        releasePlayback()
        // The fallback notification keeps ringing; keep the page bar. Not stop(): the saved ring stays, so a ring
        // ended without Stop / Snooze / auto-stop is reported as missed (M8).
        if (!fallbackActive) _current.value = null
        scope.cancel()
    }

    companion object {
        private const val ACTION_START = "com.perch.timer.RING_START"
        private const val ACTION_STOP = "com.perch.timer.RING_STOP"
        private const val ACTION_SNOOZE = "com.perch.timer.RING_SNOOZE"
        private const val ACTION_REPOST = "com.perch.timer.RING_REPOST"
        private const val ACTION_PLUS_MINUTE = "com.perch.timer.RING_PLUS_MINUTE"
        internal const val CHANNEL_RING = "alarm_ring"
        internal const val CHANNEL_FALLBACK = "alarm_ring_fallback"
        private const val NOTIFICATION_ID = 1001
        private const val FALLBACK_ID = 1002
        private const val AUTO_STOP_MS = 10 * 60_000L

        internal val ALARM_ATTRS: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        private val _current = MutableStateFlow<Ring?>(null)
        private const val PREFS_RING = "active_ring"
        private const val KEY_RING = "ring"
        private val ringLock = Any()

        private fun ringPrefs(context: Context) =
            context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS_RING, Context.MODE_PRIVATE) // before first unlock too

        /** Sets what is ringing and saves it (M8), or forgets the saved one when [persist] is false. */
        private fun publish(context: Context, ring: Ring?, persist: Boolean = ring != null) = synchronized(ringLock) {
            _current.value = ring
            // Never let the bookkeeping stop a ring: a failed write only loses the missed-alarm notice.
            runCatching {
                ringPrefs(context).edit {
                    if (persist && ring != null) putString(KEY_RING, ring.toSaved(System.currentTimeMillis()).encode()) else remove(KEY_RING)
                }
            }.onFailure { PerchLog.e(TAG, "saving the ring failed", it) }
        }

        /** M8: a saved ring that isn't going in this process was cut off; returns it once, then forgets it. */
        internal fun takeLostRing(context: Context): SavedRing? = synchronized(ringLock) {
            val prefs = ringPrefs(context)
            lostRing(SavedRing.decode(prefs.getString(KEY_RING, null)), ringingNow = _current.value != null)
                ?.also { prefs.edit { remove(KEY_RING) } }
        }

        /** What is ringing now, or null. RingingActivity finishes when this becomes null. */
        val current: StateFlow<Ring?> = _current.asStateFlow()

        fun start(context: Context, ring: Ring) {
            val i = Intent(context, RingService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_LABEL, ring.label).putExtra(EXTRA_SOUND, ring.soundUri).putExtra(EXTRA_SNOOZE, ring.snooze)
                .putExtra(EXTRA_ALARM_ID, ring.alarmId ?: 0).putExtra(EXTRA_TIMER, ring.isTimer)
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (e: Exception) {
                PerchLog.e(TAG, "ring service blocked, using fallback notification", e)
                val merged = ring.mergedWith(_current.value)
                publish(context, merged, persist = false)
                fallback(context, merged)
            }
        }

        /** The self-generated tone in res/raw: always readable, also in direct boot. */
        internal fun bundledToneUri(context: Context): Uri = "android.resource://${context.packageName}/${R.raw.perch_alarm}".toUri()

        fun stop(context: Context) = context.startService(Intent(context, RingService::class.java).setAction(ACTION_STOP))
        fun snooze(context: Context) = context.startService(Intent(context, RingService::class.java).setAction(ACTION_SNOOZE))
        fun plusMinute(context: Context) = context.startService(Intent(context, RingService::class.java).setAction(ACTION_PLUS_MINUTE))

        /** Last resort: an insistent notification whose channel itself plays the default alarm sound. */
        @SuppressLint("MissingPermission")
        private fun fallback(context: Context, ring: Ring) {
            try {
                ensureChannels(context)
                val n = notification(context, ring, CHANNEL_FALLBACK).apply { flags = flags or Notification.FLAG_INSISTENT }
                NotificationManagerCompat.from(context).notify(FALLBACK_ID, n)
            } catch (e: Exception) {
                PerchLog.e(TAG, "fallback notification failed", e)
            } finally {
                RingWakeLock.release() // the notification rings by itself; don't hold the CPU for the 60 s timeout
            }
        }

        private fun ensureChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_RING, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null) // the service plays the sound
                    enableVibration(false) // and vibrates
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_FALLBACK, "Ringing alarms (fallback)", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), ALARM_ATTRS)
                    enableVibration(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
        }

        private fun notification(context: Context, ring: Ring, channel: String, fullScreen: Boolean = true): Notification {
            val open = PendingIntent.getActivity(
                context, 0,
                Intent(context, RingingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            fun action(a: String, rc: Int) = PendingIntent.getService(
                context, rc, Intent(context, RingService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setColor(com.perch.core.ui.PerchColors.Blue.toArgb())
                .setContentTitle(ring.displayLabel)
                .setContentText("Ringing")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .apply { if (fullScreen) setFullScreenIntent(open, true) }
                .setContentIntent(open)
                // Only the fallback ring may be stopped by dismissing it. Some OEMs (seen on realme) clear the
                // service's notification when the full-screen activity shows, which must not silence the alarm;
                // dismissing the service's one re-posts it (C6).
                .setDeleteIntent(action(if (channel == CHANNEL_FALLBACK) ACTION_STOP else ACTION_REPOST, 3))
                .setTimeoutAfter(AUTO_STOP_MS) // only matters for the fallback; the service removes its own
                .apply { if (ring.canSnooze) addAction(0, "Snooze 5 min", action(ACTION_SNOOZE, 1)) }
                .apply { if (ring.hasTimer) addAction(0, "+1 min", action(ACTION_PLUS_MINUTE, 4)) }
                .addAction(0, "Stop", action(ACTION_STOP, 2))
                .build()
        }
    }
}
