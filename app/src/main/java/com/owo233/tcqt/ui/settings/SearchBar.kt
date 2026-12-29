package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.ui.component.SearchField
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

@Composable
internal fun SearchBar(
    session: SettingsSearchState.Session?,
    ready: Boolean,
    onQueryChange: () -> Unit,
    onBackClick: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(session, ready) {
        if (ready && session != null && session.initialFocusPending) {
            // Let the settled frame reach the window before the IME starts resizing it.
            withFrameNanos { }
            if (focusRequester.requestFocus()) session.initialFocusPending = false
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(onClick = onBackClick, size = 48.dp, surfaceAlpha = 0f, shadow = null) {
            Icon(MiuixIcons.Symbol.ChevronBackward, contentDescription = "返回", modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(8.dp))
        SearchField(
            state = session?.input ?: remember { TextFieldState() },
            onQueryChange = onQueryChange,
            label = "搜索功能",
            description = "搜索功能名称或描述",
            modifier = Modifier.weight(1f).focusProperties { canFocus = ready }.focusRequester(focusRequester),
        )
    }
}
