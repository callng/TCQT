package com.owo233.tcqt.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.LocalContentColor

/** Variable symbols inherit the surrounding Miuix content color, including dark and disabled states. */
@Composable
fun SymbolIcon(
    symbol: VariableSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    weight: Float = symbol.defaultWeight,
) {
    Symbol(symbol, contentDescription, modifier, weight = weight, tint = tint)
}
