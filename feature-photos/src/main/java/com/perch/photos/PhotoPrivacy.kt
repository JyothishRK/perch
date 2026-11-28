package com.perch.photos

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Hide photos": the frame shows a neutral tile instead of photos, on a screen anyone can see. Survives restarts.
 * The saved value is read off the main thread; until it's in, [hidden] is null and the frame shows a blank tile,
 * so a hidden frame never flashes a photo at startup.
 */
@Singleton
class PhotoPrivacy internal constructor(private val scope: CoroutineScope, read: () -> Boolean, private val write: (Boolean) -> Unit) {
    @Inject constructor(@ApplicationContext app: Context) : this(lazy { app.getSharedPreferences("photo_privacy", Context.MODE_PRIVATE) })

    private constructor(prefs: Lazy<SharedPreferences>) : this(
        CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)), // one at a time: writes keep their order
        { prefs.value.getBoolean(KEY, false) },
        { v -> prefs.value.edit { putBoolean(KEY, v) } },
    )

    private val _hidden = MutableStateFlow<Boolean?>(null)
    val hidden: StateFlow<Boolean?> = _hidden.asStateFlow()

    init {
        // A tap that lands before the read finishes wins over the stored value.
        scope.launch { val stored = runCatching(read).getOrDefault(true); _hidden.compareAndSet(null, stored) }
    }

    fun setHidden(value: Boolean) {
        _hidden.value = value
        scope.launch { runCatching { write(value) } }
    }

    private companion object { const val KEY = "hidden" }
}
