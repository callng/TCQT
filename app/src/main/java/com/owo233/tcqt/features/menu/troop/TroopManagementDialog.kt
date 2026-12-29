package com.owo233.tcqt.features.menu.troop

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.ui.component.CompatibleComposeDialog
import com.owo233.tcqt.ui.component.LocalUiBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet

internal class TroopManagementDialog(
    context: Context,
    private val content: @Composable (onDismiss: () -> Unit) -> Unit,
) : CompatibleComposeDialog(context) {

    @Composable
    override fun DialogContent() {
        GlassBottomSheet(
            show = isVisible,
            backdrop = LocalUiBackdrop.current,
            onDismissRequest = ::dismissWithAnimation,
            onDismissFinished = ::dismissImmediately,
            insideMargin = DpSize(0.dp, 0.dp),
        ) { sheetPadding ->
            Box(
                Modifier.padding(sheetPadding).windowInsetsPadding(
                    WindowInsets.systemBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Bottom)
                )
            ) {
                content(::dismissWithAnimation)
            }
        }
    }
}
