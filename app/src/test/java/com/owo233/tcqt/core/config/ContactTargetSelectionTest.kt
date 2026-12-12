package com.owo233.tcqt.core.config

import com.owo233.tcqt.host.service.AntiRecallConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContactTargetSelectionTest {

    @Test
    fun parsesLegacyTokensAndCanonicalizesMetadataAsJson() {
        val parsed = ContactTargetSelection.parse(" f:u_bob , g:200 ; g:100\ng:200, invalid, g:abc, f:u_alice ")
        assertEquals(setOf("100", "200"), parsed.groupCodes)
        assertEquals(setOf("u_alice", "u_bob"), parsed.friendUids)
        assertEquals("g:100,g:200,f:u_alice,f:u_bob", parsed.toCompactTokens())
        assertEquals("已选 2 个群聊、2 位好友", parsed.summaryText())

        val removedGroup = parsed.toggleGroup(SelectedGroupTarget("100"))
        assertFalse(removedGroup.contains(ContactTargetType.GROUP, "100"))
        assertTrue(removedGroup.contains(ContactTargetType.GROUP, "200"))
        assertEquals("g:200,f:u_alice,f:u_bob", removedGroup.toCompactTokens())

        val addedFriend = removedGroup.toggleFriend(
            SelectedFriendTarget(uid = "u_charlie", uin = "10003", nick = "Charlie", remark = "老查")
        )
        val roundTripped = ContactTargetSelection.parse(addedFriend.serialize())
        assertEquals(setOf("200"), roundTripped.groupCodes)
        assertEquals(setOf("u_alice", "u_bob", "u_charlie"), roundTripped.friendUids)
        assertEquals(setOf("10003"), roundTripped.friendUins)
        val charlie = roundTripped.friendByUid("u_charlie")
        assertEquals("10003", charlie?.uin)
        assertEquals("Charlie", charlie?.nick)
        assertEquals("老查", charlie?.remark)
        assertEquals("老查", charlie?.displayName)
        // Native compact tokens must emit friend UID (u_...), never numeric UIN.
        assertEquals("g:200,f:u_alice,f:u_bob,f:u_charlie", roundTripped.toCompactTokens())
    }

    @Test
    fun preservesGroupAndFriendMetadataAcrossJsonRoundTrip() {
        val selection = ContactTargetSelection.EMPTY
            .toggleGroup(SelectedGroupTarget(groupCode = "123456", groupName = "开发群", remarkName = "主群"))
            .toggleFriend(SelectedFriendTarget(uid = "u_abc", uin = "987654", nick = "Alice", remark = "小爱"))
        val restored = ContactTargetSelection.parse(selection.serialize())
        val group = restored.groupByCode("123456")
        assertEquals("开发群", group?.groupName)
        assertEquals("主群", group?.remarkName)
        assertEquals("主群", group?.displayName)

        val friend = restored.friendByUin("987654")
        assertEquals("u_abc", friend?.uid)
        assertEquals("Alice", friend?.nick)
        assertEquals("小爱", friend?.remark)
    }

    @Test
    fun summaryTextHandlesEmptyAndSingleTypeSelections() {
        assertEquals("未选择", ContactTargetSelection.EMPTY.summaryText())
        assertEquals("已选 1 个群聊", ContactTargetSelection.parse("g:123456").summaryText())
        assertEquals("已选 2 位好友", ContactTargetSelection.parse("f:u_1,f:u_2").summaryText())
    }

    @Test
    fun batchSelectAllInvertAndClearOperatePerContactType() {
        val initial = ContactTargetSelection.parse("g:100,f:u_1")

        val selectedAllGroups = initial.selectAllGroups(
            listOf(
                SelectedGroupTarget("100", "群A"),
                SelectedGroupTarget("200", "群B"),
                SelectedGroupTarget("300", "群C"),
            )
        )
        assertEquals(setOf("100", "200", "300"), selectedAllGroups.groupCodes)
        assertEquals(setOf("u_1"), selectedAllGroups.friendUids)

        val invertedGroups = selectedAllGroups.invertGroups(
            listOf(
                SelectedGroupTarget("200", "群B"),
                SelectedGroupTarget("300", "群C"),
                SelectedGroupTarget("400", "群D"),
            )
        )
        assertEquals(setOf("100", "400"), invertedGroups.groupCodes)
        assertEquals(setOf("u_1"), invertedGroups.friendUids)

        val clearedGroups = invertedGroups.clearType(ContactTargetType.GROUP)
        assertTrue(clearedGroups.groups.isEmpty())
        assertEquals(setOf("u_1"), clearedGroups.friendUids)
    }

    @Test
    fun antiRecallScopeFilteringMatchesAllWhitelistAndBlacklistModes() {
        val selection = ContactTargetSelection.EMPTY
            .toggleGroup(SelectedGroupTarget("10001", "测试群"))
            .toggleFriend(SelectedFriendTarget(uid = "u_friend1", uin = "888888", nick = "好友1"))

        assertTrue(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_ALL, selection, true, "99999"))
        assertTrue(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_ALL, selection, false, "u_other"))
        assertTrue(AntiRecallConfig.shouldBlockRecall(0, selection, true, "99999"))

        assertTrue(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_ONLY_SELECTED, selection, true, "10001"))
        assertFalse(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_ONLY_SELECTED, selection, true, "99999"))
        assertTrue(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_ONLY_SELECTED, selection, false, "u_friend1"))
        // Numeric UIN must NOT falsely match C2C peer UID.
        assertFalse(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_ONLY_SELECTED, selection, false, "888888"))
        assertFalse(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_ONLY_SELECTED, selection, false, "u_other"))
        assertFalse(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_ONLY_SELECTED, ContactTargetSelection.EMPTY, true, "10001"))

        assertFalse(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_EXCLUDE_SELECTED, selection, true, "10001"))
        assertTrue(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_EXCLUDE_SELECTED, selection, true, "99999"))
        assertFalse(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_EXCLUDE_SELECTED, selection, false, "u_friend1"))
        assertTrue(AntiRecallConfig.shouldBlockRecall(AntiRecallConfig.SCOPE_EXCLUDE_SELECTED, selection, false, "u_other"))
    }
}
