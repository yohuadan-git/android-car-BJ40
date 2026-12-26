package com.yohuadan.bj40launcher

import android.content.Context
import android.content.SharedPreferences

// Old firmware or a partial restore can leave a key with the wrong XML type.
// Fall back for that key only. Never clear the store or rewrite data on read.
internal fun Context.launcherPreferences(name: String): SharedPreferences =
    LauncherPreferences(getSharedPreferences(name, Context.MODE_PRIVATE))

private class LauncherPreferences(private val source: SharedPreferences) : SharedPreferences by source {
    private inline fun <T> read(default: T, value: () -> T): T = try {
        value()
    } catch (_: ClassCastException) {
        default
    }

    override fun getString(key: String, defValue: String?) = read(defValue) { source.getString(key, defValue) }
    override fun getBoolean(key: String, defValue: Boolean) = read(defValue) { source.getBoolean(key, defValue) }
    override fun getInt(key: String, defValue: Int) = read(defValue) { source.getInt(key, defValue) }
    override fun getLong(key: String, defValue: Long) = read(defValue) { source.getLong(key, defValue) }
    override fun getStringSet(key: String, defValues: MutableSet<String>?) =
        read(defValues) { source.getStringSet(key, defValues) }
}
