package com.owo233.tcqt.ui.settings

import android.os.Build
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.action.ActionUiType
import com.owo233.tcqt.core.config.ModuleThemeMode
import com.owo233.tcqt.core.config.StreakPlan
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.PlatformTools
import com.owo233.tcqt.core.env.TCQTBuild
import com.owo233.tcqt.core.hook.HookEngineManager
import com.owo233.tcqt.ui.component.AdaptiveContent
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.horizontalSafePadding
import com.owo233.tcqt.ui.settings.model.CategoryUiState
import com.owo233.tcqt.ui.settings.model.FeatureItemUiState
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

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
    val features: List<FeatureItemUiState>,
    val enabledCount: Int,
    val disabledCount: Int,
    val errorCount: Int,
) {
    val animationKey: String
        get() = when {
            contactPicker != null -> "contacts:${contactPicker.key}"
            detail != null -> "detail:${detail.key}"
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
) {
    NavDisplay(
        backStack = viewModel.navigationStack,
        onBack = onBack,
        transition = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            NavTransitions.Expansion
        } else {
            NavTransitions.MiuixDefault
        },
        effects = NavDisplayEffects(
            cornerClipMode = NavCornerClipMode.All,
            cornerClipRadius = rememberNavSystemCornerRadius(),
            backdropColor = MiuixTheme.colorScheme.surface,
        ),
    ) {
        entry<SettingsRoute> { route ->
            val transitionScope = LocalNavTransitionScope.current
            val isAppearanceActive = route.page == SettingsPage.Appearance
            val isAboutActive = route.page == SettingsPage.About
            val isSearchActive = route.page == SettingsPage.Search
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
                searchQuery = viewModel.searchQuery,
                categories = if (route.page == SettingsPage.Directory) viewModel.categoriesAt(route.key) else emptyList(),
                features = when (route.page) {
                    SettingsPage.Errors -> viewModel.errorFeatures.value
                    SettingsPage.Directory, SettingsPage.Search -> viewModel.featuresAt(route.key, isSearchActive)
                    else -> emptyList()
                },
                enabledCount = viewModel.enabledCount,
                disabledCount = viewModel.disabledCount,
                errorCount = viewModel.errorCount,
            )
            // The fixed search field has no collapsing app bar to measure the scroll range.
            // Attaching its unmeasured behavior would consume upward drags indefinitely.
            val scrollBehavior = if (isSearchActive || contactPicker != null) null else {
                MiuixScrollBehavior(viewModel.getTopBarState(pageState.animationKey))
            }
            val title = when {
                contactPicker != null -> contactPicker.label
                detail != null -> detail.feature.label
                isAppearanceActive -> "主题设置"
                isAboutActive -> "关于 ${TCQTBuild.APP_NAME}"
                isErrorOverviewActive -> "运行异常"
                else -> viewModel.categoryTitle(route.key)
            }
            val contactPickerState = if (contactPicker != null) rememberContactPickerState(snackbarHostState) else null
            val avatarLoader = if (contactPickerState != null) rememberAvatarLoader(contactPickerState) else null
            var contactPickerTab by rememberSaveable(route.key) { mutableStateOf(0) }
            var contactPickerQuery by rememberSaveable(route.key) { mutableStateOf("") }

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

            val aboutGradient = if (isAboutActive) rememberAboutGradient() else null
            val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
            Scaffold(
                // Cover the navigation scrim even behind the IME's transparent rounded corners.
                modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface).imePadding()
                    .pointerInput(transitionScope, viewModel) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            // Block taps while pages move, but leave drag deltas available to the list.
                            if (transitionScope.isRunning || viewModel.navigationStack.last() != route) {
                                down.consume()
                            }
                        }
                    },
                containerColor = MiuixTheme.colorScheme.surface,
                topBar = {
                    TopBar(
                        title = title,
                        backdrop = pageBackdrop,
                        showBack = true,
                        isSearchActive = isSearchActive,
                        searchQuery = viewModel.searchQuery,
                        onBack = onBack,
                        onSearchRequested = if (detail == null && contactPicker == null && !isAppearanceActive && !isAboutActive) onSearchRequested else null,
                        onSearchClosed = onSearchClosed,
                        onSearchQueryChange = viewModel::updateSearchQuery,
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
                snackbarHost = {
                    SnackbarHost(state = snackbarHostState, modifier = Modifier.padding(horizontal = 16.dp))
                },
                bottomBar = {
                    if (viewModel.hasPendingChanges) {
                        Box(Modifier.navigationBarsPadding()) {
                            SaveChangesBar(pendingCount = viewModel.pendingChangeCount, backdrop = pageBackdrop, onClick = onSaveClick)
                        }
                    }
                },
            ) { innerPadding ->
                val listState = remember(route) { viewModel.getScrollState(pageState.animationKey) }
                val listScrollModifier = if (scrollBehavior != null) {
                    Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
                } else Modifier
                Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop).then(aboutGradient?.background ?: Modifier)) {
                    AdaptiveContent { sidePadding ->
                        if (pageState.contactPicker != null && contactPickerState != null && avatarLoader != null) {
                            val groupListState = remember(route) { viewModel.getScrollState("${pageState.animationKey}:groups") }
                            val friendListState = remember(route) { viewModel.getScrollState("${pageState.animationKey}:friends") }
                            ContactPickerScreen(
                                area = pageState.contactPicker,
                                state = contactPickerState,
                                avatarLoader = avatarLoader,
                                groupListState = groupListState,
                                friendListState = friendListState,
                                sidePadding = sidePadding,
                                topPadding = innerPadding.calculateTopPadding(),
                                bottomPadding = innerPadding.calculateBottomPadding(),
                                selectedTab = contactPickerTab,
                                onSelectTab = { contactPickerTab = it },
                                query = contactPickerQuery,
                                onQueryChange = { contactPickerQuery = it },
                                onValueChange = { viewModel.setTextValue(pageState.contactPicker.key, it) },
                            )
                            return@AdaptiveContent
                        }
                        val aboutViewport = if (pageState.isAboutActive) Modifier
                            .padding(top = innerPadding.calculateTopPadding()).clipToBounds() else Modifier
                        val maxCategoryTotal = pageState.categories.maxOfOrNull { it.totalFeatureCount }
                        val categoryCountWidth = if (maxCategoryTotal == null) 0.dp
                            else rememberCategoryCountWidth(maxCategoryTotal)
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().then(aboutViewport).horizontalSafePadding()
                                .then(listScrollModifier).overScrollVertical(),
                            state = listState,
                            contentPadding = PaddingValues(
                                start = sidePadding,
                                end = sidePadding,
                                top = if (pageState.isAboutActive) 8.dp else innerPadding.calculateTopPadding() + 8.dp,
                                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                            ),
                        ) {
                            when {
                                pageState.detail != null -> featureDetail(pageState.detail, viewModel, onFeatureClick, onSelectPngIcon)
                                pageState.isAboutActive -> aboutPage(
                                    hostVersion = "${HookEnv.appName} ${HookEnv.versionName} (${HookEnv.versionCode}) ${PlatformTools.getHostChannel()}",
                                    frameworkName = if (HookEngineManager.isInitialized) HookEngineManager.engine.frameworkName else "未激活",
                                    titleModifier = aboutGradient?.title ?: Modifier,
                                    onSourceClick = onSourceClick,
                                    onChooseDestination = { aboutLinkAction = it },
                                    onGroupClick = onTelegramGroupClick,
                                )
                                pageState.isAppearanceActive -> {
                                    settingsGroupTitle("主题模式")
                                    item(key = "theme_mode") {
                                        ThemeModePreference(themeMode, onThemeModeChange)
                                    }
                                    settingsGroupTitle("颜色")
                                    item(key = "monet") {
                                        PreferenceSegment(first = true, last = true) {
                                            SwitchPreference(
                                                title = "动态颜色",
                                                summary = "使用系统壁纸配色",
                                                checked = monetEnabled,
                                                onCheckedChange = onMonetEnabledChange,
                                                insideMargin = SettingsRowPadding,
                                            )
                                        }
                                    }
                                }
                                else -> featureDirectory(
                                    page = pageState,
                                    categoryCountWidth = categoryCountWidth,
                                    viewModel = viewModel,
                                    onFeatureClick = onFeatureClick,
                                    onBackupRestoreClick = onBackupRestoreClick,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.settingsGroupTitle(title: String) {
    item(key = "group:$title") {
        SmallTitle(text = title, insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 10.dp))
    }
}

private fun LazyListScope.featureDetail(
    item: FeatureItemUiState,
    viewModel: SettingViewModel,
    onFeatureClick: (String) -> Unit,
    onSelectPngIcon: (String) -> Unit,
) {
    item(key = "feature_enable:${item.key}") {
        PreferenceSegment(first = true, last = true) {
            if (item.uiType == ActionUiType.ENTRY) {
                ArrowPreference(
                    title = item.feature.label,
                    summary = item.feature.desc.takeIf(String::isNotBlank),
                    insideMargin = SettingsRowPadding,
                    enabled = item.initReady,
                    onClick = { onFeatureClick(item.key) },
                )
            } else {
                SwitchPreference(
                    title = "启用功能",
                    summary = if (item.initReady) item.feature.desc.takeIf(String::isNotBlank) else "当前宿主不支持此功能",
                    checked = item.enabled,
                    enabled = item.initReady,
                    onCheckedChange = { viewModel.setFeatureEnabled(item.key, it) },
                    insideMargin = SettingsRowPadding,
                )
            }
        }
    }
    if (item.initReady) {
        if (item.key == StreakPlan.KEY) {
            item(key = "streak_controls") {
                StreakControls(item, viewModel)
            }
        }
        val fieldCount = item.optionGroups.size + item.sliders.size + item.textAreas.size
        if (fieldCount > 0) settingsGroupTitle("选项")
        itemsIndexed(item.optionGroups, key = { _, group -> "option:${group.key}" }) { index, group ->
            PreferenceSegment(first = index == 0, last = index == fieldCount - 1) {
                OptionGroup(group, item.optionValues[group.key] ?: group.fallbackValue) {
                    viewModel.setOptionValue(group.key, it)
                }
            }
        }
        itemsIndexed(item.sliders, key = { _, slider -> "slider:${slider.key}" }) { index, slider ->
            val position = item.optionGroups.size + index
            PreferenceSegment(first = position == 0, last = position == fieldCount - 1) {
                FeatureSlider(slider) { viewModel.setSliderValue(slider.key, it) }
            }
        }
        itemsIndexed(item.textAreas, key = { _, area -> "text:${area.key}" }) { index, area ->
            val position = item.optionGroups.size + item.sliders.size + index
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
                    area.isColor -> ColorPreference(area = area) { viewModel.setTextValue(area.key, it) }
                    area.isContactPicker -> ContactPickerPreference(area = area) { viewModel.openContactPicker(area.key) }
                    area.key == StreakPlan.TIME -> StreakTimePreference(area.value) {
                        viewModel.setTextValue(area.key, it)
                    }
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
        item(key = "error:${item.key}") {
            FeatureErrorPanel(error) { viewModel.clearActionError(item.key) }
        }
    }
}

private fun LazyListScope.featureDirectory(
    page: SettingsPageContentState,
    categoryCountWidth: Dp,
    viewModel: SettingViewModel,
    onFeatureClick: (String) -> Unit,
    onBackupRestoreClick: () -> Unit,
) {
    val isRoot = page.isAtRoot && !page.isSearchActive && !page.isErrorOverviewActive
    if (isRoot) {
        item(key = "feature_summary") {
            FeatureSummaryCard(
                enabledCount = page.enabledCount,
                disabledCount = page.disabledCount,
                errorCount = page.errorCount,
                onErrorClick = viewModel::openErrorOverview,
            )
        }
    }
    if (page.isErrorOverviewActive) {
        item(key = "error_overview_intro") { ErrorOverviewHeader(page.errorCount) }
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
        itemsIndexed(page.categories, key = { _, category -> "category:${category.fullPath}" }) { index, category ->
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
            page.features.groupBy { it.feature.section }
                .entries.sortedBy { it.key?.ordinal ?: -1 }
                .map { [section, features] ->
                    if (section == null) {
                        "其他功能".takeIf { page.categories.isNotEmpty() } to features
                    } else {
                        section.title to features.sortedBy { it.feature.sectionOrder }
                    }
                }
        }
        for ([title, features] in sections) {
            if (title != null) settingsGroupTitle(title)
            itemsIndexed(features, key = { _, feature -> feature.key }) { index, feature ->
                PreferenceSegment(first = index == 0, last = index == features.lastIndex) {
                    FeatureCard(
                        item = feature,
                        searchQuery = if (page.isSearchActive) page.searchQuery else "",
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
    if (isRoot) {
        settingsGroupTitle("通用")
        item(key = "appearance_entry") {
            PreferenceSegment(first = true, last = false) {
                ArrowPreference(title = "主题设置", modifier = Modifier.navTransitionSource(SettingsRoute(SettingsPage.Appearance)), insideMargin = SettingsRowPadding, onClick = viewModel::openAppearance)
            }
        }
        item(key = "backup_entry") {
            PreferenceSegment(first = false, last = false) {
                ArrowPreference(title = "备份还原", insideMargin = SettingsRowPadding, onClick = onBackupRestoreClick)
            }
        }
        item(key = "about_entry") {
            PreferenceSegment(first = false, last = true) {
                ArrowPreference(
                    title = "关于 ${TCQTBuild.APP_NAME}",
                    modifier = Modifier.navTransitionSource(SettingsRoute(SettingsPage.About)),
                    insideMargin = SettingsRowPadding,
                    onClick = viewModel::openAbout,
                )
            }
        }
    }
}
