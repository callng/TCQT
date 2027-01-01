package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.config.ContactTargetSelection
import com.owo233.tcqt.core.config.ContactTargetType
import com.owo233.tcqt.host.service.AccountContactItem
import com.owo233.tcqt.host.service.AccountContactsRepository
import com.owo233.tcqt.host.service.AccountContactsSnapshot
import com.owo233.tcqt.host.service.HostAvatarLoader
import com.owo233.tcqt.ui.component.ActionButton
import com.owo233.tcqt.ui.component.InlineSegmentedTabs
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.SearchField
import com.owo233.tcqt.ui.component.TCQTPanel
import com.owo233.tcqt.ui.component.horizontalSafePadding
import com.owo233.tcqt.ui.settings.model.TextAreaUiState
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.transition.NavRole
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

@Composable
internal fun ContactPickerPreference(
    area: TextAreaUiState,
    onClick: () -> Unit,
) {
    val summary = remember(area.value) { ContactTargetSelection.parse(area.value).summaryText() }
    ArrowPreference(
        title = area.label,
        summary = summary,
        modifier = Modifier.navTransitionSource(SettingsRoute(SettingsPage.ContactPicker, area.key)),
        insideMargin = SettingsRowPadding,
        onClick = onClick,
    )
}

internal class ContactPickerState {
    var loading by mutableStateOf(true)
    var error by mutableStateOf<String?>(null)
    var snapshot by mutableStateOf<AccountContactsSnapshot?>(null)
    var reloadToken by mutableIntStateOf(0)
    val avatars = mutableStateMapOf<String, ImageBitmap>()
}

@Composable
internal fun rememberContactPickerState(
    snackbarHostState: SnackbarHostState,
    contactType: ContactTargetType? = null,
): ContactPickerState {
    val state = remember { ContactPickerState() }
    LaunchedEffect(state.reloadToken, contactType) {
        val isManualRefresh = state.reloadToken > 0
        state.loading = true
        state.error = null
        runCatching {
            AccountContactsRepository.loadContacts(forceRefresh = isManualRefresh)
        }.onSuccess { loaded ->
            state.snapshot = loaded
            state.loading = false
            if (isManualRefresh) {
                val summary = when (contactType) {
                    ContactTargetType.GROUP -> "${loaded.groups.size} 个群聊"
                    ContactTargetType.FRIEND -> "${loaded.friends.size} 位好友"
                    null -> "${loaded.groups.size} 个群聊、${loaded.friends.size} 位好友"
                }
                snackbarHostState.showSnackbar("已刷新：$summary")
            }
        }.onFailure { failure ->
            val message = failure.message?.takeIf(String::isNotBlank) ?: "读取群聊和好友列表失败"
            state.error = message
            state.loading = false
            if (isManualRefresh) {
                snackbarHostState.showSnackbar("刷新失败：$message")
            }
        }
    }
    return state
}

@Composable
private fun rememberAvatarLoader(state: ContactPickerState): HostAvatarLoader {
    val loader = remember(state) {
        HostAvatarLoader { stableKey, bitmap ->
            state.avatars[stableKey] = bitmap.asImageBitmap()
        }
    }
    DisposableEffect(loader) {
        onDispose { loader.close() }
    }
    return loader
}

@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun ContactPickerScreen(
    area: TextAreaUiState,
    state: ContactPickerState,
    groupListState: LazyListState,
    friendListState: LazyListState,
    sidePadding: Dp,
    topPadding: Dp,
    bottomPadding: Dp,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onValueChange: (String) -> Unit,
) {
    val selection = remember(area.value) { ContactTargetSelection.parse(area.value) }
    // Load names immediately, but leave the host decoder and avatar work out of the entry animation.
    val transition = LocalNavTransitionScope.current
    var showAvatars by remember { mutableStateOf(false) }
    if (!showAvatars && transition.role == NavRole.Top && !transition.isRunning) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            showAvatars = true
        }
    }
    val avatarLoader = if (showAvatars && state.snapshot != null) rememberAvatarLoader(state) else null
    val groups = state.snapshot?.groups.orEmpty()
    val friends = state.snapshot?.friends.orEmpty()
    val activeType = area.contactType ?: if (selectedTab == 0) ContactTargetType.GROUP else ContactTargetType.FRIEND
    val activeList = if (activeType == ContactTargetType.GROUP) groups else friends
    val activeListState = if (activeType == ContactTargetType.GROUP) groupListState else friendListState
    val query = rememberTextFieldState()
    val trimmedQuery = query.text.toString().trim()
    val visible = remember(activeList, trimmedQuery) {
        if (trimmedQuery.isEmpty()) activeList else {
            activeList.filter { contact ->
                contact.displayName.contains(trimmedQuery, ignoreCase = true) ||
                    contact.secondaryName.contains(trimmedQuery, ignoreCase = true) ||
                    contact.accountId.contains(trimmedQuery, ignoreCase = true)
            }
        }
    }
    val activeSelectedCount = if (activeType == ContactTargetType.GROUP) selection.groupCount else selection.friendCount
    val allVisibleSelected = visible.isNotEmpty() && visible.all { selection.contains(it.type, it.targetKey) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .horizontalSafePadding()
            .padding(top = topPadding + 8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePadding),
        ) {
            if (area.contactType == null) {
                InlineSegmentedTabs(
                    tabs = listOf(
                        if (groups.isEmpty()) "群聊" else "群聊 (${groups.size})",
                        if (friends.isEmpty()) "好友" else "好友 (${friends.size})",
                    ),
                    selectedIndex = selectedTab,
                    onSelect = onSelectTab,
                )
            }

            SearchField(
                state = query,
                onQueryChange = {
                    groupListState.requestScrollToItem(0)
                    friendListState.requestScrollToItem(0)
                },
                label = if (activeType == ContactTargetType.GROUP) "搜索群名称或群号" else "搜索备注、昵称或 QQ 号",
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = selection.summaryText(),
                    style = MiuixTheme.textStyles.body2,
                    color = if (selection.isEmpty()) MiuixTheme.colorScheme.onSurfaceSecondary
                        else MiuixTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (trimmedQuery.isNotEmpty()) {
                    Text(
                        text = "匹配 ${visible.size} 项",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceSecondary,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().overScrollVertical(),
                overscrollEffect = null,
                state = activeListState,
                contentPadding = PaddingValues(
                    start = sidePadding,
                    end = sidePadding,
                    top = 4.dp,
                    bottom = bottomPadding + 24.dp,
                ),
            ) {
                if (visible.isNotEmpty() || activeSelectedCount > 0) {
                    item(key = "contact_actions") {
                        val buttonPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ActionButton(
                                modifier = Modifier.weight(1f),
                                enabled = visible.isNotEmpty() && !allVisibleSelected,
                                contentPadding = buttonPadding,
                                onClick = {
                                    val updated = when (activeType) {
                                        ContactTargetType.GROUP -> selection.selectAllGroups(visible.map { it.toSelectedGroup() })
                                        ContactTargetType.FRIEND -> selection.selectAllFriends(visible.map { it.toSelectedFriend() })
                                    }
                                    onValueChange(updated.serialize())
                                },
                            ) {
                                Text("全选", style = MiuixTheme.textStyles.body2)
                            }
                            ActionButton(
                                modifier = Modifier.weight(1f),
                                enabled = visible.isNotEmpty(),
                                contentPadding = buttonPadding,
                                onClick = {
                                    val updated = when (activeType) {
                                        ContactTargetType.GROUP -> selection.invertGroups(visible.map { it.toSelectedGroup() })
                                        ContactTargetType.FRIEND -> selection.invertFriends(visible.map { it.toSelectedFriend() })
                                    }
                                    onValueChange(updated.serialize())
                                },
                            ) {
                                Text("反选", style = MiuixTheme.textStyles.body2)
                            }
                            ActionButton(
                                modifier = Modifier.weight(1f),
                                enabled = activeSelectedCount > 0,
                                contentPadding = buttonPadding,
                                onClick = { onValueChange(selection.clearType(activeType).serialize()) },
                            ) {
                                Text("清空", style = MiuixTheme.textStyles.body2)
                            }
                        }
                    }
                }
                when {
                    state.loading && state.snapshot == null -> {
                        item(key = "contact_picker_loading") {
                            TCQTPanel(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(size = 20.dp, strokeWidth = 2.dp)
                                    Text(
                                        text = "正在加载联系人...",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary,
                                    )
                                }
                            }
                        }
                    }
                    state.error != null && state.snapshot == null -> {
                        item(key = "contact_picker_error") {
                            TCQTPanel(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Icon(
                                        symbol = MiuixIcons.Symbol.Report,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.error,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Text(
                                        text = state.error.orEmpty(),
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceSecondary,
                                    )
                                    ActionButton(role = GlassDialogButtonRole.Primary, onClick = { state.reloadToken++ }) {
                                        Text("重试")
                                    }
                                }
                            }
                        }
                    }
                    visible.isEmpty() -> {
                        item(key = "contact_picker_empty") {
                            EmptyStateCard(
                                MiuixIcons.Symbol.Search,
                                if (trimmedQuery.isEmpty()) {
                                    if (activeType == ContactTargetType.GROUP) "暂无群聊" else "暂无好友"
                                } else "未找到匹配对象",
                                if (trimmedQuery.isEmpty()) "" else "换一个名称或账号试试",
                            )
                        }
                    }
                    else -> {
                        itemsIndexed(
                            visible,
                            key = { _, contact -> contact.stableKey },
                            contentType = { _, _ -> "contact" },
                        ) { index, contact ->
                            val checked = selection.contains(contact.type, contact.targetKey)
                            val avatar = state.avatars[contact.stableKey]
                            if (avatar == null && avatarLoader != null) {
                                LaunchedEffect(contact.stableKey, avatarLoader) {
                                    avatarLoader.request(contact)?.let { bitmap ->
                                        state.avatars[contact.stableKey] = bitmap.asImageBitmap()
                                    }
                                }
                            }
                            PreferenceSegment(first = index == 0, last = index == visible.lastIndex) {
                                ContactRow(
                                    contact = contact,
                                    avatar = avatar,
                                    query = trimmedQuery,
                                    checked = checked,
                                    onToggle = {
                                        val updated = when (contact.type) {
                                            ContactTargetType.GROUP -> selection.toggleGroup(contact.toSelectedGroup())
                                            ContactTargetType.FRIEND -> selection.toggleFriend(contact.toSelectedFriend())
                                        }
                                        onValueChange(updated.serialize())
                                    },
                                )
                            }
                        }
                    }
                }
            }
            if (visible.isNotEmpty()) {
                VerticalScrollBar(
                    adapter = rememberScrollBarAdapter(activeListState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                    trackPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 24.dp),
                    isFadeEnabled = false,
                    interactive = true,
                )
            }
        }
    }
}

@Composable
private fun ContactRow(
    contact: AccountContactItem,
    avatar: ImageBitmap?,
    query: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val subtitle = if (contact.secondaryName.isNotEmpty()) {
        "${contact.accountId} · ${contact.secondaryName}"
    } else {
        contact.accountId
    }
    BasicComponent(
        modifier = Modifier.semantics { toggleableState = ToggleableState(checked) },
        role = Role.Checkbox,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = onToggle,
        startAction = {
            ContactAvatar(
                bitmap = avatar,
                label = contact.displayName,
                modifier = Modifier.padding(end = 4.dp),
            )
        },
        endActions = {
            Checkbox(
                checked = checked,
                onCheckedChange = null,
            )
        },
    ) {
        Text(
            text = rememberHighlightedText(contact.displayName, query),
            style = MiuixTheme.textStyles.headline1,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = rememberHighlightedText(subtitle, query),
            style = MiuixTheme.textStyles.body2,
            color = colors.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ContactAvatar(
    bitmap: ImageBitmap?,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.size(40.dp).clip(CircleShape),
        )
    } else {
        Box(
            modifier = modifier.size(40.dp).clip(CircleShape).background(colors.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label.firstOrNull()?.uppercase() ?: "?",
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSecondaryContainer,
            )
        }
    }
}
