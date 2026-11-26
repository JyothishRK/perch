package com.perch.media

import android.net.Uri
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.perch.core.log.PerchLog
import com.perch.core.pages.Page
import com.perch.core.pages.PageVisibility
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import kotlin.math.roundToInt

data class Track(
    val title: String,
    val artist: String,
    val album: String,
    val artBitmap: Bitmap?,
    val artUri: String?,
    val packageName: String,
    val appName: String,
    val appIcon: Bitmap?,
    val durationMs: Long,
    val playing: Boolean,
    val position: Long,
    val updateTime: Long,
    val speed: Float,
    val sessionActivity: PendingIntent?,
)

data class NowPlayingUi(
    val accessGranted: Boolean = true,
    val track: Track? = null,
    val volume: Float = 0f,
    val lastApp: String? = null,
)

@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    @ApplicationContext private val ctx: Context,
    pageVisibility: PageVisibility,
) : ViewModel() {
    private val msm = ctx.getSystemService(MediaSessionManager::class.java)
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val listenerComponent = ComponentName(ctx, PerchNotificationListener::class.java)
    private val prefs = ctx.getSharedPreferences("perch_media", Context.MODE_PRIVATE)

    val visible: StateFlow<Boolean> = pageVisibility.isVisible(Page.MEDIA)
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    private val resumed = MutableStateFlow(false)
    private val _ui = MutableStateFlow(NowPlayingUi(lastApp = prefs.getString(KEY_LAST, null)))
    val ui: StateFlow<NowPlayingUi> = _ui

    private var controllers: List<MediaController> = emptyList()
    private var picked: MediaController? = null
    private var attached = false

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) = publish()
        override fun onSessionDestroyed() = publish()
        override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = refreshVolume()
    }
    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { setControllers(it.orEmpty()) }

    init {
        // Hold session callbacks only while the page is visible and the app is resumed.
        combine(visible, resumed) { v, r -> v && r }.distinctUntilChanged()
            .onEach { if (it) attach() else detach() }.launchIn(viewModelScope)
    }

    fun setResumed(r: Boolean) { resumed.value = r }

    fun hasAccess() = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    private fun attach() {
        detach()
        val granted = hasAccess()
        _ui.value = _ui.value.copy(accessGranted = granted)
        if (!granted) return
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent)
            attached = true
            setControllers(msm.getActiveSessions(listenerComponent))
        } catch (e: SecurityException) {
            PerchLog.w(TAG, "notification access revoked", e)
            _ui.value = _ui.value.copy(accessGranted = false)
        }
        refreshVolume()
    }

    private fun detach() {
        if (attached) msm.removeOnActiveSessionsChangedListener(sessionsListener)
        attached = false
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = emptyList()
        picked = null
    }

    private fun setControllers(new: List<MediaController>) {
        controllers.forEach { it.unregisterCallback(callback) }
        controllers = new
        new.forEach { it.registerCallback(callback) }
        publish()
    }

    private fun publish() {
        val c = pickSession(controllers) { it.playbackState?.state == PlaybackState.STATE_PLAYING }
        picked = c
        val track = c?.let { buildTrack(it) }
        if (track != null) prefs.edit().putString(KEY_LAST, track.packageName).apply()
        _ui.value = _ui.value.copy(track = track, lastApp = track?.packageName ?: _ui.value.lastApp)
    }

    /** First non-blank value among [keys]; apps differ on which they fill. */
    private fun MediaMetadata?.text(vararg keys: String): String =
        keys.firstNotNullOfOrNull { k -> this?.getString(k)?.takeIf { it.isNotBlank() } }.orEmpty()

    private fun buildTrack(c: MediaController): Track {
        val m = c.metadata
        val s = c.playbackState
        val pm = ctx.packageManager
        val pkg = c.packageName
        val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
        return Track(
            title = m.text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            artist = m.text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            album = m?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            artBitmap = m?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART),
            artUri = m?.getString(MediaMetadata.METADATA_KEY_ART_URI) ?: m?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI),
            packageName = pkg,
            appName = info?.let { pm.getApplicationLabel(it).toString() } ?: pkg,
            appIcon = runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96) }.getOrNull(),
            durationMs = m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            playing = s?.state == PlaybackState.STATE_PLAYING,
            position = s?.position ?: PlaybackState.PLAYBACK_POSITION_UNKNOWN,
            updateTime = s?.lastPositionUpdateTime ?: 0L,
            speed = s?.playbackSpeed ?: 1f,
            sessionActivity = c.sessionActivity,
        )
    }

    fun refreshVolume() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        _ui.value = _ui.value.copy(volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max)
    }

    fun setVolume(fraction: Float) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (fraction * max).roundToInt(), 0)
    }

    fun previous() { picked?.transportControls?.skipToPrevious() }
    fun next() { picked?.transportControls?.skipToNext() }
    fun playPause() {
        val c = picked ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    /** Tap on art: session's own activity if it has one, else the package's launcher. */
    fun openSource(t: Track) {
        val pi = t.sessionActivity
        if (pi != null && runCatching { sendForeground(pi) }.isSuccess) return
        launchApp(t.packageName)
    }

    private fun sendForeground(pi: android.app.PendingIntent) {
        if (Build.VERSION.SDK_INT >= 34) {
            // targetSdk 34+ blocks background-activity-start by default; we are in the foreground.
            val opts = android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            )
            pi.send(ctx, 0, null, null, null, null, opts.toBundle())
        } else {
            pi.send()
        }
    }

    fun launchApp(pkg: String) {
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun canLaunch(pkg: String?) = pkg != null && ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    fun openAccessSettings() {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listenerComponent.flattenToString())
        val general = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        val intent = if (Build.VERSION.SDK_INT >= 30) detail else general
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { ctx.startActivity(general.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun openAppInfo() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
        runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { ctx.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    override fun onCleared() = detach()

    private companion object {
        const val TAG = "NowPlaying"
        const val KEY_LAST = "last_pkg"
    }
}
