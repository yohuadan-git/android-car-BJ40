package com.yohuadan.bj40launcher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.longClick
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.containsString
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class MeterPanelTest {
    @Test fun freezeKeepsEachSceneUntilCleared() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val prefs = context.getSharedPreferences("navigation", Context.MODE_PRIVATE)
        val original = prefs.getBoolean("listen", true)
        val modes = LayoutModeStore(context)
        val old = modes.load()
        val session = MediaSession(context, "meter-test")
        val names = context.resources.getStringArray(R.array.meter_scenes)
        try {
            prefs.edit().putBoolean("listen", true).apply()
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "山海之间")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "林屿").build())
            session.setPlaybackState(PlaybackState.Builder().setActions(0L)
                .setState(PlaybackState.STATE_PLAYING, 2000, 1f).build())
            session.isActive = true
            modes.save(LayoutMode.CLASSIC)
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withId(R.id.navigation_card)).perform(longClick())
                onView(withId(R.id.meter_open)).perform(click())
                onView(withText(names[3])).perform(click())
                onView(withId(R.id.meter_toggle)).perform(click())
                context.sendBroadcast(Intent(AmapMonitor.ACTION).setPackage(context.packageName)
                    .putExtra("KEY_TYPE", 10001).putExtra("TYPE", 1).putExtra("ICON", 3)
                    .putExtra("NEXT_ROAD_NAME", "建设大道").putExtra("CUR_ROAD_NAME", "新华路")
                    .putExtra("SEG_REMAIN_DIS", 300).putExtra("ROUTE_REMAIN_DIS", 8600)
                    .putExtra("ROUTE_REMAIN_TIME", 1080))
                SystemClock.sleep(2300)
                onView(withId(R.id.meter_toggle)).perform(click())
                val state = onView(withId(R.id.meter_state))
                state.check(matches(withText(containsString(context.getString(R.string.meter_frozen)))))
                onView(withText(containsString("建设大道"))).check(matches(isDisplayed()))
                val listener = android.content.ComponentName(context, MediaNotificationListener::class.java)
                if (context.getSystemService(android.app.NotificationManager::class.java)
                        .isNotificationListenerAccessGranted(listener)) {
                    onView(withId(R.id.meter_data)).check(matches(withText(containsString("山海之间"))))
                }
                var frozen = ""
                state.check { view, _ -> frozen = (view as TextView).text.toString() }
                if (InstrumentationRegistry.getArguments().getString("preview") == "yes") {
                    File(context.cacheDir, "meter.png").outputStream().use { stream ->
                        inst.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, stream)
                    }
                }
                onView(withText(names[0])).perform(click())
                state.check(matches(withText(containsString(context.getString(R.string.meter_ready)))))
                pressBack()
                onView(withId(R.id.status_clock)).perform(click())
                onView(withText(R.string.meter_title)).perform(click())
                onView(withText(names[3])).perform(click())
                state.check { view, _ -> assertEquals(frozen, (view as TextView).text.toString()) }
                onView(withId(R.id.meter_clear)).perform(click())
                state.check(matches(withText(containsString(context.getString(R.string.meter_ready)))))
            }
        } finally {
            modes.save(old)
            session.release()
            prefs.edit().putBoolean("listen", original).apply()
        }
    }
}
