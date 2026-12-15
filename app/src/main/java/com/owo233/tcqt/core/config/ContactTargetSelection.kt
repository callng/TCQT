package com.owo233.tcqt.core.config

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

enum class ContactTargetType(val prefix: String) {
    GROUP("g"),
    FRIEND("f"),
}

@Serializable
data class SelectedGroupTarget(
    val groupCode: String,
    val groupName: String = "",
    val remarkName: String = "",
) {
    val displayName: String
        get() = remarkName.ifBlank { groupName }.ifBlank { groupCode }
}

@Serializable
data class SelectedFriendTarget(
    val uid: String,
    val uin: String = "",
    val nick: String = "",
    val remark: String = "",
) {
    val displayName: String
        get() = remark.ifBlank { nick }.ifBlank { uin }.ifBlank { uid }
}

/**
 * Reusable structured selection of group and friend targets persisted in a [StringSetting].
 *
 * Persists all available contact metadata as JSON (groups: `groupCode`, `groupName`, `remarkName`;
 * friends: `uid`, `uin`, `nick`, `remark`) so any feature can read whichever fields it needs,
 * while remaining backwards-compatible with legacy `g:<groupCode>,f:<uid>` strings.
 *
 * Note: [friendUids] holds NT UIDs (`u_...`) for NT kernel / anti-recall matching, whereas
 * [friendUins] holds numeric QQ numbers (`uin`). Never mix the two.
 */
@Serializable
data class ContactTargetSelection(
    val groups: List<SelectedGroupTarget> = emptyList(),
    val friends: List<SelectedFriendTarget> = emptyList(),
) {
    val groupCodes: Set<String> get() = groups.mapTo(linkedSetOf()) { it.groupCode }
    val friendUids: Set<String> get() = friends.mapTo(linkedSetOf()) { it.uid }
    val friendUins: Set<String> get() = friends.mapNotNullTo(linkedSetOf()) { it.uin.takeIf(String::isNotBlank) }

    val groupCount: Int get() = groups.size
    val friendCount: Int get() = friends.size
    val totalCount: Int get() = groups.size + friends.size
    fun isEmpty(): Boolean = groups.isEmpty() && friends.isEmpty()

    fun groupByCode(groupCode: String): SelectedGroupTarget? = groups.firstOrNull { it.groupCode == groupCode }
    fun friendByUid(uid: String): SelectedFriendTarget? = friends.firstOrNull { it.uid == uid }
    fun friendByUin(uin: String): SelectedFriendTarget? = friends.firstOrNull { it.uin == uin }

    fun contains(type: ContactTargetType, tokenKey: String): Boolean = when (type) {
        ContactTargetType.GROUP -> groups.any { it.groupCode == tokenKey }
        ContactTargetType.FRIEND -> friends.any { it.uid == tokenKey }
    }

    fun toggleGroup(target: SelectedGroupTarget): ContactTargetSelection {
        val code = target.groupCode.trim()
        if (code.isEmpty()) return this
        val next = if (groups.any { it.groupCode == code }) {
            groups.filterNot { it.groupCode == code }
        } else {
            groups + target.copy(groupCode = code)
        }
        return copy(groups = normalizeGroups(next))
    }

    fun toggleFriend(target: SelectedFriendTarget): ContactTargetSelection {
        val uid = target.uid.trim()
        if (uid.isEmpty()) return this
        val next = if (friends.any { it.uid == uid }) {
            friends.filterNot { it.uid == uid }
        } else {
            friends + target.copy(uid = uid)
        }
        return copy(friends = normalizeFriends(next))
    }

    fun selectAllGroups(targets: Iterable<SelectedGroupTarget>): ContactTargetSelection {
        val byCode = groups.associateBy { it.groupCode }.toMutableMap()
        targets.forEach { target ->
            val code = target.groupCode.trim()
            if (code.isNotEmpty()) byCode[code] = target.copy(groupCode = code)
        }
        return copy(groups = normalizeGroups(byCode.values))
    }

    fun selectAllFriends(targets: Iterable<SelectedFriendTarget>): ContactTargetSelection {
        val byUid = friends.associateBy { it.uid }.toMutableMap()
        targets.forEach { target ->
            val uid = target.uid.trim()
            if (uid.isNotEmpty()) byUid[uid] = target.copy(uid = uid)
        }
        return copy(friends = normalizeFriends(byUid.values))
    }

    fun invertGroups(targets: Iterable<SelectedGroupTarget>): ContactTargetSelection {
        val byCode = groups.associateBy { it.groupCode }.toMutableMap()
        targets.distinctBy { it.groupCode.trim() }.forEach { target ->
            val code = target.groupCode.trim()
            if (code.isEmpty()) return@forEach
            if (byCode.remove(code) == null) byCode[code] = target.copy(groupCode = code)
        }
        return copy(groups = normalizeGroups(byCode.values))
    }

    fun invertFriends(targets: Iterable<SelectedFriendTarget>): ContactTargetSelection {
        val byUid = friends.associateBy { it.uid }.toMutableMap()
        targets.distinctBy { it.uid.trim() }.forEach { target ->
            val uid = target.uid.trim()
            if (uid.isEmpty()) return@forEach
            if (byUid.remove(uid) == null) byUid[uid] = target.copy(uid = uid)
        }
        return copy(friends = normalizeFriends(byUid.values))
    }

    fun clearType(type: ContactTargetType): ContactTargetSelection = when (type) {
        ContactTargetType.GROUP -> if (groups.isEmpty()) this else copy(groups = emptyList())
        ContactTargetType.FRIEND -> if (friends.isEmpty()) this else copy(friends = emptyList())
    }

    fun serialize(): String {
        if (isEmpty()) return ""
        return json.encodeToString(
            ContactTargetSelection(
                groups = normalizeGroups(groups),
                friends = normalizeFriends(friends),
            )
        )
    }

    /** Compact `g:<groupCode>,f:<uid>` wire format for the native C++ recall filter. */
    fun toCompactTokens(): String {
        if (isEmpty()) return ""
        val tokens = ArrayList<String>(totalCount)
        groups.map { it.groupCode }.sorted().forEach { tokens.add("${ContactTargetType.GROUP.prefix}:$it") }
        friends.map { it.uid }.sorted().forEach { tokens.add("${ContactTargetType.FRIEND.prefix}:$it") }
        return tokens.joinToString(",")
    }

    fun summaryText(): String = when {
        isEmpty() -> "未选择"
        groupCount > 0 && friendCount > 0 -> "已选 $groupCount 个群聊、$friendCount 位好友"
        groupCount > 0 -> "已选 $groupCount 个群聊"
        else -> "已选 $friendCount 位好友"
    }

    companion object {
        val EMPTY = ContactTargetSelection()

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

        fun parse(raw: String): ContactTargetSelection {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return EMPTY
            if (trimmed.startsWith("{")) {
                val decoded = runCatching {
                    json.decodeFromString<ContactTargetSelection>(trimmed)
                }.getOrNull()
                if (decoded != null) {
                    val normGroups = normalizeGroups(decoded.groups)
                    val normFriends = normalizeFriends(decoded.friends)
                    return if (normGroups.isEmpty() && normFriends.isEmpty()) EMPTY
                        else ContactTargetSelection(normGroups, normFriends)
                }
            }
            return parseLegacyTokens(trimmed)
        }

        internal fun validateBackup(raw: String) {
            val value = raw.trim()
            if (value.isEmpty()) return
            if (!value.startsWith("{")) {
                require(!parseLegacyTokens(value, strict = true).isEmpty())
                return
            }
            val fields = requireNotNull(json.parseToJsonElement(value) as? JsonObject)
            require(fields.isEmpty() || "groups" in fields || "friends" in fields)
            val selection = json.decodeFromJsonElement<ContactTargetSelection>(fields)
            require(selection.groups.all { it.groupCode.isNotBlank() && it.groupCode.trim().all(Char::isDigit) })
            require(selection.friends.all { it.uid.isNotBlank() && it.uin.trim().all(Char::isDigit) })
        }

        private fun parseLegacyTokens(raw: String, strict: Boolean = false): ContactTargetSelection {
            val groups = mutableListOf<SelectedGroupTarget>()
            val friends = mutableListOf<SelectedFriendTarget>()
            raw.split(',', '\n', ';').forEach { part ->
                val token = part.trim()
                if (token.isEmpty()) return@forEach
                val colon = token.indexOf(':')
                val prefix = if (colon > 0) token.substring(0, colon) else ""
                val value = token.substring(colon + 1).trim()
                when {
                    prefix == ContactTargetType.GROUP.prefix && value.isNotEmpty() && value.all(Char::isDigit) -> {
                        groups.add(SelectedGroupTarget(groupCode = value))
                    }
                    prefix == ContactTargetType.FRIEND.prefix && value.isNotEmpty() -> friends.add(SelectedFriendTarget(uid = value))
                    strict -> throw IllegalArgumentException("Invalid contact selection")
                }
            }
            val normGroups = normalizeGroups(groups)
            val normFriends = normalizeFriends(friends)
            return if (normGroups.isEmpty() && normFriends.isEmpty()) EMPTY
                else ContactTargetSelection(normGroups, normFriends)
        }

        private fun normalizeGroups(items: Iterable<SelectedGroupTarget>): List<SelectedGroupTarget> {
            val map = linkedMapOf<String, SelectedGroupTarget>()
            items.forEach { item ->
                val code = item.groupCode.trim()
                if (code.isNotEmpty() && code.all(Char::isDigit)) {
                    map[code] = item.copy(
                        groupCode = code,
                        groupName = item.groupName.trim(),
                        remarkName = item.remarkName.trim(),
                    )
                }
            }
            return map.values.sortedBy { it.groupCode }
        }

        private fun normalizeFriends(items: Iterable<SelectedFriendTarget>): List<SelectedFriendTarget> {
            val map = linkedMapOf<String, SelectedFriendTarget>()
            items.forEach { item ->
                val uid = item.uid.trim()
                if (uid.isNotEmpty()) {
                    val uin = item.uin.trim().takeIf { it.all(Char::isDigit) }.orEmpty()
                    map[uid] = item.copy(
                        uid = uid,
                        uin = uin,
                        nick = item.nick.trim(),
                        remark = item.remark.trim(),
                    )
                }
            }
            return map.values.sortedBy { it.uid }
        }
    }
}
