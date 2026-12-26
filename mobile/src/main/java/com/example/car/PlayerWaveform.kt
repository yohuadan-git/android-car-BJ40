package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Keep the target envelope separate from the currently displayed samples. */
internal class WaveEnvelope {
    val peaks = FloatArray(160)
    val displayed = FloatArray(peaks.size)
    var displayEnergy = 0f
        private set
    var energy = 0f
        private set
    var phase = 0f
        private set
    var available = false
        private set

    fun update(bytes: ByteArray, gain: Float, intervalMs: Long = DEFAULT_CAPTURE_MS) {
        if (bytes.isEmpty()) return
        val interval = intervalMs.coerceIn(1, 250).toFloat() / DEFAULT_CAPTURE_MS
        val decay = 0.78f.pow(interval)
        var total = 0f
        for (i in peaks.indices) {
            val sample = bytes[i * bytes.size / peaks.size].toInt() and 255
            val amplitude = min(1f, abs(sample - 128) * gain / 128f)
            total += amplitude
            peaks[i] = max(peaks[i] * decay, amplitude)
        }
        energy += (min(1f, total * 2.8f / peaks.size) - energy) * (1f - 0.65f.pow(interval))
        if (!available) {
            peaks.copyInto(displayed)
            displayEnergy = energy
            available = true
        }
    }

    fun advance(seconds: Float) {
        if (!available || seconds <= 0f) return
        val blend = 1f - exp(-seconds / 0.035f)
        for (i in displayed.indices) displayed[i] += (peaks[i] - displayed[i]) * blend
        displayEnergy += (energy - displayEnergy) * blend
        phase = (phase + seconds * (1.02f + 3.36f * displayEnergy)) % WAVE_PERIOD
    }

    fun clear() {
        peaks.fill(0f)
        displayed.fill(0f)
        displayEnergy = 0f
        energy = 0f
        phase = 0f
        available = false
    }
}

internal fun MusicTheme.waveColor(): Int = when (this) {
    MusicTheme.OCEAN -> 0xff62d8ff.toInt()
    MusicTheme.LAKE -> 0xffffa6cc.toInt()
    MusicTheme.SPACE -> 0xff99bcff.toInt()
    else -> accent
}

/** Draw inside the native SeekBar, retaining its tracking, accessibility and progress range. */
internal class WaveProgress(private val samples: WaveEnvelope) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lines = FloatArray(samples.displayed.size * 4)
    private val path = Path()

    fun draw(canvas: Canvas, left: Float, right: Float, height: Float, played: Float,
             tone: Int, style: Int, pressed: Boolean) {
        val mid = height / 2f
        val x = left + played * (right - left)
        paint.style = Paint.Style.FILL
        if (!samples.available || style == 3) {
            paint.color = 0x55ffffff
            canvas.drawRoundRect(left, mid - 3, right, mid + 3, 3f, 3f, paint)
            paint.color = tone
            canvas.drawRoundRect(left, mid - 3, x, mid + 3, 3f, 3f, paint)
            canvas.drawCircle(x, mid, if (pressed) 15f else 10f, paint)
            return
        }
        val count = min(samples.displayed.size, ((right - left) / 4f).toInt().coerceAtLeast(2))
        val step = (right - left) / (count - 1)
        val radius = height * 0.39f
        val peaks = samples.displayed
        path.rewind()
        for (i in 0 until count) {
            val dx = left + i * step
            val h = 1.6f + peaks[i * peaks.lastIndex / (count - 1)] * radius
            when (style) {
                0 -> {
                    lines[i * 4] = dx
                    lines[i * 4 + 1] = mid - h
                    lines[i * 4 + 2] = dx
                    lines[i * 4 + 3] = mid + h
                }
                1 -> if (i == 0) path.moveTo(dx, mid - h) else path.lineTo(dx, mid - h)
                else -> {
                    val y = mid + h * if ((i / 4) % 2 == 0) 1f else -1f
                    if (i == 0) path.moveTo(dx, mid) else path.quadTo(dx - step, y, dx, mid)
                }
            }
        }
        if (style == 1) {
            for (i in count - 1 downTo 0) {
                val peak = peaks[i * peaks.lastIndex / (count - 1)]
                path.lineTo(left + step * i, mid + 1.6f + peak * radius)
            }
            path.close()
        }
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = if (style == 0) step * 0.52f else 2.5f
        paint.style = if (style == 1) Paint.Style.FILL else Paint.Style.STROKE
        paint.color = 0x62ffffff
        if (style == 0) canvas.drawLines(lines, 0, count * 4, paint) else canvas.drawPath(path, paint)
        canvas.save()
        canvas.clipRect(0f, 0f, x, height)
        paint.color = tone
        if (style == 0) canvas.drawLines(lines, 0, count * 4, paint) else canvas.drawPath(path, paint)
        canvas.restore()
        paint.color = Color.WHITE
        paint.strokeWidth = if (pressed) 7f else 4f
        paint.style = Paint.Style.STROKE
        canvas.drawLine(x, 6f, x, height - 4f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(x, 7f, if (pressed) 9f else 5f, paint)
    }
}

/** Separate bottom strip, so the wallpaper and lyrics do not redraw at the sample rate. */
internal class ImmersiveWave(context: Context, private val samples: WaveEnvelope) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val shape = FloatArray(WaveShape.STEPS + 1)
    private var fill: Shader? = null
    private var tone = 0
    private var style = 0

    fun configure(color: Int, mode: Int) {
        style = mode
        if (tone != color) {
            tone = color
            prepareGradient()
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = prepareGradient()

    private fun prepareGradient() {
        if (height == 0) return
        fill = LinearGradient(0f, 0f, 0f, height.toFloat(), tone,
            tone and 0xffffff, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        if (!samples.available || style == 3) return
        val h = height.toFloat()
        val w = width.toFloat()
        val layers = if (style == 0) 3 else 2
        val amplitude = 0.12f + samples.displayEnergy * 0.24f
        for (layer in 0 until layers) {
            val phase = samples.phase * (if (layer == 1) -1f else 1f) + layer * 1.88f
            val baseline = h * (0.51f + layer * 0.085f)
            path.rewind()
            if (style != 2) WaveShape.layer(phase, shape)
            for (i in shape.indices) {
                val u = i.toFloat() / WaveShape.STEPS
                val x = u * w
                val sample = samples.displayed[(i * 2).coerceAtMost(samples.displayed.lastIndex)]
                val y = if (style == 2) {
                    h * (0.96f - sample * (0.84f - layer * 0.35f))
                } else {
                    baseline + h * (shape[i] * amplitude - sample * 0.04f)
                }
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.color = tone
            paint.alpha = 52
            paint.strokeWidth = h * 0.074f
            canvas.drawPath(path, paint)
            paint.alpha = 232 - layer * 31
            paint.strokeWidth = max(1.5f, h * 0.017f)
            canvas.drawPath(path, paint)
            path.lineTo(w, h)
            path.lineTo(0f, h)
            path.close()
            paint.style = Paint.Style.FILL
            paint.shader = fill
            paint.alpha = if (style == 1) 65 else 146
            canvas.drawPath(path, paint)
        }
    }
}

/** Fixed input for the style picker. No Visualizer, timer, or playback permission needed. */
internal fun previewSamples(): WaveEnvelope {
    val data = ByteArray(160) { i ->
        val envelope = 0.16 + 0.84 * abs(sin(i * 0.13) * sin(i * 0.23))
        (128 + 118 * envelope * sin(i * 1.61)).toInt().toByte()
    }
    return WaveEnvelope().apply {
        repeat(4) {
            update(data, 1f)
            advance(1f / 12)
        }
    }
}

internal class ProgressPreview(
    context: Context, samples: WaveEnvelope, private val tone: Int, private val style: Int
) : View(context) {
    private val renderer = WaveProgress(samples)

    override fun onDraw(canvas: Canvas) {
        renderer.draw(canvas, 10f, width - 10f, height.toFloat(), 0.42f, tone, style, false)
    }
}
