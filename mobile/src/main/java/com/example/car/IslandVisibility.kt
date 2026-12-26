package com.yohuadan.bj40launcher

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process

internal enum class IslandMode(val label: Int) {
    ALL(R.string.island_all), ONLY(R.string.island_only), EXCEPT(R.string.island_except)
}

internal data class IslandRule(val mode: IslandMode = IslandMode.ALL, val packages: Set<String> = emptySet()) {
    fun allows(foreground: String?): Boolean = when {
        mode == IslandMode.ALL -> true
        foreground.isNullOrBlank() -> false
        mode == IslandMode.ONLY -> foreground in packages
        else -> foreground !in packages
    }
}

@Suppress("DEPRECATION")
internal fun Context.usageGrant(): Boolean? = runCatching {
    getSystemService(AppOpsManager::class.java).checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
    ) == AppOpsManager.MODE_ALLOWED
}.getOrNull()

internal fun Context.canReadUsage() = usageGrant() == true

/** Only the latest foreground package lives in memory. No polling in unrestricted mode. */
internal class IslandVisibility(
    private val context: Context,
    private val rule: IslandRule,
    private val changed: (Boolean) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var worker: HandlerThread? = null
    var allowed = rule.mode == IslandMode.ALL
        private set

    fun start() {
        if (worker != null || rule.mode == IslandMode.ALL ||
            (rule.mode == IslandMode.ONLY && rule.packages.isEmpty())) return
        val thread = HandlerThread("IslandForeground", Process.THREAD_PRIORITY_BACKGROUND)
        worker = thread
        thread.start()
        val queue = Handler(thread.looper)
        val usage = context.getSystemService(UsageStatsManager::class.java)
        queue.post(object : Runnable {
            private var cursor = 0L
            private var top: String? = null

            @Suppress("DEPRECATION")
            override fun run() {
                val now = System.currentTimeMillis()
                val granted = context.canReadUsage()
                if (!granted || now < cursor) {
                    top = null
                    cursor = 0
                }
                if (granted) runCatching {
                    val events = usage.queryEvents(if (cursor == 0L) now - 3_600_000 else cursor, now)
                    val event = UsageEvents.Event()
                    while (events.getNextEvent(event)) {
                        when (event.eventType) {
                            UsageEvents.Event.MOVE_TO_FOREGROUND -> top = event.packageName
                            UsageEvents.Event.MOVE_TO_BACKGROUND -> if (event.packageName == top) top = null
                        }
                    }
                    cursor = now - 1000
                }.onFailure {
                    top = null
                    cursor = 0
                }
                val show = top != context.packageName && rule.allows(top)
                main.post {
                    if (worker === thread && allowed != show) {
                        allowed = show
                        changed(show)
                    }
                }
                queue.postDelayed(this, if (granted) 750L else 3000L)
            }
        })
    }

    fun stop() {
        worker?.quit()
        worker = null
        allowed = rule.mode == IslandMode.ALL
    }
}
