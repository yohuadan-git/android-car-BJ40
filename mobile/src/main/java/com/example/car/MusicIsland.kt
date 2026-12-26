package com.yohuadan.bj40launcher

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/** The notification listener owns this controller only while the launcher is off screen. */
internal class MusicIsland(
    private val service: MediaNotificationListener,
    private var previous: String?,
    private val knownPlayers: Set<String>
) {
    private val manager = service.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(service, MediaNotificationListener::class.java)
    private val apps = MusicAppStore(service)
    private val handler = Handler(Looper.getMainLooper())
    private val settings = IslandSettings(service)
    private val profile = DesktopProfile.load(service)
    private val options = settings.read()
    private var skin = options.active(profile.lighting).skin
    private var overlay: IslandWindow? = null
    private val window get() = overlay ?: IslandWindow(service, profile, ::command, ::resize, ::restartIdleTimer)
        .also { overlay = it }
    private val visibility = IslandVisibility(service, settings.rule) { allowed ->
        if (!allowed) {
            resetInteraction()
            hide(keepWatchingApps = state?.state == PlaybackState.STATE_PLAYING && !awaitingPlayer)
        } else scheduleRefresh()
    }

    private var running = false
    private var watching = false
    private var players = emptyList<MediaController>()
    private var selected: MediaController? = null
    private var state: PlaybackState? = null
    private var length = 0L
    private var lyrics: LyricsContent? = null
    private var fallback = ""
    private var artId: Int? = null
    private var thumbnail: Bitmap? = null
    private var paused = false
    private var awaitingPlayer = false
    private val collapse = Runnable { finishInteraction() }

    private fun finishInteraction() {
        val remaining = expandedUntil - SystemClock.uptimeMillis()
        if (remaining > 0) handler.postDelayed(collapse, remaining)
        else if (awaitingPlayer) hide() else resize(false)
    }
    private val transitionTimeout = Runnable {
        if (awaitingPlayer && !window.expanded) hide()
    }
    private val pauseTimeout = Runnable { hide() }
    private val tick = Runnable { render() }
    private val reconnect = MediaReconnect()
    private val retry = Runnable { resumeWatching() }
    private val refresh = Runnable { if (watching) choose() }
    private val notification: () -> Unit = { scheduleRefresh() }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener {
        if (watching) watch(it.orEmpty())
    }
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = scheduleRefresh()
        override fun onPlaybackStateChanged(state: PlaybackState?) = scheduleRefresh()
        override fun onExtrasChanged(extras: android.os.Bundle?) = scheduleRefresh()
        override fun onSessionDestroyed() {
            if (watching) watch(runCatching { manager.getActiveSessions(component) }.getOrDefault(emptyList()))
        }
    }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                resetInteraction()
                reconnect.reset()
                suspendWatching()
            } else if (intent.action == Intent.ACTION_TIME_TICK || intent.action == Intent.ACTION_TIME_CHANGED ||
                intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
                if (watching && options.active(profile.lighting).skin != skin) scheduleRefresh()
            } else resumeWatching()
        }
    }

    fun start() {
        if (service.overlayGrant() != true) return
        running = true
        service.registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            if (options.automatic) {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
        })
        resumeWatching()
    }

    private fun resumeWatching() {
        if (!running || watching || !service.getSystemService(PowerManager::class.java).isInteractive ||
            service.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        handler.removeCallbacks(retry)
        watching = true
        MediaNotificationListener.addObserver(notification)
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessions, component, handler)
            watch(manager.getActiveSessions(component))
            reconnect.reset()
        }.onFailure {
            suspendWatching()
            if (CarPlatform.universal && running && service.notificationGrant() == true) {
                reconnect.nextDelay()?.let { handler.postDelayed(retry, it) }
            }
        }
    }

    private fun watch(list: List<MediaController>) {
        players.forEach { it.unregisterCallback(callback) }
        players = if (apps.follow) list else list.filter { it.packageName == apps.selectedPackage() }
        players.forEach { it.registerCallback(callback, handler) }
        scheduleRefresh()
    }

    private fun scheduleRefresh() {
        if (!watching) return
        handler.removeCallbacks(refresh)
        handler.post(refresh)
    }

    private fun choose() {
        val locked = apps.selectedPackage()
        val follow = apps.follow
        val candidates = players.map { it.candidate(locked, follow) { it.packageName in knownPlayers } }
        val player = choosePlayer(candidates, locked, follow, previous)?.let(players::get)
        val keepOpen = expandedUntil > SystemClock.uptimeMillis()
        selected = player
        val playback = player?.playbackState
        val playing = playback?.state == PlaybackState.STATE_PLAYING
        if (player == null || playback == null || (!playing && playback.state != PlaybackState.STATE_PAUSED)) {
            if (overlay?.visible != true) {
                visibility.stop()
                return
            }
            // Retain the same window through external skips, including a temporary session gap.
            // Repeated buffering callbacks must not extend the grace period indefinitely.
            if (!awaitingPlayer && !keepOpen) {
                handler.postDelayed(transitionTimeout, TRACK_CHANGE_GRACE_MS)
            }
            awaitingPlayer = true
            handler.removeCallbacks(tick)
            return
        }
        handler.removeCallbacks(transitionTimeout)
        awaitingPlayer = false
        if (!playing && overlay?.visible != true && !keepOpen) return hide()
        visibility.start()
        if (!visibility.allowed) return
        val activeSkin = if (options.automatic) options.active(profile.lighting).skin else options.skin
        if (activeSkin != skin) {
            skin = activeSkin
            overlay?.hide()
            overlay = null
        }
        MediaNotificationListener.setObservedPackage(player.packageName)
        previous = player.packageName
        if (playing || keepOpen) handler.removeCallbacks(pauseTimeout)
        else if (!paused) handler.postDelayed(pauseTimeout, 5000)
        paused = !playing
        state = playback
        val metadata = player.metadata
        val title = metadata?.description?.title?.toString().orEmpty()
            .ifBlank { service.getString(R.string.media_unknown_title) }
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.description?.subtitle?.toString().orEmpty()
        fallback = if (artist.isBlank()) title else "$title · $artist"
        length = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        lyrics = findLyrics(player)
        val art = metadata?.description?.iconBitmap
        if (artId != art?.generationId) {
            artId = art?.generationId
            thumbnail = if (art != null && maxOf(art.width, art.height) > 128) {
                val scale = 128f / maxOf(art.width, art.height)
                Bitmap.createScaledBitmap(art, (art.width * scale).toInt().coerceAtLeast(1),
                    (art.height * scale).toInt().coerceAtLeast(1), true)
            } else art
        }
        window.bind(title, artist, thumbnail, playing, transportActions(playback.actions))
        show(keepOpen)
        if (keepOpen) {
            handler.removeCallbacks(collapse)
            handler.postAtTime(collapse, expandedUntil)
        }
    }

    private fun show(open: Boolean) {
        if (!watching || !visibility.allowed || service.overlayGrant() != true) return hide()
        runCatching { window.show(open) }.onFailure {
            hide()
            LauncherToast.show(service, R.string.island_blocked)
            return
        }
        render()
    }

    private fun render() {
        handler.removeCallbacks(tick)
        val playback = state ?: return
        val playing = playback.state == PlaybackState.STATE_PLAYING
        val speed = if (playing) playback.playbackSpeed else 0f
        val elapsed = if (playback.lastPositionUpdateTime > 0)
            SystemClock.elapsedRealtime() - playback.lastPositionUpdateTime else 0L
        val position = clampMediaPosition(playback.position + (elapsed * speed).toLong(), length)
        val lines = lyrics?.timedLines.orEmpty()
        val index = activeTimedLyricIndex(lines, position)
        val line = if (lines.isEmpty()) lyrics?.text?.trim()?.substringBefore('\n') else lines.getOrNull(index)?.text
        window.update(line?.takeIf { it.isNotBlank() } ?: fallback, position, length)
        if (speed <= 0f || playback.lastPositionUpdateTime <= 0L) return
        val delay = islandTickDelay(position, length, speed, lines.getOrNull(index + 1)?.timeMs, window.expanded)
        if (delay != null) handler.postDelayed(tick, delay)
    }

    private fun restartIdleTimer() {
        if (!watching || !window.expanded) return
        handler.removeCallbacks(pauseTimeout)
        handler.removeCallbacks(collapse)
        expandedUntil = SystemClock.uptimeMillis() + window.delayMs
        handler.postAtTime(collapse, expandedUntil)
    }

    private fun resize(open: Boolean) {
        handler.removeCallbacks(collapse)
        if (!watching || !window.visible) return
        handler.removeCallbacks(pauseTimeout)
        if (!open) resetInteraction()
        if (!open && awaitingPlayer) return hide()
        show(open)
        if (open) restartIdleTimer()
        else if (paused) handler.postDelayed(pauseTimeout, 5000)
    }

    private fun command(action: Long) {
        restartIdleTimer()
        val player = selected ?: return
        val transport = player.transportControls
        when (action) {
            PlaybackState.ACTION_SKIP_TO_PREVIOUS -> transport.skipToPrevious()
            PlaybackState.ACTION_SKIP_TO_NEXT -> transport.skipToNext()
            PlaybackState.ACTION_PLAY_PAUSE -> {
                if (player.playbackState?.state == PlaybackState.STATE_PLAYING) transport.pause()
                else transport.play()
            }
        }
    }

    private fun hide(keepWatchingApps: Boolean = false) {
        handler.removeCallbacks(transitionTimeout)
        if (!keepWatchingApps) visibility.stop()
        if (selected == null) MediaNotificationListener.setObservedPackage(null)
        handler.removeCallbacks(tick)
        handler.removeCallbacks(collapse)
        handler.removeCallbacks(pauseTimeout)
        paused = false
        awaitingPlayer = false
        state = null
        lyrics = null
        artId = null
        thumbnail = null
        overlay?.hide()
    }

    private fun suspendWatching() {
        watching = false
        MediaNotificationListener.removeObserver(notification)
        runCatching { manager.removeOnActiveSessionsChangedListener(sessions) }
        players.forEach { it.unregisterCallback(callback) }
        players = emptyList()
        selected = null
        MediaNotificationListener.setObservedPackage(null)
        handler.removeCallbacksAndMessages(null)
        hide()
    }

    companion object {
        // A replacement listener in the same process inherits only the remaining idle interval.
        private var expandedUntil = 0L

        fun resetInteraction() {
            expandedUntil = 0L
        }
    }

    fun stop() {
        if (!running) return
        running = false
        service.unregisterReceiver(screen)
        suspendWatching()
    }
}

internal fun islandTickDelay(position: Long, length: Long, speed: Float, next: Long?, open: Boolean): Long? {
    if (speed <= 0f || (length > 0 && position >= length)) return null
    val lyric = next?.let { ((it - position) / speed).toLong().coerceAtLeast(32L) }
    return if (open) minOf(1000L, lyric ?: 1000L) else lyric
}
