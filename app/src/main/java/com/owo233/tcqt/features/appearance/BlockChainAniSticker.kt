package com.owo233.tcqt.features.appearance

import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.dexkit.DexKitTask
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.QQVersion
import com.owo233.tcqt.core.env.toClass
import com.owo233.tcqt.core.hook.doNothing
import com.owo233.tcqt.core.hook.returnConstant
import com.owo233.tcqt.core.reflect.findMethod
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.base.BaseMatcher

@RegisterAction
object BlockChainAniSticker : Feature(
    key = "block_chain_ani_sticker",
    name = "屏蔽全屏动画彩蛋",
    desc = "屏蔽发送、接收或翻阅超级表情时触发的全屏彩蛋。",
    requires = Requires(minQQVersion = QQVersion.QQ_9_0_20),
), DexKitTask {

    private const val CAN_PLAY_SURPRISE = "chainAniStickerCanPlaySurprise"

    override fun getCacheKeys(): Set<String> =
        if (HookEnv.requireMinQQVersion(QQVersion.QQ_9_2_5_HB2)) setOf(CAN_PLAY_SURPRISE) else emptySet()

    override fun getQueryMap(): Map<String, BaseMatcher> = mapOf(
        CAN_PLAY_SURPRISE to FindMethod().apply {
            searchPackages("com.tencent.mobileqq.aio.msg")
            matcher {
                declaredClass { superClass("com.tencent.mobileqq.aio.msg.AniStickerMsgItem") }
                paramCount = 0
                returnType = "boolean"
                callerMethods {
                    add {
                        declaredClass = "com.tencent.mobileqq.aio.msglist.holder.component.chain.ChainAniStickerContentComponent"
                        usingEqStrings(", canPlaySurprise:")
                    }
                }
            }
        }
    )

    override fun install() {
        "com.tencent.mobileqq.aio.animation.api.impl.AioAnimationApiImpl".toClass.findMethod {
            name = "handleNewMsg"
        }.doNothing()

        // 连锁表情先播放气泡动画，再检查 canPlaySurprise 决定是否触发全屏彩蛋。
        if (getCacheKeys().isNotEmpty()) {
            requireMethod(CAN_PLAY_SURPRISE).returnConstant(false)
        }
    }
}
