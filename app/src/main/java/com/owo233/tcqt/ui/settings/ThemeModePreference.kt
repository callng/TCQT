package com.owo233.tcqt.ui.settings

import androidx.compose.runtime.Composable
import com.owo233.tcqt.core.config.ModuleThemeMode
import com.owo233.tcqt.ui.component.InlineSegmentedTabs

@Composable
internal fun ThemeModePreference(mode: ModuleThemeMode, onModeChange: (ModuleThemeMode) -> Unit) {
    InlineSegmentedTabs(
        tabs = listOf("自动", "浅色", "深色"),
        selectedIndex = mode.ordinal,
        onSelect = { onModeChange(ModuleThemeMode.entries[it]) },
    )
}
