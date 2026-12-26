package com.yohuadan.bj40launcher

import android.media.session.MediaController
import android.media.session.PlaybackState

internal data class PlayerCandidate(
    val packageName: String,
    val playing: Boolean,
    val updated: Long,
    val music: Boolean
)

internal fun choosePlayer(
    candidates: List<PlayerCandidate>, locked: String?, follow: Boolean, previous: String?
): Int? {
    val allowed = candidates.indices.filter {
        if (follow) candidates[it].music else candidates[it].packageName == locked
    }
    val playing = allowed.filter { candidates[it].playing }.maxByOrNull { candidates[it].updated }
    if (playing != null) return playing
    val retained = if (follow) previous ?: locked else locked
    return allowed.firstOrNull { candidates[it].packageName == retained }
}

// Some car players publish a valid playback state with an empty action mask.
// Try basic transport commands only. Never infer support for seeking or rating.
internal fun transportActions(reported: Long?): Long = when (reported) {
    null -> 0L
    0L -> PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
        PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SKIP_TO_NEXT
    else -> reported
}

internal fun canToggle(actions: Long, playing: Boolean): Boolean {
    val specific = if (playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
    return actions and (specific or PlaybackState.ACTION_PLAY_PAUSE) != 0L
}

internal fun MediaController.candidate(
    locked: String?, follow: Boolean, knownMusic: () -> Boolean
): PlayerCandidate {
    val state = playbackState
    val playing = state?.state == PlaybackState.STATE_PLAYING
    val updated = state?.lastPositionUpdateTime ?: 0L
    if (!follow) return PlayerCandidate(packageName, playing, updated, false)
    val attributes = playbackInfo?.audioAttributes
    val media = attributes?.usage == android.media.AudioAttributes.USAGE_MEDIA &&
        attributes.contentType != android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION
    val recognized = packageName == locked || packageName == "com.tencent.qqmusiccar" ||
        packageName == "com.netease.cloudmusic.iot" ||
        attributes?.contentType == android.media.AudioAttributes.CONTENT_TYPE_MUSIC || knownMusic()
    return PlayerCandidate(packageName, playing, updated, media && recognized &&
        !packageName.startsWith("com.autonavi.") && !packageName.contains(".tts"))
}

// A player may report paused, skipping, buffering, or briefly remove its session between songs.
internal const val TRACK_CHANGE_GRACE_MS = 2_500L

// A head unit can wake before the media service is ready. Never poll indefinitely.
internal class MediaReconnect {
    private var attempts = 0

    fun nextDelay(): Long? {
        val delay = when (attempts) {
            0 -> 500L
            1 -> 1500L
            2 -> 4000L
            else -> return null
        }
        attempts++
        return delay
    }

    fun reset() {
        attempts = 0
    }
}
