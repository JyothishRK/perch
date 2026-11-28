package com.perch.photos

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.perch.core.log.PerchLog
import com.perch.core.pages.Page
import com.perch.core.pages.PageVisibility
import com.perch.core.settings.PhotoSource
import com.perch.core.settings.SettingsRepository
import com.perch.core.time.ClockTicker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface PhotoUiState {
    data object Loading : PhotoUiState
    data class Empty(val noPermission: Boolean, val google: Boolean = false) : PhotoUiState
    data class Showing(val photo: Photo) : PhotoUiState
}

/** The runtime permission for reading photos on this SDK; also used by onboarding. */
val readImagesPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

/** Persists read access to a picked folder (null: back to Pictures/Perch), stores it, and lets go of older folders. */
internal suspend fun SettingsRepository.saveFolder(context: Context, uri: Uri?) {
    val resolver = context.contentResolver
    if (uri != null) runCatching { resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    setPhotoFolderUri(uri?.toString())
    // The photo folder is this app's only persisted grant, and Android caps how many an app may hold.
    val held = runCatching { resolver.persistedUriPermissions.map { it.uri } }.getOrDefault(emptyList())
    grantsToRelease(held, uri).forEach { stale ->
        runCatching { resolver.releasePersistableUriPermission(stale, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
}

/** Every persisted folder grant except the one in use. */
internal fun <T> grantsToRelease(held: List<T>, current: T?): List<T> = held.filter { it != current }

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class PhotoViewModel @Inject constructor(
    @ApplicationContext private val app: Context,
    private val settings: SettingsRepository,
    visibility: PageVisibility,
    val clock: ClockTicker,
    val google: GooglePhotosRepository,
    private val privacy: PhotoPrivacy,
) : ViewModel() {
    /** null until the saved setting is read: show nothing yet. */
    val hidden: StateFlow<Boolean?> = privacy.hidden
    private val _state = MutableStateFlow<PhotoUiState>(PhotoUiState.Loading)
    val state: StateFlow<PhotoUiState> = _state.asStateFlow()

    /** This page is the one on screen (neighbours stay composed): only then may the spinner animate. */
    val onScreen: Flow<Boolean> = visibility.isVisible(Page.PHOTOS)
    private val resumed = MutableStateFlow(false)
    private val reload = MutableStateFlow(0)
    private val tick = MutableStateFlow(0)
    private var photos = emptyList<Photo>()
    private var rotation: PhotoRotation? = null
    private var lastKey: Triple<Boolean, String?, Boolean>? = null

    // Rotation runs only while this page is the one on screen (neighbours stay composed), the app is resumed,
    // and photos aren't hidden.
    private val active = combine(visibility.isVisible(Page.PHOTOS), resumed, privacy.hidden) { v, r, h -> v && r && h == false }
        .distinctUntilChanged()

    init {
        viewModelScope.launch {
            // google.library changes as an import lands photos; only the Google source listens to it, and only
            // every few seconds (debounced) so a running import doesn't re-list the folder over and over.
            val imports = google.library.drop(1).debounce(LIBRARY_DEBOUNCE_MS).onStart { emit(google.library.value) }
            val library = settings.photoSource.flatMapLatest { if (it == PhotoSource.AMBIENT) imports else flowOf(null) }
            combine(settings.photoSource, settings.photoFolderUri, settings.photoShuffle, reload, library) { src, uri, shuffle, _, _ ->
                Triple(src == PhotoSource.AMBIENT, uri, shuffle)
            }
                .collectLatest { key ->
                    val (fromGoogle, uri, shuffle) = key
                    if (!fromGoogle && uri == null && ContextCompat.checkSelfPermission(app, readImagesPermission) != PackageManager.PERMISSION_GRANTED) {
                        rotation = null
                        _state.value = PhotoUiState.Empty(noPermission = true)
                        return@collectLatest
                    }
                    val loaded = withContext(Dispatchers.IO) {
                        val provider = if (fromGoogle) GooglePhotosProvider(google.dir) else LocalFolderProvider(app, uri)
                        runCatching { provider.list() }
                            .onFailure { PerchLog.w("Photos", "list failed", it) }
                            .getOrDefault(emptyList())
                    }
                    if (loaded.isEmpty()) {
                        photos = loaded
                        rotation = null
                        _state.value = PhotoUiState.Empty(noPermission = false, google = fromGoogle)
                        return@collectLatest
                    }
                    // An import only appends: keep the slideshow where it is and add any new photos to it.
                    val prev = rotation
                    val grew = prev != null && key == lastKey && loaded.size >= photos.size && loaded.subList(0, photos.size) == photos
                    photos = loaded
                    lastKey = key
                    val r = if (grew) prev!!.also { it.grow(loaded.size) }
                    else PhotoRotation(loaded.size, shuffle).also { rotation = it; show(it.next()) }
                    combine(settings.photoIntervalSec, active, tick) { sec, a, _ -> sec to a }.collectLatest { (sec, a) ->
                        // Restarted by interval/visibility changes and by manual swipes (tick).
                        while (a) { delay(sec * 1000L); show(r.next()) }
                    }
                }
        }
    }

    private companion object {
        const val LIBRARY_DEBOUNCE_MS = 3_000L
        const val UNDO_MS = 8_000L
    }

    // UX4: Remove hides the photo at once and deletes it only when the Undo window ends.
    private val removal = UndoWindow<Photo>(viewModelScope, UNDO_MS) { p ->
        val job = google.removePhoto(p.uri) ?: return@UndoWindow
        viewModelScope.launch { job.join(); reload.value++ }
    }
    /** The photo just removed, while it can still be restored. */
    val pendingRemoval: StateFlow<Photo?> = removal.pending

    private fun show(i: Int?) {
        var next = i ?: return
        // Skip the photo waiting to be deleted, unless it is the only one.
        if (photos[next] == removal.pending.value && photos.size > 1) next = rotation?.next() ?: next
        _state.value = PhotoUiState.Showing(photos[next])
    }

    private var broken = 0
    fun onShown() { broken = 0 }
    /** Skips a photo that won't load; false once a whole round failed, so the caller stops skipping. */
    fun onBroken(): Boolean = (++broken < photos.size).also { if (it) next() }

    fun next() { rotation?.let { show(it.next()); tick.value++ } }
    fun previous() { rotation?.let { show(it.previous()); tick.value++ } }
    fun refresh() { reload.value++ }
    fun setResumed(value: Boolean) {
        resumed.value = value
        // Returning from system Settings after granting access: re-check.
        if (value && (_state.value as? PhotoUiState.Empty)?.noPermission == true) reload.value++
    }
    fun setHidden(value: Boolean) = privacy.setHidden(value)
    fun canRemove(photo: Photo): Boolean = google.owns(photo.uri)
    fun remove(photo: Photo) {
        removal.offer(photo)
        next()
    }
    fun undoRemove() { removal.undo() }
    // The repository's own scope does the delete, so committing here still finishes after the page is gone.
    override fun onCleared() = removal.flush()
    fun useGoogle() { viewModelScope.launch { settings.setPhotoSource(PhotoSource.AMBIENT) } }
    fun onFolderPicked(uri: Uri) { viewModelScope.launch { settings.saveFolder(app, uri) } }
}
