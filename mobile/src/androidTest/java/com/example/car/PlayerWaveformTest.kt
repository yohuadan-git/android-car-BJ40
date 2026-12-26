package com.yohuadan.bj40launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.widget.SeekBar
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.sin

class PlayerWaveformTest {
    @Test fun stylesRenderDistinctFramesAndSurviveBackup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val envelope = WaveEnvelope()
        envelope.update(ByteArray(128) { (it * 13).toByte() }, 1f)
        val progress = WaveProgress(envelope)
        val strip = ImmersiveWave(context, envelope)
        strip.layout(0, 0, 900, 120)
        val backup = DesktopBackup.capture(context)
        var last: Bitmap? = null
        for (style in 0..3) {
            val choices = CabinOptions().with(Option.PROGRESS_WAVE, style).with(Option.IMMERSIVE_WAVE, style)
            val json = backup.copy(profile = DesktopProfile(options = choices)).encode()
            assertEquals(choices, DesktopBackup.decode(json).profile.options)
            val bitmap = Bitmap.createBitmap(900, 200, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            progress.draw(canvas, 12f, 888f, 70f, 0.5f, MusicTheme.WILDERNESS.waveColor(), style, false)
            canvas.translate(0f, 80f)
            strip.configure(MusicTheme.WILDERNESS.waveColor(), style)
            strip.draw(canvas)
            assertEquals(style == 3, bitmap.getPixel(450, 195) == 0)
            last?.let { assertFalse(bitmap.sameAs(it)) }
            last = bitmap
        }
    }

    @Test fun wavesFollowPlaybackAndImmersionAcrossThemes() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val themes = MusicThemeStore(context)
        val previous = DesktopBackup.capture(context)
        val data = ByteArray(160) { i ->
            val envelope = 0.12 + 0.88 * kotlin.math.abs(sin(i * 0.13) * sin(i * 0.23))
            (128 + 118 * envelope * sin(i * 1.61)).toInt().toByte()
        }
        val lyrics = buildLyricsContent("[00:21]晚风掠过我的肩头\n[01:22]我在山海之间等你\n[01:50]等一场温柔的日落")!!
        try {
            themes.motion = true
            themes.autoHide = true
            themes.theme = MusicTheme.WILDERNESS
            LayoutModeStore(context).save(LayoutMode.CLASSIC)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var page: MusicPage
                fun capture(name: String) {
                    if (InstrumentationRegistry.getArguments().getString("wavePreview") != "yes") return
                    val frame = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    page.draw(Canvas(frame))
                    File(context.cacheDir, "$name.png").outputStream().use {
                        frame.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                    frame.recycle()
                }
                scenario.onActivity { activity ->
                    page = MusicPage(activity, { it.run() }, {}, {}, {}, {}, {}, { null }, {}, {})
                    activity.setContentView(page)
                    page.setActive(true)
                    page.bind("NetEase Music", "山海之间", "林屿", null, lyrics, true, true)
                    page.progress(86_000L, 252_000L)
                }
                val wave = { page.findViewById<View>(R.id.immersive_wave) }
                SystemClock.sleep(800)
                scenario.onActivity {
                    for (theme in MusicTheme.visible) {
                        page.selectTheme(theme)
                        assertTrue(page.needsAudio)
                        page.waveform(data)
                        val bar = page.findViewById<SeekBar>(R.id.wave_timeline)
                        assertEquals(100_000, bar.max)
                        assertEquals(34_126, bar.progress)
                        assertEquals(341, bar.progress / 100)
                    }
                    page.selectTheme(MusicTheme.WILDERNESS)
                }
                SystemClock.sleep(600)
                scenario.onActivity {
                    page.waveform(data)
                    assertEquals(View.INVISIBLE, wave().visibility)
                    capture("normal")
                }
                // Keep the 12 Hz baseline input to verify that rendering is independent of sample cadence.
                val draws = java.util.concurrent.atomic.AtomicInteger()
                val counter = android.view.ViewTreeObserver.OnDrawListener { draws.incrementAndGet() }
                scenario.onActivity { page.viewTreeObserver.addOnDrawListener(counter) }
                fun feed(count: Int): Int {
                    draws.set(0)
                    val start = SystemClock.uptimeMillis()
                    repeat(count) { frame ->
                        scenario.onActivity { page.waveform(data) }
                        val remaining = start + (frame + 1) * 1000L / 12 - SystemClock.uptimeMillis()
                        if (remaining > 0) SystemClock.sleep(remaining)
                    }
                    return draws.get()
                }
                val normalDraws = feed(24)
                assertTrue(normalDraws > 0)
                feed(42)
                scenario.onActivity {
                    assertFalse(page.controlsVisible)
                    assertEquals(View.VISIBLE, wave().visibility)
                }
                val immersiveDraws = feed(24)
                assertTrue(immersiveDraws > 0)
                scenario.onActivity { capture("immersive") }
                SystemClock.sleep(1100)
                scenario.onActivity {
                    assertEquals(View.INVISIBLE, wave().visibility)
                    page.waveform(data)
                    assertEquals(View.VISIBLE, wave().visibility)
                }
                onView(withId(R.id.music_page)).perform(click())
                SystemClock.sleep(320)
                scenario.onActivity {
                    assertTrue(page.controlsVisible)
                    assertEquals(View.INVISIBLE, wave().visibility)
                    page.bind("NetEase Music", "山海之间", "林屿", null, lyrics, false, true)
                    page.waveform(data)
                    assertEquals(View.INVISIBLE, wave().visibility)
                }
                SystemClock.sleep(350)
                val pausedDraws = feed(24)
                scenario.onActivity {
                    page.viewTreeObserver.removeOnDrawListener(counter)
                    assertEquals(View.INVISIBLE, wave().visibility)
                    android.util.Log.i("MusicWaveTest",
                        "24 samples: normal=$normalDraws immersive=$immersiveDraws paused=$pausedDraws")
                    val off = CabinOptions().with(Option.PROGRESS_WAVE, 3).with(Option.IMMERSIVE_WAVE, 3)
                    page.configure(off, false)
                    assertFalse(page.needsAudio)
                    page.setActive(false)
                }
            }
        } finally {
            themes.theme = previous.theme
            themes.autoHide = previous.autoHide
            themes.motion = previous.motion
            LayoutModeStore(context).save(previous.page)
        }
    }

    @Test fun performanceModesAndInactivePagesGateWaveCapture() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = MusicThemeStore(context)
        val motion = store.motion
        val theme = store.theme
        val modes = LayoutModeStore(context)
        val original = modes.load()
        try {
            store.motion = true
            store.theme = MusicTheme.WILDERNESS
            modes.save(LayoutMode.CLASSIC)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val page = MusicPage(activity, { it.run() }, {}, {}, {}, {}, {}, { null }, {}, {})
                    activity.setContentView(page)
                    val options = CabinOptions()
                    page.setActive(true)
                    page.bind("test", "track", "artist", null, LyricsContent(""), true, true)
                    page.configure(options, false, performance = Performance.FAST)
                    assertFalse(page.needsAudio)
                    page.configure(options, false, performance = Performance.BALANCED)
                    assertTrue(page.needsAudio)
                    page.configure(options, false, performance = Performance.VISUAL)
                    assertTrue(page.needsAudio)
                    page.configure(options.with(Option.PROGRESS_WAVE, 3), false)
                    assertFalse(page.needsAudio)
                    page.configure(options, false)
                    assertTrue(page.needsAudio)
                    page.setActive(false)
                    assertFalse(page.needsAudio)
                    page.waveform(byteArrayOf(0, 1))
                    assertEquals(View.INVISIBLE, page.findViewById<View>(R.id.immersive_wave).visibility)
                }
            }
        } finally {
            store.motion = motion
            store.theme = theme
            modes.save(original)
        }
    }
}
