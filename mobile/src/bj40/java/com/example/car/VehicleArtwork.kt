package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

internal fun vehicleArtwork(context: Context, index: Int): Bitmap {
    val images = intArrayOf(R.drawable.bj_front, R.drawable.bj_rear, R.drawable.bj_nose,
        R.drawable.bj_side, R.drawable.bj_tail)
    return BitmapFactory.decodeResource(context.resources, images[index],
        BitmapFactory.Options().apply { inMutable = true })
}
