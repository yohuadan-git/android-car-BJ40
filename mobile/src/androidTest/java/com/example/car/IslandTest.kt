package com.yohuadan.bj40launcher

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class IslandTest {
    @Test fun malformedVisibilityRulesStayHiddenUntilReconfigured() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val file = "test-island-rule"
        val context = object : android.content.ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(file, mode)
        }
        val prefs = context.launcherPreferences("music_island")
        val settings = IslandSettings(context)
        try {
            prefs.edit().remove("mode").remove("packages").apply()
            assertEquals(IslandRule(), settings.rule)
            for (edit in listOf(
                { prefs.edit().putString("mode", "UNKNOWN").putStringSet("packages", emptySet()) },
                { prefs.edit().putInt("mode", 0) },
                { prefs.edit().putString("mode", "EXCEPT").putInt("packages", 1) },
                { prefs.edit().putString("mode", "EXCEPT").remove("packages") }
            )) {
                edit().apply()
                assertTrue(settings.invalidRule)
                assertFalse(settings.rule.allows("player"))
            }
            settings.rule = IslandRule(IslandMode.EXCEPT, setOf("maps"))
            assertFalse(settings.invalidRule)
            assertTrue(settings.rule.allows("player"))
            assertFalse(settings.rule.allows("maps"))
        } finally {
            app.deleteSharedPreferences(file)
        }
    }

    @Test fun lyricMovesOnlyWhenOverflowingAndEnabled() {
        val inst = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var capsule: IslandCapsule
            val style = IslandStyle(width = 320, wave = false, art = false)
            scenario.onActivity {
                capsule = IslandCapsule(it)
                it.addContentView(capsule, android.view.ViewGroup.LayoutParams(style.width, style.height))
                capsule.style(style)
                capsule.lyric("一条需要横向滚动才能读到最后一个字的长歌词")
            }
            inst.waitForIdleSync()
            fun frame(): Bitmap {
                val bitmap = Bitmap.createBitmap(style.width, style.height, Bitmap.Config.ARGB_8888)
                inst.runOnMainSync { capsule.draw(android.graphics.Canvas(bitmap)) }
                return bitmap
            }
            val first = frame()
            SystemClock.sleep(1700)
            assertFalse(first.sameAs(frame()))
            scenario.onActivity { capsule.style(style.copy(scroll = false)) }
            inst.waitForIdleSync()
            val disabled = frame()
            SystemClock.sleep(1500)
            assertTrue(disabled.sameAs(frame()))
            scenario.onActivity {
                capsule.style(style)
                capsule.lyric("短歌词")
            }
            inst.waitForIdleSync()
            val short = frame()
            SystemClock.sleep(1500)
            assertTrue(short.sameAs(frame()))
        }
    }

    @Test fun foregroundRuleTracksAppSwitchAndReturn() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        assumeTrue(context.canReadUsage())
        val calculator = context.packageManager.getLaunchIntentForPackage("com.android.calculator2")
        assumeTrue(calculator != null)
        val events = LinkedBlockingQueue<Boolean>()
        val rule = IslandRule(IslandMode.ONLY, setOf("com.android.calculator2"))
        val monitor = IslandVisibility(context, rule) { events.add(it) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity {
                    monitor.start()
                    it.startActivity(calculator)
                }
                assertEquals(true, events.poll(6, TimeUnit.SECONDS))
                inst.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                assertEquals(false, events.poll(6, TimeUnit.SECONDS))
            } finally {
                inst.runOnMainSync { monitor.stop() }
            }
        }
    }

    @Test fun barsReactToSamplesAndStopWhenPaused() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            val bars = IslandBars(inst.targetContext)
            bars.layout(0, 0, 44, 38)
            bars.tint(android.graphics.Color.WHITE)
            fun frame(): Bitmap {
                val bitmap = Bitmap.createBitmap(44, 38, Bitmap.Config.ARGB_8888)
                bars.draw(android.graphics.Canvas(bitmap))
                return bitmap
            }
            val idle = frame()
            bars.mode = IslandBars.Mode.CAPTURE
            assertTrue(idle.sameAs(frame()))
            bars.sample(ByteArray(128) { 0 })
            val peak = frame()
            assertFalse(idle.sameAs(peak))
            bars.sample(ByteArray(128) { 128.toByte() })
            assertFalse(peak.sameAs(frame()))
            bars.mode = IslandBars.Mode.OFF
            bars.sample(ByteArray(128) { 0 })
            assertTrue(idle.sameAs(frame()))
        }
    }

    @Test fun compactExpandsControlsCollapsesAndLeavesOnHome() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val component = ComponentName(context, MediaNotificationListener::class.java)
        assumeTrue(Settings.canDrawOverlays(context) &&
            context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component))
        val calculator = ComponentName("com.android.calculator2", "com.android.calculator2.Calculator")
        assumeTrue(runCatching { context.packageManager.getActivityInfo(calculator, 0) }.isSuccess)
        val auto = instrument.uiAutomation
        val serviceInfo = auto.serviceInfo
        val flags = serviceInfo.flags
        serviceInfo.flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        auto.serviceInfo = serviceInfo
        val settings = IslandSettings(context)
        val original = settings.enabled
        val oldStyle = settings.read()
        val apps = MusicAppStore(context)
        val source = apps.selectedPackage()
        val follow = apps.follow
        val session = MediaSession(context, "island-test")
        val events = LinkedBlockingQueue<String>()
        fun node(name: String): AccessibilityNodeInfo? {
            for (window in auto.windows) {
                val root = window.root ?: continue
                val result = root.findAccessibilityNodeInfosByViewId(context.packageName + ":id/" + name)
                if (result.isNotEmpty()) return result.first()
            }
            return null
        }
        fun waitFor(name: String): AccessibilityNodeInfo {
            repeat(50) {
                node(name)?.let { return it }
                SystemClock.sleep(150)
            }
            error("Missing $name")
        }
        fun assertExpanded() {
            // Distinguish a missing accessibility tree from an actual collapse.
            repeat(6) {
                val expanded = node("island_collapse")
                if (expanded != null) {
                    assertTrue(expanded.isVisibleToUser)
                    return
                }
                assertNull("Collapsed before the idle timeout", node("island_expand"))
                SystemClock.sleep(80)
            }
            fail("Expanded player disappeared")
        }
        fun capture(name: String) {
            if (InstrumentationRegistry.getArguments().getString("preview") != "yes") return
            SystemClock.sleep(600)
            val bitmap = auto.takeScreenshot()
            File(context.cacheDir, "$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        try {
            settings.save(IslandStyle())
            settings.enabled = true
            apps.follow = false
            apps.select(context.packageName)
            session.setCallback(object : MediaSession.Callback() {
                override fun onSkipToNext() { events.add("next") }
                override fun onPause() {
                    session.setPlaybackState(PlaybackState.Builder()
                        .setState(PlaybackState.STATE_PAUSED, 90000, 0f).build())
                    events.add("pause")
                }
                override fun onPlay() {
                    session.setPlaybackState(PlaybackState.Builder()
                        .setState(PlaybackState.STATE_PLAYING, 90000, 1f).build())
                    events.add("play")
                }
            }, Handler(Looper.getMainLooper()))
            session.setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "山海之间")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "林屿")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 252000)
                .putString("lyrics", "[00:01]我在山海之间等你\n[02:40]等一场温柔的日落")
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,
                    android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.cover_lake_0))
                .build())
            session.setPlaybackState(PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 86000, 1f).build())
            session.isActive = true
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                assertNull(node("island_capsule"))
                scenario.onActivity { activity ->
                    activity.startActivity(Intent(Intent.ACTION_MAIN).setComponent(calculator))
                }
                // Android 9 may rebind the notification listener after the test APK is installed.
                // Let that initial system handoff settle before measuring window continuity.
                waitFor("island_expand")
                SystemClock.sleep(3500)
                val small = waitFor("island_expand")
                assertTrue(small.contentDescription.toString().contains("我在山海之间等你"))
                capture("compact")
                val originalWindow = small.windowId
                fun drag(edge: Boolean, dx: Int, dy: Int) {
                    val area = android.graphics.Rect()
                    waitFor("island_expand").getBoundsInScreen(area)
                    val x = if (edge) area.right - 30 else area.centerX()
                    val y = area.centerY()
                    val start = SystemClock.uptimeMillis()
                    fun send(action: Int, left: Int, top: Int) {
                        val event = android.view.MotionEvent.obtain(start, SystemClock.uptimeMillis(),
                            action, left.toFloat(), top.toFloat(), 0)
                        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                        assertTrue(auto.injectInputEvent(event, true))
                        event.recycle()
                    }
                    send(android.view.MotionEvent.ACTION_DOWN, x, y)
                    SystemClock.sleep(android.view.ViewConfiguration.getLongPressTimeout() + 250L)
                    send(android.view.MotionEvent.ACTION_MOVE, x + dx, y + dy)
                    send(android.view.MotionEvent.ACTION_UP, x + dx, y + dy)
                    SystemClock.sleep(300)
                }
                drag(false, 100, 100)
                assertEquals(148, settings.read().y)
                drag(true, 80, 0)
                assertEquals(600, settings.read().width)
                assertEquals(originalWindow, waitFor("island_expand").windowId)
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_SKIPPING_TO_NEXT, 0, 0f).build())
                SystemClock.sleep(500)
                assertNotNull("External skip removed compact island", node("island_expand"))
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_BUFFERING, 0, 0f).build())
                SystemClock.sleep(300)
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 86000, 1f).build())
                SystemClock.sleep(350)
                assertEquals(originalWindow, waitFor("island_expand").windowId)
                session.isActive = false
                SystemClock.sleep(400)
                assertEquals(originalWindow, waitFor("island_expand").windowId)
                session.isActive = true
                SystemClock.sleep(400)
                val resumed = waitFor("island_expand")
                assertEquals(originalWindow, resumed.windowId)
                assertTrue(resumed.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                waitFor("island_collapse")
                capture("expanded")
                val button = waitFor("island_capsule")
                    .findAccessibilityNodeInfosByText(context.getString(R.string.next_track)).first()
                assertTrue(button.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertEquals("next", events.poll(3, TimeUnit.SECONDS))
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_SKIPPING_TO_NEXT, 0, 0f).build())
                SystemClock.sleep(450)
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
                SystemClock.sleep(2200)
                assertExpanded()
                val again = waitFor("island_capsule")
                    .findAccessibilityNodeInfosByText(context.getString(R.string.next_track)).first()
                assertTrue(again.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                assertEquals("next", events.poll(3, TimeUnit.SECONDS))
                SystemClock.sleep(3000)
                assertExpanded()
                fun press(label: Int, expected: String) {
                    val control = waitFor("island_capsule")
                        .findAccessibilityNodeInfosByText(context.getString(label)).first()
                    assertTrue(control.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    assertEquals(expected, events.poll(3, TimeUnit.SECONDS))
                }
                press(R.string.pause, "pause")
                SystemClock.sleep(2600)
                assertExpanded()
                press(R.string.play, "play")
                SystemClock.sleep(3000)
                assertExpanded()
                SystemClock.sleep(2300)
                waitFor("island_expand")
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PAUSED, 90000, 0f).build())
                SystemClock.sleep(5600)
                assertNull(node("island_capsule"))
                session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Test song").build())
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
                assertTrue(waitFor("island_expand").contentDescription.toString().contains("Test song"))
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_STOPPED, 0, 0f).build())
                SystemClock.sleep(TRACK_CHANGE_GRACE_MS + 700)
                assertNull(node("island_capsule"))
                session.setPlaybackState(PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
                waitFor("island_expand")
                auto.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                waitFor("page_container")
                assertNull(node("island_capsule"))
            }
        } finally {
            session.release()
            settings.save(oldStyle)
            settings.enabled = original
            apps.follow = follow
            context.getSharedPreferences("launcher_preferences", Context.MODE_PRIVATE).edit()
                .putString("selected_music_package", source).apply()
            serviceInfo.flags = flags
            auto.serviceInfo = serviceInfo
        }
    }
}
