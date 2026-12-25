package com.yohuadan.bj40launcher

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager

internal fun Context.isCurrentHome(): Boolean = currentHomeStatus() == true

internal fun Context.currentHomeStatus(): Boolean? {
    if (CarPlatform.universal && Build.VERSION.SDK_INT >= 29) {
        runCatching {
            getSystemService(RoleManager::class.java)?.takeIf { it.isRoleAvailable(RoleManager.ROLE_HOME) }
                ?.isRoleHeld(RoleManager.ROLE_HOME)
        }.getOrNull()?.let { return it }
    }
    return runCatching {
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .resolveActivity(packageManager)?.let { it.packageName == packageName }
    }.getOrNull()
}

internal fun Activity.chooseHome() {
    if (CarPlatform.universal && Build.VERSION.SDK_INT >= 29 && !isCurrentHome()) {
        val requested = runCatching {
            val roles = getSystemService(RoleManager::class.java)
            if (roles == null || !roles.isRoleAvailable(RoleManager.ROLE_HOME)) return@runCatching false
            startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 7201)
            true
        }.getOrDefault(false)
        if (requested) return
    }
    runCatching { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
        .recoverCatching { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
        .onFailure { LauncherToast.show(this, R.string.app_unavailable) }
}

internal data class LauncherArea(val width: Int, val height: Int) {
    fun inset(horizontal: Int, vertical: Int): LauncherArea =
        if (horizontal in 0 until width && vertical in 0 until height)
            LauncherArea(width - horizontal, height - vertical) else this
}

// target 35 includes system bars in Configuration. Earlier releases already fit the decor.
internal fun Context.launcherArea(): LauncherArea {
    val config = resources.configuration
    val fallback = LauncherArea(config.screenWidthDp * config.densityDpi / 160,
        config.screenHeightDp * config.densityDpi / 160)
    if (Build.VERSION.SDK_INT < 35) return fallback
    return runCatching {
        val metrics = requireNotNull(getSystemService(WindowManager::class.java)).currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        LauncherArea(metrics.bounds.width(), metrics.bounds.height())
            .inset(bars.left + bars.right, bars.top + bars.bottom)
    }.getOrDefault(fallback)
}

internal fun View.fitLauncherInsets(dock: DockClearance) {
    if (!CarPlatform.universal) return
    setPadding(dock.left, dock.top, dock.right, dock.bottom)
    if (Build.VERSION.SDK_INT < 35) return
    setOnApplyWindowInsetsListener { view, insets ->
        val bars = insets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val keyboard = insets.getInsets(WindowInsets.Type.ime())
        view.setPadding(bars.left + dock.left, bars.top + dock.top, bars.right + dock.right,
            maxOf(bars.bottom + dock.bottom, keyboard.bottom))
        insets
    }
}
