package com.yohuadan.bj40launcher

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class WaveTimingTest {
    @Test fun modesLimitFramesAcrossDifferentRefreshRates() {
        for (hz in listOf(60, 90, 120)) {
            for (mode in Performance.entries) {
                val clock = WaveClock()
                val count = (0 until hz * 2).count {
                    clock.tick(it * 1_000_000_000L / hz, mode.waveFps) > 0
                }
                assertEquals(mode.waveFps * 2, count)
            }
        }
        assertEquals(50L, Performance.BALANCED.waveCaptureMs)
        assertEquals(40L, Performance.VISUAL.waveCaptureMs)
    }

    @Test fun delayedFramesAreBoundedAndDoNotCatchUpInBursts() {
        val clock = WaveClock()
        assertTrue(clock.tick(0L, 30) > 0)
        assertEquals(0f, clock.tick(16_666_667L, 30), 0f)
        assertEquals(0.1f, clock.tick(500_000_000L, 30), 0.0001f)
        assertEquals(0f, clock.tick(516_666_667L, 30), 0f)
        clock.reset()
        assertTrue(clock.tick(516_666_667L, 30) > 0)
    }

    @Test fun realPeaksAreInterpolatedByTimeAndClearStopsMovement() {
        fun rising() = WaveEnvelope().apply {
            update(byteArrayOf(128.toByte()), 1f)
            update(byteArrayOf(0), 1f, 50)
        }
        val a = rising()
        val b = rising()
        assertEquals(0f, a.displayed[0], 0f)
        a.advance(1f / 30)
        b.advance(1f / 60)
        assertTrue(b.displayed[0] > 0 && b.displayed[0] < a.displayed[0])
        b.advance(1f / 60)
        assertEquals(a.displayed[0], b.displayed[0], 0.00001f)
        assertTrue(a.displayed[0] < 1f)
        a.clear()
        a.advance(1f)
        assertEquals(0f, a.phase, 0f)
        assertTrue(a.displayed.all { it == 0f })
    }

    @Test fun bothHarmonicsMeetAtWrapForEachLayerAndKeepOriginalShape() {
        val start = FloatArray(WaveShape.STEPS + 1)
        val end = FloatArray(start.size)
        for (layer in 0..2) {
            val phase = layer * 1.88f
            WaveShape.layer(phase, start)
            WaveShape.layer(phase + (if (layer == 1) -WAVE_PERIOD else WAVE_PERIOD), end)
            assertArrayEquals(start, end, 0.00001f)
            for (i in start.indices) {
                val u = i / 80f
                assertEquals(sin(u * 15 + phase) + 0.34f * sin(u * 28 + phase * 1.6f), start[i], 0.00001f)
            }
        }
        assertEquals(10 * PI, WAVE_PERIOD.toDouble(), 0.00001)
    }

    @Test fun playheadUsesLocalSpeedAndSeekRangeWithoutRunningPastTrack() {
        assertEquals(34126, calculateMediaProgress(86_000, 252_000, MUSIC_PROGRESS_MAX))
        assertEquals(0.501f, playbackFraction(60_000, 120_000, 1.5f, 80), 0.000001f)
        assertEquals(0.5f, playbackFraction(60_000, 120_000, 0f, 200), 0f)
        assertEquals(1f, playbackFraction(99, 100, 1f, 20), 0f)
        assertEquals(0f, playbackFraction(99, 0, 1f, 20), 0f)
        assertEquals(60_000L, seekPosition(240_000, MUSIC_PROGRESS_MAX / 4, MUSIC_PROGRESS_MAX))
        assertEquals(Long.MAX_VALUE, seekPosition(Long.MAX_VALUE, MUSIC_PROGRESS_MAX, MUSIC_PROGRESS_MAX))
    }
}
