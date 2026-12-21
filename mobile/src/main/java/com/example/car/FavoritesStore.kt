package com.yohuadan.bj40launcher

import android.content.Context

internal class FavoritesStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var components: List<String> = emptyList()

    fun loadAndReconcile(installedComponents: Set<String>, limit: Int): List<String> {
        val stored = preferences.getString(PINNED_APPS_KEY, null)
            ?.split(PIN_SEPARATOR)
            ?.filter(String::isNotBlank)
            .orEmpty()
        val reconciled = reconcileAppSnapshot(stored, installedComponents, limit)
        components = reconciled
        // Only explicit edits persist. A partial boot scan can still include Settings
        // while every third-party launcher is temporarily absent.
        return reconciled
    }

    fun current(): List<String> = components

    fun save(newComponents: List<String>) {
        components = newComponents.toList()
        preferences.edit()
            .putString(PINNED_APPS_KEY, newComponents.joinToString(PIN_SEPARATOR))
            .apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "launcher_preferences"
        const val PINNED_APPS_KEY = "pinned_apps"
        const val PIN_SEPARATOR = "|"
    }
}
