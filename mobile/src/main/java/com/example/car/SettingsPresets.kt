package com.yohuadan.bj40launcher

internal enum class Performance { FAST, BALANCED, VISUAL }

internal enum class LyricPreset(val size: Int, val weight: Int, val tone: Int, val lines: Int) {
    STANDARD(0, 0, 0, 0), LARGE(1, 0, 0, 2), SIMPLE(1, 1, 1, 1);

    fun applyTo(options: CabinOptions) = options.with(Option.SIZE, size).with(Option.WEIGHT, weight)
        .with(Option.TONE, tone).with(Option.LINES, lines)

    fun matches(options: CabinOptions) = options[Option.SIZE] == size && options[Option.WEIGHT] == weight &&
        options[Option.TONE] == tone && options[Option.LINES] == lines
}

internal enum class MusicEffects(val spin: Int, val progress: Int, val immersive: Int) {
    FULL(0, 0, 0), LIGHT(1, 2, 1), STILL(0, 3, 3);

    fun applyTo(options: CabinOptions) = options.with(Option.SPIN, spin)
        .with(Option.PROGRESS_WAVE, progress).with(Option.IMMERSIVE_WAVE, immersive)

    fun matches(options: CabinOptions, motion: Boolean) = if (!motion) this == STILL else
        this != STILL && options[Option.SPIN] == spin && options[Option.PROGRESS_WAVE] == progress &&
            options[Option.IMMERSIVE_WAVE] == immersive
}

internal enum class IslandSize(val width: Int, val height: Int, val font: Int, val radius: Int) {
    SMALL(420, 56, 22, 28), STANDARD(520, 64, 26, 32), LARGE(680, 80, 32, 40);

    fun applyTo(style: IslandStyle) = style.copy(width = width, height = height, font = font, radius = radius)
}

internal fun Lighting.isNight(hour: Int) = this == Lighting.NIGHT || (this == Lighting.AUTO && hour !in 7..18)
