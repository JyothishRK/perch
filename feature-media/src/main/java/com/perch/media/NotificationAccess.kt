package com.perch.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** PL3: shown before every trip to the notification-access screen. */
const val NOTIFICATION_ACCESS_DISCLOSURE =
    "Android has no separate permission for media controls, so it grants notification access to all notifications. " +
        "Perch only reads the media session to show and control what's playing. It ignores notifications and never stores them."

/** True when Perch's listener is enabled, which is what the Music page needs. */
fun hasNotificationAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

/** Opens Perch's own notification-access switch, or the list on builds without the detail screen. */
fun openNotificationAccessSettings(context: Context) {
    val general = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    val intent = if (Build.VERSION.SDK_INT >= 30) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
            Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
            ComponentName(context, PerchNotificationListener::class.java).flattenToString(),
        )
    } else {
        general
    }

    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { runCatching { context.startActivity(general.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
}
