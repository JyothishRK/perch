package com.perch.app

import java.time.LocalTime
import kotlin.random.Random

/** True when [now] is inside [start, end); handles windows crossing midnight. start == end means never. */
fun isNight(now: LocalTime, start: LocalTime, end: LocalTime): Boolean = when {
    start == end -> false
    start < end -> now >= start && now < end
    else -> now >= start || now < end
}

const val BURN_IN_MAX_PX = 4

/** One step of the burn-in random walk: each axis moves by -1..1 px, clamped to +-[BURN_IN_MAX_PX]. */
fun burnInStep(x: Int, y: Int, random: Random): Pair<Int, Int> =
    (x + random.nextInt(-1, 2)).coerceIn(-BURN_IN_MAX_PX, BURN_IN_MAX_PX) to
        (y + random.nextInt(-1, 2)).coerceIn(-BURN_IN_MAX_PX, BURN_IN_MAX_PX)
