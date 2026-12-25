package com.yohuadan.bj40launcher

import android.content.Context
import android.widget.SeekBar
import android.widget.TextView

// Extra physical pixels inside the frame already fitted by Android.
internal data class DockClearance(val horizontal: Int = 0, val vertical: Int = 0) {
    val left get() = maxOf(horizontal, 0)
    val right get() = maxOf(-horizontal, 0)
    val top get() = maxOf(vertical, 0)
    val bottom get() = maxOf(-vertical, 0)

    fun fit(area: LauncherArea): DockClearance {
        val x = minOf(area.width / 4, area.width - 640).coerceAtLeast(0)
        val y = minOf(area.height / 4, area.height - 360).coerceAtLeast(0)
        return DockClearance(horizontal.coerceIn(-x, x), vertical.coerceIn(-y, y))
    }

    fun remaining(area: LauncherArea) = area.inset(left + right, top + bottom)
}

internal fun Context.dockClearance(area: LauncherArea): DockClearance {
    if (!CarPlatform.universal) return DockClearance()
    val prefs = platformPrefs()
    return DockClearance(prefs.getInt("dock_x", 0), prefs.getInt("dock_y", 0)).fit(area)
}

internal fun SettingsList.dockControls(initial: DockClearance, area: LauncherArea, save: (DockClearance) -> Unit) {
    val limit = DockClearance(Int.MAX_VALUE, Int.MAX_VALUE).fit(area)
    var draft = initial
    fun axis(title: Int, sides: Int, current: Int, maximum: Int, update: (Int) -> Unit) {
        if (maximum == 0) return
        var sign = if (current < 0) -1 else 1
        var pixels = kotlin.math.abs(current)
        choose(title, resources.getStringArray(sides).toList(), if (sign > 0) 0 else 1) {
            sign = if (it == 0) 1 else -1
            update(sign * pixels)
        }
        val value = TextView(context).apply {
            setTextColor(android.graphics.Color.WHITE)
            textSize = 18f
            text = context.getString(R.string.dock_pixels, pixels)
        }
        val slider = SeekBar(context).apply {
            contentDescription = context.getString(title)
            max = maximum
            progress = pixels
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    pixels = progress
                    value.text = context.getString(R.string.dock_pixels, pixels)
                    update(sign * pixels)
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        controlRow(slider, value)
    }
    axis(R.string.dock_horizontal, R.array.dock_sides, initial.horizontal, limit.horizontal) {
        draft = draft.copy(horizontal = it)
    }
    axis(R.string.dock_vertical, R.array.dock_edges, initial.vertical, limit.vertical) {
        draft = draft.copy(vertical = it)
    }
    entry(R.string.save_favorites) { save(draft) }
    entry(R.string.platform_default) { save(DockClearance()) }
    note(R.string.dock_hint)
}
