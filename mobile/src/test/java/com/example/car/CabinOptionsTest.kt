package com.yohuadan.bj40launcher

import android.media.session.PlaybackState
import org.junit.Assert.*
import org.junit.Test

class CabinOptionsTest {
    private val players = listOf(
        PlayerCandidate("radio", true, 450, false),
        PlayerCandidate("first", true, 120, true),
        PlayerCandidate("second", true, 360, true)
    )

    @Test fun followsNewestEligibleMusicAndRespectsLock() {
        assertEquals(2, choosePlayer(players, "first", true, null))
        assertEquals(1, choosePlayer(players, "first", false, null))
        assertNull(choosePlayer(players, null, false, null))
        assertNull(choosePlayer(players.take(1), null, true, null))
    }

    @Test fun retainsPreviousPlayerWhenPaused() {
        val paused = players.map { it.copy(playing = false) }
        assertEquals(2, choosePlayer(paused, "first", true, "second"))
        assertNull(choosePlayer(emptyList(), "first", true, "second"))
    }

    @Test fun transportFollowsSessionCapabilities() {
        assertFalse(canToggle(0, false))
        assertFalse(canToggle(PlaybackState.ACTION_PLAY, true))
        assertTrue(canToggle(PlaybackState.ACTION_PAUSE, true))
        assertTrue(canToggle(PlaybackState.ACTION_PLAY_PAUSE, false))
    }

    @Test fun emptyActionMaskFallsBackOnlyForBasicTransport() {
        val actions = transportActions(0L)
        assertTrue(canToggle(actions, false))
        assertTrue(canToggle(actions, true))
        assertTrue(actions and PlaybackState.ACTION_SKIP_TO_PREVIOUS != 0L)
        assertTrue(actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L)
        assertEquals(0L, actions and PlaybackState.ACTION_SEEK_TO)
        assertEquals(0L, actions and PlaybackState.ACTION_SET_RATING)
        assertEquals(0L, actions and PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM)
        assertEquals(0L, transportActions(null))
        assertEquals(PlaybackState.ACTION_PAUSE, transportActions(PlaybackState.ACTION_PAUSE))
    }

    @Test fun respectsMusicSettingsAndNightFallback() {
        val options = CabinOptions().with(Option.NIGHT, 8).with(Option.DELAY, 3)
        assertEquals(15, options.delaySeconds)
        assertEquals(MusicTheme.NIGHT, options.theme(true, MusicTheme.OCEAN))
        assertEquals(MusicTheme.OCEAN, options.theme(false, MusicTheme.OCEAN))
    }

    @Test fun hiddenGalleryDoesNotRenumberNightTheme() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 8), MusicTheme.visibleKeys)
        val old = CabinOptions().with(Option.DAY, 7).with(Option.NIGHT, 8)
        assertEquals(MusicTheme.OCEAN, old.theme(false, MusicTheme.OCEAN))
        assertEquals(MusicTheme.WILDERNESS, old.theme(false, MusicTheme.GALLERY))
        assertEquals(MusicTheme.NIGHT, old.theme(true, MusicTheme.GALLERY))
    }

    @Test fun realSamplesScaleWithGainAndReset() {
        val envelope = WaveEnvelope()
        envelope.update(byteArrayOf(), 1f)
        assertFalse(envelope.available)
        envelope.update(byteArrayOf(128.toByte(), 192.toByte()), 1f)
        assertTrue(envelope.available)
        assertEquals(0f, envelope.peaks.first(), 0f)
        assertEquals(0.5f, envelope.peaks.last(), 0f)
        envelope.update(byteArrayOf(0), 1.6f)
        assertTrue(envelope.peaks.all { it == 1f })
        envelope.clear()
        assertFalse(envelope.available)
        assertTrue(envelope.peaks.all { it == 0f })
        assertEquals(0f, envelope.energy, 0f)
    }

    @Test fun panoramicWallpaperIsBounded() {
        for ((w, h) in listOf(50000 to 1200, 100 to 60000, 12000 to 12000)) {
            val (width, height) = calculateWallpaperDecodeSize(w, h, 1740, 720)
            assertTrue(width in 1..4096 && height in 1..4096)
            assertTrue(width * height <= 2400000)
        }
    }
}
