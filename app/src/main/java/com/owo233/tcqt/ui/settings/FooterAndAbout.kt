package com.owo233.tcqt.ui.settings

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.owo233.tcqt.core.env.TCQTBuild
import com.owo233.tcqt.core.env.copyToClipboard
import com.owo233.tcqt.core.verification.GroupCode
import com.owo233.tcqt.ui.component.ActionButton
import com.owo233.tcqt.ui.component.AdaptiveContent
import com.owo233.tcqt.ui.component.PreferenceSegment
import com.owo233.tcqt.ui.component.TCQTAlertDialog
import com.owo233.tcqt.ui.component.horizontalSafePadding
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassFloatingToolbar
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.owo233.tcqt.ui.component.SymbolIcon as Icon

internal enum class AboutLinkAction(val title: String) {
    Updates("获取更新"),
    Feedback("反馈问题"),
}

internal fun LazyListScope.aboutPage(
    hostVersion: String,
    frameworkName: String,
    titleModifier: Modifier,
    onSourceClick: () -> Unit,
    onChooseDestination: (AboutLinkAction) -> Unit,
    onGroupClick: () -> Unit,
) {
    item(key = "about_header") {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = TCQTBuild.APP_NAME,
                modifier = titleModifier,
                style = MiuixTheme.textStyles.title1,
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "${TCQTBuild.VER_NAME} (${TCQTBuild.VER_CODE})",
                modifier = Modifier.padding(top = 8.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
    settingsGroupTitle("关于")
    item(key = "about_source") {
        PreferenceSegment(first = true, last = false) {
            ArrowPreference(
                title = "查看源代码",
                insideMargin = SettingsRowPadding,
                onClick = onSourceClick,
            )
        }
    }
    item(key = "about_updates") {
        PreferenceSegment(first = false, last = false) {
            ArrowPreference(
                title = AboutLinkAction.Updates.title,
                insideMargin = SettingsRowPadding,
                onClick = { onChooseDestination(AboutLinkAction.Updates) },
            )
        }
    }
    item(key = "about_feedback") {
        PreferenceSegment(first = false, last = false) {
            ArrowPreference(
                title = AboutLinkAction.Feedback.title,
                insideMargin = SettingsRowPadding,
                onClick = { onChooseDestination(AboutLinkAction.Feedback) },
            )
        }
    }
    item(key = "about_group") {
        PreferenceSegment(first = false, last = true) {
            ArrowPreference(
                title = "Telegram 群组",
                insideMargin = SettingsRowPadding,
                onClick = onGroupClick,
            )
        }
    }
    settingsGroupTitle("构建与运行")
    item(key = "about_build_time") {
        var taps by remember { mutableIntStateOf(0) }
        var lastTap by remember { mutableLongStateOf(0L) }
        var showCode by rememberSaveable { mutableStateOf(false) }
        PreferenceSegment(first = true, last = false) {
            BasicComponent(
                title = "构建时间",
                summary = TCQTBuild.BUILD_TIME,
                insideMargin = SettingsRowPadding,
                onClick = {
                    val now = SystemClock.elapsedRealtime()
                    taps = if (now - lastTap <= 800) taps + 1 else 1
                    lastTap = now
                    if (taps == 5) {
                        taps = 0
                        showCode = true
                    }
                },
            )
        }
        if (showCode) {
            GroupCodeDialog(onDismiss = { showCode = false })
        }
    }
    item(key = "about_build_type") {
        PreferenceSegment(first = false, last = false) {
            BasicComponent(
                title = "构建类型",
                summary = if (TCQTBuild.DEBUG) "Debug" else "Release",
                insideMargin = SettingsRowPadding,
            )
        }
    }
    item(key = "about_host") {
        PreferenceSegment(first = false, last = false) {
            BasicComponent(
                title = "宿主版本",
                summary = hostVersion,
                insideMargin = SettingsRowPadding,
            )
        }
    }
    item(key = "about_framework") {
        PreferenceSegment(first = false, last = true) {
            BasicComponent(
                title = "注入方式",
                summary = frameworkName,
                insideMargin = SettingsRowPadding,
            )
        }
    }
}

@Composable
internal fun GroupCodeDialog(onDismiss: () -> Unit) {
    val title = "Telegram 入群验证"
    if (TCQTBuild.GROUP_CODE_KEY.isEmpty()) {
        TCQTAlertDialog(
            title = title,
            text = { Text("此版本未配置入群验证码，请使用已配置的发行版。") },
            onDismissRequest = onDismiss,
            confirmButton = { ActionButton(onClick = onDismiss) { Text("关闭") } },
        )
        return
    }
    val context = LocalContext.current
    val field = rememberTextFieldState()
    val challenge = field.text.toString()
    val key = remember { TCQTBuild.GROUP_CODE_KEY.hexToByteArray() }
    val code = remember(challenge) {
        if (challenge.length == GroupCode.CHALLENGE_LENGTH) GroupCode.generate(key, challenge) else ""
    }
    TCQTAlertDialog(
        title = title,
        onDismissRequest = onDismiss,
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                GlassTextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth(),
                    label = "机器人发来的 8 位挑战码",
                    useLabelAsPlaceholder = true,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    inputTransformation = InputTransformation {
                        if (length > GroupCode.CHALLENGE_LENGTH || asCharSequence().any { it !in '0'..'9' }) {
                            revertAllChanges()
                        }
                    },
                )
                if (code.isNotEmpty()) {
                    Text(
                        text = code,
                        modifier = Modifier.padding(top = 12.dp),
                        style = MiuixTheme.textStyles.title1.copy(fontFamily = FontFamily.Monospace),
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        },
        dismissButton = { ActionButton(onClick = onDismiss) { Text("关闭") } },
        confirmButton = {
            ActionButton(enabled = code.isNotEmpty(), onClick = { context.copyToClipboard(code) }) {
                Text("复制验证码")
            }
        },
    )
}

@Composable
internal fun AboutDestinationDialog(
    action: AboutLinkAction,
    onDismissRequest: () -> Unit,
    onGitHubClick: () -> Unit,
    onTelegramClick: () -> Unit,
) {
    TCQTAlertDialog(
        title = action.title,
        onDismissRequest = onDismissRequest,
        confirmButton = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(
                    modifier = Modifier.fillMaxWidth(),
                    primary = false,
                    onClick = {
                        onDismissRequest()
                        onGitHubClick()
                    },
                ) { Text("GitHub") }
                ActionButton(
                    modifier = Modifier.fillMaxWidth(),
                    primary = false,
                    onClick = {
                        onDismissRequest()
                        onTelegramClick()
                    },
                ) { Text("Telegram") }
            }
        },
    )
}

/** A primary action measured within the page width instead of an unbounded FAB. */
@Composable
internal fun SaveChangesBar(pendingCount: Int, backdrop: Backdrop? = null, onClick: () -> Unit) {
    val hapticFeedback = LocalHapticFeedback.current
    AdaptiveContent { sidePadding ->
        GlassFloatingToolbar(
            modifier = Modifier.fillMaxWidth().horizontalSafePadding()
                .padding(horizontal = sidePadding, vertical = 12.dp),
            backdrop = backdrop,
            shape = GlassShape(24.dp),
            outSidePadding = PaddingValues(0.dp),
        ) {
            Button(
                modifier = Modifier.fillMaxWidth().padding(6.dp),
                colors = ButtonDefaults.buttonColorsPrimary(),
                minHeight = 52.dp,
                cornerRadius = 16.dp,
                onClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.Confirm)
                    onClick()
                },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        symbol = MiuixIcons.Symbol.Ok,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MiuixTheme.colorScheme.onPrimary,
                    )
                    Text(
                        text = "保存更改（$pendingCount）",
                        style = MiuixTheme.textStyles.button,
                        color = MiuixTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}
