package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.ui.component.horizontalSafePadding
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Share
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

@Composable
internal fun TopBar(
    layout: SettingsLayout,
    title: String,
    isSearchActive: Boolean,
    onBack: (() -> Unit)?,
    onSearchRequested: (() -> Unit)?,
    onSearchClosed: () -> Unit,
    onSearchQueryChange: () -> Unit,
    isErrorOverviewActive: Boolean,
    isExportingBugReport: Boolean,
    onExportBugReportClick: () -> Unit,
    scrollBehavior: ScrollBehavior?,
    isContentScrolled: Boolean,
    compact: Boolean = false,
    backdrop: Backdrop? = null,
    isRefreshing: Boolean = false,
    onRefreshClick: (() -> Unit)? = null,
) {
    if (isSearchActive) {
        Box(
            Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
                    .union(WindowInsets(top = GlassNavigationRailDefaults.MinTopInset))
            ).horizontalSafePadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            SearchBar(
                session = layout.searchSession,
                ready = layout.searchReady,
                onQueryChange = onSearchQueryChange,
                onBackClick = onSearchClosed,
            )
        }
        return
    }
    val rail = layout.rail
    GlassTopAppBar(
        title = title,
        contentModifier = Modifier.padding(layout.panePadding),
        titleAlpha = layout.railProgress,
        centerObstructionStart = if (rail != null && !rail.expanded && rail.collapsedWidth > 0.dp) {
            rail.collapsedStart
        } else Dp.Unspecified,
        backdrop = backdrop,
        expandable = !compact && !layout.wide,
        isContentScrolled = isContentScrolled,
        progressiveBlur = backdrop != null,
        buttonSize = 48.dp,
        scrollBehavior = scrollBehavior,
        navigationIcon = {
            if (onBack != null) GlassIconButton(onClick = onBack) {
                Icon(MiuixIcons.Symbol.ChevronBackward, contentDescription = "返回", modifier = Modifier.size(28.dp))
            }
        },
        actions = {
            if (isErrorOverviewActive && isExportingBugReport) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(size = 22.dp, strokeWidth = 2.dp)
                }
            } else if (isErrorOverviewActive) {
                GlassIconButton(onClick = onExportBugReportClick) {
                    Icon(MiuixIcons.Symbol.Share, contentDescription = "导出并分享异常报告", modifier = Modifier.size(28.dp))
                }
            } else if (isRefreshing) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(size = 22.dp, strokeWidth = 2.dp)
                }
            } else if (onRefreshClick != null) {
                GlassIconButton(onClick = onRefreshClick) {
                    Icon(MiuixIcons.Symbol.Refresh, contentDescription = "刷新列表", modifier = Modifier.size(28.dp))
                }
            } else if (onSearchRequested != null) {
                GlassIconButton(onClick = onSearchRequested) {
                    Icon(MiuixIcons.Symbol.Search, contentDescription = "搜索", modifier = Modifier.size(28.dp))
                }
            }
        },
    )
}
