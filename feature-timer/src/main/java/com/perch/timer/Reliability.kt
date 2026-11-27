package com.perch.timer

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlin.math.roundToInt

/**
 * What can stop an alarm from ringing, as far as Android lets an app check. Most serious first: the
 * Timer page shows one at a time, and Settings › Keep alarms reliable lists them all with a status.
 */
enum class Missing(val label: String, val message: String, val action: String = "Fix") {
    EXACT_ALARMS("Exact alarms", "Exact alarms are off: alarms and timers won't ring."), // C7
    BACKGROUND("Background use", "Background use is restricted: alarms may not ring.", "Allow"),
    ALARM_VOLUME("Alarm volume", "Alarm volume is off: alarms will only vibrate.", "Turn up"), // C2
    NOTIFICATIONS("Notifications", "Notifications are off: alarms can't show Stop / Snooze."),
    RING_CHANNEL("Ringing notifications", "Ringing-alarm notifications are blocked or turned down: the ringing screen may not show."), // C20
    FULL_SCREEN("Full-screen alarms", "Full-screen alarms are off: alarms only show as a notification."),
    BATTERY("Unrestricted battery", "Battery optimisation is on: alarms may ring late.", "Allow"),
    ;

    @SuppressLint("InlinedApi", "BatteryLife") // each entry is only listed on the SDK that has its screen; an alarm clock may ask for the exemption
    fun fix(context: Context) {
        when (this) {
            NOTIFICATIONS -> context.openSettings(appNotificationSettings(context))
            FULL_SCREEN -> context.openSettings(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, packageUri(context)))
            EXACT_ALARMS -> context.openSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, packageUri(context)))
            RING_CHANNEL -> context.openSettings(
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, mutedRingChannel(context) ?: RingService.CHANNEL_RING),
            )
            ALARM_VOLUME -> {
                // Q6: warn and offer this; ringing never changes the volume by itself.
                val audio = context.getSystemService(AudioManager::class.java)
                val target = (audio.getStreamMaxVolume(AudioManager.STREAM_ALARM) * 0.7f).roundToInt().coerceAtLeast(1)
                runCatching { audio.setStreamVolume(AudioManager.STREAM_ALARM, target, AudioManager.FLAG_SHOW_UI) }
                    .onFailure { context.openSettings(Intent(Settings.ACTION_SOUND_SETTINGS)) } // e.g. blocked by Do Not Disturb
            }
            // The system's one-tap "Allow" dialog; the list screen if a build hides it.
            BATTERY -> context.openSettings(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context)),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            )
            // App info › Battery holds the "Unrestricted" / background switch on most builds.
            BACKGROUND -> context.openSettings(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context)))
        }
    }
}

fun missingPermissions(context: Context): List<Missing> = buildList {
    if (Build.VERSION.SDK_INT >= 31 && !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) {
        add(Missing.EXACT_ALARMS)
    }
    if (context.getSystemService(ActivityManager::class.java).isBackgroundRestricted) {
        add(Missing.BACKGROUND)
    }
    if (context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0) add(Missing.ALARM_VOLUME)
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
        add(Missing.NOTIFICATIONS)
    } else if (mutedRingChannel(context) != null) {
        add(Missing.RING_CHANNEL)
    }
    if (Build.VERSION.SDK_INT >= 34 && !context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
        add(Missing.FULL_SCREEN)
    }
    if (!context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)) add(Missing.BATTERY)
}

/** Makers known to stop background apps (dontkillmyapp.com); their switches can't be read, so the user confirms them. */
fun isAggressiveOem(manufacturer: String = Build.MANUFACTURER): Boolean =
    manufacturer.trim().lowercase() in setOf("realme", "oppo", "oneplus", "xiaomi", "redmi", "poco", "samsung", "huawei", "honor", "vivo")

private const val PREFS = "timer_page"
private const val KEY_OEM_CONFIRMED = "reliability_hint_dismissed" // kept: users who dismissed the old hint stay confirmed
private const val KEY_SETUP_PROMPTED = "reliability_setup_prompted"

/** The user said they turned on this phone maker's auto-launch / background switches (or dismissed the hint). */
fun isOemStepConfirmed(context: Context): Boolean = prefs(context).getBoolean(KEY_OEM_CONFIRMED, false)

fun setOemStepConfirmed(context: Context, confirmed: Boolean) = prefs(context).edit { putBoolean(KEY_OEM_CONFIRMED, confirmed) }

/** True while anything is missing, including an unconfirmed phone-maker step. */
fun needsReliabilitySetup(context: Context): Boolean =
    missingPermissions(context).isNotEmpty() || (isAggressiveOem() && !isOemStepConfirmed(context))

/** The "make sure alarms ring" prompt shows once, after the first alarm is saved. */
internal fun takeSetupPrompt(context: Context): Boolean {
    if (prefs(context).getBoolean(KEY_SETUP_PROMPTED, false) || !needsReliabilitySetup(context)) return false
    prefs(context).edit { putBoolean(KEY_SETUP_PROMPTED, true) }
    return true
}

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

private fun packageUri(context: Context) = "package:${context.packageName}".toUri()

internal fun appNotificationSettings(context: Context) =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

/** C20: a ring channel the user blocked or lowered below heads-up, or null. Channels not created yet are fine. */
private fun mutedRingChannel(context: Context): String? {
    val nm = context.getSystemService(NotificationManager::class.java)
    return listOf(RingService.CHANNEL_RING, RingService.CHANNEL_FALLBACK).firstOrNull { id ->
        nm.getNotificationChannel(id)?.let { it.importance < NotificationManager.IMPORTANCE_HIGH } == true
    }
}

/** Starts the first screen the device accepts, then App info. */
internal fun Context.openSettings(vararg intents: Intent) {
    val all = intents.toList() + Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    all.any { runCatching { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
}
