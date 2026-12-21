package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

internal fun TextView.scrollLyrics(enabled: Boolean) {
    ellipsize = if (enabled) TextUtils.TruncateAt.MARQUEE else TextUtils.TruncateAt.END
    marqueeRepeatLimit = -1
    isSelected = enabled
}

internal class IslandCapsule(context: Context) : FrameLayout(context) {
    val bars = IslandBars(context).apply { id = R.id.island_bars }
    private val line = TextView(context).apply {
        gravity = Gravity.CENTER
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
    }
    private val cover = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
    }

    init {
        addView(line)
        addView(cover)
        addView(bars)
    }

    fun lyric(value: String) {
        if (line.text.toString() != value) line.text = value
    }

    fun scrolling(enabled: Boolean) = line.scrollLyrics(enabled)

    fun artwork(image: Bitmap?) {
        if (image == null) cover.setImageResource(R.drawable.ic_music) else cover.setImageBitmap(image)
    }

    fun style(options: IslandStyle, color: Int? = null) {
        val skin = options.skin
        background = IslandSurface(options, false, color)
        val size = options.height - 20
        val disc = skin == IslandSkin.GOLD
        cover.background = GradientDrawable().apply {
            cornerRadius = if (disc) size.toFloat() else 9f
            setColor(0xff182332.toInt())
            if (disc) setStroke(6, 0xff241b15.toInt())
        }
        cover.layoutParams = LayoutParams(size, size, Gravity.START or Gravity.CENTER_VERTICAL).apply {
            marginStart = 12
        }
        cover.visibility = if (options.art && !skin.minimal) VISIBLE else GONE
        bars.tint(skin.tint)
        bars.layoutParams = LayoutParams(44, minOf(38, size), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = 20
        }
        bars.visibility = if (options.wave && !skin.minimal) VISIBLE else GONE
        line.layoutParams = LayoutParams(-1, -1).apply {
            marginStart = if (cover.visibility == VISIBLE) size + 22 else 20
            marginEnd = if (bars.visibility == VISIBLE) 74 else 20
        }
        line.setTextSize(TypedValue.COMPLEX_UNIT_PX, options.font.toFloat())
        scrolling(options.scroll)
        line.setTextColor(skin.ink)
        line.setShadowLayer(4f, 0f, 2f, Color.BLACK)
    }
}
