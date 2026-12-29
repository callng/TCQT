package com.owo233.tcqt.features.chat

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.owo233.tcqt.core.env.copyToClipboard
import com.owo233.tcqt.ui.component.CompatibleComposeDialog
import com.owo233.tcqt.ui.component.HostDialog
import com.owo233.tcqt.ui.component.SearchField
import com.owo233.tcqt.ui.component.TCQTPanel
import com.owo233.tcqt.ui.component.textMatchRanges
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import com.owo233.tcqt.ui.component.SymbolIcon as Icon
import top.yukonga.miuix.kmp.glass.GlassDialogButton as Button

class MsgDetailDialog(
    context: Context,
    private val title: String,
    private val jsonString: String,
) : CompatibleComposeDialog(context) {

    @Composable
    override fun DialogContent() {
        HostDialog(
            show = isVisible,
            onDismissRequest = ::dismissWithAnimation,
            onDismissFinished = ::dismissImmediately,
        ) {
            MsgDetailContent(
                title = title,
                jsonString = jsonString,
                onCopy = { context.copyToClipboard(jsonString) },
                onDismiss = ::dismissWithAnimation,
            )
        }
    }
}

private data class SearchMatch(val lineIndex: Int, val range: IntRange)

/** Shared with the debug fixture so it renders the actual viewer in each Miuix theme. */
@Composable
internal fun MsgDetailContent(
    title: String,
    jsonString: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
    initialSearchQuery: String = "",
) {
    val syntaxColors = jsonSyntaxColors(MiuixTheme.colorScheme)
    val lines = remember(jsonString) { jsonString.split("\n") }

    val search = rememberTextFieldState(initialSearchQuery)
    val searchQuery = search.text.toString()
    val lineMatches = remember(searchQuery, lines) {
        lines.map { textMatchRanges(it, searchQuery) }
    }

    val matches =
        remember(lineMatches) {
            lineMatches.flatMapIndexed { lineIndex, ranges ->
                ranges.map { SearchMatch(lineIndex, it) }
            }
        }

    var currentMatchIndex by
        remember(matches) {
            mutableIntStateOf(if (matches.isNotEmpty()) 0 else -1)
        }

    val lazyListState = rememberLazyListState()

    LaunchedEffect(matches, currentMatchIndex) {
        if (currentMatchIndex in matches.indices) {
            lazyListState.animateScrollToItem(matches[currentMatchIndex].lineIndex)
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxHeight < 400.dp
        Column(
            modifier = Modifier.fillMaxWidth().fillMaxHeight(if (compact) 1f else 0.85f)
                .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = if (compact) 8.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp),
        ) {
            // Title bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MiuixTheme.textStyles.title4,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = if (compact) 1 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "共 ${lines.size} 行",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassIconButton(onClick = onCopy, size = 48.dp, surfaceAlpha = 0f, shadow = null) {
                        Icon(
                            symbol = MiuixIcons.Symbol.Copy,
                            contentDescription = "复制全部",
                            modifier = Modifier.size(28.dp),
                            tint = MiuixTheme.colorScheme.primary,
                        )
                    }
                    GlassIconButton(onClick = onDismiss, size = 48.dp, surfaceAlpha = 0f, shadow = null) {
                        Icon(
                            symbol = MiuixIcons.Symbol.Close1,
                            contentDescription = "关闭",
                            modifier = Modifier.size(28.dp),
                            tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                        )
                    }
                }
            }

            SearchField(
                state = search,
                label = "搜索属性或内容",
                modifier = Modifier.fillMaxWidth(),
            )

            // JSON Viewport
            TCQTPanel(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                cornerRadius = 12.dp,
                color = MiuixTheme.colorScheme.surfaceContainer,
            ) {
                SelectionContainer {
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.fillMaxSize().overScrollVertical(),
                        overscrollEffect = null,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = if (compact) 4.dp else 12.dp),
                    ) {
                        itemsIndexed(lines) { lineIndex, line ->
                            val currentRange = matches.getOrNull(currentMatchIndex)
                                ?.takeIf { it.lineIndex == lineIndex }?.range
                            val formattedText =
                                remember(
                                    line,
                                    lineMatches[lineIndex],
                                    currentRange,
                                    syntaxColors,
                                ) {
                                    formatJsonLine(
                                        line = line,
                                        searchRanges = lineMatches[lineIndex],
                                        currentSearchRange = currentRange,
                                        syntaxColors = syntaxColors,
                                    )
                                }
                            Text(
                                text = formattedText,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (!compact || searchQuery.isNotEmpty()) Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (searchQuery.isNotEmpty()) {
                    Text(
                        text = if (matches.isEmpty()) "无匹配" else "${currentMatchIndex + 1}/${matches.size}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (matches.isEmpty()) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { currentMatchIndex = (currentMatchIndex - 1 + matches.size) % matches.size },
                        enabled = matches.isNotEmpty(),
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(MiuixIcons.Symbol.ChevronForward, "上一个", Modifier.size(20.dp).rotate(-90f))
                    }
                    IconButton(
                        onClick = { currentMatchIndex = (currentMatchIndex + 1) % matches.size },
                        enabled = matches.isNotEmpty(),
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(MiuixIcons.Symbol.ChevronForward, "下一个", Modifier.size(20.dp).rotate(90f))
                    }
                }
                if (!compact) Button(
                    onClick = onDismiss,
                    role = GlassDialogButtonRole.Primary,
                    insideMargin = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1.4f),
                ) {
                    Text("确定")
                }
            }
        }
    }
}
