package com.perch.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupSheetTest {
    @Test fun firstInstallGetsSetupNotWhatsNew() {
        assertEquals(StartupSheet.ONBOARDING, startupSheet(onboardingDone = false, lastSeenVersion = 0, currentVersion = 30000, freshInstall = true))
    }

    @Test fun setupIsShownOnce() {
        // Finishing or skipping setup records the version, so nothing opens on the next launch.
        assertEquals(StartupSheet.NONE, startupSheet(onboardingDone = true, lastSeenVersion = 30000, currentVersion = 30000, freshInstall = true))
        assertEquals(StartupSheet.NONE, startupSheet(onboardingDone = true, lastSeenVersion = 0, currentVersion = 30000, freshInstall = true))
    }

    @Test fun anUpdateGetsWhatsNewOncePerVersion() {
        assertEquals(StartupSheet.WHATS_NEW, startupSheet(onboardingDone = true, lastSeenVersion = 30000, currentVersion = 30100, freshInstall = false))
        assertEquals(StartupSheet.NONE, startupSheet(onboardingDone = true, lastSeenVersion = 30100, currentVersion = 30100, freshInstall = false))
        // An update from a build without onboarding gets What's new, not the setup.
        assertEquals(StartupSheet.WHATS_NEW, startupSheet(onboardingDone = false, lastSeenVersion = 0, currentVersion = 30000, freshInstall = false))
    }

    @Test fun gestureHintAfterSetupOnly() {
        assertTrue(showGestureHint(StartupSheet.NONE, onboardingDone = true, hintShown = false))
        assertFalse(showGestureHint(StartupSheet.ONBOARDING, onboardingDone = false, hintShown = false))
        assertFalse(showGestureHint(StartupSheet.NONE, onboardingDone = true, hintShown = true))
        assertFalse(showGestureHint(StartupSheet.WHATS_NEW, onboardingDone = true, hintShown = false))
    }
}
