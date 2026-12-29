package com.owo233.tcqt.ui.settings

import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavKey

internal enum class SettingsPage { Directory, Feature, ContactPicker, Search, Errors, Appearance, About }

internal data class SettingsRoute(
    val page: SettingsPage = SettingsPage.Directory,
    val key: String = "",
) : NavKey

internal enum class SettingsTab(val route: SettingsRoute) {
    Features(SettingsRoute()),
    General(SettingsRoute(SettingsPage.Appearance)),
    About(SettingsRoute(SettingsPage.About)),
}

internal val NavBackStack.showsSettingsTabs: Boolean
    get() = last() == SettingsTab.Features.route
