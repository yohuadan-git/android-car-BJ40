package com.yohuadan.bj40launcher

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class LauncherSetupUiTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs = context.platformPrefs()
    private val before = prefs.all
    private val modes = LayoutModeStore(context)
    private val mode = modes.load()

    @Before fun firstRun() {
        prefs.edit().remove("guided").remove("guide_skipped").apply()
        modes.save(LayoutMode.CLASSIC)
    }

    @After fun restore() {
        modes.save(mode)
        val editor = prefs.edit()
        for (key in listOf("guided", "guide_skipped")) {
            val value = before[key] as? Boolean
            if (value == null) editor.remove(key) else editor.putBoolean(key, value)
        }
        assertTrue(editor.commit())
    }

    private fun launch(category: String = Intent.CATEGORY_LAUNCHER) =
        ActivityScenario.launch<MainActivity>(Intent(Intent.ACTION_MAIN).setClass(context, MainActivity::class.java)
            .addCategory(category).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    @Test fun skipIsPersistentAndManualGuideStillWorks() {
        launch().use { scenario ->
            onView(withId(R.id.setup_start)).check(matches(isCompletelyDisplayed()))
            onView(withId(R.id.navigation_card)).check(matches(isDisplayed()))
            onView(withId(R.id.setup_skip)).perform(click())
            assertTrue(prefs.getBoolean("guide_skipped", false))
            assertFalse(prefs.getBoolean("guided", false))
            scenario.recreate()
            onView(withId(R.id.setup_start)).check(matches(not(isDisplayed())))
            onView(withId(R.id.personalization)).perform(click())
            onView(withId(R.id.platform_guide)).check(doesNotExist())
            onView(withId(R.id.center_general)).perform(scrollTo(), click())
            onView(withId(R.id.platform_guide)).perform(scrollTo(), click())
            onView(withId(R.id.setup_finish)).perform(click())
            assertTrue(prefs.getBoolean("guided", false))
            assertFalse(prefs.contains("guide_skipped"))
        }
    }

    @Test fun reviewPermissionsAndFinishDoesNotChangeSystemSettings() {
        val access = context.launcherAccess()
        val home = context.currentHomeStatus()
        val boot = CarPlatform.bootEnabled(context)
        launch().use { scenario ->
            onView(withId(R.id.setup_start)).perform(click())
            onView(withId(R.id.setup_display)).check(matches(isDisplayed()))
            onView(withId(R.id.setup_factory)).perform(scrollTo(), click())
            onView(withId(R.id.platform_search)).check(matches(isDisplayed()))
            pressBack()
            onView(withId(R.id.center_permissions)).perform(scrollTo(), click())
            fun checkGrant(id: Int, granted: Boolean?) {
                val text = when (granted) {
                    true -> R.string.center_allowed
                    false -> R.string.center_grant
                    null -> R.string.setup_unknown
                }
                onView(withId(id)).perform(scrollTo()).check(matches(hasDescendant(withText(text))))
            }
            checkGrant(R.id.setup_listener, access.notifications)
            checkGrant(R.id.setup_overlay, access.overlay)
            checkGrant(R.id.setup_usage, access.usage)
            onView(withId(R.id.setup_audio)).perform(scrollTo()).check(matches(isDisplayed()))
            pressBack()
            val status = access.islandStatus(IslandSettings(context).rule.mode != IslandMode.ALL)
            onView(withId(R.id.setup_island)).perform(scrollTo()).check(matches(hasDescendant(withText(status))))
            onView(withId(R.id.setup_home)).perform(scrollTo()).check(matches(isDisplayed()))
            onView(withId(R.id.setup_finish)).perform(click())
            onView(withId(R.id.setup_start)).check(matches(not(isDisplayed())))
            scenario.recreate()
            onView(withId(R.id.setup_skip)).check(matches(not(isDisplayed())))
            assertEquals(access, context.launcherAccess())
            assertEquals(home, context.currentHomeStatus())
            assertEquals(boot, CarPlatform.bootEnabled(context))
        }
    }

    @Test fun homeLaunchLeavesFirstRunPending() {
        launch(Intent.CATEGORY_HOME).use {
            onView(withId(R.id.setup_start)).check(matches(not(isDisplayed())))
            onView(withId(R.id.navigation_card)).check(matches(isDisplayed()))
            assertFalse(prefs.contains("guided"))
            assertFalse(prefs.contains("guide_skipped"))
        }
    }

    @Test fun savingClearanceReopensUnfinishedGuide() {
        try {
            prefs.edit().putInt("dock_x", 0).putInt("dock_y", 0).apply()
            launch().use {
                onView(withId(R.id.setup_start)).perform(click())
                onView(withText(R.string.dock_clearance)).perform(scrollTo(), click())
                onView(withContentDescription(R.string.dock_horizontal)).perform(scrollTo(), click())
                onView(withText(R.string.save_favorites)).perform(scrollTo(), click())
                onView(withId(R.id.setup_display)).check(matches(isDisplayed()))
                onView(withId(R.id.setup_finish)).check(matches(isCompletelyDisplayed()))
                assertTrue(prefs.getInt("dock_x", 0) > 0)
                assertFalse(prefs.contains("guided"))
                pressBack()
                pressBack()
                onView(withId(R.id.setup_start)).check(matches(isCompletelyDisplayed()))
            }
        } finally {
            val editor = prefs.edit()
            for (key in listOf("dock_x", "dock_y")) {
                val value = before[key] as? Int
                if (value == null) editor.remove(key) else editor.putInt(key, value)
            }
            assertTrue(editor.commit())
        }
    }

    @Test fun unavailableOrRestrictedPermissionPageFallsBackToOwnAppDetails() {
        for (failure in listOf(ActivityNotFoundException(), SecurityException())) {
            val attempts = mutableListOf<Intent>()
            val restricted = object : ContextWrapper(context) {
                override fun startActivity(intent: Intent) {
                    attempts.add(intent)
                    if (intent.action != Settings.ACTION_APPLICATION_DETAILS_SETTINGS) throw failure
                }
            }
            restricted.openUsageAccess()
            assertEquals(listOf(Settings.ACTION_USAGE_ACCESS_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS),
                attempts.map { it.action })
            assertEquals("package:${context.packageName}", attempts.last().dataString)
        }
    }
}
