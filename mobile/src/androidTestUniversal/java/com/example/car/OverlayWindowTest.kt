package com.yohuadan.bj40launcher

import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

@SdkSuppress(minSdkVersion = 30)
class OverlayWindowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun awaitWindow(assertion: (View) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + 8000
        do {
            var ready = false
            instrumentation.runOnMainSync {
                val root = WindowInspector.getGlobalWindowViews().singleOrNull { it.id == R.id.island_capsule }
                ready = root != null && root.isAttachedToWindow && root.isLaidOut && assertion(root)
            }
            if (ready) return
            SystemClock.sleep(80)
        } while (SystemClock.uptimeMillis() < deadline)
        fail("Overlay did not reach the requested layout")
    }

    @Test fun edgePlacementExpansionAndRemoval() {
        verifyOverlay(false)
    }

    @Test fun passThroughUsesSystemOpacityLimit() {
        verifyOverlay(true)
    }

    private fun verifyOverlay(passThrough: Boolean) {
        assertTrue("Grant overlay access to the test launcher", Settings.canDrawOverlays(context))
        val settings = IslandSettings(context)
        val old = settings.read()
        var window: IslandWindow? = null
        try {
            settings.save(IslandStyle(x = 4000, y = 4000, passthrough = passThrough))
            instrumentation.runOnMainSync {
                window = IslandWindow(context, DesktopProfile(), {}, {}, {})
                window!!.show(false)
            }
            awaitWindow { root ->
                val params = root.layoutParams as WindowManager.LayoutParams
                assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
                assertEquals(passThrough, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
                if (passThrough && Build.VERSION.SDK_INT >= 31) {
                    val input = context.getSystemService(android.hardware.input.InputManager::class.java)
                    assertTrue(params.alpha <= input.maximumObscuringOpacityForTouch)
                }
                root.height == 64 && fits(root)
            }
            if (!passThrough) {
                instrumentation.runOnMainSync { window!!.show(true) }
                awaitWindow { root ->
                    root.height > 64 && fits(root) &&
                        root.findViewById<View>(R.id.island_collapse).isShown
                }
                instrumentation.runOnMainSync { window!!.show(false) }
                awaitWindow { it.height == 64 && fits(it) }
            }
        } finally {
            instrumentation.runOnMainSync { window?.hide() }
            settings.save(old)
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            assertFalse(WindowInspector.getGlobalWindowViews().any { it.id == R.id.island_capsule })
        }
    }

    private fun fits(root: View): Boolean {
        val metrics = root.context.getSystemService(WindowManager::class.java).currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
            android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
        val xy = IntArray(2)
        root.getLocationOnScreen(xy)
        val bounds = metrics.bounds
        return xy[0] >= bounds.left + bars.left && xy[1] >= bounds.top + bars.top &&
            xy[0] + root.width <= bounds.right - bars.right &&
            xy[1] + root.height <= bounds.bottom - bars.bottom
    }
}
