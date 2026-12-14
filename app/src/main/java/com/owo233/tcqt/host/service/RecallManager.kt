package com.owo233.tcqt.host.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.owo233.tcqt.core.config.SettingsStore
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.ProcUtil
import com.owo233.tcqt.core.log.Log
import com.owo233.tcqt.core.sync.ReceiverRegistry
import com.owo233.tcqt.host.QQInterfaces
import com.tencent.qqnt.kernel.nativeinterface.MsgConstant
import com.tencent.qqnt.kernel.nativeinterface.MsgRecord
import kotlinx.serialization.Serializable
import java.io.File

internal object RecallManager {

    @Serializable
    data class MessageKey(
        val account: String,
        val chatType: Int,
        val peerId: String,
        val msgSeq: Long
    )

    private const val HISTORY_CHANGED = "com.owo233.tcqt.RECALL_HISTORY_CHANGED"
    @Volatile private var onHistoryChanged: (() -> Unit)? = null
    private val recalledMessages by lazy {
        val directory = File(HookEnv.moduleDataPath, "global/anti_recall")
        StoredRecallHistory(SettingsStore(directory, "RecalledMessages"))
    }

    /** Returns true only for the first observation, including across process restarts. */
    fun markC2C(peerUid: String, msgSeq: Long): Boolean =
        mark(MsgConstant.KCHATTYPEC2C, peerUid, msgSeq)

    fun markGroup(groupPeerId: String, msgSeq: Long): Boolean =
        mark(MsgConstant.KCHATTYPEGROUP, groupPeerId, msgSeq)

    fun isGroupRecalled(account: String, groupPeerId: String, msgSeq: Long): Boolean =
        account.isNotBlank() && msgSeq > 0 && isMessageRecalled(
            setOf(MessageKey(account, MsgConstant.KCHATTYPEGROUP, groupPeerId, msgSeq))
        )

    fun allowGroupRecall(account: String, groupPeerId: String, msgSeq: Long) {
        if (recalledMessages.remove(MessageKey(account, MsgConstant.KCHATTYPEGROUP, groupPeerId, msgSeq))) {
            notifyHistoryChanged()
        }
    }

    fun keysOf(msg: MsgRecord): Set<MessageKey> {
        if (msg.msgSeq <= 0) return emptySet()

        val account = currentAccount()
        if (account.isBlank()) return emptySet()

        val peerIds = linkedSetOf<String>()
        msg.peerUid.takeIf { it.isNotBlank() }?.let(peerIds::add)
        msg.peerUin.takeIf { it > 0 }?.toString()?.let(peerIds::add)

        if (msg.chatType == MsgConstant.KCHATTYPEC2C) {
            msg.senderUid
                .takeIf { it.isNotBlank() && it != account }
                ?.let(peerIds::add)
        }

        return peerIds.mapTo(linkedSetOf()) { peerId ->
            MessageKey(account, msg.chatType, peerId, msg.msgSeq)
        }
    }

    fun isMessageRecalled(keys: Set<MessageKey>): Boolean =
        recalledMessages.containsAny(keys)

    fun observeHistory(listener: () -> Unit) {
        onHistoryChanged = listener
        ReceiverRegistry.register(HookEnv.application, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = listener()
        }, IntentFilter(HISTORY_CHANGED))
    }

    private fun notifyHistoryChanged() {
        if (ProcUtil.isMSF && AntiRecallConfig.isTopTipEnabled()) {
            // Only signal invalidation. The UI reads committed keys from the shared history.
            val app = HookEnv.application
            runCatching { app.sendBroadcast(Intent(HISTORY_CHANGED).setPackage(app.packageName)) }
                .onFailure { Log.w("撤回历史更新通知发送失败", it) }
        } else {
            onHistoryChanged?.invoke()
        }
    }

    internal fun mark(chatType: Int, peerId: String, msgSeq: Long): Boolean {
        if (peerId.isBlank() || msgSeq <= 0) return false

        val key = MessageKey(currentAccount(), chatType, peerId, msgSeq)
        if (key.account.isBlank()) return false

        val added = recalledMessages.add(key)
        if (added) notifyHistoryChanged()
        return added
    }

    private fun currentAccount(): String = runCatching {
        QQInterfaces.currentUid.ifBlank { QQInterfaces.currentUin }
    }.getOrDefault("")
}
