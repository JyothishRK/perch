package com.perch.app

import android.app.Application
import android.content.pm.ApplicationInfo
import com.perch.core.log.PerchLog
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class PerchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Device-protected: the process also starts before first unlock (alarm receivers are directBootAware).
        // M9: logcat is world-readable over adb, so release builds keep the log on the device only.
        val debuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        PerchLog.init(createDeviceProtectedStorageContext().filesDir, logcat = debuggable)
        val onError = CoroutineExceptionHandler { _, t -> PerchLog.e("PerchApp", "startup task failed", t) }
        CoroutineScope(SupervisorJob() + Dispatchers.IO + onError).launch { logNewProcessExits(this@PerchApp) }
    }
}
