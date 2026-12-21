package com.yohuadan.bj40launcher

import android.media.MediaMetadata
import android.media.session.MediaController
import android.os.Bundle
import java.util.Locale

internal fun findLyrics(controller: MediaController): LyricsContent? {
    controller.metadata?.let { metadata ->
        for (key in metadata.keySet()) {
            if (!isLyricsKey(key)) continue
            val lyrics = runCatching { buildLyricsContent(metadata.getText(key)) }.getOrNull()
            if (lyrics != null) return lyrics
        }
    }
    findLyrics(controller.extras)?.let { return it }
    findLyrics(controller.playbackState?.extras)?.let { return it }
    val metadata = controller.metadata
    val title = metadata?.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        ?: metadata?.getText(MediaMetadata.METADATA_KEY_TITLE)
    val artist = metadata?.getText(MediaMetadata.METADATA_KEY_ARTIST)
        ?: metadata?.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
    return findNotificationLyricsContent(
        candidates = MediaNotificationListener.lyricCandidates(controller.packageName),
        title = title,
        artist = artist
    )
}

@Suppress("DEPRECATION")
private fun findLyrics(extras: Bundle?): LyricsContent? {
    if (extras == null) return null
    for (key in extras.keySet()) {
        if (!isLyricsKey(key)) continue
        val rawLyrics = when (val value = extras.get(key)) {
            is CharSequence -> value
            is Array<*> -> value.filterIsInstance<CharSequence>().joinToString("\n")
            is Collection<*> -> value.filterIsInstance<CharSequence>().joinToString("\n")
            else -> null
        }
        buildLyricsContent(rawLyrics)?.let { return it }
    }
    return null
}

private fun isLyricsKey(key: String): Boolean {
    val normalizedKey = key.lowercase(Locale.ROOT)
    return normalizedKey.contains("lyric") || normalizedKey.endsWith("lrc")
}
