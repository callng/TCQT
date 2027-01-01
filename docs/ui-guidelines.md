# TCQT 界面规范

本规范以 TCQT 的实际入口、宿主环境和 Miuix **0.9.5-rc08** 为准。

## 范围与目标

TCQT 是嵌入 QQ/TIM 的工具模块。优先保证设置容易寻找、状态真实、操作明确、
键盘和小窗口下内容可达。界面提供信息层级，不用每个开关一张卡片的方式制造层级。

以下入口使用同一套设计：

| 入口                                 | 实现                                                      |
|--------------------------------------|-----------------------------------------------------------|
| 设置底栏、侧栏、保存栏               | `ui/settings/SettingsNavigation.kt`                       |
| 设置首页、分类、功能、搜索、异常列表 | `ui/settings/SettingScreen.kt`                            |
| 通知渠道管理                         | `ui/settings/NotificationChannelManagerActivity.kt`       |
| 清空、导出、重启等确认               | `ui/component/UiDialog.kt` 的 `TCQTAlertDialog`           |
| 备份还原                             | `ui/settings/SettingActivity.kt` 的 `BackupRestoreDialog` |
| GUID 编辑、资料卡、敏感信息确认      | `features/advanced/*Dialog.kt`                            |
| 消息 JSON 查看与搜索                 | `features/chat/MsgDetailDialog.kt`                        |
| 群管理菜单与子表单                   | `features/menu/troop/`                                    |
| DexKit 扫描进度、结果                | `ui/component/DexKitScanDialog.kt`                        |
| KernelSU/APatch WebUI                | 原生 HTML/CSS/JS，源文件位于 `zygisk-template/webroot/`   |

宿主原有的聊天气泡、导航条、系统应用选择器和系统 Toast 保留各自的平台语义。
WebUI 因模块体积预算使用原生 DOM 和系统字体；按参考图采用白底、浅灰细边框卡片、
柔和绿色开关和浅绿状态标签，标题放在卡片内部，减少装饰与字体粗细层级，
不引入 Compose/Skiko、WASM 或字库。Android 设置界面继续使用真实 Miuix 组件。
WebUI 主题颜色集中在 CSS 变量，内容宽度上限 800px，手机边距 12px，跟随系统浅色/深色。
对齐 OS4 的分组留白和控件尺寸，开关轨道为 49 × 28px，操作按钮至少高 48px。
支持连续圆角的 WebView 使用 `corner-shape`，其他环境回退到 16px 圆角。
使用语义化表单、可见键盘焦点、实时错误反馈，读取失败不得显示为“未安装”。
KernelSU WebUI 显式启用 `enableEdgeToEdge(true)`，保持系统栏可见，以管理器注入的安全区变量
避让状态栏、导航栏和横屏缺口，浏览器 `env()` 仅作回退。外部链接由模块脚本调用前台用户的
默认浏览器，不能依赖 WebView 的 A 标签或 `target="_blank"`。
`:webui:assembleWebUi` 检查 HTML/CSS/JS/SVG 总量不超过 64 KiB，并把资源暂存供 Zygisk ZIP 打包。
构建不需要 Node/npm；勿提交 `webui/build/`。`UiLayout.kt` / `UiDialog.kt` 仅供 Android 使用。
日志导出应打开系统分享面板，附件使用 MediaStore `content://` 和临时读取授权，禁止共享 `file://`。
`share-logs.sh` 在 root 下收集日志，独立的 `logshare.dex` 以 shell UID 调用 Android 分享；
不依赖 APK 安装或 `main.apk` 成功加载。分享失败时保留 `/data/adb/tcqt/last-share-report.txt`，
错误信息应包含保留路径。导出同时包含开机载荷激活结果和实际载荷哈希。

## 颜色、文字与形状

- 直接使用 `MiuixTheme.colorScheme`、`MiuixTheme.textStyles`。不再提供 Material 名称的主题映射。
- 页面底色用 `surface`，分组卡片用 `surfaceContainer`，次要文字用 `onSurfaceSecondary`。
  `primary` 表达主操作或选中，`error` 表达错误或破坏性操作；开关关闭不等于错误。
- 主操作的文字颜色用 `onPrimary`，错误操作用 `onError`。禁止页面内写十六进制颜色或固定黑白文字。
  消息 JSON 的语法和搜索配色也从当前主题派生，不能独立跟随宿主的深色判断。
  JSON key 保留主题主色的色相，字符串、数字、布尔值、null 使用独立语义色；
  从主题主色提取色度，在 Oklab 中按当前表面调整明度，正文对比度不低于 4.5:1。
  查看器使用等宽字体和实色 `surfaceContainer`，高亮只附加原文区间样式，
  不裁剪空白、不重新序列化，搜索定位和着色共用原字符串匹配区间。
- 普通设置行的字号、内边距、禁用态交给 Miuix Preference。分组标题用 `SmallTitle`；
  弹窗标题用 `title4`，说明用 `body2` 或 `footnote1`。
- 静态信息卡用 Miuix `Card` 或 `TCQTPanel`；连续分组用 `PreferenceSegment`。
  常规卡片圆角 16dp；小标记可以更小。自绘轮廓使用 `squircleBackground` / `squircleSurface` / `squircleClip`。
  真正圆形的头像或装饰允许 `CircleShape`。不要重复裁剪已由 Card 裁剪的内容。
- 图标依赖为 `miuix-icons-symbol`，引用 `MiuixIcons.Symbol.*`，类型是 `VariableSymbol`。
  `SymbolIcon` 统一承接当前内容色；不要再引入已移除的 `miuix-icons` / `miuix-glass-icons`。
  分类入口使用 40dp 的柔和底色与同系列符号，符号字重随启用状态变化；普通功能行保留文字层级。

## 玻璃材质与兼容范围

| 模块                 | 使用位置                                               |
|----------------------|--------------------------------------------------------|
| `miuix-icons-symbol` | 设置、聊天分组、消息、群管理等界面的符号               |
| `miuix-material`     | 概览卡的玻璃材质、工具栏的连续曲线形状                 |
| `miuix-blur`         | 页面、根弹出层和概览卡的独立背景采样                   |
| `miuix-squircle`     | 连续分组、图标底板与玻璃回退轮廓                       |
| `miuix-glass`        | 顶栏、导航栏、保存栏、对话框、底部面板、输入框和分段选择器 |
| `miuix-nav`          | 设置页路由栈、来源展开转场及返回手势                   |

- Activity 的 `SettingTheme` 内放置 `UiScene`，由它提供根 `Scaffold` 和 `LocalUiBackdrop`。
  根采样层记录页面及顶栏，根弹出层和遮罩必须位于采样层外，避免玻璃采样自身。
  每页顶栏只采样本页正文。导航和保存栏采样各自页面内的正文及顶栏，随所属页面一起转场。
  概览卡仅在启用模糊时记录自身的渐变底色。主题、联系人和群管理使用 `InlineSegmentedTabs`，
  页面内的分段选择器传未挂载的背景源，设置 `surfaceAlpha = 0f` 和 `shadow = null`，不采样页面。
  同一个 `LayerBackdrop` 不要同时挂在父子节点上。
- `SettingTheme` 统一应用背景模糊与平滑圆角偏好。两项独立保存，旧备份缺项时默认开启。
  运行时不支持时，开关显示关闭并禁用，保留用户偏好。模糊不生效时停止录制，Glass 组件
  使用实色回退。
- 首页概览使用主题派生的浅色渐变和 `puredThinGlass`，文字保持清晰。`glassPanel` 已按形状裁剪，回退时只填充背景色。
  顶栏使用渐进模糊，保存操作置于玻璃浮动工具栏。玻璃效果集中用于层级交叠处，
  连续设置行保留稳定的实色背景。
- `miuix-blur` 清单声明 minSdk 33。应用保留 minSdk 27，仅对
  `top.yukonga.miuix.kmp.blur` 设置 `tools:overrideLibrary`。
  直接使用的 `rememberLayerBackdrop` / `layerBackdrop` 只负责 Compose 图层记录；
  Shader 效果交给经过 `isRuntimeShaderSupported()` 检查的 Glass 组件。
  API 27–32 使用库的实色回退，不能直接调用无版本保护的 blur/RuntimeShader。
  新增材质时须核对库源码的回退路径；当前低版本路径经过源码审查，尚无低版本设备实测。
- `CompatibleComposeDialog` 是独立宿主窗口，无法采样其后的 QQ/TIM View。
  此处 `LocalUiBackdrop` 为 null，使用 Glass 的实色回退及弹出动效；不要为假玻璃重复创建窗口或截图宿主。

## 页面与分组

- OS4 设置页共用「功能」「通用」「关于」三个入口。窄屏使用 `GlassNavigationBar` 和可折叠大标题。
  扣除左右安全区后至少有 600dp，且窗口宽度至少 840dp 或高度小于宽度的 1.2 倍时，
  使用 `GlassNavigationRail` 和紧凑顶栏。可用宽度达到 840dp 时默认展开侧栏。
  同一宽度区间保留手动展开状态，顶栏、正文与保存操作同步避让侧栏。
  侧栏动画期间只让可见和部分可见的页面跟随宽度变化，停稳时同步屏外页面。
- `Scaffold` + `GlassTopAppBar(scrollBehavior)` + `LazyColumn`；列表接入顶栏的 nested scroll 和 Miuix overscroll。
  固定搜索框的顶部留白取安全区和 `GlassNavigationRailDefaults.MinTopInset` 的较大值，与玻璃顶栏一致。
  搜索页只保留列表滚动和 overscroll，不创建或接入折叠顶栏的 scrollBehavior，
  避免未测量的折叠范围吞掉滚动；切页动画中的旧列表不得驱动新页面的顶栏。
  「功能」「通用」「关于」顶栏不显示返回图标。子页和搜索层保留 `GlassIconButton` 返回入口，
  使用 28dp 的 `MiuixIcons.Symbol.ChevronBackward`，触摸范围 48dp。
- `AdaptiveContent` 提供水平边距：手机 12dp，宽窗口居中、内容宽度最多 800dp。
  列表本身保持全宽，边缘区域也可以滚动。使用 `horizontalSafePadding()` 避让横屏缺口。
- 消费 Scaffold 的 top/bottom padding；列表末尾保留 24dp。保存栏使用 Scaffold `bottomBar`，
  由测量结果自动为列表让位，导航栏 inset 只消费一次。首页和分类页不随搜索层的键盘改变高度。
  搜索、详情等输入页在 Scaffold 上先 `fillMaxSize().background(surface)` 再 `imePadding()`，使键盘让位区域仍是不透明的页面底色，
  避免输入法圆角透出导航栈的灰色遮罩。
- 一个语义分组是一张连续卡片。分类行使用 `ArrowPreference`，直接布尔项使用 `SwitchPreference`；
  带子设置的功能使用箭头行进入独立详情页，尾部显示启用状态；详情页首行是总开关。
  行内统一使用 16dp 水平/垂直边距，说明采用 body2，普通功能行不用状态药丸挤占正文。
- 每个分类或功能是独立 lazy item，使用功能 key / 分类完整路径作稳定 key。
  通过 `contentType` 区分标题、分类、功能和表单控件。用 `listPadding` 在布局阶段读取变化的栏高，
  用 `pageScroll` 将列表的回弹与本页顶栏关联，并关闭 LazyColumn 自带的 overscroll。
  `CategoryDirectory` 只索引静态路径、顺序和子树成员，分类计数和可见设置行读取当前编辑会话。
  通过 `PreferenceSegment(first, last)` 拼接首末圆角，不把整个功能目录放进一个 lazy item。
  详情页的选项、滑块和文本域也按字段拆成稳定 lazy item；长日志保持可选择复制。
  每个页面分别保存列表位置和大标题折叠状态；返回详情页来源时保留搜索条件。
- 设置页在 `NavDisplay` 根路由中用一个 `HorizontalPager` 展示「功能」「通用」「关于」。
  底栏和横屏侧栏共用 `PagerState`，点按和横滑使用相同的 Miuix 弹簧，纵向手势交给各页列表。
  `SettingsTabs` 在点按时立即选中目标。弹簧完成或被拖动打断后，选中项跟随 `currentPage`。
  首帧后分帧预加载其余两页和搜索层，滑动或打开搜索时暂停预加载。关于页渐变只在该页停稳且可见时播放。
  同级切换不改动 `NavBackStack`，从「通用」「关于」返回一次回到「功能」。分类和详情页按原栈逐级返回。
  `NavDisplay` 保留栈顶及下方两层，避免从详情返回分类时重建首页分页器。
  分类和功能详情入口绑定 `navTransitionSource`，Android 13 及以上使用 Miuix 的来源展开转场。
  无来源位置的页面由库回退至滑动转场。过渡期间阻止重复点击，预测返回交给导航组件。
  路由和编辑会话分别保存，返回、搜索与切页不得丢弃待保存修改。
- 单选用 `GlassDropdownPreference` 的锚定勾选菜单，多选用 `CheckboxPreference`，数值用 `SliderPreference`。
  不给每个子选项再套一张不同底色的卡片。滑块保存值必须经过 `normalizeSliderValue`。
  多选组的留白放在每行 `insideMargin` 内，标题单独加边距；组外层不得加 padding 缩小按压反馈区域。
  行反馈铺满分组宽度，由 `PreferenceSegment` 统一裁剪首末圆角。
- 设置、联系人、聊天文件夹与消息查看器共用 `SearchField`，用 `GlassTextField(state = …)` 直接编辑 `TextFieldState`。
  历史词等外部填入将光标置于末尾，
  普通输入、手动选择和中文组合输入不得强制移到末尾。设置搜索在发起搜索的目录页内淡入，
  覆盖底栏或侧栏，底下的分页器不响应键盘高度变化。首页首帧后可提前测量搜索层，隐藏时不放置、
  不接收焦点和触摸。淡入和页面转场结束后才首次请求焦点，从详情返回保留查询且不再自动拉起键盘。
  搜索输入法动作和设置搜索页的空白点击收起键盘，Escape 关闭设置搜索。搜索层退出期间继续接管返回。
  淡出期间保留原结果，重新打开从空查询开始。设置页空查询只显示提示或历史。
  固定搜索框下方裁剪滚动视口，修改查询时列表回到首项，联系人批量操作随列表滚动。
  联系人名称可随数据到达显示，进入动画结束后再加载头像。宿主解码器保留原有线程，文件回退解码在 IO 线程执行。
  消息查看器在正文下方显示匹配计数和翻页按钮，内容区不足 400dp 高时只保留顶部关闭入口。
  搜索、高亮统一使用原字符串的忽略大小写匹配，不通过转小写字符串计算偏移。
  搜索框使用中性填充，不使用表单的蓝色聚焦描边；前置 Symbol 为 20dp、左侧 16dp、文字间距 8dp，
  清空图标 22dp，返回/清空按钮触摸范围 48dp，保留主题色光标。验收空输入、输入和清空后的光标位置。
  搜索提示和无结果卡使用中性色原生 Symbol，不加蓝色圆底。无结果状态首次出现时，
  放大镜轻微左右移动并改变线条粗细，560ms 后静止；停留在无结果状态继续输入不重复播放，
  不使用循环加载动画。动画遵循系统时长缩放，图标变量在绘制阶段读取。
  该 value 重载已废弃。后续迁移 state API 时必须保留选区、中文组合输入和外部查询替换语义。
- 设置仍是“修改 → 保存 → 重启生效”。行内标识未保存，仅有草稿时显示底部主按钮和待保存数量。
  保存按钮最小高度 52dp、图标 20dp，文字/图标都用 onPrimary，不使用无尺寸约束的 FAB 内容。
  保存栏位于手机底栏上方，进入子页面后仍可保存。「通用」提供主题设置和备份还原入口。
  首页顶部只展示已启用、未启用、功能总数与异常入口；三列等宽，数字与标签在列内居中，顶部对齐。
  首页和分类只统计独立功能的主开关（`ActionUiType.SWITCH`），子配置和纯跳转入口不计数。
  主题模式使用可滑动的 `GlassSegmentedTabRow`，高度随字体缩放。动态颜色、背景模糊、平滑圆角归入「外观」。
  关于页的项目名、模块版本和构建时间取 `TCQTBuild`，宿主版本、渠道和注入方式集中放在这里；
  查看源代码打开项目仓库。「获取更新」和「反馈问题」点击后弹窗选择 GitHub 或 Telegram。
  获取更新对应 GitHub CI 工作流和 Telegram CI 频道，反馈问题对应 GitHub Issues 和 Telegram 群组。
  其下提供独立「Telegram 群组」入口。
  连续点击 5 次「构建时间」打开 Telegram 入群验证弹窗，单次间隔不超过 800 毫秒。
  用 GlassTextField 输入或粘贴 8 位数字挑战码，保留前导零。输满后离线显示 6 位验证码并启用复制，
  不满 8 位时隐藏结果并禁用复制。未配置密钥的构建不显示示例码。
  弹窗由页面持有，点遮罩、失焦和系统返回都不关闭。只在点击「关闭」或复制验证码成功后关闭。
  关于页不显示图标，名称与版本居中，保留连续 Preference 分组。
  背景采用 OS3 着色器与粉、紫、蓝循环配色；色块持续移动，离开前台暂停，
  关于页中央项目名取其背后的同一渐变，使用参考项目的浅／深色混色参数填充字形，随背景同步变色；
  系统关闭动画时保持静态，Android 13 以下回退为同色系静态渐变。
  透明顶栏显示同一背景，列表视口在顶栏下裁剪，滚动内容不得穿过标题或系统栏。
  不添加许可证列表、调试开关或重复的操作说明。
  分类和页面切换不得清除草稿。运行异常、初始化条件不满足和未保存要分别表达。

## 弹窗与宿主窗口

- Activity 内使用根 `UiScene` 承载的 `GlassDialog`；简单确认走 `TCQTAlertDialog`，
  正文可滚动、操作固定在底部，按钮使用 `GlassDialogButton` 的主次角色。
- 从宿主 View 打开的界面继承 `CompatibleComposeDialog`。基类只维护一个兼容的 Android 窗口和
  生命周期，内部透明 `Scaffold` 承载 `HostDialog`（Miuix `GlassDialog`）。
  不再重复实现遮罩、阴影、手写入场动画，不在这个窗口里再创建 `WindowDialog`。
- 群管理使用 `GlassBottomSheet`。由外层统一补 bottom system bars / display cutout；
  IME 由 Miuix sheet 处理，子页面不得再重复加导航栏或键盘 inset。
- 表单用 `DialogForm`：最大内容高度 560dp、内边距 24dp、正文滚动、按钮固定。
  宿主弹窗最大宽度 560dp，Miuix 负责窄屏底部呈现和宽屏居中。
- 操作顺序是取消在前、确认在后；三操作表单可用“恢复 / 取消 / 保存”。
  同行按钮等权，间距 12dp，操作按钮默认水平内边距 16dp，避免窄屏短标签被多余留白挤换行。
  确认使用主色，取消使用中性色；敏感复制等操作可用错误色。
- 输入无效时保留弹窗和原输入，在输入旁显示原因。只有校验成功才关闭并执行回调。
  不要把“应用主题”“选择备份目录”等重要能力只藏在长按里。
- `dismiss()` 仅请求关闭；Miuix 的 `onDismissFinished` 调用 `dismissImmediately()` 释放窗口。
  不使用固定毫秒数猜测动画长度。Activity 销毁/扫描窗口切换时直接释放；组合随生命周期销毁。
- 进度 Flow 使用 `collectAsStateWithLifecycle()`。扫描期间遵守 `canDismiss`，结束后提供关闭或重启操作。
- DexKit 扫描显示总进度和当前功能进度，功能名称用 `primary` 高亮；进度按查找项计数，
  共用项只计入一次总进度。总耗时和当前功能耗时独立于查询完成事件刷新，结束后保留总耗时
  和超过 1.5 秒的最慢五个功能，没有符合项时隐藏整个耗时列表；准备、查找、保存阶段由扫描流程明确切换。

## 维护与验收

聊天分组栏参考 Telegram `FilterTabsView`：文字和角标决定自然宽度，空间足够时把剩余宽度均分给各标签，
空间不足时横向滚动；常规选中背景高 28dp，整栏高 44dp，大字体按实际文字高度适配。
默认浅色／夜间主题下，分组栏整块底层沿用 QQ 原生搜索栏的导航区背景色，
胶囊两侧和上下留白与头像、搜索区连续。自定义主题下外侧透明，让 QQ 的背景图按原坐标连续显示；
胶囊填色取主题搜索框内部颜色，文字、选中态和角标取宿主搜索文字色，避免固定蓝色和白底。
宿主搜索背景更新时同步重取配色，不把主题图片拉伸成另一块背景。
角标显示未读会话数；不常驻尾部菜单按钮，不在固定头部中放空状态文案。
长按打开锚定的 Miuix 菜单，进入排序模式后才拖动，排序时右侧提供完成按钮。
点击区域保留整栏高度，按压反馈放在胶囊轮廓内裁剪，不能在标签外出现矩形遮罩。
内置分类的编辑入口打开独立的文件夹管理页，自定义文件夹直接进入独立编辑页；“添加聊天”打开选择页。
这些宿主文件夹页面使用紧凑的 `GlassTopAppBar`，遵循 Telegram 的导航层级；玻璃保存栏消费导航栏 inset。
长按自定义文件夹支持直接删除确认，编辑页也有删除入口。
批量标记已读按文件夹筛选完整会话列表（含折叠会话），普通聊天和频道分别调用 QQ 原生接口，由宿主回调更新列表与角标。

新增界面先复用 `UiLayout.kt` / `UiDialog.kt` 和 Miuix 原生组件，再判断是否需要新封装。
`TCQTPanel` 复用 Card 的平滑圆角和配色，但保留 Box 的尺寸约束以便图标居中，`ActionButton` 承接 GlassDialogButton 的主次角色；
避免再建立一套仿其他设计系统的组件或主题 API。

悬浮底栏保留 QQ 原生 Tab 的图标、标题、角标与点击行为。原生底栏的位移、透明度、
可见性同时驱动表面、选中胶囊、投影和触摸容器；下拉小程序完全展开时外层用 INVISIBLE，
保持悬浮容器的固定测量高度，收起后恢复。底栏移动或隐藏时暂停页面延伸，避免修改小程序页面的布局。
两套实现都在 QQ 主题刷新前交还原生视图树，保留 QQ 当前动画状态，刷新后按新的视图重新安装；
小程序尚未收起时等待原生底栏重新可见，不把这段等待算作安装失败。
普通表面和玻璃色垫在安装时采样原生底栏背景，描边、选中底色从未选中标题的实际文字色派生；
主题文字色识别排除角标。原生图标和角标的背景保留，液滴允许黑白选中色并在主题刷新后清空旧强调色。
设备验收覆盖默认、深色、自定义主题及其来回切换，下拉一半、完全展开、收起和连续重复；
同时检查底栏隐藏后小程序底部可点击、原生 Tab 与角标恢复、底栏位置和缩放保持。

提交前运行：

```powershell
.\gradlew.bat :app:assembleDebug :app:testXposedDebugUnitTest :app:lintXposedDebug :app:lintZygiskDebug
```

设备验收覆盖浅色、深色、Monet、横屏/窄窗口、大字体、键盘打开、长说明和长日志；
检查分组首末圆角、返回/遮罩关闭、草稿保存、无效输入不退出、所有底部按钮可触达。
确认扫描不可关闭阶段、通知默认渠道不可删除、删除失败有反馈。
宿主注入环境仍需在 QQ/TIM 实机验收，普通编译或组件预览不能代替 Hook 运行验证。

独立 Debug 预览 `SettingsAboutPreviewActivity` 默认显示「关于」，可通过 `summary` 或 `general` 打开「功能」或「通用」。
`pending` 指定待保存数量，`blur` 和 `smooth` 分别控制模糊和平滑圆角。可用 `dialog`、`dark`、`monet`、
`fontScale`、`landscape`、`item` Intent 参数展示合成数据，`color` 打开选色弹窗，`aboutAction` 可传 `Updates` 或 `Feedback`
预览关于页的去向弹窗，`groupCode` 直接预览入群验证码弹窗，`search`、`query`、`options` 用于输入与多选行预览，
`json` 展示实际消息 JSON 查看器，`query` 可指定其初始搜索词；均不读写宿主设置；
`ChatGroupsPreviewActivity` 提供聊天文件夹预览。预览不能代替真实导航、IME 和宿主回调验收。
Android 12 及以上版本可单独传入 `--ez benchmarkTabs true`，预览会在合成数据上按六个方向切换四轮，
另测快速打断和系统返回。预览包外部文件目录下的 `tab-starts.csv` 记录目标、落点、偏移、
点按时和停稳后的选中项。两次选中项都应与目标一致。
`tab-frames.csv` 为纳秒级 FrameMetrics，`tab-checks.txt` 应为 `rapid=General back=Features`。
比较切页时按预期 VSYNC 时间戳去重，取每次切换起始 500 毫秒内的总帧耗时，启动和快速打断另算。
单独传入 `--ez benchmarkSearch true` 可在相同预览中连续开关搜索五次，再测立即返回、分类搜索和详情返回。
`search-frames.csv` 记录帧耗时，`search-events.csv` 记录搜索层就绪和键盘底部 inset 变化。
正常打开应先出现 `ready=true` 再出现 `ime=true`，打断和详情返回时不应出现新的键盘显示事件。
按预期 VSYNC 去重后统计每次 `open` 起 900 毫秒内的帧耗时，检查 `dropped` 是否为零。
另外对比每轮首次打开和重复打开的结果，记录采样间隔，避免把动态刷新率变化当作优化效果。
需要切换应用设置、主题或操作 UI 状态时由用户手动完成；安装、启动预览、截图和日志采集由工具执行。

Glass、Symbol、Nav、Material、LayerBackdrop、Preference 及 Android 版本保护实现均已对照
[`v0.9.5-rc08` 标签源码](https://github.com/compose-miuix-ui/miuix/tree/14a5fe7c8f897f65f3041bc3348b19a1b7fc89cd)核对。
