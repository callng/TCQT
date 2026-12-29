package com.owo233.tcqt.features.advanced

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.owo233.tcqt.ui.component.ActionButton
import com.owo233.tcqt.ui.component.CompatibleComposeDialog
import com.owo233.tcqt.ui.component.DialogForm
import com.owo233.tcqt.ui.component.HostDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassTextField as TextField

class GuidEditorDialog(
    context: Context,
    private val initialGuid: String,
    private val restoreEnabled: Boolean,
    private val onSave: (String) -> Unit,
    private val onRestore: () -> Unit,
) : CompatibleComposeDialog(context) {
    @Composable
    override fun DialogContent() {
        var guid by remember { mutableStateOf(initialGuid) }
        var error by remember { mutableStateOf<String?>(null) }
        fun commit(write: () -> Unit) {
            runCatching(write)
                .onSuccess { dismissWithAnimation() }
                .onFailure { error = "配置保存失败，请重试" }
        }
        HostDialog(isVisible, ::dismissWithAnimation, ::dismissImmediately) {
            DialogForm(
                title = "设置自定义 GUID",
                actions = {
                    ActionButton(
                        onClick = { commit(onRestore) },
                        enabled = restoreEnabled,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("恢复")
                    }
                    ActionButton(onClick = ::dismissWithAnimation, modifier = Modifier.weight(1f)) {
                        Text("取消")
                    }
                    ActionButton(
                        onClick = {
                            val value = guid.trim()
                            if (value.isNotEmpty() && !value.matches(Regex("[a-fA-F0-9]{32}"))) {
                                error = "请输入 32 位十六进制字符，或留空以禁用"
                            } else {
                                commit { onSave(value) }
                            }
                        },
                        role = GlassDialogButtonRole.Primary,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("保存")
                    }
                },
            ) {
                TextField(
                    value = guid,
                    onValueChange = {
                        guid = it
                        error = null
                    },
                    label = "32 位 GUID（留空以禁用）",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { message ->
                    Text(
                        message,
                        color = MiuixTheme.colorScheme.error,
                        style = MiuixTheme.textStyles.footnote1,
                    )
                }
                ActionButton(
                    onClick = {
                        guid =
                            buildString(32) { repeat(32) { append("0123456789abcdef".random()) } }
                        error = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("随机生成")
                }
            }
        }
    }
}
