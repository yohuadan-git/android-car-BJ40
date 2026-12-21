package com.yohuadan.bj40launcher

import android.content.Context

internal enum class LayoutMode {
    CLASSIC,
    MUSIC
}

internal fun resolveLayoutMode(
    requestedMode: LayoutMode,
    musicEnabled: Boolean
): LayoutMode = if (musicEnabled) requestedMode else LayoutMode.CLASSIC

internal class LayoutModeStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(): LayoutMode = parseLayoutMode(preferences.getString(LAYOUT_MODE_KEY, null))

    fun save(mode: LayoutMode) {
        preferences.edit().putString(LAYOUT_MODE_KEY, mode.name).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "launcher_preferences"
        const val LAYOUT_MODE_KEY = "layout_mode"
    }
}

internal fun parseLayoutMode(value: String?): LayoutMode = when (value) {
    "DRIVING_DASHBOARD", LayoutMode.MUSIC.name -> LayoutMode.MUSIC
    else -> LayoutMode.CLASSIC
}
