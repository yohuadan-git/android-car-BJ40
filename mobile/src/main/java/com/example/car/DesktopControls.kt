package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

internal class DesktopControls(context: Context, private val accent: Int) : ScrollView(context) {
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    init {
        addView(list)
        isFillViewport = true
    }

    private fun row(title: Int? = null) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        list.addView(this, -1, dp(74))
        if (title != null) addView(TextView(context).apply {
            setText(title)
            textSize = 19f
            setTextColor(0xffbbcad6.toInt())
        }, dp(154), -2)
    }

    private fun LinearLayout.item(v: View) {
        addView(v, LinearLayout.LayoutParams(0, dp(58), 1f).apply { marginEnd = dp(12) })
    }

    private fun button(label: Int, action: () -> Unit) = Button(context).apply {
        setText(label)
        textSize = 18f
        isAllCaps = false
        setOnClickListener { action() }
        style(this, false)
    }

    private fun style(view: Button, selected: Boolean) {
        view.isSelected = selected
        view.setTextColor(if (selected) Color.BLACK else Color.WHITE)
        view.background = GradientDrawable().apply {
            cornerRadius = dp(15).toFloat()
            setColor(if (selected) accent else 0xff243546.toInt())
        }
    }

    private fun input(label: Int, value: String, limit: Int) = EditText(context).apply {
        setHint(label)
        setSingleLine()
        filters = arrayOf(InputFilter.LengthFilter(limit))
        setText(value)
        setTextColor(Color.WHITE)
        setHintTextColor(0xffaab9c7.toInt())
        textSize = 19f
    }

    private fun waveCards(
        key: Option, current: Int, samples: WaveEnvelope, tone: Int, select: (Int) -> Unit
    ) {
        list.addView(TextView(context).apply {
            setText(key.title)
            textSize = 20f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
        }, -1, dp(48))
        val cards = LinearLayout(context)
        list.addView(cards, -1, dp(136))
        fun highlight(index: Int) {
            for (i in 0 until cards.childCount) {
                val card = cards.getChildAt(i)
                card.isSelected = i == index
                card.background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (card.isSelected) 0xff263849.toInt() else 0xff182634.toInt())
                    setStroke(dp(if (card.isSelected) 2 else 1), if (card.isSelected) tone else 0xff354657.toInt())
                }
            }
        }
        resources.getStringArray(key.choices).forEachIndexed { index, name ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(6))
                contentDescription = context.getString(R.string.choose_setting, context.getString(key.title), name)
                isFocusable = true
                setOnClickListener {
                    select(index)
                    highlight(index)
                }
            }
            val example = when {
                key == Option.PROGRESS_WAVE -> ProgressPreview(context, samples, tone, index)
                index == 3 -> TextView(context).apply {
                    setText(R.string.wave_hidden)
                    textSize = 16f
                    gravity = Gravity.CENTER
                    setTextColor(0xffa1b4c5.toInt())
                }
                else -> ImmersiveWave(context, samples).apply { configure(tone, index) }
            }
            example.background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xff09121c.toInt())
            }
            example.clipToOutline = true
            card.addView(example, LinearLayout.LayoutParams(-1, 0, 1f))
            card.addView(TextView(context).apply {
                text = name
                textSize = 17f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
            }, -1, dp(38))
            cards.addView(card, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(12) })
        }
        highlight(current)
    }

    fun customize(
        profile: DesktopProfile, garage: Boolean, preview: (CabinOptions) -> Unit,
        choosePhoto: () -> Unit, tabs: LinearLayout?, waveColor: Int, detectedName: String?,
        persist: (CabinOptions) -> Unit, done: () -> Unit
    ) {
        var options = profile.options
        if (profile.rear && Option.ANGLE !in options.values) options = options.with(Option.ANGLE, 1)
        val plate = input(R.string.garage_plate, options.plate, 9)
        val name = input(R.string.garage_name_hint, options.customName, 22).apply {
            id = R.id.garage_name
        }
        fun save() {
            if (garage) {
                options = options.copy(
                    plate = plate.text.toString().trim(),
                    customName = if (options.autoName) options.customName else name.text.toString().trim()
                )
            }
            persist(options)
            if (garage) preview(options)
        }
        val choices = if (garage) Option.entries.take(4) else Option.entries.drop(6)
            .filterNot { it == Option.PROGRESS_WAVE || it == Option.IMMERSIVE_WAVE }
        if (garage) {
            if (!profile.carMotion) options = options.with(Option.LIGHT, 0)
            val auto = Switch(context).apply {
                id = R.id.garage_auto_name
                setText(R.string.garage_auto_name)
                setTextColor(Color.WHITE)
                textSize = 18f
                isChecked = options.autoName
            }
            fun changeMode(automatic: Boolean) {
                if (!options.autoName) options = options.copy(customName = name.text.toString().trim())
                options = options.copy(autoName = automatic)
                name.isEnabled = !automatic
                name.setText(if (automatic) detectedName ?: context.getString(R.string.vehicle_name) else options.customName)
            }
            changeMode(options.autoName)
            auto.setOnCheckedChangeListener { _, enabled ->
                changeMode(enabled)
                save()
            }
            name.onEdited { if (!options.autoName) save() }
            row(R.string.garage_name).apply {
                item(name)
                addView(auto, dp(170), dp(58))
            }
            row().item(plate)
            preview(options)
            plate.onEdited { save() }
        }
        val columns = if (garage) 2 else 3
        choices.chunked(columns).forEach { group ->
            val line = row()
            group.forEach { key ->
                val names = if (key.choices == 0) {
                    listOf(context.getString(R.string.use_default)) + MusicTheme.visible.map { context.getString(it.label) }
                } else resources.getStringArray(key.choices).toList()
                val keys = if (key.choices == 0) MusicTheme.visibleKeys else names.indices.toList()
                var selected = keys.indexOf(options[key]).coerceAtLeast(0)
                val choice = button(key.title) {}
                fun update() {
                    choice.text = context.getString(R.string.choose_setting, context.getString(key.title), names[selected])
                }
                update()
                choice.setOnClickListener {
                    selected = (selected + 1) % keys.size
                    options = options.with(key, keys[selected])
                    save()
                    update()
                }
                line.item(choice)
            }
        }
        val regularRows = list.childCount
        val footer = row()
        val photo = button(R.string.choose_music_photo, choosePhoto)
        if (!garage) footer.item(photo)
        else if (CarPlatform.universal) footer.item(button(R.string.platform_photo, choosePhoto))
        footer.item(button(R.string.desktop_save, done).apply { style(this, true) })

        if (tabs == null) return
        val general = button(R.string.music_general) {}
        val waves = button(R.string.audio_track_styles) {}
        tabs.item(general)
        tabs.item(waves)
        fun changeTab(showWaves: Boolean) {
            if (showWaves && list.childCount == regularRows + 1) {
                val samples = previewSamples()
                for (key in listOf(Option.PROGRESS_WAVE, Option.IMMERSIVE_WAVE)) {
                    waveCards(key, options[key], samples, waveColor) {
                        options = options.with(key, it)
                        save()
                    }
                }
                list.bringChildToFront(footer)
            }
            for (i in 0 until list.childCount - 1) {
                list.getChildAt(i).visibility = if ((i >= regularRows) == showWaves) VISIBLE else GONE
            }
            (footer.layoutParams as LinearLayout.LayoutParams).topMargin = if (showWaves) dp(10) else 0
            photo.visibility = if (showWaves) GONE else VISIBLE
            style(general, !showWaves)
            style(waves, showWaves)
            scrollTo(0, 0)
        }
        general.setOnClickListener { changeTab(false) }
        waves.setOnClickListener { changeTab(true) }
        changeTab(false)
    }

    fun status(values: List<Pair<Int, String>>, action: (Int) -> Unit) {
        for ((label, value) in values) {
            row(label).item(TextView(context).apply {
                text = value
                setTextColor(accent)
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                textSize = 21f
            })
        }
        row().apply {
            for (id in listOf(R.string.meter_title, R.string.nav_diagnostics, R.string.status_files, R.string.status_apps, R.string.car_settings)) {
                item(button(id) { action(id) })
            }
        }
    }

    fun scenes(last: ArtStyle, commute: () -> Unit, music: (MusicTheme) -> Unit, art: (ArtStyle) -> Unit) {
        row().apply {
            item(button(R.string.scene_commute, commute))
            item(button(R.string.scene_trip) { music(MusicTheme.WILDERNESS) })
        }
        row().apply {
            item(button(R.string.scene_night) { music(MusicTheme.NIGHT) })
            item(button(R.string.scene_vinyl) { music(MusicTheme.VINYL) })
        }
        row(R.string.scene_art).apply {
            val labels = listOf(R.string.art_dusk, R.string.art_space, R.string.art_minimal)
            ArtStyle.entries.forEach { option ->
                item(button(labels[option.ordinal]) { art(option) }.apply { style(this, last == option) })
            }
        }
    }
}
