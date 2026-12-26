package com.yohuadan.bj40launcher

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val MUSIC_PROGRESS_MAX = 100_000
internal const val DEFAULT_CAPTURE_MS = 83L

internal val Performance.waveFps get() = when (this) {
    Performance.FAST -> 0
    Performance.BALANCED -> 30
    Performance.VISUAL -> 60
}

internal val Performance.waveCaptureMs get() = when (this) {
    Performance.FAST -> DEFAULT_CAPTURE_MS // Capture is disabled by the player in FAST.
    Performance.BALANCED -> 50L
    Performance.VISUAL -> 40L
}

// Preserve the next vsync deadline across rounding jitter and non-60 Hz displays.
// A delayed frame renders the latest state once, never a burst of catch-up frames.
internal class WaveClock {
    private var next = 0L
    private var last = -1L

    fun reset() {
        next = 0L
        last = -1L
    }

    fun tick(nanos: Long, fps: Int): Float {
        if (fps <= 0 || nanos <= last || nanos + 500_000L < next) return 0f
        val period = 1_000_000_000L / fps
        val elapsed = if (last < 0) period else nanos - last
        next = if (last < 0 || nanos >= next + period) nanos + period else next + period
        last = nanos
        return elapsed.coerceAtMost(100_000_000L) / 1_000_000_000f
    }
}

// Both phase and 1.6 * phase repeat after five full turns.
internal val WAVE_PERIOD = (10.0 * PI).toFloat()

// sin(a + b) = sin(a) cos(b) + cos(a) sin(b). Spatial terms never change.
internal object WaveShape {
    const val STEPS = 80
    private val sinA = FloatArray(STEPS + 1) { sin(it * 15f / STEPS) }
    private val cosA = FloatArray(STEPS + 1) { cos(it * 15f / STEPS) }
    private val sinB = FloatArray(STEPS + 1) { 0.34f * sin(it * 28f / STEPS) }
    private val cosB = FloatArray(STEPS + 1) { 0.34f * cos(it * 28f / STEPS) }

    fun layer(phase: Float, output: FloatArray) {
        val a = sin(phase)
        val b = cos(phase)
        val c = sin(phase * 1.6f)
        val d = cos(phase * 1.6f)
        for (i in 0..STEPS) output[i] = sinA[i] * b + cosA[i] * a + sinB[i] * d + cosB[i] * c
    }
}
