package com.yohuadan.bj40launcher

import android.app.Activity
import android.content.Intent
import android.provider.Settings

internal class SystemShortcutManager(
    private val activity: Activity,
    private val intentStarter: (Intent) -> Unit = activity::startActivity,
    private val failureReporter: (Int) -> Unit = {
        if (activity is MainActivity && it == R.string.amap) activity.selectNavigationApp()
        else LauncherToast.show(activity, activity.getString(R.string.shortcut_failed, activity.getString(it)))
    }
) : SystemShortcutActions {
    private fun open(slot: CarShortcut, fallback: Intent?, label: Int = slot.label) {
        runCatching {
            val target = activity.mappedApp(slot)
            if (target != null) activity.launchMapped(slot, target)
            else intentStarter(requireNotNull(fallback))
        }.onFailure { failureReporter(label) }
    }

    override fun openAmap() = open(CarShortcut.NAVIGATION,
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(AMAP_PACKAGE), R.string.amap)

    override fun openRadio() = open(CarShortcut.RADIO, null)
    override fun openFactoryLauncher() = open(CarShortcut.HOME, Intent(Settings.ACTION_HOME_SETTINGS))
    override fun openCarSettings() = open(CarShortcut.SETTINGS, Intent(Settings.ACTION_SETTINGS))
    override fun openStorageCleanup() {
        runCatching { intentStarter(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) }
            .onFailure { failureReporter(R.string.storage_cleanup) }
    }
}
