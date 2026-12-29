package com.owo233.tcqt.ui.settings.model

import androidx.compose.runtime.Immutable
import com.owo233.tcqt.core.action.ActionUiType

/** The catalog is stable for a settings session. Only the checked counts depend on edits. */
internal class CategoryDirectory(features: List<SettingFeature>) {
    private class Node(val label: String, val path: String) {
        val children = mutableListOf<Node>()
        val direct = mutableListOf<SettingFeature>()
        val switchKeys = mutableListOf<String>()
    }

    private val root = Node("", "")
    private val nodes = mutableMapOf("" to root)

    init {
        for (feature in features) {
            var parent = root
            for (segment in feature.categoryPath) {
                val path = if (parent === root) segment else "${parent.path}/$segment"
                parent = nodes.getOrPut(path) {
                    Node(segment, path).also { parent.children.add(it) }
                }
                if (feature.uiType == ActionUiType.SWITCH) parent.switchKeys.add(feature.key)
            }
            parent.direct.add(feature)
        }

        // Sort before hoisting so a child keeps its original position and feature count.
        val order = compareByDescending<Node> { it.switchKeys.size }
            .thenBy { it.direct.lastOrNull()?.order ?: 1000 }
            .thenBy { it.label }
        for (node in nodes.values) {
            node.children.sortWith(order)
            node.children.removeAll { child ->
                val single = child.direct.singleOrNull()
                if (child.children.isEmpty() && single != null && child.label == single.label) {
                    node.direct.add(single)
                    true
                } else false
            }
            node.direct.sortBy { it.order }
        }
    }

    fun categoriesAt(path: String, enabled: (String) -> Boolean): List<CategoryUiState> =
        nodes[path]?.children.orEmpty().map { node ->
            CategoryUiState(node.label, node.path, node.switchKeys.count(enabled), node.switchKeys.size)
        }

    fun featuresAt(path: String): List<SettingFeature> = nodes[path]?.direct.orEmpty()
}

@Immutable
data class CategoryUiState(
    val label: String,
    val fullPath: String,
    val enabledCount: Int,
    val totalFeatureCount: Int,
)

/**
 * One breadcrumb segment for the top navigation bar.
 */
@Immutable
data class BreadcrumbItem(
    /** Display name */
    val name: String,
    /** Path to navigate to when clicked */
    val fullPath: String
)

// ───── Restart Prompt ─────
enum class RestartPrompt(
    val title: String,
    val message: String,
    val dismissMessage: String
) {

    Save(
        title = "设置已保存",
        message = "是否现在重启宿主以应用修改？",
        dismissMessage = "设置已保存，重启后生效"
    ),
    Clear(
        title = "配置已清空",
        message = "是否现在重启宿主以应用默认配置？",
        dismissMessage = "配置已清空，重启后生效"
    ),
    Restore(
        title = "配置已还原",
        message = "是否现在重启宿主以应用还原的配置？",
        dismissMessage = "配置已还原，重启后生效"
    )
}
