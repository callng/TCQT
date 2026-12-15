package com.owo233.tcqt.features.appearance.liquidglass

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs
import kotlin.math.max

/** Classic 和 NewView 都保留原生 Tab 点击，只接管横向拖拽。 */
internal abstract class FloatingBarTouchLayout(context: Context) : FrameLayout(context) {
    val barAnchor = FloatingBarAnchor(resources.displayMetrics.density)
    private val verticalRelease = max(ViewConfiguration.get(context).scaledTouchSlop.toFloat(), 50f)
    private var driver: DropletGestureDriver? = null
    private var downX = 0f
    private var downY = 0f
    private var ancestorsBlocked = false

    private fun View.navigationBottom(): Int? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            rootWindowInsets?.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())?.bottom
        } else {
            ViewCompat.getRootWindowInsets(this)
                ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars())?.bottom
        }

    fun initialBottomMargin(tab: View, position: FloatingBottomBarPosition): Int =
        barAnchor.margin(position, paddingBottom, tab.navigationBottom() ?: tab.paddingBottom)

    fun syncPosition(position: FloatingBottomBarPosition) {
        val lp = layoutParams as? FrameLayout.LayoutParams ?: return
        val desired = barAnchor.margin(position, paddingBottom, navigationBottom())
        if (lp.bottomMargin == desired) return
        lp.bottomMargin = desired
        layoutParams = lp
    }

    fun setDragHandler(handler: DropletGestureDriver) {
        driver = handler
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(event)
        when (event.actionMasked) {
            // 子项拒绝 DOWN 时容器收不到后续 UP/CANCEL，此时不能启动按压或锁住外层手势。
            MotionEvent.ACTION_DOWN -> if (handled && driver?.onDown(event) == true) {
                downX = event.x
                downY = event.y
                ancestorsBlocked = true
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> if (ancestorsBlocked) {
                val dy = abs(event.y - downY)
                if (dy > verticalRelease && dy > abs(event.x - downX)) {
                    ancestorsBlocked = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (ancestorsBlocked) {
                    ancestorsBlocked = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
                driver?.onEnd(cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL)
            }
        }
        return handled
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean =
        (event.actionMasked == MotionEvent.ACTION_MOVE && driver?.onMove(event) == true) ||
            super.onInterceptTouchEvent(event)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handler = driver
        if (handler?.dragging != true) return super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_MOVE) handler.onMove(event)
        return true
    }
}
