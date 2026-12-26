package com.yohuadan.bj40launcher

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.widget.ImageView
import android.view.MotionEvent
import android.view.View.MeasureSpec
import kotlin.math.roundToInt
import org.hamcrest.Matchers.not
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.swipeLeft
import androidx.test.espresso.action.ViewActions.swipeRight
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.matcher.ViewMatchers.isClickable
import androidx.test.espresso.matcher.ViewMatchers.isSelected
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.After
import org.junit.Before
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LauncherUiTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val modes = LayoutModeStore(context)
    private val themes = MusicThemeStore(context)
    private val originalProfile = DesktopProfile.load(context)
    private val originalMode = modes.load()
    private val originalTheme = themes.theme
    private val originalAutoHide = themes.autoHide
    private val originalMotion = themes.motion

    @Before
    fun startClassic() {
        modes.save(LayoutMode.CLASSIC)
        themes.motion = false
        themes.autoHide = true
    }

    @After
    fun restorePreferences() {
        originalProfile.save(context)
        modes.save(originalMode)
        themes.theme = originalTheme
        themes.motion = originalMotion
        themes.autoHide = originalAutoHide
    }

    @Test
    fun navigationCardBody_invokesAmapShortcut() {
        val shortcuts = RecordingShortcuts()
        SystemShortcutProvider.factory = { shortcuts }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withId(R.id.navigation_card))
                    .check(matches(isDisplayed()))
                    .check(matches(isClickable()))
                    .perform(click())
                assertEquals(1, shortcuts.amapInvocations)
            }
        } finally {
            SystemShortcutProvider.reset()
        }
    }

    @Test
    fun amapLaunchFailure_reportsAmapFeedback() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                var reportedLabel: Int? = null
                val manager = SystemShortcutManager(
                    activity = activity,
                    intentStarter = { error("Amap is unavailable") },
                    failureReporter = { reportedLabel = it }
                )

                manager.openAmap()

                assertEquals(R.string.amap, reportedLabel)
            }
        }
    }

    @Test
    fun musicPage_canSwipeBackToClassicPage() {
        LayoutModeStore(InstrumentationRegistry.getInstrumentation().targetContext)
            .save(LayoutMode.CLASSIC)
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.page_container)).perform(swipeLeft())
            onView(withId(R.id.music_themes)).check(matches(isDisplayed()))

            onView(withId(R.id.page_container)).perform(swipeRight())
            onView(withText(R.string.vehicle_name)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun themes_changeInPlace_andRestoreAfterRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.page_container)).perform(swipeLeft())
            for (theme in MusicTheme.visible) {
                onView(withId(R.id.music_themes)).perform(click())
                onView(withText(theme.label)).perform(click())
                onView(withId(R.id.music_page)).check(matches(withContentDescription(theme.label)))
                assertEquals(theme, themes.theme)
            }
            onView(withId(R.id.music_themes)).perform(click())
            onView(withId(R.id.music_motion)).perform(click())
            onView(withId(R.id.music_auto_hide)).perform(click())
            pressBack()
            scenario.recreate()
            onView(withId(R.id.music_page)).check(matches(withContentDescription(R.string.theme_night)))
            assertEquals(true, MusicThemeStore(context).motion)
            assertEquals(false, MusicThemeStore(context).autoHide)
            pressBack()
            onView(withId(R.id.navigation_card)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun playingHidesControls_wakeTapIsConsumed_skipStaysHiddenAndPauseReveals() {
        themes.theme = MusicTheme.NIGHT
        themes.motion = true
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var toggles = 0
            lateinit var page: MusicPage
            fun bind(track: String, playing: Boolean) {
                page.bind("source", track, "artist", null, LyricsContent("line"), playing, true)
            }
            scenario.onActivity { activity ->
                // Isolate the player from real notification/session callbacks.
                page = MusicPage(activity, { it.run() }, {}, {}, {}, {}, { toggles++ }, { null }, {}, {})
                activity.setContentView(page)
                page.setActive(true)
                bind("first", true)
            }
            val controls = onView(withId(R.id.music_themes))
            controls.check(matches(isDisplayed()))
            SystemClock.sleep(3000)
            scenario.onActivity { bind("first", true) }
            SystemClock.sleep(2600)
            controls.check(matches(not(isDisplayed())))
            scenario.onActivity {
                val now = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(now, now, action, page.width / 2f, page.height * 0.9f, 0)
                    page.dispatchTouchEvent(event)
                    event.recycle()
                }
            }
            controls.check(matches(isDisplayed()))
            assertEquals(0, toggles)
            SystemClock.sleep(5600)
            controls.check(matches(not(isDisplayed())))
            scenario.onActivity { bind("second", true) }
            controls.check(matches(not(isDisplayed())))
            scenario.onActivity { bind("second", false) }
            SystemClock.sleep(350)
            scenario.onActivity { bind("third", true) }
            controls.check(matches(not(isDisplayed())))
            scenario.onActivity { bind("third", false) }
            SystemClock.sleep(5600)
            controls.check(matches(isDisplayed()))
        }
    }

    @Test
    fun customizeAndRestoreLayoutWithVehicle() {
        DesktopProfile().save(context)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.desktop_car)).perform(click())
            assertEquals(true, DesktopProfile.load(context).rear)
            onView(withId(R.id.personalization)).perform(click())
            onView(withId(R.id.center_general)).perform(click())
            onView(withId(R.id.desktop_owner)).perform(replaceText("Alex"))
            closeSoftKeyboard()
            assertEquals("Alex", DesktopProfile.load(context).owner)
            onView(withId(R.id.desktop_settings)).perform(click())
            onView(withId(R.id.personalization_appearance)).perform(click())
            onView(withText(R.string.built_in_wallpapers)).check(matches(isDisplayed()))
            onView(withId(R.id.center_back)).perform(click())
            onView(withText(R.string.order_music)).perform(click())
            onView(withId(R.id.center_general)).perform(click())
            onView(withId(R.id.desktop_owner)).check(matches(withText("Alex")))
            onView(withText(R.string.light_night)).perform(click())
            pressBack()
            scenario.recreate()
            val profile = DesktopProfile.load(context)
            assertEquals(PanelOrder.MUSIC_LEFT, profile.order)
            assertEquals("Alex", profile.owner)
            assertEquals(Lighting.NIGHT, profile.lighting)
            onView(withId(R.id.personalization)).perform(click())
            onView(withId(R.id.center_more)).perform(scrollTo(), click())
            onView(withText(R.string.desktop_restore_layout)).perform(scrollTo(), click())
            pressBack()
            assertEquals(PanelOrder.CLASSIC, DesktopProfile.load(context).order)
            onView(withId(R.id.navigation_card)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun artExitsAndNightSceneOpensMusic() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.desktop_scenes)).perform(click())
            onView(withText(R.string.art_dusk)).perform(click())
            onView(withId(R.id.desktop_art)).check(matches(isDisplayed())).perform(click())
            onView(withId(R.id.desktop_scenes)).perform(click())
            onView(withText(R.string.scene_night)).perform(click())
            onView(withId(R.id.music_page)).check(matches(withContentDescription(R.string.theme_night)))
            pressBack()
            onView(withId(R.id.navigation_card)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun backupRoundTripAndInvalidInput() {
        val before = DesktopBackup.capture(context)
        val sample = before.copy(
            profile = DesktopProfile(owner = "A", order = PanelOrder.MUSIC_LEFT),
            theme = MusicTheme.GALLERY, motion = false, autoHide = false,
            favorites = listOf("org.example/org.example.Main"), musicPackage = "org.example"
        )
        val json = sample.encode()
        assertEquals(sample, DesktopBackup.decode(json))
        assertEquals(true, runCatching { DesktopBackup.decode(json.replace("GALLERY", "BROKEN")) }.isFailure)
        assertEquals(true, runCatching { DesktopBackup.decode("{}") }.isFailure)
        assertEquals(before, DesktopBackup.capture(context))
        try {
            DesktopBackup.decode(json).restore(context)
            assertEquals(sample, DesktopBackup.capture(context))
            val store = FavoritesStore(context)
            store.loadAndReconcile(setOf("com.android.settings/.Settings"), 6)
            assertEquals(emptyList<String>(), store.current())
            assertEquals(sample.favorites, DesktopBackup.capture(context).favorites)
            assertEquals(sample.favorites, store.loadAndReconcile(sample.favorites.toSet(), 6))
        } finally {
            before.restore(context)
        }
    }

    @Test
    fun musicBadgeKeepsOriginalColorAcrossThemesAndClearsOldIcon() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var selections = 0
            scenario.onActivity { activity ->
                val page = MusicPage(activity, { it.run() }, { selections++ }, {}, {}, {}, {}, { null }, {}, {})
                activity.setContentView(page)
                fun icon() = page.findViewById<ImageView>(R.id.music_source_icon)
                fun bind(name: String, appIcon: ColorDrawable?, playing: Boolean) {
                    page.bind(name, "track", "artist", null, LyricsContent(""), playing, playing,
                        sourceIcon = appIcon)
                }
                val first = ColorDrawable(Color.RED)
                bind("NetEase Music", first, false)
                assertEquals(Color.RED, (icon().drawable as ColorDrawable).color)
                assertEquals(null, icon().colorFilter)
                assertEquals(false, first === icon().drawable)
                page.selectTheme(MusicTheme.NIGHT)
                assertEquals(Color.RED, (icon().drawable as ColorDrawable).color)
                assertEquals(null, icon().colorFilter)
                bind("Player".repeat(20), ColorDrawable(Color.BLUE), true)
                assertEquals(Color.BLUE, (icon().drawable as ColorDrawable).color)
            }
            onView(withId(R.id.music_source_icon)).check(matches(isDisplayed()))
            onView(withId(R.id.music_source)).perform(click())
            assertEquals(1, selections)
            scenario.onActivity { activity ->
                val page = activity.findViewById<MusicPage>(R.id.music_page)
                page.bind("other", "title", "artist", null, LyricsContent(""), false, false)
                val icon = page.findViewById<ImageView>(R.id.music_source_icon)
                // The universal music stage fits both axes. BJ40 keeps the fixed badge.
                val size = if (CarPlatform.universal)
                    (40 * minOf(page.width / 1740f, page.height / 720f)).roundToInt() else 40
                assertEquals(size, icon.width)
                assertEquals(size, icon.height)
                assertEquals(true, icon.drawable != null && icon.drawable !is ColorDrawable)
                fun layout(width: Int, height: Int) {
                    page.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
                    page.layout(0, 0, width, height)
                }
                layout(1740, 720)
                assertEquals(40, icon.width)
                assertEquals(40, icon.height)
                layout(870, 360)
                assertEquals(if (CarPlatform.universal) 20 else 40, icon.width)
                assertEquals(icon.width, icon.height)
            }
        }
    }

    @Test
    fun garageAndStatusAreReachableAndSettingsPersist() {
        DesktopProfile().save(context)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.status_clock)).perform(click())
            onView(withText(R.string.status_memory)).check(matches(isDisplayed()))
            pressBack()
            onView(withId(R.id.garage_open)).perform(click())
            onView(withText(context.getString(R.string.choose_setting, context.getString(R.string.garage_paint),
                context.resources.getStringArray(R.array.garage_colors)[0]))).perform(click())
            onView(withText(R.string.desktop_save)).perform(scrollTo(), click())
            scenario.recreate()
            assertEquals(1, DesktopProfile.load(context).options[Option.COLOR])
        }
    }

    @Test
    fun musicSettingsAndLowMemoryRecovery() {
        DesktopProfile().save(context)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.page_container)).perform(swipeLeft())
            onView(withId(R.id.music_themes)).perform(click())
            onView(withId(R.id.music_tuning)).perform(click())
            onView(withText(context.getString(R.string.choose_setting, context.getString(R.string.text_size),
                context.resources.getStringArray(R.array.text_sizes)[0]))).perform(click())
            onView(withText(R.string.desktop_save)).perform(scrollTo(), click())
            assertEquals(1, DesktopProfile.load(context).options[Option.SIZE])
            onView(withId(R.id.page_container)).perform(swipeRight())
            scenario.onActivity { it.onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) }
            onView(withId(R.id.page_container)).perform(swipeLeft())
            onView(withId(R.id.music_source)).perform(click())
            onView(withId(R.id.music_follow)).check(matches(isDisplayed()))
            pressBack()
            onView(withId(R.id.music_themes)).check(matches(isDisplayed()))
        }
    }

    @Test
    fun oldGalleryPreferenceOpensVisibleThemeAndControlsAreAtBottom() {
        DesktopProfile().save(context)
        themes.theme = MusicTheme.GALLERY
        modes.save(LayoutMode.MUSIC)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.music_page)).check(matches(withContentDescription(R.string.theme_wilderness)))
            onView(withContentDescription(R.string.music_queue)).check(doesNotExist())
            onView(withContentDescription(R.string.music_heart)).check(doesNotExist())
            scenario.onActivity { activity ->
                val page = activity.findViewById<android.view.View>(R.id.music_page)
                val origin = IntArray(2)
                page.getLocationInWindow(origin)
                for (id in listOf(R.id.music_source, R.id.music_themes)) {
                    val button = activity.findViewById<android.view.View>(id)
                    val xy = IntArray(2)
                    button.getLocationInWindow(xy)
                    assertEquals(true, xy[0] - origin[0] > page.width / 2)
                    assertEquals(true, xy[1] - origin[1] > page.height * 0.75f)
                    assertEquals(true, xy[1] - origin[1] + button.height <= page.height)
                }
            }
            onView(withId(R.id.music_themes)).perform(click())
            onView(withText(R.string.theme_gallery)).check(doesNotExist())
            onView(withText(R.string.theme_night)).perform(click())
            assertEquals(MusicTheme.NIGHT, themes.theme)
        }
    }

    @Test
    fun musicWavePreviewsKeepIndependentSelectionsAndSaveTogether() {
        DesktopProfile().save(context)
        modes.save(LayoutMode.MUSIC)
        fun card(key: Option, index: Int) = onView(withContentDescription(
            context.getString(R.string.choose_setting, context.getString(key.title),
                context.resources.getStringArray(key.choices)[index])
        ))
        fun openStyles() {
            onView(withId(R.id.music_themes)).perform(click())
            onView(withId(R.id.music_tuning)).perform(click())
            onView(withText(R.string.audio_track_styles)).perform(click())
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            openStyles()
            for (key in listOf(Option.PROGRESS_WAVE, Option.IMMERSIVE_WAVE)) {
                card(key, 0).check(matches(isSelected()))
                for (i in 0..3) card(key, i).check(matches(isDisplayed()))
            }
            card(Option.PROGRESS_WAVE, 1).perform(click())
            card(Option.IMMERSIVE_WAVE, 2).perform(click())
            onView(withText(R.string.music_general)).perform(click())
            onView(withText(R.string.audio_track_styles)).perform(click())
            card(Option.PROGRESS_WAVE, 1).check(matches(isSelected()))
            card(Option.IMMERSIVE_WAVE, 2).check(matches(isSelected()))
            assertEquals(1, DesktopProfile.load(context).options[Option.PROGRESS_WAVE])
            onView(withText(R.string.desktop_save)).perform(scrollTo(), click())
            scenario.recreate()
            openStyles()
            card(Option.PROGRESS_WAVE, 1).check(matches(isSelected()))
            card(Option.IMMERSIVE_WAVE, 2).check(matches(isSelected()))
            card(Option.IMMERSIVE_WAVE, 3).perform(click())
            pressBack()
            assertEquals(3, DesktopProfile.load(context).options[Option.IMMERSIVE_WAVE])
        }
    }

    @Test
    fun garageNameCanSwitchBetweenAutomaticAndCustom() {
        DesktopProfile().save(context)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            onView(withId(R.id.garage_open)).perform(click())
            onView(withId(R.id.garage_auto_name)).perform(click())
            onView(withId(R.id.garage_name)).perform(replaceText("BJ40 Test"))
            closeSoftKeyboard()
            onView(withText(R.string.desktop_save)).perform(scrollTo(), click())
            scenario.recreate()
            onView(withId(R.id.vehicle_title)).check(matches(withText("BJ40 Test")))
            onView(withId(R.id.garage_open)).perform(click())
            onView(withId(R.id.garage_auto_name)).perform(click())
            onView(withText(R.string.desktop_save)).perform(scrollTo(), click())
            onView(withId(R.id.vehicle_title)).check(matches(withText(R.string.vehicle_name)))
            assertEquals("BJ40 Test", DesktopProfile.load(context).options.customName)
        }
    }

    @Test
    fun islandSkinPickerAndPositionReset() {
        val settings = IslandSettings(context)
        val original = settings.read()
        val enabled = settings.enabled
        try {
            settings.enabled = false
            settings.save(IslandStyle(width = 480, x = 222, y = 160))
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withId(R.id.personalization)).perform(click())
                onView(withId(R.id.island_tab)).perform(click())
                onView(withId(R.id.island_customize)).perform(click())
                onView(withText(context.resources.getStringArray(R.array.center_island_sizes)[2])).perform(click())
                assertEquals(680, settings.read().width)
                onView(withText(context.resources.getStringArray(R.array.center_island_sizes)[1])).perform(click())
                assertEquals(520, settings.read().width)
                onView(withId(R.id.island_skin)).perform(click())
                for (skin in IslandSkin.entries) {
                    onView(withText(skin.label)).perform(scrollTo(), click())
                    assertEquals(skin, settings.read().skin)
                }
                onView(withId(R.id.center_more)).perform(scrollTo(), click())
                onView(withId(R.id.island_touch)).perform(scrollTo(), click())
                onView(withText(R.string.island_lock)).perform(click())
                assertEquals(true, settings.read().locked)
                onView(withId(R.id.island_look)).perform(click())
                onView(withId(R.id.island_reset)).perform(scrollTo(), click())
                assertEquals(IslandStyle(skin = IslandSkin.NIGHT, locked = true), settings.read())
                onView(withText(R.string.island_access)).perform(scrollTo(), click())
                onView(withId(R.id.island_enable)).check(matches(isDisplayed()))
            }
        } finally {
            settings.save(original)
            settings.enabled = enabled
        }
    }

    @Test
    fun islandScheduleScrollAndAppRulesPersist() {
        val settings = IslandSettings(context)
        val original = settings.read()
        val enabled = settings.enabled
        val rule = settings.rule
        try {
            settings.enabled = false
            settings.save(IslandStyle())
            settings.rule = IslandRule(packages = setOf("com.android.settings"))
            ActivityScenario.launch(MainActivity::class.java).use {
                onView(withId(R.id.personalization)).perform(click())
                onView(withId(R.id.island_tab)).perform(click())
                onView(withId(R.id.island_customize)).perform(click())
                onView(withId(R.id.island_skin)).perform(click())
                onView(withText(R.string.island_day)).perform(click())
                onView(withText(R.string.skin_ice)).perform(scrollTo(), click())
                onView(withText(R.string.island_night)).perform(scrollTo(), click())
                onView(withText(R.string.skin_gold)).perform(scrollTo(), click())
                settings.savePlacement(settings.read().active(Lighting.AUTO).copy(x = 310))
                assertEquals(IslandSkin.ICE, settings.read().skinAt(7))
                assertEquals(IslandSkin.GOLD, settings.read().skinAt(19))
                onView(withId(R.id.center_more)).perform(scrollTo(), click())
                onView(withId(R.id.island_touch)).perform(scrollTo(), click())
                onView(withText(R.string.island_scroll)).perform(click())
                assertEquals(false, settings.read().scroll)
                onView(withId(R.id.island_apps)).perform(click())
                onView(withText(R.string.island_only)).perform(click())
                assertEquals(IslandMode.ONLY, settings.rule.mode)
                onView(withText(R.string.island_clear)).perform(click())
                assertEquals(emptySet<String>(), settings.rule.packages)
                onView(withText(R.string.island_except)).perform(click())
                assertEquals(IslandMode.EXCEPT, settings.rule.mode)
                onView(withId(R.id.island_skin)).perform(click())
                onView(withText(R.string.island_fixed)).perform(click())
                assertEquals(false, settings.read().automatic)
                assertEquals(IslandSkin.TRAIL, settings.read().skin)
            }
        } finally {
            settings.save(original)
            settings.enabled = enabled
            settings.rule = rule
        }
    }

    @Test
    fun centerPresetsPermissionsAndResetCancellation() {
        DesktopProfile().save(context)
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(withId(R.id.personalization)).perform(click())
            onView(withId(R.id.center_music)).perform(click())
            fun pick(array: Int, index: Int) {
                onView(withText(context.resources.getStringArray(array)[index])).perform(scrollTo(), click())
            }
            pick(R.array.center_lyric_choices, 1)
            pick(R.array.center_effect_choices, 1)
            pick(R.array.hide_times, 4)
            val options = DesktopProfile.load(context).options
            assertEquals(true, LyricPreset.LARGE.matches(options))
            assertEquals(true, MusicEffects.LIGHT.matches(options, themes.motion))
            assertEquals(false, themes.autoHide)
            onView(withId(R.id.center_general)).perform(click())
            pick(R.array.center_performance_choices, 0)
            assertEquals(false, DesktopProfile.load(context).effectiveOptions.motion)
            onView(withId(R.id.center_permissions)).perform(scrollTo(), click())
            onView(withText(R.string.island_usage)).check(matches(isDisplayed()))
            pressBack()
            onView(withText(R.string.center_backup)).perform(scrollTo(), click())
            val before = DesktopBackup.capture(context)
            onView(withId(R.id.center_reset)).perform(scrollTo(), click())
            onView(withText(R.string.cancel)).perform(click())
            assertEquals(before, DesktopBackup.capture(context))
        }
    }

    @Test
    fun legacyBackupLeavesNewPreferencesAloneAndInvalidSizesFail() {
        val before = DesktopBackup.capture(context)
        val legacy = org.json.JSONObject(before.encode()).apply {
            put("version", 1)
            remove("island")
            remove("navigation")
            getJSONObject("profile").remove("performance")
        }
        val decoded = DesktopBackup.decode(legacy.toString())
        assertEquals(Performance.BALANCED, decoded.profile.performance)
        assertEquals(null, decoded.island)
        assertEquals(null, decoded.navigation)
        val invalid = org.json.JSONObject(before.encode())
        invalid.getJSONObject("island").put("width", -1)
        assertEquals(true, runCatching { DesktopBackup.decode(invalid.toString()) }.isFailure)
        assertEquals(before, DesktopBackup.capture(context))
    }

    @Test
    fun backupRestoresAppFiltersPerformanceAndNavigation() {
        val before = DesktopBackup.capture(context)
        val target = before.copy(
            profile = before.profile.copy(performance = Performance.FAST),
            island = IslandBackup(
                IslandStyle(automatic = true, daySkin = IslandSkin.ICE, width = 650, scroll = false),
                IslandRule(IslandMode.ONLY, setOf("com.autonavi.amapauto")), false
            ),
            navigation = false
        )
        try {
            DesktopBackup.decode(target.encode()).restore(context)
            assertEquals(target, DesktopBackup.capture(context))
            val legacy = org.json.JSONObject(before.encode()).apply {
                put("version", 1)
                remove("navigation")
                remove("island")
            }
            DesktopBackup.decode(legacy.toString()).restore(context)
            assertEquals(target.island, DesktopBackup.capture(context).island)
            assertEquals(false, DesktopBackup.capture(context).navigation)
        } finally {
            before.restore(context)
        }
    }

    private class RecordingShortcuts : SystemShortcutActions {
        var amapInvocations = 0

        override fun openAmap() {
            amapInvocations++
        }

        override fun openRadio() = Unit
        override fun openFactoryLauncher() = Unit
        override fun openCarSettings() = Unit
        override fun openStorageCleanup() = Unit
    }
}
