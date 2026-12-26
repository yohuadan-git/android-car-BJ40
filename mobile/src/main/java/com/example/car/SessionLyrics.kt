package com.yohuadan.bj40launcher

import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.Bundle
import java.util.Locale

internal fun MediaController.track(metadata: MediaMetadata?, state: android.media.session.PlaybackState?) =
    PlaybackTrack(
        sessionToken, metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID), state?.activeQueueItemId,
        (metadata?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: metadata?.getText(MediaMetadata.METADATA_KEY_TITLE))?.toString(),
        (metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))?.toString()
    )

/** Keep one immutable snapshot per active consumer, including negative lookups. */
internal class SessionLyrics {
    private data class Input(val track: PlaybackTrack, val raw: List<String>, val notifications: List<String>)
    private var last: Input? = null
    private var result: LyricsContent? = null

    fun clear() {
        last = null
        result = null
    }

    fun read(
        controller: MediaController, track: PlaybackTrack, metadata: MediaMetadata?, stateExtras: Bundle?
    ): LyricsContent? {
        val raw = buildList {
            metadata?.keySet()?.forEach { key ->
                if (isLyricsKey(key)) runCatching { metadata.getText(key)?.toString() }.getOrNull()?.let(::add)
            }
            addLyrics(controller.extras)
            addLyrics(stateExtras)
        }
        return resolve(track, raw, MediaNotificationListener.lyricCandidates(controller.packageName).map { it.toString() })
    }

    fun resolve(track: PlaybackTrack, raw: List<String>, notifications: List<String>): LyricsContent? {
        val input = Input(track, raw, notifications)
        if (input != last) {
            result = raw.firstNotNullOfOrNull(::buildLyricsContent)
                ?: findNotificationLyricsContent(notifications, track.title, track.artist)
            last = input
        }
        return result
    }
}

@Suppress("DEPRECATION")
private fun MutableList<String>.addLyrics(extras: Bundle?) {
    if (extras == null) return
    for (key in extras.keySet()) {
        if (!isLyricsKey(key)) continue
        when (val value = extras.get(key)) {
            is CharSequence -> add(value.toString())
            is Array<*> -> add(value.filterIsInstance<CharSequence>().joinToString("\n"))
            is Collection<*> -> add(value.filterIsInstance<CharSequence>().joinToString("\n"))
        }
    }
}

private fun isLyricsKey(key: String): Boolean {
    val normalizedKey = key.lowercase(Locale.ROOT)
    return normalizedKey.contains("lyric") || normalizedKey.endsWith("lrc")
}
