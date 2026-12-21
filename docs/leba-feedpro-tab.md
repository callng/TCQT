# 动态页 FeedPro 底栏适配

目标样本为 `D:\QQAPK\9.5.0.44475_2d0c2ae3da7f5e18.apk`，Manifest 为
`com.tencent.mobileqq`、`9.5.0`、`17430`。SHA-256：
`537f5b0719c1dfa3258375d4c3f36370d900a91e6a1631d3f9c4b4663547e552`。

沿用 `show_leba_style_setting` 开关和 QQ 自己保存的样式值：`1` 为功能列表，`2` 为好友动态。
17430 以前保留原有底栏实现；17430 起启用 FeedPro 适配。后续版本仍需重新运行兼容性检查，
此处的版本门槛不表示已经逐一验证所有后续版本。

## DexSQL 证据

- `QzoneFrame.initQzoneFrameFragment()` 原来只挂载实现 `QzoneFragmentImpl` 的 FeedX Fragment。
  FeedPro 没有实现这个接口，因此仅放开样式选择入口并不能切换渲染引擎。
- `com.qzone.reborn.feedpro.utils.n.c()` 首先检查好友动态 Tab 模式，命中后返回 false。
  适配只在执行这个检查期间屏蔽 `needShowQzoneFrame`；原方法继续处理平板、折叠屏、
  CangLan 配置和它自己的状态更新。其他调用仍然取得用户的真实样式。
- `QzoneFriendFeedProActivity.jumpOtherPageIfNeed(Intent)` 根据 `kb1.hk.f(kb1.hi$b)`
  选择单页面或 `QzoneFriendFeedProMultiTabFragment`。底栏沿用同一个判定。
- `QzoneFrame.onSwitchOutofQzone()` 对非空 Fragment 直接强转 `QzoneFragmentImpl`。
  适配接管 FeedPro 的离开回调，保留退出空间环境、状态栏恢复和 presenter 通知。
- `QzoneFrame` 的旧发布队列接收器收到 `qzone_publish_queue_notify` 时，也会把非空
  Fragment 强转为 `QzoneFragmentImpl`，再调用 `updatePublishBox(Intent)`。
  FeedPro 标题已经注册自己的发布队列接收器，因此仅在 Frame 挂载本模块追踪的 FeedPro
  根页面时跳过旧接收器；旧版空间和 FeedPro 自身的发布进度更新保留原有处理。
  接收器按 `updatePublishBox(Intent)` 调用定位，不依赖匿名类名称或 `declaredClasses`。
- 原来的移除循环也只处理 `QzoneFragmentImpl`。适配补充移除自己挂载的根 Fragment，
  并在移除事务前保存 View，防止事务销毁 View 引用后留下旧页面。
- `tryResume` / `tryOnPause` 有宿主提供的 `setMaxLifecycle` 分支。FeedPro 根页面先以
  STARTED 挂载，Tab 恢复/暂停使用该分支，使子 Tab 生命周期同步。
- FeedPro 返回按钮使用宿主的 8 参数 Kotlin 合成构造函数生成数据，再调用 `setData`。
  底栏将该按钮改为 QQ 原生样式选择入口；图标 `drawable/qui_list_select` 在样本中为
  `0x7f0841d0`，运行时按资源名解析。
- `QZoneFeedXOldFrameFragment.onViewCreatedAfterPartInit` 为底栏预留 53dp。
  FeedPro 为实际列表增加同样的滚动留白；独立 Activity 页面不适用这段调整。

## 定位与作用域

`ShowLebaStyleSetting` 注册六个 DexKit 键：FeedPro 开关、多标签开关、多标签刷新、
标题状态栏更新、标题按钮数据类、旧发布队列接收器。其余标题字段、当前子页面和列表容器通过类型定位。
单标签和多标签根页面由同一个挂载流程管理；返回事件优先交给当前 FeedPro 页面，
重复点击底栏调用当前 Tab 的刷新逻辑。

标题、列表间距、沉浸式和主题回调通过根 Fragment 及其父子链限定作用域。
从功能列表打开的独立 FeedPro Activity 保留自身行为。
主题切换由 QzoneFrame 原有重建流程处理，避免嵌入页面再启动独立 Activity。

## 验证方式

构建与检查：

```powershell
.\gradlew.bat :libs:core:test :libs:processor:test :app:testXposedDebugUnitTest :app:lintXposedDebug :app:lintZygiskDebug :app:assembleDebug --configuration-cache
python tools/verify-packages.py <xposed.apk> <zygisk.zip>
```

Debug 诊断入口 `LebaFeedProCompatibilityMain` 使用生产 DexKit 查询和生产 `onRun` 安装流程，
以记录引擎保存 Hook 及其回调。广播回归调用 QQ 的实际旧接收器，分别对单标签、多标签
FeedPro 复现 `ClassCastException`，再执行生产 Before 回调确认拦截；同时检查旧版空间、
空 Fragment 不被拦截，FeedPro 自己的接收器未被 Hook。
QQ fixture 只包含目标 APK 原始 `classes*.dex`，
测试器使用模块实际的 `HybridClassLoader`，QQ 和模块各自加载 AndroidX / Kotlin 依赖。
与 Debug 模块和 `libdexkit.so` 放到 `/data/local/tmp/tcqt-leba-feedpro-compat/` 后运行：

```sh
CLASSPATH=/data/local/tmp/tcqt-leba-feedpro-compat/module.apk app_process /system/bin com.owo233.tcqt.loader.validation.LebaFeedProCompatibilityMain /data/local/tmp/tcqt-leba-feedpro-compat/libdexkit.so /data/local/tmp/tcqt-leba-feedpro-compat/fixture.zip 17430
```

静态签名和独立进程检查不等于宿主界面验收。设备验收应覆盖功能列表/好友动态互切、
冷启动保持、好友动态/空友爱看子 Tab、底栏重复点击、返回键、主题切换及列表底部点击。
配置和 UI 切换由用户操作；安装、启动、日志采集由工具执行。

2026-12-21 的设备日志确认，切换动态页的崩溃由旧发布队列接收器强转 FeedPro 引起。
修复后在连接设备的独立进程中，对 17430 样本运行了上述入口：六个查询均成功，
生产安装流程登记了 18 个 Hook，两种 FeedPro 根页面的原始强转异常均被复现，
生产 Before 回调均成功拦截。旧版空间、空 Fragment 和 FeedPro 自身接收器的
保留检查通过，最终 JSON 返回 `"passed":true`，进程退出码为 0。
这覆盖了实际接收器与生产回调的执行；宿主界面的完整操作验收仍需使用更新包。

崩溃日志、此次 DexSQL 回执和设备回归输出保存在
`app/build/reports/leba-feedpro-crash/`；此前适配的证据保存在
`app/build/reports/leba-feedpro-recovery/`。旧稿中不存在的 `TokenResUtils` 依赖已移除；
按钮直接使用原生资源，着色由宿主按钮执行。另存的 `docs/leba-feedpro-restored.patch`
包含当前源码、存根、测试和本文档，用于工作区恢复。
