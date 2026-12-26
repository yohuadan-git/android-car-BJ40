package com.yohuadan.bj40launcher

import android.graphics.drawable.Drawable
import android.util.LruCache
import java.util.concurrent.Executor

// All cache and pending operations run on the UI thread. Only PackageManager work
// runs on the loader. Rebinding a recycled tile cannot update its new occupant.
internal class LauncherIcons(private val loader: Executor, private val ui: Executor) {
    private class Entry(val icon: Drawable?)
    private val cache = LruCache<LaunchableApp, Entry>(32)
    private val pending = mutableMapOf<LaunchableApp, MutableMap<Any, (Drawable?) -> Unit>>()

    operator fun get(app: LaunchableApp): Drawable? = cache.get(app)?.icon

    fun request(app: LaunchableApp, owner: Any, ready: (Drawable?) -> Unit) {
        cache.get(app)?.let { return ready(it.icon) }
        pending[app]?.let {
            it[owner] = ready
            return
        }
        val waiting = mutableMapOf(owner to ready)
        pending[app] = waiting
        loader.execute {
            val icon = runCatching { app.loadIcon() }.getOrNull()
            ui.execute {
                if (pending[app] === waiting) {
                    pending.remove(app)
                    cache.put(app, Entry(icon))
                    waiting.values.forEach { it(icon) }
                }
            }
        }
    }

    fun clear() {
        pending.clear()
        cache.evictAll()
    }
}
