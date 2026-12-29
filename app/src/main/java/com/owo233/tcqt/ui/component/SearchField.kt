package com.owo233.tcqt.ui.component

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTextFieldDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

@Composable
internal fun SearchField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    description: String = label,
    onQueryChange: (() -> Unit)? = null,
) {
    // Restoring an existing field after navigation must not scroll its results to the top.
    if (onQueryChange != null) {
        val changed by rememberUpdatedState(onQueryChange)
        LaunchedEffect(state) {
            snapshotFlow { state.text.toString() }.drop(1).collect { changed() }
        }
    }
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MiuixTheme.colorScheme
    GlassTextField(
        state = state,
        modifier = modifier.heightIn(min = 48.dp)
            .semantics { contentDescription = description },
        insideMargin = DpSize(16.dp, 10.dp),
        colors = GlassTextFieldDefaults.textFieldColors(
            backgroundColor = colors.surfaceContainerHigh,
            labelColor = colors.onSurfaceVariantSummary,
            borderColor = Color.Transparent,
        ),
        textStyle = MiuixTheme.textStyles.main.copy(
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
        ),
        cursorBrush = SolidColor(colors.primary),
        lineLimits = TextFieldLineLimits.SingleLine,
        label = label,
        useLabelAsPlaceholder = true,
        cornerRadius = 24.dp,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { keyboard?.hide() },
        leadingIcon = {
            Icon(
                MiuixIcons.Symbol.Search,
                contentDescription = null,
                modifier = Modifier.padding(start = 16.dp, end = 8.dp).size(20.dp),
                tint = colors.onSurfaceVariantSummary,
            )
        },
        trailingIcon = if (state.text.isNotEmpty()) {
            {
                IconButton(onClick = { state.clearText() }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        MiuixIcons.Symbol.Clear,
                        contentDescription = "清除搜索",
                        modifier = Modifier.size(22.dp),
                        tint = colors.onSurfaceVariantSummary,
                    )
                }
            }
        } else null,
    )
}
