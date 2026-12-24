package com.yohuadan.bj40launcher

import android.app.NotificationManager
import android.content.ComponentName
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class DiagnosticUiTest {
    private val bluetoothPackage = "com.nforetek.bt.customer.service"
    private val radioPackage = "com.adayo.app.radio"
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun classic(test: (ActivityScenario<MainActivity>) -> Unit) {
        val modes = LayoutModeStore(context)
        val old = modes.load()
        try {
            modes.save(LayoutMode.CLASSIC)
            ActivityScenario.launch(MainActivity::class.java).use(test)
        } finally {
            modes.save(old)
        }
    }

    @Test fun alreadyEnabledIslandSurvivesReentryAndRecreation() {
        assumeTrue(Settings.canDrawOverlays(context) && context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(context, MediaNotificationListener::class.java)))
        val settings = IslandSettings(context)
        val old = settings.enabled
        try {
            settings.enabled = false
            classic { scenario ->
                onView(withId(R.id.personalization)).perform(click())
                onView(withId(R.id.island_tab)).perform(click())
                onView(withId(R.id.island_enable)).perform(click())
                repeat(2) {
                    onView(withId(R.id.desktop_settings)).perform(click())
                    onView(withId(R.id.island_tab)).perform(click())
                    onView(withId(R.id.island_enable)).check(matches(isChecked()))
                    onView(withId(R.id.island_preview)).check(matches(isDisplayed()))
                }
                pressBack()
                scenario.recreate()
                onView(withId(R.id.personalization)).perform(click())
                onView(withId(R.id.island_tab)).perform(click())
                onView(withId(R.id.island_preview)).check(matches(isDisplayed()))
                assertTrue(settings.enabled)
            }
        } finally {
            settings.enabled = old
        }
    }

    @Test fun detailsStayWithinSettingsAndBackRestoresParent() {
        val theme = MusicThemeStore(context)
        val old = theme.theme
        val profile = DesktopProfile.load(context)
        try {
            DesktopProfile().save(context)
            classic {
                onView(withId(R.id.personalization)).perform(click())
                fun open(title: Int) {
                    onView(withText(title)).perform(scrollTo(), click())
                    onView(withId(R.id.center_back)).check(matches(isDisplayed()))
                }
                open(R.string.garage_title)
                onView(withId(R.id.garage_auto_name)).check(matches(isDisplayed()))
                pressBack()
                open(R.string.favorites)
                onView(withText(R.string.save_favorites)).check(matches(isDisplayed()))
                pressBack()
                onView(withId(R.id.center_music)).perform(click())
                open(R.string.center_source)
                onView(withId(R.id.music_follow)).check(matches(isDisplayed()))
                pressBack()
                open(R.string.music_themes)
                onView(withText(R.string.theme_ocean)).perform(click())
                assertEquals(MusicTheme.OCEAN, theme.theme)
                assertEquals(LayoutMode.CLASSIC, LayoutModeStore(context).load())
                pressBack()
                open(R.string.center_more)
                onView(withText(R.string.music_general)).check(matches(isDisplayed()))
                onView(withId(R.id.center_about)).perform(click())
                open(R.string.center_diagnostics)
                onView(withText(R.string.nav_diagnostics)).perform(scrollTo(), click())
                onView(withId(R.id.meter_open)).perform(click())
                onView(withId(R.id.meter_inventory)).perform(click())
                onView(withId(R.id.meter_export)).check(matches(isDisplayed()))
                onView(withId(R.id.meter_marks)).perform(click())
                onView(withText(context.resources.getStringArray(R.array.diag_results)[1])).perform(click())
                pressBack()
                onView(withId(R.id.nav_report)).check(matches(isDisplayed()))
                pressBack()
                onView(withText(R.string.status_memory)).check(matches(isDisplayed()))
                pressBack()
                onView(withId(R.id.center_about)).check(matches(isSelected()))
            }
        } finally {
            profile.save(context)
            theme.theme = old
        }
    }

    @Test fun archiveIncludesAllScenesAndNoPrivateValues() {
        val sample = SceneCapture()
        val privateText = "敏感内容TEST123"
        val item = AmapGuide(0, 3, "300", privateText, privateText, "", "", privateText, 222)
        sample.navigation(300, NavReading(10001, 0, 3, null, item, mapOf("ICON" to "number")))
        sample.mark("cluster", "normal")
        val reading = MediaReading(listOf(bluetoothPackage, radioPackage, NETEASE_PACKAGE).map {
            SessionReading(it, 3, 0, 345, 500, 25, 1, 2, privateText, privateText, true,
                mapOf("title" to "text"), mapOf("radio" to "number"))
        }, "ok")
        sample.record(0, reading.copy(sessions = listOf(reading.sessions.first().copy(pkg = "example.transient"))))
        sample.record(2000, reading)
        assertFalse(sample.freeze().toString().contains(privateText))
        val output = ByteArrayOutputStream()
        DiagnosticReport(List(4) { sample.freeze() }, Inventory(emptyList(), emptyList(), "visible_only"),
            1740, 720).write(context, output)
        val files = mutableMapOf<String, String>()
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                files[entry.name] = String(zip.readBytes(), Charsets.UTF_8)
                zip.closeEntry()
            }
        }
        assertEquals(11, files.size)
        assertTrue(files.values.none { privateText in it })
        val sessions = JSONObject(files.getValue("media_sessions.json"))
        sceneKeys.forEach { assertEquals(3, sessions.getJSONObject(it).getJSONArray("sessions").length()) }
        assertEquals(1, JSONObject(files.getValue("navigation.json")).getJSONObject("amap").getInt("valid"))
        assertTrue("example.transient" in files.getValue("media_sessions.json"))
        assertTrue("normal" in files.getValue("observations.json"))
        assertTrue(bluetoothPackage in files.getValue("bluetooth.json"))
        assertFalse(radioPackage in files.getValue("bluetooth.json"))
    }
}
