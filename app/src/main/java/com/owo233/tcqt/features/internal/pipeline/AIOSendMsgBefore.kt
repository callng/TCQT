package com.owo233.tcqt.features.internal.pipeline

import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.InfraTask
import com.owo233.tcqt.api.PipelineDecorator
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.hook.hookBefore
import com.owo233.tcqt.core.reflect.findMethod
import com.tencent.qqnt.kernel.nativeinterface.IKernelMsgService
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import com.tencent.qqnt.kernelpublic.nativeinterface.Contact

@RegisterAction
object AIOSendMsgBefore : InfraTask(
    key = "AIOSendMsgBefore",
    requires = Requires(ntOnly = true),
) {

    @Suppress("UNCHECKED_CAST")
    override fun install() {
        val activeDecorators = PipelineDecorators.all(OnAIOSendMsgBefore::class.java)
            .filter { it.isAvailable() }
            .onEach { it.activate() }
            .takeIf { it.isNotEmpty() } ?: return

        IKernelMsgService.CppProxy::class.java.findMethod {
            name = "sendMsg"
        }.hookBefore { param ->
            val elements = param.args[2] as ArrayList<MsgElement>
            val contact = param.args[1] as? Contact
                ?: throw IllegalStateException("不支持 9.0.70 以下的宿主版本，请更新宿主版本到 9.0.70 及以上")

            activeDecorators.forEach { it.onSend(contact, elements) }
        }
    }
}

fun interface OnAIOSendMsgBefore : PipelineDecorator {

    fun onSend(contact: Contact, elements: ArrayList<MsgElement>)
}
