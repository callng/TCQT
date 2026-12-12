package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.ui.component.horizontalSafePadding
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Share
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

@Composable
internal fun TopBar(
    title: String,
    showBack: Boolean,
    isSearchActive: Boolean,
    searchQuery: String,
    onBack: () -> Unit,
    onSearchRequested: (() -> Unit)?,
    onSearchClosed: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    isErrorOverviewActive: Boolean,
    isExportingBugReport: Boolean,
    onExportBugReportClick: () -> Unit,
    scrollBehavior: ScrollBehavior?,
    compact: Boolean = false,
    backdrop: Backdrop? = null,
    isRefreshing: Boolean = false,
    onRefreshClick: (() -> Unit)? = null,
) {
    if (isSearchActive) {
        Box(
            Modifier.statusBarsPadding().horizontalSafePadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            SearchBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                onBackClick = onSearchClosed,
            )
        }
        return
    }
    GlassTopAppBar(
        title = title,
        backdrop = backdrop,
        expandable = !compact,
        progressiveBlur = true,
        buttonSize = 48.dp,
        scrollBehavior = scrollBehavior,
        navigationIcon = {
            if (showBack) {
                GlassIconButton(onClick = onBack) {
                    Icon(MiuixIcons.Symbol.Back, contentDescription = "返回")
                }
            }
        },
        actions = {
            if (isErrorOverviewActive && isExportingBugReport) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(size = 22.dp, strokeWidth = 2.dp)
                }
            } else if (isErrorOverviewActive) {
                GlassIconButton(onClick = onExportBugReportClick) {
                    Icon(MiuixIcons.Symbol.Share, contentDescription = "导出并分享异常报告")
                }
            } else if (isRefreshing) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(size = 22.dp, strokeWidth = 2.dp)
                }
            } else if (onRefreshClick != null) {
                GlassIconButton(onClick = onRefreshClick) {
                    Icon(MiuixIcons.Symbol.Refresh, contentDescription = "刷新列表")
                }
            } else if (onSearchRequested != null) {
                GlassIconButton(onClick = onSearchRequested) {
                    Icon(MiuixIcons.Symbol.Search, contentDescription = "搜索")
                }
            }
        },
    )
}
