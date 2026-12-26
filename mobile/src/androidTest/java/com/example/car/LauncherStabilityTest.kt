package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executor

class LauncherStabilityTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext
    private val inlineExecutor = Executor { it.run() }
    private val component = ComponentName("sample.app", "sample.app.Player")

    @Test fun hidingPlayerKeepsSourceAndItsPinWhenEditingOtherFavorites() {
        val music = LaunchableApp(component, "Player") { null }
        val settings = LaunchableApp(ComponentName(ANDROID_SETTINGS_PACKAGE, "Settings"), "Settings") { null }
        val catalog = AppCatalog(listOf(music, settings), true)
        val hidden = setOf(component.packageName, ANDROID_SETTINGS_PACKAGE)
        assertEquals(listOf(settings), catalog.visible(hidden))
        assertSame(music, catalog.installed.first { it.component.packageName == component.packageName })
        val musicKey = component.flattenToString()
        val settingsKey = settings.component.flattenToString()
        val pinned = reconcileAppSnapshot(listOf(musicKey), catalog.components, 6)
        val edited = togglePinnedComponent(pinned, settingsKey, 6)
        assertEquals(listOf(musicKey, settingsKey), edited.components)
        val visible = catalog.visible(emptySet()).associateBy { it.component.flattenToString() }
        assertEquals(listOf(music, settings), edited.components.mapNotNull(visible::get))
        assertTrue(togglePinnedComponent(pinned, settingsKey, 1).limitReached)
    }

    @Test fun iconRequestsShareWorkAndLateResultsCannotRepopulateClearedCache() {
        val queue = ArrayDeque<Runnable>()
        val icons = LauncherIcons(Executor { queue.add(it) }, inlineExecutor)
        var reads = 0
        val item = LaunchableApp(component, "Player") { reads++; ColorDrawable(Color.RED) }
        val received = mutableListOf<String>()
        icons.request(item, "row") { received.add("obsolete") }
        icons.request(item, "row") { received.add("tile") }
        icons.request(item, "badge") { received.add("badge") }
        assertEquals(0, reads)
        assertEquals(1, queue.size)
        queue.removeFirst().run()
        assertEquals(listOf("tile", "badge"), received)
        icons.request(item, "new") { assertSame(icons[item], it) }
        assertEquals(1, reads)
        val replacement = LaunchableApp(component, "Player") { ColorDrawable(Color.BLUE) }
        icons.request(replacement, "row") { fail("Stale result after trim") }
        icons.clear()
        queue.removeFirst().run()
        assertNull(icons[replacement])
        assertNull(icons[item])
    }

    @Test fun brokenIconIsCachedAndLeastRecentlyUsedIconsAreEvicted() {
        val icons = LauncherIcons(inlineExecutor, inlineExecutor)
        var failures = 0
        val broken = LaunchableApp(component, "Broken") { failures++; error("Missing resource") }
        repeat(2) { icons.request(broken, it) { result -> assertNull(result) } }
        assertEquals(1, failures)
        val items = List(33) { LaunchableApp(component, "App $it") { ColorDrawable(Color.BLUE) } }
        items.forEach { icons.request(it, "row") { result -> assertNotNull(result) } }
        assertNull(icons[items.first()])
        assertNotNull(icons[items.last()])
    }

    @Test fun wrongPreferenceTypesFallBackWithoutClearingOtherKeys() {
        val file = "test-mixed-types"
        val isolated = object : ContextWrapper(app) {
            override fun getSharedPreferences(name: String, mode: Int) = app.getSharedPreferences(file, mode)
        }
        try {
            val values = app.getSharedPreferences(file, Context.MODE_PRIVATE)
            values.edit().putInt("profile", 4).putInt("layout_mode", 20)
                .putString("enabled", "invalid").putString("width", "invalid")
                .putBoolean("packages", true).putBoolean("follow_music", true).apply()
            assertEquals(DesktopProfile.defaults(), DesktopProfile.load(isolated))
            assertEquals(LayoutMode.CLASSIC, LayoutModeStore(isolated).load())
            val island = IslandSettings(isolated)
            assertFalse(island.enabled)
            assertEquals(520, island.read().width)
            assertTrue(island.rule.packages.isEmpty())
            assertTrue(MusicAppStore(isolated).follow)
            assertEquals(4, values.getInt("profile", 0))
            assertEquals("invalid", values.getString("width", null))
        } finally {
            app.deleteSharedPreferences(file)
        }
    }
}
