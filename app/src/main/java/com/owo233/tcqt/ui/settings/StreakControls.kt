package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.config.StreakPlan
import com.owo233.tcqt.core.env.Toasts
import com.owo233.tcqt.host.service.AccountContactsRepository
import com.owo233.tcqt.host.service.StreakJournal
import com.owo233.tcqt.ui.component.ActionButton
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.SecondaryButton
import com.owo233.tcqt.ui.component.TCQTAlertDialog
import com.owo233.tcqt.ui.settings.model.FeatureItemUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalTime

@Composable
internal fun StreakTimePreference(value: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ArrowPreference(title = "每日发送时间", summary = value, insideMargin = SettingsRowPadding, onClick = { open = true })
    if (!open) return
    val current = remember(value) { runCatching { LocalTime.parse(value) }.getOrDefault(LocalTime.of(0, 1)) }
    var hour by remember { mutableIntStateOf(current.hour) }
    var minute by remember { mutableIntStateOf(current.minute) }
    TCQTAlertDialog(
        title = "每日发送时间",
        onDismissRequest = { open = false },
        text = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NumberPicker(hour, { hour = it }, Modifier.weight(1f), range = 0..23,
                    label = { it.toString().padStart(2, '0') + " 时" }, wrapAround = true)
                NumberPicker(minute, { minute = it }, Modifier.weight(1f), range = 0..59,
                    label = { it.toString().padStart(2, '0') + " 分" }, wrapAround = true)
            }
        },
        dismissButton = { SecondaryButton({ open = false }) { Text("取消") } },
        confirmButton = {
            ActionButton({
                onChange(LocalTime.of(hour, minute).toString())
                open = false
            }) { Text("确定") }
        },
    )
}

@Composable
internal fun StreakControls(item: FeatureItemUiState, model: SettingViewModel) {
    fun field(key: String) = item.textAreas.first { it.key == key }.value
    val raw = field(StreakPlan.TARGETS)
    val message = field(StreakPlan.MESSAGE)
    val owner = model.streakOwner
    val summary by produceState("正在读取…", owner, raw) {
        while (true) {
            value = withContext(Dispatchers.IO) {
                runCatching { StreakJournal.summary(owner, raw) }.getOrDefault("今日状态读取失败")
            }
            delay(10_000L)
        }
    }
    var test by remember { mutableStateOf<Pair<StreakPlan, String>?>(null) }
    Column(Modifier.padding(top = 12.dp)) {
        PreferenceSegment(first = true, last = false) {
            BasicComponent(insideMargin = SettingsRowPadding) {
                Text("今日续火状态", style = MiuixTheme.textStyles.headline1)
                Text(summary, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceSecondary)
            }
        }
        PreferenceSegment(first = false, last = true) {
            ArrowPreference(
                title = if (model.testingStreak) "正在等待 QQ 回调…" else "测试发送消息",
                summary = model.streakTestResult.ifEmpty { "选择一个对象，确认后发送一条真实消息" },
                insideMargin = SettingsRowPadding,
                enabled = !model.testingStreak,
                onClick = {
                    val account = StreakJournal.account()
                    if (account == null || (owner.isNotEmpty() && account != owner)) {
                        Toasts.error("请先登录续火绑定的账号")
                    } else {
                        try {
                            test = StreakPlan.parse(raw, message, field(StreakPlan.TIME)) to account
                        } catch (e: IllegalArgumentException) {
                            Toasts.error(e.message.orEmpty())
                        }
                    }
                },
            )
        }
    }
    test?.let { (plan, account) ->
        StreakTestDialog(plan, account, onDismiss = { test = null }) { token ->
            test = null
            model.testStreak(plan, token, account)
        }
    }
}

@Composable
private fun StreakTestDialog(plan: StreakPlan, account: String, onDismiss: () -> Unit, send: (String) -> Unit) {
    var selected by remember { mutableStateOf<String?>(null) }
    val names by produceState(emptyMap<String, String>(), account) {
        val contacts = runCatching { AccountContactsRepository.loadContacts() }.getOrNull()
        if (contacts?.accountUin == account) {
            value = (contacts.groups + contacts.friends).associate { it.stableKey to it.displayName }
        }
    }
    fun label(token: String): String {
        val id = token.drop(2)
        val group = token.startsWith("g:")
        val fallback = if (group) plan.targets.groupByCode(id)?.displayName else plan.targets.friendByUid(id)?.displayName
        val name = names[token] ?: fallback ?: id
        return (if (group) "群聊 · " else "好友 · ") + name + if (name != id) " ($id)" else ""
    }
    val token = selected
    TCQTAlertDialog(
        title = if (token == null) "选择一个测试对象" else "确认发送测试消息",
        onDismissRequest = onDismiss,
        text = {
            if (token == null) {
                plan.tokens.forEach { target ->
                    ArrowPreference(title = label(target), onClick = { selected = target })
                }
            } else {
                Text("发送账号尾号 ${account.takeLast(4)}")
                Text(label(token))
                Text(plan.message, style = MiuixTheme.textStyles.title4)
                Text("将真实发送一条消息，不会自动重试，也不计入今日定时任务。")
            }
        },
        dismissButton = if (token == null) null else {
            { SecondaryButton(onDismiss) { Text("取消") } }
        },
        confirmButton = {
            if (token == null) SecondaryButton(onDismiss) { Text("取消") }
            else ActionButton({ send(token) }) { Text("确认发送") }
        },
    )
}
