package com.owo233.tcqt.features.appearance.chatgroups

import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.lang.ref.WeakReference

/** One main-list instance. Only weak references point back to the host's adapter and views. */
internal class ChatGroupSession(
    val categories: List<ChatCategory>,
    private val readConfig: () -> String,
    private val writeConfig: (expected: String, updated: String) -> Unit,
    private val currentAccount: () -> String,
    private val unreadBadgeMode: () -> UnreadBadgeMode = { UnreadBadgeMode.ALL },
    private val refresh: () -> Unit,
) {
    var selected by mutableStateOf(ChatCategory.ALL.id)
        private set
    var groupsRevision = 0L
        private set
    var groups by mutableStateOf(emptyList<CustomChatGroup>())
        private set
    private var order by mutableStateOf(emptyList<String>())
    var chats by mutableStateOf(emptyList<ChatSummary>())
    val tabs: List<ChatGroupTab> get() = chatGroupTabs(categories, groups, order, chats, unreadBadgeMode())
    var source: List<Any> = emptyList()
    var header = WeakReference<View>(null)
    var originalHeader = WeakReference<View>(null)
    private var account by mutableStateOf("")
    private var stored = ""
    private var config = ChatGroupConfig()

    fun syncAccount(refreshList: Boolean = false) {
        val current = currentAccount()
        val latest = readConfig()
        val switched = current != account
        if (!switched && latest == stored) return
        config = ChatGroupConfig.decode(latest)
        stored = latest
        account = current
        val latestGroups = config.accounts[current].orEmpty()
        if (switched || latestGroups != groups) groupsRevision++
        groups = latestGroups
        order = config.orders[current].orEmpty()
        if (switched) {
            source = emptyList()
            chats = emptyList()
        }
        selected = config.selections[current]?.takeIf { id -> tabs.any { it.id == id } }
            ?: ChatCategory.ALL.id
        if (!switched && refreshList) refresh()
    }

    private fun commit(updated: ChatGroupConfig) {
        val encoded = updated.encode()
        writeConfig(stored, encoded)
        stored = encoded
        config = updated
    }

    fun select(id: String) {
        if (id == selected) return
        commit(config.withSelection(account, id))
        selected = id
        refresh()
    }

    fun save(updated: List<CustomChatGroup>, editingAccount: String, expectedRevision: Long = groupsRevision) {
        check(editingAccount == currentAccount() && editingAccount == account) {
            "QQ 账号已切换，请重新打开分组管理"
        }
        check(expectedRevision == groupsRevision) { "分组已更新，请重新打开分组管理" }
        val selection = selected.takeIf { id ->
            categories.any { it.id == id } || updated.any { it.id == id }
        } ?: ChatCategory.ALL.id
        commit(config.withGroups(account, updated).withSelection(account, selection))
        if (updated != groups) groupsRevision++
        groups = updated
        selected = selection
        refresh()
    }

    fun editingAccount(): String = account

    fun saveOrder(visibleOrder: List<String>, editingAccount: String) {
        check(editingAccount == currentAccount() && editingAccount == account) {
            "QQ 账号已切换，请重新排列分组"
        }
        // Hidden built-in categories keep their slots, so showing them again retains their position.
        val visible = visibleOrder.toSet()
        val reordered = visibleOrder.iterator()
        val updated = chatGroupTabs(ChatCategory.entries, groups, order).map {
            if (it.id in visible) reordered.next() else it.id
        }
        if (updated == order) return
        commit(config.withOrder(account, updated))
        order = updated
    }
}
