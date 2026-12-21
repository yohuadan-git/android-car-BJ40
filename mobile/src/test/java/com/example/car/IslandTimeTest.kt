package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class IslandTimeTest {
    @Test fun compactOnlyWakesAtLyricBoundaries() {
        assertEquals(3000L, islandTickDelay(1000, 8000, 1f, 4000, false))
        assertEquals(1500L, islandTickDelay(1000, 8000, 2f, 4000, false))
        assertNull(islandTickDelay(1000, 8000, 1f, null, false))
        assertEquals(1000L, islandTickDelay(1000, 8000, 1f, null, true))
        assertNull(islandTickDelay(1000, 8000, 0f, 4000, true))
        assertNull(islandTickDelay(8000, 8000, 1f, 9000, true))
    }
}
