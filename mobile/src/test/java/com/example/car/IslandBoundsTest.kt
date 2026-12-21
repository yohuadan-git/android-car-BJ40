package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class IslandBoundsTest {
    @Test fun scheduledSkinsUseLocalHourAndPreserveFixedChoice() {
        val style = IslandStyle(skin = IslandSkin.ALBUM, automatic = true, daySkin = IslandSkin.ICE)
        for (hour in 0..23) {
            assertEquals(if (hour in 7..18) IslandSkin.ICE else IslandSkin.NIGHT, style.skinAt(hour))
            assertEquals(IslandSkin.ALBUM, style.copy(automatic = false).skinAt(hour))
        }
    }

    @Test fun foregroundFiltersHideUnknownPackagesAndHandleEmptySelections() {
        assertTrue(IslandRule().allows(null))
        val only = IslandRule(IslandMode.ONLY, setOf("maps"))
        val except = only.copy(mode = IslandMode.EXCEPT)
        assertTrue(only.allows("maps"))
        assertFalse(only.allows("music"))
        assertFalse(except.allows("maps"))
        assertTrue(except.allows("music"))
        assertFalse(only.allows(null))
        assertFalse(except.allows(null))
        assertFalse(IslandRule(IslandMode.ONLY).allows("maps"))
        assertTrue(IslandRule(IslandMode.EXCEPT).allows("maps"))
    }

    @Test fun alignsWithAllocatedContentAndAvoidsDock() {
        assertEquals(1050, IslandStyle().bounds(1920, 720, false).left + 260)
        assertEquals(870, IslandStyle().bounds(1740, 720, false).left + 260)
        assertEquals(180, IslandStyle(x = 0).bounds(1920, 720, true).left)
    }

    @Test fun keepsExpansionVisibleNearBottomAndRight() {
        val style = IslandStyle(x = 1700, y = 710)
        val large = style.bounds(1920, 720, true)
        assertEquals(720, large.top + large.height)
        assertEquals(1920, large.left + large.width)
        assertEquals(-1, style.copy(x = 800).snapped(1920, 720).x)
        assertEquals(800, style.copy(x = 800, snap = false).snapped(1920, 720).x)
    }
}
