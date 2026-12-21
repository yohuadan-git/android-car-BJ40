package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** One short, user-initiated observation. Only the latest snapshot of each scenario is retained. */
internal class MeterPanel(
    context: Context,
    private val navigation: AmapMonitor,
    private val granted: () -> Boolean
) : LinearLayout(context) {
    private val labels = resources.getStringArray(R.array.meter_scenes)
    private val results = Array(labels.size) { Snapshot() }
    private val handler = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val listener = ComponentName(context, MediaNotificationListener::class.java)
    private val accent = Color.rgb(108, 213, 255)
    private val empty = context.getString(R.string.media_duration_unknown)
    private var index = 0
    private var running = false
    private var visible = true
    private var started = 0L
    private val sample get() = results[index]
    private val timer = Runnable { sampleAndSchedule() }
    private val status = label(20).apply { id = R.id.meter_state }
    private val media = label(18).apply { id = R.id.meter_data }
    private val guide = label(18)
    private val factory = label(18)
    private val tabs = labels.mapIndexed { i, name ->
        button(name) {
            if (index != i) {
                stop()
                index = i
                render()
            }
        }
    }
    private val toggle = button("") { if (running) stop() else start() }.apply { id = R.id.meter_toggle }
    private val clear = button(context.getString(R.string.meter_clear)) {
        results[index] = Snapshot()
        render()
    }.apply { id = R.id.meter_clear }

    private class Snapshot {
        var seconds = 0
        var count = 0
        var media = ""
        var playing = ""
        var factory = ""
        var components: List<String>? = null
        var guides = 0
        var states = 0
        var mode: Int? = null
        var icon: Int? = null
        var state: Int? = null
        var last: AmapGuide? = null
        var guidance = ""
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun label(size: Int) = TextView(context).apply {
        textSize = size.toFloat()
        includeFontPadding = false
        setTextColor(Color.WHITE)
        setLineSpacing(dp(6).toFloat(), 1f)
    }

    private fun surface(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(15).toFloat()
    }

    private fun button(name: String, action: () -> Unit) = Button(context).apply {
        text = name
        textSize = 18f
        isAllCaps = false
        background = surface(0xff26394b.toInt())
        setTextColor(Color.WHITE)
        setOnClickListener { action() }
    }

    private fun row() = LinearLayout(context).also { addView(it, -1, dp(58)) }

    private fun column(title: Int, value: TextView) = LinearLayout(context).apply {
        orientation = VERTICAL
        background = surface(0xff0a1420.toInt())
        setPadding(dp(18), dp(14), dp(16), dp(12))
        addView(label(20).apply {
            setText(title)
            setTextColor(accent)
        }, -1, dp(38))
        value.maxLines = 8
        value.ellipsize = TextUtils.TruncateAt.END
        addView(value, -1, -2)
    }

    init {
        orientation = VERTICAL
        setPadding(0, dp(12), 0, 0)
        val bar = row()
        tabs.forEach { bar.addView(it, LayoutParams(0, -1, 1f).apply { marginEnd = dp(10) }) }
        val columns = LinearLayout(context)
        addView(columns, LayoutParams(-1, 0, 1f).apply { setMargins(0, dp(14), 0, dp(10)) })
        columns.addView(column(R.string.meter_audio, media), LayoutParams(0, -1, 1.12f))
        columns.addView(column(R.string.meter_guidance, guide), LayoutParams(0, -1, 1f).apply {
            setMargins(dp(12), 0, dp(12), 0)
        })
        columns.addView(column(R.string.meter_oem, factory), LayoutParams(0, -1, 0.86f))
        addView(label(15).apply {
            setText(R.string.meter_note)
            setTextColor(0xffb2c7d9.toInt())
        }, -1, dp(36))
        val bottom = row()
        status.gravity = Gravity.CENTER_VERTICAL
        bottom.addView(status, LayoutParams(0, -1, 1f))
        bottom.addView(clear, dp(170), -1)
        toggle.background = surface(accent)
        toggle.setTextColor(0xff081420.toInt())
        bottom.addView(toggle, LayoutParams(dp(220), -1).apply { marginStart = dp(14) })
        render()
    }

    fun foreground(value: Boolean) {
        visible = value
        if (visible && running) render()
    }

    private fun start() {
        results[index] = Snapshot()
        started = SystemClock.elapsedRealtime()
        running = true
        navigation.onSample = { type, mode, icon, state, item ->
            when (type) {
                10001 -> {
                    sample.guides++
                    sample.mode = mode
                    sample.icon = icon
                    if (item != null) sample.last = item
                }
                10019 -> {
                    sample.states++
                    sample.state = state
                }
            }
        }
        sampleAndSchedule()
    }

    private fun sampleAndSchedule() {
        if (!running) return
        val elapsed = SystemClock.elapsedRealtime() - started
        if (elapsed >= 90_000L) return stop()
        collect(elapsed)
        if (visible) render()
        handler.postDelayed(timer, minOf(2000L, 90_000L - elapsed))
    }

    fun stop() {
        if (!running) return
        handler.removeCallbacks(timer)
        navigation.onSample = null
        running = false
        collect((SystemClock.elapsedRealtime() - started).coerceAtMost(90_000L))
        render()
    }

    private fun collect(elapsed: Long) {
        sample.seconds = (elapsed / 1000).toInt()
        sample.count++
        sample.media = runCatching { mediaInfo() }.getOrElse { context.getString(R.string.meter_unavailable) }
        sample.factory = runCatching { factoryInfo() }.getOrElse { context.getString(R.string.meter_unavailable) }
        val item = sample.last
        sample.guidance = if (!navigation.enabled) context.getString(R.string.meter_nav_off)
        else context.getString(R.string.meter_nav_info,
            sample.guides, sample.states, sample.mode?.toString() ?: empty, sample.icon?.toString() ?: empty,
            sample.state?.toString() ?: empty, item?.current?.ifBlank { empty } ?: empty,
            item?.next?.ifBlank { empty } ?: empty, item?.let(navigation::instruction) ?: empty,
            item?.let(navigation::summary)?.ifBlank { empty } ?: empty
        ) + if (item == null) "" else "\n" + context.getString(R.string.meter_age,
            (SystemClock.elapsedRealtime() - item.receivedAt) / 1000)
    }

    private fun mediaInfo(): String {
        if (!granted()) return context.getString(R.string.meter_denied)
        val sessions = manager.getActiveSessions(listener)
        val player = sessions.maxByOrNull { score(it) }
            ?: return context.getString(R.string.meter_previous, context.getString(R.string.meter_none),
                sample.playing.ifBlank { empty })
        val state = player.playbackState
        val metadata = player.metadata
        val name = metadata?.description
        val title = name?.title?.toString()?.replace('\n', ' ')?.take(32) ?: empty
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: name?.subtitle?.toString() ?: empty
        val playback = when (state?.state) {
            PlaybackState.STATE_PLAYING -> {
                sample.playing = context.getString(R.string.meter_snapshot, player.packageName, title)
                context.getString(R.string.meter_playing)
            }
            PlaybackState.STATE_PAUSED -> context.getString(R.string.meter_paused)
            null -> empty
            else -> context.getString(R.string.meter_other, state.state)
        }
        return context.getString(R.string.meter_audio_info, player.packageName, playback, sessions.size,
            title, artist.replace('\n', ' ').take(30), state?.actions?.toString() ?: empty,
            sample.playing.ifBlank { empty })
    }

    private fun score(player: MediaController): Int {
        val pkg = player.packageName
        val matches = when (index) {
            0 -> pkg.contains("bluetooth") || pkg.contains(".bt")
            1 -> pkg.contains("radio")
            2 -> pkg.contains("netease")
            else -> false
        }
        return (if (player.playbackState?.state == PlaybackState.STATE_PLAYING) 2 else 0) +
            if (matches) 1 else 0
    }

    private fun factoryInfo(): String {
        val pm = context.packageManager
        fun service(pkg: String, name: String) = context.getString(runCatching {
            val info = pm.getServiceInfo(ComponentName(pkg, pkg + "." + name), 0)
            if (info.enabled && info.applicationInfo.enabled) R.string.meter_found else R.string.meter_disabled
        }.getOrDefault(R.string.meter_missing))
        val components = sample.components ?: listOf(
            service("com.adayo.service.meterservice", "MeterService"),
            service("com.adayo.service.navi", "NaviMidwareService"),
            runCatching { pm.getPackageInfo("com.autonavi.amapauto", 0).versionName }.getOrNull() ?: empty
        ).also { sample.components = it }
        val bluetooth = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
        return context.getString(R.string.meter_oem_info, components[0], components[1], components[2],
            context.getString(if (bluetooth) R.string.status_on else R.string.status_off),
            context.getString(if (audio.isMusicActive) R.string.meter_playing else R.string.meter_idle))
    }

    private fun render() {
        val wait = context.getString(R.string.meter_wait)
        tabs.forEachIndexed { i, button ->
            button.isSelected = index == i
            button.setTextColor(if (i == index) Color.BLACK else Color.WHITE)
            button.background = surface(if (i == index) accent else 0xff26394b.toInt())
        }
        media.text = sample.media.ifBlank { wait }
        guide.text = sample.guidance.ifBlank { wait }
        factory.text = sample.factory.ifBlank { wait }
        val state = when {
            running -> R.string.meter_running
            sample.count > 0 -> R.string.meter_frozen
            else -> R.string.meter_ready
        }
        status.text = context.getString(R.string.meter_summary, labels[index], context.getString(state),
            sample.seconds, sample.count)
        toggle.setText(when {
            running -> R.string.meter_stop
            sample.count > 0 -> R.string.meter_again
            else -> R.string.meter_start
        })
        clear.isEnabled = !running && sample.count > 0
        clear.alpha = if (clear.isEnabled) 1f else 0.4f
    }
}
