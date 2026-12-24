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
}
