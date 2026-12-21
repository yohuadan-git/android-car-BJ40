package com.yohuadan.bj40launcher

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaDescription
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.longClick
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueUiTest {
    @Test fun galleryUsesMediaIdAndReadOnlyQueueWithLocalFavorites() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val themes = MusicThemeStore(context)
        val original = themes.theme
        val session = MediaSession(context, "gallery")
        val title = "Test song " + System.nanoTime()
        val prefs = context.getSharedPreferences("music_favorites", 0)
        val items = (0..4).map { i ->
            val art = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
            art.eraseColor(Color.rgb(10 + i, 0, 0))
            MediaSession.QueueItem(MediaDescription.Builder()
                .setMediaId("id$i").setTitle("Item $i").setIconBitmap(art).build(), 100L + i)
        }
        try {
            session.setPlaybackState(PlaybackState.Builder().setActions(0L)
                .setState(PlaybackState.STATE_PAUSED, 0, 0f).build())
            session.setQueue(items)
            themes.theme = MusicTheme.GALLERY
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var page: MusicPage
                scenario.onActivity { activity ->
                    page = MusicPage(activity, { it.run() }, {}, {}, {}, {}, {}, { session.controller }, {}, {}, libraryEnabled = true)
                    activity.setContentView(page)
                    page.bind("test", title, "Artist", null, LyricsContent(""), false, true, "id2")
                    val scene = page.getChildAt(0) as MusicScene
                    assertEquals(listOf(10, 11, 13, 14), scene.neighbors.map { Color.red(it!!.getPixel(0, 0)) })
                }
                scenario.onActivity {
                    val button = page.findViewById<View>(R.id.music_themes)
                    val pos = IntArray(2)
                    button.getLocationInWindow(pos)
                    assertTrue(pos[1] > page.height * 0.75f)
                }
                onView(withContentDescription(R.string.music_queue)).perform(click())
                onView(withText("Item 0")).check(matches(isDisplayed()))
                pressBack()
                onView(withContentDescription(R.string.music_heart)).perform(click(), longClick())
                onView(withText("$title · Artist")).check(matches(isDisplayed()))
                pressBack()
                onView(withContentDescription(R.string.music_heart)).perform(click())
                assertTrue(prefs.all.values.none { it == "$title · Artist" })
                scenario.onActivity {
                    session.setQueue(null)
                    page.updateQueue(null)
                    assertTrue((page.getChildAt(0) as MusicScene).neighbors.all { it == null })
                }
                onView(withContentDescription(R.string.music_queue)).perform(click())
                onView(withText(R.string.queue_unavailable)).check(matches(isDisplayed()))
                pressBack()
            }
        } finally {
            prefs.all.filterValues { it == "$title · Artist" }.keys.forEach { prefs.edit().remove(it).apply() }
            themes.theme = original
            session.release()
        }
    }
}
