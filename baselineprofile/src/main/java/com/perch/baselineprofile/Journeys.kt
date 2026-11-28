package com.perch.baselineprofile

import androidx.test.uiautomator.UiDevice

/** The launch plus one pager swipe each way: what the profile and the benchmark both exercise. */
internal fun UiDevice.swipePager() {
    val x = displayWidth
    val y = displayHeight / 2
    swipe(x * 9 / 10, y, x / 10, y, 20) // next page
    waitForIdle()
    swipe(x / 10, y, x * 9 / 10, y, 20) // back
    waitForIdle()
}
