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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface PhotoUiState {
    data object Loading : PhotoUiState
    data class Empty(val noPermission: Boolean) : PhotoUiState
    data class Showing(val photo: Photo) : PhotoUiState
}

internal val readImagesPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

/** Persists read access to a picked folder and stores it. */
internal suspend fun SettingsRepository.saveFolder(context: Context, uri: Uri) {
    runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    setPhotoFolderUri(uri.toString())
}

@HiltViewModel
class PhotoViewModel @Inject constructor(
    @ApplicationContext private val app: Context,
    private val settings: SettingsRepository,
    visibility: PageVisibility,
    val clock: ClockTicker,
) : ViewModel() {
    private val _state = MutableStateFlow<PhotoUiState>(PhotoUiState.Loading)
    val state: StateFlow<PhotoUiState> = _state.asStateFlow()

    /** Google Photos is not built yet: show a note and use the local folder. */
    val ambientSelected: StateFlow<Boolean> = settings.photoSource.map { it == PhotoSource.AMBIENT }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val resumed = MutableStateFlow(false)
    private val reload = MutableStateFlow(0)
    private val tick = MutableStateFlow(0)
    private var photos = emptyList<Photo>()
    private var rotation: PhotoRotation? = null

    private val active = combine(visibility.isVisible(Page.PHOTOS), resumed) { a, b -> a && b }.distinctUntilChanged()

    init {
        viewModelScope.launch {
            combine(settings.photoFolderUri, settings.photoShuffle, reload) { uri, shuffle, _ -> uri to shuffle }
                .collectLatest { (uri, shuffle) ->
                    if (uri == null && ContextCompat.checkSelfPermission(app, readImagesPermission) != PackageManager.PERMISSION_GRANTED) {
                        _state.value = PhotoUiState.Empty(noPermission = true)
                        return@collectLatest
                    }
                    photos = withContext(Dispatchers.IO) {
                        runCatching { LocalFolderProvider(app, uri).list() }
                            .onFailure { PerchLog.w("Photos", "list failed", it) }
                            .getOrDefault(emptyList())
                    }
                    if (photos.isEmpty()) {
                        _state.value = PhotoUiState.Empty(noPermission = false)
                        return@collectLatest
                    }
                    val r = PhotoRotation(photos.size, shuffle).also { rotation = it }
                    show(r.next())
                    combine(settings.photoIntervalSec, active, tick) { sec, a, _ -> sec to a }.collectLatest { (sec, a) ->
                        // Restarted by interval/visibility changes and by manual swipes (tick).
                        while (a) { delay(sec * 1000L); show(r.next()) }
                    }
                }
        }
    }

    private fun show(i: Int?) { i?.let { _state.value = PhotoUiState.Showing(photos[it]) } }

    fun next() { rotation?.let { show(it.next()); tick.value++ } }
    fun previous() { rotation?.let { show(it.previous()); tick.value++ } }
    fun refresh() { reload.value++ }
    fun setResumed(value: Boolean) {
        resumed.value = value
        // Returning from system Settings after granting access: re-check.
        if (value && (_state.value as? PhotoUiState.Empty)?.noPermission == true) reload.value++
    }
    fun onFolderPicked(uri: Uri) { viewModelScope.launch { settings.saveFolder(app, uri) } }
}
