package com.yohuadan.bj40launcher

import android.app.AppOpsManager
import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.CopyOnWriteArraySet

/**
 * 为 MediaSessionManager 提供通知读取授权入口。
 *
 * 主音乐状态仍通过 MediaSession API 获取；仅为用户已选音乐包保留通知文本，
 * 在音乐应用没有公开歌词元数据时作为本地回退。
 */
class MediaNotificationListener : NotificationListenerService() {
    private var island: MusicIsland? = null

    private var monitoringOverlay = false
    private val overlayChanged = AppOpsManager.OnOpChangedListener { _, changedPackage ->
        if (changedPackage == packageName) mainExecutor.execute {
            if (activeInstance === this && monitoringOverlay) updateIsland()
        }
    }

    private fun monitorOverlay(enable: Boolean) {
        if (!CarPlatform.universal || monitoringOverlay == enable) return
        val ops = getSystemService(AppOpsManager::class.java) ?: return
        // Some head units omit this callback. Keep checking the grant before each show.
        runCatching {
            if (enable) ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, overlayChanged)
            else ops.stopWatchingMode(overlayChanged)
        }.onSuccess { monitoringOverlay = enable }
    }

    private fun updateIsland() {
        val enabled = !launcherOnScreen && IslandSettings(this).enabled
        monitorOverlay(enabled)
        if (!enabled || (CarPlatform.universal && overlayGrant() != true)) {
            island?.stop()
            island = null
        } else if (island == null) {
            island = MusicIsland(this, lastSource, knownPlayers).also { it.start() }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        connectionObservers.forEach { it() }
        updateIsland()
        refreshSelectedNotification()
    }

    override fun onListenerDisconnected() {
        monitorOverlay(false)
        island?.stop()
        island = null
        clearConnection()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(notification: StatusBarNotification?) {
        notification ?: return
        if (notification.packageName != observedPackage) return
        refreshSelectedNotification(extraSnapshot = notification.toSnapshot())
    }

    override fun onNotificationRemoved(notification: StatusBarNotification?) {
        val removedKey = notification?.key ?: return
        if (notificationSnapshot?.key != removedKey) return
        refreshSelectedNotification(excludedKey = removedKey)
    }

    private fun refreshSelectedNotification(
        excludedKey: String? = null,
        extraSnapshot: MediaNotificationSnapshot? = null
    ) {
        val packageName = observedPackage ?: return
        val activeSnapshots = runCatching {
            activeNotifications
                .asSequence()
                .filter { it.packageName == packageName }
                .filterNot { it.key == excludedKey }
                .map { it.toSnapshot() }
                .toList()
        }.getOrDefault(emptyList())
        val snapshots = (activeSnapshots + listOfNotNull(extraSnapshot))
            .filterNot { it.key == excludedKey }
            .distinctBy(MediaNotificationSnapshot::key)
        val next = selectMediaNotificationSnapshot(snapshots, packageName)
        if (next == notificationSnapshot) return
        notificationSnapshot = next
        notifyObservers()
    }

    private fun StatusBarNotification.toSnapshot(): MediaNotificationSnapshot {
        val extras = notification.extras
        val candidates = buildList {
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.let(::add)
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.takeIf { it.isNotEmpty() }
                ?.joinToString("\n")
                ?.let(::add)
            extras.getCharSequence(Notification.EXTRA_TEXT)?.let(::add)
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.let(::add)
        }.filter { it.isNotBlank() }.distinct()
        return MediaNotificationSnapshot(
            key = key,
            packageName = packageName,
            candidates = candidates,
            postTime = postTime,
            isMediaNotification = notification.category == Notification.CATEGORY_TRANSPORT ||
                extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        )
    }

    override fun onDestroy() {
        monitorOverlay(false)
        island?.stop()
        island = null
        clearConnection()
        super.onDestroy()
    }

    private fun clearConnection() {
        if (activeInstance !== this) return
        activeInstance = null
        notificationSnapshot = null
        connectionObservers.forEach { it() }
        notifyObservers()
    }

    companion object {
        private var launcherOnScreen = false
        private var lastSource: String? = null
        private var knownPlayers = emptySet<String>()

        internal fun launcherVisible(visible: Boolean, source: String? = null, packages: Set<String> = emptySet()) {
            if (visible) MusicIsland.resetInteraction()
            launcherOnScreen = visible
            lastSource = source
            knownPlayers = packages
            activeInstance?.updateIsland()
        }

        @Volatile
        private var observedPackage: String? = null

        @Volatile
        private var notificationSnapshot: MediaNotificationSnapshot? = null

        @Volatile
        private var activeInstance: MediaNotificationListener? = null

        private val observers = CopyOnWriteArraySet<() -> Unit>()
        private val connectionObservers = CopyOnWriteArraySet<() -> Unit>()

        internal fun addConnectionObserver(observer: () -> Unit) {
            connectionObservers.add(observer)
        }

        internal fun removeConnectionObserver(observer: () -> Unit) {
            connectionObservers.remove(observer)
        }

        internal fun setObservedPackage(packageName: String?) {
            if (observedPackage == packageName) return
            notificationSnapshot = null
            observedPackage = packageName
            activeInstance?.refreshSelectedNotification()
        }

        internal fun lyricCandidates(packageName: String): List<CharSequence> =
            notificationSnapshot
                ?.takeIf { it.packageName == packageName }
                ?.candidates
                .orEmpty()

        internal fun addObserver(observer: () -> Unit) {
            observers.add(observer)
        }

        internal fun removeObserver(observer: () -> Unit) {
            observers.remove(observer)
        }

        private fun notifyObservers() {
            observers.forEach { it.invoke() }
        }
    }
}
