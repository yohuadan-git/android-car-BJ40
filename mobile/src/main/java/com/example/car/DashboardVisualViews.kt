package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathEffect
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** 静态壁纸绘制器：不启动动画，避免持续占用车机 GPU。 */
internal class AuroraBackgroundView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var wallpaperActive = false
    private var wallpaperStyle = WallpaperSelection.AURORA
    private var layers: List<WallpaperLayer> = emptyList()

    fun setWallpaperStyle(style: WallpaperSelection) {
        val resolved = if (style == WallpaperSelection.CUSTOM) WallpaperSelection.AURORA else style
        if (wallpaperStyle == resolved) return
        wallpaperStyle = resolved
        rebuildLayers()
    }

    fun setWallpaperActive(active: Boolean) {
        if (wallpaperActive == active) return
        wallpaperActive = active
        rebuildLayers()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildLayers()
    }

    /** 壁纸是静态画面，几何与渐变只在尺寸或选择变化时重建一次。 */
    private fun rebuildLayers() {
        if (width <= 0 || height <= 0) {
            layers = emptyList()
            return
        }
        val builder = WallpaperLayers(width.toFloat(), height.toFloat())
        if (wallpaperActive) {
            builder.photoScrim()
        } else {
            when (wallpaperStyle) {
                WallpaperSelection.AURORA -> builder.aurora()
                WallpaperSelection.MIDNIGHT -> builder.midnight()
                WallpaperSelection.OCEAN -> builder.ocean()
                WallpaperSelection.SUNSET -> builder.sunset()
                WallpaperSelection.CYBER_GRID -> builder.cyberGrid()
                WallpaperSelection.HUD_CIRCUIT -> builder.hudCircuit()
                WallpaperSelection.DIGITAL_NEBULA -> builder.digitalNebula()
                WallpaperSelection.CUSTOM -> builder.aurora()
            }
        }
        layers = builder.build()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val current = layers
        for (index in current.indices) {
            when (val layer = current[index]) {
                is WallpaperLayer.ShaderRect -> {
                    paint.style = Paint.Style.FILL
                    paint.color = Color.WHITE
                    paint.shader = layer.shader
                    canvas.drawRect(layer.left, layer.top, layer.right, layer.bottom, paint)
                }
                is WallpaperLayer.Stroke -> {
                    paint.style = Paint.Style.STROKE
                    paint.strokeCap = if (layer.round) Paint.Cap.ROUND else Paint.Cap.BUTT
                    paint.strokeWidth = layer.width
                    paint.pathEffect = layer.effect
                    paint.color = layer.color
                    paint.shader = layer.shader
                    canvas.drawPath(layer.path, paint)
                    paint.pathEffect = null
                }
                is WallpaperLayer.Fill -> {
                    paint.style = Paint.Style.FILL
                    paint.color = layer.color
                    paint.shader = layer.shader
                    canvas.drawPath(layer.path, paint)
                }
            }
            paint.shader = null
        }
    }
}

/** 一张壁纸的绘制指令，onDraw 只回放这些指令。 */
private sealed class WallpaperLayer {
    class ShaderRect(val shader: Shader, val left: Float, val top: Float, val right: Float, val bottom: Float) :
        WallpaperLayer()

    class Stroke(
        val path: Path,
        val color: Int,
        val width: Float,
        val round: Boolean = false,
        val shader: Shader? = null,
        dash: FloatArray? = null
    ) : WallpaperLayer() {
        /** 虚线效果在构建时生成，绘制路径保持零分配。 */
        val effect: PathEffect? = dash?.let { DashPathEffect(it, 0f) }
    }

    class Fill(val path: Path, val color: Int, val shader: Shader? = null) : WallpaperLayer()
}

/** 七张内置壁纸的科技感构图，坐标全部按宽高比例生成以适配不同窗口。 */
private class WallpaperLayers(private val w: Float, private val h: Float) {
    private val layers = ArrayList<WallpaperLayer>(56)
    private val unit = min(w, h)

    fun build(): List<WallpaperLayer> = layers

    // ---------------------------------------------------------------- 壁纸构图

    /** 极光：多层光带下挂光须，并保留一张频谱曲线。 */
    fun aurora() {
        base(linear(intArrayOf(BG_TOP, BG_MIDDLE, BG_BOTTOM), 0f, 0f, 0f, h))
        base(radial(w * 0.28f, h * 0.6f, w * 0.7f, AURORA_BLOOM, AURORA_BLOOM_STOPS))
        curtains(1f)
        stars(36, Color.argb(125, 190, 225, 255), 0.62f)
        spectrumCurve()
        vignette()
    }

    /** 午夜：工程蓝图网格、瞄准环与中轴光轨。 */
    fun midnight() {
        base(linear(intArrayOf(Color.rgb(2, 6, 14), Color.rgb(9, 22, 39), Color.rgb(4, 9, 19)), 0f, 0f, w, h))
        blueprintGrid(28, 12)
        val rail = linePath(0f, h * 0.5f, w, h * 0.5f)
        glow(rail, unit * 0.0035f, linear(ALONG_RAIL, 0f, 0f, w, 0f))
        reticle(w * 0.235f, h * 0.44f, unit * 0.13f, Color.argb(110, 120, 220, 255))
        reticle(w * 0.805f, h * 0.63f, unit * 0.085f, Color.argb(85, 120, 220, 255))
        frame(Color.argb(58, 99, 199, 245))
        stars(18, Color.argb(78, 166, 226, 255), 0.5f)
        vignette()
    }

    /** 深海：等深线同心环、涌浪光带与声呐扇形。 */
    fun ocean() {
        base(radial(w * 0.68f, h * 0.38f, w * 0.8f, OCEAN_CORE, OCEAN_CORE_STOPS))
        val centerX = w * 0.68f
        val centerY = h * 0.38f
        val contours = Path()
        for (ring in 1..10) {
            val radius = unit * (0.1f + ring * 0.082f)
            contours.addOval(
                RectF(centerX - radius * 1.5f, centerY - radius, centerX + radius * 1.5f, centerY + radius),
                Path.Direction.CW
            )
        }
        stroke(contours, Color.argb(46, 66, 226, 219), unit * 0.0024f)
        val sonar = Path()
        for (sweep in 1..3) {
            val radius = unit * (0.18f + sweep * 0.11f)
            sonar.addArc(RectF(centerX - radius, centerY - radius, centerX + radius, centerY + radius), -34f, 68f)
        }
        stroke(sonar, Color.argb(80, 120, 240, 235), unit * 0.0045f, dash = floatArrayOf(unit * 0.02f, unit * 0.024f))
        fill(dot(centerX, centerY, unit * 0.012f), Color.argb(210, 180, 255, 250))
        waves()
        ruler(h - unit * 0.075f, Color.argb(52, 66, 226, 219))
        vignette()
    }

    /** 暮色：落日辉光、递减扫描带与地平线光轨。 */
    fun sunset() {
        val horizon = h * 0.64f
        base(linear(intArrayOf(Color.rgb(30, 10, 46), Color.rgb(74, 25, 58), Color.rgb(9, 15, 30)), 0f, 0f, w, h))
        base(radial(w * 0.72f, horizon, w * 0.44f, SUNSET_BLOOM, SUNSET_BLOOM_STOPS))
        base(radial(w * 0.18f, h * 0.2f, w * 0.34f, intArrayOf(Color.argb(58, 74, 60, 180), Color.TRANSPARENT), null))
        val sun = Path()
        sun.addCircle(w * 0.72f, horizon, unit * 0.17f, Path.Direction.CW)
        glow(sun, unit * 0.004f, linear(SUNSET_RAIL, 0f, 0f, w, 0f))
        val bands = Path()
        for (index in 0 until 18) {
            val ratio = index / 18f
            val centerY = horizon - ratio * ratio * horizon * 0.9f
            val thickness = (1f - ratio) * unit * 0.011f + 1f
            bands.addRect(0f, centerY - thickness * 0.5f, w, centerY + thickness * 0.5f, Path.Direction.CW)
        }
        fill(bands, Color.argb(130, 255, 255, 255), linear(WARM_BAND, 0f, 0f, 0f, horizon))
        val rail = linePath(0f, horizon, w, horizon)
        glow(rail, unit * 0.0035f, linear(SUNSET_RAIL, 0f, 0f, w, 0f))
        val posts = Path()
        for (index in 0..24) {
            val x = index * w / 24f
            posts.moveTo(x, horizon)
            posts.lineTo(x, horizon + unit * (0.055f - 0.03f * index / 24f))
        }
        stroke(posts, Color.argb(70, 255, 170, 120), unit * 0.0028f)
        stars(20, Color.argb(95, 200, 220, 255), 0.4f)
        vignette()
    }

    /** 透视网格：地平线光带、汇聚射线与数据立柱。 */
    fun cyberGrid() {
        val horizon = h * 0.42f
        base(linear(intArrayOf(Color.rgb(2, 7, 15), Color.rgb(6, 36, 48), Color.rgb(2, 10, 18)), 0f, 0f, 0f, h))
        band(horizon, unit * 0.14f, HORIZON_BAND)
        val rays = Path()
        for (index in 0..20) {
            rays.moveTo(w * 0.5f, horizon)
            rays.lineTo(w * 0.5f + (index - 10f) * w * 0.13f, h)
        }
        stroke(
            rays,
            Color.argb(72, 54, 215, 225),
            unit * 0.0022f,
            shader = linear(ACROSS_RAYS, w * 0.5f, horizon, w * 0.5f, h)
        )
        val depth = Path()
        for (index in 1..12) {
            val ratio = index / 12f
            val y = horizon + ratio * ratio * (h - horizon)
            depth.moveTo(0f, y)
            depth.lineTo(w, y)
        }
        stroke(depth, Color.argb(88, 54, 215, 225), unit * 0.0026f)
        pillars(horizon)
        val nodes = Path()
        for (index in 0..8) {
            nodes.addCircle(w * (0.06f + index * 0.11f), horizon, unit * 0.008f, Path.Direction.CW)
        }
        fill(nodes, Color.argb(185, 140, 245, 255))
        glow(linePath(0f, horizon, w, horizon), unit * 0.003f, linear(ACROSS_RAYS, 0f, 0f, w, 0f))
        frame(Color.argb(52, 54, 215, 225))
        vignette()
    }

    /** HUD 电路：过孔阵列、直角走线、芯片封装与阻焊遮罩。 */
    fun hudCircuit() {
        base(linear(intArrayOf(Color.rgb(3, 15, 22), Color.rgb(8, 42, 46), Color.rgb(2, 9, 16)), 0f, 0f, w, h))
        base(radial(w * 0.5f, h * 0.5f, w * 0.56f, intArrayOf(Color.argb(72, 6, 30, 38), Color.TRANSPARENT), null))
        val vias = Path()
        for (column in 0..24) {
            for (row in 0..9) {
                vias.addCircle(column * w / 24f, row * h / 9f, unit * 0.0032f, Path.Direction.CW)
            }
        }
        fill(vias, Color.argb(38, 76, 230, 216))
        traces()
        chips()
        frame(Color.argb(50, 76, 230, 216))
        vignette()
    }

    /** 数字星云：斜向晶格、星座连线、轨道环与星点。 */
    fun digitalNebula() {
        base(radial(w * 0.62f, h * 0.38f, w * 0.72f, NEBULA_CORE, NEBULA_CORE_STOPS))
        base(radial(w * 0.24f, h * 0.72f, w * 0.36f, intArrayOf(withAlpha(NEBULA_VIOLET, 95), Color.TRANSPARENT), null))
        lattice()
        constellation()
        orbitRing()
        stars(46, Color.argb(130, 166, 226, 255), 0.92f)
        flares()
        vignette()
    }

    /** 本地照片上的减光遮罩：保留极光质感，同时保证前景卡片可读。 */
    fun photoScrim() {
        base(linear(PHOTO_SCRIM, 0f, 0f, 0f, h, PHOTO_SCRIM_STOPS))
        curtains(0.42f)
        ruler(h - unit * 0.07f, Color.argb(38, 150, 210, 240))
        vignette(70)
    }

    // ---------------------------------------------------------------- 共用图元

    private fun curtains(alpha: Float) {
        val teal = Path().apply {
            moveTo(-w * 0.1f, h * 0.72f)
            cubicTo(w * 0.18f, h * 0.38f, w * 0.38f, h * 0.78f, w * 0.7f, h * 0.22f)
            cubicTo(w * 0.86f, -h * 0.02f, w * 1.02f, h * 0.2f, w * 1.12f, h * 0.05f)
        }
        glow(teal, h * 0.07f, linear(CURTAIN_TEAL, 0f, h, w, 0f), alpha)
        val violet = Path().apply {
            moveTo(-w * 0.05f, h * 0.48f)
            cubicTo(w * 0.22f, h * 0.12f, w * 0.43f, h * 0.62f, w * 0.74f, h * 0.16f)
        }
        glow(violet, h * 0.045f, linear(CURTAIN_VIOLET, 0f, 0f, w, h), alpha)
        val cyan = Path().apply {
            moveTo(w * 0.02f, h * 0.9f)
            cubicTo(w * 0.28f, h * 0.68f, w * 0.5f, h * 0.98f, w * 0.76f, h * 0.74f)
            cubicTo(w * 0.88f, h * 0.62f, w * 0.96f, h * 0.7f, w * 1.04f, h * 0.58f)
        }
        glow(cyan, h * 0.018f, linear(CURTAIN_CYAN, 0f, 0f, w, 0f), alpha)
        val fringe = Path()
        for (index in 0 until 30) {
            val x = (index + 0.5f) / 30f * w
            val top = h * (0.52f + 0.24f * sin(index * 0.62f))
            fringe.moveTo(x, top)
            fringe.lineTo(x, top + h * (0.04f + 0.055f * abs(sin(index * 1.37f))))
        }
        stroke(
            fringe,
            Color.argb((96 * alpha).toInt(), 150, 240, 235),
            unit * 0.005f,
            round = true,
            shader = linear(VERTICAL_FADE, 0f, h * 0.35f, 0f, h)
        )
    }

    /** 蓝图网格：细格线打底，每 4 格一条主线。 */
    private fun blueprintGrid(columns: Int, rows: Int) {
        val minor = Path()
        val major = Path()
        for (index in 0..columns) {
            val x = index * w / columns
            val target = if (index % 4 == 0) major else minor
            target.moveTo(x, 0f)
            target.lineTo(x, h)
        }
        for (index in 0..rows) {
            val y = index * h / rows
            val target = if (index % 4 == 0) major else minor
            target.moveTo(0f, y)
            target.lineTo(w, y)
        }
        stroke(minor, Color.argb(26, 99, 199, 245), unit * 0.0018f)
        stroke(major, Color.argb(54, 99, 199, 245), unit * 0.003f)
    }

    /** 瞄准环：同心圆配四向刻度，作为 HUD 视觉锚点。 */
    private fun reticle(cx: Float, cy: Float, radius: Float, color: Int) {
        val rings = Path()
        rings.addCircle(cx, cy, radius, Path.Direction.CW)
        rings.addCircle(cx, cy, radius * 0.62f, Path.Direction.CW)
        stroke(rings, color, unit * 0.0034f)
        val marks = Path()
        marks.moveTo(cx - radius - unit * 0.04f, cy)
        marks.lineTo(cx - radius * 0.78f, cy)
        marks.moveTo(cx + radius * 0.78f, cy)
        marks.lineTo(cx + radius + unit * 0.04f, cy)
        marks.moveTo(cx, cy - radius - unit * 0.04f)
        marks.lineTo(cx, cy - radius * 0.78f)
        marks.moveTo(cx, cy + radius * 0.78f)
        marks.lineTo(cx, cy + radius + unit * 0.04f)
        stroke(marks, color, unit * 0.0048f)
        fill(dot(cx, cy, unit * 0.008f), color)
    }

    /** HUD 边框：四角括号配顶部刻度尺。 */
    private fun frame(color: Int) {
        val inset = unit * 0.06f
        val arm = unit * 0.12f
        val brackets = Path()
        brackets.moveTo(inset, inset + arm)
        brackets.lineTo(inset, inset)
        brackets.lineTo(inset + arm, inset)
        brackets.moveTo(w - inset - arm, inset)
        brackets.lineTo(w - inset, inset)
        brackets.lineTo(w - inset, inset + arm)
        brackets.moveTo(inset, h - inset - arm)
        brackets.lineTo(inset, h - inset)
        brackets.lineTo(inset + arm, h - inset)
        brackets.moveTo(w - inset - arm, h - inset)
        brackets.lineTo(w - inset, h - inset)
        brackets.lineTo(w - inset, h - inset - arm)
        stroke(brackets, color, unit * 0.005f)
        ruler(inset * 0.6f, color)
    }

    /** 顶部等分刻度，每 6 格一条长刻度。 */
    private fun ruler(top: Float, color: Int) {
        val path = Path()
        for (index in 0..36) {
            val x = index * w / 36f
            path.moveTo(x, top)
            path.lineTo(x, top + unit * if (index % 6 == 0) 0.048f else 0.024f)
        }
        stroke(path, color, unit * 0.0034f)
    }

    /** 涌浪光带：三条曲线叠出层次。 */
    private fun waves() {
        val crest = Path().apply {
            moveTo(-w * 0.05f, h * 0.72f)
            cubicTo(w * 0.25f, h * 0.45f, w * 0.55f, h * 0.92f, w * 1.05f, h * 0.48f)
        }
        glow(crest, h * 0.045f, linear(CURTAIN_TEAL, 0f, 0f, w, 0f))
        val secondary = Path().apply {
            moveTo(-w * 0.04f, h * 0.85f)
            cubicTo(w * 0.3f, h * 0.64f, w * 0.56f, h * 0.98f, w * 1.04f, h * 0.76f)
        }
        stroke(secondary, Color.argb(58, 66, 226, 219), h * 0.02f, round = true)
        val tertiary = Path().apply {
            moveTo(-w * 0.02f, h * 0.58f)
            cubicTo(w * 0.28f, h * 0.4f, w * 0.6f, h * 0.66f, w * 1.02f, h * 0.34f)
        }
        stroke(tertiary, Color.argb(34, 120, 240, 235), h * 0.008f, round = true)
    }

    /** 频谱曲线：把音轨质感引入壁纸，与桌面音轨样式呼应。 */
    private fun spectrumCurve() {
        val path = Path()
        val samples = 56
        path.moveTo(0f, h * 0.93f)
        for (index in 1..samples) {
            val ratio = index / samples.toFloat()
            val amplitude = 0.055f * (1f - ratio * 0.55f)
            path.lineTo(
                ratio * w,
                h * (0.93f - amplitude * abs(sin(index * 0.84f + ratio * 5f)))
            )
        }
        glow(path, unit * 0.004f, linear(ACROSS_SPECTRUM, 0f, 0f, w, 0f))
    }

    /** 数据立柱：高度用固定序列，避免每次重建随机跳动。 */
    private fun pillars(horizon: Float) {
        val heights = floatArrayOf(
            0.10f, 0.26f, 0.16f, 0.34f, 0.22f, 0.42f, 0.28f, 0.18f,
            0.30f, 0.14f, 0.24f, 0.38f, 0.20f, 0.12f, 0.27f, 0.33f,
            0.17f, 0.23f, 0.36f, 0.15f, 0.21f, 0.29f, 0.13f, 0.25f
        )
        val path = Path()
        heights.forEachIndexed { index, value ->
            val x = (index + 0.5f) / heights.size * w
            val top = horizon - h * value * 0.62f
            path.addRect(x - unit * 0.004f, top, x + unit * 0.004f, horizon, Path.Direction.CW)
        }
        fill(path, Color.argb(170, 120, 240, 255), linear(PILLAR_BODY, 0f, horizon - h * 0.28f, 0f, horizon))
    }

    /** 电路板走线：直角加 45° 斜接，两条主线叠出亮带。 */
    private fun traces() {
        val normal = Path()
        val highlighted = Path()
        val pads = Path()
        val count = 9
        val lane = h / (count + 1f)
        for (index in 0 until count) {
            val startY = lane * (index + 1f)
            val startX = w * (0.03f + fraction(index * 173 + 41, 1000) * 0.24f)
            val midX = w * (0.3f + fraction(index * 97 + 13, 1000) * 0.34f)
            val drop = unit * (0.06f + fraction(index * 61 + 7, 1000) * 0.16f)
            val endY = (startY + if (index % 2 == 0) drop else -drop).coerceIn(h * 0.06f, h * 0.94f)
            val endX = (midX + w * (0.12f + fraction(index * 311 + 29, 1000) * 0.2f)).coerceAtMost(w * 0.98f)
            val target = if (index == 2 || index == 6) highlighted else normal
            routedTrace(target, startX, startY, midX, endY, endX)
            pads.addCircle(startX, startY, unit * 0.008f, Path.Direction.CW)
            pads.addCircle(endX, endY, unit * 0.008f, Path.Direction.CW)
        }
        stroke(normal, Color.argb(66, 76, 230, 216), unit * 0.0032f)
        glow(highlighted, unit * 0.004f, linear(ACROSS_TRACE, 0f, 0f, w, 0f))
        fill(pads, Color.argb(150, 140, 245, 245))
    }

    /** 单条走线：水平、45° 转折、垂直、再水平。 */
    private fun routedTrace(path: Path, startX: Float, startY: Float, midX: Float, endY: Float, endX: Float) {
        val direction = if (endY >= startY) 1f else -1f
        val elbow = min(unit * 0.05f, abs(endY - startY) * 0.5f)
        val cornerY = startY + elbow * direction
        path.moveTo(startX, startY)
        path.lineTo(midX, startY)
        path.lineTo(midX + elbow, cornerY)
        path.lineTo(midX + elbow, endY)
        path.lineTo(endX, endY)
    }

    /** 芯片封装：轮廓、引脚与丝印定位点。 */
    private fun chips() {
        val bodies = Path()
        val pins = Path()
        val marks = Path()
        val packages = listOf(
            RectF(w * 0.12f, h * 0.22f, w * 0.12f + unit * 0.36f, h * 0.22f + unit * 0.2f),
            RectF(w * 0.66f, h * 0.58f, w * 0.66f + unit * 0.28f, h * 0.58f + unit * 0.15f)
        )
        packages.forEach { rect ->
            bodies.addRoundRect(rect, unit * 0.018f, unit * 0.018f, Path.Direction.CW)
            marks.addCircle(rect.left + unit * 0.04f, rect.top + unit * 0.04f, unit * 0.008f, Path.Direction.CW)
            for (index in 1..7) {
                val x = rect.left + rect.width() * index / 8f
                pins.moveTo(x, rect.top)
                pins.lineTo(x, rect.top - unit * 0.032f)
                val y = rect.top + rect.height() * index / 8f
                pins.moveTo(rect.right, y)
                pins.lineTo(rect.right + unit * 0.032f, y)
            }
        }
        stroke(bodies, Color.argb(84, 76, 230, 216), unit * 0.0034f)
        stroke(pins, Color.argb(66, 76, 230, 216), unit * 0.0028f)
        fill(marks, Color.argb(120, 120, 240, 235))
    }

    /** 斜向晶格：交叉 45° 网格形成数字质感。 */
    private fun lattice() {
        val path = Path()
        val step = unit * 0.17f
        var offset = -h
        while (offset < w + h) {
            path.moveTo(offset, 0f)
            path.lineTo(offset + h, h)
            path.moveTo(offset + h, 0f)
            path.lineTo(offset, h)
            offset += step
        }
        stroke(path, Color.argb(24, 160, 200, 255), unit * 0.0016f)
    }

    /** 星座连线：固定节点序列，保证每次重建构图一致。 */
    private fun constellation() {
        val points = floatArrayOf(
            0.10f, 0.68f, 0.21f, 0.42f, 0.32f, 0.57f, 0.44f, 0.30f,
            0.57f, 0.49f, 0.71f, 0.33f, 0.87f, 0.53f
        )
        val line = Path()
        for (index in points.indices step 2) {
            val x = points[index] * w
            val y = points[index + 1] * h
            if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        stroke(line, Color.argb(74, 150, 210, 255), unit * 0.0018f)
        glow(line, unit * 0.0028f, linear(ACROSS_SPECTRUM, 0f, 0f, w, 0f), 0.55f)
        val nodes = Path()
        for (index in points.indices step 2) {
            val radius = if (index % 4 == 0) unit * 0.011f else unit * 0.007f
            nodes.addCircle(points[index] * w, points[index + 1] * h, radius, Path.Direction.CW)
        }
        fill(nodes, Color.argb(210, 210, 240, 255))
    }

    /** 轨道环：虚线椭圆给出星系旋转的结构感。 */
    private fun orbitRing() {
        val path = Path()
        val radius = unit * 0.52f
        path.addOval(
            RectF(w * 0.62f - radius * 1.55f, h * 0.38f - radius, w * 0.62f + radius * 1.55f, h * 0.38f + radius),
            Path.Direction.CW
        )
        stroke(path, Color.argb(62, 150, 210, 255), unit * 0.0034f, shader = null, dash = floatArrayOf(w * 0.03f, w * 0.02f))
    }

    /** 亮星十字光芒。 */
    private fun flares() {
        val rays = Path()
        val anchors = floatArrayOf(0.24f, 0.28f, 0.62f, 0.36f, 0.83f, 0.66f)
        for (index in anchors.indices step 2) {
            val cx = anchors[index] * w
            val cy = anchors[index + 1] * h
            val arm = unit * 0.045f
            rays.moveTo(cx - arm, cy)
            rays.lineTo(cx + arm, cy)
            rays.moveTo(cx, cy - arm)
            rays.lineTo(cx, cy + arm)
        }
        stroke(rays, Color.argb(130, 220, 245, 255), unit * 0.0022f)
        val cores = Path()
        for (index in anchors.indices step 2) {
            cores.addCircle(anchors[index] * w, anchors[index + 1] * h, unit * 0.01f, Path.Direction.CW)
        }
        fill(cores, Color.argb(230, 235, 250, 255))
    }

    // ---------------------------------------------------------------- 构建原语

    private fun build(colors: IntArray, x0: Float, y0: Float, x1: Float, y1: Float, stops: FloatArray?): LinearGradient =
        LinearGradient(x0, y0, x1, y1, colors, stops, Shader.TileMode.CLAMP)

    private fun linear(colors: IntArray, x0: Float, y0: Float, x1: Float, y1: Float, stops: FloatArray? = null) =
        build(colors, x0, y0, x1, y1, stops)

    private fun radial(cx: Float, cy: Float, radius: Float, colors: IntArray, stops: FloatArray? = null) =
        RadialGradient(cx, cy, radius, colors, stops, Shader.TileMode.CLAMP)

    private fun base(shader: Shader) {
        layers += WallpaperLayer.ShaderRect(shader, 0f, 0f, w, h)
    }

    private fun band(centerY: Float, thickness: Float, colors: IntArray) {
        layers += WallpaperLayer.ShaderRect(
            linear(colors, 0f, centerY - thickness, 0f, centerY + thickness),
            0f, centerY - thickness,
            w, centerY + thickness
        )
    }

    /** 用多次描边模拟辉光：车机软件渲染下比 BlurMaskFilter 便宜得多。 */
    private fun glow(path: Path, width: Float, shader: Shader, alpha: Float = 1f) {
        layers += WallpaperLayer.Stroke(path, haze(40f * alpha), width * 3.6f, true, shader)
        layers += WallpaperLayer.Stroke(path, haze(84f * alpha), width * 1.9f, true, shader)
        layers += WallpaperLayer.Stroke(path, haze(236f * alpha), width, true, shader)
    }

    private fun stroke(
        path: Path,
        color: Int,
        width: Float,
        round: Boolean = false,
        shader: Shader? = null,
        dash: FloatArray? = null
    ) {
        layers += WallpaperLayer.Stroke(path, color, width, round, shader, dash)
    }

    private fun fill(path: Path, color: Int, shader: Shader? = null) {
        layers += WallpaperLayer.Fill(path, color, shader)
    }

    /** 辉光层用白色承载透明度，实际色相来自 shader。 */
    private fun haze(alpha: Float) = Color.argb(alpha.coerceIn(0f, 255f).toInt(), 255, 255, 255)

    private fun linePath(x0: Float, y0: Float, x1: Float, y1: Float) = Path().apply {
        moveTo(x0, y0)
        lineTo(x1, y1)
    }

    /** 圆形图元统一补上 Direction，兼容各版本 SDK 的 Path API。 */
    private fun dot(cx: Float, cy: Float, radius: Float) = Path().apply {
        addCircle(cx, cy, radius, Path.Direction.CW)
    }

    private fun stars(count: Int, color: Int, spanY: Float) {
        val path = Path()
        for (index in 0 until count) {
            path.addCircle(
                fraction(index * 83 + 47, 997) * w,
                fraction(index * 151 + 31, 701) * h * spanY,
                if (index % 6 == 0) unit * 0.004f else unit * 0.0022f,
                Path.Direction.CW
            )
        }
        fill(path, color)
    }

    /** 四周压暗，让中部卡片更聚焦。 */
    private fun vignette(alpha: Int = 100) {
        base(
            radial(
                w * 0.5f, h * 0.5f, max(w, h) * 0.78f,
                intArrayOf(Color.TRANSPARENT, Color.argb(alpha / 3, 0, 0, 0), Color.argb(alpha, 0, 0, 0)),
                floatArrayOf(0.52f, 0.76f, 1f)
            )
        )
    }

    private fun fraction(value: Int, modulus: Int) = (value % modulus) / modulus.toFloat()
}

private fun withAlpha(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

private val BG_TOP = Color.rgb(4, 8, 15)
private val BG_MIDDLE = Color.rgb(7, 16, 30)
private val BG_BOTTOM = Color.rgb(3, 7, 14)
private val BLOOM_TEAL = Color.rgb(16, 112, 133)
private val BLOOM_VIOLET = Color.rgb(150, 110, 255)
private val NEBULA_VIOLET = Color.rgb(96, 40, 190)
private val GRID_CYAN = Color.rgb(54, 215, 225)
private val AURORA_BLOOM = intArrayOf(withAlpha(BLOOM_TEAL, 125), Color.argb(40, 38, 30, 105), Color.TRANSPARENT)
private val AURORA_BLOOM_STOPS = floatArrayOf(0f, 0.48f, 1f)
private val CURTAIN_TEAL = intArrayOf(Color.TRANSPARENT, withAlpha(Color.rgb(29, 204, 200), 205), withAlpha(GRID_CYAN, 70), Color.TRANSPARENT)
private val CURTAIN_VIOLET = intArrayOf(Color.TRANSPARENT, withAlpha(BLOOM_VIOLET, 165), withAlpha(Color.rgb(23, 180, 188), 95), Color.TRANSPARENT)
private val CURTAIN_CYAN = intArrayOf(Color.TRANSPARENT, withAlpha(Color.rgb(120, 240, 255), 130), Color.TRANSPARENT)
private val VERTICAL_FADE = intArrayOf(withAlpha(GRID_CYAN, 120), Color.TRANSPARENT)
private val ALONG_RAIL = intArrayOf(Color.TRANSPARENT, withAlpha(GRID_CYAN, 120), withAlpha(GRID_CYAN, 120), Color.TRANSPARENT)
private val OCEAN_CORE = intArrayOf(Color.rgb(15, 105, 116), Color.rgb(5, 35, 50), Color.rgb(2, 10, 18))
private val OCEAN_CORE_STOPS = floatArrayOf(0f, 0.48f, 1f)
private val SUNSET_BLOOM = intArrayOf(withAlpha(Color.rgb(255, 130, 91), 118), Color.argb(34, 255, 90, 120), Color.TRANSPARENT)
private val SUNSET_BLOOM_STOPS = floatArrayOf(0f, 0.42f, 1f)
private val SUNSET_RAIL = intArrayOf(Color.TRANSPARENT, withAlpha(Color.rgb(255, 170, 120), 205), withAlpha(Color.rgb(255, 130, 90), 185), Color.TRANSPARENT)
private val WARM_BAND = intArrayOf(withAlpha(Color.rgb(255, 150, 110), 35), withAlpha(Color.rgb(255, 120, 90), 190))
private val HORIZON_BAND = intArrayOf(Color.TRANSPARENT, withAlpha(GRID_CYAN, 95), Color.TRANSPARENT)
private val ACROSS_RAYS = intArrayOf(withAlpha(GRID_CYAN, 165), withAlpha(BLOOM_TEAL, 60))
private val PILLAR_BODY = intArrayOf(withAlpha(Color.rgb(46, 220, 205), 40), withAlpha(Color.rgb(120, 240, 255), 200))
private val ACROSS_TRACE = intArrayOf(withAlpha(Color.rgb(76, 230, 216), 120), withAlpha(GRID_CYAN, 220))
private val ACROSS_SPECTRUM = intArrayOf(withAlpha(Color.rgb(32, 205, 178), 150), withAlpha(GRID_CYAN, 215), withAlpha(BLOOM_VIOLET, 170))
private val NEBULA_CORE = intArrayOf(Color.rgb(40, 25, 95), Color.rgb(5, 65, 88), Color.rgb(2, 7, 15))
private val NEBULA_CORE_STOPS = floatArrayOf(0f, 0.5f, 1f)
private val PHOTO_SCRIM = intArrayOf(Color.argb(180, 4, 8, 15), Color.argb(120, 4, 8, 15), Color.argb(195, 2, 6, 12))
private val PHOTO_SCRIM_STOPS = floatArrayOf(0f, 0.45f, 1f)

/** 无地图 SDK 的路线装饰图；点击整张卡片仍会打开已安装的高德。 */
internal class RoutePreviewView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val route = Path()

    private var gradient: LinearGradient? = null

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        val w = width.toFloat()
        val h = height.toFloat()
        route.reset()
        route.moveTo(w * 0.18f, h * 0.74f)
        route.cubicTo(w * 0.22f, h * 0.42f, w * 0.48f, h * 0.68f, w * 0.53f, h * 0.39f)
        route.cubicTo(w * 0.58f, h * 0.18f, w * 0.77f, h * 0.42f, w * 0.82f, h * 0.2f)
        gradient = LinearGradient(0f, h, w, 0f,
            Color.rgb(49, 232, 182), Color.rgb(48, 178, 239), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = min(w, h) * 0.035f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.argb(100, 10, 25, 33)
        canvas.drawPath(route, paint)
        paint.strokeWidth = min(w, h) * 0.018f
        paint.shader = gradient
        canvas.drawPath(route, paint)
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(w * 0.18f, h * 0.74f, min(w, h) * 0.045f, paint)
        canvas.drawCircle(w * 0.82f, h * 0.2f, min(w, h) * 0.045f, paint)
        paint.color = Color.rgb(39, 213, 183)
        canvas.drawCircle(w * 0.18f, h * 0.74f, min(w, h) * 0.02f, paint)
        canvas.drawCircle(w * 0.82f, h * 0.2f, min(w, h) * 0.02f, paint)
    }
}
