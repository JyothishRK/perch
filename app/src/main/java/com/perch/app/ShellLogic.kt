package com.perch.app

import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.sin

/** True when [now] is inside [start, end); handles windows crossing midnight. start == end means never. */
fun isNight(now: LocalTime, start: LocalTime, end: LocalTime): Boolean = when {
    start == end -> false
    start < end -> now >= start && now < end
    else -> now >= start || now < end
}

const val BURN_IN_MAX_DP = 12f
private const val PERIOD_X_MIN = 37L
private const val PERIOD_Y_MIN = 53L

/**
 * Burn-in shift in dp for a given minute (epoch minutes). A Lissajous path with coprime periods
 * (37 and 53 min), so it sweeps the whole +-[BURN_IN_MAX_DP] box, moves at most ~2 dp a minute
 * and, unlike a clamped random walk, never sticks at an edge.
 */
fun burnInOffset(minute: Long): Pair<Float, Float> {
    fun axis(period: Long) = (BURN_IN_MAX_DP * sin(2 * PI * Math.floorMod(minute, period) / period)).toFloat()
    return axis(PERIOD_X_MIN) to axis(PERIOD_Y_MIN)
}

/** A vendor settings screen to try, as (package, activity) candidates in order. */
data class OemScreen(val label: String, val components: List<Pair<String, String>>)

private fun vendor(manufacturer: String): String = when (val m = manufacturer.trim().lowercase()) {
    "realme", "oppo", "oneplus" -> m
    "xiaomi", "redmi", "poco" -> "xiaomi"
    "samsung" -> "samsung"
    else -> ""
}

fun isColorOs(manufacturer: String): Boolean = vendor(manufacturer) in setOf("realme", "oppo", "oneplus")

/**
 * Vendor screens that stop background killing, for [manufacturer] (Build.MANUFACTURER). Component names
 * move between OS versions, so each screen lists several; the caller falls back to App info. C1.
 */
fun reliabilityScreens(manufacturer: String): List<OemScreen> = when (vendor(manufacturer)) {
    "realme", "oppo", "oneplus" -> listOf(
        OemScreen(
            "Allow auto-launch",
            listOf(
                "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
                "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                "com.oplus.safecenter" to "com.oplus.safecenter.startupapp.StartupAppListActivity",
                "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
            ),
        ),
        OemScreen(
            "Allow background activity",
            listOf(
                "com.coloros.oppoguardelf" to "com.coloros.powermanager.fuelgaue.PowerUsageModelActivity",
                "com.oplus.battery" to "com.oplus.powermanager.fuelgaue.PowerUsageModelActivity",
            ),
        ),
    )
    "xiaomi" -> listOf(
        OemScreen("Allow autostart", listOf("com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity")),
    )
    "samsung" -> listOf(
        OemScreen(
            "Battery: never sleeping apps",
            listOf(
                "com.samsung.android.lool" to "com.samsung.android.sm.battery.ui.BatteryActivity",
                "com.samsung.android.lool" to "com.samsung.android.sm.ui.battery.BatteryActivity",
            ),
        ),
    )
    else -> emptyList()
}

/** dontkillmyapp.com page for this vendor, or the site's index. */
fun dontKillMyAppUrl(manufacturer: String): String =
    "https://dontkillmyapp.com/" + vendor(manufacturer)

/** What opens over the clock at launch: the first-run setup, the one-time "What's new", or nothing. */
enum class StartupSheet { ONBOARDING, WHATS_NEW, NONE }

/**
 * UX1 / UX17. [freshInstall]: installed and never updated. A first install gets the setup (until it is
 * finished or skipped) and never "What's new"; an update newer than [lastSeenVersion] gets "What's new" once.
 */
fun startupSheet(onboardingDone: Boolean, lastSeenVersion: Long, currentVersion: Long, freshInstall: Boolean): StartupSheet = when {
    freshInstall && !onboardingDone -> StartupSheet.ONBOARDING
    !freshInstall && lastSeenVersion < currentVersion -> StartupSheet.WHATS_NEW
    else -> StartupSheet.NONE
}

/** UX2: the swipe / long-press hint shows once, after setup, when nothing else is open. */
fun showGestureHint(sheet: StartupSheet, onboardingDone: Boolean, hintShown: Boolean): Boolean =
    sheet == StartupSheet.NONE && onboardingDone && !hintShown
