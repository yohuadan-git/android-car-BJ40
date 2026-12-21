package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/** Draws a compact waveform from Visualizer output-mix samples. */
internal class RealAudioTrackView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(99, 199, 245)
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1.6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val mirroredPath = Path()
    private val fillPath = Path()
    private val barBounds = RectF()
    private val density = resources.displayMetrics.density
    private val points = FloatArray(POINT_COUNT)
    private var hasSamples = false
    private var style = AudioTrackStyle.LINE
    private var bottomAnchored = false

    fun setStyle(value: AudioTrackStyle) {
        if (style == value) return
        style = value
        invalidate()
    }

    fun setBottomAnchored(value: Boolean) {
        if (bottomAnchored == value) return
        bottomAnchored = value
        invalidate()
    }

    fun updateWaveform(waveform: ByteArray) {
        if (waveform.isEmpty()) return
        repeat(POINT_COUNT) { index ->
            val sourceIndex = index * (waveform.size - 1) / (POINT_COUNT - 1)
            points[index] = ((waveform[sourceIndex].toInt() and 0xff) - 128) / 128f
        }
        hasSamples = true
        invalidate()
    }

    fun clearWaveform() {
        if (!hasSamples) return
        points.fill(0f)
        hasSamples = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val centerY = height / 2f
        val baselineY = if (bottomAnchored) height - paint.strokeWidth else centerY
        if (!hasSamples) {
            drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 80))
            resetPaint()
            return
        }

        if (bottomAnchored) {
            when (style) {
                AudioTrackStyle.LINE -> drawBottomLineTrack(canvas, baselineY)
                AudioTrackStyle.MIRROR -> drawBottomAreaTrack(canvas, baselineY)
                AudioTrackStyle.BARS -> drawBottomBarTrack(canvas, baselineY)
                AudioTrackStyle.AURORA_RIBBON -> drawAuroraRibbon(canvas, baselineY)
                AudioTrackStyle.MOUNTAIN_GRADIENT -> drawMountainGradient(canvas, baselineY)
                AudioTrackStyle.GLOW_DOTS -> drawGlowDots(canvas, baselineY)
                AudioTrackStyle.DUAL_BREATH -> drawDualBreath(canvas, baselineY)
                AudioTrackStyle.PULSE_LINE -> drawPulseLine(canvas, baselineY)
                AudioTrackStyle.STAR_PARTICLES -> drawStarParticles(canvas, baselineY)
                AudioTrackStyle.CYBER_GRID -> drawCyberGrid(canvas, baselineY)
                AudioTrackStyle.HOLOGRAM_SCAN -> drawHologramScan(canvas, baselineY)
                AudioTrackStyle.QUANTUM_ARC -> drawQuantumArc(canvas, baselineY)
            }
            return
        }

        when (style) {
            AudioTrackStyle.LINE -> drawLineTrack(canvas, centerY)
            AudioTrackStyle.MIRROR -> drawMirrorTrack(canvas, centerY)
            AudioTrackStyle.BARS -> drawBarTrack(canvas, centerY)
            AudioTrackStyle.AURORA_RIBBON -> drawAuroraRibbon(canvas, height - paint.strokeWidth)
            AudioTrackStyle.MOUNTAIN_GRADIENT -> drawMountainGradient(canvas, height - paint.strokeWidth)
            AudioTrackStyle.GLOW_DOTS -> drawGlowDots(canvas, height - paint.strokeWidth)
            AudioTrackStyle.DUAL_BREATH -> drawDualBreath(canvas, height - paint.strokeWidth)
            AudioTrackStyle.PULSE_LINE -> drawPulseLine(canvas, height - paint.strokeWidth)
            AudioTrackStyle.STAR_PARTICLES -> drawStarParticles(canvas, height - paint.strokeWidth)
            AudioTrackStyle.CYBER_GRID -> drawCyberGrid(canvas, height - paint.strokeWidth)
            AudioTrackStyle.HOLOGRAM_SCAN -> drawHologramScan(canvas, height - paint.strokeWidth)
            AudioTrackStyle.QUANTUM_ARC -> drawQuantumArc(canvas, height - paint.strokeWidth)
        }
    }

    private fun drawBottomLineTrack(canvas: Canvas, baselineY: Float) {
        val scale = height * 0.86f
        buildWave(path, baselineY, scale)
        fillUnderCurve(canvas, path, baselineY, withAlpha(CORE_CYAN, 120), withAlpha(CORE_CYAN, 0))
        drawStems(canvas, baselineY, scale, withAlpha(CORE_CYAN, 40), 6)
        drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 85))
        strokeGlow(canvas, path, withAlpha(HIGHLIGHT, 240), 1.9f)
        resetPaint()
    }

    private fun drawBottomAreaTrack(canvas: Canvas, baselineY: Float) {
        val scale = height * 0.84f
        buildWave(path, baselineY, scale)
        buildWave(mirroredPath, baselineY, scale, mirrored = true)
        fillUnderCurve(canvas, path, baselineY, withAlpha(CORE_CYAN, 110), withAlpha(CORE_CYAN, 0))
        fillUnderCurve(canvas, mirroredPath, baselineY, withAlpha(CORE_TEAL, 85), withAlpha(CORE_TEAL, 0))
        drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 85))
        strokeGlow(canvas, mirroredPath, withAlpha(CORE_TEAL, 175), 1.3f, 2.6f)
        strokeGlow(canvas, path, withAlpha(HIGHLIGHT, 230), 1.7f, 3.0f)
        resetPaint()
    }

    private fun drawBottomBarTrack(canvas: Canvas, baselineY: Float) {
        paint.style = Paint.Style.FILL
        val barCount = 30
        val gap = width * 0.006f
        val barWidth = (width - gap * (barCount - 1)) / barCount
        val radius = barWidth / 2f
        val ceilingY = baselineY - height * 0.92f
        repeat(barCount) { index ->
            val sourceIndex = index * (POINT_COUNT - 1) / (barCount - 1)
            val amplitude = (smoothAmplitude(sourceIndex) * height * 0.88f)
                .coerceAtLeast(height * 0.04f)
            val left = index * (barWidth + gap)
            val top = baselineY - amplitude
            val base = if (index % 4 == 0) CORE_TEAL else CORE_CYAN
            paint.shader = null
            paint.color = withAlpha(base, 26)
            barBounds.set(left, ceilingY, left + barWidth, baselineY)
            canvas.drawRoundRect(barBounds, radius, radius, paint)
            paint.color = base
            paint.shader = LinearGradient(
                0f, top, 0f, baselineY,
                intArrayOf(withAlpha(base, 235), withAlpha(base, 45)),
                null,
                Shader.TileMode.CLAMP
            )
            barBounds.set(left, top, left + barWidth, baselineY)
            canvas.drawRoundRect(barBounds, radius, radius, paint)
            paint.shader = null
            val capHeight = minOf(barWidth, density * 1.8f)
            val capRadius = minOf(radius, capHeight / 2f)
            paint.color = withAlpha(base, 60)
            barBounds.set(left, top - capHeight, left + barWidth, top + capHeight * 2f)
            canvas.drawRoundRect(barBounds, capRadius, capRadius, paint)
            paint.color = withAlpha(HIGHLIGHT, 240)
            barBounds.set(left, top, left + barWidth, top + capHeight)
            canvas.drawRoundRect(barBounds, capRadius, capRadius, paint)
        }
        drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 95))
        resetPaint()
    }

    private fun drawAuroraRibbon(canvas: Canvas, baselineY: Float) {
        buildBand(fillPath, baselineY, height * 0.62f, 0, height * 0.20f, 12)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.shader = LinearGradient(
            0f, baselineY - height * 0.7f, 0f, baselineY,
            intArrayOf(withAlpha(CORE_VIOLET, 80), withAlpha(CORE_TEAL, 14)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, paint)
        paint.shader = null
        drawRibbonLayer(canvas, baselineY, 0, height * 0.62f, withAlpha(CORE_TEAL, 205), 2.6f)
        drawRibbonLayer(canvas, baselineY, 5, height * 0.48f, withAlpha(CORE_CYAN, 175), 2.1f)
        drawRibbonLayer(canvas, baselineY, 10, height * 0.34f, withAlpha(CORE_VIOLET, 150), 1.7f)
        drawRibbonLayer(canvas, baselineY, 15, height * 0.20f, withAlpha(HIGHLIGHT, 130), 1.3f)
        drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 55))
        resetPaint()
    }

    private fun drawRibbonLayer(
        canvas: Canvas,
        baselineY: Float,
        phase: Int,
        scale: Float,
        color: Int,
        widthDp: Float
    ) {
        buildWave(path, baselineY, scale, phase)
        strokeGlow(canvas, path, color, widthDp, 2.8f)
    }

    private fun drawMountainGradient(canvas: Canvas, baselineY: Float) {
        drawRidge(
            canvas, baselineY, 14, height * 0.92f,
            withAlpha(CORE_VIOLET, 78), withAlpha(CORE_VIOLET, 10), withAlpha(CORE_VIOLET, 120)
        )
        drawRidge(
            canvas, baselineY, 7, height * 0.68f,
            withAlpha(CORE_CYAN, 110), withAlpha(CORE_CYAN, 12), withAlpha(CORE_CYAN, 175)
        )
        drawRidge(
            canvas, baselineY, 0, height * 0.44f,
            withAlpha(CORE_TEAL, 155), withAlpha(CORE_TEAL, 16), withAlpha(HIGHLIGHT, 215)
        )
        drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 90))
        resetPaint()
    }

    private fun drawRidge(
        canvas: Canvas,
        baselineY: Float,
        phase: Int,
        scale: Float,
        topColor: Int,
        bottomColor: Int,
        edgeColor: Int
    ) {
        buildWave(path, baselineY, scale, phase)
        fillUnderCurve(canvas, path, baselineY, topColor, bottomColor)
        strokeGlow(canvas, path, edgeColor, 1.4f, 2.4f)
    }

    private fun drawGlowDots(canvas: Canvas, baselineY: Float) {
        val scale = height * 0.84f
        buildWave(path, baselineY, scale)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = withAlpha(CORE_CYAN, 55)
        canvas.drawPath(path, paint)
        drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 65))
        for (index in points.indices step 2) {
            val amplitude = smoothAmplitude(index)
            val x = xAt(index)
            val y = baselineY - amplitude * scale
            val radius = density * (1.4f + amplitude * 3f)
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(CORE_CYAN, (18 + amplitude * 42).toInt())
            canvas.drawCircle(x, y, radius * 3.1f, paint)
            paint.color = withAlpha(CORE_CYAN, (40 + amplitude * 90).toInt())
            canvas.drawCircle(x, y, radius * 1.7f, paint)
            paint.color = withAlpha(HIGHLIGHT, (150 + amplitude * 105).toInt())
            canvas.drawCircle(x, y, radius * 0.62f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = density
            paint.color = withAlpha(CORE_TEAL, (25 + amplitude * 60).toInt())
            canvas.drawLine(x, y + radius * 1.9f, x, baselineY, paint)
        }
        resetPaint()
    }

    private fun drawDualBreath(canvas: Canvas, baselineY: Float) {
        val outerScale = height * 0.84f
        val innerScale = height * 0.56f
        buildBand(fillPath, baselineY, outerScale, 0, innerScale, 7)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.shader = LinearGradient(
            0f, baselineY - outerScale, 0f, baselineY,
            intArrayOf(withAlpha(CORE_CYAN, 78), withAlpha(CORE_TEAL, 12)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, paint)
        paint.shader = null
        buildWave(path, baselineY, outerScale)
        buildWave(mirroredPath, baselineY, innerScale, 7)
        drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 70))
        strokeGlow(canvas, mirroredPath, withAlpha(CORE_TEAL, 185), 1.5f, 2.6f)
        strokeGlow(canvas, path, withAlpha(HIGHLIGHT, 230), 2.3f, 3.2f)
        resetPaint()
    }

    private fun drawPulseLine(canvas: Canvas, baselineY: Float) {
        val scale = height * 0.9f
        buildPulse(path, baselineY, scale)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = withAlpha(CORE_CYAN, 36)
        for (index in 0 until POINT_COUNT step 4) {
            val x = xAt(index)
            canvas.drawLine(x, baselineY, x, baselineY - height * 0.07f, paint)
        }
        drawBaseline(canvas, baselineY, withAlpha(CORE_TEAL, 80))
        strokeGlow(
            canvas, path, withAlpha(CORE_CYAN, 215), 2f, 4.2f,
            LinearGradient(
                0f, 0f, width.toFloat(), 0f,
                intArrayOf(withAlpha(CORE_VIOLET, 205), HIGHLIGHT, withAlpha(CORE_TEAL, 215)),
                null,
                Shader.TileMode.CLAMP
            )
        )
        var peakIndex = 0
        for (index in points.indices) {
            if (pulseAmplitude(index) > pulseAmplitude(peakIndex)) peakIndex = index
        }
        val peakX = xAt(peakIndex)
        val peakY = baselineY - pulseAmplitude(peakIndex) * scale
        paint.style = Paint.Style.FILL
        paint.color = withAlpha(HIGHLIGHT, 40)
        canvas.drawCircle(peakX, peakY, density * 6.5f, paint)
        paint.color = withAlpha(HIGHLIGHT, 245)
        canvas.drawCircle(peakX, peakY, density * 2.3f, paint)
        resetPaint()
    }

    private fun drawStarParticles(canvas: Canvas, baselineY: Float) {
        val scale = height * 0.86f
        buildWave(path, baselineY, scale)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 1.1f
        paint.color = withAlpha(CORE_CYAN, 48)
        canvas.drawPath(path, paint)
        drawBaseline(canvas, baselineY, withAlpha(CORE_CYAN, 50))
        for (index in points.indices step 3) {
            val amplitude = smoothAmplitude(index)
            val x = xAt(index)
            val y = baselineY - amplitude * scale
            val size = density * (1.6f + amplitude * 3.4f)
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(CORE_CYAN, (14 + amplitude * 36).toInt())
            canvas.drawCircle(x, y, size * 3f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = density * 0.9f
            paint.color = withAlpha(HIGHLIGHT, (45 + amplitude * 95).toInt())
            canvas.drawLine(x - size * 2.6f, y, x + size * 2.6f, y, paint)
            canvas.drawLine(x, y - size * 2.1f, x, y + size * 2.1f, paint)
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(HIGHLIGHT, (150 + amplitude * 105).toInt())
            canvas.drawCircle(x, y, size * 0.7f, paint)
            paint.color = withAlpha(CORE_TEAL, (40 + amplitude * 60).toInt())
            canvas.drawCircle(
                x + density * (2f + (index % 5) * 1.6f),
                y + density * (5f + (index % 3) * 2.4f),
                density * 0.9f,
                paint
            )
        }
        resetPaint()
    }

    private fun drawCyberGrid(canvas: Canvas, baselineY: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        for (index in 0 until 6) {
            val y = baselineY - index * height / 6f
            paint.color = withAlpha(GRID_TEAL, 54 - index * 7)
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
        }
        for (index in 0 until 13) {
            val x = index * width / 12f
            paint.color = withAlpha(GRID_TEAL, 52 - kotlin.math.abs(index - 6) * 4)
            canvas.drawLine(x, baselineY, width * 0.5f, 0f, paint)
        }
        val scale = height * 0.86f
        buildWave(path, baselineY, scale)
        fillUnderCurve(canvas, path, baselineY, withAlpha(WAVE_MINT, 46), withAlpha(WAVE_MINT, 0))
        drawBaseline(canvas, baselineY, withAlpha(GRID_TEAL, 130))
        strokeGlow(canvas, path, withAlpha(WAVE_MINT, 235), 2.2f, 3.2f)
        resetPaint()
    }

    private fun drawHologramScan(canvas: Canvas, baselineY: Float) {
        paint.style = Paint.Style.FILL
        for (row in 0 until 9) {
            val y = baselineY - row * height / 9f
            val sourceIndex = row * (POINT_COUNT - 1) / 8
            val alpha = (28 + smoothAmplitude(sourceIndex) * 105).toInt()
            paint.color = Color.WHITE
            paint.shader = LinearGradient(
                0f, 0f, width.toFloat(), 0f,
                intArrayOf(
                    withAlpha(CORE_CYAN, alpha * 30 / 100),
                    withAlpha(CORE_CYAN, alpha),
                    withAlpha(CORE_CYAN, alpha * 30 / 100)
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, y, width.toFloat(), y + density * 1.4f, paint)
            paint.shader = null
        }
        val barWidth = density * 2f
        for (column in 0 until 18) {
            val sourceIndex = column * (POINT_COUNT - 1) / 17
            val amplitude = smoothAmplitude(sourceIndex)
            val x = column * width / 17f
            val top = baselineY - amplitude * height * 0.82f
            paint.color = Color.WHITE
            paint.shader = LinearGradient(
                0f, top, 0f, baselineY,
                intArrayOf(withAlpha(CORE_TEAL, (45 + amplitude * 150).toInt()), withAlpha(CORE_TEAL, 30)),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(x, top, x + barWidth, baselineY, paint)
            paint.shader = null
            paint.color = withAlpha(HIGHLIGHT, (55 + amplitude * 170).toInt())
            canvas.drawRect(x - density * 0.7f, top, x + barWidth + density * 0.7f, top + density * 1.5f, paint)
        }
        drawBaseline(canvas, baselineY, withAlpha(CORE_TEAL, 80))
        resetPaint()
    }

    private fun drawQuantumArc(canvas: Canvas, baselineY: Float) {
        paint.style = Paint.Style.STROKE
        for (index in 2 until POINT_COUNT step 5) {
            val amplitude = smoothAmplitude(index)
            if (amplitude < 0.08f) continue
            val x = xAt(index)
            val radiusX = width / 22f + amplitude * width / 36f
            val radiusY = height * (0.1f + amplitude * 0.76f)
            barBounds.set(x - radiusX, baselineY - radiusY, x + radiusX, baselineY + radiusY)
            val alpha = (70 + amplitude * 170).toInt()
            paint.strokeWidth = density * 5.6f
            paint.color = withAlpha(ARC_BLUE, alpha / 6)
            canvas.drawArc(barBounds, 180f, 180f, false, paint)
            paint.color = Color.WHITE
            paint.shader = LinearGradient(
                0f, baselineY - radiusY, 0f, baselineY,
                intArrayOf(withAlpha(HIGHLIGHT, alpha), withAlpha(ARC_BLUE, alpha * 30 / 100)),
                null,
                Shader.TileMode.CLAMP
            )
            paint.strokeWidth = density * 1.8f
            canvas.drawArc(barBounds, 180f, 180f, false, paint)
            paint.shader = null
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(ARC_BLUE, alpha / 5)
            canvas.drawCircle(x, baselineY - radiusY, density * 5.4f, paint)
            paint.color = withAlpha(HIGHLIGHT, (150 + amplitude * 105).toInt())
            canvas.drawCircle(x, baselineY - radiusY, density * 1.8f, paint)
            paint.color = withAlpha(ARC_BLUE, alpha * 45 / 100)
            canvas.drawCircle(x, baselineY, density * 1.1f, paint)
            paint.style = Paint.Style.STROKE
        }
        drawBaseline(canvas, baselineY, withAlpha(ARC_BLUE, 60))
        resetPaint()
    }

    private fun drawLineTrack(canvas: Canvas, centerY: Float) {
        val scale = height * 0.44f
        buildSignedWave(path, centerY, scale)
        fillPath.set(path)
        fillPath.lineTo(width.toFloat(), centerY)
        fillPath.lineTo(0f, centerY)
        fillPath.close()
        paint.style = Paint.Style.FILL
        paint.color = withAlpha(CORE_CYAN, 48)
        canvas.drawPath(fillPath, paint)
        drawBaseline(canvas, centerY, withAlpha(CORE_CYAN, 75))
        strokeGlow(canvas, path, withAlpha(HIGHLIGHT, 240), 1.8f)
        resetPaint()
    }

    private fun drawMirrorTrack(canvas: Canvas, centerY: Float) {
        val scale = height * 0.44f
        path.reset()
        for (index in 0 until POINT_COUNT) {
            val y = centerY - smoothAmplitude(index) * scale
            if (index == 0) path.moveTo(xAt(index), y) else path.lineTo(xAt(index), y)
        }
        for (index in POINT_COUNT - 1 downTo 0) {
            path.lineTo(xAt(index), centerY + smoothAmplitude(index) * scale)
        }
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.shader = LinearGradient(
            0f, centerY - scale, 0f, centerY + scale,
            intArrayOf(withAlpha(CORE_CYAN, 200), withAlpha(CORE_VIOLET, 70), withAlpha(CORE_TEAL, 200)),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, paint)
        paint.shader = null
        drawBaseline(canvas, centerY, withAlpha(HIGHLIGHT, 130))
        strokeGlow(canvas, path, withAlpha(HIGHLIGHT, 205), 1.2f, 2.4f)
        resetPaint()
    }

    private fun drawBarTrack(canvas: Canvas, centerY: Float) {
        paint.style = Paint.Style.FILL
        val barCount = 24
        val gap = width * 0.006f
        val barWidth = (width - gap * (barCount - 1)) / barCount
        val radius = barWidth / 2f
        val capHeight = minOf(barWidth, density * 1.8f)
        val capRadius = minOf(radius, capHeight / 2f)
        repeat(barCount) { index ->
            val sourceIndex = index * (POINT_COUNT - 1) / (barCount - 1)
            val amplitude = (smoothAmplitude(sourceIndex) * height * 0.44f)
                .coerceAtLeast(height * 0.07f)
            val left = index * (barWidth + gap)
            val base = if (index % 4 == 0) CORE_TEAL else CORE_CYAN
            paint.color = base
            paint.shader = LinearGradient(
                0f, centerY - amplitude, 0f, centerY + amplitude,
                intArrayOf(withAlpha(base, 240), withAlpha(base, 70), withAlpha(base, 240)),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            barBounds.set(left, centerY - amplitude, left + barWidth, centerY + amplitude)
            canvas.drawRoundRect(barBounds, radius, radius, paint)
            paint.shader = null
            paint.color = withAlpha(HIGHLIGHT, 235)
            barBounds.set(left, centerY - amplitude, left + barWidth, centerY - amplitude + capHeight)
            canvas.drawRoundRect(barBounds, capRadius, capRadius, paint)
            barBounds.set(left, centerY + amplitude - capHeight, left + barWidth, centerY + amplitude)
            canvas.drawRoundRect(barBounds, capRadius, capRadius, paint)
        }
        drawBaseline(canvas, centerY, withAlpha(CORE_CYAN, 55))
        resetPaint()
    }

    private fun xAt(index: Int): Float = index.toFloat() / (POINT_COUNT - 1) * width

    private fun buildWave(
        target: Path,
        baselineY: Float,
        scale: Float,
        phase: Int = 0,
        mirrored: Boolean = false
    ) {
        target.reset()
        for (index in 0 until POINT_COUNT) {
            val sourceIndex = if (mirrored) POINT_COUNT - 1 - index else index
            val amplitude = smoothAmplitude((sourceIndex + phase) % POINT_COUNT)
            val x = xAt(index)
            val y = baselineY - amplitude * scale
            if (index == 0) target.moveTo(x, y) else target.lineTo(x, y)
        }
    }

    private fun buildSignedWave(target: Path, centerY: Float, scale: Float) {
        target.reset()
        points.forEachIndexed { index, sample ->
            val x = xAt(index)
            val y = centerY - sample * scale
            if (index == 0) target.moveTo(x, y) else target.lineTo(x, y)
        }
    }

    private fun pulseAmplitude(index: Int): Float =
        ((smoothAmplitude(index) - 0.24f).coerceAtLeast(0f) / 0.76f).coerceAtMost(1f)

    private fun buildPulse(target: Path, baselineY: Float, scale: Float) {
        target.reset()
        for (index in 0 until POINT_COUNT) {
            val x = xAt(index)
            val y = baselineY - pulseAmplitude(index) * scale
            if (index == 0) target.moveTo(x, y) else target.lineTo(x, y)
        }
    }

    private fun buildBand(
        target: Path,
        baselineY: Float,
        outerScale: Float,
        outerPhase: Int,
        innerScale: Float,
        innerPhase: Int
    ) {
        target.reset()
        for (index in 0 until POINT_COUNT) {
            val amplitude = smoothAmplitude((index + outerPhase) % POINT_COUNT)
            val x = xAt(index)
            val y = baselineY - amplitude * outerScale
            if (index == 0) target.moveTo(x, y) else target.lineTo(x, y)
        }
        for (index in POINT_COUNT - 1 downTo 0) {
            val amplitude = smoothAmplitude((index + innerPhase) % POINT_COUNT)
            target.lineTo(xAt(index), baselineY - amplitude * innerScale)
        }
        target.close()
    }

    private fun fillUnderCurve(
        canvas: Canvas,
        curve: Path,
        baselineY: Float,
        topColor: Int,
        bottomColor: Int
    ) {
        fillPath.set(curve)
        fillPath.lineTo(width.toFloat(), baselineY)
        fillPath.lineTo(0f, baselineY)
        fillPath.close()
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.shader = LinearGradient(
            0f, (baselineY - height).coerceAtLeast(0f), 0f, baselineY,
            intArrayOf(topColor, bottomColor),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(fillPath, paint)
        paint.shader = null
    }

    private fun strokeGlow(
        canvas: Canvas,
        target: Path,
        color: Int,
        widthDp: Float,
        glow: Float = 3.6f,
        coreShader: Shader? = null
    ) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * widthDp * glow
        paint.color = withAlpha(color, (Color.alpha(color) * 0.12f).toInt())
        canvas.drawPath(target, paint)
        paint.strokeWidth = density * widthDp * glow * 0.5f
        paint.color = withAlpha(color, (Color.alpha(color) * 0.3f).toInt())
        canvas.drawPath(target, paint)
        paint.shader = coreShader
        paint.strokeWidth = density * widthDp
        paint.color = if (coreShader == null) color else Color.WHITE
        canvas.drawPath(target, paint)
        paint.shader = null
    }

    private fun drawBaseline(canvas: Canvas, y: Float, color: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 3.4f
        paint.color = withAlpha(color, (Color.alpha(color) * 0.28f).toInt())
        canvas.drawLine(0f, y, width.toFloat(), y, paint)
        paint.strokeWidth = density
        paint.color = color
        canvas.drawLine(0f, y, width.toFloat(), y, paint)
    }

    private fun drawStems(canvas: Canvas, baselineY: Float, scale: Float, color: Int, step: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = color
        for (index in 0 until POINT_COUNT step step) {
            val x = xAt(index)
            canvas.drawLine(x, baselineY, x, baselineY - smoothAmplitude(index) * scale, paint)
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun smoothAmplitude(index: Int): Float {
        val previous = kotlin.math.abs(points[(index - 1 + POINT_COUNT) % POINT_COUNT])
        val current = kotlin.math.abs(points[index % POINT_COUNT])
        val next = kotlin.math.abs(points[(index + 1) % POINT_COUNT])
        return (previous + current * 2f + next) / 4f
    }

    private fun resetPaint() {
        paint.shader = null
        paint.alpha = 255
        paint.color = CORE_CYAN
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * 1.6f
    }

    private companion object {
        const val POINT_COUNT = 48
        val CORE_CYAN = Color.rgb(99, 199, 245)
        val CORE_TEAL = Color.rgb(76, 230, 216)
        val CORE_VIOLET = Color.rgb(145, 118, 255)
        val HIGHLIGHT = Color.rgb(190, 225, 255)
        val GRID_TEAL = Color.rgb(64, 226, 220)
        val WAVE_MINT = Color.rgb(78, 235, 220)
        val ARC_BLUE = Color.rgb(125, 216, 255)
    }
}
