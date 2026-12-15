package com.owo233.tcqt.features.appearance.liquidglass

import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.view.children
import com.owo233.tcqt.R
import com.owo233.tcqt.core.log.Log

/** 接管前只隐藏原生底栏和毛玻璃，仍让 QQ 正常测量它们。 */
internal class PendingBarInstall private constructor(
    private val decor: View,
    private val implementation: BottomBarImplementation,
    keepLastFrame: Boolean,
) : ViewTreeObserver.OnPreDrawListener, ViewTreeObserver.OnGlobalLayoutListener {
    private val visibility = PendingBarVisibility<View>(keepLastFrame, { it.alpha }) { view, alpha ->
        view.alpha = alpha
    }
    private val timeout = Runnable { finish() }
    private var bar: ViewGroup? = null
    private var needsLookup = true

    companion object {
        private const val MAX_RETRIES = 40
        private const val RETRY_DELAY_MS = 250L
        private const val REVEAL_TIMEOUT_MS = 8000L

        private fun current(decor: View) = decor.getTag(R.id.tcqt_tag_pending_bar) as? PendingBarInstall

        fun begin(decor: View, implementation: BottomBarImplementation, keepLastFrame: Boolean = false) {
            val previous = current(decor)
            if (previous?.implementation == implementation) return
            previous?.finish()
            val pending = PendingBarInstall(decor, implementation, keepLastFrame)
            decor.setTag(R.id.tcqt_tag_pending_bar, pending)
            decor.viewTreeObserver.addOnGlobalLayoutListener(pending)
            decor.viewTreeObserver.addOnPreDrawListener(pending)
            if (!decor.postDelayed(pending.timeout, REVEAL_TIMEOUT_MS)) pending.finish()
        }

        fun finish(decor: View, implementation: BottomBarImplementation) {
            current(decor)?.takeIf { it.implementation == implementation }?.finish()
        }

        fun post(decor: View, retry: Int? = null, install: () -> Unit) {
            val pending = current(decor)
            if (retry != null && retry > MAX_RETRIES) {
                pending?.finish()
                Log.w("轮询 $MAX_RETRIES 次仍无法接管底栏，视图树=${QQTabLocator.describeTree(decor)}")
                return
            }
            val task = Runnable {
                // 超时恢复原生栏后仍可继续安装。若窗口已开始下一轮接管，丢弃旧回调。
                val active = current(decor)
                if (active != null && active !== pending) return@Runnable
                runCatching(install).onFailure {
                    pending?.finish()
                    Log.e("悬浮底栏安装失败", it)
                }
            }
            val posted = if (retry == null) decor.post(task) else decor.postDelayed(task, RETRY_DELAY_MS)
            if (!posted) pending?.finish()
        }

        fun locateTabView(decor: View): ViewGroup? {
            val tab = QQTabLocator.locateTabView(decor)
            current(decor)?.let {
                it.bar = tab
                it.needsLookup = tab == null
            }
            return tab
        }
    }

    override fun onGlobalLayout() {
        needsLookup = bar?.rootView !== decor
    }

    override fun onPreDraw(): Boolean {
        if (current(decor) !== this) return true
        // 结构匹配依赖布局尺寸。只在首次绘制或布局变化后补查，避免每帧遍历视图树。
        if (needsLookup) {
            needsLookup = false
            bar = QQTabLocator.locateTabView(decor)
        }
        val tab = bar ?: return true
        val parent = tab.parent as? ViewGroup ?: return true
        if (parent is FloatingBarTouchLayout) {
            finish()
            return true
        }
        if (tab.visibility != View.VISIBLE) return true
        if (!visibility.shouldDraw()) return false
        visibility.hide(tab)
        for (child in parent.children) {
            if (QQTabLocator.isBlurWrapper(child)) visibility.hide(child)
        }
        return true
    }

    private fun finish() {
        if (current(decor) !== this) return
        decor.removeCallbacks(timeout)
        decor.viewTreeObserver.removeOnGlobalLayoutListener(this)
        decor.viewTreeObserver.removeOnPreDrawListener(this)
        decor.setTag(R.id.tcqt_tag_pending_bar, null)
        visibility.restore()
    }
}

internal class PendingBarVisibility<T : Any>(
    private var keepLastFrame: Boolean,
    private val readAlpha: (T) -> Float,
    private val writeAlpha: (T, Float) -> Unit,
) {
    private val hidden = mutableMapOf<T, Float>()

    // 换肤重挂只保留上一帧一次，避免阻塞后续绘制。
    fun shouldDraw(): Boolean {
        if (!keepLastFrame) return true
        keepLastFrame = false
        return false
    }

    fun hide(view: T) {
        val alpha = readAlpha(view)
        if (alpha == 0f) return
        hidden[view] = alpha
        writeAlpha(view, 0f)
    }

    fun restore() {
        hidden.forEach { (view, alpha) -> if (readAlpha(view) == 0f) writeAlpha(view, alpha) }
        hidden.clear()
    }
}
