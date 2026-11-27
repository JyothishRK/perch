package com.perch.photos

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** "Hide photos": the frame shows a neutral tile instead of photos, on a screen anyone can see. Survives restarts. */
@Singleton
class PhotoPrivacy @Inject constructor(@ApplicationContext app: Context) {
    private val prefs = app.getSharedPreferences("photo_privacy", Context.MODE_PRIVATE)
    private val _hidden = MutableStateFlow(prefs.getBoolean(KEY, false))
    val hidden: StateFlow<Boolean> = _hidden.asStateFlow()

    fun setHidden(value: Boolean) {
        _hidden.value = value
        prefs.edit { putBoolean(KEY, value) }
    }

    private companion object { const val KEY = "hidden" }
}
