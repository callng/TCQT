package com.owo233.tcqt.core.action

import android.app.Application
import com.owo233.tcqt.core.dexkit.DexKitFinder
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.ProcUtil
import com.owo233.tcqt.core.log.Log
import com.owo233.tcqt.core.sync.ModuleScope
import com.owo233.tcqt.core.sync.SyncUtils

/**
 * 启动调度器：普通 Hook 在宿主 onCreate 成功后同步安装，确保首个 Activity
 * 初始化时已经生效；只有显式允许延后的功能等待首帧、转入后台。
 *
 * 时序：
 * ```
 * onCreate Before ── ActionRegistry.runCritical()（同步，数量严格受控）
 *        │
 *        ├─ EARLY      原 onCreate 返回后的 After 回调，同步安装
 *        ├─ DEFERRED   MAIN 等首帧后 / 后台进程立刻，后台分批
 *        ├─ BACKGROUND 最后一批，后台分批
 *        └─ DexKit     缓存缺失、版本或补丁 DEX 变化时触发查找
 * ```
 */
internal object StartupScheduler {

    @Volatile internal var lastFirstFrame: FirstFrameGate.Completion? = null
        private set
    @Volatile internal var deferredStartedNanos: Long = 0
        private set

    fun schedule(
        app: Application,
        proc: ActionProcess,
        plan: ActionPlan,
        needDexKitFind: Boolean,
        dexKitClassLoader: ClassLoader = HookEnv.hostClassLoader,
    ) {
        if (plan.isEmpty && !needDexKitFind) return

        // 不 post、不转后台：宿主不能先创建 Activity，再与 Hook 安装竞速。
        ActionRegistry.runEarly(app, proc, plan)

        // DEFERRED + BACKGROUND：
        // MAIN 进程等首帧之后再装，避免与宿主首帧渲染抢 CPU；
        // 后台进程没有 UI（没有帧回调），立刻执行。
        if (plan.deferred.isNotEmpty() || plan.background.isNotEmpty()) {
            val runDeferred = {
                ModuleScope.launchIO("TCQT-Deferred") {
                    deferredStartedNanos = System.nanoTime()
                    ActionRegistry.runDeferred(app, proc, plan)
                    ActionRegistry.runBackground(app, proc, plan)
                }
            }
            if (ProcUtil.isMain) {
                SyncUtils.runOnUiThread {
                    runCatching {
                        FirstFrameAwaiter(app) { completion ->
                            lastFirstFrame = completion
                            runDeferred()
                        }.start()
                    }.onFailure {
                        Log.w("StartupScheduler: 绘制监听不可用，改为立即执行 Deferred", it)
                        lastFirstFrame = FirstFrameGate.Completion(FirstFrameGate.Reason.UNAVAILABLE, System.nanoTime())
                        runDeferred()
                    }
                }
            } else {
                runDeferred()
            }
        }

        // DexKit 缓存失效：触发后台查找，不阻塞 onCreate。
        if (needDexKitFind) {
            SyncUtils.post {
                ModuleScope.launchIO("TCQT-DexKit") {
                    DexKitFinder.doFind(dexKitClassLoader)
                }
            }
        }
    }
}
