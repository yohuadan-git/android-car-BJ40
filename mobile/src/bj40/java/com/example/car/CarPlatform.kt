package com.yohuadan.bj40launcher

import android.content.Context

internal object CarPlatform {
    const val universal = false
    const val filePrefix = "BJ40"
    const val backupFormat = "bj40.launcher"
    fun dockWidth(width: Int) = if (width == 1920) 180 else 0
    fun bootEnabled(context: Context) = true
    val protectedPackages = setOf(
        "android",
        "com.android",
        "com.adayo",
        "com.nforetek",
        "com.autonavi.amapauto",
        "com.tencent.qqmusiccar",
        "com.netease.cloudmusic.iot",
        "com.tencent.wecarspeech",
        "com.tencent.wecar.tts"
    )
    val diagnosticPackages = listOf("com.adayo.app.radio", "com.nforetek.bt.customer.service",
        "com.adayo.service.navi", "com.adayo.service.meterservice", "com.tencent.wecarspeech",
        "com.tencent.wecar.tts.app", "com.adayo.tai.speechadapter")
    val services = listOf("com.adayo.service.meterservice" to "MeterService",
        "com.adayo.service.navi" to "NaviMidwareService")
    private val hints = listOf("map", "navi", "wecar", "suixing", "tai.", "tmap")
    fun includePackage(pkg: String) =
        (pkg.startsWith("com.tencent.") || pkg.startsWith("com.adayo.")) && hints.any(pkg::contains)
}
