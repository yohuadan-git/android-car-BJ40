package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

internal const val RADIO_PACKAGE = "com.adayo.app.radio"
internal const val BT_PACKAGE = "com.nforetek.bt.customer.service"
internal const val NETEASE_PACKAGE = "com.netease.cloudmusic.iot"
internal const val AMAP_PACKAGE = "com.autonavi.amapauto"

internal fun diagnosticSource(pkg: String) = when {
    pkg == BT_PACKAGE || pkg.contains("bluetooth") || pkg.contains(".bt.") -> "bluetooth"
    pkg == RADIO_PACKAGE || pkg.contains("radio") -> "radio"
    pkg == NETEASE_PACKAGE || pkg.contains("netease") -> "netease"
    else -> "other"
}

internal val diagnosticCommands = listOf(
    PlaybackState.ACTION_PLAY to "play", PlaybackState.ACTION_PAUSE to "pause",
    PlaybackState.ACTION_PLAY_PAUSE to "toggle", PlaybackState.ACTION_STOP to "stop",
    PlaybackState.ACTION_SKIP_TO_PREVIOUS to "previous", PlaybackState.ACTION_SKIP_TO_NEXT to "next",
    PlaybackState.ACTION_FAST_FORWARD to "forward", PlaybackState.ACTION_REWIND to "rewind",
    PlaybackState.ACTION_SEEK_TO to "seek", PlaybackState.ACTION_SET_RATING to "rating",
    PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM to "queue"
)

internal fun diagnosticActions(mask: Long) = diagnosticCommands.filter { mask and it.first != 0L }.map { it.second }

// Do not serialize arbitrary Bundle values or user-controlled dynamic keys.
private val fieldPattern = Regex("[A-Za-z_][A-Za-z0-9_.-]{0,95}")
private val sensitive = Regex(
    "token|pass|secret|cookie|auth|device|user|imei|serial|address|account|[0-9]{5}", RegexOption.IGNORE_CASE
)

internal fun fieldSchema(keys: Set<String>, value: (String) -> Any?): Map<String, String> =
    keys.asSequence().filter { fieldPattern.matches(it) && !sensitive.containsMatchIn(it) }
        .take(48).associateWith { key ->
            runCatching {
                when (value(key)) {
                    null -> "null"
                    is Boolean -> "boolean"
                    is Number -> "number"
                    is CharSequence -> "text"
                    is Bundle -> "bundle"
                    is android.graphics.Bitmap -> "image"
                    else -> "object"
                }
            }.getOrDefault("unavailable")
        }

@Suppress("DEPRECATION")
internal fun Bundle?.schema(): Map<String, String> {
    val bundle = this ?: return emptyMap()
    return runCatching { fieldSchema(bundle.keySet()) { bundle.get(it) } }.getOrDefault(emptyMap())
}

internal data class SessionReading(
    val pkg: String, val state: Int?, val actions: Long?, val position: Long?, val duration: Long?,
    val age: Long?, val usage: Int?, val contentType: Int?,
    val title: String?, val artist: String?, val album: Boolean,
    val metadata: Map<String, String>, val extras: Map<String, String>
) {
    fun withoutText() = copy(
        title = title?.takeIf { it.isNotBlank() }?.let { "present" },
        artist = artist?.takeIf { it.isNotBlank() }?.let { "present" }
    )

    fun redacted() = JSONObject().apply {
        put("package", pkg)
        put("state", state)
        put("actions", actions)
        put("controls", JSONArray(actions?.let(::diagnosticActions).orEmpty()))
        put("positionMs", position)
        put("durationMs", duration)
        put("stateAgeMs", age)
        put("usage", usage)
        put("contentType", contentType)
        put("titlePresent", !title.isNullOrBlank())
        put("artistPresent", !artist.isNullOrBlank())
        put("albumPresent", album)
        put("metadata", JSONObject(metadata))
        put("extras", JSONObject(extras))
    }
}

internal data class MediaReading(
    val sessions: List<SessionReading> = emptyList(), val status: String = "pending",
    val outputs: List<Int>? = null, val active: Boolean? = null
) {
    fun withoutText() = copy(sessions = sessions.map { it.withoutText() })

    val bluetoothOutput get() = outputs?.any {
        it == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
    }
    fun redacted() = JSONObject().apply {
        put("status", status)
        put("outputTypes", outputs?.let { JSONArray(it) })
        put("bluetoothOutput", bluetoothOutput)
        put("phoneConnection", "unknown")
        put("systemMusicActive", active)
        put("sessions", JSONArray(sessions.map { it.redacted() }))
    }
}

internal data class ComponentReading(val name: String, val status: String, val version: String? = null) {
    fun json() = JSONObject().put("name", name).put("status", status).put("version", version)
}

internal data class Inventory(
    val packages: List<ComponentReading>, val components: List<ComponentReading>, val scanStatus: String
)

/** Runs only on the background executor while the user has requested diagnostics. */
internal class DiagnosticProbe(private val context: Context) {
    private val pm = context.packageManager
    private val listener = ComponentName(context, MediaNotificationListener::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val manager = context.getSystemService(MediaSessionManager::class.java)

    fun media(granted: Boolean): MediaReading {
        var status = if (granted) "ok" else "permission_denied"
        val sessions = if (!granted) emptyList() else runCatching {
            manager.getActiveSessions(listener).map { controller ->
                runCatching { read(controller) }.getOrElse {
                    status = "partial"
                    SessionReading(controller.packageName, null, null, null, null, null, null, null,
                        null, null, false, emptyMap(), emptyMap())
                }
            }
        }.getOrElse {
            status = if (it is SecurityException) "permission_denied" else "unavailable"
            emptyList()
        }
        return MediaReading(sessions, status,
            runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }.distinct() }.getOrNull(),
            runCatching { audio.isMusicActive }.getOrNull())
    }

    private fun read(player: MediaController): SessionReading {
        val state = player.playbackState
        val meta = runCatching { player.metadata }.getOrNull()
        val attrs = runCatching { player.playbackInfo?.audioAttributes }.getOrNull()
        fun text(key: String) = runCatching { meta?.getText(key)?.toString() }.getOrNull()
        fun clean(value: CharSequence?) = value?.toString()?.take(60)?.filterNot(Char::isISOControl)
        val description = runCatching { meta?.description }.getOrNull()
        // Framework metadata has no generic typed getter on API 28. Do not invent a type
        // for vendor fields, or extract an artwork bitmap just to inspect its type.
        val fields = meta?.keySet()?.asSequence()?.filter {
            fieldPattern.matches(it) && !sensitive.containsMatchIn(it)
        }?.take(48)?.associateWith { key ->
            when (key) {
                MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_ALBUM_ART,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON -> "image"
                MediaMetadata.METADATA_KEY_RATING -> "rating"
                MediaMetadata.METADATA_KEY_DURATION, MediaMetadata.METADATA_KEY_YEAR,
                MediaMetadata.METADATA_KEY_TRACK_NUMBER, MediaMetadata.METADATA_KEY_DISC_NUMBER,
                MediaMetadata.METADATA_KEY_NUM_TRACKS -> "number"
                else -> if (text(key) != null) "text" else "unknown"
            }
        }.orEmpty()
        val age = state?.lastPositionUpdateTime?.takeIf { it > 0 }?.let {
            (android.os.SystemClock.elapsedRealtime() - it).coerceAtLeast(0)
        }
        return SessionReading(player.packageName, state?.state, state?.actions, state?.position,
            meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 }, age,
            attrs?.usage, attrs?.contentType,
            clean(text(MediaMetadata.METADATA_KEY_TITLE) ?: description?.title),
            clean(text(MediaMetadata.METADATA_KEY_ARTIST) ?: description?.subtitle),
            !text(MediaMetadata.METADATA_KEY_ALBUM).isNullOrBlank(), fields,
            runCatching { player.extras.schema() }.getOrDefault(emptyMap()))
    }

    private fun lookup(name: String, read: () -> ComponentReading) = try {
        read()
    } catch (_: PackageManager.NameNotFoundException) {
        ComponentReading(name, "not_visible")
    } catch (_: SecurityException) {
        ComponentReading(name, "permission_denied")
    } catch (_: RuntimeException) {
        ComponentReading(name, "unavailable")
    }

    @Suppress("DEPRECATION")
    fun inventory(): Inventory {
        val known = linkedSetOf(AMAP_PACKAGE, RADIO_PACKAGE, BT_PACKAGE, "com.android.bluetooth",
            NETEASE_PACKAGE, "com.adayo.service.navi", "com.adayo.service.meterservice",
            "com.tencent.wecarspeech", "com.tencent.wecar.tts.app", "com.adayo.tai.speechadapter")
        val flags = PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS
        val scan = runCatching {
            val hints = listOf("map", "navi", "wecar", "suixing", "tai.", "tmap")
            pm.getInstalledApplications(flags).asSequence().map { it.packageName }.filter {
                (it.startsWith("com.tencent.") || it.startsWith("com.adayo.")) && hints.any(it::contains)
            }.sorted().take(48).toList()
        }
        known.addAll(scan.getOrDefault(emptyList()))
        val packages = known.map { pkg ->
            lookup(pkg) {
                val info = pm.getApplicationInfo(pkg, flags)
                val state = when {
                    info.flags and ApplicationInfo.FLAG_INSTALLED == 0 -> "retained"
                    !info.enabled -> "disabled"
                    else -> "enabled"
                }
                val version = runCatching { pm.getPackageInfo(pkg, flags).versionName }.getOrNull()
                ComponentReading(pkg, state, version)
            }
        }
        val services = listOf("com.adayo.service.meterservice" to "MeterService",
            "com.adayo.service.navi" to "NaviMidwareService").map { (pkg, cls) ->
            val name = "$pkg.$cls"
            lookup(name) {
                val info = pm.getServiceInfo(ComponentName(pkg, name), PackageManager.MATCH_DISABLED_COMPONENTS)
                ComponentReading(name, if (info.enabled && info.applicationInfo.enabled) "enabled" else "disabled")
            }
        }
        return Inventory(packages, services, when (scan.exceptionOrNull()) {
            null -> "visible_only"
            is SecurityException -> "permission_denied"
            else -> "unavailable"
        })
    }
}
