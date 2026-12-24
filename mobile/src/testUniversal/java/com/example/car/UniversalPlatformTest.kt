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
        assertEquals(160, LauncherArea(1740, 720).densityForWindow(160))
        assertTrue(LauncherArea(1280, 648).densityForWindow(240) in 160..200)
    }

    @Test fun usableBoundsDetermineDensityAndColumns() {
        assertEquals(ScreenLayout.COMPACT, screenLayout(1920, 619, ScreenLayout.WIDE))
        assertEquals(ScreenLayout.WIDE, screenLayout(1920, 620, ScreenLayout.AUTO))
        val full = LauncherArea(1440, 720)
        val safe = full.inset(80, 48)
        assertEquals(LauncherArea(1360, 672), safe)
        assertEquals(full, full.inset(1440, 0))
        assertEquals(ScreenLayout.STANDARD, screenLayout(safe.width, safe.height, ScreenLayout.WIDE))
        assertEquals(120, LauncherArea(800, 360).densityForWindow(160))
        assertEquals(125, LauncherArea(800, 408).densityForWindow(160))
        assertEquals(160, LauncherArea(1920, 720).densityForWindow(160))
        assertEquals(240, LauncherArea(3840, 1080).densityForWindow(160))
        assertEquals(320, LauncherArea(0, 0).densityForWindow(320))
    }

    @Test fun islandUsesAvailableAreaAndScalesAllExpandedControls() {
        val safe = LauncherArea(1280, 720).inset(180, 80)
        val style = IslandStyle(width = 900, x = 2000, y = 1400)
        assertEquals(IslandBounds(200, 576, 900, 64), style.bounds(safe.width, safe.height, false))
        assertEquals(IslandBounds(200, 424, 900, 216), style.bounds(safe.width, safe.height, true))
        for (width in listOf(320, 480, 600, 632, 1024)) {
            for (height in listOf(120, 216, 480)) {
                val open = style.bounds(width, height, true)
                val scale = open.panelScale()
                assertTrue(scale in 0f..1f)
                assertTrue(632 * scale <= open.width + 0.01f)
                assertTrue(216 * scale <= open.height + 0.01f)
                assertTrue(open.left >= 0 && open.left + open.width <= width)
                assertTrue(open.top >= 0 && open.top + open.height <= height)
            }
        }
        assertEquals(1f, style.bounds(1280, 720, true).panelScale(), 0f)
        assertEquals(165, IslandStyle().bounds(480, 320, true).height)
    }

    @Test fun passThroughRespectsDevicePolicy() {
        assertEquals(1f, overlayAlpha(false, 0.5f), 0f)
        assertEquals(0.65f, overlayAlpha(true, 0.65f), 0f)
        assertEquals(0.8f, overlayAlpha(true, null), 0f)
        assertEquals(0f, overlayAlpha(true, 0f), 0f)
    }

    @Test fun systemAppsAreSelectableButSelfRemainsHidden() {
        val own = "com.yohuadan.carlauncher"
        assertTrue(shouldShowLaunchableApp("sample.media", own, true, includeSystem = true))
        assertFalse(shouldShowLaunchableApp(own, own, false, includeSystem = true))
    }
}
