package com.owo233.tcqt.features.appearance.chatgroups

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ChatGroupSessionTest {
    private var stored = ""

    private fun write(expected: String, value: String) {
        check(stored == expected)
        stored = value
    }

    @Test
    fun restoreAndClearReloadTheSameAccountWithoutDiscardingHostRows() {
        val old = CustomChatGroup("custom:old", "工作")
        val restored = CustomChatGroup("custom:restored", "学习")
        val added = CustomChatGroup("custom:new", "朋友")
        var refreshes = 0
        val session = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { "a" }) { refreshes++ }
        session.syncAccount()
        session.save(listOf(old), "a")
        val editorRevision = session.groupsRevision
        session.source = listOf("host item")
        stored = ChatGroupConfig().withGroups("a", listOf(restored)).withSelection("a", restored.id).encode()
        assertFailsWith<IllegalStateException> { session.save(listOf(old, added), "a") }
        session.syncAccount(refreshList = true)
        assertEquals(listOf(restored), session.groups)
        assertEquals(restored.id, session.selected)
        assertFailsWith<IllegalStateException> { session.save(listOf(old, added), "a", editorRevision) }
        assertEquals(listOf(restored), ChatGroupConfig.decode(stored).accounts["a"])
        session.save(session.groups + added, "a")
        assertEquals(listOf(restored, added), ChatGroupConfig.decode(stored).accounts["a"])
        stored = ""
        session.syncAccount(refreshList = true)
        session.syncAccount(refreshList = true)
        assertTrue(session.groups.isEmpty())
        assertEquals("all", session.selected)
        assertEquals(listOf("host item"), session.source)
        assertEquals(4, refreshes)
    }

    @Test
    fun failedWriteLeavesGroupsOrderAndSelectionAvailableForRetry() {
        var failed = true
        var refreshes = 0
        val session = ChatGroupSession(ChatCategory.entries, { stored }, { expected, updated ->
            check(!failed) { "disk unavailable" }
            write(expected, updated)
        }, { "a" }) { refreshes++ }
        session.syncAccount()
        val group = CustomChatGroup("custom:one", "工作")
        val tabs = session.tabs.map { it.id }
        assertFailsWith<IllegalStateException> { session.save(listOf(group), "a") }
        assertFailsWith<IllegalStateException> { session.select("friend") }
        assertFailsWith<IllegalStateException> { session.saveOrder(tabs.reversed(), "a") }
        assertEquals(tabs, session.tabs.map { it.id })
        assertEquals("all", session.selected)
        assertTrue(session.groups.isEmpty())
        assertEquals(0, refreshes)
        failed = false
        session.save(listOf(group), "a")
        assertEquals(listOf(group), ChatGroupConfig.decode(stored).accounts["a"])
        assertEquals(1, refreshes)
    }

    @Test
    fun deletingSelectedGroupReturnsToAllAndRefreshesTheHost() {
        var refreshes = 0
        val session = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { "a" }) { refreshes++ }
        session.syncAccount()
        val group = CustomChatGroup("custom:one", "工作")
        session.save(listOf(group), "a")
        session.select(group.id)
        session.save(emptyList(), "a")
        assertEquals("all", session.selected)
        assertEquals(3, refreshes)
        assertEquals(emptyList(), ChatGroupConfig.decode(stored).accounts["a"])
        assertEquals("all", ChatGroupConfig.decode(stored).selections["a"])
        val reopened = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { "a" }) {}
        reopened.syncAccount()
        assertEquals("all", reopened.selected)
    }

    @Test
    fun accountSwitchClearsOldSourceAndRejectsAnOpenEditorFromThePreviousAccount() {
        var account = "a"
        val session = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { account }) {}
        session.syncAccount()
        session.save(listOf(CustomChatGroup("custom:a", "工作")), "a")
        session.source = listOf("old host item")
        session.chats = listOf(ChatSummary("2:20", "工作群", 2, true))
        session.select("custom:a")
        account = "b"
        assertFailsWith<IllegalStateException> { session.save(emptyList(), "a") }
        session.syncAccount()
        assertEquals("all", session.selected)
        assertTrue(session.groups.isEmpty())
        assertTrue(session.source.isEmpty())
        assertTrue(session.chats.isEmpty())
        session.save(listOf(CustomChatGroup("custom:b", "学习")), "b")
        assertEquals(setOf("a", "b"), ChatGroupConfig.decode(stored).accounts.keys)
    }

    @Test
    fun sortingMixedTabsPersistsWithoutChangingSelectionOrSubmittingConversations() {
        var refreshes = 0
        val session = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { "a" }) { refreshes++ }
        session.syncAccount()
        val custom = CustomChatGroup("custom:one", "工作")
        session.save(listOf(custom), "a")
        session.select("friend")
        val source = listOf("original conversation")
        session.source = source
        val order = listOf("other", custom.id, "group", "all", "friend", "unread", "channel", "temporary")
        session.saveOrder(order, "a")
        assertEquals(order, session.tabs.map { it.id })
        assertEquals("friend", session.selected)
        assertEquals(source, session.source)
        assertEquals(2, refreshes)
        val reopened = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { "a" }) {}
        reopened.syncAccount()
        assertEquals(order, reopened.tabs.map { it.id })
        assertEquals(listOf(custom), reopened.groups)
        assertEquals("friend", reopened.selected)
    }

    @Test
    fun hiddenCategoriesRetainTheirPositionAndAccountOrdersStaySeparate() {
        var account = "a"
        val categories = listOf(ChatCategory.ALL, ChatCategory.GROUP, ChatCategory.UNREAD)
        val session = ChatGroupSession(categories, { stored }, ::write, { account }) {}
        session.syncAccount()
        session.saveOrder(listOf("unread", "all", "group"), "a")
        val fullOrder = listOf("unread", "all", "friend", "group", "channel", "other", "temporary")
        assertEquals(fullOrder, ChatGroupConfig.decode(stored).orders["a"])
        val allVisible = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { "a" }) {}
        allVisible.syncAccount()
        assertEquals(fullOrder, allVisible.tabs.map { it.id })
        account = "b"
        assertFailsWith<IllegalStateException> { session.saveOrder(listOf("group", "all", "unread"), "a") }
        session.syncAccount()
        assertEquals(categories.map { it.id }, session.tabs.map { it.id })
        session.saveOrder(listOf("group", "unread", "all"), "b")
        assertEquals(fullOrder, ChatGroupConfig.decode(stored).orders["a"])
    }

    @Test
    fun reopeningRestoresEachBuiltinBeforeTheFirstMessageListIsFiltered() {
        val chats = listOf(
            ChatSummary("1:10", "好友", 1, false),
            ChatSummary("2:20", "群聊", 2, true),
        )
        for (category in ChatCategory.entries) {
            val session = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { "a" }) {}
            session.syncAccount()
            session.select(category.id)
            val reopened = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { "a" }) {}
            reopened.syncAccount()
            assertEquals(category.id, reopened.selected)
            if (category == ChatCategory.FRIEND) {
                assertEquals(listOf(chats.first()), projectChatItems(chats, reopened.selected,
                    reopened.groups, { it }, { null }))
            }
        }
    }

    @Test
    fun customSelectionSurvivesRenameAndAccountsRestoreTheirOwnSelection() {
        var account = "a"
        val session = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { account }) {}
        session.syncAccount()
        val custom = CustomChatGroup("custom:one", "工作")
        session.save(listOf(custom), "a")
        session.select(custom.id)
        session.save(listOf(custom.copy(name = "同事")), "a")
        account = "b"
        session.syncAccount()
        assertEquals("all", session.selected)
        session.select("unread")
        account = "a"
        session.syncAccount()
        assertEquals(custom.id, session.selected)
        assertEquals("同事", session.groups.single().name)
        val reopened = ChatGroupSession(ChatCategory.entries, { stored }, ::write, { account }) {}
        reopened.syncAccount()
        assertEquals(custom.id, reopened.selected)
        account = "b"
        reopened.syncAccount()
        assertEquals("unread", reopened.selected)
    }

    @Test
    fun oldConfigAndMissingOrHiddenSelectionsOpenAll() {
        val cases = listOf(
            """{"accounts":{},"orders":{}}""",
            ChatGroupConfig(selections = mapOf("a" to "custom:deleted")).encode(),
            ChatGroupConfig(selections = mapOf("a" to "friend")).encode(),
        )
        for (stored in cases) {
            val session = ChatGroupSession(listOf(ChatCategory.ALL, ChatCategory.GROUP),
                { stored }, { _, _ -> }, { "a" }) {}
            session.syncAccount()
            assertEquals("all", session.selected)
        }
    }
}
