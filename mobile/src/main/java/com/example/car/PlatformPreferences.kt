package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.io.File

internal fun Context.platformPrefs() = launcherPreferences("platform")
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

/** Resolve the same exported, launchable component for availability checks and clicks. */
internal fun Context.defaultAmapIntent(): Intent? = runCatching {
    val intent = packageManager.getLaunchIntentForPackage(AMAP_PACKAGE) ?: return null
    val target = intent.component ?: return null
    if (target.packageName != AMAP_PACKAGE) return null
    mappedIntent(CarShortcut.NAVIGATION, target)
}.getOrNull()

internal fun Context.shortcutSummary(slot: CarShortcut): String {
    val component = mappedApp(slot)
    if (component == null) return getString(when (slot) {
        CarShortcut.NAVIGATION -> if (defaultAmapIntent() == null) R.string.setup_nav_missing else R.string.amap
        CarShortcut.HOME -> R.string.platform_home
        CarShortcut.SETTINGS -> R.string.platform_system_default
        else -> R.string.platform_none
    })
    return resolveShortcut(slot, component)?.label ?: getString(R.string.platform_missing)
}

internal data class TargetApp(val component: ComponentName, val label: String)

internal fun eligibleShortcut(
    owner: String, pkg: String, activity: String, exported: Boolean, enabled: Boolean, permitted: Boolean
): Boolean = exported && enabled && permitted && pkg != owner && pkg != "android" &&
    !activity.endsWith(".FallbackHome")

@Suppress("DEPRECATION")
internal fun Context.launchTargets(home: Boolean, onlyPackage: String? = null): List<TargetApp> {
    val category = if (home) Intent.CATEGORY_HOME else Intent.CATEGORY_LAUNCHER
    val query = Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(onlyPackage)
    val pm = packageManager
    return pm.queryIntentActivities(query, 0).asSequence().mapNotNull { result ->
        val info = result.activityInfo ?: return@mapNotNull null
        val permitted = info.permission == null ||
            checkSelfPermission(info.permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!eligibleShortcut(packageName, info.packageName, info.name, info.exported,
                info.enabled && info.applicationInfo.enabled, permitted)) return@mapNotNull null
        val label = runCatching { info.loadLabel(pm).toString().trim() }.getOrDefault("")
        TargetApp(ComponentName(info.packageName, info.name), label.ifEmpty { info.packageName })
    }.distinctBy { it.component }.sortedBy { it.label }.toList()
}

// An explicit Intent alone bypasses category matching. Check the current filter
// before opening a saved activity, especially after an update of the OEM launcher.
internal fun Context.resolveShortcut(slot: CarShortcut, component: ComponentName): TargetApp? =
    runCatching {
        launchTargets(slot == CarShortcut.HOME, component.packageName)
            .firstOrNull { it.component == component }
    }.getOrNull()

internal fun Context.mappedIntent(slot: CarShortcut, component: ComponentName): Intent {
    requireNotNull(resolveShortcut(slot, component))
    val category = if (slot == CarShortcut.HOME) Intent.CATEGORY_HOME else Intent.CATEGORY_LAUNCHER
    return Intent(Intent.ACTION_MAIN).addCategory(category).setComponent(component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}

internal fun TargetApp.matchesShortcut(query: String): Boolean =
    label.contains(query, ignoreCase = true) || component.flattenToString().contains(query, ignoreCase = true)

// Scale only the launcher. Keep controls legible on large low-density displays.
internal fun LauncherArea.densityForWindow(dpi: Int): Int {
    if (width <= 0 || height <= 0 || dpi <= 0) return dpi
    val largePanel = minOf(width * 160 / 1740, height * 160 / 720)
    // Keep enough logical height for a full layout on high-DPI 720p head units.
    val fit = if (width >= 1120 && height >= 620) {
        val columns = if (width >= 1420 && width >= height * 2) 1420 else 1120
        minOf(width * 160 / columns, height * 160 / 620)
    } else minOf(width * 160 / 1000, height * 160 / 520)
    return maxOf(dpi, largePanel).coerceAtMost(fit).coerceAtLeast(minOf(120, dpi))
}
