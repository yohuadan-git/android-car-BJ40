package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.io.File

internal fun Context.platformPrefs() = getSharedPreferences("platform", Context.MODE_PRIVATE)
internal fun Context.vehicleFile() = File(filesDir, "vehicle-photo.jpg")

internal enum class CarShortcut(val label: Int, val icon: Int) {
    NAVIGATION(R.string.platform_nav, R.drawable.ic_navigation),
    HOME(R.string.factory_launcher, R.drawable.ic_home),
    SETTINGS(R.string.car_settings, R.drawable.ic_settings),
    BLUETOOTH(R.string.platform_bt, R.drawable.ic_music),
    RADIO(R.string.radio, R.drawable.ic_radio),
    PHONE(R.string.platform_phone, R.drawable.ic_apps)
}

internal fun Context.mappedApp(slot: CarShortcut): ComponentName? =
    if (!CarPlatform.universal) null else platformPrefs().getString(slot.name, null)
        ?.let(ComponentName::unflattenFromString)?.takeUnless { it.packageName == packageName }

internal fun Context.useAmap(): Boolean =
    mappedApp(CarShortcut.NAVIGATION)?.packageName?.let { it == AMAP_PACKAGE } ?: true

internal fun Context.launchMapped(slot: CarShortcut, component: ComponentName) {
    val category = if (slot == CarShortcut.HOME) Intent.CATEGORY_HOME else Intent.CATEGORY_LAUNCHER
    startActivity(Intent(Intent.ACTION_MAIN).addCategory(category).setComponent(component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

internal enum class ScreenLayout(val label: Int) {
    AUTO(R.string.platform_auto), COMPACT(R.string.platform_compact),
    STANDARD(R.string.platform_standard), WIDE(R.string.platform_wide)
}

internal fun screenLayout(widthDp: Int, heightDp: Int, requested: ScreenLayout): ScreenLayout {
    if (widthDp < 1120 || heightDp < 620 || requested == ScreenLayout.COMPACT) return ScreenLayout.COMPACT
    if (requested == ScreenLayout.STANDARD || widthDp < 1420) return ScreenLayout.STANDARD
    if (requested == ScreenLayout.WIDE || widthDp >= heightDp * 2) return ScreenLayout.WIDE
    return ScreenLayout.STANDARD
}

internal fun Context.requestedLayout(): ScreenLayout {
    val name = platformPrefs().getString("layout", null)
    return ScreenLayout.entries.firstOrNull { it.name == name } ?: ScreenLayout.AUTO
}

internal fun Context.shortcutSummary(slot: CarShortcut): String {
    val component = mappedApp(slot)
    if (component == null) return getString(when (slot) {
        CarShortcut.NAVIGATION -> if (runCatching {
            packageManager.getLaunchIntentForPackage(AMAP_PACKAGE)
        }.getOrNull() == null) R.string.platform_none else R.string.amap
        CarShortcut.HOME -> R.string.platform_home
        CarShortcut.SETTINGS -> R.string.car_settings
        else -> R.string.platform_none
    })
    return runCatching {
        packageManager.getActivityInfo(component, 0).loadLabel(packageManager).toString()
    }.getOrElse { getString(R.string.platform_missing) }
}

internal data class TargetApp(val component: ComponentName, val label: String)

@Suppress("DEPRECATION")
internal fun Context.launchTargets(home: Boolean): List<TargetApp> {
    val category = if (home) Intent.CATEGORY_HOME else Intent.CATEGORY_LAUNCHER
    val query = Intent(Intent.ACTION_MAIN).addCategory(category)
    val pm = packageManager
    return pm.queryIntentActivities(query, 0).asSequence().mapNotNull { result ->
        val info = result.activityInfo ?: return@mapNotNull null
        if (!info.exported || !info.enabled || info.packageName == packageName ||
            info.packageName == "android" || info.name.endsWith(".FallbackHome")) return@mapNotNull null
        if (info.permission != null && checkSelfPermission(info.permission) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) return@mapNotNull null
        TargetApp(ComponentName(info.packageName, info.name), info.loadLabel(pm).toString())
    }.distinctBy { it.component }.sortedBy { it.label }.toList()
}

// Scale only the launcher. Keep controls legible on large low-density displays.
internal fun LauncherArea.densityForWindow(dpi: Int): Int {
    if (width <= 0 || height <= 0 || dpi <= 0) return dpi
    val largePanel = minOf(width * 160 / 1740, height * 160 / 720)
    val fit = minOf(width * 160 / 1000, height * 160 / 520)
    return maxOf(dpi, largePanel).coerceAtMost(fit).coerceAtLeast(minOf(120, dpi))
}
