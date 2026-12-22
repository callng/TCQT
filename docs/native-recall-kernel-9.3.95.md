# QQ 9.3.95 Native 防撤回动态适配修复

## 样本与 Ghidra

- APK：`D:\so\9.3.95-g1\Android_9.3.95.43945_64.apk`
- APK SHA-256：`b87f540ae57ccacecbb1fc67686e9a5ce4917e4830e22ab17998b547439c3498`
- `libkernel.so`：56,325,432 字节
- so SHA-256：`0f5e4899f146748b3b344fc45699fcc1b2016de85321660f79b69ba9448eeeed`
- GNU Build ID：`c9a571fbedb8ff0ae05ebd1ef89047a6bb8943a7`
- Ghidra MCP 当前程序：上述 `libkernel.so`，语言 `AARCH64:LE:64:v8A`，
  image base `0x100000`。下文均为 ELF RVA，Ghidra 显示地址加 `0x100000`。

Ghidra MCP 检查了 C2C worker `0x236b314`、其初始化 helper `0x23714a8`、
UID 查询 `0x1857cd4`、通知处理 `0x235a660`，以及普通／无痕替换的调用关系。
Python/Capstone 对原始 ELF 独立核对指令与展开表，记录在
`native-recall-versions.json`。Ghidra 的 outlined helper 原型仍存在
`unaff_x*` 等推断误差，参数约定以 ARM64 指令为准。

## 根因（VERIFIED）

修改前生产扫描器直接解析原始 ELF：

```text
kernel-scan-before /mnt/d/so/9.3.95-g1/libkernel.so
FAIL unsupported normalized notify construction
```

日志锚点、三个 Hook 的参数约定和 `RecallNotify` 成员布局仍兼容。变化发生在
C2C worker 的编译结果：

| 项目                          | 9.3.90                     | 9.3.95                     |
|-------------------------------|----------------------------|----------------------------|
| 通知对象起点                  | `SP+0x1a8`                 | `SP+0x1b8`                 |
| chat type 写入                | `SP+0x1c0`                 | `SP+0x1d0`                 |
| operator type 写入            | `SP+0x220`                 | `SP+0x230`                 |
| seq/client/random/server/time | `SP+0x1c8/1d0/1d8/1e0/1e8` | `SP+0x1d8/1e0/1e8/1f0/1f8` |
| `MOV W22,#1`                  | 构造中的第 5 条指令        | 提前至构造之前             |
| 初始化 helper                 | 含对象头部清零             | 三条头部清零指令移到调用者 |

旧实现从 `MOV W8,#5003` 固定回溯 24 条指令，并逐字比较包含栈地址的序列。
9.3.95 的构造起点到参数指令相隔 25 条指令，窗口已经丢失起点；即使扩大
窗口，固定 SP 地址、W22 初始化顺序和标量地址也会继续导致拒绝。

Ghidra 与原始指令核对的目标：

| 用途              | RVA         | 指令字       |
|-------------------|-------------|--------------|
| 通知入口 CBZ      | `0x235a694` | `0xb40028a8` |
| 普通替换 CBZ      | `0x23583c4` | `0xb40048a8` |
| 无痕替换 CBZ      | `0x2359200` | `0xb4001e28` |
| 当前 UID 查询入口 | `0x1857cd4` | `0xd10243ff` |

通知入口检查 seq `+0x20`，普通替换仍在 CBZ 后保留 `MOV W21,W5`，
无痕替换仍读取 `[X2,#0xc1]`。UID 查询参数保持 module `0x10`、method `1`、
parameter `5003`；字符串 view helper 为 `0x1612ed0`。
五个记录 getter 槽位仍为 `0/8/0x18/0x40/0xa0`。

## 修复

`kernel_scan.cpp` 在账号参数前 32 条指令内按 sender/recipient 地址推导定位
唯一构造起点，读取实际通知对象的 SP 偏移。构造校验只屏蔽 SP 相对分配和
spill 的立即数，成员偏移与寄存器保留精确匹配；seq spill/reload 必须一致。
W22 的初始化允许出现在该局部窗口中。chat/operator store 和五个 PB 标量
都以通知对象为基准校验，不再固定整个栈帧。

2026-12-04 的修复把缓存规则 revision 从 2 升为 3，43945 当时通过动态扫描和缓存解析。
2026-12-22 已将 43945 和 44050 分别加入 `KERNEL_PROFILES`。上文地址属于 43945。
44050 的 Build ID 为 `36379943a0dabd635f0d1b77564ad6f186b407e0`，通知、普通替换、无痕替换
和 UID 查询 RVA 依次为 `0x235b228`、`0x2358f58`、`0x2359d94`、`0x1858874`。

## 复现与验证

依赖仍为 `pyelftools`、`capstone`、`numpy`。Windows 提取／生成独立证据：

```powershell
python tools/analyze-native-recall.py D:/so/9.3.95-g1 app/build/analysis/native-recall-9.3.95/samples
```

从项目根目录在 Linux/WSL 编译并验证，探针始终绕过内置 profile：

```sh
g++ -std=c++20 -O2 -Wall -Wextra -Werror -fno-exceptions -fno-rtti \
  tests/native/kernel_scan_probe.cpp app/src/main/cpp/recall/kernel_scan.cpp \
  -o app/build/analysis/native-recall-9.3.95/kernel-scan-probe
python3 tools/test-kernel-scan.py \
  app/build/analysis/native-recall-9.3.95/kernel-scan-probe \
  app/build/analysis/native-recall-9.3.95/samples/inventory.json --checks
```

2026-12-04 的验证结果（VERIFIED）：

- 主机 32 个 APK 的扫描结果均与独立证据一致，每包 38 项 fixture、
  布局变异和缓存检查通过。TIM 4.1.0.4050 的原精确 profile 校验通过。
- Android 17 / 25102RKBEC 实机运行 NDK 编译的生产扫描器，9.3.95 的
  38 项检查通过，单次扫描样本 91,711 μs；这不是 QQ 启动耗时。
- `tools/test-native-recall.ps1` 原生拦截器 ARM64 探针：`failures=0`。
  包括真实 Dobby CBZ 拦截、本人操作放行、失败回滚、JNI 重绑定等。
- Debug/R8 Release/Zygisk ZIP 构建成功；app JVM 共 299 项，
  0 failures / 0 errors / 3 skipped；`lintDebug` 通过，保留既有警告。
- 双格式内容、APK v2 签名、16 KiB 对齐和 Linux ZIP CRC 检查通过。
  Release 为 `4.0.2.r756.d63bcf8`，4,270,313 字节，本地 Debug 证书，
  SHA-256 `a2a271aec24b3f9393a8d9f3cf4d75be71046abba02425795f4cdaffa4bec051`。

设备连接后，修复前 QQ PID 28873 日志确认同一根因：

```text
E/TCQT.NativeRecall(28873): kernel scan rejected build_id=c9a571fbedb8ff0ae05ebd1ef89047a6bb8943a7: unsupported normalized notify construction; hooks not installed
```

已备份原安装 APK 至 `app/build/analysis/native-recall-9.3.95/rollback-installed.apk`，
安装修复后 Release 的 `adb install -r` 返回 `Success`。完整重启 QQ 后，
`am start -W` 返回：

```text
Status: ok
LaunchState: WARM
Activity: com.miui.securitycenter/com.miui.applicationlock.AppLockActivity
```

宿主验收（UNRESOLVED）：等待用户手动解锁应用锁并确认，随后核对真实 QQ
进程的 `source=scan`／`source=cache` 激活日志，以及好友／群／临时会话撤回与提醒。
独立原生探针主动产生的失败日志不能作为 QQ 的启动结果。
LSPosed 热重载只重绑 Java 回调，不会替换已加载的 native 引擎。

设备回滚：

```powershell
adb -s 192.168.0.136:6677 install -r app/build/analysis/native-recall-9.3.95/rollback-installed.apk
```
