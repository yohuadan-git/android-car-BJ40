package com.yohuadan.bj40launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherAppVisibilityTest {
    @Test
    fun thirdPartyApplication_isVisible() {
        assertTrue(
            shouldShowLaunchableApp(
                packageName = "com.example.music",
                ownPackageName = "com.yohuadan.bj40launcher",
                isSystemApplication = false
            )
        )
    }

    @Test
    fun androidSettings_isTheOnlyVisibleSystemApplication() {
        assertTrue(
            shouldShowLaunchableApp(
                packageName = ANDROID_SETTINGS_PACKAGE,
                ownPackageName = "com.yohuadan.bj40launcher",
                isSystemApplication = true
            )
        )
        assertFalse(
            shouldShowLaunchableApp(
                packageName = "com.android.systemui",
                ownPackageName = "com.yohuadan.bj40launcher",
                isSystemApplication = true
            )
        )
        assertFalse(
            shouldShowLaunchableApp(
                packageName = "com.adayo.app.camera",
                ownPackageName = "com.yohuadan.bj40launcher",
                isSystemApplication = true
            )
        )
    }

    @Test
    fun launcherItself_remainsHidden() {
        assertFalse(
            shouldShowLaunchableApp(
                packageName = "com.yohuadan.bj40launcher",
                ownPackageName = "com.yohuadan.bj40launcher",
                isSystemApplication = false
            )
        )
    }
}
