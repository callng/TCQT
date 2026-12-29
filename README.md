<div align="center">
    <h1> TCQT </h1>

[![GitHub release](https://img.shields.io/github/release/Xposed-Modules-Repo/com.owo233.tcqt.svg)](https://github.com/Xposed-Modules-Repo/com.owo233.tcqt/releases/latest)
[![main](https://github.com/callng/TCQT/actions/workflows/android_ci.yml/badge.svg)](https://github.com/callng/TCQT/actions/workflows/android_ci.yml)
[![Telegram](https://img.shields.io/badge/Telegram-Chat-0088cc?logo=telegram)](https://telegram.me/astcqt)
[![Telegram](https://img.shields.io/badge/Telegram-CI-0088cc?logo=telegram)](https://telegram.me/citcqt)
[![Discord](https://img.shields.io/badge/Discord-%E5%8A%A0%E5%85%A5%E7%BE%A4%E7%BB%84-5865F2?logo=discord)](https://discord.gg/PjYenv5F9s)

</div>

> 支持 **LSPosed / Zygisk** 的 **QQ / TIM 消息防撤回多功能模块**

---

##  环境

| 项目       | 说明                                                |
|------------|-----------------------------------------------------|
| 适配客户端 | QQ / TIM Android（NT 架构）                         |
| 系统版本   | LSPosed：Android 8.1 ~ 17；Zygisk：Android 13 ~ 17  |
| 框架支持   | LSPosed（默认）；也可通过 Zygisk 注入运行（见下文） |

**Telegram 入群验证**　点击群内「私聊验证」获取 8 位挑战码。打开模块设置 → 关于 TCQT，连续点击 5 次「构建时间」，输入挑战码，将生成的 6 位验证码私发给机器人。[机器人部署与构建配置](telegram-bot/README.md)

---

##  Zygisk 模式（可选）

除 LSPosed 外，TCQT 也支持通过 **Zygisk** 直接注入 QQ / TIM 进程运行，
**无需安装任何 Xposed 框架**。

### 环境要求

| 项目      | 说明                                                                      |
|-----------|---------------------------------------------------------------------------|
| Root 方案 | Magisk（启用 Zygisk）、KernelSU 或 APatch（ZygiskNext）                   |
| 架构      | 仅支持 arm64-v8a（与 QQ 全量包一致）                                      |
| 系统版本  | Android 13–17（API 33–37）；其他版本拒绝安装/注入，APK 的 minSdk 单独保留 |

### 安装

1. 从 CI 下载 `TCQT-zygisk-<版本>.zip`。使用 LSPosed 时，请下载并安装同一构建的 `TCQT-<版本>-release.apk`。
2. 在 Magisk / KernelSU / APatch 应用中选择「从本地安装」，刷入 Zygisk ZIP，按管理器提示重启。
3. 在宿主 QQ/TIM 的设置中进入 **TCQT** 页面进行功能配置。
   Zygisk 模式不要求安装 TCQT App；配置与 LSPosed 模式相同，存储在宿主数据目录。
4. 完全结束后台 QQ / TIM 进程并重新启动，功能即生效。

### 更新与热安装

在支持 [Hot install](https://kernelsu.org/guide/module.html#hot-install) 的
KernelSU 中（安装器通过 `KSU_HAS_HOT_INSTALL=true` 声明支持，不能仅凭版本号判断），
若本次开机记录、已启用模块和新包的“原生实现标识”一致，安装脚本会请求
热安装：模块目录、版本信息和 WebUI 立即更新；完全结束 QQ / TIM 的所有后台
进程后重新打开，即可加载新版载荷，无需重启设备。安装不会自动关闭 QQ / TIM。

该标识由 CMake 自动计算并嵌入注入库，包含 Zygisk 原生源码、头文件、构建规则、
NDK/编译器版本与有效编译配置。Java/Kotlin、资源、应用版本号、提交数、
工作目录及 CRLF/LF 换行差异不参与标识；同一实现重新编译产生不同的 `.so` 哈希，
也可以热更新。SHA-256 仍用于校验包内容，不能代替原生实现标识。

首次安装、原生实现或工具链变化、缺少本次开机的标识记录、模块已停用或待卸载时，
新版载荷只会暂存，完整重启设备后才与新版注入库一起生效。
从旧版升级后需要先完整重启一次；强制停止 QQ / TIM 或清缓存不能替代重启。
这避免了旧注入库读取新版载荷，因 JNI 方法签名不一致导致宿主启动崩溃。
KernelSU 也可能因安全模式或模块目录替换失败等原因回退为重启安装，
以安装器最终输出和管理器提示为准；旧版 KernelSU、Magisk 和 APatch
不通过此接口热替换模块目录。通过上述标识检查时载荷仍可在重启 QQ / TIM 后加载，
模块目录和 WebUI 的更新则按管理器提示重启设备后生效。
若脚本提示安装器不支持，应更新 KernelSU 管理器及其配套的 `ksud`；仅导出
`MODULE_HOT_INSTALL_REQUEST=true` 无法让旧安装器支持热安装，也不应手动删除
`update` 标记或移动 `modules_update` 来伪装安装成功。

### 卸载

在 Magisk / KernelSU / APatch 中直接卸载 `TCQT (Zygisk)` 模块并重启即可；

### 注意事项

- **不要同时启用 LSPosed 中的 TCQT 模块**：两种模式共用同一份配置，
  同时 hook 会造成冲突。使用 Zygisk 模式时请在 LSPosed 中停用 TCQT。
- 当前只构建 arm64-v8a；Android 17 的设备回归不代表所有 ART/OEM 组合都已验证。
- ART 源码基线、兼容处理与逐版本验证范围见 [Android 13–17 兼容记录](docs/zygisk-art-compatibility.md)。
- 功能范围与 LSPosed 模式一致（包括 DexKit 方法查找、设置页联动等）。

### 注入控制（WebUI）

在支持模块 WebUI 的 KernelSU / APatch 管理器（模块详情页）中可打开
**TCQT WebUI**，按应用（QQ / TIM）× 用户独立控制是否注入；同时提供
**原生 Hook** 开关（Zygisk 模式下的 PLT/GOT hook)

WebUI 使用轻量 **HTML/CSS/JS**，采用白底细边框卡片和柔和绿色控件，支持跟随系统浅色/深色；
离线资源总量限制为 **64 KiB**，不捆绑 Compose/Skiko、WASM 或字体。Android 设置页使用 Miuix，版本见[依赖目录](gradle/libs.versions.toml)。
「日志与诊断」默认记录启动、加载和异常；ART Hook 明细由「详细调试日志」控制，
与关键事件分开保存，开启/关闭后需重新启动宿主应用。
点击「导出并分享日志」会收集各 Android 用户的 QQ/TIM 日志和设备环境，
直接打开**系统分享面板**，可选择任意支持文本附件的应用，无需手动查找文件。
报告通过 MediaStore 提供 `content://` 附件及读取授权，不要求安装 TCQT APK；
分享失败会显示错误，可直接重试。系统媒体库中的报告保存在 Download/TCQT。

---

##  设置

从 **v2.7 版本** 起，模块支持通过宿主 APP 的设置页面控制功能状态：

> 宿主设置页面 → **TCQT**

如果宿主设置中没有看到模块入口，也可以通过以下方式打开模块设置页面：

> 在聊天界面发送消息：`tcqt.qq.com`  
> 点击该消息中的链接，即可进入模块设置界面。

---

##  功能

模块功能持续更新中，  
请前往 **模块设置页面** 查看详细的功能列表与开关说明。

DexKit 缓存分区、扫描及清空规则见 [DexKit 缓存说明](DEXKIT.md)。

---

##  编译

### 环境要求

| 依赖        | 说明                                 |
|-------------|--------------------------------------|
| JDK         | **21** （由项目 toolchain 强制要求） |
| Android SDK | compileSdk 37、minSdk 27             |
| Git         | 用于生成版本号（提交数 + 短哈希）    |
| Python 3    | Zygisk 打包使用标准库 `lzma`         |

> 请确保 `local.properties` 中的 `sdk.dir` 指向有效的 Android SDK 路径。  
> 以下命令在 Windows 下请使用 `gradlew.bat`，macOS / Linux 下使用 `./gradlew`。

### 编译调试版本

调试版本自动使用调试证书，可直接编译：

```bash
./gradlew :app:assembleDebug
```

### 编译发布版本

发布版本需要签名配置，可通过环境变量指定签名信息：

**Windows（PowerShell）：**

```powershell
$env:KEYSTORE_PATH = "path\to\keystore.jks"
$env:KEYSTORE_PASSWORD = "your_store_password"
$env:KEY_ALIAS = "your_key_alias"
$env:KEY_PASSWORD = "your_key_password"
.\gradlew.bat :app:assembleRelease
```

**macOS / Linux（bash）：**

```bash
KEYSTORE_PATH=/path/to/keystore.jks \
KEYSTORE_PASSWORD=your_store_password \
KEY_ALIAS=your_key_alias \
KEY_PASSWORD=your_key_password \
./gradlew :app:assembleRelease
```

> Xposed Release APK 和 Zygisk ZIP 内的 `main.apk` 共用发布签名。也可在 Android Studio 的 Generate Signed App Bundle or APK 中选择发布密钥。缺少签名配置时，Release 构建会失败。

### 单独构建一种模式

`assembleDebug` 和 `assembleRelease` 各生成一份 Xposed APK 和一份 Zygisk ZIP。只需要其中一种时可运行对应的任务。

```bash
./gradlew :app:assembleXposedRelease
./gradlew :app:packageZygiskModule
```

### Zygisk 原生回归测试

Windows 下可使用项目指定的 NDK，在明确指定的 Android 测试设备或模拟器上运行：

~~~powershell
./tools/test-zygisk-companion.ps1 -Serial emulator-5556
~~~

覆盖配置隔离、权限拒绝、companion 文件描述符传递与异常清理。
注入流程及用户设备验证步骤见 [Zygisk companion](docs/zygisk-companion.md)。

### 产物输出

| 模式 | Release 产物 |
|---|---|
| Xposed / LSPosed | `app/build/outputs/apk/xposed/release/TCQT-<版本>-release.apk` |
| Zygisk | `app/build/outputs/zygisk/release/TCQT-zygisk-<版本>.zip` |

Debug 产物位于对应的 `debug/` 目录，文件名以 `-debug` 标记。APK 使用 Android 原生打包和签名。模块 ZIP 在外层保留安装入口，载荷、注入库和 WebUI 共用一个 XZ 压缩流（LZMA2，64 MiB 字典）。

### 清理构建

设置页、宿主弹窗和 WebUI 的开发约定见 [界面设计规范](docs/ui-guidelines.md)。

模块边界与运行时序见 [架构文档](ARCHITECTURE.md)；新增功能、自动化检查、产物校验和互斥设备测试见 [开发指南](DEVELOPMENT.md)。[功能示例](examples/SampleFeature.kt) 会随 Debug 构建实际编译，默认不注册。

```bash
./gradlew clean :app:assembleDebug
```

---

##  声明

### 一切开发旨在学习，请勿用于非法用途

- 本项目开源，欢迎提交 PR，但是请不要提交用于非法用途的功能。
- 如果某功能被大量运用于非法用途，或对其他用户的正常使用造成严重影响，那么该功能将会被移除。
- 本模块完全免费开源，没有任何收费，请勿二次贩卖。
- 鉴于项目的特殊性，开发者可能在任何时间**停止更新**或**删除项目**。

---

##  不会增加的功能

- 抢红包及其他金钱相关功能
- 可能被恶意利用的功能
- 群发消息
- 可能干扰正常使用的功能（如闪退）

---

##  致谢

> **本项目的一些代码借鉴了一些开源项目，特别感谢有这样一群可爱的开发和贡献者，向他们致敬！**

| Name       | Source                                                |
|------------|-------------------------------------------------------|
| QAuxiliary | [QAuxiliary](https://github.com/cinit/QAuxiliary)     |
| XAutoDaily | [XAutoDaily](https://github.com/LuckyPray/XAutoDaily) |
| TimTool    | [TimTool](https://github.com/suzhelan/TimTool)        |

> **本项目的开发动力和灵感来源于 QwQ 项目，感谢 fuqiuluo ！**

| Name | Source                                 |
|------|----------------------------------------|
| QwQ  | [QwQ](https://github.com/fuqiuluo/QwQ) |

---

##  其他

> 本模块已发布到 LSPosed 模块仓库，也可到本仓库下载实时构建(CI)版本。

| Type                | Source                                                                  |
|---------------------|-------------------------------------------------------------------------|
| LSPosed Module Repo | [TCQT](https://github.com/Xposed-Modules-Repo/com.owo233.tcqt/releases) |
| Here                | [TCQT](https://github.com/callng/TCQT/actions/workflows/android_ci.yml) |

### 额外说明

- 不建议与其他 QQ / TIM 模块一同使用，避免功能冲突。
- 请**始终**在 LSPosed 仓库或本项目以及 [CI 频道](https://t.me/citcqt) 下载本模块。

---

<p align="center">
  <sub>Made with ❤️ by owo233</sub>
</p>
