package com.owo233.tcqt.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.ui.component.TCQTPanel
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

@Composable
internal fun SearchPromptCard() {
    EmptyStateCard(
        icon = MiuixIcons.Symbol.Search,
        title = "搜索模块功能",
        summary = "输入功能名称或描述",
    )
}

// ───── Search History ─────
@Composable
internal fun SearchHistoryLayout(
    history: List<String>,
    onTagClick: (String) -> Unit,
    onClearClick: () -> Unit,
) {
    TCQTPanel(
        cornerRadius = 16.dp,
        color = MiuixTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "最近搜索",
                    style = MiuixTheme.textStyles.headline2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClearClick) {
                    Icon(
                        symbol = MiuixIcons.Symbol.Clear,
                        contentDescription = "清除搜索记录",
                        tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                history.forEach { tag ->
                    TCQTPanel(
                        cornerRadius = 12.dp,
                        color = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        onClick = { onTagClick(tag) },
                    ) {
                        Text(
                            text = tag,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

// ───── Search Bar ─────
@Composable
internal fun EmptyStateCard(
    icon: VariableSymbol,
    title: String,
    summary: String? = null,
    animateIcon: Boolean = false,
) {
    val motion = remember(icon) { Animatable(0f) }
    LaunchedEffect(icon, animateIcon) {
        motion.snapTo(0f)
        if (animateIcon) {
            // One brief scan on entering the empty state; typing within it does not restart it.
            // Compose's animation clock also respects the system animator duration scale.
            motion.animateTo(0f, keyframes {
                durationMillis = 560
                0f at 0 using FastOutSlowInEasing
                -1f at 160 using FastOutSlowInEasing
                1f at 360 using FastOutSlowInEasing
                0f at 560
            })
        }
    }
    val iconColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    TCQTPanel(
        cornerRadius = 16.dp,
        color = MiuixTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 36.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier.size(58.dp),
                contentAlignment = Alignment.Center,
            ) {
                Symbol(
                    symbol = icon,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp).graphicsLayer {
                        translationX = motion.value * 6.dp.toPx()
                        rotationZ = motion.value * 6f
                    },
                    weight = { icon.defaultWeight + abs(motion.value) * 100f },
                    tint = { iconColor },
                )
            }
            Text(
                text = title,
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            summary?.let {
                Text(
                    text = it,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                )
            }
        }
    }
}
