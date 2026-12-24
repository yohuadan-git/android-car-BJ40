package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class UniversalPlatformTest {
    @Test fun fullWidthIncludesLeftSideEvenAt1920() {
        val style = IslandStyle()
        assertEquals(960, style.bounds(1920, 720, false).left + 260)
        assertEquals(0, style.copy(x = 0).bounds(1920, 720, true).left)
        assertEquals(0, style.copy(x = 8).snapped(1920, 720).x)
        assertEquals(-1, style.copy(x = 695).snapped(1920, 720).x)
        assertTrue(CarPlatform.services.isEmpty())
        assertFalse(CarPlatform.includePackage("com.adayo.app.launcher"))
    }

    @Test fun adaptiveLayoutAndNarrowWindowFallback() {
        assertEquals(ScreenLayout.COMPACT, screenLayout(1024, 600, ScreenLayout.AUTO))
        assertEquals(ScreenLayout.COMPACT, screenLayout(1024, 600, ScreenLayout.WIDE))
        assertEquals(ScreenLayout.STANDARD, screenLayout(1280, 720, ScreenLayout.AUTO))
        assertEquals(ScreenLayout.STANDARD, screenLayout(1920, 1080, ScreenLayout.AUTO))
        assertEquals(ScreenLayout.WIDE, screenLayout(1740, 720, ScreenLayout.AUTO))
        assertEquals(ScreenLayout.COMPACT, screenLayout(1920, 720, ScreenLayout.COMPACT))
        assertEquals(160, launcherDensity(1740, 720, 160))
        assertTrue(launcherDensity(853, 432, 240) in 160..200)
    }

    @Test fun systemAppsAreSelectableButSelfRemainsHidden() {
        val own = "com.yohuadan.carlauncher"
        assertTrue(shouldShowLaunchableApp("sample.media", own, true, includeSystem = true))
        assertFalse(shouldShowLaunchableApp(own, own, false, includeSystem = true))
    }
}
