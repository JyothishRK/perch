package com.perch.media

import android.service.notification.NotificationListenerService

/** Empty on purpose: holding notification access is what lets us call MediaSessionManager.getActiveSessions. */
class PerchNotificationListener : NotificationListenerService()
