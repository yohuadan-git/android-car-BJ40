package com.yohuadan.bj40launcher

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Compact in-app feedback styled for the launcher's dark automotive UI. */
internal object LauncherToast {
    private var currentToast: Toast? = null

    fun show(context: Context, messageRes: Int) {
        show(context, context.getString(messageRes))
    }

    @Suppress("DEPRECATION")
    fun show(context: Context, message: CharSequence) {
        currentToast?.cancel()

        val appContext = context.applicationContext
        val density = appContext.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density + 0.5f).toInt()

        val accent = View(appContext).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(3).toFloat()
                setColor(Color.rgb(99, 199, 245))
            }
        }
        val messageView = TextView(appContext).apply {
            text = message
            textSize = 18f
            setTextColor(Color.WHITE)
            includeFontPadding = false
            maxLines = 2
            maxWidth = dp(620)
            gravity = Gravity.CENTER_VERTICAL
        }
        val content = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(22), dp(14))
            elevation = dp(8).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.rgb(17, 27, 38))
                setStroke(dp(1), Color.rgb(48, 67, 84))
            }
            addView(accent, LinearLayout.LayoutParams(dp(5), dp(28)).apply {
                rightMargin = dp(14)
            })
            addView(messageView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        currentToast = Toast(appContext).apply {
            duration = Toast.LENGTH_SHORT
            view = content
            setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 0, dp(34))
            show()
        }
    }
}
