package com.owo233.tcqt.features.general

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettingSearchHistoryTest {

    @Test
    fun `add trims deduplicates moves to front and caps at max size`() {
        var encoded = ""
        val store = SettingSearchHistoryStore(
            read = { encoded },
            write = { encoded = it },
            onFailure = { throw it },
        )

        assertTrue(store.load().isEmpty())
        assertTrue(store.add("   ").isEmpty())

        repeat(40) { index -> store.add("关键字$index") }
        val afterLimit = store.load()
        assertEquals(SettingSearchHistoryStore.DEFAULT_MAX_SIZE, afterLimit.size)
        assertEquals("关键字39", afterLimit.first())
        assertEquals("关键字10", afterLimit.last())

        store.add(" 关键字20 ")
        val afterDedup = store.load()
        assertEquals(SettingSearchHistoryStore.DEFAULT_MAX_SIZE, afterDedup.size)
        assertEquals("关键字20", afterDedup.first())
        assertEquals(1, afterDedup.count { it == "关键字20" })
    }

    @Test
    fun `remove deletes single keyword and clear empties storage`() {
        var encoded = ""
        val store = SettingSearchHistoryStore(
            read = { encoded },
            write = { encoded = it },
            onFailure = { throw it },
        )

        store.add("通知")
        store.add("隐私")
        store.add("通用")

        assertEquals(listOf("通用", "通知"), store.remove("隐私"))
        assertEquals(listOf("通用", "通知"), store.load())

        store.clear()
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun `corrupt json falls back to empty list`() {
        var failures = 0
        val store = SettingSearchHistoryStore(
            read = { "not-valid-json" },
            write = {},
            onFailure = { failures++ },
        )

        assertTrue(store.load().isEmpty())
        assertEquals(1, failures)
    }
}
