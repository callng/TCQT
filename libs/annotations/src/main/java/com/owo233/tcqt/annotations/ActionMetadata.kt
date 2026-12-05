package com.owo233.tcqt.annotations

/** Process selection shared by source annotations and generated runtime metadata. */
enum class ActionProcess { MSF, MAIN, TOOL, OPENSDK, QZONE, QQFAV, OTHER, ALL }

/**
 * 功能安装阶段，在 `@RegisterAction(priority = ...)` 中声明；默认使用 [EARLY]。
 *
 * 这里控制的是 install() 的时机与线程，不是 Hook 回调之间的优先级。
 * CRITICAL、EARLY 同步安装；只有显式允许延后的功能进入后台任务。
 */
enum class ActionPriority {
    /**
     * 在宿主 BaseApplicationImpl.onCreate 的 Before 回调中，在主线程同步安装。
     * 用于首次读取会在 onCreate 内发生、或启动任务会立即缓存结果的 Hook，例如登录身份。
     * 会直接增加宿主启动耗时，应只安装必要的轻量 Hook，避免扫描 DEX、网络请求等重操作。
     * 这个阶段仍晚于 Application 构造、attachBaseContext 和 ContentProvider 初始化。
     */
    CRITICAL,

    /**
     * 默认阶段：宿主原 onCreate 成功返回后的 After 回调中，在当前主线程同步安装。
     * 在回到宿主主线程消息循环、创建首个 Activity 前完成，避免漏掉首次视图初始化。
     * 不覆盖 onCreate 内部或宿主已经启动的后台任务；这些调用需要 CRITICAL。
     */
    EARLY,

    /**
     * 显式延后：MAIN 等实际首帧信号后在后台分批安装，非 MAIN 进程在 onCreate 返回后立即调度。
     * 绘制监听不可用时立即调度，等待 4 秒仍无首帧时也会解除等待；每批在 Default 线程池执行。
     * 适合稍后才会使用的界面、交互 Hook，不能用于首次读取后就固定的启动状态。
     */
    DEFERRED,

    /**
     * 与 DEFERRED 共用启动任务，等该进程的 DEFERRED 全部完成后再在后台分批安装。
     * 适合不影响首屏、对安装时机不敏感的功能；不表示 Hook 回调也会运行在后台线程。
     */
    BACKGROUND,
}
