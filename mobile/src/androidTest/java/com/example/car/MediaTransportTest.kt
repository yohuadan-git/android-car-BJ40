package com.yohuadan.bj40launcher

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.swipeLeft
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isEnabled
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matchers.allOf
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class MediaTransportTest {
    @Test fun classicControlsWithUnadvertisedActions() = exercise(false)

    @Test fun musicControlsWithUnadvertisedActions() = exercise(true)

    private fun exercise(secondPage: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val listener = ComponentName(context, MediaNotificationListener::class.java)
        assumeTrue("Requires notification listener access on an isolated test device",
            context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener))
        val prefs = context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE)
        val apps = MusicAppStore(context)
        val oldPackage = apps.selectedPackage()
        val oldFollow = apps.follow
        val mode = LayoutModeStore(context)
        val oldMode = mode.load()
        val themes = MusicThemeStore(context)
        val oldHide = themes.autoHide
        val session = MediaSession(context, "transport-test")
        val events = LinkedBlockingQueue<String>()
        fun state(value: Int) {
            session.setPlaybackState(PlaybackState.Builder().setActions(0L)
                .setState(value, 1000, if (value == PlaybackState.STATE_PLAYING) 1f else 0f).build())
        }
        try {
            mode.save(LayoutMode.CLASSIC)
            themes.autoHide = false
            apps.follow = false
            apps.select(context.packageName)
            session.setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    state(PlaybackState.STATE_PLAYING)
                    events.add("play")
                }
                override fun onPause() {
                    state(PlaybackState.STATE_PAUSED)
                    events.add("pause")
                }
                override fun onSkipToNext() { events.add("next") }
                override fun onSkipToPrevious() { events.add("previous") }
            }, Handler(Looper.getMainLooper()))
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "transport fixture").build())
            state(PlaybackState.STATE_PAUSED)
            session.isActive = true
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withText("transport fixture")).check(matches(isDisplayed()))
                if (secondPage) onView(withId(R.id.page_container)).perform(swipeLeft())
                fun press(label: Int, event: String) {
                    onView(allOf(withContentDescription(label), isDisplayed()))
                        .check(matches(isEnabled())).perform(click())
                    assertEquals(event, events.poll(3, TimeUnit.SECONDS))
                }
                press(R.string.play, "play")
                press(R.string.pause, "pause")
                press(R.string.previous_track, "previous")
                press(R.string.next_track, "next")
            }
        } finally {
            session.release()
            prefs.edit().putString("selected_music_package", oldPackage).apply()
            apps.follow = oldFollow
            mode.save(oldMode)
            themes.autoHide = oldHide
        }
    }
}
