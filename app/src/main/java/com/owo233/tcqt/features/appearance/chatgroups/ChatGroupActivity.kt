package com.owo233.tcqt.features.appearance.chatgroups

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.ui.component.ActionButton
import com.owo233.tcqt.ui.component.AdaptiveContent
import com.owo233.tcqt.ui.component.CompatibleComposeActivity
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.SearchField
import com.owo233.tcqt.ui.component.TCQTAlertDialog
import com.owo233.tcqt.ui.component.horizontalSafePadding
import com.owo233.tcqt.ui.component.listPadding
import com.owo233.tcqt.ui.component.pageScroll
import com.owo233.tcqt.ui.component.recordBackdrop
import com.owo233.tcqt.ui.component.rememberUiBackdrop
import java.util.UUID
import java.util.WeakHashMap
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.owo233.tcqt.ui.component.SymbolIcon as Icon
import top.yukonga.miuix.kmp.glass.GlassTextField as TextField

/** A parasitic host Activity; the route registry does not retain the host list or its Activity. */
class ChatGroupActivity : CompatibleComposeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val route = intent.getStringExtra("session")
        val session = sessions.entries.firstOrNull { it.value == route }?.key
        if (session == null || session.editingAccount() != intent.getStringExtra("account")) {
            finish()
            return
        }
        val account = session.editingAccount()
        setHostContent {
            var revision by rememberSaveable { mutableLongStateOf(session.groupsRevision) }
            ChatGroupManager(groups = session.groups, chats = session.chats, tabs = session.tabs,
                initialGroupId = intent.getStringExtra("group"),
                onSave = {
                    session.save(it, account, revision)
                    revision = session.groupsRevision
                }, onClose = ::finish)
        }
    }

    internal companion object {
        private val sessions = WeakHashMap<ChatGroupSession, String>()

        fun open(context: Context, session: ChatGroupSession, groupId: String?) {
            val route = sessions.getOrPut(session) { UUID.randomUUID().toString() }
            context.startActivity(Intent().setClassName(context.packageName, ChatGroupActivity::class.java.name)
                .putExtra("session", route).putExtra("account", session.editingAccount())
                .putExtra("group", groupId))
        }
    }
}

@Composable
internal fun ChatGroupManager(
    groups: List<CustomChatGroup>,
    chats: List<ChatSummary>,
    onSave: (List<CustomChatGroup>) -> Unit,
    onClose: () -> Unit,
    tabs: List<ChatGroupTab> = chatGroupTabs(ChatCategory.entries, groups, emptyList()),
    initialGroupId: String? = null,
    initialPicker: Boolean = false,
) {
    val initial = groups.firstOrNull { it.id == initialGroupId }
    val direct = initial != null
    var editingId by rememberSaveable { mutableStateOf(initial?.id) }
    val name = rememberTextFieldState(initial?.name.orEmpty())
    var members by rememberSaveable { mutableStateOf(initial?.members.orEmpty()) }
    var picking by rememberSaveable { mutableStateOf(initialPicker && initial != null) }
    var pickedMembers by rememberSaveable { mutableStateOf(initial?.members.orEmpty()) }
    val query = rememberTextFieldState()
    var error by remember(name.text.toString()) { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val original = groups.firstOrNull { it.id == editingId }
    val back = {
        when {
            picking -> picking = false
            editingId != null && !direct -> { editingId = null; error = null }
            else -> onClose()
        }
    }
    BackHandler(onBack = back)
    val commit: (List<CustomChatGroup>) -> Unit = { updated ->
        try {
            onSave(updated)
            editingId = null
            error = null
            deleting = false
            if (direct) onClose()
        } catch (failure: Exception) {
            error = failure.message ?: "保存失败，请重试"
        }
    }
    if (deleting) {
        TCQTAlertDialog(title = "删除文件夹“${original?.name}”？", onDismissRequest = { deleting = false },
            confirmRole = GlassDialogButtonRole.Destructive,
            text = {
                Text("会话仍保留在“全部”中。")
                error?.let { Text(it, color = MiuixTheme.colorScheme.error) }
            },
            dismissButton = { ActionButton(onClick = { deleting = false }) { Text("取消") } },
            confirmButton = { ActionButton(onClick = { commit(groups.filterNot { it.id == editingId }) }) {
                Text("删除")
            } })
    }
    val title = when {
        picking -> "添加聊天"
        editingId == null -> "聊天文件夹"
        original == null -> "新建文件夹"
        else -> "编辑文件夹"
    }
    val backdrop = rememberUiBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val folders = rememberLazyListState()
    val editor = rememberLazyListState()
    val picker = rememberLazyListState()
    val list = when {
        picking -> picker
        editingId != null -> editor
        else -> folders
    }
    val scroll = MiuixScrollBehavior()
    Scaffold(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface).imePadding(), topBar = {
        GlassTopAppBar(
            title = title,
            expandable = false,
            backdrop = backdrop,
            progressiveBlur = backdrop != null,
            isContentScrolled = !picking && list.canScrollBackward,
            scrollBehavior = scroll,
            buttonSize = 48.dp,
            navigationIcon = {
                GlassIconButton(onClick = back) {
                    Icon(MiuixIcons.Symbol.ChevronBackward, contentDescription = "返回", modifier = Modifier.size(28.dp))
                }
            },
        )
    }, bottomBar = {
        if (editingId != null) AdaptiveContent { side ->
            GlassFloatingToolbar(
                modifier = Modifier.fillMaxWidth().horizontalSafePadding().navigationBarsPadding(),
                backdrop = backdrop,
                cornerRadius = 24.dp,
                outSidePadding = PaddingValues(horizontal = side, vertical = 12.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ActionButton(role = GlassDialogButtonRole.Primary, modifier = Modifier.weight(1f), onClick = {
                        if (picking) {
                            members = pickedMembers
                            picking = false
                        } else {
                            val trimmed = name.text.toString().trim()
                            error = when {
                                trimmed.isEmpty() -> "请输入文件夹名称"
                                trimmed.length > 20 -> "文件夹名称最多 20 个字符"
                                ChatCategory.entries.any { it.title == trimmed } ||
                                    groups.any { it.id != editingId && it.name == trimmed } -> "文件夹名称已存在"
                                else -> null
                            }
                            if (error == null) {
                                val group = CustomChatGroup(editingId!!, trimmed, members)
                                commit(if (original == null) groups + group else groups.map { if (it.id == group.id) group else it })
                            }
                        }
                    }) { Text(if (picking) "完成 (${pickedMembers.size})" else "保存") }
                }
            }
        }
    }) { insets ->
        AdaptiveContent { side ->
            val headingPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            Column(Modifier.fillMaxSize().recordBackdrop(backdrop).horizontalSafePadding().consumeWindowInsets(insets)) {
                val visible = if (picking) {
                    val candidates = remember(chats, members) {
                        val known = chats.mapTo(hashSetOf()) { it.key }
                        chats + members.filterKeys { it !in known }
                            .map { (key, title) -> ChatSummary(key, title, -1, false) }
                    }
                    val text = query.text.toString().trim()
                    remember(candidates, text) {
                        if (text.isEmpty()) candidates else candidates.filter {
                            it.title.contains(text, ignoreCase = true) || it.detail.contains(text, ignoreCase = true)
                        }
                    }
                } else emptyList()
                if (picking) {
                    SearchField(
                        state = query,
                        onQueryChange = { picker.requestScrollToItem(0) },
                        label = "搜索会话",
                        modifier = Modifier.fillMaxWidth().padding(horizontal = side)
                            .padding(top = insets.calculateTopPadding() + 8.dp, bottom = 12.dp),
                    )
                }
                LazyColumn(
                    state = list,
                    modifier = Modifier.fillMaxSize().pageScroll(if (picking) null else scroll),
                    overscrollEffect = null,
                    contentPadding = insets.listPadding(side, if (picking) 0.dp else 12.dp, fixedHeader = picking),
                ) {
                    when {
                        picking -> {
                            if (visible.isEmpty()) item { Text("没有匹配的会话", Modifier.padding(16.dp),
                                color = MiuixTheme.colorScheme.onSurfaceSecondary) }
                            itemsIndexed(
                                visible,
                                key = { _, chat -> "chat:${chat.key}" },
                                contentType = { _, _ -> "chat" },
                            ) { index, chat ->
                                PreferenceSegment(first = index == 0, last = index == visible.lastIndex) {
                                    CheckboxPreference(title = chat.title, summary = chat.detail.takeIf { it.isNotEmpty() },
                                        checked = chat.key in pickedMembers, onCheckedChange = { checked ->
                                            pickedMembers = HashMap(pickedMembers).apply {
                                                if (checked) put(chat.key, chat.title) else remove(chat.key)
                                            }
                                        })
                                }
                            }
                        }
                        editingId != null -> {
                            item(key = "name") {
                                SmallTitle("文件夹名称", insideMargin = headingPadding)
                                TextField(
                                    state = name,
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                error?.let { Text(it, Modifier.padding(12.dp), color = MiuixTheme.colorScheme.error) }
                            }
                            item(key = "add") {
                                SmallTitle("包含的聊天", insideMargin = headingPadding)
                                PreferenceSegment(first = true, last = members.isEmpty()) {
                                    ArrowPreference(title = "添加聊天", onClick = {
                                        pickedMembers = members; query.clearText(); picker.requestScrollToItem(0); picking = true
                                    })
                                }
                            }
                            itemsIndexed(
                                members.entries.toList(),
                                key = { _, member -> member.key },
                                contentType = { _, _ -> "member" },
                            ) { index, member ->
                                PreferenceSegment(first = false, last = index == members.size - 1) {
                                    BasicComponent(title = member.value, endActions = {
                                        IconButton(onClick = { members = HashMap(members).apply { remove(member.key) } }) {
                                            Icon(MiuixIcons.Symbol.Delete, contentDescription = "移除聊天",
                                                tint = MiuixTheme.colorScheme.onSurfaceSecondary)
                                        }
                                    })
                                }
                            }
                            if (original != null) item(key = "delete") {
                                PreferenceSegment(first = true, last = true, modifier = Modifier.padding(top = 24.dp)) {
                                    BasicComponent(title = "删除文件夹", titleColor = BasicComponentDefaults.titleColor(MiuixTheme.colorScheme.error),
                                        onClick = { deleting = true })
                                }
                            }
                        }
                        else -> {
                            itemsIndexed(tabs, key = { _, tab -> tab.id }) { index, tab ->
                                val group = groups.firstOrNull { it.id == tab.id }
                                PreferenceSegment(first = index == 0, last = false) {
                                    if (group == null) BasicComponent(title = tab.title)
                                    else ArrowPreference(title = group.name, summary = "${group.members.size} 个聊天", onClick = {
                                        editor.requestScrollToItem(0)
                                        editingId = group.id
                                        name.setTextAndPlaceCursorAtEnd(group.name)
                                        members = group.members
                                        error = null
                                    })
                                }
                            }
                            item(key = "create") {
                                PreferenceSegment(first = tabs.isEmpty(), last = true) {
                                    BasicComponent(title = "新建文件夹", titleColor = BasicComponentDefaults.titleColor(MiuixTheme.colorScheme.primary), onClick = {
                                        editor.requestScrollToItem(0)
                                        editingId = "custom:${UUID.randomUUID()}"
                                        name.clearText()
                                        members = emptyMap()
                                        error = null
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
