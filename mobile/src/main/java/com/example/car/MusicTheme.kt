package com.yohuadan.bj40launcher

import android.content.Context

internal enum class MusicTheme(val label: Int, val preview: Int, val wallpaper: Int = 0) {
    OCEAN(R.string.theme_ocean, R.drawable.preview_ocean),
    VINYL(R.string.theme_vinyl, R.drawable.preview_vinyl),
    LAKE(R.string.theme_lake, R.drawable.preview_lake, R.drawable.music_lake),
    SPACE(R.string.theme_space, R.drawable.preview_space, R.drawable.music_space),
    WILDERNESS(R.string.theme_wilderness, R.drawable.preview_wilderness, R.drawable.music_wilderness),
    HIFI(R.string.theme_hifi, R.drawable.preview_hifi),
    GALLERY(R.string.theme_gallery, R.drawable.preview_gallery),
    NIGHT(R.string.theme_night, R.drawable.preview_night);

    val accent: Int get() = when (this) {
        VINYL, NIGHT -> 0xffffc26b.toInt()
        WILDERNESS -> 0xffffa634.toInt()
        HIFI -> 0xffffe1ae.toInt()
        GALLERY -> 0xff95ffdb.toInt()
        else -> -1
    }

    companion object {
        // Keep the original ordinals for existing day/night preferences and backups.
        val visible = entries.filterNot { it == GALLERY }
        val visibleKeys = listOf(0) + visible.map { it.ordinal + 1 }

        fun forDisplay(theme: MusicTheme) = if (theme in visible) theme else WILDERNESS

        fun restore(key: String?) = entries.firstOrNull { it.name == key } ?: WILDERNESS
    }
}

internal class MusicThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("music_page", Context.MODE_PRIVATE)

    var theme: MusicTheme
        get() = MusicTheme.restore(prefs.getString("theme", null))
        set(value) = prefs.edit().putString("theme", value.name).apply()

    var autoHide: Boolean
        get() = prefs.getBoolean("auto_hide", true)
        set(value) = prefs.edit().putBoolean("auto_hide", value).apply()

    var motion: Boolean
        get() = prefs.getBoolean("motion", true)
        set(value) = prefs.edit().putBoolean("motion", value).apply()
}

// Avoid wrapping a short queue or treating a missing active item as the first track.
internal fun galleryNeighbors(ids: List<Long>, current: Long): List<Int?> {
    val center = ids.indexOf(current)
    return listOf(-2, -1, 1, 2).map { offset ->
        (center + offset).takeIf { center >= 0 && it in ids.indices }
    }
}

internal fun lyricWindow(lyrics: LyricsContent, position: Long): List<String> {
    val timed = lyrics.timedLines
    val center = activeTimedLyricIndex(timed, position).coerceAtLeast(0)
    val plain = if (timed.isEmpty()) lyrics.text.lines() else emptyList()
    return (-2..2).map { offset ->
        val index = center + offset
        timed.getOrNull(index)?.text ?: plain.getOrNull(index).orEmpty()
    }
}
