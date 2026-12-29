package com.owo233.tcqt.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.owo233.tcqt.ui.theme.LocalBlurActive
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalUiBackdrop = staticCompositionLocalOf<Backdrop?> { null }

@Composable
internal fun rememberUiBackdrop(backgroundColor: Color = Color.Unspecified): LayerBackdrop? =
    if (LocalBlurActive.current) rememberLayerBackdrop(backgroundColor = backgroundColor) else null

internal fun Modifier.recordBackdrop(source: LayerBackdrop?): Modifier =
    if (source != null) layerBackdrop(source) else this

/** Capture pages and bars below the root overlay host, never the dialog or its own scrim. */
@Composable
fun UiScene(content: @Composable () -> Unit) {
    val backdrop = rememberUiBackdrop(MiuixTheme.colorScheme.surface)
    CompositionLocalProvider(LocalUiBackdrop provides backdrop) {
        Scaffold(contentWindowInsets = WindowInsets(0)) {
            Box(Modifier.fillMaxSize().recordBackdrop(backdrop)) { content() }
        }
    }
}
