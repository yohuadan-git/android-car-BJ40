package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

internal class MusicScene(context: Context, private val loader: Executor) : View(context) {
    private var theme = MusicTheme.WILDERNESS
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val clip = Path()
    private val target = RectF()
    private val crop = Rect()
    private var contentScale = 1f
    private var contentLeft = 0f
    private var contentTop = 0f

    fun setContentTransform(scale: Float, left: Float, top: Float) {
        if (contentScale == scale && contentLeft == left && contentTop == top) return
        contentScale = scale
        contentLeft = left
        contentTop = top
        updateZoomPivot()
        invalidate()
    }

    private fun updateZoomPivot() {
        pivotX = contentLeft + contentScale * (if (theme == MusicTheme.OCEAN) 392f else 870f)
        pivotY = contentTop
    }

    private var wallpaper: Bitmap? = null
    private var artwork: Bitmap? = null
    private var defaults = emptyList<Bitmap>()
    @Volatile private var generation = 0
    private var options = CabinOptions()
    var compactGallery = false
    private var customPhoto: Bitmap? = null
    private var albumPhoto: Bitmap? = null
    private var previousPhoto: Bitmap? = null
    private var transitionTime = 0L

    fun release() {
        generation++
        artwork = null
        albumPhoto = null
        customPhoto = null
        wallpaper = null
        previousPhoto = null
        defaults = emptyList()
        neighbors = emptyList()
        animate().cancel()
    }

    private fun prepareAlbum() {
        val cover = artwork
        if (cover == null || options[Option.BACKGROUND] != 2) {
            albumPhoto = null
            return
        }
        val token = generation
        val targetSize = when (options[Option.BLUR]) { 0 -> 256; 1 -> 32; else -> 10 }
        loader.execute {
            if (token != generation) return@execute
            val photo = runCatching {
                val ratio = min(1f, targetSize.toFloat() / max(cover.width, cover.height))
                Bitmap.createScaledBitmap(cover, max(1, (cover.width * ratio).toInt()),
                    max(1, (cover.height * ratio).toInt()), true)
            }.getOrNull()
            post {
                if (token == generation && artwork === cover) {
                    albumPhoto = photo
                    invalidate()
                }
            }
        }
    }
    private var galleryStart = 0L
    private var spinning = false
    private var armPosition = 0f
    private var armTarget = 0f
    private var armChanged = 0L
    private var peakHoldUntil = 0L
    private var started = 0L
    private var angle = 0f
    private var peak = 0f
    private var level = 0f
    var neighbors: List<Bitmap?> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    private val groove = SweepGradient(392f, 264f, intArrayOf(
        0xff0a0808.toInt(), 0xff312827.toInt(), 0xff080607.toInt(), 0xff161213.toInt(),
        0xff080709.toInt(), 0xff493120.toInt(), 0xff0b0908.toInt(), 0xff0a0808.toInt()
    ), null)
    private val metal = LinearGradient(0f, 120f, 0f, 412f, intArrayOf(
        -1, 0xff61554a.toInt(), 0xffd6cabe.toInt(), 0xff392e26.toInt(), -1
    ), null, Shader.TileMode.CLAMP)
    private val light = LinearGradient(0f, 139f, 0f, 390f, intArrayOf(
        0xff85441d.toInt(), 0xffffd590.toInt(), 0xffffedbc.toInt(), 0xffd69a50.toInt()
    ), floatArrayOf(0f, 0.2f, 0.76f, 1f), Shader.TileMode.CLAMP)
    private val baseShade = LinearGradient(0f, 0f, 0f, 720f,
        intArrayOf(0x50000000, 0x11000000, 0x2a000000, 0x99000000.toInt()),
        floatArrayOf(0f, 0.25f, 0.65f, 1f), Shader.TileMode.CLAMP)
    private val lakeTint = RadialGradient(400f, 140f, 1140f, 0xff2878a4.toInt(),
        0xff051932.toInt(), Shader.TileMode.CLAMP)
    private var tint: Shader = lakeTint
    private val galleryLight = RadialGradient(870f, 155f, 810f, 0xff288578.toInt(),
        0xff011b1a.toInt(), Shader.TileMode.CLAMP)
    private val amber = RadialGradient(260f, 140f, 750f, 0xff955224.toInt(),
        0xff100d0c.toInt(), Shader.TileMode.CLAMP)
    private val chassis = LinearGradient(0f, 0f, 0f, 720f, intArrayOf(
        0xff504941.toInt(), 0xff201e1c.toInt(), 0xff3a3531.toInt(), 0xff141312.toInt()
    ), null, Shader.TileMode.CLAMP)
    private val arm = Path().apply {
        moveTo(680f, 77f)
        cubicTo(614f, 140f, 658f, 272f, 538f, 367f)
    }
    private val labels = listOf("-20", "-10", "-7", "-5", "-3", "-1", "0", "+1", "+3")

    fun select(value: MusicTheme, preferences: CabinOptions) {
        previousPhoto = if (preferences.motion && isShown) customPhoto ?: wallpaper else null
        transitionTime = SystemClock.uptimeMillis()
        options = preferences
        compactGallery = false
        theme = value
        updateZoomPivot()
        neighbors = emptyList()
        val token = ++generation
        prepareAlbum()
        val covers = when (value) {
            MusicTheme.GALLERY, MusicTheme.OCEAN -> listOf(R.drawable.cover_lake_0)
            MusicTheme.VINYL -> listOf(R.drawable.cover_wilderness_0)
            else -> emptyList()
        }
        val custom = options[Option.BACKGROUND] == 1
        if (!custom && value.wallpaper == 0) {
            wallpaper = null
            customPhoto = null
        }
        if (covers.isEmpty()) defaults = emptyList()
        if (value.wallpaper != 0 || covers.isNotEmpty() || custom) {
            loader.execute {
                if (token != generation) return@execute
                val decode = BitmapFactory.Options().apply {
                    inSampleSize = when (preferences[Option.BLUR]) { 1 -> 16; 2 -> 64; else -> 1 }
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val photo = if (custom) BitmapFactory.decodeFile(
                    java.io.File(context.filesDir, "music-photo.jpg").path, decode
                ) else null
                val bg = if (value.wallpaper == 0 || photo != null) null else
                    BitmapFactory.decodeResource(resources, value.wallpaper, decode)
                val images = covers.map { BitmapFactory.decodeResource(resources, it) }
                post {
                    if (token == generation) {
                        transitionTime = SystemClock.uptimeMillis()
                        wallpaper = bg
                        customPhoto = photo
                        defaults = images
                        invalidate()
                    }
                }
            }
        }
        invalidate()
    }

    private fun Bitmap.sameAsSizeAndGeneration(other: Bitmap) =
        generationId == other.generationId && width == other.width && height == other.height

    fun cover(bitmap: Bitmap?) {
        if (artwork === bitmap || bitmap != null && artwork?.sameAsSizeAndGeneration(bitmap) == true) return
        if (theme == MusicTheme.GALLERY && spinning) galleryStart = SystemClock.uptimeMillis()
        artwork = bitmap
        albumPhoto = null
        prepareAlbum()
        tint = lakeTint
        if (bitmap != null && bitmap.config != Bitmap.Config.HARDWARE) {
            val sample = bitmap.getPixel(bitmap.width / 2, bitmap.height / 3)
            val hsv = FloatArray(3)
            Color.colorToHSV(sample, hsv)
            hsv[1] = hsv[1].coerceIn(0.38f, 0.8f)
            hsv[2] = 0.54f
            tint = RadialGradient(390f, 135f, 1280f, Color.HSVToColor(hsv),
                0xff061327.toInt(), Shader.TileMode.CLAMP)
        }
        invalidate()
    }

    fun animatePlayback(enabled: Boolean, animateArm: Boolean = false) {
        val target = if (enabled) 1f else 0f
        if (theme == MusicTheme.VINYL && animateArm) {
            if (target != armTarget) {
                armPosition = armFraction()
                armTarget = target
                armChanged = SystemClock.uptimeMillis()
                invalidate()
            }
        } else {
            armPosition = target
            armTarget = target
        }
        if (enabled == spinning) return
        if (spinning) angle = rotationAngle()
        spinning = enabled
        started = SystemClock.uptimeMillis()
        if (!enabled) {
            level = 0f
            peak = 0f
        }
        invalidate()
    }

    private fun armFraction(): Float {
        val t = ((SystemClock.uptimeMillis() - armChanged) / 480f).coerceIn(0f, 1f)
        return armPosition + (armTarget - armPosition) * t * t * (3f - 2f * t)
    }

    private fun rotationAngle() = if (!spinning) angle else
        (angle + (SystemClock.uptimeMillis() - started) * when (options[Option.SPIN]) { 1 -> 0.009f; 2 -> 0.032f; else -> 0.018f }) % 360f

    // Output mix provides a mono waveform. Display short-term average and peak, not simulated stereo.
    fun waveform(data: ByteArray) {
        if (!spinning || data.isEmpty()) return
        val gain = when (options[Option.GAIN]) { 1 -> 0.6f; 2 -> 1.6f; else -> 1f }
        var high = 0f
        var sum = 0f
        for (i in data.indices) {
            val sample = (abs((data[i].toInt() and 255) - 128) * gain / 128f).coerceAtMost(1f)
            high = max(high, sample)
            sum += sample
        }
        val now = SystemClock.uptimeMillis()
        if (high >= peak) {
            peak = high
            peakHoldUntil = now + 290
        } else if (now >= peakHoldUntil) {
            peak = max(high, peak * 0.84f)
        }
        level = (level * 0.6f + sum / data.size * 0.9f).coerceAtMost(1f)
        invalidate()
    }

    private fun Canvas.fill(shader: Shader) {
        save()
        scale(this@MusicScene.width / 1740f, this@MusicScene.height / 720f)
        paint.shader = shader
        drawRect(0f, 0f, 1740f, 720f, paint)
        paint.shader = null
        restore()
    }

    // Let the canvas clip the overflow. No resampled bitmap or per-frame allocation.
    private fun Canvas.drawBackground(image: Bitmap) {
        val w = this@MusicScene.width.toFloat()
        val h = this@MusicScene.height.toFloat()
        val scale = max(w / image.width, h / image.height)
        val left = (w - image.width * scale) / 2f
        val top = (h - image.height * scale) / 2f
        target.set(left, top, w - left, h - top)
        drawBitmap(image, null, target, paint)
    }

    override fun onDraw(canvas: Canvas) = with(canvas) {
        drawColor(Color.BLACK)
        paint.color = Color.WHITE
        val photo = customPhoto ?: albumPhoto ?: wallpaper
        if (photo != null) {
            drawBackground(photo)
            fill(baseShade)
            if (photo !== wallpaper) drawColor(0x60000000)
        } else {
            when (theme) {
                MusicTheme.OCEAN -> fill(tint)
                MusicTheme.GALLERY -> fill(galleryLight)
                MusicTheme.VINYL -> fill(amber)
                MusicTheme.HIFI -> fill(chassis)
                MusicTheme.NIGHT -> Unit
                else -> fill(lakeTint)
            }
        }
        previousPhoto?.let { old ->
            val remaining = 220 - (SystemClock.uptimeMillis() - transitionTime)
            if (remaining > 0) {
                paint.alpha = (remaining * 255 / 220).toInt()
                drawBackground(old)
                paint.alpha = 255
                postInvalidateDelayed(40L)
            } else previousPhoto = null
        }
        when (options[Option.BRIGHT]) {
            1 -> drawColor(0x40000000)
            2 -> drawColor(0x80000000.toInt())
        }
        if (theme == MusicTheme.HIFI) {
            paint.color = 0x0fffffff
            for (row in 0..this@MusicScene.height step 4) {
                drawLine(0f, row.toFloat(), this@MusicScene.width.toFloat(), row.toFloat(), paint)
            }
        }
        save()
        translate(contentLeft, contentTop)
        scale(contentScale, contentScale)
        when (theme) {
            MusicTheme.OCEAN -> {
                drawCover(artwork ?: defaults.firstOrNull(), 202f, 55f, 380f, 36f)
            }
            MusicTheme.GALLERY -> {
                save()
                if (compactGallery) scale(0.43f, 0.43f, 870f, 0f)
                val t = ((SystemClock.uptimeMillis() - galleryStart) / 340f).coerceIn(0f, 1f)
                if (spinning && t < 1f) {
                    translate(130f * (1f - t) * (1f - t), 0f)
                    postInvalidateDelayed(32L)
                }
                for (i in 0..3) {
                    val side = if (i < 2) -1 else 1
                    val outer = i == 0 || i == 3
                    val size = if (outer) 232f else 306f
                    val x = 870f + side * (if (outer) 534 else 316)
                    save()
                    translate(x, 245f)
                    skew(0f, -0.115f * side)
                    scale(0.9f, 1f)
                    drawCover(neighbors.getOrNull(i),
                        -size / 2, -size / 2, size, 5f, if (outer) 155 else 218)
                    restore()
                }
                drawCover(artwork ?: defaults.firstOrNull(), 687f, 57f, 366f, 7f)
                restore()
            }
            MusicTheme.VINYL -> {
                vinyl()
                if (spinning) postInvalidateDelayed(50L)
            }
            MusicTheme.HIFI -> {
                meter(60f, level)
                meter(512f, peak)
            }
            else -> Unit
        }
        restore()
    }

    private fun Canvas.drawCover(
        image: Bitmap?, x: Float, y: Float, size: Float, radius: Float, opacity: Int = 255
    ) {
        if (image == null) return
        val side = min(image.width, image.height)
        val left = (image.width - side) / 2
        val top = (image.height - side) / 2
        crop.set(left, top, left + side, top + side)
        target.set(x, y, x + size, y + size)
        clip.rewind()
        clip.addRoundRect(target, radius, radius, Path.Direction.CW)
        save()
        clipPath(clip)
        paint.alpha = opacity
        drawBitmap(image, crop, target, paint)
        restore()
        if (theme == MusicTheme.GALLERY) {
            save()
            translate(0f, (y + size) * 2 + 4)
            scale(1f, -1f)
            clipRect(x, y + size - 48f, x + size, y + size)
            paint.alpha = opacity / 10
            drawBitmap(image, crop, target, paint)
            restore()
        }
        paint.alpha = 255
    }

    private fun Canvas.vinyl() {
        paint.shader = groove
        drawCircle(392f, 264f, 251f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = 0x25ffdfac
        for (r in 122..250 step 4) drawCircle(392f, 264f, r.toFloat(), paint)
        paint.style = Paint.Style.FILL
        save()
        rotate(rotationAngle(), 392f, 264f)
        drawCover(artwork ?: defaults.firstOrNull(), 279f, 151f, 226f, 113f)
        restore()
        paint.color = Color.WHITE
        paint.shader = metal
        drawCircle(392f, 264f, 17f, paint)
        paint.shader = null
        paint.color = 0xff494341.toInt()
        drawCircle(680f, 77f, 43f, paint)
        paint.color = 0xffb1a59a.toInt()
        drawCircle(680f, 77f, 31f, paint)
        paint.shader = metal
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 19f
        save()
        val armValue = armFraction()
        rotate(-23f * (1f - armValue), 680f, 77f)
        if (armValue != armTarget) postInvalidateDelayed(32L)
        drawPath(arm, paint)
        paint.style = Paint.Style.FILL
        save()
        rotate(-44f, 538f, 367f)
        drawRoundRect(495f, 347f, 568f, 387f, 6f, 6f, paint)
        restore()
        restore()
        paint.shader = null
    }

    private fun Canvas.meter(x: Float, value: Float) {
        save()
        translate(x, 0f)
        paint.color = Color.WHITE
        paint.shader = metal
        drawRoundRect(0f, 120f, 430f, 412f, 32f, 32f, paint)
        paint.shader = light
        drawRoundRect(14f, 134f, 416f, 398f, 21f, 21f, paint)
        paint.shader = null
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 18f
        for (i in 0..40) {
            save()
            rotate(-50f + i * 2.5f, 215f, 383f)
            paint.color = if (i > 30) 0xffbd2514.toInt() else Color.BLACK
            paint.strokeWidth = if (i % 5 == 0) 3f else 1f
            drawLine(215f, 224f, 215f, if (i % 5 == 0) 202f else 213f, paint)
            if (i % 5 == 0) drawText(labels[i / 5], 215f, 194f, paint)
            restore()
        }
        paint.color = Color.BLACK
        paint.style = Paint.Style.STROKE
        drawArc(56f, 224f, 374f, 542f, 220f, 100f, false, paint)
        paint.style = Paint.Style.FILL
        paint.color = Color.BLACK
        paint.textSize = 28f
        drawText("VU", 215f, 298f, paint)
        save()
        rotate(-50f + value * 100f, 215f, 383f)
        drawLine(215f, 383f, 215f, 202f, paint)
        restore()
        drawCircle(215f, 383f, 15f, paint)
        paint.color = 0xffaaa29b.toInt()
        drawCircle(33f, 462f, 12f, paint)
        drawCircle(397f, 462f, 12f, paint)
        paint.color = theme.accent
        drawCircle(215f, 462f, 10f, paint)
        paint.color = 0xff181615.toInt()
        drawLine(61f, 462f, 186f, 462f, paint)
        drawLine(244f, 462f, 369f, 462f, paint)
        restore()
    }
}
