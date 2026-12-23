package com.yohuadan.bj40launcher

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal val sceneKeys = listOf("bluetooth", "radio", "netease", "amap")

internal data class NavReading(
    val type: Int, val mode: Int?, val icon: Int?, val state: Int?, val guide: AmapGuide?,
    val fields: Map<String, String>
)

internal data class DiagnosticEvent(val ms: Long, val kind: String, val value: String) {
    fun json() = JSONObject().put("ms", ms).put("kind", kind).put("value", value)
}

/** Mutable only on the main thread. The report uses a detached snapshot, never raw intents. */
internal class SceneCapture {
    var elapsed = 0L
    var count = 0
    var reading = MediaReading()
        private set
    private val changes = mutableListOf<Pair<Long, MediaReading>>()

    fun record(ms: Long, result: MediaReading) {
        val changed = reading.sessions.size != result.sessions.size || reading.status != result.status ||
            reading.sessions.indices.any { i ->
                val old = reading.sessions[i]
                val new = result.sessions[i]
                old.copy(position = new.position, age = new.age) != new
            }
        if (changed || changes.isEmpty()) {
            if (changes.size >= 48) changes.removeAt(0)
            changes.add(ms to result.withoutText())
        }
        reading = result
        count++
        event(ms, "sessions", result.sessions.joinToString { "${it.pkg}=${it.state}" })
        event(ms, "audio", "system=${result.active} btOutput=${result.bluetoothOutput}")
    }
    var lastPlaying = ""
    var listening = false
    var last: AmapGuide? = null
    var valid = 0
    var mode: Int? = null
    var icon: Int? = null
    var state: Int? = null
    var guideAt: Long? = null
    val types = linkedMapOf<Int, Int>()
    val schema = linkedMapOf<String, String>()
    val events = mutableListOf<DiagnosticEvent>()
    val observations = mutableListOf<DiagnosticEvent>()
    var dropped = 0
    private val previous = mutableMapOf<String, String>()
    val guides get() = types[10001] ?: 0
    val rate get() = if (elapsed > 0) guides * 1000.0 / elapsed else 0.0

    fun event(ms: Long, kind: String, value: String) {
        if (previous.put(kind, value) == value) return
        if (events.size >= 160) {
            events.removeAt(0)
            dropped++
        }
        events.add(DiagnosticEvent(ms, kind, value))
    }

    fun mark(kind: String, value: String) {
        if (observations.size >= 48) observations.removeAt(0)
        observations.add(DiagnosticEvent(elapsed, kind, value))
    }

    fun navigation(ms: Long, nav: NavReading) {
        if (nav.type in types || types.size < 32 || nav.type == 10001 || nav.type == 10019) {
            types[nav.type] = (types[nav.type] ?: 0) + 1
        }
        for ((key, type) in nav.fields) if (schema.size < 96) schema[key] = type
        when (nav.type) {
            10001 -> {
                mode = nav.mode
                icon = nav.icon
                if (nav.guide != null) {
                    last = nav.guide
                    valid++
                    guideAt = ms
                }
                event(ms, "guide", "mode=$mode icon=$icon valid=${nav.guide != null}")
            }
            10019 -> {
                state = nav.state
                event(ms, "state", state.toString())
            }
        }
    }

    fun freeze() = SceneReport(elapsed, count, reading.withoutText(), changes.toList(), listening, types.toMap(), schema.toMap(), valid,
        mode, icon, state, guideAt, rate, events.toList(), observations.toList(), dropped)
}

internal data class SceneReport(
    val elapsed: Long, val count: Int, val media: MediaReading,
    val changes: List<Pair<Long, MediaReading>>, val listening: Boolean,
    val types: Map<Int, Int>, val fields: Map<String, String>, val valid: Int, val mode: Int?,
    val icon: Int?, val state: Int?, val lastValid: Long?, val hz: Double,
    val events: List<DiagnosticEvent>, val observations: List<DiagnosticEvent>, val dropped: Int
) {
    fun navigation() = JSONObject().apply {
        put("listening", listening)
        put("broadcasts", JSONObject(types.mapKeys { it.key.toString() }))
        put("fields", JSONObject(fields))
        put("valid", valid)
        val guides = types[10001] ?: 0
        put("rejected", guides - valid)
        if (guides > 0) put("validRatio", valid.toDouble() / guides)
        put("guideHz", hz)
        put("lastValidMs", lastValid)
        put("mode", mode)
        put("icon", icon)
        put("state", state)
    }
}

internal class DiagnosticReport(
    private val scenes: List<SceneReport>,
    private val inventory: Inventory,
    private val width: Int,
    private val height: Int
) {
    fun write(context: Context, output: OutputStream) {
        ZipOutputStream(output.buffered()).use { zip ->
            fun file(name: String, content: Any) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toString().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            fun perScene(value: (SceneReport) -> Any) = JSONObject().apply {
                scenes.forEachIndexed { i, scene -> put(sceneKeys[i], value(scene)) }
            }
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val labels = context.resources.getStringArray(R.array.meter_scenes)
            val summary = buildString {
                appendLine(context.getString(R.string.diag_summary_title, info.versionName))
                scenes.forEachIndexed { i, scene ->
                    appendLine(context.getString(R.string.diag_summary_row, labels[i], scene.elapsed / 1000,
                        scene.count, scene.media.sessions.size, scene.valid, scene.observations.size))
                }
                appendLine(context.getString(R.string.diag_privacy))
            }
            file("summary.txt", summary)
            file("device.json", JSONObject().apply {
                put("format", 2)
                put("version", info.versionName)
                put("versionCode", info.longVersionCode)
                put("android", Build.VERSION.RELEASE)
                put("sdk", Build.VERSION.SDK_INT)
                put("model", Build.MODEL)
                put("firmware", Build.DISPLAY)
                put("width", width)
                put("height", height)
            })
            file("packages.json", JSONObject().put("scan", inventory.scanStatus)
                .put("packages", JSONArray(inventory.packages.map { it.json() })))
            file("components.json", JSONArray(inventory.components.map { it.json() }))
            file("media_sessions.json", perScene { scene ->
                scene.media.redacted().put("changes", JSONArray(scene.changes.map { (ms, reading) ->
                    reading.redacted().put("ms", ms)
                }))
            })
            for (source in sceneKeys.take(3)) {
                file("$source.json", perScene { scene ->
                    JSONArray(scene.changes.flatMap { (ms, reading) ->
                        reading.sessions.filter { diagnosticSource(it.pkg) == source }
                            .map { it.redacted().put("ms", ms) }
                    })
                })
            }
            file("navigation.json", perScene { it.navigation() })
            file("timeline.json", perScene { scene ->
                JSONObject().put("elapsedMs", scene.elapsed).put("samples", scene.count)
                    .put("discardedEvents", scene.dropped).put("events", JSONArray(scene.events.sortedBy { it.ms }.map { it.json() }))
            })
            file("observations.json", perScene { scene -> JSONArray(scene.observations.map { it.json() }) })
        }
    }
}
