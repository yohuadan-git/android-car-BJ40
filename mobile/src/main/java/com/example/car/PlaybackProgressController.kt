package com.yohuadan.bj40launcher

internal data class PlaybackTrack(
    val session: Any,
    val mediaId: String?,
    val queueId: Long?,
    val title: String?,
    val artist: String?
)

/** All timestamps use elapsedRealtime. Only the main thread updates this clock. */
internal class PlaybackProgressController {
    var track: PlaybackTrack? = null
        private set
    var duration = 0L
        private set
    var rate = 0f
        private set
    private var base = 0L
    private var timestamp = 0L
    private var lastRead = 0L
    private var seekDeadline = 0L
    val pending get() = seekDeadline != 0L

    fun reset() {
        track = null
        duration = 0L
        base = 0L
        timestamp = 0L
        rate = 0f
        seekDeadline = 0L
    }

    fun position(now: Long): Long =
        clampMediaPosition(base + ((now - timestamp).coerceAtLeast(0L) * rate).toLong(), duration)

    fun needsRefresh(now: Long): Boolean =
        if (pending) now >= seekDeadline else now - lastRead >= 10_000L

    fun seek(target: Long, now: Long) {
        if (track == null || duration <= 0L) return
        base = target.coerceIn(0L, duration)
        timestamp = now
        seekDeadline = now + 2_000L
    }

    fun sync(
        current: PlaybackTrack, length: Long, position: Long, updatedAt: Long,
        speed: Float, keepPending: Boolean, now: Long
    ) {
        lastRead = now
        val stamp = if (updatedAt in 1..now) updatedAt else now
        val newRate = speed.takeIf { it.isFinite() } ?: 0f
        val value = position.coerceAtLeast(0L)
        // A player may send its pre-seek snapshot again before applying the command.
        if (pending && now < seekDeadline && keepPending && current == track && length > 0L) {
            val expected = position(now)
            val reported = clampMediaPosition(value + ((now - stamp) * newRate).toLong(), length)
            if (kotlin.math.abs(reported - expected) > 750L) {
                base = expected
                timestamp = now
                rate = newRate
                duration = length
                return
            }
        }
        seekDeadline = 0L
        track = current
        duration = length.coerceAtLeast(0L)
        base = value
        timestamp = stamp
        rate = newRate
    }
}
