package com.yohuadan.bj40launcher

import android.app.Activity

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
