package com.yohuadan.bj40launcher

import android.app.Activity
import android.app.ActivityManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.TextView

/** Only active while the launcher is visible. No hardware polling or overlay window. */
internal class DesktopStatus(private val activity: Activity) {
    private val handler = Handler(Looper.getMainLooper())
    private val network = activity.getSystemService(ConnectivityManager::class.java)
    private val audio = activity.getSystemService(AudioManager::class.java)
    private var wifi: Boolean? = null
    private var bluetooth: Boolean? = null
    private var volume = -1
    private var running = false
    private var lastSong: String? = null
    var motion = true
    val banner = TextView(activity).apply {
        visibility = View.GONE
        gravity = Gravity.CENTER
        textSize = 19f
        setTextColor(Color.WHITE)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        setPadding(26, 0, 26, 0)
        background = GradientDrawable().apply {
            cornerRadius = 60f
            setColor(0xf506101d.toInt())
            setStroke(1, 0x8859baff.toInt())
        }
        isClickable = true
        setOnClickListener { clear() }
    }
    private val hide = Runnable {
        if (motion) banner.animate().alpha(0f).setDuration(160).withEndAction { clear() }.start()
        else clear()
    }

    fun clear() {
        handler.removeCallbacks(hide)
        banner.animate().cancel()
        banner.visibility = View.GONE
    }

    fun display(text: String) {
        if (!running || !activity.hasWindowFocus() || !banner.isAttachedToWindow) return
        clear()
        banner.text = text
        banner.visibility = View.VISIBLE
        banner.alpha = if (motion) 0.4f else 1f
        banner.translationY = if (motion) -22f else 0f
        if (motion) banner.animate().alpha(1f).translationY(0f).setDuration(160).start()
        handler.postDelayed(hide, 2600L)
    }

    fun song(name: String, notify: Boolean) {
        if (notify && lastSong != name) display(activity.getString(R.string.status_track, name))
        lastSong = name
    }

    private fun wifiActive() = runCatching {
        network.getNetworkCapabilities(network.activeNetwork)
            ?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }.getOrNull()

    private fun bluetoothActive() = runCatching {
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        }
    }.getOrNull()

    private val outputs = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
        private fun refresh() {
            if (!running) return
            val next = bluetoothActive()
            changed(R.string.status_bt, bluetooth, next)
            bluetooth = next
        }
    }

    private fun label(value: Boolean?) = activity.getString(when (value) {
        true -> R.string.status_on
        false -> R.string.status_off
        null -> R.string.status_unknown
    })

    private fun changed(key: Int, old: Boolean?, new: Boolean?) {
        if (old != new) display(activity.getString(R.string.status_event, activity.getString(key), label(new)))
    }

    private val connection = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh()
        override fun onLost(network: Network) = refresh()
        private fun refresh() {
            if (!running) return
            val next = wifiActive()
            changed(R.string.status_wifi, wifi, next)
            wifi = next
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_MEDIA_MOUNTED -> display(context.getString(R.string.status_usb_added))
                Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_REMOVED ->
                    display(context.getString(R.string.status_usb_removed))
            }
        }
    }

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            if (!running) return
            val next = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (next != volume) {
                volume = next
                display(activity.getString(R.string.status_volume, next, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)))
            }
        }
    }

    fun monitor(enabled: Boolean) {
        if (running == enabled) return
        running = enabled
        if (!enabled) {
            clear()
            runCatching { activity.unregisterReceiver(receiver) }
            runCatching { network.unregisterNetworkCallback(connection) }
            audio.unregisterAudioDeviceCallback(outputs)
            activity.contentResolver.unregisterContentObserver(observer)
            return
        }
        wifi = wifiActive()
        bluetooth = bluetoothActive()
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        runCatching { network.registerDefaultNetworkCallback(connection, handler) }
        runCatching {
            activity.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        }
        runCatching { audio.registerAudioDeviceCallback(outputs, handler) }
        runCatching {
            activity.registerReceiver(receiver, IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_REMOVED)
                addDataScheme("file")
            })
        }
    }

    fun snapshot(): List<Pair<Int, String>> {
        fun capacity(free: Long, total: Long) = activity.getString(R.string.status_bytes,
            Formatter.formatFileSize(activity, free), Formatter.formatFileSize(activity, total))
        val ram = ActivityManager.MemoryInfo()
        activity.getSystemService(ActivityManager::class.java).getMemoryInfo(ram)
        val disk = StatFs(activity.filesDir.path)
        val minutes = SystemClock.elapsedRealtime() / 60000
        return listOf(
            R.string.status_memory to capacity(ram.availMem, ram.totalMem),
            R.string.status_storage to capacity(disk.availableBytes, disk.totalBytes),
            R.string.status_wifi to label(wifiActive()),
            R.string.status_bt to label(bluetoothActive()),
            R.string.status_uptime to activity.getString(R.string.status_time, minutes / 60, minutes % 60)
        )
    }
}
