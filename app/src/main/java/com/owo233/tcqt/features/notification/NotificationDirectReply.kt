package com.owo233.tcqt.features.notification

import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.action.ActionProcess
import com.owo233.tcqt.core.env.toClass
import com.owo233.tcqt.core.hook.hookBefore
import com.owo233.tcqt.core.reflect.findMethod
import com.tencent.qqnt.kernel.nativeinterface.MsgConstant

@RegisterAction(processes = [ActionProcess.MAIN, ActionProcess.MSF])
object NotificationDirectReply : Feature(
    key = "notification_direct_reply",
    name = "通知栏直接回复",
    desc = "在系统通知栏中直接回复私聊及临时会话消息。",
    requires = Requires(host = Requires.Host.QQOnly, ntOnly = true),
) {

    private val supportedChatTypes = setOf(
        MsgConstant.KCHATTYPEC2C,
        MsgConstant.KCHATTYPETEMPC2CFROMUNKNOWN,
        MsgConstant.KCHATTYPETEMPC2CFROMGROUP,
        MsgConstant.KCHATTYPETEMPFRIENDVERIFY,
        MsgConstant.KCHATTYPETEMPBUSSINESSCRM,
        MsgConstant.KCHATTYPETEMPPUBLICACCOUNT,
        MsgConstant.KCHATTYPEMATCHFRIEND,
        MsgConstant.KCHATTYPEGAMEMESSAGE,
        MsgConstant.KCHATTYPENEARBY,
        MsgConstant.KCHATTYPETEMPADDRESSBOOK,
        MsgConstant.KCHATTYPECIRCLE,
        MsgConstant.KCHATTYPETEMPWPA,
        MsgConstant.KCHATTYPETEMPNEARBYPRO,
    )

    override fun install() {
        "com.tencent.mobileqq.notification.api.impl.NotificationReplyApiImpl".toClass.findMethod {
            name = "isReplyNotificationEnabled"
            paramTypes = arrayOf(int)
        }.hookBefore { param ->
            val chatType = param.args[0] as Int
            param.result = chatType in supportedChatTypes
        }

        $$"com.tencent.qqnt.notification.logic.NotificationBroadcastReceiver$Companion$enableReplyNotificationAbility$2"
            .toClass
            .findMethod {
                name = "invoke"
                paramCount = 0
                returnType = boolean
            }.hookBefore { param ->
                param.result = true
            }
    }
}
