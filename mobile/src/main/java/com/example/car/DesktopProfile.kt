package com.yohuadan.bj40launcher

import android.content.Context
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

internal enum class Lighting { AUTO, DAY, NIGHT }
internal enum class PanelOrder(val slots: List<Int>) {
    CLASSIC(listOf(0, 1, 2)), MUSIC_LEFT(listOf(2, 1, 0)), SHORTCUTS_LEFT(listOf(1, 0, 2))
}
internal enum class ArtStyle { DUSK, SPACE, MINIMAL }

internal data class DesktopProfile(
    val owner: String = "",
    val greeting: String = "",
    val lighting: Lighting = Lighting.AUTO,
    val order: PanelOrder = PanelOrder.CLASSIC,
    val art: ArtStyle = ArtStyle.DUSK,
    val adaptiveColor: Boolean = true,
    val carMotion: Boolean = true,
    val rear: Boolean = false,
    val options: CabinOptions = CabinOptions(),
    val performance: Performance = Performance.BALANCED
) {
    fun night(hour: Int) = lighting.isNight(hour)

    // A performance cap never overwrites the user's individual choices.
    val effectiveOptions get() = when (performance) {
        Performance.FAST -> options.with(Option.MOTION, 1)
        Performance.BALANCED -> options
        Performance.VISUAL -> options.with(Option.MOTION, 0)
    }

    fun save(context: Context) {
        context.getSharedPreferences("desktop", Context.MODE_PRIVATE).edit()
            .putString("profile", json().toString()).apply()
    }

    fun json() = JSONObject().apply {
        put("owner", owner)
        put("greeting", greeting)
        put("lighting", lighting.name)
        put("performance", performance.name)
        put("order", order.name)
        put("art", art.name)
        put("adaptiveColor", adaptiveColor)
        put("carMotion", carMotion)
        put("rear", rear)
        put("options", options.json())
    }

    companion object {
        fun defaults() = DesktopProfile(options = MusicEffects.LIGHT.applyTo(CabinOptions()))

        fun load(context: Context): DesktopProfile {
            val raw = context.getSharedPreferences("desktop", Context.MODE_PRIVATE)
                .getString("profile", null) ?: return defaults()
            return runCatching { parse(JSONObject(raw)) }.getOrDefault(DesktopProfile())
        }

        fun parse(o: JSONObject) = DesktopProfile(
            o.field("owner", 12), o.field("greeting", 22),
            Lighting.valueOf(o.field("lighting")), PanelOrder.valueOf(o.field("order")),
            ArtStyle.valueOf(o.field("art")), o.flag("adaptiveColor"), o.flag("carMotion"), o.flag("rear"),
            CabinOptions.parse(o.optJSONObject("options")),
            Performance.valueOf(o.optString("performance", Performance.BALANCED.name))
        )
    }
}

private fun JSONObject.field(key: String, limit: Int = 64) =
    (get(key) as String).also { require(it.length <= limit && it.none(Char::isISOControl)) }

private fun JSONObject.flag(key: String) = get(key) as Boolean

internal data class DesktopBackup(
    val profile: DesktopProfile,
    val favorites: List<String>,
    val musicPackage: String,
    val wallpaper: WallpaperSelection,
    val track: AudioTrackStyle,
    val theme: MusicTheme,
    val motion: Boolean,
    val autoHide: Boolean,
    val page: LayoutMode,
    val follow: Boolean = false,
    val island: IslandBackup? = null,
    val navigation: Boolean? = null
) {
    fun encode(): String = JSONObject().apply {
        put("format", CarPlatform.backupFormat)
        put("version", 2)
        put("profile", profile.json())
        put("favorites", JSONArray(favorites))
        put("musicPackage", musicPackage)
        put("wallpaper", wallpaper.name)
        put("track", track.name)
        put("theme", theme.name)
        put("motion", motion)
        put("autoHide", autoHide)
        put("page", page.name)
        put("follow", follow)
        island?.let { put("island", it.encode()) }
        navigation?.let { put("navigation", it) }
    }.toString(2)

    fun restore(context: Context) {
        profile.save(context)
        island?.restore(context)
        navigation?.let {
            context.getSharedPreferences("navigation", Context.MODE_PRIVATE).edit().putBoolean("listen", it).apply()
        }
        MusicAppStore(context).follow = follow
        FavoritesStore(context).save(favorites)
        val prefs = context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
        prefs.edit().putString("selected_music_package", musicPackage.ifBlank { null }).apply()
        val backgrounds = WallpaperStore(context)
        // An imported file never grants access to another document or supplies a URI.
        if (wallpaper != WallpaperSelection.CUSTOM) backgrounds.saveBuiltIn(wallpaper)
        backgrounds.saveAudioTrackStyle(track)
        MusicThemeStore(context).also {
            it.theme = theme
            it.motion = motion
            it.autoHide = autoHide
        }
        LayoutModeStore(context).save(page)
    }

    companion object {
        fun capture(context: Context): DesktopBackup {
            val music = MusicThemeStore(context)
            val wallpaper = WallpaperStore(context)
            val prefs = context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
            return DesktopBackup(
                DesktopProfile.load(context),
                prefs.getString("pinned_apps", null)?.split('|')?.filter(String::isNotBlank).orEmpty(),
                MusicAppStore(context).selectedPackage().orEmpty(),
                wallpaper.loadSelection(), wallpaper.loadAudioTrackStyle(),
                music.theme, music.motion, music.autoHide, LayoutModeStore(context).load(), MusicAppStore(context).follow,
                IslandBackup.capture(context),
                context.getSharedPreferences("navigation", Context.MODE_PRIVATE).getBoolean("listen", true)
            )
        }

        fun decode(raw: String): DesktopBackup {
            require(raw.length <= MAX_BACKUP_CHARS)
            val o = JSONObject(raw)
            require(o.field("format") == CarPlatform.backupFormat && o.get("version") in listOf(1, 2))
            val items = o.getJSONArray("favorites")
            require(items.length() <= 6)
            val pins = List(items.length()) {
                (items.get(it) as String).also { key ->
                    require(key.length <= 512 && '|' !in key && ComponentName.unflattenFromString(key) != null)
                }
            }
            require(pins.distinct().size == pins.size)
            val app = o.field("musicPackage", 255)
            require(app.isEmpty() || app.matches(Regex("[a-zA-Z][a-zA-Z0-9_.]*")))
            return DesktopBackup(
                DesktopProfile.parse(o.getJSONObject("profile")), pins, app,
                WallpaperSelection.valueOf(o.field("wallpaper")),
                AudioTrackStyle.valueOf(o.field("track")), MusicTheme.valueOf(o.field("theme")),
                o.flag("motion"), o.flag("autoHide"), LayoutMode.valueOf(o.field("page")), o.optBoolean("follow", false),
                if (o.has("island")) IslandBackup.decode(o.getJSONObject("island")) else null,
                if (o.has("navigation")) o.flag("navigation") else null
            )
        }
    }
}

internal fun wallpaperAccent(bitmap: Bitmap): Int {
    val hsv = FloatArray(3)
    var best = 0f
    var hue = 194f
    for (row in 1..7) for (column in 1..11) {
        Color.colorToHSV(bitmap.getPixel(bitmap.width * column / 12, bitmap.height * row / 8), hsv)
        val score = hsv[1] * hsv[2]
        if (score > best) {
            hue = hsv[0]
            best = score
        }
    }
    return Color.HSVToColor(floatArrayOf(hue, 0.54f, 1f))
}
