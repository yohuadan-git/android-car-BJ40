package com.yohuadan.bj40launcher

import android.content.Context

/** 保存用户明确选择的本地音乐应用，避免误连到收音机 MediaSession。 */
internal class MusicAppStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    var follow: Boolean
        get() = preferences.getBoolean("follow_music", false)
        set(value) = preferences.edit().putBoolean("follow_music", value).apply()

    fun selectedPackage(): String? = preferences.getString(MUSIC_PACKAGE_KEY, null)

    fun select(packageName: String) {
        preferences.edit().putString(MUSIC_PACKAGE_KEY, packageName).apply()
    }

    fun removed(packageName: String) {
        if (selectedPackage() == packageName) preferences.edit().remove(MUSIC_PACKAGE_KEY).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "launcher_preferences"
        const val MUSIC_PACKAGE_KEY = "selected_music_package"
    }
}
