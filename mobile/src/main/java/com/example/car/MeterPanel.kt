package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executor

/** One bounded, user-initiated capture per scenario. Monitor only while this panel owns the session. */
internal class MeterPanel(
    context: Context,
    private val navigation: AmapMonitor,
    private val granted: () -> Boolean,
    private val worker: Executor,
    private val export: (DiagnosticReport) -> Unit
) : LinearLayout(context) {
    private val labels = resources.getStringArray(R.array.meter_scenes)
    private val results = Array(labels.size) { SceneCapture() }
    private val handler = Handler(Looper.getMainLooper())
    private val probe = DiagnosticProbe(context.applicationContext)
    private val accent = Color.rgb(108, 213, 255)
    private val empty = context.getString(R.string.media_duration_unknown)
    private val unknown = context.getString(R.string.diag_unknown)
    private val actionLabels = resources.getStringArray(R.array.diag_commands)
    private var index = 0
    private var running = false
    private var visible = true
    private var started = 0L
    private var scanPending = false
    private var inventory: Inventory? = null
    private val sample get() = results[index]
    private val timer = Runnable { sampleAndSchedule() }
    private val timeout = Runnable { stop() }
    private val status = label(17).apply { id = R.id.meter_state }
    private val media = label(17).apply { id = R.id.meter_data }
    private val guide = label(17)
    private val audio = label(17)
    private val subtitle = label(16)
    private val tabs = labels.mapIndexed { i, name ->
        button(name) {
            if (index != i) {
                stop()
                index = i
            }
            page = Page.OVERVIEW
            render()
        }
    }
    private val toggle = button("") { if (running) stop() else start() }.apply { id = R.id.meter_toggle }
    private val clear = button(context.getString(R.string.meter_clear)) {
        results[index] = SceneCapture()
        page = Page.OVERVIEW
        render()
    }.apply { id = R.id.meter_clear }
    private val save = button(context.getString(R.string.diag_export)) {
        stop()
        val data = inventory ?: return@button
        val metrics = resources.displayMetrics
        export(DiagnosticReport(results.map { it.freeze() }, data, metrics.widthPixels, metrics.heightPixels))
    }.apply { id = R.id.meter_export }
    private val scan = button("") {
        page = Page.INVENTORY
        scanPackages()
        render()
    }.apply { id = R.id.meter_inventory }
    private val sessions = button("") { show(Page.SESSIONS) }.apply { id = R.id.meter_details }
    private val marks = button("") { show(Page.MARKS) }.apply { id = R.id.meter_marks }
    private val overview = LinearLayout(context)
    private val detail = label(17)
    private val scroll = ScrollView(context).apply { addView(detail) }
    private val observations = LinearLayout(context).apply { orientation = VERTICAL }
    private val history = label(17)
    private val markScroll = ScrollView(context).apply { addView(observations) }
    private val back = button(context.getString(R.string.diag_back)) { show(Page.OVERVIEW) }
    private enum class Page { OVERVIEW, SESSIONS, INVENTORY, MARKS }
    private var page = Page.OVERVIEW

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun label(size: Int) = TextView(context).apply {
        textSize = size.toFloat()
        includeFontPadding = false
        setTextColor(Color.WHITE)
        setLineSpacing(dp(4).toFloat(), 1f)
        gravity = Gravity.CENTER_VERTICAL
    }
    private fun surface(color: Int) = GradientDrawable().apply {
        cornerRadius = dp(15).toFloat()
        setColor(color)
    }
    private fun button(name: String, action: () -> Unit) = Button(context).apply {
        text = name
        textSize = 17f
        isAllCaps = false
        background = surface(0xff26394b.toInt())
        setTextColor(Color.WHITE)
        setOnClickListener { action() }
    }
    private fun LinearLayout.cell(view: View, weight: Float = 1f) {
        addView(view, LayoutParams(0, -1, weight).apply { marginEnd = dp(7) })
    }
    private fun row() = LinearLayout(context).also {
        addView(it, LayoutParams(-1, dp(52)).apply { topMargin = dp(6) })
    }
    private fun column(title: Int, value: TextView) = LinearLayout(context).apply {
        orientation = VERTICAL
        background = surface(0xff0a1420.toInt())
        setPadding(dp(12), dp(6), dp(10), dp(8))
        addView(label(19).apply { setText(title); setTextColor(accent) }, -1, dp(32))
        addView(ScrollView(context).apply { addView(value) }, -1, -1)
    }

    init {
        orientation = VERTICAL
        row().apply { tabs.forEach { cell(it) } }
        row().apply { cell(back); cell(sessions); cell(scan); cell(marks) }
        overview.cell(column(R.string.meter_audio, media), 1.12f)
        overview.cell(column(R.string.meter_guidance, guide), 1f)
        overview.cell(column(R.string.diag_audio, audio), 0.85f)
        observations.addView(label(16).apply { setText(R.string.diag_mark_hint) }, -1, dp(36))
        fun choices(title: Int, names: Int, kind: String, keys: List<String>) {
            val line = LinearLayout(context)
            line.cell(label(16).apply { setText(title); setTextColor(accent) })
            resources.getStringArray(names).forEachIndexed { i, name ->
                line.cell(button(name) {
                    if (running) sample.elapsed = elapsed()
                    sample.mark(kind, keys[i])
                    render()
                })
            }
            observations.addView(line, LayoutParams(-1, dp(52)).apply { topMargin = dp(6) })
        }
        choices(R.string.diag_app, R.array.diag_apps, "foreground", listOf("amap", "launcher", "factory"))
        choices(R.string.diag_result, R.array.diag_results, "cluster",
            listOf("normal", "navigation_off", "previous_source", "abnormal", "unknown"))
        observations.addView(history, -1, -2)
        for (view in listOf(overview, scroll, markScroll)) {
            addView(view, LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        }
        subtitle.setText(R.string.diag_output_hint)
        subtitle.setTextColor(0xffb2c7d9.toInt())
        addView(subtitle, -1, dp(32))
        row().apply {
            cell(status, 2.65f)
            cell(clear)
            cell(toggle)
            cell(save, 1.15f)
        }
        save.background = surface(accent)
        save.setTextColor(0xff081420.toInt())
        render()
    }

    private fun show(next: Page) {
        page = next
        scroll.scrollTo(0, 0)
        markScroll.scrollTo(0, 0)
        render()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (inventory == null) scanPackages()
        show(Page.OVERVIEW)
    }

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private fun scanPackages() {
        if (scanPending) return
        scanPending = true
        worker.execute {
            val result = runCatching { probe.inventory() }.getOrElse {
                Inventory(emptyList(), emptyList(), "unavailable")
            }
            handler.post {
                inventory = result
                scanPending = false
                if (isAttachedToWindow) render()
            }
        }
    }

    fun foreground(value: Boolean) {
        visible = value
        if (running) sample.event(elapsed(), "launcher", if (value) "foreground" else "background")
        if (visible && running) render()
    }

    private fun elapsed() = (SystemClock.elapsedRealtime() - started).coerceIn(0L, LIMIT_MS)

    private fun start() {
        results[index] = SceneCapture()
        started = SystemClock.elapsedRealtime()
        running = true
        sample.listening = navigation.enabled
        sample.event(0, "launcher", "foreground")
        navigation.onSample = { reading ->
            val now = elapsed()
            if (now >= LIMIT_MS) stop() else sample.navigation(now, reading)
        }
        handler.postDelayed(timeout, LIMIT_MS)
        page = Page.OVERVIEW
        render()
        sampleAndSchedule()
    }

    private fun sampleAndSchedule() {
        if (!running) return
        val now = elapsed()
        if (now >= LIMIT_MS) return stop()
        val target = sample
        val scene = index
        worker.execute {
            val result = runCatching { probe.media(granted()) }.getOrElse { MediaReading(status = "unavailable") }
            handler.post {
                if (!running || sample !== target) return@post
                target.elapsed = elapsed()
                target.record(now, result)
                val active = preferred(result, scene)
                if (active?.state == PlaybackState.STATE_PLAYING) {
                    target.lastPlaying = context.getString(R.string.meter_snapshot, active.pkg, active.title ?: empty)
                }
                if (visible) render()
                handler.postDelayed(timer, (2000L - (target.elapsed - now)).coerceAtLeast(100L))
            }
        }
    }

    fun stop() {
        if (!running) return
        handler.removeCallbacks(timer)
        handler.removeCallbacks(timeout)
        navigation.onSample = null
        running = false
        sample.elapsed = elapsed()
        sample.event(sample.elapsed, "capture", "stopped")
        render()
    }

    private fun preferred(reading: MediaReading, scene: Int) = reading.sessions.maxByOrNull {
        (if (it.state == PlaybackState.STATE_PLAYING) 2 else 0) +
            if (diagnosticSource(it.pkg) == sceneKeys[scene]) 1 else 0
    }

    private fun playback(code: Int?) = when (code) {
        PlaybackState.STATE_PLAYING -> context.getString(R.string.meter_playing)
        PlaybackState.STATE_PAUSED -> context.getString(R.string.meter_paused)
        null -> unknown
        else -> context.getString(R.string.meter_other, code)
    }

    private fun controls(player: SessionReading): String {
        val mask = player.actions ?: return unknown
        return diagnosticCommands.indices.filter { diagnosticCommands[it].first and mask != 0L }
            .joinToString(" · ") { actionLabels[it] }.ifBlank { context.getString(R.string.diag_none) }
    }

    private fun mediaInfo(reading: MediaReading): String {
        val player = preferred(reading, index)
        if (player == null) return context.getString(when (reading.status) {
            "permission_denied" -> R.string.meter_denied
            "pending" -> R.string.meter_wait
            "ok" -> R.string.meter_none
            else -> R.string.meter_unavailable
        })
        return context.getString(R.string.meter_audio_info, player.pkg, playback(player.state),
            reading.sessions.size, player.title ?: empty, player.artist ?: empty,
            player.actions?.toString() ?: empty, sample.lastPlaying.ifBlank { empty }) +
            "\n" + context.getString(R.string.diag_controls, controls(player))
    }

    private fun sessionDetails(reading: MediaReading) = buildString {
        if (reading.status == "partial") appendLine(context.getString(R.string.diag_partial))
        if (reading.sessions.isEmpty()) appendLine(mediaInfo(reading))
        reading.sessions.forEach { player ->
            appendLine(context.getString(R.string.diag_detail, player.pkg, playback(player.state),
                player.actions ?: unknown, controls(player), player.position ?: unknown, player.duration ?: unknown,
                player.age ?: unknown, player.usage ?: unknown, player.contentType ?: unknown,
                player.metadata.ifEmpty { null } ?: empty, player.extras.ifEmpty { null } ?: empty))
            appendLine()
        }
        append(context.getString(R.string.diag_nav_fields, sample.types, sample.schema))
    }

    private fun inventoryDetails() = buildString {
        appendLine(context.getString(R.string.diag_scan_note))
        val data = inventory ?: return@buildString
        fun labelFor(status: String) = context.getString(when (status) {
            "enabled" -> R.string.meter_found
            "disabled" -> R.string.meter_disabled
            "retained" -> R.string.diag_retained
            "permission_denied" -> R.string.diag_denied
            "not_visible" -> R.string.meter_missing
            else -> R.string.meter_unavailable
        })
        if (data.scanStatus != "visible_only") appendLine(labelFor(data.scanStatus))
        for (item in data.components + data.packages) {
            appendLine("${item.name}　${labelFor(item.status)}　${item.version.orEmpty()}")
        }
    }

    private fun detection(value: Boolean?) = when (value) {
        true -> context.getString(R.string.diag_detected)
        false -> context.getString(R.string.diag_absent)
        null -> unknown
    }

    private fun render() {
        tabs.forEachIndexed { i, button ->
            button.setTextColor(if (i == index) Color.BLACK else Color.WHITE)
            button.background = surface(if (i == index) accent else 0xff26394b.toInt())
        }
        val reading = sample.reading
        val item = sample.last
        media.text = mediaInfo(reading)
        guide.text = when {
            sample.count == 0 && !running && sample.guides == 0 -> context.getString(R.string.meter_wait)
            !sample.listening -> context.getString(R.string.meter_nav_off)
            else -> context.getString(R.string.meter_nav_info, sample.guides, sample.types[10019] ?: 0,
                sample.mode ?: empty, sample.icon ?: empty, sample.state ?: empty, item?.current?.ifBlank { empty } ?: empty,
                item?.next?.ifBlank { empty } ?: empty, item?.let(navigation::instruction) ?: empty,
                item?.let(navigation::summary)?.ifBlank { empty } ?: empty) + "\n" +
                context.getString(R.string.diag_valid, sample.valid, sample.guides - sample.valid, sample.rate) +
                (sample.guideAt?.let { "\n" + context.getString(R.string.meter_age, (sample.elapsed - it) / 1000) } ?: "")
        }
        audio.text = context.getString(R.string.diag_audio_status, detection(reading.bluetoothOutput),
            detection(reading.active), reading.outputs?.joinToString()?.ifBlank { empty } ?: unknown) +
            "\n" + context.getString(R.string.diag_count, results.count { it.count > 0 })
        overview.visibility = if (page == Page.OVERVIEW) VISIBLE else GONE
        scroll.visibility = if (page == Page.SESSIONS || page == Page.INVENTORY) VISIBLE else GONE
        markScroll.visibility = if (page == Page.MARKS) VISIBLE else GONE
        if (page == Page.SESSIONS) detail.text = sessionDetails(reading)
        if (page == Page.INVENTORY) detail.text = inventoryDetails()
        if (page == Page.MARKS) history.text = sample.observations.asReversed().joinToString("\n") { event ->
            val names = if (event.kind == "foreground") R.array.diag_apps else R.array.diag_results
            val keys = if (event.kind == "foreground") listOf("amap", "launcher", "factory")
                else listOf("normal", "navigation_off", "previous_source", "abnormal", "unknown")
            context.getString(R.string.diag_marked, resources.getStringArray(names)[keys.indexOf(event.value)], event.ms / 1000)
        }
        back.visibility = if (page == Page.OVERVIEW) GONE else VISIBLE
        scan.setText(when {
            scanPending -> R.string.diag_scanning
            page == Page.INVENTORY -> R.string.diag_refresh
            else -> R.string.diag_scan
        })
        sessions.text = context.getString(R.string.diag_sessions, reading.sessions.size)
        marks.text = context.getString(R.string.diag_mark, sample.observations.size)
        val state = when {
            running -> R.string.meter_running
            sample.count > 0 || sample.elapsed > 0 -> R.string.meter_frozen
            else -> R.string.meter_ready
        }
        status.text = context.getString(R.string.meter_summary, labels[index], context.getString(state),
            sample.elapsed / 1000, sample.count)
        toggle.setText(when {
            running -> R.string.meter_stop
            sample.count > 0 -> R.string.meter_again
            else -> R.string.meter_start
        })
        clear.isEnabled = !running && (sample.count > 0 || sample.observations.isNotEmpty() || sample.types.isNotEmpty())
        clear.alpha = if (clear.isEnabled) 1f else 0.4f
        save.isEnabled = inventory != null && !scanPending && (!running || sample.count > 0)
        save.alpha = if (save.isEnabled) 1f else 0.5f
    }

    private companion object {
        const val LIMIT_MS = 90_000L
    }
}
