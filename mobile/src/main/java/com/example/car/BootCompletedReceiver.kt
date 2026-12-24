package com.yohuadan.bj40launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Brings the selected launcher to the foreground after this Android 9 head unit finishes booting. */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!CarPlatform.bootEnabled(context)) return
        val launcherIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        // Android 10 起后台启动 Activity 会被拦截，静默失败时只能靠日志定位。
        runCatching { context.startActivity(launcherIntent) }
            .onFailure { Log.e(TAG, "failed to open launcher after boot", it) }
    }

    private companion object {
        const val TAG = "BootLauncher"
    }
}
