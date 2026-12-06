package com.owo233.tcqt.features.chat

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.owo233.tcqt.core.env.copyToClipboard
import com.owo233.tcqt.ui.component.CompatibleComposeDialog
import com.owo233.tcqt.ui.component.HostDialog
import com.owo233.tcqt.ui.component.TCQTPanel
import com.owo233.tcqt.ui.component.textMatchRanges
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.owo233.tcqt.ui.component.SymbolIcon as Icon
import top.yukonga.miuix.kmp.glass.GlassDialogButton as Button
import top.yukonga.miuix.kmp.glass.GlassTextField as OutlinedTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults as OutlinedTextFieldDefaults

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

    var searchQuery by remember { mutableStateOf(initialSearchQuery) }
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
            val match = matches[currentMatchIndex]
            val targetIndex = maxOf(0, match.lineIndex - 3)
            lazyListState.animateScrollToItem(targetIndex)
        }
    }

    Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(24.dp)) {
        // Title bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = title,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = "共 ${lines.size} 行",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceSecondary,
                )
            }
            Row {
                IconButton(
                    onClick = onCopy,
                ) {
                    Icon(
                        symbol = MiuixIcons.Symbol.Copy,
                        contentDescription = "复制全部",
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        symbol = MiuixIcons.Symbol.Close1,
                        contentDescription = "关闭",
                        tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Search Bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth(),
            label = "搜索属性或内容...",
            useLabelAsPlaceholder = true,
            leadingIcon = {
                Icon(
                    symbol = MiuixIcons.Symbol.Search,
                    contentDescription = "搜索",
                )
            },
            trailingIcon = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    if (searchQuery.isNotEmpty()) {
                        Text(
                            text =
                                if (matches.isNotEmpty()) {
                                    "${currentMatchIndex + 1}/${matches.size}"
                                } else {
                                    "无匹配"
                                },
                            fontSize = 12.sp,
                            color =
                                if (matches.isNotEmpty()) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.error
                                },
                            modifier = Modifier.padding(end = 8.dp),
                        )

                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    currentMatchIndex =
                                        (currentMatchIndex - 1 + matches.size) %
                                            matches.size
                                }
                            },
                            enabled = matches.isNotEmpty(),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                symbol = MiuixIcons.Symbol.ChevronForward,
                                contentDescription = "上一个",
                                modifier = Modifier.size(20.dp).rotate(-90f),
                            )
                        }

                        IconButton(
                            onClick = {
                                if (matches.isNotEmpty()) {
                                    currentMatchIndex =
                                        (currentMatchIndex + 1) % matches.size
                                }
                            },
                            enabled = matches.isNotEmpty(),
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                symbol = MiuixIcons.Symbol.ChevronForward,
                                contentDescription = "下一个",
                                modifier = Modifier.size(20.dp).rotate(90f),
                            )
                        }

                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                symbol = MiuixIcons.Symbol.Clear,
                                contentDescription = "清除搜索",
                            )
                        }
                    }
                }
            },
            singleLine = true,
            cornerRadius = 12.dp,
            colors =
                OutlinedTextFieldDefaults.textFieldColors(
                    backgroundColor =
                        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                    borderColor = MiuixTheme.colorScheme.primary,
                ),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // JSON Viewport
        TCQTPanel(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            cornerRadius = 12.dp,
            color = MiuixTheme.colorScheme.surfaceContainer,
        ) {
            SelectionContainer {
                LazyColumn(
                    state = lazyListState,
                    modifier =
                        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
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

        Spacer(modifier = Modifier.height(12.dp))

        // Bottom Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Button(
                onClick = onDismiss,
                cornerRadius = 10.dp,
            ) {
                Text("确定")
            }
        }
    }
}
