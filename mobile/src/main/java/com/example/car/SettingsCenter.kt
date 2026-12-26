package com.yohuadan.bj40launcher

import android.app.AppOpsManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

private const val PANEL = 0xff1d2c3c.toInt()
private const val MUTED = 0xffbed0de.toInt()
private const val INK = 0xff0b1925.toInt()
private fun View.px(dp: Int) = (resources.displayMetrics.density * dp).toInt()
private fun View.fill(color: Int, stroke: Int = Color.TRANSPARENT) = GradientDrawable().apply {
    cornerRadius = px(16).toFloat()
    setColor(color)
    setStroke(px(2), stroke)
}

private fun View.mark(selected: Boolean, accent: Int) {
    isSelected = selected
    background = fill(if (selected) accent else PANEL)
    if (this is TextView) setTextColor(if (selected) INK else Color.WHITE)
}

private fun View.control(label: Int, click: () -> Unit) = Button(context).apply {
    setText(label)
    textSize = 20f
    isAllCaps = false
    minWidth = 0
    minimumWidth = 0
    setPadding(px(10), 0, px(10), 0)
    setTextColor(Color.WHITE)
    background = fill(PANEL)
    setOnClickListener { click() }
}

/** Only one live section. Re-entering a page always reads the latest saved values. */
internal class SettingsCenter @JvmOverloads constructor(
    context: Context,
    private val accent: Int = context.getColor(android.R.color.holo_blue_light)
) : LinearLayout(context) {
    private val narrow = CarPlatform.universal && resources.configuration.screenWidthDp < 1120
    private val nav = LinearLayout(context).apply { orientation = VERTICAL }
    private val content = LinearLayout(context).apply { orientation = VERTICAL }
    private val pages = mutableListOf<() -> View>()
    private var selected = 0
    private data class Detail(val title: Int, val view: View, val actions: View?, val refresh: (() -> Unit)?)
    private val stack = mutableListOf<Detail>()
    private val offsets = mutableMapOf<Int, Int>()
    val detailTitle get() = stack.lastOrNull()?.title
    var refreshPermissions: (() -> Unit)? = null

    init {
        setPadding(0, px(16), 0, 0)
        addView(ScrollView(context).apply { addView(nav) }, LayoutParams(0, -1, if (narrow) 1.25f else 1f))
        addView(content, LayoutParams(0, -1, 5.35f).apply { marginStart = px(if (narrow) 12 else 26) })
    }

    // Recents and some OEM popups keep the Activity resumed. Observe changes
    // only while settings are attached, and recheck on focus for older firmware.
    private val accessHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val refreshAccess = Runnable {
        if (isAttachedToWindow) refreshPermissions?.invoke()
    }
    private val accessChanged = AppOpsManager.OnOpChangedListener { _, pkg ->
        if (pkg == context.packageName) {
            accessHandler.removeCallbacks(refreshAccess)
            accessHandler.post(refreshAccess)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!CarPlatform.universal) return
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return
        for (op in listOf(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, AppOpsManager.OPSTR_GET_USAGE_STATS,
                AppOpsManager.OPSTR_RECORD_AUDIO)) {
            runCatching { ops.startWatchingMode(op, context.packageName, accessChanged) }
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (CarPlatform.universal && hasWindowFocus && detailTitle in
            listOf(R.string.center_permissions, R.string.platform_guide)) {
            accessHandler.removeCallbacks(refreshAccess)
            accessHandler.post(refreshAccess)
        }
    }

    override fun onDetachedFromWindow() {
        if (CarPlatform.universal) runCatching {
            context.getSystemService(AppOpsManager::class.java)?.stopWatchingMode(accessChanged)
        }
        accessHandler.removeCallbacks(refreshAccess)
        super.onDetachedFromWindow()
    }

    fun tab(viewId: Int, title: Int, icon: Int, page: () -> View) {
        val index = pages.size
        pages.add(page)
        nav.addView(control(title) { select(index) }.apply {
            id = viewId
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(px(if (narrow) 8 else 22), 0, px(8), 0)
            compoundDrawablePadding = px(if (narrow) 6 else 14)
            val drawable = context.getDrawable(icon)?.mutate()
            drawable?.setBounds(0, 0, px(26), px(26))
            setCompoundDrawables(drawable, null, null, null)
        }, LayoutParams(-1, px(78)).apply { bottomMargin = px(10) })
    }

    private fun clearPage() {
        findFocus()?.let { field ->
            context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(field.windowToken, 0)
            field.clearFocus()
        }
        if (stack.isEmpty() && content.childCount > 0) {
            offsets[selected] = content.getChildAt(0).scrollY
        }
        refreshPermissions = null
        content.removeAllViews()
    }

    fun select(index: Int = selected) {
        clearPage()
        stack.clear()
        selected = index
        for (i in pages.indices) {
            val item = nav.getChildAt(i) as Button
            item.mark(index == i, accent)
            item.compoundDrawables[0]?.setTint(item.currentTextColor)
        }
        val view = pages[index]()
        content.addView(view, -1, -1)
        val y = offsets[index] ?: 0
        if (y > 0) view.post { if (view.parent === content) view.scrollTo(0, y) }
    }

    fun detail(title: Int, view: View, actions: View? = null, refresh: (() -> Unit)? = null) {
        clearPage()
        val page = Detail(title, view, actions, refresh)
        stack.add(page)
        display(page)
    }

    private fun display(page: Detail) {
        val header = LinearLayout(context)
        header.addView(control(page.title) { back() }.apply {
            text = context.getString(R.string.center_back, context.getString(page.title))
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(accent)
            id = R.id.center_back
        }, LayoutParams(0, -1, 1f))
        page.actions?.let {
            (it.parent as? LinearLayout)?.removeView(it)
            val params = if (it is Button) LayoutParams(px(156), -1).apply { marginStart = px(12) }
                else LayoutParams(0, -1, 1.35f)
            header.addView(it, params)
        }
        content.addView(header, -1, px(54))
        content.addView(page.view, LayoutParams(-1, 0, 1f))
        refreshPermissions = page.refresh
        page.refresh?.invoke()
    }

    fun back(): Boolean {
        if (stack.isEmpty()) return false
        clearPage()
        stack.removeAt(stack.lastIndex)
        if (stack.isEmpty()) select() else display(stack.last())
        return true
    }
}

internal class SettingsList @JvmOverloads constructor(
    context: Context,
    private val accent: Int = context.getColor(android.R.color.holo_blue_light)
) : ScrollView(context) {
    private val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    init {
        addView(rows)
        isFocusableInTouchMode = true
    }

    private fun row(view: View, height: Int = 72) {
        rows.addView(view, LinearLayout.LayoutParams(-1, if (height < 0) -2 else px(height)).apply {
            bottomMargin = px(10)
        })
    }

    private fun label(value: CharSequence, size: Float = 21f) = TextView(context).apply {
        text = value
        textSize = size
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(Color.WHITE)
    }

    fun controlRow(control: View, value: TextView) {
        row(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(control, LinearLayout.LayoutParams(0, -1, 1f))
            addView(value, px(90), -2)
        }, 56)
    }

    fun note(title: Int) = info(context.getString(title))

    fun info(text: String, viewId: Int = View.NO_ID) = row(label(text, 18f).apply {
        id = viewId
        setTextColor(MUTED)
        setPadding(px(12), px(8), px(12), px(8))
    }, -1)

    fun entry(title: Int, value: String = "", viewId: Int = View.NO_ID, click: () -> Unit): TextView {
        val line = LinearLayout(context).apply {
            id = viewId
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(22), 0, px(22), 0)
            background = fill(PANEL)
            setOnClickListener { click() }
        }
        line.addView(label(context.getString(title)), LinearLayout.LayoutParams(0, -1, 1f))
        val summary = label(value, 18f).apply {
            setTextColor(MUTED)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
        }
        line.addView(summary, LinearLayout.LayoutParams(0, -1, 1f))
        line.addView(label(context.getString(R.string.center_arrow), 28f).apply {
            setTextColor(accent)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }, px(38), -1)
        row(line)
        return summary
    }

    fun toggle(title: Int, checked: Boolean, viewId: Int = View.NO_ID, change: (Boolean) -> Unit) {
        row(Switch(context).apply {
            id = viewId
            setText(title)
            textSize = 20f
            setTextColor(Color.WHITE)
            background = fill(PANEL)
            setPadding(px(22), 0, px(22), 0)
            isChecked = checked
            setOnCheckedChangeListener { _, value -> change(value) }
        })
    }

    fun choose(title: Int, labels: List<String>, initial: Int, change: (Int) -> Unit) {
        val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val name = context.getString(title)
        val caption = label(if (initial < 0) context.getString(R.string.center_custom, name) else name)
        line.addView(caption, LinearLayout.LayoutParams(0, -1, 1.3f))
        val choices = LinearLayout(context)
        line.addView(choices, LinearLayout.LayoutParams(0, -1, 4f))
        fun select(index: Int) {
            for (i in labels.indices) choices.getChildAt(i).mark(i == index, accent)
        }
        labels.forEachIndexed { index, option ->
            choices.addView(control(title) {
                change(index)
                caption.text = name
                select(index)
            }.apply { text = option }, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = px(8) })
        }
        select(initial)
        row(line, 64)
    }

    fun owner(profile: DesktopProfile, changed: (String, String) -> Unit) {
        val line = LinearLayout(context)
        fun field(viewId: Int, hint: Int, max: Int, value: String) = EditText(context).apply {
            id = viewId
            setHint(hint)
            setHintTextColor(MUTED)
            setSingleLine()
            setTextColor(Color.WHITE)
            filters = arrayOf(InputFilter.LengthFilter(max))
            setText(value)
            line.addView(this, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = px(16) })
        }
        val owner = field(R.id.desktop_owner, R.string.desktop_owner, 12, profile.owner)
        val signature = field(R.id.desktop_greeting, R.string.desktop_greeting, 22, profile.greeting)
        listOf(owner, signature).forEach {
            it.onEdited { changed(owner.text.toString().trim(), signature.text.toString().trim()) }
        }
        row(line)
    }

    fun layouts(current: PanelOrder, change: (PanelOrder) -> Unit) {
        val cards = LinearLayout(context)
        val titles = listOf(R.string.order_classic, R.string.order_music, R.string.order_shortcuts)
        val symbols = listOf(R.string.center_car, R.string.center_quick, R.string.center_music)
        fun select(order: PanelOrder) {
            for (i in titles.indices) {
                val card = cards.getChildAt(i) as LinearLayout
                card.isSelected = order.ordinal == i
                card.background = fill(PANEL, if (card.isSelected) accent else Color.TRANSPARENT)
                (card.getChildAt(1) as TextView).setTextColor(if (card.isSelected) accent else Color.WHITE)
            }
        }
        PanelOrder.entries.forEach { order ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(px(14), px(14), px(14), px(4))
                setOnClickListener { select(order); change(order) }
            }
            val demo = LinearLayout(context)
            for (i in order.slots) {
                demo.addView(label(context.getString(symbols[i]), 15f).apply {
                    gravity = Gravity.CENTER
                    background = fill(listOf(0xff37556b, 0xff324557, 0xff43536a)[i].toInt())
                }, LinearLayout.LayoutParams(0, -1, 1f).apply { setMargins(px(3), 0, px(3), 0) })
            }
            card.addView(demo, -1, px(56))
            card.addView(label(context.getString(titles[order.ordinal])).apply {
                gravity = Gravity.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }, -1, px(50))
            cards.addView(card, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = px(10) })
        }
        select(current)
        row(cards, 134)
    }
}

internal fun EditText.onEdited(change: () -> Unit) {
    addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(text: Editable?) = change()
    })
}
