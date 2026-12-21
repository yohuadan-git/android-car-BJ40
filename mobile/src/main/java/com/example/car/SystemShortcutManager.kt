package com.yohuadan.bj40launcher

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.storage.StorageManager
import android.provider.Settings

internal interface SystemShortcutActions {
    fun openAmap()
    fun openRadio()
    fun openFactoryLauncher()
    fun openCarSettings()
    fun openStorageCleanup()
}

internal object SystemShortcutProvider {
    var factory: (Activity) -> SystemShortcutActions = ::SystemShortcutManager

    fun create(activity: Activity): SystemShortcutActions = factory(activity)

    fun reset() {
        factory = ::SystemShortcutManager
    }
}

/** 仅包含这台华阳车机上已经确认或可安全回退的入口。 */
internal class SystemShortcutManager(
    private val activity: Activity,
    private val intentStarter: (Intent) -> Unit = activity::startActivity,
    private val failureReporter: (Int) -> Unit = { labelRes ->
        LauncherToast.show(
            activity,
            activity.getString(R.string.shortcut_failed, activity.getString(labelRes))
        )
    }
) : SystemShortcutActions {
    override fun openAmap() = launchIntent(
        Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(AMAP_PACKAGE)
        },
        R.string.amap
    )

    override fun openRadio() = launchComponent(RADIO_COMPONENT, R.string.radio)

    override fun openFactoryLauncher() = launchComponent(
        FACTORY_LAUNCHER_COMPONENT,
        R.string.factory_launcher
    )

    override fun openCarSettings() = launchComponent(CAR_SETTINGS_COMPONENT, R.string.car_settings) {
        Intent(Settings.ACTION_SETTINGS)
    }

    override fun openStorageCleanup() {
        runCatching { intentStarter(Intent(StorageManager.ACTION_MANAGE_STORAGE)) }
            .recoverCatching {
                intentStarter(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            }
            .onFailure {
                LauncherToast.show(activity, R.string.storage_settings_failed)
            }
    }

    private fun launchComponent(
        component: ComponentName,
        labelRes: Int,
        fallback: (() -> Intent)? = null
    ) {
        val primaryIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            this.component = component
        }
        runCatching { intentStarter(primaryIntent) }
            .recoverCatching {
                val fallbackIntent = fallback?.invoke()
                    ?: activity.packageManager.getLaunchIntentForPackage(component.packageName)
                    ?: throw it
                intentStarter(fallbackIntent)
            }
            .onFailure { showFailure(labelRes) }
    }

    private fun launchIntent(intent: Intent, labelRes: Int) {
        runCatching { intentStarter(intent) }
            .onFailure { showFailure(labelRes) }
    }

    private fun showFailure(labelRes: Int) {
        failureReporter(labelRes)
    }

    private companion object {
        const val AMAP_PACKAGE = "com.autonavi.amapauto"

        val RADIO_COMPONENT = ComponentName(
            "com.adayo.app.radio",
            "com.adayo.app.radio.ui.activity.RadioActivity"
        )
        val CAR_SETTINGS_COMPONENT = ComponentName(
            "com.adayo.app.carsetting",
            "com.adayo.app.carsetting.view.MainActivity"
        )
        val FACTORY_LAUNCHER_COMPONENT = ComponentName(
            "com.adayo.app.launcher",
            "com.adayo.app.launcher.view.activity.MainActivity"
        )
    }
}
