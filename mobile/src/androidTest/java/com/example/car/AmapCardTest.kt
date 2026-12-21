package com.yohuadan.bj40launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.longClick
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.containsString
import org.junit.Test
import org.junit.Assert.assertTrue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AmapCardTest {
    @Test fun receivesGuideWhileBackgroundedAndClearsWhenStopped() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val prefs = context.getSharedPreferences("navigation", Context.MODE_PRIVATE)
        val original = prefs.getBoolean("listen", true)
        val modes = LayoutModeStore(context)
        val mode = modes.load()
        fun emit(key: Int, type: Int) {
            val done = CountDownLatch(1)
            val intent = Intent(AmapMonitor.ACTION).setPackage(context.packageName)
                .putExtra("KEY_TYPE", key).putExtra("TYPE", type).putExtra("ICON", 3)
                .putExtra("SEG_REMAIN_DIS", 300).putExtra("NEXT_ROAD_NAME", "建设大道")
                .putExtra("ROUTE_REMAIN_DIS", 8600).putExtra("ROUTE_REMAIN_TIME", 1080)
            context.sendOrderedBroadcast(intent, null, object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    done.countDown()
                }
            }, null, 0, null, null)
            assertTrue(done.await(5, TimeUnit.SECONDS))
            inst.waitForIdleSync()
        }
        try {
            modes.save(LayoutMode.CLASSIC)
            prefs.edit().putBoolean("listen", true).apply()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.moveToState(Lifecycle.State.CREATED)
                emit(10001, 1)
                scenario.moveToState(Lifecycle.State.RESUMED)
                val title = onView(withId(R.id.route_title))
                title.check(matches(withText(containsString("300"))))
                onView(withId(R.id.navigation_card)).perform(longClick())
                onView(withId(R.id.nav_report)).check(matches(withText(containsString("建设大道"))))
                onView(withId(R.id.nav_toggle)).perform(click())
                pressBack()
                title.check(matches(withText(R.string.dashboard_navigation)))
                emit(10001, 0)
                title.check(matches(withText(R.string.dashboard_navigation)))
                onView(withId(R.id.navigation_card)).perform(longClick())
                onView(withId(R.id.nav_toggle)).perform(click())
                pressBack()
                emit(10001, 0)
                title.check(matches(withText(containsString("300"))))
                emit(10019, 0)
                title.check(matches(withText(containsString("300"))))
                emit(10001, 2)
                title.check(matches(withText(R.string.dashboard_navigation)))
            }
        } finally {
            prefs.edit().putBoolean("listen", original).apply()
            modes.save(mode)
        }
    }
}
