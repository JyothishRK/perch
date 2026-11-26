package com.perch.app

import android.app.Application
import com.perch.core.log.PerchLog
import com.perch.timer.AlarmScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class PerchApp : Application() {
    @Inject lateinit var alarmScheduler: AlarmScheduler

    override fun onCreate() {
        super.onCreate()
        // Device-protected: the process also starts before first unlock (alarm receivers are directBootAware).
        PerchLog.init(createDeviceProtectedStorageContext().filesDir)
        // Self-heal after force-stop or a revoked-then-regranted exact-alarm permission.
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { alarmScheduler.rescheduleAll() }.onFailure { PerchLog.e("PerchApp", "rescheduleAll failed", it) }
        }
    }
}
