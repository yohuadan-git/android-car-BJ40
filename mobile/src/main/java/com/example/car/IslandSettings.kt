package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView

internal class IslandSettings(context: Context) {
    // Android grants are always checked on this device.
    private val prefs = context.launcherPreferences("music_island")
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()
    private fun storedRule(): IslandRule? {
        if (!prefs.contains("mode") && !prefs.contains("packages")) return IslandRule()
        val name = prefs.getString("mode", null)
        val mode = IslandMode.entries.firstOrNull { it.name == name } ?: return null
        val packages: Set<*> = prefs.getStringSet("packages", null) ?: return null
        if (packages.any { it !is String || it.isBlank() }) return null
        return IslandRule(mode, packages.filterIsInstance<String>().toSet())
    }

    val invalidRule get() = storedRule() == null
    var rule: IslandRule
        get() = storedRule() ?: IslandRule(IslandMode.ONLY)
        set(value) {
            prefs.edit().putString("mode", value.mode.name).putStringSet("packages", value.packages).apply()
        }

    fun savePlacement(style: IslandStyle) {
        prefs.edit().putInt("x", style.x).putInt("offset", style.y).putInt("width", style.width).apply()
    }

    fun read(): IslandStyle {
        val skin = IslandSkin.entries.firstOrNull { it.name == prefs.getString("skin", null) }
        return IslandStyle(
            skin = skin ?: IslandSkin.TRAIL,
            scroll = prefs.getBoolean("scroll", true),
            automatic = prefs.getBoolean("automatic", false),
            daySkin = IslandSkin.entries.firstOrNull { it.name == prefs.getString("daySkin", null) }
                ?: IslandSkin.TRAIL,
            nightSkin = IslandSkin.entries.firstOrNull { it.name == prefs.getString("nightSkin", null) }
                ?: IslandSkin.NIGHT,
            width = prefs.getInt("width", 520).coerceIn(320, 1000),
            height = prefs.getInt("height", 64).coerceIn(52, 100),
            font = prefs.getInt("font", 26).coerceIn(18, 38),
            opacity = prefs.getInt("opacity", 90).coerceIn(0, 100),
            radius = prefs.getInt("radius", 32).coerceIn(0, 50),
            x = prefs.getInt("x", -1),
            y = prefs.getInt("offset", 48),
            locked = prefs.getBoolean("locked", false),
            snap = prefs.getBoolean("snap", true),
            passthrough = prefs.getBoolean("passthrough", false),
            wave = prefs.getBoolean("wave", true),
            art = prefs.getBoolean("art", true),
            delay = prefs.getInt("delay", 5).coerceIn(3, 15)
        )
    }

    fun save(style: IslandStyle) {
        prefs.edit().putString("skin", style.skin.name)
            .putBoolean("scroll", style.scroll).putBoolean("automatic", style.automatic)
            .putString("daySkin", style.daySkin.name).putString("nightSkin", style.nightSkin.name)
            .putInt("width", style.width).putInt("height", style.height)
            .putInt("font", style.font).putInt("opacity", style.opacity)
            .putInt("radius", style.radius).putInt("x", style.x).putInt("offset", style.y)
            .putBoolean("locked", style.locked).putBoolean("snap", style.snap)
            .putBoolean("passthrough", style.passthrough).putBoolean("wave", style.wave)
            .putBoolean("art", style.art).putInt("delay", style.delay).apply()
    }
}

internal class IslandSettingsView(
    context: Context, private val accent: Int,
    private val listenerGranted: () -> Boolean, listener: () -> Unit, overlay: () -> Unit,
    private val reset: () -> Unit
) : ScrollView(context) {
    private val settings = IslandSettings(context)
    private val lighting = DesktopProfile.load(context).lighting
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private val toggle = Switch(context).apply {
        id = R.id.island_enable
        setText(R.string.island_enable)
        textSize = 23f
        setTextColor(Color.WHITE)
    }

    private fun action(click: () -> Unit) = Button(context).apply {
        setTextColor(accent)
        textSize = 18f
        isAllCaps = false
        background = GradientDrawable().apply {
            cornerRadius = dp(15).toFloat()
            setColor(0xff233448.toInt())
        }
        setOnClickListener { click() }
    }

    private val notification = action(listener)
    private val floating = action(overlay)
    private val usage = action { context.openUsageAccess() }

    private val tabs = LinearLayout(context)
    private val pages = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var editing = false
    private var currentTab = 0

    // refresh() can render the preview immediately for an already enabled island.
    private val demo by lazy {
        runCatching {
            android.graphics.BitmapFactory.decodeResource(resources, R.drawable.cover_lake_0,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = 4 })
        }.getOrNull()
    }

    init {
        id = R.id.island_settings
        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
        }
        addView(body)
        body.addView(toggle, -1, dp(62))
        body.addView(tabs, -1, dp(54))
        body.addView(pages, -1, -2)
        val labels = listOf(R.string.island_access, R.string.island_skin, R.string.island_apps, R.string.center_more)
        labels.forEachIndexed { i, label ->
            tabs.addView(action { select(i) }.apply {
                setText(label)
                id = when (label) {
                    R.string.island_skin -> R.id.island_skin
                    R.string.center_more -> R.id.center_more
                    R.string.island_apps -> R.id.island_apps
                    else -> View.NO_ID
                }
            },
                LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(10) })
        }
        refresh()
    }

    private fun select(index: Int) {
        currentTab = index
        pages.removeAllViews()
        selectButton(tabs, index)
        when (index) {
            0 -> permissions(pages)
            1 -> skins(pages)
            2 -> applications(pages)
            else -> advanced(pages)
        }
        scrollTo(0, 0)
    }

    private fun message(body: LinearLayout, res: Int) {
        body.addView(TextView(context).apply {
            setText(res)
            textSize = 17f
            setTextColor(0xffc3d2dd.toInt())
            setPadding(0, dp(12), 0, dp(12))
        })
    }

    private fun permissions(body: LinearLayout) {
        if (toggle.isChecked || editing) {
            var style = settings.read()
            val card = preview(body, style)
            message(body, R.string.center_island_size)
            val sizes = LinearLayout(context)
            body.addView(sizes, -1, dp(58))
            resources.getStringArray(R.array.center_island_sizes).forEachIndexed { index, name ->
                sizes.addView(action {
                    style = IslandSize.entries[index].applyTo(style)
                    settings.save(style)
                    card.layoutParams = card.layoutParams.apply {
                        width = style.width
                        height = style.height
                    }
                    card.style(style.active(lighting))
                    selectButton(sizes, index)
                }.apply { text = name }, buttonParams())
            }
            selectButton(sizes, IslandSize.entries.indexOfFirst { it.applyTo(style) == style })
            message(body, R.string.island_details)
        } else {
            message(body, if (toggle.isEnabled) R.string.island_details else R.string.center_island_permission)
            body.addView(action {
                editing = true
                refresh()
            }.apply {
                id = R.id.island_customize
                setText(R.string.center_island_preview)
            }, -1, dp(56))
        }
        val permissions = LinearLayout(context)
        body.addView(permissions, LinearLayout.LayoutParams(-1, dp(64)).apply { topMargin = dp(10) })
        for (button in listOf(floating, notification)) {
            (button.parent as? android.view.ViewGroup)?.removeView(button)
            permissions.addView(button, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(14) })
        }
        message(body, R.string.island_safety)
        if (editing || toggle.isChecked) {
            body.addView(action(reset).apply { setText(R.string.center_reset_island) }, -1, dp(54))
        }
    }

    private fun preview(body: LinearLayout, style: IslandStyle): IslandCapsule {
        val sample = IslandCapsule(context).apply { id = R.id.island_preview }
        sample.lyric(context.getString(R.string.island_demo))
        sample.artwork(demo)
        sample.style(style.active(lighting))
        sample.bars.mode = if (style.wave) IslandBars.Mode.DECORATIVE else IslandBars.Mode.OFF
        body.addView(sample, LinearLayout.LayoutParams(style.width, style.height).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setMargins(0, dp(12), 0, dp(8))
        })
        return sample
    }

    private fun slider(body: LinearLayout, res: Int, range: IntRange, initial: Int, update: (Int) -> Unit): SeekBar {
        val row = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        body.addView(row, -1, dp(54))
        val value = TextView(context).apply {
            textSize = 17f
            setTextColor(Color.WHITE)
        }
        row.addView(value, dp(224), -2)
        val label = context.getString(res)
        fun name(n: Int) {
            val suffix = when (res) {
                R.string.island_delay -> context.getString(R.string.island_seconds, n)
                R.string.island_alpha -> context.getString(R.string.island_percent, n)
                else -> context.getString(R.string.island_pixels, n)
            }
            value.text = context.getString(R.string.island_level, label, suffix)
        }
        val slider = SeekBar(context).apply {
            if (res == R.string.island_width) id = R.id.island_width
            contentDescription = label
            max = range.last - range.first
            progress = (initial - range.first).coerceIn(0, max)
            name(progress + range.first)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, user: Boolean) {
                    name(progress + range.first)
                    if (user) update(progress + range.first)
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        row.addView(slider, LinearLayout.LayoutParams(0, -1, 1f))
        return slider
    }

    private fun advanced(body: LinearLayout) {
        val controls = LinearLayout(context)
        val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        body.addView(controls, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(10) })
        body.addView(details, -1, -2)
        fun show(touch: Boolean) {
            selectButton(controls, if (touch) 1 else 0)
            details.removeAllViews()
            if (touch) interactions(details) else appearance(details)
            scrollTo(0, 0)
        }
        controls.addView(action { show(false) }.apply {
            id = R.id.island_look
            setText(R.string.island_look)
        }, buttonParams())
        controls.addView(action { show(true) }.apply {
            id = R.id.island_touch
            setText(R.string.island_touch)
        }, buttonParams())
        show(false)
    }

    private fun appearance(body: LinearLayout) {
        var style = settings.read()
        val card = preview(body, style)
        val area = context.islandArea()
        lateinit var left: SeekBar
        lateinit var top: SeekBar
        fun change(new: IslandStyle) {
            if (CarPlatform.universal && (style.width != new.width || style.height != new.height)) {
                val bounds = new.bounds(area.width, area.height, false)
                left.max = area.width - bounds.width
                top.max = area.height - bounds.height
                left.progress = bounds.left
                top.progress = bounds.top
            }
            style = new
            settings.save(style)
            val size = card.layoutParams
            if (size.width != style.width || size.height != style.height) {
                size.width = style.width
                size.height = style.height
                card.layoutParams = size
            }
            card.style(style.active(lighting))
        }
        slider(body, R.string.island_width, 320..1000, style.width) { change(style.copy(width = it)) }
        slider(body, R.string.island_height, 52..100, style.height) { change(style.copy(height = it)) }
        slider(body, R.string.island_font, 18..38, style.font) { change(style.copy(font = it)) }
        slider(body, R.string.island_alpha, 0..100, style.opacity) { change(style.copy(opacity = it)) }
        slider(body, R.string.island_radius, 0..50, style.radius) { change(style.copy(radius = it)) }
        val pos = style.bounds(area.width, area.height, false)
        val right = if (CarPlatform.universal) area.width - pos.width else area.width
        val bottom = if (CarPlatform.universal) area.height - pos.height else area.height
        left = slider(body, R.string.island_left, 0..right, pos.left) { change(style.copy(x = it)) }
        top = slider(body, R.string.island_offset, 0..bottom, pos.top) { change(style.copy(y = it)) }
        body.addView(action {
            settings.save(style.copy(width = 520, height = 64, x = -1, y = 48))
            body.removeAllViews()
            appearance(body)
            scrollTo(0, 0)
        }.apply { id = R.id.island_reset; setText(R.string.island_reset) }, -1, dp(54))
    }

    private fun skins(body: LinearLayout) {
        var style = settings.read()
        val card = preview(body, style)
        val modes = LinearLayout(context)
        body.addView(modes, -1, dp(52))
        var slot = if (style.automatic) {
            if (lighting.isNight(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))) 2 else 1
        } else 0
        fun selectedSkin() = when (slot) {
            1 -> style.daySkin
            2 -> style.nightSkin
            else -> style.skin
        }
        val tiles = mutableListOf<LinearLayout>()
        fun highlight() {
            selectButton(modes, slot)
            card.style(style.copy(skin = selectedSkin()))
            tiles.forEachIndexed { index, tile ->
                tile.isSelected = IslandSkin.entries[index] == selectedSkin()
                (tile.background as GradientDrawable).setStroke(dp(2), if (tile.isSelected) accent else Color.TRANSPARENT)
            }
        }
        listOf(R.string.island_fixed, R.string.island_day, R.string.island_night).forEachIndexed { i, label ->
            modes.addView(action {
                slot = i
                style = style.copy(automatic = i != 0)
                settings.save(style)
                highlight()
            }.apply { setText(label) }, buttonParams())
        }
        IslandSkin.entries.chunked(4).forEach { group ->
            val row = LinearLayout(context)
            body.addView(row, -1, dp(116))
            for (skin in group) {
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        setColor(0xff24374b.toInt())
                        cornerRadius = dp(16).toFloat()
                    }
                    setOnClickListener {
                        style = when (slot) {
                            1 -> style.copy(daySkin = skin)
                            2 -> style.copy(nightSkin = skin)
                            else -> style.copy(skin = skin)
                        }
                        settings.save(style)
                        highlight()
                    }
                }
                val mini = IslandCapsule(context).apply {
                    style(IslandStyle(skin = skin, height = 52, font = 17, scroll = false))
                    artwork(demo)
                    lyric(context.getString(R.string.island_demo))
                }
                tile.addView(mini, LinearLayout.LayoutParams(-1, 52).apply { setMargins(12, 0, 12, 0) })
                tile.addView(TextView(context).apply {
                    setText(skin.label)
                    gravity = Gravity.CENTER
                    textSize = 17f
                    setTextColor(Color.WHITE)
                }, -1, dp(36))
                row.addView(tile, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(0, dp(4), dp(10), dp(4)) })
                tiles.add(tile)
            }
        }
        highlight()
        message(body, R.string.island_hint2)
    }

    private fun interactions(body: LinearLayout) {
        var s = settings.read()
        fun setting(res: Int, current: Boolean, change: (Boolean) -> IslandStyle) {
            body.addView(Switch(context).apply {
                setText(res)
                textSize = 18f
                setTextColor(Color.WHITE)
                isChecked = current
                setOnCheckedChangeListener { _, checked ->
                    s = change(checked)
                    settings.save(s)
                }
            }, -1, dp(52))
        }
        setting(R.string.island_scroll, s.scroll) { s.copy(scroll = it) }
        setting(R.string.island_lock, s.locked) { s.copy(locked = it) }
        setting(R.string.island_snap, s.snap) { s.copy(snap = it) }
        setting(R.string.island_pass, s.passthrough) { s.copy(passthrough = it) }
        setting(R.string.island_cover, s.art) { s.copy(art = it) }
        setting(R.string.island_bars, s.wave) { s.copy(wave = it) }
        slider(body, R.string.island_delay, 3..15, s.delay) {
            s = s.copy(delay = it)
            settings.save(s)
        }
        message(body, R.string.island_drag_tip)
        message(body, R.string.island_audio_tip)
    }

    private fun buttonParams() = LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(10) }

    private fun selectButton(row: LinearLayout, index: Int) {
        for (i in 0 until row.childCount) {
            val button = row.getChildAt(i) as Button
            button.isSelected = i == index
            button.setTextColor(if (i == index) Color.BLACK else Color.WHITE)
            (button.background as GradientDrawable).setColor(if (i == index) accent else 0xff233448.toInt())
        }
    }

    private fun applications(body: LinearLayout) {
        var rule = settings.rule
        val modes = LinearLayout(context)
        body.addView(modes, -1, dp(54))
        val count = TextView(context).apply {
            textSize = 18f
            setTextColor(Color.WHITE)
        }
        fun update() {
            selectButton(modes, rule.mode.ordinal)
            usage.visibility = if (rule.mode == IslandMode.ALL) GONE else VISIBLE
            count.text = if (settings.invalidRule) context.getString(R.string.island_rule_invalid)
            else context.getString(R.string.island_count, rule.packages.size)
        }
        IslandMode.entries.forEach { mode ->
            modes.addView(action {
                rule = rule.copy(mode = mode)
                settings.rule = rule
                update()
            }.apply { setText(mode.label) }, buttonParams())
        }
        message(body, R.string.island_rule_hint)
        (usage.parent as? android.view.ViewGroup)?.removeView(usage)
        body.addView(usage, -1, dp(54))
        val heading = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        body.addView(heading, -1, dp(58))
        heading.addView(count, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(action {
            settings.rule = rule.copy(packages = emptySet())
            body.removeAllViews()
            applications(body)
        }.apply { setText(R.string.island_clear) }, dp(180), dp(48))
        update()
        val user = android.os.Process.myUserHandle()
        val launcher = context.getSystemService(android.content.pm.LauncherApps::class.java)
        val saved = rule.packages
        Thread {
            val apps = runCatching {
                launcher.getActivityList(null, user).associate { it.componentName.packageName to it.label.toString() }
            }.getOrDefault(emptyMap())
            val names = (apps.keys + saved).filterNot { it == context.packageName }
                .sortedWith(compareBy({ it !in saved }, { apps[it] ?: it }))
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (!heading.isAttachedToWindow) return@post
                names.chunked(2).forEach { pair ->
                    val row = LinearLayout(context)
                    body.addView(row, -1, dp(60))
                    pair.forEach { pkg ->
                        row.addView(Switch(context).apply {
                            text = apps[pkg] ?: pkg
                            setSingleLine()
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            textSize = 18f
                            setTextColor(Color.WHITE)
                            isChecked = pkg in rule.packages
                            setOnCheckedChangeListener { _, checked ->
                                rule = rule.copy(packages = if (checked) rule.packages + pkg else rule.packages - pkg)
                                settings.rule = rule
                                update()
                            }
                        }, buttonParams().apply { marginEnd = dp(32) })
                    }
                    if (pair.size == 1) row.addView(View(context), buttonParams())
                }
            }
        }.start()
    }

    fun refresh() {
        val allowed = context.overlayGrant() == true
        val listening = runCatching { listenerGranted() }.getOrDefault(false)
        fun title(res: Int, granted: Boolean) = context.getString(
            if (granted) R.string.island_authorized else R.string.island_grant, context.getString(res)
        )
        usage.text = title(R.string.island_usage, context.canReadUsage())
        notification.text = title(R.string.island_listener, listening)
        floating.text = title(R.string.island_overlay, allowed)
        toggle.setOnCheckedChangeListener(null)
        toggle.isEnabled = allowed && listening
        toggle.isChecked = toggle.isEnabled && settings.enabled
        toggle.setOnCheckedChangeListener { _, checked ->
            settings.enabled = checked
            editing = false
            currentTab = 0
            refresh()
        }
        tabs.visibility = if (editing || toggle.isChecked) VISIBLE else GONE
        if (tabs.visibility == GONE) currentTab = 0
        select(currentTab)
    }
}
