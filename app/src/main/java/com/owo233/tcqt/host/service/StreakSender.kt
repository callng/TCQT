package com.owo233.tcqt.host.service

import com.owo233.tcqt.core.dexkit.DexKitCache
import com.tencent.mobileqq.qroute.QRoute
import com.tencent.mobileqq.qroute.QRouteApi
import com.tencent.qqnt.kernel.nativeinterface.MsgElement
import com.tencent.qqnt.kernelpublic.nativeinterface.Contact
import com.tencent.qqnt.msg.api.IMsgService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** Resolve QQ before reserving a daily attempt. The returned operation sends only on invocation. */
internal object StreakSender {
    const val TEXT_FACTORY = "autoStreakTextFactory"

    fun prepare(token: String, message: String): suspend () -> Int? {
        val contact = Contact(if (token.startsWith("g:")) 2 else 1, token.drop(2), "")
        val factory = DexKitCache.getMethod(TEXT_FACTORY)
        val api = QRoute.api(factory.declaringClass.asSubclass(QRouteApi::class.java))
        val element = factory.invoke(api, message) as MsgElement
        val service = QRoute.api(IMsgService::class.java)
        return {
            val result = CompletableDeferred<Int>()
            service.sendMsg(contact, arrayListOf(element)) { code, _ -> result.complete(code) }
            withTimeoutOrNull(5_000L) { result.await() }
        }
    }
}
