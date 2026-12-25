package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.longClick
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class ShortcutMappingTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.platformPrefs()
    private val previous = CarShortcut.entries.associateWith { prefs.getString(it.name, null) }
    private val modes = LayoutModeStore(context)
    private val mode = modes.load()

    private fun map(slot: CarShortcut, component: ComponentName?) {
        prefs.edit().putString(slot.name, component?.flattenToString()).apply()
    }

    @Before fun prepare() {
        modes.save(LayoutMode.CLASSIC)
        CarShortcut.entries.forEach { map(it, null) }
    }

    @After fun restore() {
        val editor = prefs.edit()
        previous.forEach { (slot, value) -> editor.putString(slot.name, value) }
        editor.apply()
        modes.save(mode)
    }

    @Test fun homeRequiresRealHomeAndSettingsFallbackKeepsSavedChoice() {
        val normal = context.launchTargets(false).first { it.component.packageName == ANDROID_SETTINGS_PACKAGE }
        val home = context.launchTargets(true).first()
        assertFalse(home.component.packageName == context.packageName)
        assertNull(context.resolveShortcut(CarShortcut.HOME, normal.component))
        assertTrue(normal.matchesShortcut("ANDROID.SETTINGS"))
        assertTrue(normal.matchesShortcut(normal.component.className))
        assertFalse(normal.matchesShortcut("no-such-entry"))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val launches = mutableListOf<Intent>()
                val failures = mutableListOf<Int>()
                val manager = SystemShortcutManager(activity, { launches.add(it) }, { failures.add(it) })
                map(CarShortcut.HOME, home.component)
                manager.openFactoryLauncher()
                assertEquals(home.component, launches.single().component)
                assertTrue(launches.single().hasCategory(Intent.CATEGORY_HOME))
                map(CarShortcut.HOME, normal.component)
                manager.openFactoryLauncher()
                assertEquals(Settings.ACTION_HOME_SETTINGS, launches.last().action)
                assertEquals(normal.component, context.mappedApp(CarShortcut.HOME))
                map(CarShortcut.SETTINGS, ComponentName("missing.test", "missing.test.Settings"))
                manager.openCarSettings()
                assertEquals(Settings.ACTION_SETTINGS, launches.last().action)
                map(CarShortcut.NAVIGATION, normal.component)
                manager.openAmap()
                assertEquals(normal.component, launches.last().component)
                assertTrue(launches.last().hasCategory(Intent.CATEGORY_LAUNCHER))
                assertFalse(context.useAmap())
                map(CarShortcut.RADIO, normal.component)
                manager.openRadio()
                assertEquals(normal.component, launches.last().component)
                assertEquals(5, launches.size)
                assertTrue(failures.isEmpty())
            }
        }
    }

    @Test fun missingMapOpensPickerAndResetRestoresDefault() {
        val missing = ComponentName("test.notinstalled", "test.notinstalled.Maps")
        map(CarShortcut.NAVIGATION, missing)
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.navigation_card)).perform(click())
            onView(withId(R.id.platform_test)).check(matches(isDisplayed()))
            onView(withId(R.id.platform_search)).perform(replaceText("not-installed-123"))
            assertEquals(missing, context.mappedApp(CarShortcut.NAVIGATION))
            onView(withText(R.string.platform_default)).perform(click())
            assertNull(context.mappedApp(CarShortcut.NAVIGATION))
            assertTrue(context.useAmap())
        }
    }

    @Test fun mediaButtonsReassignIndependentlyAndSurviveRecreation() {
        val missing = ComponentName("test.missing", "test.missing.Player")
        listOf(CarShortcut.BLUETOOTH, CarShortcut.RADIO, CarShortcut.PHONE).forEach { map(it, missing) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withText(R.string.platform_bt)).perform(click())
            onView(withId(R.id.platform_search)).check(matches(isDisplayed()))
            pressBack()
            onView(withText(R.string.radio)).perform(longClick())
            onView(withText(R.string.platform_default)).perform(click())
            assertNull(context.mappedApp(CarShortcut.RADIO))
            scenario.recreate()
            onView(withText(R.string.radio)).check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist())
            onView(withText(R.string.platform_phone)).check(matches(isDisplayed()))
            assertEquals(missing, context.mappedApp(CarShortcut.BLUETOOTH))
            assertEquals(missing, context.mappedApp(CarShortcut.PHONE))
            onView(withId(R.id.personalization)).perform(click())
            onView(withId(R.id.center_general)).perform(scrollTo(), click())
            onView(withId(R.id.platform_apps)).perform(scrollTo(), click())
            onView(withText(R.string.platform_phone)).perform(scrollTo(), click())
            onView(withId(R.id.platform_search)).check(matches(isDisplayed()))
        }
    }
}
