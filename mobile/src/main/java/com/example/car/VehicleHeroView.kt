package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import java.util.concurrent.Executor
import kotlin.math.sin

/** Local illustration only. No vehicle state, sensors or control commands. */
internal class VehicleHeroView(
    context: Context,
    private val loader: Executor,
    private val onAngle: (Int) -> Unit
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val target = RectF()
    private val layers = Path()
    private var photo = false
    private var fillPhoto = false
    private var photoVersion = -1L
    private val lightX = floatArrayOf(0.71f, 0.72f, 0.18f, 0.96f, 0.12f)
    private var image: Bitmap? = null
    private var desert: Bitmap? = null
    private var sky: Shader? = null
    private var glow: Shader? = null
    private var angle = 0
    private var options = CabinOptions()
    private var lamp = 0
    private var requested = -1
    private var accent = Color.CYAN
    private var started = 0L
    @Volatile private var generation = 0

    init {
        id = R.id.desktop_car
        contentDescription = context.getString(R.string.desktop_car)
        setOnClickListener { onAngle((requested + 1) % Option.ANGLE.count) }
    }

    fun show(profile: DesktopProfile, color: Int) {
        val next = profile.effectiveOptions
        val view = next.values[Option.ANGLE] ?: if (profile.rear) 1 else 0
        val mode = if (profile.carMotion && next.motion) next[Option.LIGHT] else 0
        val version = context.vehiclePhotoVersion()
        val fill = version > 0 && context.platformPrefs().getBoolean("photo_fill", false)
        if (fillPhoto != fill) {
            fillPhoto = fill
            invalidate()
        }
        val reload = version != photoVersion || view != requested || next[Option.COLOR] != options[Option.COLOR] ||
            next[Option.ENV] != options[Option.ENV]
        if (!reload && next == options && color == accent && mode == lamp) return
        lamp = mode
        accent = color
        options = next
        glow = null
        sky = null
        started = SystemClock.uptimeMillis()
        invalidate()
        if (!reload) return
        requested = view
        photoVersion = version
        val ticket = ++generation
        loader.execute {
            if (ticket != generation) return@execute
            val custom = if (version > 0) runCatching {
                decodeVehiclePhoto(ImageDecoder.createSource(context.vehiclePhotoFile()))
            }.getOrNull() else null
            val bitmap = custom ?: vehicleArtwork(context, view)
            if (ticket != generation) return@execute
            if (custom == null) tintBody(bitmap, next[Option.COLOR])
            val backdrop = if (next[Option.ENV] == 1) BitmapFactory.decodeResource(
                resources, R.drawable.music_wilderness, BitmapFactory.Options().apply { inSampleSize = 4 }
            ) else null
            post {
                if (ticket != generation) return@post
                if (version > 0 && custom == null && context.vehiclePhotoVersion() == version) {
                    VehiclePhotos.display(context, false)
                    photoVersion = 0
                    LauncherToast.show(context, R.string.vehicle_unavailable)
                }
                photo = custom != null
                if (CarPlatform.universal && isClickable) {
                    contentDescription = if (photo) context.getString(R.string.platform_remove)
                    else context.getString(R.string.vehicle_switch, resources.getStringArray(R.array.garage_angles)[view])
                }
                image = bitmap
                desert = backdrop
                angle = view
                started = SystemClock.uptimeMillis()
                glow = null
                if (next.motion && isShown) {
                    alpha = 0.6f
                    animate().alpha(1f).setDuration(180).start()
                }
                invalidate()
            }
        }
    }

    // Recolor mid-tone silver panels once off the UI thread. Preserve dark trim and saturated lights.
    private fun tintBody(bitmap: Bitmap, color: Int) {
        if (color == 0) return
        val tint = intArrayOf(0, 0xffffff, 0x41444a, 0xefbd62, 0x829461, 0x858b95)[color]
        val row = IntArray(bitmap.width)
        for (y in bitmap.height / 5 until bitmap.height * 4 / 5) {
            bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (x in row.indices) {
                val rgb = row[x]
                val r = Color.red(rgb)
                val g = Color.green(rgb)
                val b = Color.blue(rgb)
                val luma = (r + g + b) / 3
                if (luma !in 61..234 || maxOf(r,g,b) - minOf(r,g,b) > 65) continue
                val delta = luma - 165
                row[x] = Color.argb(Color.alpha(rgb), (Color.red(tint) + delta).coerceIn(0,255),
                    (Color.green(tint) + delta).coerceIn(0,255), (Color.blue(tint) + delta).coerceIn(0,255))
            }
            bitmap.setPixels(row, 0, row.size, 0, y, row.size, 1)
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        glow = null
        sky = null
    }

    private fun landscape(canvas: Canvas, w: Float, h: Float) {
        val scene = options[Option.ENV]
        if (scene == 0) return
        target.set(0f, 0f, w, h)
        paint.color = Color.WHITE
        if (scene == 1) {
            desert?.let { canvas.drawBitmap(it, null, target, paint) }
            return
        }
        if (sky == null) {
            val top = when (scene) {
                2 -> 0xff90bddd.toInt()
                3 -> 0xff42776d.toInt()
                else -> 0xff583c66.toInt()
            }
            sky = LinearGradient(0f, 0f, 0f, h, top, 0xff091524.toInt(), Shader.TileMode.CLAMP)
            layers.rewind()
            val count = if (scene == 2) 7 else 27
            val step = w / count
            for (i in 0..count) {
                val x = i * step
                val y = h * (0.10f + i * 37 % 43 / 120f)
                if (scene == 4) {
                    layers.addRect(x, y, x + step * 0.94f, h * 0.82f, Path.Direction.CW)
                } else {
                    val half = if (scene == 2) step * 1.2f else step
                    layers.moveTo(x - half, h * 0.76f)
                    layers.lineTo(x, y)
                    layers.lineTo(x + half, h * 0.76f)
                    layers.close()
                }
            }
        }
        paint.shader = sky
        canvas.drawRoundRect(target, 22f, 22f, paint)
        paint.shader = null
        paint.color = if (scene == 2) 0x99e3f2ff.toInt() else 0xaa081b24.toInt()
        canvas.drawPath(layers, paint)
        if (scene == 4) {
            paint.color = 0x99ffca84.toInt()
            for (i in 0..90) {
                val x = w * (i * 29 % 97) / 97
                val y = h * (0.49f + i % 7 * 0.04f)
                canvas.drawRect(x, y, x + 3, y + 2, paint)
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val car = image ?: return
        landscape(canvas, width.toFloat(), height.toFloat())
        val scale = when {
            photo && fillPhoto -> maxOf(width.toFloat() / car.width, height.toFloat() / car.height)
            photo -> minOf(width.toFloat() / car.width, height.toFloat() / car.height)
            else -> minOf(width * 0.94f / car.width, height * 0.90f / car.height)
        }
        val dx = (width - car.width * scale) / 2
        val dy = (height - car.height * scale) / 2
        target.set(dx, dy, width - dx, height - dy)
        if (!photo) {
            paint.color = 0x66000000
            canvas.drawOval(dx, target.bottom - 29f, target.right, target.bottom + 4f, paint)
        }
        paint.color = Color.WHITE
        canvas.drawBitmap(car, null, target, paint)
        if (photo) return
        if (options.plate.isNotBlank()) {
            val cx = if (angle == 0) dx + target.width() * 0.83f else target.centerX()
            val cy = if (angle == 2 || angle == 4) dy + target.height() * 0.72f else target.bottom - 10f
            paint.textSize = (height * 0.055f).coerceIn(11f, 18f)
            paint.textAlign = Paint.Align.CENTER
            val half = paint.measureText(options.plate) / 2 + 8
            paint.color = 0xff152437.toInt()
            canvas.drawRoundRect(cx-half, cy-13, cx+half, cy+13, 5f, 5f, paint)
            paint.color = Color.WHITE
            canvas.drawText(options.plate, cx, cy + paint.textSize * 0.35f, paint)
        }
        val elapsed = SystemClock.uptimeMillis() - started
        if (lamp == 0 || lamp == 1 && elapsed >= 1500 || target.width() <= 0) return
        val x = dx + target.width() * if (CarPlatform.universal) 0.89f else lightX[angle]
        val y = dy + target.height() * if (CarPlatform.universal) 0.51f else 0.45f
        val radius = target.width() * 0.13f
        if (glow == null) {
            glow = RadialGradient(x, y, radius, if (!CarPlatform.universal && (angle == 1 || angle == 4)) 0xffff4826.toInt() else accent,
                Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        paint.shader = glow
        paint.alpha = if (lamp == 1) (180 * sin(elapsed * Math.PI / 1500)).toInt()
            else (95 + 65 * sin(elapsed / 880.0)).toInt()
        canvas.drawCircle(x, y, radius, paint)
        paint.shader = null
        if (isShown && windowVisibility == VISIBLE) postInvalidateDelayed(100)
    }
}
