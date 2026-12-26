package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Process
import android.provider.Settings
import java.text.Collator
import java.util.Locale

// Identity belongs to one scan. Reinstalled components must not reuse old icons.
internal class LaunchableApp(
    val component: ComponentName,
    val label: String,
    val launchAction: String? = null,
    val loadIcon: () -> Drawable?
)

private const val SYSTEM_FLAGS = ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP
internal const val ANDROID_SETTINGS_PACKAGE = "com.android.settings"

internal fun shouldShowLaunchableApp(
    packageName: String,
    ownPackageName: String,
    isSystemApplication: Boolean,
    includeSystem: Boolean = false
): Boolean = packageName != ownPackageName &&
    (!isSystemApplication || packageName == ANDROID_SETTINGS_PACKAGE || includeSystem)

/** Publish a complete scan at once. Drawer visibility never changes media or shortcut identity. */
internal class AppCatalog(
    val installed: List<LaunchableApp> = emptyList(),
    val hasLaunchers: Boolean = false
) {
    val components: Set<String> = installed.mapTo(mutableSetOf()) { it.component.flattenToString() }

    fun visible(hidden: Set<String>): List<LaunchableApp> =
        if (hidden.isEmpty()) installed else installed.filter {
            it.component.packageName == ANDROID_SETTINGS_PACKAGE || it.component.packageName !in hidden
        }
}

/** 查询和启动桌面应用；调用方负责在后台线程执行 [load]. */
internal class LauncherAppRepository(context: Context) {
    private val appContext = context.applicationContext
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val packageManager = context.packageManager
    private val ownPackageName = context.packageName

    fun load(): AppCatalog {
        val collator = Collator.getInstance(Locale.CHINA)
        val activityList = launcherApps.getActivityList(null, Process.myUserHandle())
        val apps = activityList
            .asSequence()
            .filter {
                shouldShowLaunchableApp(
                    packageName = it.componentName.packageName,
                    ownPackageName = ownPackageName,
                    isSystemApplication = it.applicationInfo.flags and SYSTEM_FLAGS != 0,
                    includeSystem = CarPlatform.universal
                )
            }
            .map {
                LaunchableApp(
                    component = it.componentName,
                    label = it.label?.toString()?.trim().orEmpty()
                        .ifBlank { it.componentName.packageName },
                    loadIcon = { it.getBadgedIcon(0) }
                )
            }
            .toMutableList()
        if (apps.none { it.component.packageName == ANDROID_SETTINGS_PACKAGE }) {
            loadAndroidSettingsFallback()?.let(apps::add)
        }
        apps.sortWith { first, second -> collator.compare(first.label, second.label) }
        return AppCatalog(apps, activityList.isNotEmpty())
    }

    fun launch(app: LaunchableApp) {
        if (app.launchAction == null) {
            launcherApps.startMainActivity(app.component, Process.myUserHandle(), null, null)
        } else {
            appContext.startActivity(Intent(app.launchAction).apply {
                component = app.component
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }

    fun launchPackage(packageName: String) {
        val activity = launcherApps.getActivityList(packageName, Process.myUserHandle())
            .firstOrNull()
            ?: error("No launchable activity for $packageName")
        launcherApps.startMainActivity(activity.componentName, Process.myUserHandle(), null, null)
    }

    private fun loadAndroidSettingsFallback(): LaunchableApp? {
        val intent = Intent(Settings.ACTION_SETTINGS).setPackage(ANDROID_SETTINGS_PACKAGE)
        val resolved = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            ?: return null
        val activityInfo = resolved.activityInfo ?: return null
        if (activityInfo.packageName != ANDROID_SETTINGS_PACKAGE) return null
        return LaunchableApp(
            component = ComponentName(activityInfo.packageName, activityInfo.name),
            label = resolved.loadLabel(packageManager)?.toString()?.trim().orEmpty()
                .ifBlank { ANDROID_SETTINGS_PACKAGE },
            loadIcon = { resolved.loadIcon(packageManager) },
            launchAction = Settings.ACTION_SETTINGS
        )
    }
}
