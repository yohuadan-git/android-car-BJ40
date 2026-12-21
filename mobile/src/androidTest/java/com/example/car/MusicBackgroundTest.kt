package com.yohuadan.bj40launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MusicBackgroundTest {
    @Test fun backgroundFillsWindowWhileArtworkKeepsAspectRatio() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val store = MusicThemeStore(instrumentation.targetContext)
        val original = store.theme
        try {
            store.theme = MusicTheme.OCEAN
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val page = MusicPage(activity, { it.run() }, {}, {}, {}, {}, {}, { null }, {}, {})
                    val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                    cover.eraseColor(Color.MAGENTA)
                    page.bind("app", "title", "artist", cover, LyricsContent(""), false, false)
                    for ((w, h) in listOf(1920 to 648, 1740 to 720, 1280 to 720)) {
                        page.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                        page.layout(0, 0, w, h)
                        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        page.draw(Canvas(image))
                        for (x in listOf(0, w - 1)) for (y in listOf(0, h - 1)) {
                            assertTrue("blank corner ($x, $y) at $w x $h", image.getPixel(x, y) != Color.BLACK)
                        }
                        val scale = minOf(w / 1740f, h / 720f)
                        val cx = (w / 2f - 478 * scale).toInt()
                        val cy = (h / 2f - 115 * scale).toInt()
                        val coverWidth = (0 until w).count { image.getPixel(it, cy) == Color.MAGENTA }
                        val coverHeight = (0 until h).count { image.getPixel(cx, it) == Color.MAGENTA }
                        assertEquals(380 * scale, coverWidth.toFloat(), 2f)
                        assertEquals(coverWidth.toFloat(), coverHeight.toFloat(), 2f)
                        image.recycle()
                    }
                    page.release()
                }
            }
        } finally {
            store.theme = original
        }
    }
}
