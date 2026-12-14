package com.owo233.tcqt.features.appearance.liquidglass

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.children
import androidx.core.view.isGone
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal object NewViewTabContentLayout {
    private const val TAB_MIN_WIDTH_DP = 76f
    private const val SCREEN_MARGIN_DP = 28f
    private const val ICON_ONLY_BASIS_DP = 24f

    fun hugContentWidth(tabRow: ViewGroup, density: Float): Int? {
        val visible = tabRow.children.filter { !it.isGone }.toList()
        if (visible.isEmpty()) return null
        val unspecified = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val iconOnly = visible.all { TabContentAligner.findTitleCandidate(it) == null }
        var widest = 0
        visible.forEach { tab ->
            tab.measure(unspecified, unspecified)
            widest = max(widest, if (iconOnly) (ICON_ONLY_BASIS_DP * density).roundToInt() else max(tab.measuredWidth, TabViewOperations.leafContentWidth(tab)))
        }
        val pad = (4f * density).roundToInt()
        val minimumTabWidth = (TAB_MIN_WIDTH_DP * density).roundToInt()
        var tabWidth = max(minimumTabWidth, widest)
        val maxTotal = tabRow.resources.displayMetrics.widthPixels - (SCREEN_MARGIN_DP * density).roundToInt() * 2
        tabWidth = min(tabWidth, max(1, (maxTotal - pad * 2) / visible.size))
        visible.forEach { tab ->
            val lp = tab.layoutParams ?: return@forEach
            lp.width = tabWidth
            (lp as? LinearLayout.LayoutParams)?.weight = 0f
            tab.layoutParams = lp
        }
        tabRow.setPadding(pad, 0, pad, 0)
        return tabWidth * visible.size + pad * 2
    }

    fun contentBarHeight(tabRow: ViewGroup, fallback: Int): Int {
        if (fallback <= 0) return 0
        var top = Int.MAX_VALUE
        var bottom = 0
        tabRow.children.filter { !it.isGone }.forEach { tab ->
            val bounds = intArrayOf(Int.MAX_VALUE, 0)
            collectLeafBounds(tab, 0, bounds)
            if (bounds[0] < bounds[1]) {
                top = min(top, tab.top + bounds[0])
                bottom = max(bottom, tab.top + bounds[1])
            }
        }
        val symmetric = if (top == Int.MAX_VALUE) fallback else bottom + top
        return if (symmetric in 1 until fallback) symmetric else fallback
    }

    fun collectLeafBounds(view: View, offset: Int, out: IntArray) {
        if (view.visibility != View.VISIBLE) return
        if (view is ViewGroup) {
            view.children.forEach { collectLeafBounds(it, offset + it.top, out) }
            return
        }
        if (view.width > 0 && view.height > 0) {
            out[0] = min(out[0], offset)
            out[1] = max(out[1], offset + view.height)
        }
    }

}
