package com.owo233.tcqt.ui.settings

import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsNavigationTest {
    @Test fun railRequiresUsableSpaceAndALandscapeOrExpandedWindow() {
        assertFalse(useSettingsRail(412.dp, 915.dp, 412.dp))
        assertFalse(useSettingsRail(640.dp, 400.dp, 599.dp))
        assertFalse(useSettingsRail(600.dp, 720.dp, 600.dp))
        assertTrue(useSettingsRail(600.dp, 719.dp, 600.dp))
        assertTrue(useSettingsRail(840.dp, 1200.dp, 840.dp))
    }

    @Test fun thePagerUsesOneRootAndThreeDistinctPages() {
        val stack = navBackStackOf(SettingsRoute())
        assertTrue(stack.showsSettingsTabs)
        assertEquals(
            listOf(SettingsRoute(), SettingsRoute(SettingsPage.Appearance), SettingsRoute(SettingsPage.About)),
            SettingsTab.entries.map { it.route },
        )
    }

    @Test fun tabsAreHiddenUntilTheLastDetailIsPopped() {
        val stack = navBackStackOf(SettingsRoute())
        for (route in listOf(
            SettingsRoute(key = "chat"),
            SettingsRoute(SettingsPage.Feature, "test"),
            SettingsRoute(SettingsPage.ContactPicker, "friends"),
        )) {
            stack.add(route)
            assertFalse(stack.showsSettingsTabs)
        }
        while (stack.size > 1) {
            assertFalse(stack.showsSettingsTabs)
            stack.removeAt(stack.lastIndex)
        }
        assertTrue(stack.showsSettingsTabs)
    }
}
