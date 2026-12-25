package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.ForkJoinPool
import kotlin.math.roundToInt

// Decode to the card's bounding box, including portrait images and panoramas.
internal fun vehiclePhotoSize(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val scale = minOf(1.0, 1080.0 / width, 540.0 / height)
    return (width * scale).roundToInt().coerceAtLeast(1) to
        (height * scale).roundToInt().coerceAtLeast(1)
}

internal fun Context.vehiclePhotoVersion(): Long {
    if (!CarPlatform.universal) return 0
    val prefs = platformPrefs()
    return if (prefs.getBoolean("photo_hidden", false)) 0 else prefs.getLong("photo", 0)
}

internal fun Context.vehiclePhotoFile(): File = if (platformPrefs().getBoolean("photo_private", false))
    File(noBackupFilesDir, "vehicle-photo.img") else vehicleFile()

internal fun decodeVehiclePhoto(source: ImageDecoder.Source): Bitmap =
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val (width, height) = vehiclePhotoSize(info.size.width, info.size.height)
        decoder.setTargetSize(width, height)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setOnPartialImageListener { false }
    }

// Only publish a complete local copy. An obsolete decode cannot overwrite a newer
// request or reactivate a photo after the driver switches to a built-in model.
internal object VehiclePhotos {
    private var request = 0L

    @Synchronized fun begin(): Long = ++request

    @Synchronized fun current(ticket: Long) = ticket == request

    @Synchronized fun cancel(ticket: Long) {
        if (request == ticket) request++
    }

    @Synchronized fun display(context: Context, enabled: Boolean) {
        request++
        val prefs = context.platformPrefs()
        if (prefs.contains("photo")) prefs.edit().putBoolean("photo_hidden", !enabled).apply()
    }

    fun save(context: Context, uri: Uri, ticket: Long): Boolean = runCatching {
        require(uri.scheme == "content")
        save(context, ImageDecoder.createSource(context.contentResolver, uri), ticket)
    }.getOrDefault(false)

    fun save(context: Context, source: ImageDecoder.Source, ticket: Long): Boolean = runCatching {
        val dir = context.noBackupFilesDir
        val temp = File.createTempFile("vehicle-", ".tmp", dir)
        try {
            val bitmap = decodeVehiclePhoto(source)
            try {
                val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                temp.outputStream().buffered().use { check(bitmap.compress(format, 90, it)) }
            } finally {
                bitmap.recycle()
            }
            synchronized(this) {
                if (ticket != request) return false
                val prefs = context.platformPrefs()
                val version = maxOf(System.currentTimeMillis(), prefs.getLong("photo", 0) + 1)
                check(temp.renameTo(File(dir, "vehicle-photo.img")))
                prefs.edit().putLong("photo", version).putBoolean("photo_private", true)
                    .remove("photo_hidden").apply()
            }
            context.vehicleFile().delete()
        } finally {
            temp.delete()
        }
    }.isSuccess

    @Synchronized fun remove(context: Context, executor: Executor = ForkJoinPool.commonPool()) {
        request++
        val app = context.applicationContext
        app.platformPrefs().edit().remove("photo").remove("photo_hidden").remove("photo_private").remove("photo_fill").apply()
        executor.execute {
            synchronized(this) {
                if (!app.platformPrefs().contains("photo")) {
                    File(app.noBackupFilesDir, "vehicle-photo.img").delete()
                    app.vehicleFile().delete()
                }
            }
        }
    }
}
