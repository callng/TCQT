package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.config.ModuleThemeMode
import com.owo233.tcqt.ui.component.UiMetrics
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ThemeModePreference(mode: ModuleThemeMode, onModeChange: (ModuleThemeMode) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val backdrop = rememberLayerBackdrop()
    val height = with(LocalDensity.current) { MiuixTheme.textStyles.body1.fontSize.toDp() } + 28.dp
    Box(Modifier.fillMaxWidth()) {
        // Record only the color bed. The segmented control must never sample itself.
        Box(
            Modifier.matchParentSize().squircleClip(UiMetrics.CardRadius).layerBackdrop(backdrop)
                .background(colors.surfaceContainer)
                .background(Brush.linearGradient(listOf(
                    colors.secondaryContainer,
                    colors.surfaceContainer,
                    colors.primary.copy(alpha = 0.12f),
                ))),
        )
        GlassSegmentedTabRow(
            tabs = listOf("自动", "浅色", "深色"),
            selectedIndex = ModuleThemeMode.entries.indexOf(mode),
            onSelect = { onModeChange(ModuleThemeMode.entries[it]) },
            backdrop = backdrop,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            height = maxOf(52.dp, height),
        )
    }
}
