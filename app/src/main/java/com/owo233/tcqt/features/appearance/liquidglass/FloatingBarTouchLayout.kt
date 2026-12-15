package com.owo233.tcqt.features.appearance.liquidglass

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max

/** Classic 和 NewView 都保留原生 Tab 点击，只接管横向拖拽。 */
internal abstract class FloatingBarTouchLayout(context: Context) : FrameLayout(context) {
    private val verticalRelease = max(ViewConfiguration.get(context).scaledTouchSlop.toFloat(), 50f)
    private var driver: DropletGestureDriver? = null
    private var downX = 0f
    private var downY = 0f
    private var ancestorsBlocked = false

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
