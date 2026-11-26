package com.perch.app

import android.app.Application
import com.perch.core.log.PerchLog
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PerchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Device-protected: the process also starts before first unlock (alarm receivers are directBootAware).
        PerchLog.init(createDeviceProtectedStorageContext().filesDir)
    }
}
