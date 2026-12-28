package com.owo233.tcqt.loader.validation

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.owo233.tcqt.core.config.ModuleThemeMode
import com.owo233.tcqt.core.env.TCQTBuild
import com.owo233.tcqt.core.env.copyToClipboard
import com.owo233.tcqt.features.chat.MsgDetailContent
import com.owo233.tcqt.features.chat.ChatUnreadButton
import com.owo233.tcqt.ui.component.ActionButton
import com.owo233.tcqt.ui.component.AdaptiveContent
import com.owo233.tcqt.ui.component.HostDialog
import com.owo233.tcqt.ui.component.LocalUiBackdrop
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.TCQTAlertDialog
import com.owo233.tcqt.ui.component.UiScene
import com.owo233.tcqt.ui.component.horizontalSafePadding
import com.owo233.tcqt.ui.settings.AboutDestinationDialog
import com.owo233.tcqt.ui.settings.AboutLinkAction
import com.owo233.tcqt.ui.settings.GroupCodeDialog
import com.owo233.tcqt.ui.settings.CategoryCard
import com.owo233.tcqt.ui.settings.EmptyStateCard
import com.owo233.tcqt.ui.settings.FeatureSummaryCard
import com.owo233.tcqt.ui.settings.OptionGroup
import com.owo233.tcqt.ui.settings.SaveChangesBar
import com.owo233.tcqt.ui.settings.SearchPromptCard
import com.owo233.tcqt.ui.settings.SettingsRoute
import com.owo233.tcqt.ui.settings.ThemeModePreference
import com.owo233.tcqt.ui.settings.TopBar
import com.owo233.tcqt.ui.settings.aboutPage
import com.owo233.tcqt.ui.settings.model.CategoryUiState
import com.owo233.tcqt.ui.settings.model.FeatureOptionGroup
import com.owo233.tcqt.ui.settings.model.OptionItem
import com.owo233.tcqt.ui.settings.rememberAboutGradient
import com.owo233.tcqt.ui.settings.rememberCategoryCountWidth
import com.owo233.tcqt.ui.theme.SettingTheme
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

/** Renders production settings components with synthetic data; no host settings are opened. */
class SettingsAboutPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = if (intent.getBooleanExtra("landscape", false)) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val dark = intent.getBooleanExtra("dark", false)
        val search = intent.getBooleanExtra("search", false)
        val options = intent.getBooleanExtra("options", false)
        val summary = intent.getBooleanExtra("summary", false) || search || options
        enableEdgeToEdge()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, intent.getFloatExtra("fontScale", 1f))) {
                SettingTheme(
                    themeMode = if (dark) ModuleThemeMode.Dark else ModuleThemeMode.Light,
                    monetEnabled = intent.getBooleanExtra("monet", false),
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
                        // A covered entry keeps the real navigation scrim beneath the preview.
                        val stack = remember { navBackStackOf(SettingsRoute(), SettingsRoute(key = "preview")) }
                        NavDisplay(
                            backStack = stack,
                            onBack = ::finish,
                            transition = NavTransitions.Expansion,
                            effects = NavDisplayEffects(
                                cornerClipMode = NavCornerClipMode.All,
                                blockInputDuringTransition = true,
                                cornerClipRadius = rememberNavSystemCornerRadius(),
                                backdropColor = MiuixTheme.colorScheme.surface,
                            ),
                        ) {
                            entry<SettingsRoute> { route ->
                                if (route.key.isEmpty()) {
                                    Box(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface))
                                    return@entry
                                }
                                val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
                                var query by remember { mutableStateOf(intent.getStringExtra("query").orEmpty()) }
                                var optionValue by remember { mutableIntStateOf(1) }
                                var dialog by remember { mutableStateOf(intent.getBooleanExtra("dialog", false)) }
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
                                var groupCode by remember { mutableStateOf(intent.getBooleanExtra("groupCode", false)) }
                                if (groupCode) GroupCodeDialog(onDismiss = { groupCode = false })
                                val initialItem = intent.getIntExtra("item", 0)
                                // A restored list and its header must start at the same scroll position.
                                val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState(
                                    initialHeightOffset = if (initialItem > 0) -Float.MAX_VALUE else 0f,
                                    initialContentOffset = if (initialItem > 0) -2f else 0f,
                                ))
                                val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialItem)
                                val aboutGradient = if (summary) null else rememberAboutGradient()
                                Scaffold(
                                    modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface).imePadding(),
                                    containerColor = if (summary) MiuixTheme.colorScheme.surface else Color.Transparent,
                                    bottomBar = {
                                        if (summary && !search) Box(Modifier.navigationBarsPadding()) {
                                            SaveChangesBar(3, backdrop) { dialog = true }
                                        }
                                    },
                                    topBar = {
                                        TopBar(
                                            backdrop = backdrop,
                                            title = if (summary) "设置" else "关于 ${TCQTBuild.APP_NAME}",
                                            showBack = true,
                                            isSearchActive = search,
                                            searchQuery = query,
                                            onBack = ::finish,
                                            onSearchRequested = null,
                                            onSearchClosed = ::finish,
                                            onSearchQueryChange = { query = it },
                                            isErrorOverviewActive = false,
                                            isExportingBugReport = false,
                                            onExportBugReportClick = {},
                                            scrollBehavior = if (search) null else scrollBehavior,
                                            compact = !summary,
                                        )
                                    },
                                ) { padding ->
                                    Box(Modifier.fillMaxSize().layerBackdrop(backdrop).then(aboutGradient?.background ?: Modifier)) {
                                        AdaptiveContent { sidePadding ->
                                            val aboutViewport = if (summary) Modifier else Modifier
                                                .padding(top = padding.calculateTopPadding()).clipToBounds()
                                            val categorySamples = listOf(
                                                Triple("聊天", 21, 34),
                                                Triple("高级", 6, 14),
                                                Triple("外观", 6, 8),
                                                Triple("净化", 6, 8),
                                                Triple("菜单", 4, 6),
                                                Triple("通知", 0, 5),
                                            )
                                            val countWidth = if (summary && !search && !options) {
                                                rememberCategoryCountWidth(categorySamples.maxOf { it.third })
                                            } else 0.dp
                                            LazyColumn(
                                                modifier = Modifier.fillMaxSize().then(aboutViewport).horizontalSafePadding()
                                                    .then(if (search) Modifier else Modifier.nestedScroll(scrollBehavior.nestedScrollConnection))
                                                    .overScrollVertical(),
                                                state = listState,
                                                contentPadding = PaddingValues(
                                                    start = sidePadding,
                                                    end = sidePadding,
                                                    top = if (summary) padding.calculateTopPadding() + 8.dp else 8.dp,
                                                    bottom = padding.calculateBottomPadding() + 24.dp,
                                                ),
                                            ) {
                                                if (search) {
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
                                                        PreferenceSegment(first = true, last = true) {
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
                                                } else if (summary) {
                                                    item { FeatureSummaryCard(enabledCount = 24, disabledCount = 63, errorCount = 0, onErrorClick = {}) }
                                                    item { SmallTitle("功能") }
                                                    categorySamples.forEachIndexed { index, [label, enabled, total] ->
                                                        item {
                                                            PreferenceSegment(first = index == 0, last = index == categorySamples.lastIndex) {
                                                                CategoryCard(
                                                                    category = CategoryUiState(label, label, 0, label, index, emptyList(), emptyList(), true, enabled, total),
                                                                    countWidth = countWidth,
                                                                    onClick = {},
                                                                )
                                                            }
                                                        }
                                                    }
                                                    item { SmallTitle("主题模式") }
                                                    item { ThemeModePreference(if (dark) ModuleThemeMode.Dark else ModuleThemeMode.Light) {} }
                                                } else aboutPage(
                                                    hostVersion = "QQ 9.3.75 (42040) GuanWang",
                                                    frameworkName = "Zygisk",
                                                    titleModifier = aboutGradient?.title ?: Modifier,
                                                    onSourceClick = {},
                                                    onChooseDestination = { aboutLinkAction = it },
                                                    onGroupClick = {},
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
}
