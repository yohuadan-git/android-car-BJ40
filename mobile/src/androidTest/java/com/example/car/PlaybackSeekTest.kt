package com.yohuadan.bj40launcher

import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.SeekBar
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class PlaybackSeekTest {
    @Test fun failedSessionBindingRetriesOnceAndStopCancelsOutstandingRetry() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        assumeTrue(app.notificationGrant() == true)
        var attempts = 0
        var failNext = true
        val recovered = CountDownLatch(1)
        val observer = MediaSessionObserver(
            app, Handler(Looper.getMainLooper()), canConnect = { true },
            received = {
                attempts++
                if (failNext) {
                    failNext = false
                    error("Simulated session registration failure")
                }
                recovered.countDown()
            },
            disconnected = {}
        )
        try {
            instrumentation.runOnMainSync { observer.refresh() }
            assertTrue(recovered.await(4, TimeUnit.SECONDS))
            var whenStopped = 0
            instrumentation.runOnMainSync {
                assertTrue(attempts >= 2)
                failNext = true
                observer.refresh()
                observer.stop()
                whenStopped = attempts
            }
            SystemClock.sleep(800)
            instrumentation.runOnMainSync { assertEquals(whenStopped, attempts) }
        } finally {
            instrumentation.runOnMainSync { observer.stop() }
        }
    }

    @Test fun pausedSeekIgnoresStaleCallbackThenResyncsIfPlayerRejectsCommand() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(app.notificationGrant() == true)
        val modes = LayoutModeStore(app)
        val original = modes.load()
        val store = MusicAppStore(app)
        val follow = store.follow
        val source = store.selectedPackage()
        val commands = LinkedBlockingQueue<Long>()
        val player = MediaSession(app, "delayed-seek")
        fun publish(position: Long) {
            player.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_SEEK_TO)
                .setState(PlaybackState.STATE_PAUSED, position, 0f).build())
        }
        try {
            store.select(app.packageName)
            store.follow = false
            modes.save(LayoutMode.MUSIC)
            player.setCallback(object : MediaSession.Callback() {
                override fun onSeekTo(pos: Long) {
                    commands.offer(pos)
                    publish(10_000L)
                }
            }, Handler(Looper.getMainLooper()))
            player.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Seek test")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 100_000L).build())
            publish(10_000L)
            player.isActive = true
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                fun awaitPosition(percent: Int, timeout: Long) {
                    val deadline = SystemClock.uptimeMillis() + timeout
                    do {
                        var found = false
                        scenario.onActivity {
                            val bar = it.findViewById<SeekBar>(R.id.wave_timeline)
                            found = bar != null && bar.isEnabled && bar.isShown &&
                                kotlin.math.abs(bar.progress * 100f / bar.max - percent) < 2f
                        }
                        if (found) return
                        SystemClock.sleep(60L)
                    } while (SystemClock.uptimeMillis() < deadline)
                    fail("Seek bar did not reach $percent%")
                }
                awaitPosition(10, 8000L)
                scenario.onActivity {
                    val bar = it.findViewById<SeekBar>(R.id.wave_timeline)
                    val down = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                            bar.width * 0.75f, bar.height / 2f, 0)
                        bar.dispatchTouchEvent(event)
                        event.recycle()
                    }
                }
                val target = requireNotNull(commands.poll(2L, TimeUnit.SECONDS))
                assertTrue(target in 73_000L..77_000L)
                SystemClock.sleep(450L)
                awaitPosition(75, 500L)
                awaitPosition(10, 3500L)
            }
        } finally {
            player.release()
            modes.save(original)
            store.follow = follow
            if (source == null) store.removed(app.packageName) else store.select(source)
        }
    }
}
