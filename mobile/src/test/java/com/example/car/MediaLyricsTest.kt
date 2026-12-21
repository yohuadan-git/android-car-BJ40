package com.yohuadan.bj40launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaLyricsTest {
    @Test
    fun normalizeLyrics_removesLrcTimestampsAndMetadata() {
        val rawLyrics = """
            [ar:测试歌手]
            [00:01.20]第一句
            [00:05.00][00:09.00]第二句
        """.trimIndent()

        assertEquals("第一句\n第二句", normalizeLyrics(rawLyrics))
    }

    @Test
    fun normalizeLyrics_supportsEscapedLineBreaksAndLimitsVisibleLines() {
        assertEquals(
            "第一句\n第二句",
            normalizeLyrics("第一句\\n第二句\\n第三句", maxLines = 2)
        )
    }

    @Test
    fun normalizeLyrics_keepsLongLyricsForScrollableView() {
        val lyrics = (1..12).joinToString("\n") { "第${it}句歌词" }

        assertEquals(12, normalizeLyrics(lyrics)?.lineSequence()?.count())
    }

    @Test
    fun normalizeLyrics_returnsNullForEmptyMetadataOnlyPayload() {
        assertNull(normalizeLyrics("[ti:歌曲]\n[offset:0]"))
    }

    @Test
    fun findNotificationLyrics_removesTrackTitleAndArtistLines() {
        assertEquals(
            "第一句歌词\n第二句歌词",
            findNotificationLyrics(
                candidates = listOf("阳光下的星星\n金池\n第一句歌词\n第二句歌词"),
                title = "阳光下的星星",
                artist = "金池"
            )
        )
    }

    @Test
    fun findNotificationLyrics_rejectsCombinedTrackSummary() {
        assertNull(
            findNotificationLyrics(
                candidates = listOf("金池 - 阳光下的星星"),
                title = "阳光下的星星",
                artist = "金池"
            )
        )
    }

    @Test
    fun parseTimedLyrics_preservesTimestampsAndAppliesOffset() {
        val result = parseTimedLyrics(
            """
                [offset:100]
                [00:01.20]第一句
                [00:05.000][00:09.00]第二句
            """.trimIndent()
        )

        assertEquals(
            listOf(
                TimedLyricLine(1_300L, "第一句"),
                TimedLyricLine(5_100L, "第二句"),
                TimedLyricLine(9_100L, "第二句")
            ),
            result
        )
    }

    @Test
    fun activeTimedLyricIndex_tracksPlaybackPosition() {
        val lines = listOf(
            TimedLyricLine(1_000L, "第一句"),
            TimedLyricLine(5_000L, "第二句"),
            TimedLyricLine(9_000L, "第三句")
        )

        assertEquals(-1, activeTimedLyricIndex(lines, 500L))
        assertEquals(0, activeTimedLyricIndex(lines, 1_000L))
        assertEquals(1, activeTimedLyricIndex(lines, 8_999L))
        assertEquals(2, activeTimedLyricIndex(lines, 12_000L))
    }

    @Test
    fun notificationLyricsContent_preservesTimedLyrics() {
        val result = findNotificationLyricsContent(
            candidates = listOf("[00:01.00]第一句\n[00:05.00]第二句"),
            title = "歌曲名",
            artist = "歌手"
        )

        assertEquals("第一句\n第二句", result?.text)
        assertEquals(
            listOf(
                TimedLyricLine(1_000L, "第一句"),
                TimedLyricLine(5_000L, "第二句")
            ),
            result?.timedLines
        )
    }
}
