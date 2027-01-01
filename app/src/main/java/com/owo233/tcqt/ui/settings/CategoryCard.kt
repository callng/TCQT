package com.owo233.tcqt.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.ui.component.TCQTPanel
import com.owo233.tcqt.ui.component.recordBackdrop
import com.owo233.tcqt.ui.component.rememberUiBackdrop
import com.owo233.tcqt.ui.settings.model.CategoryUiState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Cleanup
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.MagicWand
import top.yukonga.miuix.kmp.icon.symbol.Menu
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.MoreCircle
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.VoiceToolbox
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

private const val TabularFigures = "'tnum'"

@Composable
internal fun rememberCategoryCountWidth(maxTotal: Int): Dp {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = TabularFigures)
    val digitCount = maxTotal.toString().length
    return remember(density, measurer, style, digitCount) {
        // Custom system fonts can still use proportional digits.
        val width = ('0'..'9').maxOf { digit ->
            val number = digit.toString().repeat(digitCount)
            measurer.measure("$number/$number", style = style, maxLines = 1).size.width
        }
        with(density) { width.toDp() }
    }
}

@Composable
internal fun CategoryCard(
    category: CategoryUiState,
    countWidth: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    ArrowPreference(
        modifier = modifier,
        title = category.label,
        insideMargin = SettingsRowPadding,
        startAction = {
            val symbol = when (category.label) {
                "基础" -> MiuixIcons.Symbol.Settings
                "聊天" -> MiuixIcons.Symbol.Messages
                "菜单" -> MiuixIcons.Symbol.Menu
                "外观" -> MiuixIcons.Symbol.MagicWand
                "净化" -> MiuixIcons.Symbol.Cleanup
                "高级" -> MiuixIcons.Symbol.VoiceToolbox
                "通知" -> MiuixIcons.Symbol.Notifications
                "杂项" -> MiuixIcons.Symbol.MoreCircle
                "调试" -> MiuixIcons.Symbol.Report
                else -> MiuixIcons.Symbol.Folder
            }
            val active = category.enabledCount > 0
            val tint = if (active) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceSecondary
            Box(
                Modifier.size(40.dp).squircleBackground(tint.copy(alpha = 0.10f), 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    symbol, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp),
                    weight = if (active) SymbolWeights.Medium else SymbolWeights.Regular,
                )
            }
        },
        endActions = {
            val style = MiuixTheme.textStyles.body2
            val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)) {
                Text(
                    text = "已启用",
                    modifier = Modifier.alignByBaseline(),
                    style = style,
                    color = color,
                    maxLines = 1,
                )
                Text(
                    text = "${category.enabledCount}/${category.totalFeatureCount}",
                    modifier = Modifier.width(countWidth).alignByBaseline(),
                    style = style.copy(fontFeatureSettings = TabularFigures),
                    color = color,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                )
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
    val backdrop = rememberUiBackdrop()
    val shape = remember { GlassShape(24.dp) }
    val material = GlassMaterials.puredThinGlass(colors.surface.luminance() < 0.5f)
    Box(Modifier.fillMaxWidth()) {
        if (backdrop != null) {
            Box(
                Modifier.matchParentSize().squircleClip(24.dp).recordBackdrop(backdrop)
                    .background(colors.surfaceContainer)
                    .background(Brush.linearGradient(listOf(
                        colors.primary.copy(alpha = 0.18f),
                        colors.secondaryContainer,
                        colors.surfaceContainer,
                    ))),
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth().glassPanel(
                backdrop = backdrop,
                shape = shape,
                material = material,
                shadow = null,
                shading = false,
                fallback = Modifier.background(colors.surfaceContainer),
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
