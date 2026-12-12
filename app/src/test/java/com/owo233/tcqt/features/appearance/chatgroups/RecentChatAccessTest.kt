package com.owo233.tcqt.features.appearance.chatgroups

import com.tencent.qqnt.kernel.nativeinterface.GuildContactInfo
import com.tencent.qqnt.kernel.nativeinterface.MsgBoxNecessaryMsgInfo
import com.tencent.qqnt.kernel.nativeinterface.MsgConstant
import com.tencent.qqnt.kernel.nativeinterface.RecentContactInfo
import com.tencent.qqnt.kernel.nativeinterface.SpecificEventTypeInfoInMsgBox
import com.tencent.qqnt.kernel.nativeinterface.UnreadCnt
import com.tencent.qqnt.kernel.nativeinterface.UnreadCntInfo
import kotlin.test.Test
import kotlin.test.assertEquals

class RecentChatAccessTest {
    private class RecentItem(val contact: RecentContactInfo)
    private class FoldItem(val items: List<Any>)
    private val access = RecentChatAccess(RecentItem::class.java, FoldItem::class.java)

    private fun recent(id: Long, type: Int, unread: Long) = RecentItem(RecentContactInfo().apply {
        contactId = id
        chatType = type
        peerName = "会话$id"
        peerUid = if (type == 1) "u_$id" else id.toString()
        unreadCnt = unread
    })

    @Test
    fun fullCatalogUnfoldsAndDeduplicatesChatsBeforeCountingBadges() {
        val group = recent(20, 2, 100)
        val friend = recent(10, 1, 0)
        val chats = access.catalog(listOf(Any(), FoldItem(listOf(friend, group)), group))
        assertEquals(listOf("1:10", "2:20"), chats.map { it.key })
        assertEquals(listOf(false, true), chats.map { it.unread })
        assertEquals(1, chatGroupTabs(ChatCategory.entries, emptyList(), emptyList(), chats)
            .first { it.id == "all" }.unreadCount)
    }

    @Test
    fun manualUnreadFlagCountsAndHostReadUpdatesClearIt() {
        val chat = recent(20, 2, 0)
        chat.contact.unreadFlag = 1
        assertEquals(true, access.describe(chat)?.unread)
        chat.contact.unreadFlag = 0
        assertEquals(false, access.describe(chat)?.unread)
    }

    @Test
    fun unreadFolderExpandsGroupAssistantAndDeduplicatesItsGroups() {
        val helper = recent(7, 7, 1)
        val group = recent(20, 2, 100)
        val flagged = recent(21, 2, 0).apply { contact.unreadFlag = 1 }
        val targets = access.readTargets(listOf(helper, group, recent(10, 1, 2)), "unread", emptyList(),
            listOf(group.contact, flagged.contact, recent(22, 2, 0).contact))
        assertEquals(listOf(20L, 21L, 10L), targets.map { it.contactId })
        assertEquals(listOf(2, 2, 1), targets.map { it.chatType })
    }

    @Test
    fun customFolderExpandsOnlyWhenItContainsGroupAssistant() {
        val items = listOf(recent(7, 7, 1), recent(10, 1, 1), recent(30, 2, 1))
        val helperGroups = listOf(recent(20, 2, 100).contact)
        val folders = listOf(
            CustomChatGroup("custom:helper", "收集", mapOf("7:7" to "群助手", "1:10" to "好友")),
            CustomChatGroup("custom:friend", "好友", mapOf("1:10" to "好友")),
        )
        assertEquals(listOf(20L, 10L), access.readTargets(items, "custom:helper", folders, helperGroups)
            .map { it.contactId })
        assertEquals(listOf(10L), access.readTargets(items, "custom:friend", folders, helperGroups)
            .map { it.contactId })
    }

    @Test
    fun emptyOrReadGroupAssistantNeverBecomesAnOrdinaryReadTarget() {
        val helper = recent(7, 7, 1)
        assertEquals(listOf(7), access.readTargets(listOf(helper), "all", emptyList()).map { it.chatType })
        assertEquals(emptyList(), access.readTargets(listOf(helper), "all", emptyList(), emptyList()))
        helper.contact.unreadCnt = 0
        assertEquals(emptyList(), access.readTargets(listOf(helper), "all", emptyList(),
            listOf(recent(20, 2, 100).contact)))
    }

    @Test
    fun atAndReplyEventsMarkAtOrReplyUnreadOnlyWhenUnreadAndNonEmpty() {
        val atMe = recent(20, 2, 1).apply {
            contact.listOfSpecificEventTypeInfosInMsgBox = arrayListOf(
                SpecificEventTypeInfoInMsgBox(1000, arrayListOf(MsgBoxNecessaryMsgInfo())),
            )
        }
        val replyMe = recent(21, 2, 1).apply {
            contact.listOfSpecificEventTypeInfosInMsgBox = arrayListOf(
                SpecificEventTypeInfoInMsgBox(1002, arrayListOf(MsgBoxNecessaryMsgInfo())),
            )
        }
        val atAll = recent(22, 2, 1).apply {
            contact.listOfSpecificEventTypeInfosInMsgBox = arrayListOf(
                SpecificEventTypeInfoInMsgBox(2000, arrayListOf(MsgBoxNecessaryMsgInfo())),
            )
        }
        val redPacketOnly = recent(23, 2, 1).apply {
            contact.listOfSpecificEventTypeInfosInMsgBox = arrayListOf(
                SpecificEventTypeInfoInMsgBox(1007, arrayListOf(MsgBoxNecessaryMsgInfo())),
            )
        }
        val emptyInfos = recent(24, 2, 1).apply {
            contact.listOfSpecificEventTypeInfosInMsgBox = arrayListOf(
                SpecificEventTypeInfoInMsgBox(1000, arrayListOf()),
            )
        }
        val readWithStaleEvent = recent(25, 2, 0).apply {
            contact.listOfSpecificEventTypeInfosInMsgBox = arrayListOf(
                SpecificEventTypeInfoInMsgBox(1000, arrayListOf(MsgBoxNecessaryMsgInfo())),
            )
        }
        assertEquals(true, access.describe(atMe)?.atOrReplyUnread)
        assertEquals(true, access.describe(replyMe)?.atOrReplyUnread)
        assertEquals(true, access.describe(atAll)?.atOrReplyUnread)
        assertEquals(false, access.describe(redPacketOnly)?.atOrReplyUnread)
        assertEquals(false, access.describe(emptyInfos)?.atOrReplyUnread)
        assertEquals(false, access.describe(readWithStaleEvent)?.atOrReplyUnread)
    }

    @Test
    fun guildAtOrReplyUnreadUsesGuildUnreadCntInfo() {
        val guildAtMe = recent(30, 16, 0).apply {
            contact.guildContactInfo = GuildContactInfo().apply {
                unreadCntInfo = UnreadCntInfo().apply {
                    showUnreadCnt = UnreadCnt(1, 1)
                    atmeUnreadCnt = UnreadCnt(1, 1)
                }
            }
        }
        val guildNormal = recent(31, 16, 0).apply {
            contact.guildContactInfo = GuildContactInfo().apply {
                unreadCntInfo = UnreadCntInfo().apply {
                    showUnreadCnt = UnreadCnt(1, 1)
                }
            }
        }
        assertEquals(true, access.describe(guildAtMe)?.atOrReplyUnread)
        assertEquals(false, access.describe(guildNormal)?.atOrReplyUnread)
    }

    @Test
    fun directFriendAndTemporaryUnreadChatsCountAsAtOrReplyUnread() {
        assertEquals(true, access.describe(recent(10, MsgConstant.KCHATTYPEC2C, 1))?.atOrReplyUnread)
        assertEquals(false, access.describe(recent(11, MsgConstant.KCHATTYPEC2C, 0))?.atOrReplyUnread)
        assertEquals(true, access.describe(recent(12, MsgConstant.KCHATTYPETEMPC2CFROMGROUP, 1))?.atOrReplyUnread)
        assertEquals(false, access.describe(recent(13, MsgConstant.KCHATTYPETEMPC2CFROMGROUP, 0))?.atOrReplyUnread)
        assertEquals(true, access.describe(recent(14, MsgConstant.KCHATTYPETEMPFRIENDVERIFY, 1))?.atOrReplyUnread)
        assertEquals(true, access.describe(recent(15, MsgConstant.KCHATTYPEGAMEMESSAGE, 1))?.atOrReplyUnread)
    }
}
