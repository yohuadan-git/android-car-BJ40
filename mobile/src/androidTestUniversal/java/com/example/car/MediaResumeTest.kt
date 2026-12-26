package com.yohuadan.bj40launcher

import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

// Requires notification access on the isolated test device. No audio is played.
class MediaResumeTest {
    @Test fun resumeReadsTheReplacementSessionInsteadOfStaleMetadata() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue("Grant notification access for this test", app.notificationGrant() == true)
        val modes = LayoutModeStore(app)
        val original = modes.load()
        val store = MusicAppStore(app)
        val follow = store.follow
        val originalPlayer = store.selectedPackage()
        fun session(title: String) = MediaSession(app, "launcher-test").apply {
            setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build())
            setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PAUSED, 0L, 0f).build())
            isActive = true
        }
        fun hasTitle(view: View, title: String): Boolean = when (view) {
            is TextView -> view.isShown && view.text.toString() == title
            is ViewGroup -> (0 until view.childCount).any { hasTitle(view.getChildAt(it), title) }
            else -> false
        }
        var player = session("before-stop")
        try {
            store.select(app.packageName)
            store.follow = false
            modes.save(LayoutMode.CLASSIC)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun awaitTitle(title: String) {
                    val end = SystemClock.uptimeMillis() + 8000
                    do {
                        var found = false
                        scenario.onActivity { found = hasTitle(it.window.decorView, title) }
                        if (found) return
                        SystemClock.sleep(80)
                    } while (SystemClock.uptimeMillis() < end)
                    fail("Missing session title: $title")
                }
                awaitTitle("before-stop")
                scenario.moveToState(Lifecycle.State.CREATED)
                player.release()
                player = session("after-resume")
                scenario.moveToState(Lifecycle.State.RESUMED)
                awaitTitle("after-resume")
                scenario.onActivity { assertFalse(hasTitle(it.window.decorView, "before-stop")) }
            }
        } finally {
            player.release()
            modes.save(original)
            store.follow = follow
            if (originalPlayer == null) store.removed(app.packageName) else store.select(originalPlayer)
        }
    }
}
