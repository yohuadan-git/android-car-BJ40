package com.yohuadan.bj40launcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject

internal const val MAX_BACKUP_CHARS = 262144

internal data class IslandBackup(val style: IslandStyle, val rule: IslandRule, val enabled: Boolean) {
    fun encode() = JSONObject().apply {
        put("enabled", enabled)
        put("mode", rule.mode.name)
        put("packages", JSONArray(rule.packages.sorted()))
        with(style) {
            put("skin", skin.name)
            put("day", daySkin.name)
            put("night", nightSkin.name)
            put("automatic", automatic)
            put("width", width)
            put("height", height)
            put("font", font)
            put("opacity", opacity)
            put("radius", radius)
            put("x", x)
            put("y", y)
            put("locked", locked)
            put("snap", snap)
            put("passthrough", passthrough)
            put("wave", wave)
            put("art", art)
            put("delay", delay)
            put("scroll", scroll)
        }
    }

    fun restore(context: Context) {
        val settings = IslandSettings(context)
        settings.save(style)
        settings.rule = rule
        settings.enabled = enabled && Settings.canDrawOverlays(context) &&
            context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(
                ComponentName(context, MediaNotificationListener::class.java)
            )
    }

    companion object {
        fun capture(context: Context) = IslandSettings(context).run { IslandBackup(read(), rule, enabled) }

        fun decode(data: JSONObject): IslandBackup {
            fun number(key: String, range: IntRange) = (data.get(key) as Int).also { require(it in range) }
            fun flag(key: String) = data.get(key) as Boolean
            val array = data.getJSONArray("packages")
            val packages = List(array.length()) {
                (array.get(it) as String).also { name ->
                    require(name.length in 1..255 && name.all { c -> c.isLetterOrDigit() || c == '.' || c == '_' })
                }
            }.toSet()
            val style = IslandStyle(
                skin = IslandSkin.valueOf(data.getString("skin")),
                daySkin = IslandSkin.valueOf(data.getString("day")),
                nightSkin = IslandSkin.valueOf(data.getString("night")),
                automatic = flag("automatic"), scroll = flag("scroll"),
                width = number("width", 320..1000), height = number("height", 52..100),
                font = number("font", 18..38), opacity = number("opacity", 0..100),
                radius = number("radius", 0..50), x = number("x", -1..65535), y = number("y", 0..65535),
                locked = flag("locked"), snap = flag("snap"), passthrough = flag("passthrough"),
                wave = flag("wave"), art = flag("art"), delay = number("delay", 3..15)
            )
            return IslandBackup(style, IslandRule(IslandMode.valueOf(data.getString("mode")), packages), flag("enabled"))
        }
    }
}
