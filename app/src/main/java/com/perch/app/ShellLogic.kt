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
