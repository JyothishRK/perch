package com.perch.media

import android.content.ComponentName
import android.service.notification.NotificationListenerService

/** Holding notification access is what lets us call MediaSessionManager.getActiveSessions. */
class PerchNotificationListener : NotificationListenerService() {
    // After an OEM kill or force-stop the binding is dropped; ask the system to bind again.
    override fun onListenerDisconnected() {
        runCatching { requestRebind(ComponentName(this, PerchNotificationListener::class.java)) }
    }
}
