package com.yohuadan.bj40launcher

import org.json.JSONObject

internal enum class Option(val title: Int, val choices: Int, val count: Int) {
    ANGLE(R.string.garage_angle, R.array.garage_angles, 5),
    COLOR(R.string.garage_paint, R.array.garage_colors, 6),
    ENV(R.string.garage_env, R.array.garage_scenes, 5),
    LIGHT(R.string.garage_lamp, R.array.garage_lamps, 3),
    ALERT(R.string.badge_title, R.array.badge_modes, 2),
    MOTION(R.string.motion_title, R.array.motion_modes, 2),
    SIZE(R.string.text_size, R.array.text_sizes, 3),
    WEIGHT(R.string.text_weight, R.array.text_weights, 2),
    TONE(R.string.text_tone, R.array.text_tones, 4),
    LINES(R.string.line_count, R.array.line_counts, 4),
    BRIGHT(R.string.bg_light, R.array.bg_lights, 3),
    BLUR(R.string.bg_blur, R.array.bg_blurs, 3),
    SPIN(R.string.spin_rate, R.array.spin_rates, 3),
    GAIN(R.string.gain, R.array.gains, 3),
    DELAY(R.string.hide_time, R.array.hide_times, 5),
    DAY(R.string.day_skin, 0, 9),
    NIGHT(R.string.night_skin, 0, 9),
    BACKGROUND(R.string.bg_style, R.array.bg_styles, 3),
    PROGRESS_WAVE(R.string.progress_wave, R.array.progress_waves, 4),
    IMMERSIVE_WAVE(R.string.immersive_wave, R.array.immersive_waves, 4)
}

internal data class CabinOptions(
    val values: Map<Option, Int> = emptyMap(),
    val plate: String = "",
    val autoName: Boolean = true,
    val customName: String = ""
) {
    operator fun get(key: Option) = values[key] ?: if (key == Option.LIGHT) 1 else 0
    fun with(key: Option, index: Int) = copy(values = values + (key to index))
    val motion get() = this[Option.MOTION] == 0
    // Older versions allowed the theme switch and "always visible" delay to disagree.
    fun hideChoice(autoHide: Boolean): Int = when {
        !autoHide -> 4
        this[Option.DELAY] == 4 -> 0
        else -> this[Option.DELAY]
    }

    val delaySeconds get() = when (this[Option.DELAY]) {
        1 -> 3
        2 -> 10
        3 -> 15
        else -> 5
    }

    fun theme(night: Boolean, fallback: MusicTheme) =
        MusicTheme.entries.getOrNull(this[if (night) Option.NIGHT else Option.DAY] - 1)
            ?.takeIf { it in MusicTheme.visible } ?: MusicTheme.forDisplay(fallback)

    fun json() = JSONObject().apply {
        put("plate", plate)
        put("autoName", autoName)
        put("customName", customName)
        values.forEach { (key, value) -> put(key.name, value) }
    }

    companion object {
        fun parse(raw: JSONObject?): CabinOptions {
            if (raw == null) return CabinOptions()
            val values = Option.entries.filter { raw.has(it.name) }.associateWith {
                (raw.get(it.name) as Int).also { index -> require(index in 0 until it.count) }
            }
            val plate = raw.get("plate") as String
            require(plate.length <= 9 && plate.none(Char::isISOControl))
            val name = raw.optString("customName", "")
            require(name.length <= 22 && name.none(Char::isISOControl))
            return CabinOptions(values, plate, raw.optBoolean("autoName", true), name)
        }
    }
}
