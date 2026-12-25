package com.yohuadan.bj40launcher

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class UniversalLauncherTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun contentFitsSystemBarsAndCutouts() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.page_container)).check(matches(isDisplayed()))
            scenario.onActivity { activity ->
                val page = activity.findViewById<android.view.View>(R.id.page_container)
                val location = IntArray(2)
                page.getLocationInWindow(location)
                assertTrue(page.width > 0 && page.height > 0)
                if (android.os.Build.VERSION.SDK_INT >= 35) {
                    val bars = page.rootWindowInsets.getInsetsIgnoringVisibility(
                        android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                    assertTrue(location[0] >= bars.left && location[1] >= bars.top)
                    assertTrue(location[0] + page.width <= page.rootView.width - bars.right)
                    assertTrue(location[1] + page.height <= page.rootView.height - bars.bottom)
                }
            }
        }
    }

    @Test fun independentIdentityAndConfigurableNavigation() {
        assertEquals("com.yohuadan.carlauncher", context.packageName)
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.KILL_BACKGROUND_PROCESSES))
        val prefs = context.platformPrefs()
        val key = CarShortcut.NAVIGATION.name
        val old = prefs.getString(key, null)
        val boot = prefs.getBoolean("boot", false)
        val modes = LayoutModeStore(context)
        val layout = modes.load()
        try {
            val target = context.launchTargets(false).first { it.component.packageName == "com.android.settings" }
            assertTrue(context.launchTargets(true).none { it.component.packageName == context.packageName })
            prefs.edit().remove("boot").putString(key, target.component.flattenToString()).apply()
            assertFalse(CarPlatform.bootEnabled(context))
            assertFalse(context.useAmap())
            modes.save(LayoutMode.CLASSIC)
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withId(R.id.navigation_card)).check(matches(isDisplayed()))
                onView(withId(R.id.personalization)).perform(click())
                onView(withId(R.id.center_general)).perform(click())
                onView(withId(R.id.platform_apps)).perform(click())
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    prefs.edit().putBoolean("boot", true).apply()
                    assertFalse(CarPlatform.bootEnabled(context))
                    onView(withId(R.id.platform_home_role)).perform(scrollTo()).check(matches(isDisplayed()))
                    onView(withId(R.id.platform_boot)).check(androidx.test.espresso.assertion.ViewAssertions.doesNotExist())
                } else {
                    onView(withId(R.id.platform_boot)).perform(scrollTo(), click())
                    assertTrue(CarPlatform.bootEnabled(context))
                }
                onView(withText(R.string.platform_nav)).perform(scrollTo(), click())
                onView(withText(R.string.platform_default)).perform(click())
                assertTrue(context.useAmap())
                pressBack()
                pressBack()
                onView(withId(R.id.navigation_card)).check(matches(isDisplayed()))
            }
            prefs.edit().putString(key, ComponentName(context, MainActivity::class.java).flattenToString()).apply()
            assertNull(context.mappedApp(CarShortcut.NAVIGATION))
        } finally {
            prefs.edit().putString(key, old).putBoolean("boot", boot).apply()
            modes.save(layout)
        }
    }

    @Test fun savedRightClearanceShiftsDialogAndMusicPage() {
        val prefs = context.platformPrefs()
        val x = prefs.getInt("dock_x", 0)
        val y = prefs.getInt("dock_y", 0)
        val modes = LayoutModeStore(context)
        val old = modes.load()
        try {
            modes.save(LayoutMode.CLASSIC)
            prefs.edit().remove("dock_x").remove("dock_y").apply()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withId(R.id.personalization)).perform(click())
                onView(withId(R.id.center_general)).perform(scrollTo(), click())
                onView(withText(R.string.dock_clearance)).perform(scrollTo(), click())
                onView(withText(context.resources.getStringArray(R.array.dock_sides)[1])).perform(scrollTo(), click())
                onView(withContentDescription(R.string.dock_horizontal)).perform(scrollTo(), click())
                onView(withText(R.string.save_favorites)).perform(scrollTo(), click())
                onView(withId(R.id.platform_apps)).check(matches(isDisplayed()))
                val offset = -prefs.getInt("dock_x", 0)
                assertTrue(offset > 0)
                var edge = 0
                scenario.onActivity { activity ->
                    val root = activity.findViewById<android.view.View>(android.R.id.content)
                    val xy = IntArray(2)
                    root.getLocationOnScreen(xy)
                    edge = xy[0] + root.width - offset
                }
                fun fits(id: Int) {
                    onView(withId(id)).check { view, error ->
                        if (error != null) throw error
                        val xy = IntArray(2)
                        view.getLocationOnScreen(xy)
                        assertTrue("right ${xy[0] + view.width}, limit $edge", xy[0] + view.width <= edge + 1)
                    }
                }
                fits(R.id.platform_apps)
                pressBack()
                onView(withId(R.id.page_container)).perform(androidx.test.espresso.action.ViewActions.swipeLeft())
                onView(withId(R.id.music_source)).check(matches(isCompletelyDisplayed()))
                fits(R.id.music_page)
                fits(R.id.music_themes)
            }
        } finally {
            prefs.edit().putInt("dock_x", x).putInt("dock_y", y).apply()
            modes.save(old)
        }
    }

    @Test fun cardsFitAndManualClearanceCanBeReset() {
        val prefs = context.platformPrefs()
        val x = prefs.getInt("dock_x", 0)
        val y = prefs.getInt("dock_y", 0)
        val modes = LayoutModeStore(context)
        val old = modes.load()
        try {
            modes.save(LayoutMode.CLASSIC)
            prefs.edit().putInt("dock_x", 80).putInt("dock_y", -24).apply()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                onView(withId(R.id.desktop_car)).check(matches(isCompletelyDisplayed()))
                onView(withId(R.id.navigation_card)).check(matches(isCompletelyDisplayed()))
                onView(withId(R.id.desktop_cover)).check(matches(isCompletelyDisplayed()))
                scenario.onActivity { activity ->
                    val cover = activity.findViewById<android.view.View>(R.id.desktop_cover)
                    assertTrue("cover height ${cover.height}", cover.height > 0)
                    assertEquals(cover.width, cover.height)
                    val page = activity.findViewById<android.view.View>(R.id.page_container)
                    val xy = IntArray(2)
                    page.getLocationInWindow(xy)
                    val dock = context.dockClearance(context.launcherArea())
                    assertTrue(xy[0] >= dock.left)
                    assertTrue(xy[1] + page.height <= page.rootView.height - dock.bottom)
                }
                onView(withId(R.id.personalization)).perform(click())
                onView(withId(R.id.center_general)).perform(click())
                onView(withText(R.string.dock_clearance)).perform(scrollTo(), click())
                onView(withText(R.string.platform_default)).perform(scrollTo(), click())
                onView(withId(R.id.platform_apps)).check(matches(isDisplayed()))
                assertEquals(0, prefs.getInt("dock_x", -1))
                assertEquals(0, prefs.getInt("dock_y", -1))
                pressBack()
                onView(withId(R.id.desktop_car)).check(matches(isCompletelyDisplayed()))
            }
        } finally {
            prefs.edit().putInt("dock_x", x).putInt("dock_y", y).apply()
            modes.save(old)
        }
    }
}
