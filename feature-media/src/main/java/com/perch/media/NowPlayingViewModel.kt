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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    val canPrev: Boolean,
    val canNext: Boolean,
)

data class NowPlayingUi(
    val accessGranted: Boolean = true,
    val track: Track? = null,
    val volume: Float = 0f,
    val lastApp: String? = null,
    /** False until the first attach has read the sessions, so we don't flash "Nothing playing". */
    val loaded: Boolean = false,
    /** Optimistic play state after a tap, until the session reports back. */
    val pendingPlaying: Boolean? = null,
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
    private var pendingJob: Job? = null
    private val appCache = HashMap<String, Pair<String, Bitmap?>>()
    private var artSrc: Bitmap? = null
    private var artScaled: Bitmap? = null
    private var lastSaved: String? = prefs.getString(KEY_LAST, null)

    /** Android 13+ blocks the access toggle for sideloaded apps; Play installs don't need the hint. */
    val showRestrictedHint: Boolean = Build.VERSION.SDK_INT >= 33 && !installedFromPlay()

    private fun installedFromPlay(): Boolean = runCatching {
        val pm = ctx.packageManager
        val installer = if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(ctx.packageName).installingPackageName
        else @Suppress("DEPRECATION") pm.getInstallerPackageName(ctx.packageName)
        installer == "com.android.vending"
    }.getOrDefault(false)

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
        if (!granted) { _ui.value = _ui.value.copy(loaded = true); return }
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent)
            attached = true
            setControllers(msm.getActiveSessions(listenerComponent))
        } catch (e: SecurityException) {
            PerchLog.w(TAG, "notification access revoked", e)
            _ui.value = _ui.value.copy(accessGranted = false, loaded = true)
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
        val c = pickSession(controllers) { isActiveState(it.playbackState?.state) }
        picked = c
        val track = c?.let { buildTrack(it) }
        if (track != null && track.packageName != lastSaved) {
            lastSaved = track.packageName
            prefs.edit().putString(KEY_LAST, track.packageName).apply()
        }
        pendingJob?.cancel()
        _ui.value = _ui.value.copy(track = track, lastApp = track?.packageName ?: _ui.value.lastApp, loaded = true, pendingPlaying = null)
        refreshVolume()
    }

    /** First non-blank value among [keys]; apps differ on which they fill. */
    private fun MediaMetadata?.text(vararg keys: String): String =
        keys.firstNotNullOfOrNull { k -> this?.getString(k)?.takeIf { it.isNotBlank() } }.orEmpty()

    private fun buildTrack(c: MediaController): Track {
        val m = c.metadata
        val s = c.playbackState
        val pkg = c.packageName
        val (appName, appIcon) = appCache.getOrPut(pkg) {
            val pm = ctx.packageManager
            val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
            (info?.let { pm.getApplicationLabel(it).toString() } ?: pkg) to
                runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96) }.getOrNull()
        }
        val actions = s?.actions ?: 0L
        return Track(
            title = m.text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            artist = m.text(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            album = m?.getString(MediaMetadata.METADATA_KEY_ALBUM).orEmpty(),
            artBitmap = (m?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: m?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: m?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON))?.let(::downscale),
            artUri = m.text(MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI).ifEmpty { null },
            packageName = pkg,
            appName = appName,
            appIcon = appIcon,
            durationMs = m?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L,
            playing = isActiveState(s?.state),
            position = s?.position ?: PlaybackState.PLAYBACK_POSITION_UNKNOWN,
            updateTime = s?.lastPositionUpdateTime ?: 0L,
            speed = s?.playbackSpeed ?: 1f,
            sessionActivity = c.sessionActivity,
            canPrev = canSkipPrevious(actions),
            canNext = canSkipNext(actions),
        )
    }

    /** Large art bitmaps are scaled down once per source bitmap. */
    private fun downscale(src: Bitmap): Bitmap {
        if (src === artSrc) return artScaled ?: src
        val f = artScale(src.width, src.height)
        val out = if (f >= 1f) src else runCatching {
            Bitmap.createScaledBitmap(src, (src.width * f).roundToInt(), (src.height * f).roundToInt(), true)
        }.getOrDefault(src)
        artSrc = src; artScaled = out
        return out
    }

    private fun remoteInfo(): MediaController.PlaybackInfo? =
        picked?.playbackInfo?.takeIf { it.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE && it.maxVolume > 0 }

    /** Follows the cast/remote session's volume when there is one, else the phone's music stream. */
    fun refreshVolume() {
        val r = remoteInfo()
        val v = if (r != null) volumeFraction(r.currentVolume, r.maxVolume)
        else volumeFraction(audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
        if (_ui.value.volume != v) _ui.value = _ui.value.copy(volume = v)
    }

    fun setVolume(fraction: Float) {
        val r = remoteInfo()
        if (r != null) picked?.setVolumeTo(volumeSteps(fraction, r.maxVolume), 0)
        else audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeSteps(fraction, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0)
        // Show the requested value now; the next refresh confirms it.
        _ui.value = _ui.value.copy(volume = fraction)
    }

    fun previous() { picked?.transportControls?.skipToPrevious() }
    fun next() { picked?.transportControls?.skipToNext() }
    fun playPause() {
        val c = picked ?: return
        val active = isActiveState(c.playbackState?.state)
        val pause = shouldPause(active, c.playbackState?.actions ?: 0L)
        if (pause) c.transportControls.pause() else c.transportControls.play()
        // Optimistic: show what the sent command does, drop the guess if the session never answers.
        _ui.value = _ui.value.copy(pendingPlaying = !pause)
        pendingJob?.cancel()
        pendingJob = viewModelScope.launch { delay(1500); _ui.value = _ui.value.copy(pendingPlaying = null) }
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
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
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
