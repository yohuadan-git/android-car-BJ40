package com.yohuadan.bj40launcher

import java.util.Locale

private val lrcTimestamp = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")
private val lrcOffset = Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)
private val lrcMetadata = Regex(
    """^\[(?:ar|ti|al|by|offset|re|ve):.*]$""",
    RegexOption.IGNORE_CASE
)

internal data class TimedLyricLine(
    val timeMs: Long,
    val text: String
)

internal data class LyricsContent(
    val text: String,
    val timedLines: List<TimedLyricLine> = emptyList()
)

internal fun buildLyricsContent(rawLyrics: CharSequence?): LyricsContent? {
    val timedLines = parseTimedLyrics(rawLyrics)
    if (timedLines.isNotEmpty()) {
        return LyricsContent(
            text = timedLines.joinToString("\n", transform = TimedLyricLine::text),
            timedLines = timedLines
        )
    }
    return normalizeLyrics(rawLyrics)?.let(::LyricsContent)
}

internal fun parseTimedLyrics(
    rawLyrics: CharSequence?,
    maxLines: Int = 120
): List<TimedLyricLine> {
    if (rawLyrics == null || maxLines <= 0) return emptyList()
    val decoded = rawLyrics.toString()
        .replace("\\r\\n", "\n")
        .replace("\\n", "\n")
    val offsetMs = lrcOffset.find(decoded)
        ?.groupValues
        ?.getOrNull(1)
        ?.toLongOrNull()
        ?: 0L
    return decoded.lineSequence()
        .flatMap { line ->
            val text = lrcTimestamp.replace(line, "").trim()
            if (text.isEmpty() || lrcMetadata.matches(text)) {
                emptySequence()
            } else {
                lrcTimestamp.findAll(line).map { match ->
                    val minutes = match.groupValues[1].toLong()
                    val seconds = match.groupValues[2].toLong()
                    val fraction = match.groupValues[3]
                    val milliseconds = if (fraction.isEmpty()) {
                        0L
                    } else {
                        fraction.padEnd(3, '0').take(3).toLong()
                    }
                    TimedLyricLine(
                        timeMs = (minutes * 60_000L + seconds * 1_000L + milliseconds + offsetMs)
                            .coerceAtLeast(0L),
                        text = text
                    )
                }
            }
        }
        .sortedBy(TimedLyricLine::timeMs)
        .distinctBy { it.timeMs to it.text }
        .take(maxLines)
        .toList()
}

internal fun activeTimedLyricIndex(
    lines: List<TimedLyricLine>,
    positionMs: Long
): Int = lines.indexOfLast { it.timeMs <= positionMs.coerceAtLeast(0L) }

/** Converts plain text or LRC-style metadata into a short block suitable for the launcher card. */
internal fun normalizeLyrics(
    rawLyrics: CharSequence?,
    maxLines: Int = 120,
    maxCharacters: Int = 8_000
): String? {
    if (rawLyrics == null || maxLines <= 0 || maxCharacters <= 0) return null

    val lines = rawLyrics.toString()
        .replace("\\r\\n", "\n")
        .replace("\\n", "\n")
        .lineSequence()
        .map { line -> lrcTimestamp.replace(line, "").trim() }
        .filter { line -> line.isNotEmpty() && !lrcMetadata.matches(line) }
        .take(maxLines)
        .toList()
    if (lines.isEmpty()) return null

    val lyrics = lines.joinToString("\n")
    return if (lyrics.length <= maxCharacters) {
        lyrics
    } else {
        lyrics.take(maxCharacters).trimEnd() + "…"
    }
}

/** Filters song-title/artist notification text and keeps only plausible lyric lines. */
internal fun findNotificationLyrics(
    candidates: List<CharSequence>,
    title: CharSequence?,
    artist: CharSequence?
): String? {
    val excluded = listOfNotNull(title, artist)
        .map { it.toString().trim().lowercase(Locale.ROOT) }
        .filter(String::isNotEmpty)
        .distinct()
    for (candidate in candidates) {
        val normalized = normalizeLyrics(candidate) ?: continue
        val lyricLines = normalized.lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .filterNot { it.lowercase(Locale.ROOT) in excluded }
            .toList()
        if (lyricLines.isEmpty()) continue

        val lyrics = lyricLines.joinToString("\n")
        val searchable = lyrics.lowercase(Locale.ROOT)
        val looksLikeTrackSummary = excluded.size >= 2 &&
            excluded.all(searchable::contains) &&
            searchable.length <= excluded.sumOf(String::length) + 12
        if (!looksLikeTrackSummary) return lyrics
    }
    return null
}

internal fun findNotificationLyricsContent(
    candidates: List<CharSequence>,
    title: CharSequence?,
    artist: CharSequence?
): LyricsContent? {
    val excluded = listOfNotNull(title, artist)
        .map { it.toString().trim().lowercase(Locale.ROOT) }
        .filter(String::isNotEmpty)
        .toSet()
    candidates.forEach { candidate ->
        val timedLines = parseTimedLyrics(candidate)
            .filterNot { it.text.lowercase(Locale.ROOT) in excluded }
        if (timedLines.isNotEmpty()) {
            return LyricsContent(
                text = timedLines.joinToString("\n", transform = TimedLyricLine::text),
                timedLines = timedLines
            )
        }
    }
    return findNotificationLyrics(candidates, title, artist)?.let(::LyricsContent)
}
