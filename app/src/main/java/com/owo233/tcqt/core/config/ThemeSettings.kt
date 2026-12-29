package com.owo233.tcqt.core.config

internal enum class ModuleThemeMode(val storedValue: String) {
    System("system"),
    Light("light"),
    Dark("dark");

    fun resolveDark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }

    companion object {
        fun fromStoredValue(value: String): ModuleThemeMode =
            entries.firstOrNull { it.storedValue == value } ?: System
    }
}

internal object ThemeSettings {
    const val KEY_THEME_MODE = "tcqt_ui.theme_mode"
    const val KEY_MONET_ENABLED = "tcqt_ui.monet_enabled"
    const val KEY_BLUR_ENABLED = "tcqt_ui.blur_enabled"
    const val KEY_SMOOTH_CORNERS = "tcqt_ui.smooth_corners"

    val themeMode: ModuleThemeMode
        get() = ModuleThemeMode.fromStoredValue(TCQTSetting.getString(KEY_THEME_MODE))

    var monetEnabled: Boolean
        get() = TCQTSetting.getBoolean(KEY_MONET_ENABLED)
        set(value) = TCQTSetting.setBoolean(KEY_MONET_ENABLED, value)

    var blurEnabled: Boolean
        get() = TCQTSetting.getBoolean(KEY_BLUR_ENABLED)
        set(value) = TCQTSetting.setBoolean(KEY_BLUR_ENABLED, value)

    var smoothCorners: Boolean
        get() = TCQTSetting.getBoolean(KEY_SMOOTH_CORNERS)
        set(value) = TCQTSetting.setBoolean(KEY_SMOOTH_CORNERS, value)

    fun setThemeMode(mode: ModuleThemeMode) {
        TCQTSetting.setString(KEY_THEME_MODE, mode.storedValue)
    }

    fun registerSettings(map: HashMap<String, TCQTSetting.Setting<out Any>>) {
        map[KEY_THEME_MODE] = TCQTSetting.Setting(
            key = KEY_THEME_MODE,
            type = TCQTSetting.SettingType.STRING,
            default = ModuleThemeMode.System.storedValue,
        )
        map[KEY_MONET_ENABLED] = TCQTSetting.Setting(
            key = KEY_MONET_ENABLED,
            type = TCQTSetting.SettingType.BOOLEAN,
            default = false,
        )
        for (key in listOf(KEY_BLUR_ENABLED, KEY_SMOOTH_CORNERS)) {
            map[key] = TCQTSetting.Setting(key = key, type = TCQTSetting.SettingType.BOOLEAN, default = true)
        }
    }
}
