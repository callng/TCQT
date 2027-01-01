package com.owo233.tcqt.features.cleanup

import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.config.ContactTargetSelection
import com.owo233.tcqt.core.config.ContactTargetType
import com.owo233.tcqt.core.env.HookEnv.toHostClass
import com.owo233.tcqt.core.env.isFlagEnabled
import com.owo233.tcqt.core.hook.hookBefore
import com.owo233.tcqt.core.reflect.findField
import com.owo233.tcqt.core.reflect.findMethod
import com.owo233.tcqt.host.QQInterfaces
import com.owo233.tcqt.host.service.api.GroupService
import com.tencent.mobileqq.data.Card

@RegisterAction
object BlockDiyProfileCard : Feature(
    key = "block_diy_profile_card",
    name = "屏蔽 DIY 名片",
    desc = "将个性名片统一显示为默认样式。",
    requires = Requires(host = Requires.Host.QQOnly),
) {

    private val scope by intOption(
        settingKey = "scope",
        name = "作用范围",
        defaultValue = 1,
        options = listOf("全部账号", "仅指定账号", "排除指定账号"),
    )

    private val targets by contactPickerOption(
        settingKey = "targets",
        name = "指定账号",
        contactType = ContactTargetType.FRIEND,
    )

    private val options by multiIntOption(
        settingKey = "options",
        name = "可选保留",
        options = listOf("保留自己的名片"),
    )

    override fun install() {
        val activeScope = scope
        val retainSelf = options.isFlagEnabled(0)
        val selection = ContactTargetSelection.parse(targets)
        val selectedUins = selection.friendUins
        val selectedUids = selection.friends.filter { it.uin.isEmpty() }.mapTo(hashSetOf()) { it.uid }
        val profileCardInfo = "com.tencent.mobileqq.profilecard.data.ProfileCardInfo".toHostClass()
        val cardField = profileCardInfo.findField {
            name = "card"
            type = Card::class.java
        }

        "com.tencent.mobileqq.profilecard.vas.VasProfileTemplateController".toHostClass()
            .findMethod {
                name = "onCardUpdate"
                paramTypes(
                    "com.tencent.mobileqq.profilecard.base.framework.IComponentCenter".toHostClass(),
                    profileCardInfo,
                )
            }.hookBefore { param ->
                val card = cardField.get(param.args[1]) as Card
                if (retainSelf && card.uin == QQInterfaces.currentUin) return@hookBefore
                if (activeScope == 2 || activeScope == 3) {
                    // 旧选择记录可能只有 UID，复用宿主的账号转换接口。
                    val selected = card.uin in selectedUins ||
                        (selectedUids.isNotEmpty() && GroupService.getUidFromUin(card.uin) in selectedUids)
                    if ((activeScope == 2) != selected) return@hookBefore
                }
                // 保留宿主的样式切换流程，由它清理旧模板并刷新布局。
                card.lCurrentStyleId = 0L
            }
    }
}
