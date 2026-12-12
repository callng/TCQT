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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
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
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.TCQTPanel
import com.owo233.tcqt.ui.component.UiMetrics
import com.owo233.tcqt.ui.component.horizontalSafePadding
import com.owo233.tcqt.ui.settings.model.TextAreaUiState
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Clear
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.squircle.squircleClip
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
internal fun rememberContactPickerState(snackbarHostState: SnackbarHostState): ContactPickerState {
    val state = remember { ContactPickerState() }
    LaunchedEffect(state.reloadToken) {
        val isManualRefresh = state.reloadToken > 0
        state.loading = true
        state.error = null
        runCatching {
            AccountContactsRepository.loadContacts(forceRefresh = isManualRefresh)
        }.onSuccess { loaded ->
            state.snapshot = loaded
            state.loading = false
            if (isManualRefresh) {
                snackbarHostState.showSnackbar("已刷新：${loaded.groups.size} 个群聊、${loaded.friends.size} 位好友")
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
internal fun rememberAvatarLoader(state: ContactPickerState): HostAvatarLoader {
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
    avatarLoader: HostAvatarLoader,
    groupListState: LazyListState,
    friendListState: LazyListState,
    sidePadding: Dp,
    topPadding: Dp,
    bottomPadding: Dp,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onValueChange: (String) -> Unit,
) {
    val selection = remember(area.value) { ContactTargetSelection.parse(area.value) }
    val groups = state.snapshot?.groups.orEmpty()
    val friends = state.snapshot?.friends.orEmpty()
    val activeType = if (selectedTab == 0) ContactTargetType.GROUP else ContactTargetType.FRIEND
    val activeList = if (activeType == ContactTargetType.GROUP) groups else friends
    val activeListState = if (activeType == ContactTargetType.GROUP) groupListState else friendListState
    val trimmedQuery = query.trim()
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
            ContactTypeTabs(
                groupCount = groups.size,
                friendCount = friends.size,
                selectedTab = selectedTab,
                onSelectTab = onSelectTab,
            )

            GlassTextField(
                value = query,
                onValueChange = onQueryChange,
                label = if (activeType == ContactTargetType.GROUP) "搜索群名称或群号" else "搜索备注、昵称或 QQ 号",
                useLabelAsPlaceholder = true,
                singleLine = true,
                cornerRadius = 16.dp,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                leadingIcon = {
                    Icon(
                        symbol = MiuixIcons.Symbol.Search,
                        contentDescription = null,
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp).size(18.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                    )
                },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(
                                symbol = MiuixIcons.Symbol.Clear,
                                contentDescription = "清空搜索",
                                modifier = Modifier.size(18.dp),
                                tint = MiuixTheme.colorScheme.onSurfaceSecondary,
                            )
                        }
                    }
                } else null,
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

            if (visible.isNotEmpty() || activeSelectedCount > 0) {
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

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().overScrollVertical(),
                state = activeListState,
                contentPadding = PaddingValues(
                    start = sidePadding,
                    end = sidePadding,
                    top = 4.dp,
                    bottom = bottomPadding + 24.dp,
                ),
            ) {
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
                                        text = "正在加载当前账号的群聊与好友...",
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
                                    ActionButton(primary = true, onClick = { state.reloadToken++ }) {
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
                        itemsIndexed(visible, key = { _, contact -> contact.stableKey }) { index, contact ->
                            val checked = selection.contains(contact.type, contact.targetKey)
                            val avatar = state.avatars[contact.stableKey]
                            LaunchedEffect(contact.stableKey) {
                                if (state.avatars[contact.stableKey] == null) {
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
private fun ContactTypeTabs(
    groupCount: Int,
    friendCount: Int,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val backdrop = rememberLayerBackdrop()
    val height = with(LocalDensity.current) { MiuixTheme.textStyles.body1.fontSize.toDp() } + 24.dp
    val tabs = listOf(
        if (groupCount > 0) "群聊 ($groupCount)" else "群聊",
        if (friendCount > 0) "好友 ($friendCount)" else "好友",
    )
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier.matchParentSize().squircleClip(UiMetrics.CardRadius).layerBackdrop(backdrop)
                .background(colors.surfaceContainer)
                .background(
                    Brush.linearGradient(
                        listOf(
                            colors.secondaryContainer,
                            colors.surfaceContainer,
                            colors.primary.copy(alpha = 0.10f),
                        )
                    )
                ),
        )
        GlassSegmentedTabRow(
            tabs = tabs,
            selectedIndex = selectedTab.coerceIn(0, 1),
            onSelect = onSelectTab,
            backdrop = backdrop,
            modifier = Modifier.fillMaxWidth().padding(6.dp),
            height = maxOf(44.dp, height),
        )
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
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = onToggle,
        startAction = {
            ContactAvatar(
                bitmap = avatar,
                label = contact.displayName,
                modifier = Modifier.padding(end = 12.dp),
            )
        },
        endActions = {
            Checkbox(
                state = if (checked) ToggleableState.On else ToggleableState.Off,
                onClick = onToggle,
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
