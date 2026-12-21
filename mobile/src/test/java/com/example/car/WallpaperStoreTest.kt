package com.yohuadan.bj40launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperStoreTest {
    @Test
    fun decodeSize_preservesAspectRatioForLargeWallpaper() {
        assertEquals(
            Pair(1740, 978),
            calculateWallpaperDecodeSize(3840, 2160, 1740, 720)
        )
    }

    @Test
    fun decodeSize_doesNotUpscaleSmallWallpaper() {
        assertEquals(
            Pair(800, 600),
            calculateWallpaperDecodeSize(800, 600, 1740, 720)
        )
    }
}
