package com.owo233.tcqt.features.general

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.owo233.tcqt.R
import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.QQVersion
import com.owo233.tcqt.core.env.isFlagEnabled
import com.owo233.tcqt.core.env.load
import com.owo233.tcqt.core.hook.hookAfter
import com.owo233.tcqt.core.hook.hookBefore
import com.owo233.tcqt.core.log.Log
import com.owo233.tcqt.core.reflect.invoke
import kotlinx.serialization.json.Json
import java.lang.reflect.Method
import androidx.core.view.isGone

@RegisterAction
object SettingSearchHistory : Feature(
    key = "setting_search_history",
    name = "保存设置搜索历史",
    desc = "在 QQ 设置搜索页展示最近点击过的搜索关键字，可选直接进入搜索结果功能。",
    requires = Requires(minQQVersion = QQVersion.QQ_9_2_5, host = Requires.Host.QQOnly),
) {

    private const val FRAGMENT_CLASS = "com.tencent.mobileqq.setting.search.FunctionSearchFragment"
    private const val SEARCH_BAR_CLASS = "com.tencent.mobileqq.widget.search.QUISearchBar"
    private const val LIST_ADAPTER_CLASS = "com.tencent.mobileqq.widget.listitem.QUIListItemAdapter"
    private const val SEARCH_TITLE_EXTRA = "setting_search_title"
    private const val DIRECT_ENTER_FLAG = 0

    private val options by multiIntOption(
        settingKey = "options",
        name = "可选项",
        defaultValue = 0,
        options = listOf("点击结果直接进入功能"),
    )

    private var historyJson by stringOption("history", "搜索历史", isHide = true)

    private val store = SettingSearchHistoryStore(
        read = { historyJson },
        write = { historyJson = it },
        onFailure = { Log.e("保存设置搜索历史失败", it) },
    )

    override fun install() {
        val fragmentClass = load(FRAGMENT_CLASS) ?: return
        registerDirectEnterCallback()

        fragmentClass
            .getDeclaredMethod("onViewCreated", View::class.java, Bundle::class.java)
            .hookAfter { param ->
                val root = param.args[0] as? RelativeLayout ?: return@hookAfter
                attachHistoryPanel(root)
            }

        fragmentClass
            .getDeclaredMethod("onResume")
            .hookAfter { param ->
                val root = param.thisObject?.invoke("getView") as? View ?: return@hookAfter
                val controller = root.getTag(R.id.tcqt_tag_setting_search_history) as? HistoryPanelController
                    ?: return@hookAfter
                controller.syncVisibility()
            }

        val routeMethod = findRouteMethod(fragmentClass) ?: return
        routeMethod.hookBefore { param ->
            val root = param.thisObject?.invoke("getView") as? View ?: return@hookBefore
            val controller = root.getTag(R.id.tcqt_tag_setting_search_history) as? HistoryPanelController
                ?: return@hookBefore
            val keyword = controller.currentKeyword()
            if (keyword.isNotEmpty()) {
                store.add(keyword)
            }
        }
    }

    private fun registerDirectEnterCallback() {
        hostApp.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (!options.isFlagEnabled(DIRECT_ENTER_FLAG)) return
                val title = activity.intent?.getStringExtra(SEARCH_TITLE_EXTRA)
                if (title.isNullOrEmpty()) return
                scheduleDirectEnter(activity, title, attempt = 0)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    private fun scheduleDirectEnter(activity: Activity, title: String, attempt: Int) {
        val decorView = activity.window?.decorView ?: return
        val delayMs = if (attempt == 0) 150L else 170L
        decorView.postDelayed({
            if (activity.isFinishing || activity.isDestroyed) return@postDelayed
            if (activity.intent?.getStringExtra(SEARCH_TITLE_EXTRA) != title) return@postDelayed
            val result = tryDirectEnter(activity, decorView, title)
            if (result == DirectEnterOutcome.RETRY && attempt == 0) {
                scheduleDirectEnter(activity, title, attempt = 1)
            }
        }, delayMs)
    }

    private fun tryDirectEnter(activity: Activity, root: View, title: String): DirectEnterOutcome {
        val recyclerView = findQuiRecyclerView(root) ?: return DirectEnterOutcome.RETRY
        val adapter = recyclerView.invoke("getAdapter") ?: return DirectEnterOutcome.RETRY
        val lookupMethod = findAdapterLookupMethod(adapter.javaClass) ?: return DirectEnterOutcome.STOP
        val pair = lookupMethod.invoke(adapter, title) ?: return DirectEnterOutcome.RETRY

        val position = (pair.invoke("getFirst") as? Number)?.toInt() ?: return DirectEnterOutcome.STOP
        val listItem = pair.invoke("getSecond") ?: return DirectEnterOutcome.STOP
        val itemView = resolveItemView(recyclerView, listItem, position)
        if (itemView != null) {
            return clickIfNavigable(activity, itemView)
        }

        recyclerView.invoke("scrollToPosition", position)
        recyclerView.post {
            if (activity.isFinishing || activity.isDestroyed) return@post
            if (activity.intent?.getStringExtra(SEARCH_TITLE_EXTRA) != title) return@post
            val boundView = resolveItemView(recyclerView, listItem, position) ?: return@post
            clickIfNavigable(activity, boundView)
        }
        return DirectEnterOutcome.HANDLED
    }

    private fun clickIfNavigable(activity: Activity, itemView: View): DirectEnterOutcome {
        if (containsCompoundButton(itemView) || !itemView.hasOnClickListeners()) {
            return DirectEnterOutcome.STOP
        }
        activity.intent?.putExtra(SEARCH_TITLE_EXTRA, "")
        itemView.performClick()
        return DirectEnterOutcome.HANDLED
    }

    private fun findQuiRecyclerView(view: View): ViewGroup? {
        if (view is ViewGroup) {
            if (isRecyclerView(view.javaClass)) {
                val adapter = runCatching { view.invoke("getAdapter") }.getOrNull()
                if (adapter != null && isQuiListItemAdapter(adapter.javaClass)) {
                    return view
                }
            }
            for (index in 0 until view.childCount) {
                val found = findQuiRecyclerView(view.getChildAt(index))
                if (found != null) return found
            }
        }
        return null
    }

    private fun isRecyclerView(clazz: Class<*>): Boolean {
        var current: Class<*>? = clazz
        while (current != null) {
            if (current.name == "androidx.recyclerview.widget.RecyclerView") return true
            current = current.superclass
        }
        return false
    }

    private fun isQuiListItemAdapter(clazz: Class<*>): Boolean {
        var current: Class<*>? = clazz
        while (current != null) {
            if (current.name == LIST_ADAPTER_CLASS) return true
            current = current.superclass
        }
        return false
    }

    private fun findAdapterLookupMethod(adapterClass: Class<*>): Method? {
        var current: Class<*>? = adapterClass
        while (current != null) {
            val match = current.declaredMethods.firstOrNull { method ->
                method.parameterTypes.size == 1 &&
                    method.parameterTypes[0] == String::class.java &&
                    method.returnType.name == "kotlin.Pair"
            }
            if (match != null) {
                match.isAccessible = true
                return match
            }
            current = current.superclass
        }
        return null
    }

    private fun resolveItemView(recyclerView: ViewGroup, listItem: Any, position: Int): View? {
        val directView = findItemViewMethod(listItem.javaClass)?.let { method ->
            runCatching { method.invoke(listItem) as? View }.getOrNull()
        }
        if (directView != null && directView.isAttachedToWindow) return directView

        val holder = runCatching { recyclerView.invoke("findViewHolderForAdapterPosition", position) }.getOrNull()
            ?: return null
        val itemViewField = holder.javaClass.fields.firstOrNull { it.name == "itemView" } ?: return null
        return itemViewField.get(holder) as? View
    }

    private fun findItemViewMethod(itemClass: Class<*>): Method? {
        var current: Class<*>? = itemClass
        while (current != null) {
            val match = current.declaredMethods.firstOrNull { method ->
                method.parameterTypes.isEmpty() && method.returnType == View::class.java
            }
            if (match != null) {
                match.isAccessible = true
                return match
            }
            current = current.superclass
        }
        return null
    }

    private fun containsCompoundButton(view: View): Boolean {
        if (view is CompoundButton) return true
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                if (containsCompoundButton(view.getChildAt(index))) return true
            }
        }
        return false
    }

    private enum class DirectEnterOutcome { HANDLED, RETRY, STOP }

    private fun findRouteMethod(fragmentClass: Class<*>): Method? =
        fragmentClass.declaredMethods.firstOrNull { method ->
            method.returnType == Void.TYPE &&
                method.parameterTypes.size == 2 &&
                method.parameterTypes[0] == Context::class.java &&
                method.parameterTypes[1].name.startsWith("com.tencent.mobileqq.setting.")
        }

    private fun attachHistoryPanel(root: RelativeLayout) {
        if (root.getTag(R.id.tcqt_tag_setting_search_history) != null) return
        val searchBar = findSearchBar(root) ?: return
        val inputWidget = searchBar.invoke("getInputWidget") as? EditText ?: return

        val panel = SearchHistoryPanel(
            context = root.context,
            onTagClick = { keyword ->
                inputWidget.setText(keyword)
                inputWidget.setSelection(keyword.length)
            },
            onTagLongClick = { keyword ->
                store.remove(keyword)
                val controller = root.getTag(R.id.tcqt_tag_setting_search_history) as? HistoryPanelController
                controller?.refresh()
            },
            onClearClick = {
                store.clear()
                val controller = root.getTag(R.id.tcqt_tag_setting_search_history) as? HistoryPanelController
                controller?.refresh()
            },
        )

        val layoutParams = RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.MATCH_PARENT,
            RelativeLayout.LayoutParams.MATCH_PARENT,
        ).apply {
            addRule(RelativeLayout.BELOW, searchBar.id)
        }

        val insertIndex = root.indexOfChild(searchBar).coerceAtLeast(0)
        root.addView(panel, insertIndex, layoutParams)

        val controller = HistoryPanelController(inputWidget, panel, store)
        root.setTag(R.id.tcqt_tag_setting_search_history, controller)

        inputWidget.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(editable: Editable?) {
                controller.syncVisibility()
            }
        })

        controller.syncVisibility()
    }

    private fun findSearchBar(root: ViewGroup): View? {
        for (index in 0 until root.childCount) {
            val child = root.getChildAt(index)
            if (child.javaClass.name == SEARCH_BAR_CLASS) return child
        }
        return null
    }
}

internal class SettingSearchHistoryStore(
    private val read: () -> String,
    private val write: (String) -> Unit,
    private val onFailure: (Throwable) -> Unit = {},
    private val maxSize: Int = DEFAULT_MAX_SIZE,
) {
    fun load(): List<String> = runCatching {
        val encoded = read()
        if (encoded.isBlank()) return@runCatching emptyList()
        Json.decodeFromString<List<String>>(encoded)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
            .take(maxSize)
    }.onFailure(onFailure).getOrDefault(emptyList())

    fun add(keyword: String): List<String> {
        val normalized = keyword.trim()
        val current = load().toMutableList()
        if (normalized.isEmpty()) return current
        current.remove(normalized)
        current.add(0, normalized)
        while (current.size > maxSize) {
            current.removeAt(current.lastIndex)
        }
        persist(current)
        return current
    }

    fun remove(keyword: String): List<String> {
        val current = load().toMutableList()
        if (current.remove(keyword.trim())) {
            persist(current)
        }
        return current
    }

    fun clear() {
        persist(emptyList())
    }

    private fun persist(items: List<String>) {
        runCatching { write(Json.encodeToString(items)) }.onFailure(onFailure)
    }

    companion object {
        internal const val DEFAULT_MAX_SIZE = 30
    }
}

private class HistoryPanelController(
    private val inputWidget: EditText,
    private val panel: SearchHistoryPanel,
    private val store: SettingSearchHistoryStore,
) {
    fun currentKeyword(): String = inputWidget.text?.toString()?.trim().orEmpty()

    fun syncVisibility() {
        if (currentKeyword().isNotEmpty()) {
            panel.visibility = View.GONE
            return
        }
        refresh()
    }

    fun refresh() {
        val items = store.load()
        if (items.isEmpty()) {
            panel.visibility = View.GONE
            return
        }
        panel.render(items)
        panel.visibility = View.VISIBLE
    }
}

@SuppressLint("ViewConstructor")
private class SearchHistoryPanel(
    context: Context,
    private val onTagClick: (String) -> Unit,
    private val onTagLongClick: (String) -> Unit,
    onClearClick: () -> Unit,
) : ScrollView(context) {
    private val density = context.resources.displayMetrics.density
    private val flowLayout = TagFlowLayout(context, dp(8), dp(8))
    private val titleView: TextView
    private val clearView: TextView

    init {
        overScrollMode = OVER_SCROLL_NEVER
        isVerticalScrollBarEnabled = false
        visibility = GONE

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(16))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        titleView = TextView(context).apply {
            text = "最近搜索"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
        }
        header.addView(
            titleView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )

        clearView = TextView(context).apply {
            text = "清空"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(8), dp(4), dp(2), dp(4))
            setOnClickListener { onClearClick() }
        }
        header.addView(
            clearView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )

        container.addView(
            header,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        container.addView(
            flowLayout,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
            },
        )

        addView(
            container,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )
    }

    fun render(items: List<String>) {
        val night = HookEnv.isNightMode()
        val primaryText = resolveQuiColor("qui_common_text_primary", if (night) 0xFFE5E5E5.toInt() else 0xFF222222.toInt())
        val secondaryText = resolveQuiColor("qui_common_text_secondary", if (night) 0xFF8E8E93.toInt() else 0xFF777777.toInt())
        val chipBg = resolveQuiColor("qui_common_fill_light_primary", if (night) 0xFF262626.toInt() else Color.WHITE)

        titleView.setTextColor(primaryText)
        clearView.setTextColor(secondaryText)

        flowLayout.removeAllViews()
        val maxChipWidth = (context.resources.displayMetrics.widthPixels - dp(32)).coerceAtLeast(dp(120))
        items.forEach { keyword ->
            val chip = TextView(context).apply {
                text = keyword
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setTextColor(primaryText)
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = maxChipWidth
                setPadding(dp(14), dp(7), dp(14), dp(7))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(chipBg)
                }
                setOnClickListener { onTagClick(keyword) }
                setOnLongClickListener {
                    onTagLongClick(keyword)
                    true
                }
            }
            flowLayout.addView(chip)
        }
    }

    @SuppressLint("DiscouragedApi")
    private fun resolveQuiColor(name: String, fallback: Int): Int {
        val resId = context.resources.getIdentifier(name, "color", context.packageName)
        return if (resId != 0) runCatching { ContextCompat.getColor(context, resId) }.getOrDefault(fallback) else fallback
    }

    private fun dp(value: Int): Int = (value * density + 0.5f).toInt()
}

private class TagFlowLayout(
    context: Context,
    private val horizontalGap: Int,
    private val verticalGap: Int,
) : ViewGroup(context) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val maxWidth = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val childWidthSpec = MeasureSpec.makeMeasureSpec(maxWidth.coerceAtLeast(0), MeasureSpec.AT_MOST)
        val childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)

        var lineWidth = 0
        var lineHeight = 0
        var totalHeight = paddingTop + paddingBottom

        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.isGone) continue
            child.measure(childWidthSpec, childHeightSpec)
            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight

            if (lineWidth > 0 && lineWidth + horizontalGap + childWidth > maxWidth) {
                totalHeight += lineHeight + verticalGap
                lineWidth = childWidth
                lineHeight = childHeight
            } else {
                lineWidth = if (lineWidth == 0) childWidth else lineWidth + horizontalGap + childWidth
                lineHeight = maxOf(lineHeight, childHeight)
            }
        }
        totalHeight += lineHeight
        setMeasuredDimension(
            resolveSize(MeasureSpec.getSize(widthMeasureSpec), widthMeasureSpec),
            resolveSize(totalHeight, heightMeasureSpec),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val maxWidth = right - left - paddingLeft - paddingRight
        var cursorX = paddingLeft
        var cursorY = paddingTop
        var lineHeight = 0

        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.isGone) continue
            val childWidth = child.measuredWidth
            val childHeight = child.measuredHeight

            if (cursorX > paddingLeft && cursorX - paddingLeft + childWidth > maxWidth) {
                cursorX = paddingLeft
                cursorY += lineHeight + verticalGap
                lineHeight = 0
            }
            child.layout(cursorX, cursorY, cursorX + childWidth, cursorY + childHeight)
            cursorX += childWidth + horizontalGap
            lineHeight = maxOf(lineHeight, childHeight)
        }
    }
}
