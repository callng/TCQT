package com.owo233.tcqt.loader.validation

import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.owo233.tcqt.core.config.ModuleThemeMode
import com.owo233.tcqt.core.env.TCQTBuild
import com.owo233.tcqt.core.env.copyToClipboard
import com.owo233.tcqt.features.chat.ChatUnreadButton
import com.owo233.tcqt.features.chat.MsgDetailContent
import com.owo233.tcqt.ui.component.ActionButton
import com.owo233.tcqt.ui.component.AdaptiveContent
import com.owo233.tcqt.ui.component.ColorPickerDialog
import com.owo233.tcqt.ui.component.HostDialog
import com.owo233.tcqt.ui.component.LocalUiBackdrop
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.TCQTAlertDialog
import com.owo233.tcqt.ui.component.UiScene
import com.owo233.tcqt.ui.component.horizontalSafePadding
import com.owo233.tcqt.ui.component.listPadding
import com.owo233.tcqt.ui.component.pageScroll
import com.owo233.tcqt.ui.component.recordBackdrop
import com.owo233.tcqt.ui.component.rememberUiBackdrop
import com.owo233.tcqt.ui.settings.AboutDestinationDialog
import com.owo233.tcqt.ui.settings.AboutLinkAction
import com.owo233.tcqt.ui.settings.CategoryCard
import com.owo233.tcqt.ui.settings.EmptyStateCard
import com.owo233.tcqt.ui.settings.FeatureSummaryCard
import com.owo233.tcqt.ui.settings.FeatureTextArea
import com.owo233.tcqt.ui.settings.GroupCodeDialog
import com.owo233.tcqt.ui.settings.OptionGroup
import com.owo233.tcqt.ui.settings.SearchPromptCard
import com.owo233.tcqt.ui.settings.SettingsNavigation
import com.owo233.tcqt.ui.settings.SettingsPage
import com.owo233.tcqt.ui.settings.SettingsRoute
import com.owo233.tcqt.ui.settings.SettingsSearchState
import com.owo233.tcqt.ui.settings.SettingsTab
import com.owo233.tcqt.ui.settings.TopBar
import com.owo233.tcqt.ui.settings.aboutPage
import com.owo233.tcqt.ui.settings.generalSettings
import com.owo233.tcqt.ui.settings.model.CategoryUiState
import com.owo233.tcqt.ui.settings.model.FeatureOptionGroup
import com.owo233.tcqt.ui.settings.model.OptionItem
import com.owo233.tcqt.ui.settings.model.TextAreaUiState
import com.owo233.tcqt.ui.settings.rememberAboutGradient
import com.owo233.tcqt.ui.settings.rememberCategoryCountWidth
import com.owo233.tcqt.ui.settings.rememberSettingsTabs
import com.owo233.tcqt.ui.settings.settingsGroupTitle
import com.owo233.tcqt.ui.theme.SettingTheme
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Renders production settings components with synthetic data; no host settings are opened. */
class SettingsAboutPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = if (intent.getBooleanExtra("landscape", false)) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val dark = intent.getBooleanExtra("dark", false)
        val previewSearch = intent.getBooleanExtra("search", false)
        val previewOptions = intent.getBooleanExtra("options", false)
        val benchmark = intent.getBooleanExtra("benchmarkTabs", false)
        val measureSearch = intent.getBooleanExtra("benchmarkSearch", false)
        val initialTab = when {
            benchmark || measureSearch || previewSearch || previewOptions -> SettingsTab.Features
            intent.getBooleanExtra("general", false) -> SettingsTab.General
            intent.getBooleanExtra("summary", false) -> SettingsTab.Features
            else -> SettingsTab.About
        }
        enableEdgeToEdge()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, intent.getFloatExtra("fontScale", 1f))) {
                var mode by remember { mutableStateOf(if (dark) ModuleThemeMode.Dark else ModuleThemeMode.Light) }
                var monet by remember { mutableStateOf(intent.getBooleanExtra("monet", false)) }
                var blur by remember { mutableStateOf(intent.getBooleanExtra("blur", true)) }
                var smooth by remember { mutableStateOf(intent.getBooleanExtra("smooth", true)) }
                SettingTheme(
                    themeMode = mode,
                    monetEnabled = monet,
                    blurEnabled = blur,
                    smoothCorners = smooth,
                ) {
                    UiScene {
                        if (intent.getBooleanExtra("chatUnread", false)) {
                            Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                    listOf("", "99", "100", "1000", "4000000000", Long.MAX_VALUE.toString()).forEach { count ->
                                        ChatUnreadButton(count, "跳转到最新消息 $count") {}
                                    }
                                }
                            }
                            return@UiScene
                        }
                        if (intent.getBooleanExtra("json", false)) {
                            val sample = remember {
                                """
                                {
                                  "_class": "com.tencent.qqnt.kernel.nativeinterface.MsgRecord",
                                  "_hash": "0xfe8eef5",
                                  "msgSeq": 3228,
                                  "msgTime": 1796513995,
                                  "isRead": true,
                                  "isRecalled": false,
                                  "anonymousExtInfo": null,
                                  "text": "你好，TCQT",
                                  "chatType": 2,
                                  "score": -12.75,
                                  "ratio": 1.2e-3,
                                  "flags": [0, 1, true, false, null],
                                  "metadata": {"source": "QQ", "count": 3},
                                  "escaped": "他说：\"你好\"",
                                  "path": "C:\\messages\\",
                                  "unicode": "İX / 😀 / \u4f60",
                                  "contentStatus": {
                                    "currentStatus": 0,
                                    "preStatus": null
                                  },
                                  "elements": [
                                    {"type": 1, "text": "MsgRecord"},
                                    {"type": 2, "text": ""}
                                  ],
                                  "extension": null
                                }
                                """.trimIndent()
                            }
                            CompositionLocalProvider(LocalUiBackdrop provides null) {
                                HostDialog(
                                    show = true,
                                    onDismissRequest = ::finish,
                                    onDismissFinished = {},
                                ) {
                                    MsgDetailContent(
                                        title = "MsgRecord",
                                        jsonString = sample,
                                        initialSearchQuery = intent.getStringExtra("query").orEmpty(),
                                        onCopy = { copyToClipboard(sample) },
                                        onDismiss = ::finish,
                                    )
                                }
                            }
                            return@UiScene
                        }
                        val stack = remember {
                            navBackStackOf(SettingsRoute()).apply {
                                if (previewOptions) add(SettingsRoute(SettingsPage.Feature, "preview"))
                            }
                        }
                        val searchState = remember {
                            SettingsSearchState({ "" }, {}, { throw it }).apply {
                                if (previewSearch) {
                                    enter(stack.last() as SettingsRoute)
                                    update(intent.getStringExtra("query").orEmpty())
                                }
                            }
                        }
                        var dialog by remember { mutableStateOf(intent.getBooleanExtra("dialog", false)) }
                        var colorDialog by remember { mutableStateOf(intent.getBooleanExtra("color", false)) }
                        if (colorDialog) ColorPickerDialog(
                            title = "选择颜色",
                            initialColor = MiuixTheme.colorScheme.primary,
                            onDismissRequest = { colorDialog = false },
                            onConfirm = { colorDialog = false },
                        )
                        if (dialog) TCQTAlertDialog(
                            title = "设置已保存",
                            text = { Text("是否现在重启宿主以应用修改？") },
                            onDismissRequest = { dialog = false },
                            confirmButton = { ActionButton(onClick = { dialog = false }) { Text("立即重启") } },
                            dismissButton = { ActionButton(onClick = { dialog = false }) { Text("稍后") } },
                        )
                        var aboutLinkAction by remember {
                            val actionName = intent.getStringExtra("aboutAction")
                            mutableStateOf(AboutLinkAction.entries.firstOrNull { it.name == actionName })
                        }
                        aboutLinkAction?.let { action ->
                            AboutDestinationDialog(
                                action = action,
                                onDismissRequest = { aboutLinkAction = null },
                                onGitHubClick = {},
                                onTelegramClick = {},
                            )
                        }
                        var groupCode by rememberSaveable { mutableStateOf(intent.getBooleanExtra("groupCode", false)) }
                        if (groupCode) GroupCodeDialog(
                            onDismiss = { groupCode = false },
                            onCopy = { copyToClipboard(it, showToast = false).isSuccess },
                        )
                        val pager = rememberPagerState(initialPage = initialTab.ordinal) { SettingsTab.entries.size }
                        val tabState = rememberSettingsTabs(pager)
                        val goBack: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else finish() }
                        val events = remember { StringBuilder("time,event\n") }
                        if (Build.VERSION.SDK_INT >= 31 && measureSearch) {
                            val ime = WindowInsets.ime
                            LaunchedEffect(Unit) {
                                var previous = 0
                                var shrinking = false
                                snapshotFlow { ime.getBottom(density) }.collect { height ->
                                    if (height > 0 && previous == 0) events.appendLine("${System.nanoTime()},ime=true")
                                    if (height < previous && !shrinking) events.appendLine("${System.nanoTime()},hiding")
                                    if (height == 0) events.appendLine("${System.nanoTime()},ime=false")
                                    shrinking = height < previous
                                    previous = height
                                }
                            }
                            LaunchedEffect(Unit) {
                                measureSearchFrames(stack, searchState, events)
                                finish()
                            }
                        } else if (Build.VERSION.SDK_INT >= 31 && benchmark) {
                            LaunchedEffect(Unit) {
                                measureTabFrames(tabState)
                                finish()
                            }
                        }
                        SettingsNavigation(
                            stack = stack,
                            search = searchState,
                            tabState = tabState,
                            onBack = goBack,
                            pendingCount = intent.getIntExtra("pending", if (previewOptions) 3 else 0),
                            onSave = { dialog = true },
                            snackbarHostState = remember { SnackbarHostState() },
                        ) { route, layout, navigation, navigateBack ->
                            val search = route.page == SettingsPage.Search
                            if (measureSearch && search) {
                                LaunchedEffect(layout.searchReady) {
                                    events.appendLine("${System.nanoTime()},ready=${layout.searchReady}")
                                }
                            }
                            val options = route.page == SettingsPage.Feature
                            val category = route.page == SettingsPage.Directory && route.key.isNotEmpty()
                            val summary = route != SettingsTab.About.route
                            val general = route == SettingsTab.General.route
                            val backdrop = if (search) null else rememberUiBackdrop(MiuixTheme.colorScheme.surface)
                            val query = layout.searchSession?.query.orEmpty()
                            var optionValue by remember { mutableIntStateOf(1) }
                            val initialItem = intent.getIntExtra("item", 0)
                            // A restored list and its header must start at the same scroll position.
                            val scrollBehavior = if (search) null else MiuixScrollBehavior(rememberTopAppBarState(
                                initialHeightOffset = if (initialItem > 0) -Float.MAX_VALUE else 0f,
                                initialContentOffset = if (initialItem > 0) -2f else 0f,
                            ))
                            val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialItem)
                            val aboutGradient = if (summary) null else rememberAboutGradient(pager)
                            Scaffold(
                                modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface),
                                containerColor = if (summary) MiuixTheme.colorScheme.surface else Color.Transparent,
                                topBar = {
                                    TopBar(
                                        backdrop = backdrop,
                                        layout = layout,
                                        title = when {
                                            general -> "通用"
                                            category -> route.key
                                            options -> "功能预览"
                                            summary -> "设置"
                                            else -> "关于 ${TCQTBuild.APP_NAME}"
                                        },
                                        isContentScrolled = listState.canScrollBackward,
                                        isSearchActive = search,
                                        onBack = navigateBack,
                                        onSearchRequested = if (route.page == SettingsPage.Directory) {
                                            { searchState.enter(route) }
                                        } else null,
                                        onSearchClosed = searchState::exit,
                                        onSearchQueryChange = { listState.requestScrollToItem(0) },
                                        isErrorOverviewActive = false,
                                        isExportingBugReport = false,
                                        onExportBugReportClick = {},
                                        scrollBehavior = scrollBehavior,
                                        compact = !summary,
                                    )
                                },
                            ) { padding ->
                                Box(Modifier.fillMaxSize().recordBackdrop(backdrop).then(aboutGradient?.background ?: Modifier).padding(layout.panePadding)) {
                                    AdaptiveContent { sidePadding ->
                                        val viewport = if (summary && !search) Modifier else Modifier
                                            .padding(top = padding.calculateTopPadding()).clipToBounds()
                                        val categorySamples = listOf(
                                            Triple("聊天", 21, 34),
                                            Triple("高级", 6, 14),
                                            Triple("外观", 6, 8),
                                            Triple("净化", 6, 8),
                                            Triple("菜单", 4, 6),
                                            Triple("通知", 0, 5),
                                        )
                                        val countWidth = if (route == SettingsTab.Features.route) {
                                            rememberCategoryCountWidth(categorySamples.maxOf { it.third })
                                        } else 0.dp
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize().then(viewport).horizontalSafePadding()
                                                .pageScroll(scrollBehavior).consumeWindowInsets(padding),
                                            overscrollEffect = null,
                                            state = listState,
                                            contentPadding = padding.listPadding(sidePadding, 8.dp, !summary || search, navigation),
                                        ) {
                                            if (category || (search && query == "预览")) {
                                                val detail = SettingsRoute(SettingsPage.Feature, "preview")
                                                settingsGroupTitle(if (search) "搜索结果 · 1" else "功能")
                                                item {
                                                    PreferenceSegment(first = true, last = true) {
                                                        ArrowPreference(
                                                            title = "功能预览",
                                                            modifier = Modifier.navTransitionSource(detail),
                                                            onClick = { stack.add(detail) },
                                                        )
                                                    }
                                                }
                                            } else if (search) {
                                                item {
                                                    if (query.isBlank()) SearchPromptCard()
                                                    else EmptyStateCard(
                                                        MiuixIcons.Symbol.Search,
                                                        "未找到相关功能",
                                                        "换一个关键词试试",
                                                        animateIcon = true,
                                                    )
                                                }
                                            } else if (options) {
                                                item {
                                                    PreferenceSegment(first = true, last = false) {
                                                        OptionGroup(
                                                            group = FeatureOptionGroup(
                                                                key = "preview",
                                                                title = "",
                                                                isMulti = true,
                                                                fallbackValue = 1,
                                                                options = listOf(
                                                                    OptionItem("保留QQ秀头像", 1),
                                                                    OptionItem("保留头像挂件", 2),
                                                                    OptionItem("保留装扮效果", 4),
                                                                ),
                                                            ),
                                                            currentValue = optionValue,
                                                            onValueChange = { optionValue = it },
                                                        )
                                                    }
                                                }
                                                item {
                                                    var text by remember { mutableStateOf("") }
                                                    PreferenceSegment(first = false, last = true) {
                                                        Box(Modifier.padding(16.dp)) {
                                                            FeatureTextArea(
                                                                TextAreaUiState("preview", "自定义内容", "输入内容", text),
                                                                repositionKey = Unit,
                                                                onValueChange = { text = it },
                                                            )
                                                        }
                                                    }
                                                }
                                            } else if (general) {
                                                generalSettings(mode, monet, { mode = it }, { monet = it },
                                                    { blur = it }, { smooth = it }, {})
                                            } else if (summary) {
                                                item { FeatureSummaryCard(enabledCount = 24, disabledCount = 63, errorCount = 0, onErrorClick = {}) }
                                                settingsGroupTitle("功能")
                                                categorySamples.forEachIndexed { index, [label, enabled, total] ->
                                                    item {
                                                        PreferenceSegment(first = index == 0, last = index == categorySamples.lastIndex) {
                                                            val directory = SettingsRoute(key = label)
                                                            CategoryCard(
                                                                category = CategoryUiState(label, label, enabled, total),
                                                                countWidth = countWidth,
                                                                modifier = Modifier.navTransitionSource(directory),
                                                                onClick = { stack.add(directory) },
                                                            )
                                                        }
                                                    }
                                                }
                                            } else aboutPage(
                                                hostVersion = "QQ 9.3.75 (42040) GuanWang",
                                                frameworkName = "Zygisk",
                                                titleModifier = aboutGradient?.title ?: Modifier,
                                                onSourceClick = {},
                                                onChooseDestination = { aboutLinkAction = it },
                                                onGroupClick = {},
                                                onShowGroupCode = { groupCode = true },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
