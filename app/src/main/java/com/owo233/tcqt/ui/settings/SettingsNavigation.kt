package com.owo233.tcqt.ui.settings

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.owo233.tcqt.ui.component.recordBackdrop
import com.owo233.tcqt.ui.component.rememberUiBackdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationRailState
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.InfoFill
import top.yukonga.miuix.kmp.icon.symbol.SettingsFill
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavRole
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.pagerGestureOverride
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import kotlin.math.abs

internal fun useSettingsRail(width: Dp, height: Dp, usableWidth: Dp): Boolean =
    usableWidth >= 600.dp && (width >= 840.dp || height < width * 1.2f)

// Keep the pager composed through directory → feature → directory. Entries still own their motion.
private object SettingsStackTransition : NavTransition by NavTransitions.MiuixDefault {
    override val opaqueDepth = 2f
}

@Stable
internal class SettingsTabs(val pager: PagerState, private val scope: CoroutineScope) {
    private var tapped by mutableStateOf<Int?>(null)
    private var animation: Job? = null

    // A tap selects immediately. A drag follows the actual page, including after an interrupted spring.
    val selected get() = tapped ?: pager.currentPage

    fun select(index: Int) {
        if (index == tapped || (index == selected && !pager.isScrollInProgress)) return
        animation?.cancel()
        tapped = index
        val job = scope.launch { pager.springAnimateToPage(index) }
        animation = job
        job.invokeOnCompletion {
            if (animation === job) tapped = null
        }
    }
}

@Composable
internal fun rememberSettingsTabs(pager: PagerState): SettingsTabs {
    val scope = rememberCoroutineScope()
    return remember(pager, scope) { SettingsTabs(pager, scope) }
}

// Read the animated width during layout so the navigation host stays mounted throughout the morph.
internal class SettingsLayout(
    val wide: Boolean,
    val rail: GlassNavigationRailState?,
    val searchReady: Boolean,
    val searchSession: SettingsSearchState.Session?,
    val railProgress: () -> Float = { rail?.progress ?: 1f },
) {
    val panePadding = object : PaddingValues {
        private fun start() = if (rail == null) 0.dp else
            (GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth) * railProgress()

        override fun calculateLeftPadding(layoutDirection: LayoutDirection) =
            if (layoutDirection == LayoutDirection.Ltr) start() else 0.dp
        override fun calculateRightPadding(layoutDirection: LayoutDirection) =
            if (layoutDirection == LayoutDirection.Rtl) start() else 0.dp
        override fun calculateTopPadding() = 0.dp
        override fun calculateBottomPadding() = 0.dp
    }
}

@Composable
internal fun SettingsNavigation(
    stack: NavBackStack,
    search: SettingsSearchState,
    tabState: SettingsTabs,
    onBack: () -> Unit,
    pendingCount: Int,
    onSave: () -> Unit,
    snackbarHostState: SnackbarHostState,
    content: @Composable (SettingsRoute, SettingsLayout, PaddingValues, (() -> Unit)?) -> Unit,
) {
    val showTabs = stack.showsSettingsTabs
    val pager = tabState.pager
    var preload by remember { mutableIntStateOf(0) }
    LaunchedEffect(showTabs, search.active, pager) {
        if (!showTabs || search.active) return@LaunchedEffect
        // Give each off-screen page a separate render pass before preparing the next one.
        while (preload < SettingsTab.entries.size) {
            repeat(3) { withFrameNanos { } }
            if (!pager.isScrollInProgress) preload++
        }
    }
    val backFromTab: () -> Unit = {
        if (pager.isScrollInProgress || tabState.selected != SettingsTab.Features.ordinal) {
            tabState.select(SettingsTab.Features.ordinal)
        } else onBack()
    }
    BackHandler(enabled = showTabs && !search.active, onBack = backFromTab)
    val activity = LocalActivity.current
    val multiWindow = remember(activity, LocalConfiguration.current) { activity?.isInMultiWindowMode == true }
    val items = remember {
        SettingsTab.entries.map {
            when (it) {
                SettingsTab.Features -> GlassNavigationItem(MiuixIcons.Symbol.GridView.toImageVector(), "功能")
                SettingsTab.General -> GlassNavigationItem(MiuixIcons.Symbol.SettingsFill.toImageVector(), "通用")
                SettingsTab.About -> GlassNavigationItem(MiuixIcons.Symbol.InfoFill.toImageVector(), "关于")
            }
        }
    }
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val usable = maxWidth - safe.calculateLeftPadding(layoutDirection) - safe.calculateRightPadding(layoutDirection)
        val wide = useSettingsRail(maxWidth, maxHeight, usable)
        val expand = wide && usable >= 840.dp
        val railState = rememberGlassNavigationRailState(initialExpanded = expand)
        var previousExpand by rememberSaveable { mutableStateOf(expand) }
        LaunchedEffect(expand) {
            if (previousExpand != expand) {
                railState.expanded = expand
                previousExpand = expand
            }
        }
        val render: @Composable (SettingsRoute, Boolean, SettingsSearchState.Session?) -> Unit = { route, active, session ->
            val tabs = route == SettingsTab.Features.route
            val transition = LocalNavTransitionScope.current
            val rail = railState.takeIf { wide && tabs }
            val settled by remember(transition) {
                derivedStateOf { !transition.isRunning && transition.role == NavRole.Top }
            }
            val ready = session != null && active && settled
            val layout = remember(wide, rail, ready, session) { SettingsLayout(wide, rail, ready, session) }
            val backdrop = if (tabs || pendingCount > 0) rememberUiBackdrop() else null
            val semantics = if (active) Modifier else Modifier
                .focusProperties { onEnter = { cancelFocusChange() } }
                .focusGroup()
                .clearAndSetSemantics {}
            // Each entry owns its bars. The keyboard must not resize the pager behind search.
            Scaffold(
                modifier = semantics.fillMaxSize().background(MiuixTheme.colorScheme.surface)
                    .then(if (route.page == SettingsPage.Directory) Modifier else Modifier.imePadding())
                    .pointerInput(transition, active) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (transition.isRunning || !active) down.consume()
                        }
                    },
                contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom),
                snackbarHost = {
                    if (active) SnackbarHost(
                        state = snackbarHostState,
                        modifier = Modifier.padding(layout.panePadding).padding(horizontal = 16.dp),
                    )
                },
                bottomBar = {
                    Column {
                        if (pendingCount > 0) {
                            val bottom = if (wide || !tabs) {
                                Modifier.windowInsetsPadding(
                                    WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom)
                                )
                            } else Modifier
                            Box(bottom.padding(layout.panePadding)) {
                                SaveChangesBar(pendingCount, backdrop, onSave)
                            }
                        }
                        if (!wide && tabs) {
                            GlassNavigationBar(
                                items = items,
                                selectedIndex = tabState.selected,
                                onSelect = tabState::select,
                                backdrop = backdrop,
                                capsuleMaxWidth = GlassNavigationBarDefaults.maxWidth(items.size),
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().recordBackdrop(backdrop)) {
                    if (tabs) {
                        val fling = PagerDefaults.flingBehavior(pager, snapAnimationSpec = PagerNavigationSpringSpec)
                        HorizontalPager(
                            state = pager,
                            modifier = Modifier.fillMaxSize().focusRestorer().pagerGestureOverride(
                                pagerState = pager,
                                flingBehavior = fling,
                                enabled = active,
                            ),
                            userScrollEnabled = false,
                            overscrollEffect = null,
                            pageNestedScrollConnection = PagerGestureNestedScrollConnection,
                            flingBehavior = fling,
                            beyondViewportPageCount = minOf(preload, SettingsTab.entries.lastIndex),
                        ) { index ->
                            val tab = SettingsTab.entries[index]
                            // Offscreen pages need only the settled rail width. A partly visible page follows it live.
                            val pageLayout = if (rail == null) layout else remember(layout, pager, index) {
                                val movingOffscreen by derivedStateOf {
                                    rail.progress != (if (rail.expanded) 1f else 0f) &&
                                        abs(index - pager.currentPage - pager.currentPageOffsetFraction) >= 1f
                                }
                                var lastProgress = rail.progress
                                SettingsLayout(wide, rail, false, null) {
                                    if (!movingOffscreen) lastProgress = rail.progress
                                    lastProgress
                                }
                            }
                            Box(Modifier.fillMaxSize().graphicsLayer()) {
                                content(tab.route, pageLayout, padding, null)
                            }
                        }
                    } else {
                        content(route, layout, padding, onBack)
                    }
                }
                if (rail != null) {
                    GlassNavigationRail(
                        items = items,
                        selectedIndex = tabState.selected,
                        onSelect = tabState::select,
                        backdrop = backdrop,
                        state = rail,
                        expandContentDescription = "展开侧栏",
                        collapseContentDescription = "收起侧栏",
                    )
                }
            }
        }

        val pageTransition = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            NavTransitions.Expansion
        } else {
            NavTransitions.MiuixDefault
        }
        NavDisplay(
            modifier = Modifier.fillMaxSize().clipToBounds(),
            backStack = stack,
            onBack = onBack,
            transition = SettingsStackTransition,
            effects = NavDisplayEffects(
                cornerClipMode = NavCornerClipMode.All,
                cornerClipRadius = if (multiWindow) 0.dp else rememberNavSystemCornerRadius(),
                backdropColor = MiuixTheme.colorScheme.surface,
            ),
        ) {
            entry<SettingsRoute>(transition = pageTransition) { route ->
                val top = stack.last() == route
                if (route.page != SettingsPage.Directory) {
                    render(route, top, null)
                    return@entry
                }
                val session = search.session?.takeIf { it.owner == route }
                val motion = updateTransition(session, label = "Search")
                val opacity = motion.animateFloat(
                    transitionSpec = { tween(220, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)) },
                    label = "Search opacity",
                ) { if (it != null) 1f else 0f }
                val visible = session != null || motion.currentState != null || motion.isRunning
                render(route, top && !visible, null)
                val keyboard = LocalSoftwareKeyboardController.current
                val closeSearch = {
                    keyboard?.hide()
                    search.exit()
                }
                NavigationBackHandler(
                    state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
                    isBackEnabled = visible && top,
                    onBackCompleted = closeSearch,
                )
                // Measure the root's search layer after the other tabs, without placing it.
                val prepared = route == SettingsTab.Features.route && preload == SettingsTab.entries.size
                if (visible || (prepared && top)) {
                    val ready = top && session != null && session == motion.currentState && !motion.isRunning
                    val input = if (ready) Modifier
                        .focusProperties { onExit = { cancelFocusChange() } }
                        .focusGroup()
                        .onPreviewKeyEvent {
                            if (it.key != Key.Escape) return@onPreviewKeyEvent false
                            if (it.type == KeyEventType.KeyUp) closeSearch()
                            true
                        }
                        .pointerInput(keyboard) {
                            // Children see the tap first. A result click, text selection or scroll cancels it.
                            awaitEachGesture {
                                awaitFirstDown()
                                if (waitForUpOrCancellation() != null) keyboard?.hide()
                            }
                        } else Modifier
                    Box(Modifier.fillMaxSize().then(input).layout { measurable, constraints ->
                        val page = measurable.measure(constraints)
                        layout(page.width, page.height) {
                            if (visible) page.placeWithLayer(0, 0) { alpha = opacity.value }
                        }
                    }) {
                        render(SettingsRoute(SettingsPage.Search), ready, session ?: motion.currentState)
                    }
                }
            }
        }
    }
}
