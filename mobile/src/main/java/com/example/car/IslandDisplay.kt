package com.yohuadan.bj40launcher

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.os.Build
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import kotlin.math.min

// A notification listener is not a visual context on modern Android.
internal fun Context.islandWindowContext(): Context {
    if (!CarPlatform.universal || Build.VERSION.SDK_INT < 30) return this
    return runCatching {
        val display = requireNotNull(getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY))
        createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    }.getOrDefault(this)
}

// WindowManager places x/y relative to its fitted frame. Only subtract the insets from
// the usable size, never add the same offset to the window a second time.
internal fun Context.islandArea(): LauncherArea {
    val frame = islandFrame()
    return dockClearance(frame).remaining(frame)
}

internal fun Context.islandFrame(): LauncherArea {
    if (CarPlatform.universal && Build.VERSION.SDK_INT >= 30) {
        val area = runCatching {
            val metrics = getSystemService(WindowManager::class.java).currentWindowMetrics
            val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            LauncherArea(metrics.bounds.width(), metrics.bounds.height())
                .inset(bars.left + bars.right, bars.top + bars.bottom)
        }.getOrNull()
        if (area != null && area.width > 0 && area.height > 0) return area
    }
    val metrics = resources.displayMetrics
    return LauncherArea(metrics.widthPixels.coerceAtLeast(1), metrics.heightPixels.coerceAtLeast(1))
}

internal fun overlayAlpha(passThrough: Boolean, limit: Float?): Float =
    if (!passThrough) 1f else limit?.takeIf { it in 0f..1f } ?: 0.8f

internal fun WindowManager.LayoutParams.fitIsland(context: Context, passThrough: Boolean) {
    if (!CarPlatform.universal) return
    if (Build.VERSION.SDK_INT >= 30) {
        setFitInsetsTypes(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        setFitInsetsIgnoringVisibility(true)
    }
    if (Build.VERSION.SDK_INT >= 31 && passThrough) {
        alpha = overlayAlpha(true, runCatching {
            context.getSystemService(InputManager::class.java).maximumObscuringOpacityForTouch
        }.getOrNull())
    }
}

internal fun IslandBounds.panelScale(): Float = min(1f, min(width / 632f, height / 216f))
