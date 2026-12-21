package com.yohuadan.bj40launcher

import org.junit.Assert.assertEquals
import org.junit.Test

class LayoutModeTest {
    @Test
    fun disabledMusicPage_alwaysResolvesToClassicLayout() {
        assertEquals(
            LayoutMode.CLASSIC,
            resolveLayoutMode(LayoutMode.MUSIC, musicEnabled = false)
        )
    }

    @Test
    fun enabledMusicPage_preservesRequestedLayout() {
        assertEquals(
            LayoutMode.MUSIC,
            resolveLayoutMode(LayoutMode.MUSIC, musicEnabled = true)
        )
    }

    @Test
    fun legacyPageMigratesAndUnknownModesRecover() {
        assertEquals(LayoutMode.MUSIC, parseLayoutMode("DRIVING_DASHBOARD"))
        assertEquals(LayoutMode.CLASSIC, parseLayoutMode("invalid"))
        assertEquals(LayoutMode.CLASSIC, parseLayoutMode(null))
    }

    @Test
    fun themesRestoreByStableKey() {
        assertEquals(8, MusicTheme.entries.size)
        MusicTheme.entries.forEach { assertEquals(it, MusicTheme.restore(it.name)) }
        assertEquals(MusicTheme.WILDERNESS, MusicTheme.restore(null))
        assertEquals(MusicTheme.WILDERNESS, MusicTheme.restore("removed"))
    }

    @Test
    fun galleryUsesOnlyRealNeighbors() {
        val ids = listOf(10L, 2L, 9L, 40L, 8L)
        assertEquals(listOf(0, 1, 3, 4), galleryNeighbors(ids, 9L))
        assertEquals(listOf(null, null, 1, 2), galleryNeighbors(ids, 10L))
        assertEquals(List<Int?>(4) { null }, galleryNeighbors(ids, -1L))
    }

    @Test
    fun windowTracksCurrentLyricAndClearsStaleLines() {
        val song = requireNotNull(buildLyricsContent("[00:01]one\n[00:02]two\n[00:03]three"))
        assertEquals(listOf("", "one", "two", "three", ""), lyricWindow(song, 2000))
        assertEquals(listOf("", "", "new", "", ""), lyricWindow(LyricsContent("new"), 2000))
    }
}
