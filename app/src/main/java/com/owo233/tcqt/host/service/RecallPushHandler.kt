package com.owo233.tcqt.host.service

import com.owo233.tcqt.core.env.ifNullOrEmpty
import com.owo233.tcqt.core.env.launchWithCatch
import com.owo233.tcqt.core.hook.MethodHookParam
import com.owo233.tcqt.core.log.LogUtils
import com.owo233.tcqt.core.sync.ModuleScope
import com.owo233.tcqt.host.QQInterfaces
import com.tencent.qqnt.kernel.nativeinterface.JsonGrayBusiId
import com.tencent.qqnt.kernel.nativeinterface.MsgConstant

/** Shared interception, persistent deduplication and local-target lookup for both decoders. */
internal class RecallPushHandler(private val decoder: RecallMetadataDecoder) : MessageHandler {

    override fun handleMsgPush(buffer: ByteArray, param: MethodHookParam) {
        val account = QQInterfaces.currentUid
        val result = RecallPacketParser.msgPush(buffer, account, decoder, AntiRecallConfig::shouldBlockRecall)
        result.allowedGroupRecalls.forEach { [peer, seq] -> RecallManager.allowGroupRecall(account, peer, seq) }
        if (result.recalls.isEmpty()) return
        if (result.blockPush) param.result = null else param.args[1] = result.bytes
        // logIntercepted("MsgPush", result.recalls.size, result.blockPush)
        notifyRecalls(result.recalls)
    }

    override fun handleInfoSyncPush(buffer: ByteArray, param: MethodHookParam) {
        val account = QQInterfaces.currentUid
        val result = RecallPacketParser.infoSyncPush(
            bytes = buffer,
            currentUid = account,
            decoder = decoder,
            shouldBlock = AntiRecallConfig::shouldBlockRecall,
            isGroupRecalled = { peerId, seq -> RecallManager.isGroupRecalled(account, peerId, seq) },
        )
        result.allowedGroupRecalls.forEach { (peer, seq) -> RecallManager.allowGroupRecall(account, peer, seq) }
        // A later sync may contain only deletion placeholders, with no new recall event.
        if (!result.bytes.contentEquals(buffer)) param.args[1] = result.bytes
        // if (result.recalls.isNotEmpty()) logIntercepted("InfoSyncPush", result.recalls.size, false)
        notifyRecalls(result.recalls)
    }

    private fun logIntercepted(source: String, count: Int, droppedPush: Boolean) {
        LogUtils.xposedNoFilter.i(
            "AntiRecall intercepted source=$source count=$count droppedPush=$droppedPush " +
                    "decoder=${decoder.javaClass.simpleName}"
        )
    }

    internal fun notifyRecalls(recalls: List<RecallPacketParser.Recall>) {
        recalls.distinct().forEach { recall ->
            if (recall.group) {
                if (RecallManager.markGroup(recall.peerId, recall.msgSeq)) showGroupRecallTip(recall)
            } else {
                if (RecallManager.mark(recall.chatType, recall.peerId, recall.msgSeq)) showC2CRecallTip(recall)
            }
        }
    }

    private fun showC2CRecallTip(recall: RecallPacketParser.Recall) {
        if (!AntiRecallConfig.isGrayTipEnabled() &&
            !(AntiRecallConfig.isNativeEnabled() && AntiRecallConfig.isTopTipEnabled())) return
        val account = QQInterfaces.currentUid
        ModuleScope.launchWithCatch {
            if (QQInterfaces.currentUid != account) return@launchWithCatch
            var chatType = recall.chatType
            var contact = ContactHelper.generateContact(chatType, recall.peerId)
            var target = RecallTargetResolver.resolve(recall, contact)
            // The kernel's online C2C RecallNotify uses type 1 even for temporary
            // sessions. Locate the actual record before attaching a native tip.
            if (AntiRecallConfig.isNativeEnabled() && chatType == MsgConstant.KCHATTYPEC2C &&
                target.state == RecallTargetLookup.State.MISSING) {
                for (type in intArrayOf(100, 101, 102, 42)) {
                    val candidate = ContactHelper.generateContactByUid(type, recall.peerId)
                    val found = RecallTargetResolver.resolve(recall, candidate)
                    if (found.state == RecallTargetLookup.State.FOUND) {
                        chatType = type
                        contact = candidate
                        target = found
                        break
                    }
                }
            }
            if (QQInterfaces.currentUid != account) return@launchWithCatch
            target.msgSeq?.let { RecallManager.mark(chatType, recall.peerId, it) }
            if (!AntiRecallConfig.isGrayTipEnabled()) return@launchWithCatch
            logTarget(recall, target)
            // No matching local original: do not add an unlocatable gray bar.
            if (target.state == RecallTargetLookup.State.MISSING) return@launchWithCatch
            LocalGrayTips.addLocalGrayTip(
                contact,
                JsonGrayBusiId.AIO_AV_C2C_NOTICE,
                LocalGrayTips.Align.CENTER
            ) {
                text("对方想撤回一条")
                recallMessage(recall, target)
            }
        }
    }

    private fun showGroupRecallTip(recall: RecallPacketParser.Recall) {
        if (!AntiRecallConfig.isGrayTipEnabled()) return
        val account = QQInterfaces.currentUid
        ModuleScope.launchWithCatch {
            if (QQInterfaces.currentUid != account) return@launchWithCatch
            val groupPeerId = recall.peerId.toLong()
            val targetUid = recall.senderUid
            val operatorUid = recall.operatorUid

            val contact = ContactHelper.generateContact(MsgConstant.KCHATTYPEGROUP, recall.peerId)
            val target = RecallTargetResolver.resolve(recall, contact)
            if (QQInterfaces.currentUid != account) return@launchWithCatch
            target.msgSeq?.let { RecallManager.markGroup(recall.peerId, it) }
            logTarget(recall, target)
            // A completed lookup does not explain why the local original is missing.
            if (target.state == RecallTargetLookup.State.MISSING) return@launchWithCatch

            val targetNick = getMemberDisplayName(groupPeerId, targetUid)
            val operatorNick = getMemberDisplayName(groupPeerId, operatorUid)

            val targetUin = ContactHelper.getUinByUidAsync(targetUid)
            val operatorUin = ContactHelper.getUinByUidAsync(operatorUid)
            if (QQInterfaces.currentUid != account) return@launchWithCatch

            LocalGrayTips.addLocalGrayTip(
                contact,
                JsonGrayBusiId.AIO_AV_GROUP_NOTICE,
                LocalGrayTips.Align.CENTER
            ) {
                member(operatorUid, operatorUin, operatorNick, "3")
                text("尝试撤回")
                if (targetUid == operatorUid) {
                    text("TA自己")
                } else {
                    member(targetUid, targetUin, targetNick, "3")
                }
                text("的")
                recallMessage(recall, target)
            }
        }
    }

    private fun LocalGrayTips.Builder.recallMessage(
        recall: RecallPacketParser.Recall,
        target: RecallTargetLookup.Result,
    ) {
        val seq = RecallTargetLookup.navigationSequence(recall, target)
        if (seq != null) msgRef("消息", seq) else text("消息")
        text(", 已拦截")
    }

    private fun logTarget(recall: RecallPacketParser.Recall, target: RecallTargetLookup.Result) {
        // No message text or account identifiers; available in exported logs in release too.
        if (target.state != RecallTargetLookup.State.FOUND) {
            LogUtils.xposedNoFilter.w(
                "AntiRecallTarget group=${recall.group} seq=${recall.msgSeq} " +
                        "senderSeq=${recall.senderMsgSeq} lookup=${target.state} localSeq=${target.msgSeq} ${target.detail}"
            )
        }
    }

    private suspend fun getMemberDisplayName(groupPeerId: Long, uid: String): String {
        val uin = ContactHelper.getUinByUidAsync(uid)
        if (uin.isEmpty()) return uid

        return GroupHelper.getTroopMemberNickByUin(groupPeerId, uin.toLong())
            ?.let { it.troopNick.ifNullOrEmpty { it.friendNick } }
            ?: uid
    }
}
