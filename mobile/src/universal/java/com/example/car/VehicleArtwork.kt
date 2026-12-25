package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader

/** Original side profiles, rasterized once off the UI thread. */
internal fun vehicleArtwork(context: Context, index: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(800, 330, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val sedan = index == 1
    val trail = index == 2
    val pickup = index == 3
    val roof = intArrayOf(53, 74, 42, 46, 63)[index].toFloat()
    val tail = intArrayOf(116, 228, 114, 232, 167)[index].toFloat()
    val rear = intArrayOf(70, 124, 62, 242, 92)[index].toFloat()
    val front = if (index == 2 || index == 3) 488f else 458f
    val nose = if (index == 2 || index == 3) 580f else 626f
    fun color(rgb: Long) {
        paint.shader = null
        paint.color = rgb.toInt()
    }
    fun metal(top: Float, bottom: Float, vararg colors: Long) {
        paint.shader = LinearGradient(0f, top, 0f, bottom,
            colors.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP)
    }
    fun shape(draw: Path.() -> Unit) {
        canvas.drawPath(Path().apply { draw(); close() }, paint)
    }
    color(0xaa050c15)
    canvas.drawOval(21f, 269f, 777f, 317f, paint)
    canvas.drawRoundRect(55f, 172f, 748f, 273f, 45f, 45f, paint)
    if (trail) {
        color(0xff1d2938)
        canvas.drawRoundRect(12f, 104f, 69f, 218f, 14f, 14f, paint)
        canvas.drawRoundRect(96f, 25f, 462f, 38f, 6f, 6f, paint)
        for (x in 116..444 step 80) canvas.drawRect(x.toFloat(), 37f, x + 9f, 49f, paint)
    }
    metal(roof, 255f, 0xfffbffff, 0xffaab4bf, 0xfff3f7fc, 0xff8793a2, 0xff455160, 0xffcdd7e1)
    shape {
        moveTo(36f, 218f)
        when {
            pickup -> {
                lineTo(39f, 133f)
                lineTo(225f, 133f)
                lineTo(230f, roof + 9)
            }
            sedan -> {
                lineTo(43f, 148f)
                lineTo(116f, 138f)
                quadTo(222f, roof, 316f, roof)
            }
            trail -> {
                lineTo(49f, 60f)
                quadTo(49f, roof, 80f, roof)
            }
            else -> {
                lineTo(46f, 144f)
                lineTo(rear, 134f)
                lineTo(tail, roof + 12)
            }
        }
        if (sedan || trail) lineTo(front, roof)
        else quadTo(tail + 27, roof - 6, front, roof)
        quadTo(front + 32, roof, nose, 134f)
        quadTo(746f, 145f, 752f, 178f)
        lineTo(764f, 235f)
        lineTo(699f, 255f)
        lineTo(83f, 255f)
    }
    if (pickup) {
        color(0xff172330)
        canvas.drawRoundRect(37f, 126f, 226f, 139f, 4f, 4f, paint)
        canvas.drawRect(222f, 136f, 225f, 184f, paint)
    }
    metal(roof, 148f, 0xff52697f, 0xff152639, 0xff06121f)
    shape {
        moveTo(rear + 17, 130f)
        if (sedan) {
            quadTo(240f, roof + 10, 320f, roof + 10)
            lineTo(front - 6, roof + 10)
        } else {
            lineTo(if (trail) 69f else tail + 11, roof + 20)
            quadTo(tail + 27, roof + 6, front - 6, roof + 11)
        }
        quadTo(front + 23, roof + 11, nose - 25, 135f)
        lineTo(300f, 137f)
    }
    color(0xff111c28)
    canvas.drawRect(363f, roof + 9, 381f, 142f, paint)
    if (!sedan && !pickup) {
        canvas.drawRect(200f, roof + 10, 212f, 142f, paint)
    }
    canvas.drawRect(46f, 243f, 750f, 260f, paint)
    color(0x66506070)
    canvas.drawRect(369f, 142f, 372f, 239f, paint)
    canvas.drawRect(523f, 144f, 526f, 231f, paint)
    color(0x88ffffff)
    canvas.drawRect(58f, 144f, 715f, 147f, paint)
    color(0xff172330)
    canvas.drawRoundRect(506f, 126f, 545f, 147f, 9f, 9f, paint)
    metal(117f, 141f, 0xffe1e9f2, 0xff748395, 0xff263746)
    canvas.drawRoundRect(500f, 118f, 544f, 141f, 10f, 10f, paint)
    color(0xff111c28)
    canvas.drawRoundRect(248f, 151f, 286f, 158f, 3f, 3f, paint)
    canvas.drawRoundRect(402f, 151f, 440f, 158f, 3f, 3f, paint)
    if (trail || pickup) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 13f
        for (cx in listOf(173f, 620f)) {
            canvas.drawArc(cx - 82f, 160f, cx + 82f, 324f, 180f, 180f, false, paint)
        }
        paint.style = Paint.Style.FILL
    }
    color(0xfff34b42)
    canvas.drawRoundRect(43f, 151f, 113f, 171f, 6f, 6f, paint)
    color(0xffbcf7ff)
    shape { moveTo(652f, 153f); lineTo(734f, 161f); lineTo(748f, 181f); lineTo(688f, 175f) }
    for (cx in listOf(173f, 620f)) {
        color(0xff0b1016)
        canvas.drawCircle(cx, 242f, 73f, paint)
        metal(193f, 287f, 0xffc5d2da, 0xff324457, 0xffaab8c7)
        canvas.drawCircle(cx, 242f, 49f, paint)
        color(0xff111b24)
        canvas.drawCircle(cx, 242f, 41f, paint)
        color(0xff8d9fb0)
        canvas.save()
        repeat(10) {
            canvas.drawRoundRect(cx - 4f, 200f, cx + 4f, 236f, 3f, 3f, paint)
            canvas.rotate(36f, cx, 242f)
        }
        canvas.restore()
        canvas.drawCircle(cx, 242f, 13f, paint)
    }
    return bitmap
}
