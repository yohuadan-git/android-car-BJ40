package com.yohuadan.bj40launcher

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/** 在不影响普通点击和纵向手势的前提下识别左右翻页手势。 */
internal class SwipePageContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    var onSwipeLeft: (() -> Unit)? = null
    var onSwipeRight: (() -> Unit)? = null

    var motion = true
    var musicVisible = false

    private fun drag(dx: Float) {
        if (!motion) return
        val view = getChildAt(if (musicVisible) 1 else 0) ?: return
        val offset = if (musicVisible) dx.coerceAtLeast(0f) else dx.coerceAtMost(0f)
        view.animate().cancel()
        view.translationX = offset.coerceIn(-width * 0.38f, width * 0.38f)
    }

    private fun settle(distance: Float, commit: Boolean) {
        val old = getChildAt(if (musicVisible) 1 else 0)
        val switch = commit && ((distance < 0) != musicVisible)
        if (!switch) {
            old?.animate()?.translationX(0f)?.setDuration(if (motion) 160 else 0)?.start()
            return
        }
        old?.animate()?.cancel()
        old?.translationX = 0f
        if (distance < 0) onSwipeLeft?.invoke() else onSwipeRight?.invoke()
        // The arriving page already fills the window. A second slide exposes the wallpaper.
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minimumSwipeDistance = 80f * resources.displayMetrics.density
    private var downX = 0f
    private var downY = 0f
    private var intercepting = false

    init {
        // 页面空白区域没有可点击子 View 时，也必须由容器接住完整触摸序列。
        isClickable = true
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                intercepting = false
            }

            MotionEvent.ACTION_MOVE -> {
                val deltaX = event.x - downX
                val deltaY = event.y - downY
                if (abs(deltaX) > touchSlop * 2 && abs(deltaX) > abs(deltaY) * 1.35f) {
                    intercepting = true
                    drag(deltaX)
                    return true
                }
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                intercepting = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val deltaX = event.x - downX
                val deltaY = event.y - downY
                if (abs(deltaX) > touchSlop * 2 && abs(deltaX) > abs(deltaY) * 1.35f) {
                    intercepting = true
                    drag(deltaX)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val distance = event.x - downX
                val wasSwipe = intercepting && abs(distance) >= minimumSwipeDistance
                if (intercepting) settle(distance, wasSwipe)
                intercepting = false
                if (!wasSwipe) performClick()
            }

            MotionEvent.ACTION_CANCEL -> {
                settle(0f, false)
                intercepting = false
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
