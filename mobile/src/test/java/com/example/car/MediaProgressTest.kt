package com.yohuadan.bj40launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class MediaProgressTest {
    @Test
    fun formatMediaTime_formatsMinutesAndHours() {
        assertEquals("01:05", formatMediaTime(65_000L))
        assertEquals("1:02:03", formatMediaTime(3_723_000L))
    }

    @Test
    fun calculateMediaProgress_clampsPositionToTrackDuration() {
        assertEquals(500, calculateMediaProgress(50_000L, 100_000L, 1_000))
        assertEquals(1_000, calculateMediaProgress(120_000L, 100_000L, 1_000))
        assertEquals(0, calculateMediaProgress(10_000L, 0L, 1_000))
    }

    @Test
    fun unknownDuration_preservesNonNegativePlaybackPosition() {
        assertEquals(65_000L, clampMediaPosition(65_000L, duration = 0L))
        assertEquals(0L, clampMediaPosition(-1L, duration = 0L))
    }
}
