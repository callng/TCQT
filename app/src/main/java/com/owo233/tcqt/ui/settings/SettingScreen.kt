package com.owo233.tcqt.ui.settings

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.action.ActionUiType
import com.owo233.tcqt.core.config.ModuleThemeMode
import com.owo233.tcqt.core.config.formatHexColor
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.PlatformTools
import com.owo233.tcqt.core.env.TCQTBuild
import com.owo233.tcqt.core.env.copyToClipboard
import com.owo233.tcqt.core.hook.HookEngineManager
import com.owo233.tcqt.ui.component.AdaptiveContent
import com.owo233.tcqt.ui.component.ColorPickerDialog
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.horizontalSafePadding
import com.owo233.tcqt.ui.component.listPadding
import com.owo233.tcqt.ui.component.pageScroll
import com.owo233.tcqt.ui.component.recordBackdrop
import com.owo233.tcqt.ui.component.rememberUiBackdrop
import com.owo233.tcqt.ui.settings.model.CategoryUiState
import com.owo233.tcqt.ui.settings.model.FeatureItemUiState
import com.owo233.tcqt.ui.settings.model.SettingFeature
import com.owo233.tcqt.ui.theme.LocalBlurActive
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val SettingsRowPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)

internal fun softFadeScaleIn(initialScale: Float, durationMillis: Int) =
    fadeIn(animationSpec = tween(durationMillis, easing = FastOutSlowInEasing)) +
        scaleIn(initialScale = initialScale, animationSpec = tween(durationMillis))

internal fun softFadeScaleOut(targetScale: Float, durationMillis: Int) =
    fadeOut(animationSpec = tween(durationMillis, easing = FastOutSlowInEasing)) +
        scaleOut(targetScale = targetScale, animationSpec = tween(durationMillis))

private data class SettingsPageContentState(
    val path: String,
    val isAtRoot: Boolean,
    val isSearchActive: Boolean,
    val isErrorOverviewActive: Boolean,
    val isAppearanceActive: Boolean,
    val isAboutActive: Boolean,
    val detail: FeatureItemUiState?,
    val contactPicker: com.owo233.tcqt.ui.settings.model.TextAreaUiState?,
    val searchQuery: String,
    val categories: List<CategoryUiState>,
    val features: List<SettingFeature>,
) {
    val animationKey: String
        get() = when {
            contactPicker != null -> "contacts:${contactPicker.key}"
            detail != null -> "detail:${detail.feature.key}"
            isAppearanceActive -> "appearance"
            isAboutActive -> "about"
            isSearchActive -> "search"
            isErrorOverviewActive -> "errors"
            else -> "category:$path"
        }
}

@Composable
internal fun SettingScreen(
    viewModel: SettingViewModel,
    snackbarHostState: SnackbarHostState,
    themeMode: ModuleThemeMode,
    monetEnabled: Boolean,
    onThemeModeChange: (ModuleThemeMode) -> Unit,
    onMonetEnabledChange: (Boolean) -> Unit,
    onBlurChange: (Boolean) -> Unit,
    onSmoothCornersChange: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSearchRequested: () -> Unit,
    onSearchClosed: () -> Unit,
    onSourceClick: () -> Unit,
    onGitHubUpdatesClick: () -> Unit,
    onGitHubIssuesClick: () -> Unit,
    onTelegramChannelClick: () -> Unit,
    onTelegramGroupClick: () -> Unit,
    onSaveClick: () -> Unit,
    onBackupRestoreClick: () -> Unit,
    onSelectPngIcon: (String) -> Unit,
    isExportingBugReport: Boolean,
    onExportBugReportClick: () -> Unit,
    onFeatureClick: (String) -> Unit,
) = SettingsNavigation(
    stack = viewModel.navigationStack,
    search = viewModel.search,
    tabState = rememberSettingsTabs(viewModel.tabPager),
    onBack = onBack,
    pendingCount = viewModel.pendingChangeCount,
    onSave = onSaveClick,
    snackbarHostState = snackbarHostState,
) { route, layout, navigation, navigateBack ->
    val isAppearanceActive = route.page == SettingsPage.Appearance
    val isAboutActive = route.page == SettingsPage.About
    val isSearchActive = route.page == SettingsPage.Search
    val searchQuery = layout.searchSession?.query.orEmpty()
    val isErrorOverviewActive = route.page == SettingsPage.Errors
    val detail = if (route.page == SettingsPage.Feature) viewModel.feature(route.key) else null
    val contactPicker = if (route.page == SettingsPage.ContactPicker) viewModel.contactPickerField(route.key) else null
    val pageState = SettingsPageContentState(
        path = route.key,
        isAtRoot = route.page == SettingsPage.Directory && route.key.isEmpty(),
        isSearchActive = isSearchActive,
        isErrorOverviewActive = isErrorOverviewActive,
        isAppearanceActive = isAppearanceActive,
        isAboutActive = isAboutActive,
        detail = detail,
        contactPicker = contactPicker,
        searchQuery = searchQuery,
        categories = if (route.page == SettingsPage.Directory) viewModel.categoriesAt(route.key) else emptyList(),
        features = when (route.page) {
            SettingsPage.Errors -> viewModel.errorFeatures.value
            SettingsPage.Directory -> viewModel.featuresAt(route.key)
            SettingsPage.Search -> viewModel.featuresAt(route.key, searchQuery)
            else -> emptyList()
        },
    )
    // The fixed search field has no collapsing app bar to measure the scroll range.
    // Attaching its unmeasured behavior would consume upward drags indefinitely.
    val scrollBehavior = if (isSearchActive || contactPicker != null) null else {
        MiuixScrollBehavior(viewModel.getTopBarState(pageState.animationKey))
    }
    val title = when {
        contactPicker != null -> contactPicker.label
        detail != null -> detail.feature.label
        isAppearanceActive -> "通用"
        isAboutActive -> "关于 ${TCQTBuild.APP_NAME}"
        isErrorOverviewActive -> "运行异常"
        else -> viewModel.categoryTitle(route.key)
    }
    val contactPickerState = if (contactPicker != null) {
        rememberContactPickerState(snackbarHostState, contactPicker.contactType)
    } else null
    var contactPickerTab by rememberSaveable(route.key) { mutableIntStateOf(0) }

    var showGroupCode by rememberSaveable { mutableStateOf(false) }
    if (showGroupCode) {
        val context = LocalContext.current
        GroupCodeDialog(
            onDismiss = { showGroupCode = false },
            onCopy = { context.copyToClipboard(it).isSuccess },
        )
    }

    var aboutLinkAction by rememberSaveable { mutableStateOf<AboutLinkAction?>(null) }
    aboutLinkAction?.let { action ->
        AboutDestinationDialog(
            action = action,
            onDismissRequest = { aboutLinkAction = null },
            onGitHubClick = when (action) {
                AboutLinkAction.Updates -> onGitHubUpdatesClick
                AboutLinkAction.Feedback -> onGitHubIssuesClick
            },
            onTelegramClick = when (action) {
                AboutLinkAction.Updates -> onTelegramChannelClick
                AboutLinkAction.Feedback -> onTelegramGroupClick
            },
        )
    }

    var colorKey by rememberSaveable { mutableStateOf<String?>(null) }
    if (colorKey != null) {
        detail?.feature?.textAreas?.firstOrNull { it.key == colorKey }?.let { field ->
            val area = viewModel.textAreaState(field)
            ColorPickerDialog(
                title = area.label,
                initialColor = area.displayColor,
                onDismissRequest = { colorKey = null },
                onConfirm = { picked ->
                    colorKey = null
                    viewModel.setTextValue(area.key, formatHexColor(picked.toArgb()))
                },
            )
        }
    }

    val aboutGradient = if (isAboutActive) rememberAboutGradient(viewModel.tabPager) else null
    val hostVersion = remember(route) {
        if (isAboutActive) "${HookEnv.appName} ${HookEnv.versionName} (${HookEnv.versionCode}) ${PlatformTools.getHostChannel()}" else ""
    }
    val pageBackdrop = if (isSearchActive) null else rememberUiBackdrop(MiuixTheme.colorScheme.surface)
    val listState = remember(route) { viewModel.getScrollState(pageState.animationKey) }
    Scaffold(
        modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface),
        containerColor = MiuixTheme.colorScheme.surface,
        topBar = {
            TopBar(
                layout = layout,
                isContentScrolled = listState.canScrollBackward,
                title = title,
                backdrop = pageBackdrop,
                isSearchActive = isSearchActive,
                onBack = navigateBack,
                onSearchRequested = if (detail == null && contactPicker == null && !isAppearanceActive && !isAboutActive) onSearchRequested else null,
                onSearchClosed = onSearchClosed,
                onSearchQueryChange = { listState.requestScrollToItem(0) },
                isErrorOverviewActive = isErrorOverviewActive,
                isExportingBugReport = isExportingBugReport,
                onExportBugReportClick = onExportBugReportClick,
                scrollBehavior = scrollBehavior,
                compact = isAboutActive || contactPicker != null,
                isRefreshing = contactPickerState?.loading == true && contactPickerState.snapshot != null,
                onRefreshClick = if (contactPickerState != null) {
                    { if (!contactPickerState.loading) contactPickerState.reloadToken++ }
                } else null,
            )
        },
    ) { innerPadding ->
        Box(
            Modifier.fillMaxSize().recordBackdrop(pageBackdrop)
                .then(aboutGradient?.background ?: Modifier).padding(layout.panePadding)
        ) {
            AdaptiveContent { sidePadding ->
                if (pageState.contactPicker != null && contactPickerState != null) {
                    val groupListState = remember(route) { viewModel.getScrollState("${pageState.animationKey}:groups") }
                    val friendListState = remember(route) { viewModel.getScrollState("${pageState.animationKey}:friends") }
                    ContactPickerScreen(
                        area = pageState.contactPicker,
                        state = contactPickerState,
                        groupListState = groupListState,
                        friendListState = friendListState,
                        sidePadding = sidePadding,
                        topPadding = innerPadding.calculateTopPadding(),
                        bottomPadding = maxOf(navigation.calculateBottomPadding(), innerPadding.calculateBottomPadding()),
                        selectedTab = contactPickerTab,
                        onSelectTab = { contactPickerTab = it },
                        onValueChange = { viewModel.setTextValue(pageState.contactPicker.key, it) },
                    )
                    return@AdaptiveContent
                }
                val fixedHeader = pageState.isAboutActive || pageState.isSearchActive
                val viewport = if (fixedHeader) Modifier
                    .padding(top = innerPadding.calculateTopPadding()).clipToBounds() else Modifier
                val maxCategoryTotal = pageState.categories.maxOfOrNull { it.totalFeatureCount }
                val categoryCountWidth = if (maxCategoryTotal == null) 0.dp
                    else rememberCategoryCountWidth(maxCategoryTotal)
                LazyColumn(
                    modifier = Modifier.fillMaxSize().then(viewport).horizontalSafePadding()
                        .pageScroll(scrollBehavior).consumeWindowInsets(innerPadding),
                    state = listState,
                    overscrollEffect = null,
                    contentPadding = innerPadding.listPadding(sidePadding, 8.dp, fixedHeader, navigation),
                ) {
                    when {
                        pageState.detail != null -> featureDetail(pageState.detail, viewModel, onFeatureClick, onSelectPngIcon) { colorKey = it }
                        pageState.isAboutActive -> aboutPage(
                            hostVersion = hostVersion,
                            frameworkName = if (HookEngineManager.isInitialized) HookEngineManager.engine.frameworkName else "未激活",
                            titleModifier = aboutGradient?.title ?: Modifier,
                            onSourceClick = onSourceClick,
                            onChooseDestination = { aboutLinkAction = it },
                            onGroupClick = onTelegramGroupClick,
                            onShowGroupCode = { showGroupCode = true },
                        )
                        pageState.isAppearanceActive -> generalSettings(
                            themeMode, monetEnabled, onThemeModeChange, onMonetEnabledChange,
                            onBlurChange, onSmoothCornersChange, onBackupRestoreClick,
                        )
                        else -> featureDirectory(
                            page = pageState,
                            categoryCountWidth = categoryCountWidth,
                            viewModel = viewModel,
                            onFeatureClick = onFeatureClick,
                        )
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.settingsGroupTitle(title: String) {
    item(key = "group:$title", contentType = "heading") {
        SmallTitle(
            text = title,
            modifier = Modifier.padding(top = 12.dp),
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

private fun LazyListScope.featureDetail(
    item: FeatureItemUiState,
    viewModel: SettingViewModel,
    onFeatureClick: (String) -> Unit,
    onSelectPngIcon: (String) -> Unit,
    onSelectColor: (String) -> Unit,
) {
    val feature = item.feature
    item(key = "feature_enable:${feature.key}") {
        PreferenceSegment(first = true, last = true) {
            if (feature.uiType == ActionUiType.ENTRY) {
                ArrowPreference(
                    title = feature.label,
                    summary = feature.desc.takeIf(String::isNotBlank),
                    insideMargin = SettingsRowPadding,
                    enabled = item.initReady,
                    onClick = { onFeatureClick(feature.key) },
                )
            } else {
                SwitchPreference(
                    title = "启用功能",
                    summary = if (item.initReady) feature.desc.takeIf(String::isNotBlank) else "当前宿主不支持此功能",
                    checked = item.enabled,
                    enabled = item.initReady,
                    onCheckedChange = { viewModel.setFeatureEnabled(feature.key, it) },
                    insideMargin = SettingsRowPadding,
                )
            }
        }
    }
    if (item.initReady) {
        val fieldCount = feature.fieldCount
        if (fieldCount > 0) settingsGroupTitle("选项")
        itemsIndexed(
            feature.optionGroups,
            key = { _, group -> "option:${group.key}" },
            contentType = { _, _ -> "option" },
        ) { index, group ->
            PreferenceSegment(first = index == 0, last = index == fieldCount - 1) {
                OptionGroup(group, viewModel.currentOptionValue(group)) {
                    viewModel.setOptionValue(group.key, it)
                }
            }
        }
        itemsIndexed(
            feature.sliders,
            key = { _, slider -> "slider:${slider.key}" },
            contentType = { _, _ -> "slider" },
        ) { index, slider ->
            val position = feature.optionGroups.size + index
            PreferenceSegment(first = position == 0, last = position == fieldCount - 1) {
                FeatureSlider(slider, viewModel.currentSliderValue(slider)) { viewModel.setSliderValue(slider.key, it) }
            }
        }
        itemsIndexed(
            feature.textAreas,
            key = { _, field -> "text:${field.key}" },
            contentType = { _, field ->
                when {
                    field.isPngIcon -> "png"
                    field.isColor -> "color"
                    field.isContactPicker -> "contacts"
                    else -> "text"
                }
            },
        ) { index, field ->
            val position = feature.optionGroups.size + feature.sliders.size + index
            val area = viewModel.textAreaState(field)
            PreferenceSegment(first = position == 0, last = position == fieldCount - 1) {
                when {
                    area.isPngIcon -> {
                        PngIconPreference(
                            area = area,
                            importing = viewModel.isImportingPngIcon,
                            onSelect = { onSelectPngIcon(area.key) },
                            onReset = { viewModel.setTextValue(area.key, "") },
                        )
                    }
                    area.isColor -> ColorPreference(area = area) { onSelectColor(area.key) }
                    area.isContactPicker -> ContactPickerPreference(area = area) { viewModel.openContactPicker(area.key) }
                    else -> {
                        Box(Modifier.padding(16.dp)) {
                            FeatureTextArea(area, repositionKey = Unit) { viewModel.setTextValue(area.key, it) }
                        }
                    }
                }
            }
        }
    }
    item.error?.let { error ->
        settingsGroupTitle("诊断")
        item(key = "error:${feature.key}") {
            FeatureErrorPanel(error) { viewModel.clearActionError(feature.key) }
        }
    }
}

private fun LazyListScope.featureDirectory(
    page: SettingsPageContentState,
    categoryCountWidth: Dp,
    viewModel: SettingViewModel,
    onFeatureClick: (String) -> Unit,
) {
    val isRoot = page.isAtRoot && !page.isSearchActive && !page.isErrorOverviewActive
    if (isRoot) {
        item(key = "feature_summary") {
            FeatureSummaryCard(
                enabledCount = viewModel.enabledCount,
                disabledCount = viewModel.disabledCount,
                errorCount = viewModel.errorCount,
                onErrorClick = viewModel::openErrorOverview,
            )
        }
    }
    if (page.isErrorOverviewActive) {
        item(key = "error_overview_intro") { ErrorOverviewHeader(viewModel.errorCount) }
        settingsGroupTitle("异常功能")
    }
    if (page.isSearchActive) {
        if (page.searchQuery.isBlank()) {
            item(key = "search_history") {
                if (viewModel.searchHistory.isEmpty()) SearchPromptCard()
                else SearchHistoryLayout(
                    history = viewModel.searchHistory,
                    onTagClick = viewModel::updateSearchQuery,
                    onClearClick = viewModel::clearSearchHistory,
                )
            }
        } else if (page.features.isEmpty()) {
            item(key = "search_empty") {
                EmptyStateCard(
                    MiuixIcons.Symbol.Search,
                    "未找到相关功能",
                    "换一个关键词试试",
                    animateIcon = true,
                )
            }
        } else settingsGroupTitle("搜索结果 · ${page.features.size}")
    } else if (!page.isErrorOverviewActive && page.categories.isNotEmpty()) {
        settingsGroupTitle(if (isRoot) "功能" else "分类")
        itemsIndexed(
            page.categories,
            key = { _, category -> "category:${category.fullPath}" },
            contentType = { _, _ -> "category" },
        ) { index, category ->
            PreferenceSegment(first = index == 0, last = index == page.categories.lastIndex) {
                CategoryCard(
                    category = category,
                    countWidth = categoryCountWidth,
                    modifier = Modifier.navTransitionSource(SettingsRoute(key = category.fullPath)),
                ) { viewModel.navigateTo(category.fullPath) }
            }
        }
    }
    if (page.features.isNotEmpty()) {
        val sections = if (page.isSearchActive || page.isErrorOverviewActive) {
            listOf(null to page.features)
        } else {
            page.features.groupBy { it.section }
                .entries.sortedBy { it.key?.ordinal ?: -1 }
                .map { [section, features] ->
                    if (section == null) {
                        "其他功能".takeIf { page.categories.isNotEmpty() } to features
                    } else {
                        section.title to features.sortedBy { it.sectionOrder }
                    }
                }
        }
        for ([title, features] in sections) {
            if (title != null) settingsGroupTitle(title)
            itemsIndexed(
                features,
                key = { _, feature -> feature.key },
                contentType = { _, _ -> "feature" },
            ) { index, feature ->
                PreferenceSegment(first = index == 0, last = index == features.lastIndex) {
                    FeatureCard(
                        item = viewModel.toFeatureItemUiState(feature),
                        searchQuery = if (page.isSearchActive) page.searchQuery.trim() else "",
                        onOpenDetails = { viewModel.openFeatureDetails(feature.key) },
                        onFeatureEnabledChange = { viewModel.setFeatureEnabled(feature.key, it) },
                        onFeatureClick = { onFeatureClick(feature.key) },
                    )
                }
            }
        }
    } else if (page.categories.isEmpty() && !page.isSearchActive && !page.isErrorOverviewActive) {
        item(key = "empty") { EmptyStateCard(MiuixIcons.Symbol.Folder, "暂无可用内容") }
    }
}

internal fun LazyListScope.generalSettings(
    themeMode: ModuleThemeMode,
    monetEnabled: Boolean,
    onThemeModeChange: (ModuleThemeMode) -> Unit,
    onMonetEnabledChange: (Boolean) -> Unit,
    onBlurChange: (Boolean) -> Unit,
    onSmoothCornersChange: (Boolean) -> Unit,
    onBackupRestoreClick: () -> Unit,
) {
    settingsGroupTitle("主题模式")
    item(key = "theme_mode") { ThemeModePreference(themeMode, onThemeModeChange) }
    settingsGroupTitle("外观")
    item(key = "appearance") {
        PreferenceSegment(first = true, last = true) {
            Column {
                SwitchPreference(
                    title = "动态颜色",
                    summary = "使用系统壁纸配色",
                    checked = monetEnabled,
                    onCheckedChange = onMonetEnabledChange,
                    insideMargin = SettingsRowPadding,
                )
                SwitchPreference(
                    title = "背景模糊",
                    checked = LocalBlurActive.current,
                    enabled = isRuntimeShaderSupported(),
                    onCheckedChange = onBlurChange,
                    insideMargin = SettingsRowPadding,
                )
                SwitchPreference(
                    title = "平滑圆角",
                    checked = isSquircleEnabled(),
                    enabled = isRuntimeShaderSupported(),
                    onCheckedChange = onSmoothCornersChange,
                    insideMargin = SettingsRowPadding,
                )
            }
        }
    }
    settingsGroupTitle("配置")
    item(key = "backup_entry") {
        PreferenceSegment(first = true, last = true) {
            ArrowPreference(title = "备份还原", insideMargin = SettingsRowPadding, onClick = onBackupRestoreClick)
        }
    }
}
