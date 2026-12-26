package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

internal enum class IslandSkin(val label: Int, val base: Int, val end: Int, val accent: Int) {
    BLACK(R.string.skin_black, 0x050709, 0x060910, 0x74f9ce),
    ICE(R.string.skin_ice, 0x213750, 0x587c99, 0x97e9ff),
    TRAIL(R.string.skin_trail, 0x121314, 0x292723, 0xff9a32),
    GOLD(R.string.skin_gold, 0x3d271a, 0x100d0d, 0xf3cc86),
    ALBUM(R.string.skin_album, 0x51345f, 0xa34663, 0xffc2d8),
    CLEAR(R.string.skin_clear, 0x111c24, 0x050711, 0xffffff),
    NEON(R.string.skin_neon, 0x080922, 0x0b0920, 0x95edff),
    NIGHT(R.string.skin_night, 0x060505, 0x060505, 0xdca35c);

    val tint get() = accent or Color.BLACK
    val ink get() = when (this) {
        NIGHT -> tint
        GOLD -> 0xffffefcf.toInt()
        else -> Color.WHITE
    }
    val minimal get() = this == CLEAR || this == NIGHT
}

internal data class IslandStyle(
    val skin: IslandSkin = IslandSkin.TRAIL,
    val width: Int = 520,
    val height: Int = 64,
    val font: Int = 26,
    val opacity: Int = 90,
    val radius: Int = 32,
    val x: Int = -1,
    val y: Int = 48,
    val locked: Boolean = false,
    val snap: Boolean = true,
    val passthrough: Boolean = false,
    val wave: Boolean = true,
    val art: Boolean = true,
    val delay: Int = 5,
    val scroll: Boolean = true,
    val automatic: Boolean = false,
    val daySkin: IslandSkin = IslandSkin.TRAIL,
    val nightSkin: IslandSkin = IslandSkin.NIGHT
) {
    fun skinAt(hour: Int, lighting: Lighting = Lighting.AUTO): IslandSkin = when {
        !automatic -> skin
        lighting.isNight(hour) -> nightSkin
        else -> daySkin
    }

    fun active(lighting: Lighting): IslandStyle = copy(
        skin = skinAt(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY), lighting)
    )
}

internal data class IslandBounds(val left: Int, val top: Int, val width: Int, val height: Int)

internal fun IslandStyle.bounds(screenWidth: Int, screenHeight: Int, open: Boolean): IslandBounds {
    val dock = CarPlatform.dockWidth(screenWidth)
    val available = (screenWidth - dock).coerceAtLeast(1)
    val w = min(width, available)
    val h = min(height, screenHeight)
    val left = (if (x < 0) dock + (available - w) / 2 else x).coerceIn(dock, screenWidth - w)
    val top = y.coerceIn(0, screenHeight - h)
    if (!open) return IslandBounds(left, top, w, h)
    val wide = maxOf(w, 632).coerceAtMost(available)
    val panelHeight = if (CarPlatform.universal) min(216, (216 * wide + 631) / 632) else 216
    val tall = min(panelHeight, screenHeight)
    val expandedY = if (top + tall <= screenHeight) top else (top + h - tall).coerceAtLeast(0)
    return IslandBounds((left + (w - wide) / 2).coerceIn(dock, screenWidth - wide), expandedY, wide, tall)
}

internal fun IslandStyle.snapped(screenWidth: Int, screenHeight: Int): IslandStyle {
    val b = bounds(screenWidth, screenHeight, false)
    val left = CarPlatform.dockWidth(screenWidth)
    val center = (screenWidth + left - b.width) / 2
    val right = screenWidth - b.width
    val bottom = screenHeight - b.height
    val targetX = when {
        !snap -> b.left
        abs(b.left - center) <= 25 -> -1
        b.left - left < 20 -> left
        right - b.left < 20 -> right
        else -> b.left
    }
    return copy(x = targetX, y = when {
        !snap -> b.top
        b.top < 20 -> 0
        bottom - b.top < 20 -> bottom
        else -> b.top
    })
}

internal class IslandSurface(
    private val style: IslandStyle, private val expanded: Boolean, private val albumColor: Int?
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()
    private var color: Shader? = null
    private var border: Shader? = null

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 2 || h <= 2) return
        val skin = style.skin
        shape.rewind()
        val radius = style.radius.toFloat().coerceAtMost(h / 2)
        if (skin == IslandSkin.TRAIL) {
            val cut = min(radius, 16f)
            shape.moveTo(cut, 1f)
            shape.lineTo(w-cut, 1f)
            shape.lineTo(w-1, cut)
            shape.lineTo(w-1, h-cut)
            shape.lineTo(w-cut, h-1)
            shape.lineTo(cut, h-1)
            shape.lineTo(1f, h-cut)
            shape.lineTo(1f, cut)
            shape.close()
        } else shape.addRoundRect(1f, 1f, w-1, h-1, radius, radius, Path.Direction.CW)
        val start = if (skin == IslandSkin.ALBUM && albumColor != null) albumColor else skin.base or Color.BLACK
        val end = if (skin == IslandSkin.ALBUM && albumColor != null) 0xff151222.toInt() else skin.end or Color.BLACK
        color = LinearGradient(0f, 0f, w, h, start, end, Shader.TileMode.CLAMP)
        if (skin == IslandSkin.NEON) border = LinearGradient(0f, 0f, w, h, skin.tint,
            0xffdf64ff.toInt(), Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val skin = style.skin
        if (skin == IslandSkin.CLEAR && !expanded) return
        paint.style = Paint.Style.FILL
        paint.shader = color
        paint.alpha = if (skin == IslandSkin.CLEAR) style.opacity * 2 else style.opacity * 255 / 100
        canvas.drawPath(shape, paint)
        paint.style = Paint.Style.STROKE
        paint.shader = border
        paint.strokeWidth = 2f
        paint.color = skin.tint
        paint.alpha = when (skin) {
            IslandSkin.BLACK, IslandSkin.NIGHT, IslandSkin.CLEAR -> 48
            IslandSkin.ICE -> 150
            else -> 232
        }
        canvas.drawPath(shape, paint)
        if (skin == IslandSkin.TRAIL) {
            for (i in 0..4) {
                val x = 94f + i * 9
                canvas.drawLine(x, 6f, x + 3, 1f, paint)
            }
        }
    }
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
}

/** Redraw only the six bars at most ten times a second, with no independent audio session. */
internal class IslandBars(context: Context) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val levels = FloatArray(6)
    private var lastSample = 0L
    enum class Mode { OFF, DECORATIVE, CAPTURE }
    var mode = Mode.OFF
        set(value) {
            if (field == value) return
            field = value
            lastSample = 0L
            levels.fill(0f)
            invalidate()
        }

    fun tint(color: Int) {
        brush.color = color
        invalidate()
    }

    fun sample(data: ByteArray) {
        if (mode != Mode.CAPTURE || data.isEmpty()) return
        lastSample = SystemClock.uptimeMillis()
        for (i in levels.indices) {
            var peak = 0f
            for (j in i * data.size / 6 until (i + 1) * data.size / 6) {
                peak = maxOf(peak, abs((data[j].toInt() and 255) - 128) / 128f)
            }
            levels[i] = maxOf(peak, levels[i] * 0.65f)
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val step = width / 6f
        val mid = height / 2f
        for (i in levels.indices) {
            val amplitude = when (mode) {
                Mode.OFF -> 0f
                Mode.CAPTURE -> if (lastSample > 0 && now - lastSample < 500) levels[i] else 0f
                Mode.DECORATIVE -> 0.42f + 0.34f * sin(now % 60000 * 0.009f + i * 2.3f) + 0.12f * sin(i + now % 60000 * 0.016f)
            }
            val h = mid * (0.14f + amplitude * 0.84f)
            canvas.drawRoundRect(i * step, mid-h, i * step + step * 0.58f, mid+h, 3f, 3f, brush)
        }
        if (mode != Mode.OFF && isShown && windowVisibility == VISIBLE) postInvalidateDelayed(100)
    }
}
