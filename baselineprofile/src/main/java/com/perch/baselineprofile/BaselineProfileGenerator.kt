package com.perch.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run with a phone attached: `./gradlew :app:generateBaselineProfile`. Output lands in app/src/release/generated. */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule val rule = BaselineProfileRule()

    @Test fun startupAndSwipe() = rule.collect(packageName = "com.perch.app") {
        pressHome()
        startActivityAndWait()
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).swipePager()
    }
}
