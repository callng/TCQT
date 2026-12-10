package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.config.formatHexColor
import com.owo233.tcqt.core.config.parseHexColor
import com.owo233.tcqt.ui.component.ColorPickerDialog
import com.owo233.tcqt.ui.settings.model.TextAreaUiState
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

@Composable
internal fun ColorPreference(
    area: TextAreaUiState,
    onValueChange: (String) -> Unit,
) {
    var showPicker by remember { mutableStateOf(false) }
    val currentColor = parseHexColor(area.value)?.let(::Color) ?: Color.White
    val displayHex = formatHexColor(currentColor.toArgb())

    BasicComponent(
        insideMargin = SettingsRowPadding,
        onClick = { showPicker = true },
        endActions = {
            Box(
                Modifier
                    .padding(end = 10.dp)
                    .size(22.dp)
                    .background(currentColor, CircleShape)
                    .border(1.dp, MiuixTheme.colorScheme.outline, CircleShape),
            )
            Icon(
                MiuixIcons.Symbol.ChevronForward,
                contentDescription = null,
                modifier = Modifier.size(width = 10.dp, height = 16.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        },
    ) {
        Text(area.label, style = MiuixTheme.textStyles.headline1)
        Text(displayHex, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceSecondary)
    }

    if (showPicker) {
        ColorPickerDialog(
            title = area.label,
            initialColor = currentColor,
            onDismissRequest = { showPicker = false },
            onConfirm = { picked ->
                onValueChange(formatHexColor(picked.toArgb()))
                showPicker = false
            },
        )
    }
}
