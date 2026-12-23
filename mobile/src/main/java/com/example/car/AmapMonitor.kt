package com.yohuadan.bj40launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Passive, process-local data. Never forward an external broadcast to a vehicle service. */
internal class AmapMonitor(private val context: Context, private val changed: () -> Unit) {
    private val handler = Handler(Looper.getMainLooper())
    private val expire = Runnable { refresh() }
    private var guide: AmapGuide? = null
    private var road = ""
    private var roadAt = 0L
    private var lastAt = 0L
    private var listening = false
    private var failed = false
    private var lastType: Int? = null
    private var guideFields = ""
    private var lastMode: Int? = null
    private var lastState: Int? = null
    private var lastGuideAt: Long? = null
    private var icon: Int? = null
    private var expired = false
    private val counts = linkedMapOf<Int, Int>()
    private var visible = false
    var onSample: ((NavReading) -> Unit)? = null
    var diagnostics: (() -> Unit)? = null

    val enabled get() = listening
    val current get() = guide?.takeIf { it.fresh(SystemClock.elapsedRealtime()) }

    private val receiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION || !listening) return
            // Some builds send numeric strings. Read only the navigation fields we display.
            runCatching {
                val extras = intent.extras ?: return
                val fields = GuideFields { extras.get(it) }
                val type = fields.number("KEY_TYPE") ?: return
                val now = SystemClock.elapsedRealtime()
                if (type == 10001) {
                    val update = parseGuide(fields, now)
                    guide = update
                    lastGuideAt = now
                    expired = false
                    lastMode = fields.number("TYPE")
                    icon = fields.number("ICON") ?: fields.number("NEW_ICON")
                    guideFields = extras.keySet().asSequence().filter { it in KEYS }.sorted().joinToString()
                } else if (type == 10019) {
                    lastState = fields.number("EXTRA_STATE")
                } else if (type == 60021) {
                    road = fields.text("curRoadName")
                    roadAt = now
                }
                onSample?.invoke(NavReading(type, lastMode, icon, lastState, guide, extras.schema()))
                lastAt = now
                lastType = type
                if (counts.size < 24 || type in counts) counts[type] = (counts[type] ?: 0) + 1
                if (visible && type == 10001) refresh()
            }
        }
    }

    fun start() {
        if (listening) return
        failed = false
        listening = runCatching {
            val filter = IntentFilter(ACTION)
            // Amap runs in another app. Legacy Android accepts external broadcasts by default.
            val flags = if (Build.VERSION.SDK_INT >= 33) Context.RECEIVER_EXPORTED else 0
            context.registerReceiver(receiver, filter, flags)
        }.isSuccess
        failed = !listening
        refresh()
    }

    fun stop() {
        if (listening) context.unregisterReceiver(receiver)
        listening = false
        failed = false
        guide = null
        expired = false
        lastGuideAt = null
        lastState = null
        road = ""
        lastAt = 0
        lastType = null
        guideFields = ""
        lastMode = null
        icon = null
        counts.clear()
        refresh()
    }

    fun foreground(value: Boolean) {
        visible = value
        refresh()
    }

    private fun refresh() {
        handler.removeCallbacks(expire)
        if (!visible) return
        val now = SystemClock.elapsedRealtime()
        if (guide?.fresh(now) == false) {
            guide = null
            expired = true
        }
        if (now - roadAt >= GUIDE_TIMEOUT_MS) road = ""
        changed()
        diagnostics?.invoke()
        val delay = if (diagnostics != null && listening) 1000L
            else guide?.let { GUIDE_TIMEOUT_MS - (now - it.receivedAt) }
        if (delay != null) handler.postDelayed(expire, delay)
    }

    fun report(): String = with(context) {
        val now = SystemClock.elapsedRealtime()
        val item = current
        val status = when {
            failed -> R.string.nav_failed
            !listening -> R.string.nav_stopped
            item != null -> if (item.mode == 1) R.string.nav_simulation else R.string.nav_active
            lastMode == 2 -> R.string.nav_cruise
            expired -> R.string.nav_expired
            lastType == null -> R.string.nav_waiting
            else -> R.string.nav_no_guide
        }
        val unknown = getString(R.string.media_duration_unknown)
        val age = if (lastAt == 0L) unknown else getString(R.string.nav_age, (now - lastAt) / 1000)
        val types = counts.entries.joinToString("   ") { "${it.key} × ${it.value}" }
        val currentRoad = item?.current?.ifBlank { road } ?: road
        listOf(
            getString(R.string.nav_monitor_state, getString(status), lastType?.toString() ?: unknown, age),
            getString(R.string.nav_types, types.ifBlank { unknown }),
            getString(R.string.nav_raw, lastMode?.toString() ?: unknown, icon?.toString() ?: unknown,
                lastGuideAt?.let { getString(R.string.nav_age, (now - it) / 1000) } ?: unknown),
            getString(R.string.nav_state_code, lastState?.toString() ?: unknown),
            getString(R.string.nav_roads, currentRoad.ifBlank { unknown }, item?.next?.ifBlank { unknown } ?: unknown),
            getString(R.string.nav_detail, item?.let { instruction(it) } ?: unknown,
                item?.let { summary(it) } ?: unknown),
            getString(R.string.nav_keys, guideFields.ifBlank { unknown })
        ).joinToString("\n")
    }

    private fun distance(value: String): String {
        val meters = value.toIntOrNull() ?: return value
        return if (meters < 1000) context.getString(R.string.nav_meters, meters)
        else context.getString(R.string.nav_km, meters / 1000.0)
    }

    fun instruction(item: AmapGuide) = context.getString(R.string.nav_instruction,
        distance(item.segment), context.getString(guideTurn(item.icon)))

    fun summary(item: AmapGuide): String {
        val seconds = item.time.toIntOrNull()
        val duration = if (seconds == null) item.time else
            context.getString(R.string.nav_minutes, (seconds + 59L) / 60L)
        return listOf(distance(item.remaining), duration, item.eta).filter(String::isNotBlank).joinToString("  ·  ")
    }

    companion object {
        const val ACTION = "AUTONAVI_STANDARD_BROADCAST_SEND"
        private val KEYS = setOf("TYPE", "ICON", "NEW_ICON", "SEG_REMAIN_DIS", "SEG_REMAIN_DIS_AUTO",
            "ROUTE_REMAIN_DIS", "ROUTE_REMAIN_DIS_AUTO", "ROUTE_REMAIN_TIME", "ROUTE_REMAIN_TIME_AUTO",
            "ETA_TEXT", "NEXT_ROAD_NAME", "CUR_ROAD_NAME")
    }
}
