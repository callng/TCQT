package com.owo233.tcqt.ui.settings

import top.yukonga.miuix.kmp.nav.core.NavKey

internal enum class SettingsPage { Directory, Feature, ContactPicker, Search, Errors, Appearance, About }

internal data class SettingsRoute(
    val page: SettingsPage = SettingsPage.Directory,
    val key: String = "",
) : NavKey
