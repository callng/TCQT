# Zygisk 功能延迟生效：启动安装时序

## 原因

普通 `@RegisterAction` 之前默认进入 DEFERRED：主进程先显示首帧，再在后台分批安装。EARLY 也先 post 到主线程，再转 IO 线程，并不能保证先于 Activity 创建。

`SimplifyQQSettingMe` 拦截 `QQSettingMeMenuPanelPartV3.onInitView`，本身不依赖 DexKit 扫描。宿主先创建侧滑栏、模块后安装 Hook 时，已经完成的初始化不会被补执行；只有视图重新创建后才可能生效。这个问题同样影响其他拦截首次初始化的普通功能。重复冷启动只是重新参与时序竞争，不是逐次完成安装。

Zygisk 还有额外的公共开销：每个 Hook 的地址检查、跳板识别、页面权限检查反复读取并解析完整 `/proc/self/maps`，部分读取发生在 `ScopedSuspendAll` 期间。映射数和 Hook 数越多，后台安装越容易落后于宿主 UI。Xposed 路径不经过这段自制 ART 引擎，安装成本不同会改变竞争结果，但旧的调度方式对两种模式都没有顺序保证。

以上确认了代码中的时序缺口和原生开销；没有收到反馈用户的启动日志，不能据此断言所有“功能失效”都只有这两个原因。

## 修复

- 默认优先级改为 EARLY；在原 `Application.onCreate` 成功后的 After 回调同步安装，不再 post 或转后台。失败的 onCreate 仍丢弃后续计划。CRITICAL 继续留在 Before。
- 显式 DEFERRED / BACKGROUND 保留首帧后后台安装。DexKit 扫描继续异步，缺失缓存的功能仍遵守扫描后重启流程。
- 每次原生安装、卸载各读取一次映射快照，所有地址和权限检查复用该快照。快照与入口检查放在同一次 ART 暂停范围内，避免 JIT 在二者之间发布新代码；快照不跨安装复用，后续加载 DEX、改变权限后会重新读取。
- 启动阶段总耗时以 INFO 记录到 Zygisk 发布版日志，便于后续区分安装慢、安装异常和功能目标变化。条目数是该阶段处理的 Action 数，包含被开关跳过的功能。

同步安装会把普通 Hook 的安装成本计入首屏之前，这是保证首次 Activity 初始化不漏 Hook 的必要代价。不要在 EARLY 中添加扫描 DEX、网络请求或等待用户操作；不能因为框架安装较快就恢复异步竞速。

## 验证

2026-12-06，Redmi 25102RKBEC / myron、Android 17，独立 shell 原生进程中的对照：

| 相同负载                         |  修复前 | 修复后 |
|----------------------------------|--------:|-------:|
| 增加 8192 段映射，32 组安装/卸载 | 2532 ms | 228 ms |

该基准使用 `test-art-method-patch.ps1` 的相同编译参数；只衡量原生补丁路径，不代表 QQ 完整冷启动耗时。回归还通过链接器包装 `open`，断言每次安装、卸载只读取一次 maps，避免用随设备负载变化的耗时阈值判断正确性。

相关回归：

- `ActionDescriptorTest` 检查侧滑栏、AIO 视图管线等默认功能生成 EARLY 元数据，显式 CRITICAL / BACKGROUND 不变。
- `StartupAfterCreateTest` 检查原 onCreate 成功后的同步顺序、失败丢弃、实例匹配和只执行一次。
- `test-art-method-patch.ps1` 检查原有 Hook/卸载语义、共享只读方法页面恢复、映射读取次数和大量映射负载。
- `test-art-memory.ps1` 检查跨页权限恢复、未映射地址、PAC 及不同操作重新读取权限。
- `test-art-runtime.ps1` 在设备实际 ART 中检查 pointer/indices JNI ID、原方法调用、参数、异常和卸载。

最终验证结果：

| 检查                                                       | 结果                                             |
|------------------------------------------------------------|--------------------------------------------------|
| core / processor / app JVM 测试                            | 共 335 项，332 通过，3 跳过，0 失败              |
| 实际 KSP 编译 fixture                                      | 正反例、多轮及增量共 14 组通过                   |
| 原生补丁 / 内存回归                                        | 通过                                             |
| 实际 ART                                                   | pointer / indices × 默认 / CheckJNI 四种组合通过 |
| Debug lint                                                 | 0 errors，42 warnings                            |
| Debug APK、Release/R8、Zygisk ZIP                          | 构建通过                                         |
| 双格式内容、APK/ZIP 等同性、签名、16 KiB 对齐、Linux unzip | 通过                                             |

上述 Redmi 回归使用独立 shell 进程，不包含该设备上的 QQ/TIM 注入验收。

### 一加 13T 实际模块部署与 QQ 冷启动

2026-12-06，在用户指定的 `7ef9cfd2`（PKX110，Android 17/API 37，4 KiB 页）上更新已有 TCQT Zygisk 模块。QQ 为 9.3.90 (17090)，保留设备原有配置与其他模块。

设备上的 CLI 位于 `/data/adb/ksud`，其帮助列出的安装命令为 `ksud module install <ZIP>`，不接受 `--module`。实际通过该命令安装完整 Release ZIP，安装返回 0，并执行 `adb -s 7ef9cfd2 reboot` 完整重启。新旧注入器身份不同，安装器正确暂存新载荷，重启前继续保留旧载荷。

- Boot ID 从 `bf85c95b-6947-4ca7-a432-3994e75cef3d` 变为 `d9d92ec8-99e9-4c56-8cc9-9760f24ebcb1`。
- 重启后的 `activation.log` 为 `TCQT_ACTIVATION_OK`；全局及 QQ 私有目录的载荷 SHA-256 均为下文的 Release 哈希。
- 已安装原生库与包内原生库一致，注入器身份为 `TCQT_INJECTOR_ID_V1=1e8a08e538b416ea6b3505a2fd46139d24e6d34d0638ed950c7c2db0a50658a5`；QQ 主进程和 MSF 的实际注入日志均记录这个身份及新载荷哈希。
- 设备未安装 TCQT 模块 APP，宿主日志确认使用 Zygisk 模式。

开机后 QQ 曾由后台组件拉起，随后 `am start -W` 报告 WARM，该次不纳入冷启动表。之后每轮先 force-stop QQ，再启动其 Launcher Activity；三轮均报告 COLD，DexKit 的宿主、模块、代码缓存校验均为 true，没有触发全量扫描。

| 受控冷启动 | 主进程 Critical | 主进程 Early | MSF Early | `am start -W` TotalTime |
|------------|----------------:|-------------:|----------:|------------------------:|
| 1          |          102 ms |       271 ms |     94 ms |                  996 ms |
| 2          |          101 ms |       269 ms |     78 ms |                  985 ms |
| 3          |          100 ms |       271 ms |     76 ms |                  968 ms |

主进程 Early 每轮处理 82 个 Action，MSF 处理 18 个；这不是已开启功能或成功安装 Hook 的数量。Early 日志均记录在各自主线程（PID = TID），完成时间早于系统记录的 `SplashActivity.onCreate` 完成及显示时间。这里没有旧包的同条件冷启动测量，不能将此表作为整机启动提速比例。

每轮等待后主进程和 MSF 都存活；本轮 QQ 退出记录只有测试主动触发的 force-stop，没有新增 QQ 崩溃或 ANR。系统 crash buffer 中仍有开机阶段 `init` 子进程的 SIGABRT，更新前也有同类记录，不能声称整个设备的 crash buffer 为空。截图确认 QQ 主界面正常显示。

同设备独立原生回归也通过：方法补丁、内存权限，以及 pointer / indices × 默认 / CheckJNI 四种 ART 运行组合。8192 段额外映射、32 组安装/卸载耗时为 173 ms；它仍只是独立原生基准。

本轮原始证据保存在本地 `app/build/device-tests/startup-7ef9cfd2-20261206/`（构建目录，不纳入 Git），包括安装输出、重启前后身份、各轮启动和宿主日志、系统 events/crash/exit-info、截图及原生回归输出。

**人工交互结果：** 用户随后确认“选中隐藏的项目确实已经消失”，启动修复工作正常。助手抓取的侧滑栏截图也显示“免流量”已隐藏，但其独立分隔线仍保留；这是列表过滤的另一个问题，见下节。TCQT 设置入口打开、返回后再次进入，以及 TIM 内功能未完成本轮验收。依照 AGENTS.md 第 6 条，未通过 ADB 模拟界面操作或更改配置。

### 侧滑栏“免流量”分隔线

使用 DexSQL MCP 分析用户指定的 `9.3.90.43625_59f33114091efd70.apk`：

- `QQSettingMeMenuConfigBeanV3.a()` 将六个普通入口放在第一组，`d_vip_card` 独占第二组；另一布局还会追加设置分组。
- `QQSettingMeMenuPanelPartV3.onInitView(View)` 在组与组之间插入 `com.tencent.mobileqq.adapter.u`，其 `a` 字段（`QQSettingMeBizBean`）为 null。
- `com.tencent.mobileqq.adapter.x.isForViewType(Object, List, int)` 用 `a() == null && !b()` 识别普通分隔项。

原过滤逻辑遇到业务数据为 null 的项直接保留，所以“免流量”消失后，其前方分隔线仍在。现在仅在用户选择隐藏 `d_vip_card` 时，找到紧邻它之前的空业务数据项，随该入口一并移除；按对象身份匹配，不依赖屏幕坐标或资源 ID。

分隔线修改后的 Release/R8 构建、Debug lint（0 errors，42 warnings）、双格式内容及 APK/ZIP 等同性、签名、16 KiB 对齐、Linux unzip 检查通过。已再次通过 `/data/adb/ksud module install` 更新 `7ef9cfd2`；此次原生库与前一包字节一致，KernelSU 确认热安装成功，无需整机重启。随后助手 force-stop 并启动 QQ，主进程和 MSF 均加载新载荷，主进程 Early 为 265 ms，`am start -W` 报告 COLD / 990 ms，DexKit 缓存命中，未见本轮安装异常。用户随后明确确认“分割线确实消失了”。

此次新 Release APK / ZIP SHA-256 为 `6b896573c06ee01975880f7526dbeb00b67a79f8fa49a24ca153e5b86778b3cc`，测试证据保存在 `app/build/device-tests/sidebar-7ef9cfd2-20261206/`。下面保留的是最初启动修复包的哈希，供区分两次部署。

用户进一步提出混淆字段名的兼容性要求。随后检查 `D:\QQAPK` 下全部 37 个 APK，移除了业务字段名 `a` 和适配器类型名称子串的运行时依赖，改用唯一业务类型和继承关系定位；完整矩阵、结构差异和复现命令见 [侧滑栏兼容性验证](sidebar-compatibility.md)。

## 部署

此次修改了原生注入器。使用构建输出的完整双格式 APK 安装 Zygisk 模块后，需要重启设备，使新的注入器生效；仅更新 APK 或 `main.apk` 不足以部署原生修复。注入器身份检查会阻止不匹配的载荷直接热更新。

两次部署的包版本均为 `4.0.2.r757.1dc3ba5`，包含尚未提交的修复；版本字符串本身不能区分这些修改。构建使用本机 Android Debug 证书，仅供本地验证。以下为加入分隔线修改前的启动修复包：

- Debug APK SHA-256：`5636fb8adcd5ee13e3d52e5cee2ff07657ff78caa1da7057dfbeec07d725d039`
- Release APK / Zygisk ZIP SHA-256：`bca5a00f07020b93d792b1922020b6ae040ab17bf1b811b757ff12d56819d86b`
