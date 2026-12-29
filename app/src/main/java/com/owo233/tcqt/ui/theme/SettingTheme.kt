package com.owo233.tcqt.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.owo233.tcqt.core.config.ModuleThemeMode
import com.owo233.tcqt.core.config.ThemeSettings
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

internal val LocalBlurActive = staticCompositionLocalOf { false }

@Composable
internal fun SettingTheme(
    themeMode: ModuleThemeMode = ThemeSettings.themeMode,
    monetEnabled: Boolean = ThemeSettings.monetEnabled,
    systemDarkTheme: Boolean = isSystemInDarkTheme(),
    blurEnabled: Boolean = ThemeSettings.blurEnabled,
    smoothCorners: Boolean = ThemeSettings.smoothCorners,
    content: @Composable () -> Unit,
) {
    val darkTheme = themeMode.resolveDark(systemDarkTheme)
    val mode = when {
        monetEnabled && darkTheme -> ColorSchemeMode.MonetDark
        monetEnabled -> ColorSchemeMode.MonetLight
        darkTheme -> ColorSchemeMode.Dark
        else -> ColorSchemeMode.Light
    }
    val controller = remember(mode) {
        ThemeController(
            colorSchemeMode = mode,
            isDark = darkTheme,
        )
    }
    CompositionLocalProvider(
        LocalBlurActive provides (blurEnabled && isRuntimeShaderSupported()),
        LocalSquircleEnabled provides smoothCorners,
    ) {
        MiuixTheme(controller = controller, content = content)
    }
}
