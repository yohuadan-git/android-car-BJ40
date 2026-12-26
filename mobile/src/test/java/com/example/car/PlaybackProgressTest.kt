package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class PlaybackProgressTest {
    private val track = PlaybackTrack("session", "song", 1L, "title", "artist")
    private val clock = PlaybackProgressController()

    @Test fun delayedSeekKeepsProjectedPositionUntilAcknowledged() {
        clock.sync(track, 90_000, 5_000, 100, 1.5f, true, 100)
        clock.seek(50_000, 200)
        clock.sync(track, 90_000, 5_300, 300, 1.5f, true, 350)
        assertTrue(clock.pending)
        assertEquals(50_450L, clock.position(500))
        clock.sync(track, 90_000, 50_470, 500, 1.5f, true, 550)
        assertFalse(clock.pending)
        assertEquals(50_620L, clock.position(600))
    }

    @Test fun bufferingFreezesTheTargetUntilPlaybackResumes() {
        clock.sync(track, 90_000, 100, 0, 1f, true, 100)
        clock.seek(40_000, 200)
        clock.sync(track, 90_000, 0, 0, 0f, true, 250)
        assertEquals(40_050L, clock.position(800))
        assertTrue(clock.pending)
        clock.sync(track, 90_000, 40_000, 850, 1f, true, 900)
        assertEquals(40_100L, clock.position(950))
        assertFalse(clock.pending)
    }

    @Test fun pausedSeekTimeoutAndSecondDrag() {
        clock.sync(track, 90_000, 5_000, 0, 0f, true, 100)
        clock.seek(50_000, 200)
        clock.seek(20_000, 700)
        clock.sync(track, 90_000, 50_000, 800, 0f, true, 810)
        assertEquals(20_000L, clock.position(2400))
        assertFalse(clock.needsRefresh(2699))
        assertTrue(clock.needsRefresh(2700))
        clock.sync(track, 90_000, 50_000, 800, 0f, true, 2700)
        assertFalse(clock.pending)
        assertEquals(50_000L, clock.position(2700))
    }

    @Test fun changeOrStopCancelsPendingAndResetDropsTrack() {
        for (next in listOf(track, track.copy(session = "new"), track.copy(queueId = 2), track.copy(title = "next"))) {
            clock.sync(track, 90_000, 500, 0, 1f, true, 100)
            clock.seek(40_000, 200)
            clock.sync(next, 80_000, 0, 0, 0f, next != track, 300)
            assertFalse(clock.pending)
            assertEquals(0L, clock.position(301))
        }
        clock.reset()
        assertNull(clock.track)
    }

    @Test fun sameSongCanAcquireOrReplaceLyricsWithoutChangingTitle() {
        val lyrics = SessionLyrics()
        assertNull(lyrics.resolve(track, emptyList(), emptyList()))
        val notice = listOf("[00:01]first")
        val first = lyrics.resolve(track, emptyList(), notice)
        assertEquals("first", first?.text)
        assertSame(first, lyrics.resolve(track, emptyList(), notice))
        val words = listOf("[00:02]second")
        assertEquals("second", lyrics.resolve(track, words, notice)?.text)
        assertNull(lyrics.resolve(track.copy(title = "first"), emptyList(), notice))
        lyrics.clear()
        assertNotSame(first, lyrics.resolve(track, emptyList(), notice))
    }
}
