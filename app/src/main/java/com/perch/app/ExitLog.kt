package com.perch.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import com.perch.core.log.PerchLog
import java.time.Instant

/** One past process exit, as much of ApplicationExitInfo as the log keeps (never the trace). */
internal data class ExitRecord(val timestamp: Long, val reason: Int, val importance: Int, val description: String?)

/** Exits newer than [lastSeen], oldest first, so each is logged once. */
internal fun unseenExits(exits: List<ExitRecord>, lastSeen: Long): List<ExitRecord> =
    exits.filter { it.timestamp > lastSeen }.sortedBy { it.timestamp }

internal fun exitLine(e: ExitRecord): String =
    "process exit: ${reasonName(e.reason)}, importance ${e.importance}, at ${Instant.ofEpochMilli(e.timestamp)}" +
        (e.description?.takeIf { it.isNotBlank() }?.let { ", ${it.take(120)}" } ?: "")

internal fun reasonName(reason: Int): String = when (reason) {
    ApplicationExitInfo.REASON_EXIT_SELF -> "exit self"
    ApplicationExitInfo.REASON_SIGNALED -> "signaled"
    ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
    ApplicationExitInfo.REASON_CRASH -> "crash"
    ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
    ApplicationExitInfo.REASON_ANR -> "ANR"
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "initialization failure"
    ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission change"
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource usage"
    ApplicationExitInfo.REASON_USER_REQUESTED -> "user requested"
    ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
    ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency died"
    ApplicationExitInfo.REASON_OTHER -> "other"
    else -> "reason $reason"
}

/**
 * D5: logs process exits the system recorded since the last run (crashes, ANRs, low-memory kills).
 * Call off the main thread. The last-seen timestamp lives in device-protected prefs, like the log.
 */
internal fun logNewProcessExits(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
    val prefs = context.createDeviceProtectedStorageContext().getSharedPreferences("exit_log", Context.MODE_PRIVATE)
    val exits = context.getSystemService(ActivityManager::class.java)
        .getHistoricalProcessExitReasons(context.packageName, 0, MAX_EXITS)
        .map { ExitRecord(it.timestamp, it.reason, it.importance, it.description) }
    val fresh = unseenExits(exits, prefs.getLong(KEY_LAST_SEEN, 0L))
    fresh.forEach { PerchLog.w("Exit", exitLine(it)) }
    fresh.lastOrNull()?.let { prefs.edit { putLong(KEY_LAST_SEEN, it.timestamp) } }
}

private const val MAX_EXITS = 16
private const val KEY_LAST_SEEN = "last_seen_ms"
