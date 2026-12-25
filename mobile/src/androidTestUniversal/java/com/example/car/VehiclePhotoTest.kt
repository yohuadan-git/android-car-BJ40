package com.yohuadan.bj40launcher

import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executor

class VehiclePhotoTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val dir = java.nio.file.Files.createTempDirectory(app.cacheDir.toPath(), "garage").toFile()
    private val isolated = object : ContextWrapper(app) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir() = dir
        override fun getNoBackupFilesDir() = dir
        override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(dir.name, mode)
    }

    @After fun cleanup() {
        app.deleteSharedPreferences(dir.name)
        dir.deleteRecursively()
    }

    @Test fun failedAndSupersededImportsPreserveOriginalAndCleanTempFiles() {
        val source = File(dir, "source.png")
        val image = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
        image.setPixel(20, 20, android.graphics.Color.RED)
        source.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        image.recycle()
        val legacy = source.copyTo(isolated.vehicleFile())
        isolated.platformPrefs().edit().putLong("photo", 1L).apply()
        assertEquals(legacy, isolated.vehiclePhotoFile())
        assertEquals(1L, isolated.vehiclePhotoVersion())
        assertTrue(VehiclePhotos.save(isolated, ImageDecoder.createSource(source), VehiclePhotos.begin()))
        val saved = isolated.vehiclePhotoFile()
        assertFalse(legacy.exists())
        val decoded = decodeVehiclePhoto(ImageDecoder.createSource(saved))
        assertEquals(1080, decoded.width)
        assertEquals(540, decoded.height)
        assertTrue(decoded.hasAlpha())
        assertEquals(0, decoded.getPixel(0, 0))
        decoded.recycle()
        val bytes = saved.readBytes()
        val version = isolated.vehiclePhotoVersion()
        assertFalse(VehiclePhotos.save(isolated, ImageDecoder.createSource(ByteBuffer.wrap(byteArrayOf(1, 2, 3))),
            VehiclePhotos.begin()))
        assertFalse(VehiclePhotos.save(isolated, Uri.fromFile(source), VehiclePhotos.begin()))
        val stale = VehiclePhotos.begin()
        VehiclePhotos.display(isolated, false)
        assertFalse(VehiclePhotos.save(isolated, ImageDecoder.createSource(source), stale))
        assertEquals(0L, isolated.vehiclePhotoVersion())
        assertArrayEquals(bytes, saved.readBytes())
        assertTrue(dir.listFiles().orEmpty().none { it.extension == "tmp" })
        VehiclePhotos.display(isolated, true)
        assertEquals(version, isolated.vehiclePhotoVersion())
        VehiclePhotos.remove(isolated, Executor { it.run() })
        assertTrue(source.exists())
        assertFalse(saved.exists())
        assertFalse(isolated.platformPrefs().contains("photo"))
    }

    @Test fun invalidLocalPhotoFallsBackToBuiltIn() {
        isolated.vehicleFile().writeText("not an image")
        isolated.platformPrefs().edit().putLong("photo", 2L).apply()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val view = VehicleHeroView(isolated, Executor { it.run() }) {}
                activity.findViewById<FrameLayout>(android.R.id.content).addView(view, 200, 120)
                view.show(DesktopProfile(), android.graphics.Color.CYAN)
            }
            instrumentation.waitForIdleSync()
            assertEquals(0L, isolated.vehiclePhotoVersion())
        }
    }

    @Test fun fiveModelsCycleAndGarageOffersPhotoPicker() {
        val original = DesktopProfile.load(app)
        val modes = LayoutModeStore(app)
        val oldMode = modes.load()
        val prefs = app.platformPrefs()
        val hidden = prefs.all["photo_hidden"] as? Boolean
        try {
            VehiclePhotos.display(app, false)
            DesktopProfile().save(app)
            modes.save(LayoutMode.CLASSIC)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun awaitModel(index: Int) {
                    val model = app.resources.getStringArray(R.array.garage_angles)[index]
                    val description = app.getString(R.string.vehicle_switch, model)
                    val deadline = SystemClock.uptimeMillis() + 4000
                    do {
                        var shown = false
                        scenario.onActivity {
                            shown = it.findViewById<VehicleHeroView>(R.id.desktop_car).contentDescription == description
                        }
                        if (shown) return
                        SystemClock.sleep(40)
                    } while (SystemClock.uptimeMillis() < deadline)
                    fail("Model did not load: $model")
                }
                awaitModel(0)
                for (i in 1..5) {
                    // Send both events together. Sleeping between them on a busy emulator
                    // can trigger the garage long-press gesture instead of a model change.
                    val point = IntArray(2)
                    onView(withId(R.id.desktop_car)).check(matches(isCompletelyDisplayed()))
                    scenario.onActivity {
                        val view = it.findViewById<VehicleHeroView>(R.id.desktop_car)
                        view.getLocationOnScreen(point)
                        point[0] += view.width / 2
                        point[1] += view.height / 2
                    }
                    val down = SystemClock.uptimeMillis()
                    for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                            point[0].toFloat(), point[1].toFloat(), 0)
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        try {
                            assertTrue(instrumentation.uiAutomation.injectInputEvent(event, false))
                        } finally {
                            event.recycle()
                        }
                    }
                    awaitModel(i % 5)
                    assertEquals(i % 5, DesktopProfile.load(app).options[Option.ANGLE])
                }
                scenario.recreate()
                awaitModel(0)
                onView(withId(R.id.garage_open)).perform(click())
                onView(withText(R.string.platform_photo)).perform(scrollTo()).check(matches(isDisplayed()))
            }
        } finally {
            original.save(app)
            modes.save(oldMode)
            val restore = prefs.edit()
            if (hidden == null) restore.remove("photo_hidden") else restore.putBoolean("photo_hidden", hidden)
            assertTrue(restore.commit())
        }
    }
}
