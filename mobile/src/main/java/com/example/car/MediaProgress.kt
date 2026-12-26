package com.yohuadan.bj40launcher

import java.util.Locale

internal fun formatMediaTime(milliseconds: Long): String {
    val totalSeconds = milliseconds.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = totalSeconds % 3_600L / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}

internal fun calculateMediaProgress(
    position: Long,
    duration: Long,
    progressMax: Int
): Int {
    if (duration <= 0L || progressMax <= 0) return 0
    return ((position.coerceIn(0L, duration).toDouble() / duration) * progressMax)
        .toInt()
        .coerceIn(0, progressMax)
}

internal fun clampMediaPosition(position: Long, duration: Long): Long =
    if (duration > 0L) {
        position.coerceIn(0L, duration)
    } else {
        position.coerceAtLeast(0L)
    }

// Anchor the indicator to the last locally estimated media position. No binder
// queries from onDraw; stop extrapolating if UI progress updates stall.
internal fun playbackFraction(position: Long, duration: Long, speed: Float, elapsedMs: Long): Float {
    if (duration <= 0L) return 0f
    val delta = if (speed.isFinite()) elapsedMs.coerceIn(0L, 500L) * speed.toDouble() else 0.0
    return ((position + delta) / duration).coerceIn(0.0, 1.0).toFloat()
}

internal fun seekPosition(duration: Long, value: Int, max: Int): Long {
    if (max <= 0 || duration <= 0) return 0L
    return (duration.toDouble() * value.coerceIn(0, max) / max).toLong()
}
