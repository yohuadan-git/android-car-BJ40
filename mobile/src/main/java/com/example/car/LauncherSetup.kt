package com.yohuadan.bj40launcher

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings

internal fun showSetupPrompt(completed: Boolean, skipped: Boolean, homeLaunch: Boolean) =
    !completed && !skipped && !homeLaunch

internal fun Context.needsSetup(homeLaunch: Boolean): Boolean {
    if (!CarPlatform.universal) return false
    val prefs = platformPrefs()
    return showSetupPrompt(prefs.getBoolean("guided", false), prefs.getBoolean("guide_skipped", false), homeLaunch)
}

// A grant permits a feature to be tried. It cannot prove compatibility with OEM windows.
internal data class LauncherAccess(
    val notifications: Boolean?,
    val overlay: Boolean?,
    val usage: Boolean?,
    val audio: Boolean?
) {
    fun islandStatus(filtering: Boolean): Int = when {
        notifications == false -> R.string.setup_need_listener
        overlay == false -> R.string.setup_need_overlay
        filtering && usage == false -> R.string.setup_need_usage
        notifications == null || overlay == null || filtering && usage == null -> R.string.setup_unknown
        else -> R.string.setup_island_ready
    }
}

internal fun Context.notificationGrant(): Boolean? {
    val listener = ComponentName(this, MediaNotificationListener::class.java)
    return runCatching {
        getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener)
    }.recoverCatching {
        Settings.Secure.getString(contentResolver, "enabled_notification_listeners").orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == listener }
    }.getOrNull()
}

internal fun Context.overlayGrant() = runCatching { Settings.canDrawOverlays(this) }.getOrNull()

internal fun Context.launcherAccess(notifications: Boolean? = notificationGrant()) = LauncherAccess(
    notifications,
    overlayGrant(),
    usageGrant(),
    runCatching { checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED }.getOrNull()
)

internal fun Context.openAccessSettings(vararg options: Intent) {
    for (intent in options) {
        if (runCatching { startActivity(intent) }.isSuccess) return
    }
    LauncherToast.show(this, R.string.setup_no_settings)
}

internal fun Context.appDetails() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))

internal fun Context.openUsageAccess() {
    val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
    if (CarPlatform.universal) openAccessSettings(intent, appDetails())
    else runCatching { startActivity(intent) }.onFailure { LauncherToast.show(this, R.string.media_settings_failed) }
}
