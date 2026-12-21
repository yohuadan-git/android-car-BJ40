package com.yohuadan.bj40launcher

import android.content.Context
import android.net.Uri

internal enum class WallpaperSelection {
    AURORA,
    MIDNIGHT,
    OCEAN,
    SUNSET,
    CYBER_GRID,
    HUD_CIRCUIT,
    DIGITAL_NEBULA,
    CUSTOM
}

internal enum class AudioTrackStyle {
    LINE,
    MIRROR,
    BARS,
    AURORA_RIBBON,
    MOUNTAIN_GRADIENT,
    GLOW_DOTS,
    DUAL_BREATH,
    PULSE_LINE,
    STAR_PARTICLES,
    CYBER_GRID,
    HOLOGRAM_SCAN,
    QUANTUM_ARC
}

internal fun calculateWallpaperDecodeSize(
    sourceWidth: Int,
    sourceHeight: Int,
    targetWidth: Int,
    targetHeight: Int
): Pair<Int, Int> {
    val safeSourceWidth = sourceWidth.coerceAtLeast(1)
    val safeSourceHeight = sourceHeight.coerceAtLeast(1)
    val cover = maxOf(
        targetWidth.coerceAtLeast(1).toFloat() / safeSourceWidth,
        targetHeight.coerceAtLeast(1).toFloat() / safeSourceHeight
    ).coerceAtMost(1f)
    // Bound both area and maximum GPU texture dimension for panoramas.
    val scale = minOf(cover, 4096f / maxOf(safeSourceWidth, safeSourceHeight),
        kotlin.math.sqrt(2400000.0 / safeSourceWidth / safeSourceHeight).toFloat())
    return Pair(
        (safeSourceWidth * scale).toInt().coerceAtLeast(1),
        (safeSourceHeight * scale).toInt().coerceAtLeast(1)
    )
}

internal class WallpaperStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(): Uri? = preferences.getString(WALLPAPER_URI_KEY, null)
        ?.let(Uri::parse)

    fun loadSelection(): WallpaperSelection = runCatching {
        WallpaperSelection.valueOf(
            preferences.getString(WALLPAPER_SELECTION_KEY, null)
                ?: if (load() == null) WallpaperSelection.AURORA.name else WallpaperSelection.CUSTOM.name
        )
    }.getOrDefault(WallpaperSelection.AURORA)

    fun save(uri: Uri) {
        preferences.edit()
            .putString(WALLPAPER_URI_KEY, uri.toString())
            .putString(WALLPAPER_SELECTION_KEY, WallpaperSelection.CUSTOM.name)
            .apply()
    }

    fun saveBuiltIn(selection: WallpaperSelection) {
        require(selection != WallpaperSelection.CUSTOM)
        preferences.edit()
            .remove(WALLPAPER_URI_KEY)
            .putString(WALLPAPER_SELECTION_KEY, selection.name)
            .apply()
    }

    fun loadAudioTrackStyle(): AudioTrackStyle = runCatching {
        AudioTrackStyle.valueOf(
            preferences.getString(AUDIO_TRACK_STYLE_KEY, AudioTrackStyle.LINE.name)
                ?: AudioTrackStyle.LINE.name
        )
    }.getOrDefault(AudioTrackStyle.LINE)

    fun saveAudioTrackStyle(style: AudioTrackStyle) {
        preferences.edit().putString(AUDIO_TRACK_STYLE_KEY, style.name).apply()
    }

    fun clear() {
        preferences.edit()
            .remove(WALLPAPER_URI_KEY)
            .putString(WALLPAPER_SELECTION_KEY, WallpaperSelection.AURORA.name)
            .apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "launcher_preferences"
        const val WALLPAPER_URI_KEY = "wallpaper_uri"
        const val WALLPAPER_SELECTION_KEY = "wallpaper_selection"
        const val AUDIO_TRACK_STYLE_KEY = "audio_track_style"
    }
}
