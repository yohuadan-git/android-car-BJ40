package com.yohuadan.bj40launcher

import android.content.Context

internal object CarPlatform {
    const val universal = true
    const val filePrefix = "QingXing"
    const val backupFormat = "qingxing.launcher"
    fun dockWidth(width: Int) = 0
    fun bootEnabled(context: Context) = android.os.Build.VERSION.SDK_INT < 29 &&
        context.getSharedPreferences("platform", Context.MODE_PRIVATE)
            .getBoolean("boot", false)
    val protectedPackages = emptySet<String>()
    val diagnosticPackages = emptyList<String>()
    val services = emptyList<Pair<String, String>>()
    fun includePackage(pkg: String) = false
}

internal fun readVehicleName(context: Context): String? = null

internal fun CabinOptions.vehicleLabel(detected: String?, fallback: String) =
    if (autoName) fallback else customName.trim().ifEmpty { fallback }
