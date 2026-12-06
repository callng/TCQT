package com.owo233.tcqt.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.ui.component.TCQTPanel
import com.owo233.tcqt.ui.settings.model.CategoryUiState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.NewMessage
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

@Composable
internal fun CategoryCard(
    category: CategoryUiState,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val symbol = when (category.fullPath.substringBefore('/')) {
        "聊天" -> MiuixIcons.Symbol.Messages
        "消息操作" -> MiuixIcons.Symbol.NewMessage
        "外观" -> MiuixIcons.Symbol.Theme
        "通知" -> MiuixIcons.Symbol.Notifications
        "净化" -> MiuixIcons.Symbol.Filter
        "高级" -> MiuixIcons.Symbol.AppSettings
        "菜单与入口" -> MiuixIcons.Symbol.Folder
        "杂项" -> MiuixIcons.Symbol.More
        else -> MiuixIcons.Symbol.AppSettings
    }
    val weight by animateFloatAsState(
        if (category.enabledCount > 0) 550f else 350f,
        label = "category_symbol_weight",
    )
    ArrowPreference(
        modifier = modifier,
        title = category.label,
        summary = "已启用 ${category.enabledCount} · 共 ${category.totalFeatureCount} 项",
        insideMargin = SettingsRowPadding,
        startAction = {
            Box(
                Modifier.padding(end = 12.dp).size(40.dp)
                    .squircleSurface(MiuixTheme.colorScheme.primary.copy(alpha = 0.09f), 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(symbol, null, tint = MiuixTheme.colorScheme.primary, weight = weight)
            }
        },
        onClick = onClick,
    )
}

@Composable
internal fun FeatureSummaryCard(
    enabledCount: Int,
    disabledCount: Int,
    errorCount: Int,
    onErrorClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val backdrop = rememberLayerBackdrop()
    val shape = remember { GlassShape(24.dp) }
    val material = GlassMaterials.puredThinGlass(colors.surface.luminance() < 0.5f)
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier.matchParentSize().squircleClip(24.dp).layerBackdrop(backdrop)
                .background(colors.surfaceContainer)
                .background(Brush.linearGradient(listOf(
                    colors.primary.copy(alpha = 0.18f),
                    colors.secondaryContainer,
                    colors.surfaceContainer,
                ))),
        )
        Column(
            modifier = Modifier.fillMaxWidth().glassPanel(
                backdrop = backdrop,
                shape = shape,
                material = material,
                shadow = null,
                shading = false,
                fallback = Modifier.squircleSurface(colors.surfaceContainer, 24.dp),
            ).padding(horizontal = 18.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                HeaderFeatureStat(
                    label = "已启用",
                    count = enabledCount,
                    highlighted = true,
                    modifier = Modifier.weight(1f),
                )
                HeaderFeatureStat(
                    label = "未启用",
                    count = disabledCount,
                    modifier = Modifier.weight(1f),
                )
                HeaderFeatureStat(
                    label = "功能总数",
                    count = enabledCount + disabledCount,
                    modifier = Modifier.weight(1f),
                )
            }

            if (errorCount > 0) {
                ArrowPreference(
                    title = "$errorCount 个功能运行异常",
                    insideMargin = PaddingValues(0.dp),
                    onClick = onErrorClick,
                )
            }
        }
    }
}
@Composable
private fun HeaderFeatureStat(
    label: String,
    count: Int,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AnimatedContent(
            targetState = count,
            transitionSpec = { softFadeScaleIn(0.9f, 180).togetherWith(softFadeScaleOut(1.08f, 140)) },
            label = "feature_count",
        ) { value ->
            Text(
                text = value.toString(),
                style = MiuixTheme.textStyles.title2,
                fontWeight = FontWeight.Medium,
                color = if (highlighted) MiuixTheme.colorScheme.primary
                    else MiuixTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceSecondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun ErrorOverviewHeader(errorCount: Int) {
    TCQTPanel(
        cornerRadius = 16.dp,
        color = MiuixTheme.colorScheme.errorContainer.copy(alpha = 0.48f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TCQTPanel(
                cornerRadius = 14.dp,
                color = MiuixTheme.colorScheme.errorContainer,
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        symbol = MiuixIcons.Symbol.Report,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.error,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "$errorCount 个功能存在异常",
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.error,
                )
                Text(
                    text = "选择功能查看异常阶段与完整日志",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onErrorContainer.copy(alpha = 0.78f),
                )
            }
        }
    }
}
