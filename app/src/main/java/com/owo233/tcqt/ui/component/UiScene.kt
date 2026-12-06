package com.owo233.tcqt.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme

val LocalUiBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Capture pages and bars below the root overlay host, never the dialog or its own scrim. */
@Composable
fun UiScene(content: @Composable () -> Unit) {
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    CompositionLocalProvider(LocalUiBackdrop provides backdrop) {
        Scaffold {
            Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) { content() }
        }
    }
}
