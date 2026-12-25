package com.yohuadan.bj40launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.util.concurrent.Executor

/** The app drawer may hide an app without making its explicit shortcut unavailable. */
internal class ShortcutPicker(
    context: Context,
    private val slot: CarShortcut?,
    private val executor: Executor,
    private val save: (ComponentName?) -> Unit,
    private val hiddenChanged: () -> Unit
) : LinearLayout(context) {
    private val prefs = context.platformPrefs()
    private val selected = slot?.let { context.mappedApp(it) }
    private val hidden = prefs.getStringSet("hidden", emptySet()).orEmpty().toMutableSet()
    private val list = ListView(context).apply {
        id = R.id.platform_targets
        choiceMode = if (slot == null) ListView.CHOICE_MODE_MULTIPLE else ListView.CHOICE_MODE_SINGLE
    }
    private val hint = TextView(context).apply {
        textSize = 16f
        gravity = Gravity.CENTER_VERTICAL
        setTextColor(Color.LTGRAY)
    }
    private val search = EditText(context).apply {
        id = R.id.platform_search
        setHint(R.string.platform_search)
        setSingleLine()
        textSize = 18f
        setTextColor(Color.WHITE)
        setHintTextColor(Color.LTGRAY)
        imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI
    }
    private var counts = emptyMap<String, Int>()
    private var generation = 0
    private var targets: List<TargetApp>? = null
    private var filtered = emptyList<TargetApp>()

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    init {
        id = R.id.platform_picker_view
        orientation = VERTICAL
        isFocusableInTouchMode = true
        addView(search, -1, dp(52))
        addView(hint, -1, dp(44))
        addView(list, LayoutParams(-1, 0, 1f))
        search.onEdited { render() }
        list.setOnItemClickListener { _, _, index, _ ->
            val component = filtered[index].component
            if (slot == null) {
                if (list.isItemChecked(index)) hidden.add(component.packageName)
                else hidden.remove(component.packageName)
                prefs.edit().putStringSet("hidden", hidden.toSet()).apply()
                hiddenChanged()
            } else if (context.resolveShortcut(slot, component) != null) save(component)
            else unavailable()
        }
        if (slot != null) {
            list.setOnItemLongClickListener { _, _, index, _ ->
                preview(filtered[index].component)
                true
            }
            val actions = LinearLayout(context)
            if (selected != null) actions.addView(Button(context).apply {
                id = R.id.platform_test
                setText(R.string.platform_test)
                setOnClickListener { preview(selected) }
            }, LayoutParams(0, -1, 1f))
            actions.addView(Button(context).apply {
                setText(R.string.platform_default)
                setOnClickListener { save(null) }
            }, LayoutParams(0, -1, 1f))
            addView(actions, -1, dp(56))
        }
    }

    private fun unavailable() {
        LauncherToast.show(context, R.string.platform_missing)
        reload()
    }

    private fun preview(component: ComponentName) {
        val key = slot ?: return
        runCatching { context.startActivity(context.mappedIntent(key, component)) }
            .onFailure { unavailable() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        reload()
    }

    fun reload() {
        val version = ++generation
        val app = context.applicationContext
        if (targets == null) hint.setText(R.string.apps_loading)
        executor.execute {
            val choices = runCatching { app.launchTargets(slot == CarShortcut.HOME) }.getOrDefault(emptyList())
            val rows = if (slot == null) choices.filterNot { it.component.packageName == ANDROID_SETTINGS_PACKAGE }
                .distinctBy { it.component.packageName }
            else choices.sortedByDescending { it.component == selected }
            post {
                if (isAttachedToWindow && version == generation) {
                    counts = rows.groupingBy { it.component.packageName }.eachCount()
                    targets = rows
                    render()
                }
            }
        }
    }

    private fun render() {
        val all = targets ?: return
        val query = search.text.toString().trim()
        filtered = all.filter { it.matchesShortcut(query) }
        hint.setText(when {
            all.isEmpty() -> R.string.platform_no_apps
            filtered.isEmpty() -> R.string.platform_no_match
            slot == null -> R.string.platform_hidden_hint
            selected != null && all.none { it.component == selected } -> R.string.platform_repair
            slot == CarShortcut.HOME -> R.string.platform_home_hint
            else -> R.string.platform_select_hint
        })
        val row = if (slot == null) android.R.layout.simple_list_item_multiple_choice
            else android.R.layout.simple_list_item_single_choice
        list.clearChoices()
        list.adapter = ArrayAdapter(context, row, filtered.map {
            val name = it.component.packageName
            val detail = if (counts[name] == 1) name else it.component.flattenToShortString()
            context.getString(R.string.platform_target, it.label, detail)
        })
        filtered.forEachIndexed { index, item ->
            list.setItemChecked(index, if (slot == null) item.component.packageName in hidden
                else item.component == selected)
        }
    }
}
