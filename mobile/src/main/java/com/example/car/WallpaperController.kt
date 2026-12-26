package com.yohuadan.bj40launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.view.View
import android.widget.ImageView
import java.util.concurrent.Executor

/** A resume or trim may cancel a background reload, never an explicit selection. */
internal class WallpaperRequests<T : Any> {
    private var generation = 0L
    var selection: T? = null
        private set

    fun select(value: T): Long {
        selection = value
        return ++generation
    }

    fun restore(): Long? = if (selection == null) ++generation else null

    fun complete(ticket: Long): Boolean {
        if (ticket != generation) return false
        cancel()
        return true
    }

    fun cancel() {
        selection = null
        generation++
    }
}

internal class WallpaperController(
    private val activity: Activity,
    private val worker: Executor,
    private val store: WallpaperStore,
    private val image: ImageView,
    private val background: AuroraBackgroundView,
    private val changed: (Int?, Boolean) -> Unit
) {
    private val requests = WallpaperRequests<Uri>()
    private var loaded: Uri? = null

    fun trim() {
        if (requests.selection == null) requests.cancel()
        loaded = null
        image.setImageDrawable(null)
    }

    fun cancel() {
        val pending = requests.selection
        requests.cancel()
        releaseUnused(pending)
    }

    fun releaseUnused(uri: Uri?) {
        if (uri == null || uri == requests.selection || uri == store.load()) return
        runCatching {
            activity.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun useBuiltIn(style: WallpaperSelection) {
        if (style == WallpaperSelection.CUSTOM) return
        cancel()
        val old = store.load()
        store.saveBuiltIn(style)
        releaseUnused(old)
        showBuiltIn(style)
        changed(null, true)
    }

    private fun showBuiltIn(style: WallpaperSelection) {
        loaded = null
        image.setImageDrawable(null)
        image.visibility = View.GONE
        background.setWallpaperActive(false)
        background.setWallpaperStyle(style)
    }

    fun restore() {
        val ticket = requests.restore() ?: return
        val style = store.loadSelection()
        if (style != WallpaperSelection.CUSTOM) return showBuiltIn(style)
        val uri = store.load() ?: return showBuiltIn(WallpaperSelection.AURORA)
        if (loaded == uri && image.drawable != null) return
        load(uri, ticket, explicit = false)
    }

    fun select(uri: Uri, flags: Int) {
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        if (flags and read == 0 || runCatching {
                activity.contentResolver.takePersistableUriPermission(uri, read)
            }.isFailure) {
            LauncherToast.show(activity, R.string.wallpaper_failed)
            return
        }
        val previous = requests.selection
        val ticket = requests.select(uri)
        releaseUnused(previous)
        load(uri, ticket, explicit = true)
    }

    private fun load(uri: Uri, ticket: Long, explicit: Boolean) {
        val width = activity.resources.displayMetrics.widthPixels
        val height = activity.resources.displayMetrics.heightPixels
        worker.execute {
            val bitmap = activity.decodeWallpaperBitmap(uri, width, height)
            val color = bitmap?.let(::wallpaperAccent)
            activity.mainExecutor.execute deliver@{
                if (!requests.complete(ticket)) return@deliver
                if (activity.isFinishing || activity.isDestroyed) {
                    if (explicit) releaseUnused(uri)
                    return@deliver
                }
                if (bitmap == null) {
                    if (explicit) {
                        releaseUnused(uri)
                        LauncherToast.show(activity, R.string.wallpaper_failed)
                        restore()
                    } else showBuiltIn(WallpaperSelection.AURORA)
                    return@deliver
                }
                if (explicit) {
                    val old = store.load()
                    store.save(uri)
                    releaseUnused(old)
                }
                loaded = uri
                image.setImageBitmap(bitmap)
                image.visibility = View.VISIBLE
                background.setWallpaperStyle(WallpaperSelection.AURORA)
                background.setWallpaperActive(true)
                changed(color, explicit)
                if (explicit) LauncherToast.show(activity, R.string.wallpaper_selected)
            }
        }
    }
}

internal fun Context.decodeWallpaperBitmap(uri: Uri, targetWidth: Int, targetHeight: Int): Bitmap? =
    runCatching {
        val source = ImageDecoder.createSource(contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val targetSize = calculateWallpaperDecodeSize(
                info.size.width,
                info.size.height,
                targetWidth,
                targetHeight
            )
            if (targetSize.first != info.size.width || targetSize.second != info.size.height) {
                decoder.setTargetSize(targetSize.first, targetSize.second)
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }.getOrNull()
