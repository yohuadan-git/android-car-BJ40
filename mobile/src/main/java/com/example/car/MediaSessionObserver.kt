package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.Handler

/** Registration, initial read and recovery have one lifecycle on the owner's main handler. */
internal class MediaSessionObserver(
    context: Context,
    private val handler: Handler,
    private val canConnect: () -> Boolean,
    private val received: (List<MediaController>) -> Unit,
    private val disconnected: () -> Unit
) {
    private val manager by lazy { context.getSystemService(MediaSessionManager::class.java) }
    private val component = ComponentName(context, MediaNotificationListener::class.java)
    private var listener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val reconnect = MediaReconnect()
    private val retry = Runnable { refresh() }

    fun refresh() = update(null)

    private fun update(snapshot: List<MediaController>?) {
        handler.removeCallbacks(retry)
        if (!canConnect()) return stop()
        runCatching {
            if (listener == null) {
                val registration = object : MediaSessionManager.OnActiveSessionsChangedListener {
                    override fun onActiveSessionsChanged(controllers: MutableList<MediaController>?) {
                        if (listener === this) update(controllers.orEmpty())
                    }
                }
                listener = registration
                manager.addOnActiveSessionsChangedListener(registration, component, handler)
            }
            // An empty snapshot is normal between tracks. A failed query requires a new subscription.
            received(snapshot ?: manager.getActiveSessions(component))
            reconnect.reset()
        }.onFailure {
            detach()
            if (canConnect()) reconnect.nextDelay()?.let { handler.postDelayed(retry, it) }
        }
    }

    fun stop() {
        handler.removeCallbacks(retry)
        reconnect.reset()
        detach()
    }

    private fun detach() {
        val old = listener
        listener = null
        if (old != null) runCatching { manager.removeOnActiveSessionsChangedListener(old) }
        disconnected()
    }
}
