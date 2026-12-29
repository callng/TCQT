package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.config.formatHexColor
import com.owo233.tcqt.core.config.parseHexColor
import com.owo233.tcqt.ui.settings.model.TextAreaUiState
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val TextAreaUiState.displayColor: Color
    get() = parseHexColor(value)?.let(::Color) ?: Color.White

@Composable
internal fun ColorPreference(
    area: TextAreaUiState,
    onClick: () -> Unit,
) {
    val currentColor = area.displayColor

    ArrowPreference(
        title = area.label,
        summary = formatHexColor(currentColor.toArgb()),
        insideMargin = SettingsRowPadding,
        onClick = onClick,
        endActions = {
            Box(
                Modifier
                    .size(22.dp)
                    .background(currentColor, CircleShape)
                    .border(1.dp, MiuixTheme.colorScheme.outline, CircleShape),
            )
        },
    )
}
