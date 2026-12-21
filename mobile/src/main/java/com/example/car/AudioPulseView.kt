package com.yohuadan.bj40launcher

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.sin

/** Lightweight playback-state animation; it does not capture or inspect audio data. */
internal class AudioPulseView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(99, 199, 245)
    }
    private val barBounds = RectF()
    private var phase = 0f
    private var playing = false
    private var windowVisible = false
    private var aggregatedVisible = false
    private val animator = ValueAnimator.ofFloat(0f, (PI * 2).toFloat()).apply {
        duration = 880L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    fun setPlaying(value: Boolean) {
        if (playing == value) return
        playing = value
        updateAnimator()
        invalidate()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == VISIBLE
        updateAnimator()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        aggregatedVisible = isVisible
        updateAnimator()
    }

    override fun onDetachedFromWindow() {
        aggregatedVisible = false
        animator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val gap = width * 0.09f
        val barWidth = (width - gap * (BAR_COUNT - 1)) / BAR_COUNT
        val minimumHeight = height * 0.24f
        repeat(BAR_COUNT) { index ->
            val wave = if (playing && animator.isRunning) {
                ((sin(phase + index * 1.35f) + 1f) * 0.5f)
            } else {
                PAUSED_HEIGHTS[index]
            }
            val barHeight = minimumHeight + (height - minimumHeight) * (0.18f + wave * 0.72f)
            val left = index * (barWidth + gap)
            val top = (height - barHeight) / 2f
            barBounds.set(left, top, left + barWidth, top + barHeight)
            canvas.drawRoundRect(barBounds, barWidth / 2f, barWidth / 2f, paint)
        }
    }

    private fun updateAnimator() {
        val shouldAnimate = playing && windowVisible && aggregatedVisible &&
            ValueAnimator.areAnimatorsEnabled()
        if (shouldAnimate && !animator.isStarted) {
            animator.start()
        } else if (!shouldAnimate && animator.isStarted) {
            animator.cancel()
            phase = 0f
        }
    }

    private companion object {
        const val BAR_COUNT = 4
        val PAUSED_HEIGHTS = floatArrayOf(0.08f, 0.2f, 0.12f, 0.04f)
    }
}
