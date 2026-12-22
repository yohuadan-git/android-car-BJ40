package com.yohuadan.bj40launcher

import org.junit.Assert.*
import org.junit.Test

class SettingsPresetsTest {
    @Test fun lyricAndEffectsAreIndependent() {
        val original = CabinOptions(plate = "ABC").with(Option.NIGHT, 8).with(Option.BACKGROUND, 2)
        for (lyrics in LyricPreset.entries) for (effects in MusicEffects.entries) {
            val result = effects.applyTo(lyrics.applyTo(original))
            assertEquals(lyrics, LyricPreset.entries.single { it.matches(result) })
            assertEquals(effects, MusicEffects.entries.single { it.matches(result, effects != MusicEffects.STILL) })
            assertEquals("ABC", result.plate)
            assertEquals(8, result[Option.NIGHT])
            assertEquals(2, result[Option.BACKGROUND])
        }
        assertFalse(LyricPreset.entries.any { it.matches(original.with(Option.TONE, 3)) })
    }

    @Test fun oldAutoHideSwitchTakesPrecedenceOverConflictingDelays() {
        val options = CabinOptions().with(Option.DELAY, 2)
        assertEquals(2, options.hideChoice(true))
        assertEquals(4, options.hideChoice(false))
        assertEquals(0, options.with(Option.DELAY, 4).hideChoice(true))
        assertTrue(MusicEffects.LIGHT.matches(DesktopProfile.defaults().options, true))
    }

    @Test fun fastModeKeepsSavedOptions() {
        val profile = DesktopProfile(performance = Performance.FAST)
        assertFalse(profile.effectiveOptions.motion)
        assertTrue(profile.options.motion)
        assertTrue(profile.copy(performance = Performance.BALANCED).effectiveOptions.motion)
    }

    @Test fun islandFollowsManualLightAndPreservesPlacement() {
        val style = IslandStyle(automatic = true, x = 410, y = 160, passthrough = true)
        assertEquals(style.nightSkin, style.skinAt(12, Lighting.NIGHT))
        assertEquals(style.daySkin, style.skinAt(2, Lighting.DAY))
        val small = IslandSize.SMALL.applyTo(style)
        assertEquals(style.copy(width = 420, height = 56, font = 22, radius = 28), small)
        assertEquals(style, IslandSize.STANDARD.applyTo(small))
    }
}
