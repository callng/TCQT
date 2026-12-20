package com.owo233.tcqt.features.appearance

import android.content.Context
import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.env.toClass
import com.owo233.tcqt.core.hook.hookBefore
import com.owo233.tcqt.core.reflect.findMethod
import com.tencent.common.config.pad.DeviceType
import com.tencent.mobileqq.leba.ILebaUIStyleSettingApi
import com.tencent.mobileqq.qroute.QRoute
import com.tencent.mobileqq.simpleui.SimpleUIUtil
import com.tencent.mobileqq.studymode.api.IStudyModeManager
import com.tencent.mobileqq.unitedconfig_android.api.IUnitedConfigManager
import com.tencent.mobileqq.utils.QQTheme
import mqq.app.AppRuntime

@RegisterAction
object ShowLebaStyleSetting : Feature(
    key = "show_leba_style_setting",
    name = "显示动态页样式选择",
    desc = "恢复动态页右上角的样式选择入口，支持在功能列表与好友动态间切换。",
    requires = Requires(host = Requires.Host.QQOnly, ntOnly = true),
) {

    private const val FOLD_SPLIT_SWITCH = "101487"
    private const val STYLE_LEBA_LIST = 1
    private const val STYLE_QZONE_FEED = 2

    override fun install() {
        val getDeviceType = "com.tencent.common.config.pad.PadUtil".toClass.findMethod {
            returnType = DeviceType::class.java
            paramCount = 1
            paramTypes(context)
        }
        val getActivity = "com.tencent.mobileqq.app.Frame".toClass.findMethod {
            name = "getActivity"
            paramCount = 0
        }
        val isSplitView: (Context) -> Boolean = { ctx ->
            when (getDeviceType.invoke(null, ctx) as? DeviceType) {
                DeviceType.TABLET -> true
                DeviceType.FOLD -> QRoute.api(IUnitedConfigManager::class.java)
                    .isSwitchOn(FOLD_SPLIT_SWITCH, true)
                else -> false
            }
        }

        "com.tencent.mobileqq.leba.Leba".toClass.findMethod {
            name = "disableLebaSetting"
            paramCount = 0
            returnType = boolean
        }.hookBefore { param ->
            val activity = getActivity.invoke(param.thisObject) as? Context ?: return@hookBefore
            if (!isSplitView(activity)) {
                param.result = false
            }
        }

        val qzoneApiProxyClass = "com.tencent.qzonehub.api.impl.QZoneApiProxyImpl".toClass
        val isShowQzoneFrameEnabled = qzoneApiProxyClass.findMethod {
            name = "isShowQzoneFrameEnabled"
            paramTypes(AppRuntime::class.java)
            returnType = boolean
        }
        qzoneApiProxyClass.findMethod {
            name = "needShowQzoneFrame"
            paramTypes(context, AppRuntime::class.java)
            returnType = boolean
        }.hookBefore { param ->
            val ctx = param.args[0] as? Context ?: return@hookBefore
            val app = param.args[1] as? AppRuntime ?: return@hookBefore
            if (isSplitView(ctx)) {
                param.result = false
                return@hookBefore
            }
            if (SimpleUIUtil.isNowElderMode()) {
                return@hookBefore
            }
            if (QRoute.api(IStudyModeManager::class.java).getStudyModeSwitch()) {
                param.result = false
                return@hookBefore
            }
            val style = QRoute.api(ILebaUIStyleSettingApi::class.java).getLebaStyleUserSetting()
            param.result = resolveNeedShowQzoneFrame(style, QQTheme.isNowSimpleUI()) {
                isShowQzoneFrameEnabled.invoke(param.thisObject, app) as Boolean
            }
        }

        val qzoneFrameClass = "com.tencent.mobileqq.activity.leba.QzoneFrame".toClass
        val isNewConciseField = qzoneFrameClass.getDeclaredField("mIsNewConciseQzoneFrame").apply {
            isAccessible = true
        }
        qzoneFrameClass.findMethod {
            name = "isNewQConciseFragment"
            paramCount = 0
            returnType = boolean
        }.hookBefore { param ->
            isNewConciseField.setBoolean(null, false)
            param.result = false
        }
        qzoneFrameClass.findMethod {
            name = "isNewQZoneFrame"
            paramTypes(AppRuntime::class.java)
            returnType = boolean
        }.hookBefore { param ->
            param.result = false
        }
    }

    internal fun resolveNeedShowQzoneFrame(
        style: Int,
        isSimpleUi: Boolean,
        isSimpleUiQzoneEnabled: () -> Boolean,
    ): Boolean = when (style) {
        STYLE_LEBA_LIST -> false
        STYLE_QZONE_FEED -> true
        else -> isSimpleUi && isSimpleUiQzoneEnabled()
    }
}
