package com.owo233.tcqt.features.appearance.liquidglass

import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.view.isGone
import java.lang.reflect.Field
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 统一的 Tab 内容识别与纵向居中对齐器，供 Classic 与 NewView 两条路径共用。
 *
 * 全程基于宿主视图当帧真实几何、布局约束与图形绘制边界推导目标偏移，
 * 不依赖固定 dp 经验值，也不在 preDraw 热路径上分配临时对象。
 */
internal object TabContentAligner {

    private class TabParts {
        var icon: View? = null
        var isExplicitTabIcon: Boolean = false
        var title: TextView? = null

        fun reset() {
            icon = null
            isExplicitTabIcon = false
            title = null
        }
    }

    private val parts = TabParts()
    private val solved = FloatArray(2)
    private val fallbackBounds = IntArray(2)
    private val glyphFieldCache = ConcurrentHashMap<Class<*>, Array<Field>>()

    fun isBadge(view: View): Boolean {
        val name = view.javaClass.name
        return name.contains("Badge", ignoreCase = true) ||
            name.contains("RedTouch", ignoreCase = true)
    }

    fun isTitleCandidate(view: View): Boolean =
        view is TextView && !view.text.isNullOrBlank() && !isBadge(view)

    fun isUsableTitle(title: View, requireMeasuredHeight: Boolean = true): Boolean {
        if (title.visibility != View.VISIBLE) return false
        if (requireMeasuredHeight && title.height <= 0) return false
        val lp = title.layoutParams ?: return true
        return lp.width != 0 && lp.height != 0
    }

    fun findTitleCandidate(view: View): TextView? {
        if (view is TextView && isTitleCandidate(view)) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findTitleCandidate(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    fun findTabIcon(view: View): View? {
        if (QQTabLocator.isTabIcon(view)) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findTabIcon(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun collectTabParts(view: View, out: TabParts) {
        if (QQTabLocator.isTabIcon(view)) {
            if (!out.isExplicitTabIcon) {
                out.icon = view
                out.isExplicitTabIcon = true
            }
        } else if (out.icon == null && view is ImageView && !isBadge(view)) {
            out.icon = view
        }
        if (out.title == null && view is TextView && isTitleCandidate(view)) {
            out.title = view
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectTabParts(view.getChildAt(i), out)
            }
        }
    }

    private fun isSubBounds(bounds: Rect, icon: View): Boolean =
        bounds.width() > 0 &&
            bounds.height() in 1 until icon.height &&
            bounds.top >= 0 &&
            bounds.bottom <= icon.height &&
            abs(bounds.left + bounds.right - icon.width) <= max(4, icon.width / 16)

    /**
     * 读取图标控件内部图形的实时绘制边界（例如满格画布中的 LottieDrawable.bounds）。
     *
     * 按类缓存反射字段列表并直接读取实时对象，避免缓存过期 Rect 或在热路径触发分配。
     */
    fun resolveGlyphBounds(icon: View): Rect? {
        if (icon.height <= 0) return null
        if (icon is ImageView) {
            val bounds = icon.drawable?.bounds
            if (bounds != null && isSubBounds(bounds, icon)) return bounds
        }
        val fields = glyphFieldCache.getOrPut(icon.javaClass) { collectGlyphFields(icon.javaClass) }
        for (field in fields) {
            val bounds = runCatching {
                when (val value = field.get(icon)) {
                    is Drawable -> value.bounds
                    is Rect -> value
                    else -> null
                }
            }.getOrNull() ?: continue
            if (isSubBounds(bounds, icon)) return bounds
        }
        return null
    }

    private fun collectGlyphFields(startClass: Class<*>): Array<Field> {
        val drawableFields = ArrayList<Field>()
        val rectFields = ArrayList<Field>()
        var cls: Class<*>? = startClass
        while (cls != null && cls != View::class.java) {
            for (field in cls.declaredFields) {
                val type = field.type
                val targetList = when {
                    Drawable::class.java.isAssignableFrom(type) -> drawableFields
                    Rect::class.java.isAssignableFrom(type) -> rectFields
                    else -> continue
                }
                if (runCatching { field.isAccessible = true }.isSuccess) {
                    targetList.add(field)
                }
            }
            cls = cls.superclass
        }
        if (drawableFields.isEmpty() && rectFields.isEmpty()) return emptyArray()
        val combined = ArrayList<Field>(drawableFields.size + rectFields.size)
        combined.addAll(drawableFields)
        combined.addAll(rectFields)
        return combined.toTypedArray()
    }

    /**
     * 判断标题是否被父容器底部锚定，从而随容器增高被向下拉离图标。
     */
    private fun isBottomAnchored(title: View, parent: ViewGroup, icon: View): Boolean {
        return when (parent) {
            is RelativeLayout -> {
                val lp = title.layoutParams as? RelativeLayout.LayoutParams ?: return false
                if (lp.getRule(RelativeLayout.ALIGN_PARENT_BOTTOM) != 0) return true
                if (lp.getRule(RelativeLayout.ALIGN_PARENT_TOP) != 0 ||
                    lp.getRule(RelativeLayout.BELOW) != 0
                ) return false
                val anchorId = lp.getRule(RelativeLayout.ALIGN_BOTTOM)
                if (anchorId != 0 && anchorId != icon.id) {
                    val anchor = findDirectChildById(parent, anchorId)
                    if (anchor != null && anchor.bottom >= parent.height - 1) return true
                }
                false
            }
            is FrameLayout -> {
                val lp = title.layoutParams as? FrameLayout.LayoutParams ?: return false
                (lp.gravity and Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM
            }
            else -> false
        }
    }

    private fun findDirectChildById(parent: ViewGroup, id: Int): View? {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.id == id) return child
        }
        return null
    }

    /**
     * 计算图标与标题的目标绝对 `translationY`（写入 `out[0]` 与 `out[1]`）。
     */
    internal fun solveAlignment(
        targetCellHeight: Int,
        iconTop: Int,
        iconHeight: Int,
        glyphTop: Int,
        glyphBottom: Int,
        hasTitle: Boolean,
        titleTop: Int,
        titleHeight: Int,
        containerStretch: Int,
        nativeCanvasHeight: Int,
        out: FloatArray,
    ) {
        val hasGlyph = glyphBottom > glyphTop && (glyphBottom - glyphTop) < iconHeight
        if (!hasTitle) {
            val top = if (hasGlyph) iconTop + glyphTop else iconTop
            val bottom = if (hasGlyph) iconTop + glyphBottom else iconTop + iconHeight
            out[0] = (targetCellHeight - (bottom - top)) * 0.5f - top
            out[1] = 0f
            return
        }
        val nativeTitleTop = titleTop - containerStretch
        if (hasGlyph) {
            val glyphTopInTab = iconTop + glyphTop
            val glyphBottomInTab = iconTop + glyphBottom
            val glyphHeight = glyphBottom - glyphTop
            val nativeGap = nativeTitleTop - glyphBottomInTab
            val groupHeight = glyphHeight + nativeGap + titleHeight
            val groupTop = (targetCellHeight - groupHeight) * 0.5f
            out[0] = groupTop - glyphTopInTab
            out[1] = groupTop + glyphHeight + nativeGap - titleTop
        } else if (iconTop + iconHeight > nativeTitleTop) {
            // 满格画布但图形边界尚未就绪：按原生画布高居中并同步抵消容器拉伸。
            val iconTy = (targetCellHeight - nativeCanvasHeight) * 0.5f - iconTop
            out[0] = iconTy
            out[1] = iconTy - containerStretch
        } else {
            val nativeGap = nativeTitleTop - (iconTop + iconHeight)
            val groupHeight = iconHeight + nativeGap + titleHeight
            val groupTop = (targetCellHeight - groupHeight) * 0.5f
            out[0] = groupTop - iconTop
            out[1] = groupTop + iconHeight + nativeGap - titleTop
        }
    }

    /**
     * 对齐 Tab 行内所有可见 Tab 的图标、标题与角标。
     */
    fun alignRow(tabRow: ViewGroup, targetHeight: Int, nativeHeight: Int = 0) {
        if (tabRow is LinearLayout && tabRow.gravity != Gravity.CENTER_VERTICAL) {
            tabRow.gravity = Gravity.CENTER_VERTICAL
        }
        var rowGlyphTop = 0
        var rowGlyphBottom = 0
        var rowIconClass: Class<*>? = null
        var rowIconHeight = 0
        for (i in 0 until tabRow.childCount) {
            val tab = tabRow.getChildAt(i)
            if (tab.isGone || tab.height <= 0) continue
            parts.reset()
            collectTabParts(tab, parts)
            val icon = parts.icon
            parts.reset()
            if (icon != null && icon.height > 0) {
                val glyph = resolveGlyphBounds(icon)
                if (glyph != null) {
                    rowGlyphTop = glyph.top
                    rowGlyphBottom = glyph.bottom
                    rowIconClass = icon.javaClass
                    rowIconHeight = icon.height
                    break
                }
            }
        }
        for (i in 0 until tabRow.childCount) {
            val tab = tabRow.getChildAt(i)
            if (tab.isGone || tab.height <= 0) continue
            if (tab is LinearLayout) {
                if (tab.gravity != Gravity.CENTER) tab.gravity = Gravity.CENTER
                if (tab.clipChildren) tab.clipChildren = false
                if (tab.clipToPadding) tab.clipToPadding = false
            }
            val targetCellH = when {
                targetHeight <= 0 -> tab.height
                tab.layoutParams?.height == ViewGroup.LayoutParams.MATCH_PARENT -> targetHeight
                tab.height > targetHeight -> targetHeight
                else -> tab.height
            }

            parts.reset()
            collectTabParts(tab, parts)
            val icon = parts.icon
            val rawTitle = parts.title
            parts.reset()

            if (icon != null && icon.height > 0) {
                val iconTop = relativeLayoutTop(icon, tab)
                val glyph = resolveGlyphBounds(icon)
                val effectiveGlyphTop: Int
                val effectiveGlyphBottom: Int
                if (glyph != null) {
                    effectiveGlyphTop = glyph.top
                    effectiveGlyphBottom = glyph.bottom
                } else if (rowGlyphBottom > rowGlyphTop &&
                    icon.javaClass === rowIconClass &&
                    icon.height == rowIconHeight
                ) {
                    effectiveGlyphTop = rowGlyphTop
                    effectiveGlyphBottom = rowGlyphBottom
                } else {
                    effectiveGlyphTop = 0
                    effectiveGlyphBottom = 0
                }
                val hasGlyphBaseline = effectiveGlyphBottom > effectiveGlyphTop
                val usableTitle = rawTitle?.takeIf { isUsableTitle(it, requireMeasuredHeight = true) }
                val hasExplicitCanvas = (hasGlyphBaseline || QQTabLocator.isTabIcon(icon)) &&
                    (icon.layoutParams?.height ?: 0) > 0
                val nativeCanvasH = when {
                    hasExplicitCanvas -> icon.height
                    nativeHeight > 0 -> nativeHeight
                    else -> icon.height
                }
                val titleParent = usableTitle?.parent as? ViewGroup
                val stretch = if (usableTitle != null && titleParent != null &&
                    isBottomAnchored(usableTitle, titleParent, icon)
                ) {
                    val nativeContainerH = when {
                        hasExplicitCanvas -> icon.height
                        nativeHeight > 0 -> nativeHeight
                        else -> titleParent.height
                    }
                    titleParent.height - nativeContainerH
                } else {
                    0
                }
                solveAlignment(
                    targetCellHeight = targetCellH,
                    iconTop = iconTop,
                    iconHeight = icon.height,
                    glyphTop = effectiveGlyphTop,
                    glyphBottom = effectiveGlyphBottom,
                    hasTitle = usableTitle != null,
                    titleTop = if (usableTitle != null) relativeLayoutTop(usableTitle, tab) else 0,
                    titleHeight = usableTitle?.height ?: 0,
                    containerStretch = stretch,
                    nativeCanvasHeight = nativeCanvasH,
                    out = solved,
                )
                applyTranslationY(icon, solved[0])
                if (usableTitle != null) applyTranslationY(usableTitle, solved[1])
                applyTranslationYToBadges(tab, icon, usableTitle, solved[0])
            } else {
                fallbackBounds[0] = Int.MAX_VALUE
                fallbackBounds[1] = 0
                collectContentBounds(tab, 0, tab.height, fallbackBounds)
                if (fallbackBounds[0] < fallbackBounds[1]) {
                    val offset = (targetCellH - fallbackBounds[0] - fallbackBounds[1]) * 0.5f
                    if (tab is ViewGroup) {
                        for (j in 0 until tab.childCount) {
                            applyTranslationY(tab.getChildAt(j), offset)
                        }
                    }
                }
            }
        }
    }

    private fun applyTranslationY(view: View, target: Float) {
        if (abs(view.translationY - target) >= 0.5f) {
            view.translationY = target
        }
    }

    private fun containsDescendant(container: View, target: View?): Boolean {
        var current = target?.parent
        while (current is View) {
            if (current === container) return true
            current = current.parent
        }
        return false
    }

    private fun applyTranslationYToBadges(
        view: View,
        icon: View,
        title: View?,
        target: Float,
    ) {
        if (view === icon || view === title) return
        if (isBadge(view) && !containsDescendant(view, icon) && !containsDescendant(view, title)) {
            applyTranslationY(view, target)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyTranslationYToBadges(view.getChildAt(i), icon, title, target)
            }
        }
    }

    private fun relativeLayoutTop(view: View, ancestor: View): Int {
        var result = 0
        var current: View? = view
        while (current != null && current !== ancestor) {
            result += current.top
            if (current !== view) result += current.translationY.toInt()
            current = current.parent as? View
        }
        return result
    }

    private fun collectContentBounds(view: View, offset: Int, tabHeight: Int, out: IntArray) {
        if (view.visibility != View.VISIBLE || view.width <= 0 || view.height <= 0) return
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                collectContentBounds(child, offset + child.top, tabHeight, out)
            }
            return
        }
        if (view.height >= tabHeight * 0.9f && view.width >= view.rootView.width * 0.25f) return
        out[0] = min(out[0], offset)
        out[1] = max(out[1], offset + view.height)
    }
}
