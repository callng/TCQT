package com.owo233.tcqt.features.appearance

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.accessibility.AccessibilityManager
import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.dexkit.DexKitCache
import com.owo233.tcqt.core.dexkit.DexKitLookupTracker
import com.owo233.tcqt.core.dexkit.DexKitTask
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.QQVersion
import com.owo233.tcqt.core.env.toClass
import com.owo233.tcqt.core.hook.hookAfter
import com.owo233.tcqt.core.hook.hookBefore
import com.owo233.tcqt.core.hook.hookReplace
import com.owo233.tcqt.core.log.Log
import com.owo233.tcqt.core.reflect.findField
import com.owo233.tcqt.core.reflect.findMethod
import com.tencent.common.config.pad.DeviceType
import com.tencent.mobileqq.app.QBaseActivity
import com.tencent.mobileqq.leba.ILebaUIStyleSettingApi
import com.tencent.mobileqq.qroute.QRoute
import com.tencent.mobileqq.qroute.QRouteApi
import com.tencent.mobileqq.simpleui.SimpleUIUtil
import com.tencent.mobileqq.studymode.api.IStudyModeManager
import com.tencent.mobileqq.unitedconfig_android.api.IUnitedConfigManager
import com.tencent.mobileqq.utils.QQTheme
import java.lang.reflect.Method
import java.util.WeakHashMap
import mqq.app.AppRuntime
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.result.FieldUsingType
import org.luckypray.dexkit.wrap.DexField

@RegisterAction
object ShowLebaStyleSetting : Feature(
    key = "show_leba_style_setting",
    name = "显示动态页样式选择",
    desc = "恢复动态页右上角的样式选择入口，支持在功能列表与好友动态间切换。",
    requires = Requires(minQQVersion = QQVersion.QQ_9_2_5, host = Requires.Host.QQOnly, ntOnly = true),
), DexKitTask {

    private const val FOLD_SPLIT_SWITCH = "101487"
    private const val STYLE_LEBA_LIST = 1
    private const val STYLE_QZONE_FEED = 2
    private const val QZONE_FRAME_FRAGMENT_TAG = "QzoneFrameFragment"
    private const val SCROLL_TO_TOP_AND_REFRESH = "SCROLL_TO_TOP_AND_REFRESH"
    private const val BOTTOM_TAB_PADDING_DP = 53f
    private const val BOTTOM_PADDING_APPLIED_KEY = 0x534C5350
    private const val STYLE_SETTING_CONTENT_DESC = "动态页样式选择"
    private const val FEED_PRO_ENABLED = "leba_feed_pro_enabled"
    private const val MULTI_TAB_ENABLED = "leba_feed_pro_multi_tab_enabled"
    private const val MULTI_TAB_REFRESH = "leba_feed_pro_multi_tab_refresh"
    private const val TITLE_STATUS_BAR = "leba_feed_pro_title_status_bar"
    private const val TITLE_ITEM = "leba_feed_pro_title_item"
    private const val PUBLISH_RECEIVER = "leba_feed_pro_publish_receiver"
    private const val TITLE_PART = "leba_feed_pro_title_part"
    private const val ACCESSIBILITY_FIELD = "leba_feed_pro_accessibility_field"
    private const val REEDIT_INIT = "leba_feed_pro_reedit_init"
    private val checkingFeedPro = ThreadLocal<Boolean>()

    // 仅追踪由本模块挂载到 QzoneFrame 的 FeedPro 根 Fragment，避免影响从功能列表打开的独立页面。
    private val hostedFeedProFragments: MutableMap<Any, Boolean> =
        WeakHashMap()
    private val hostedTitleViews: MutableMap<Any, Boolean> =
        WeakHashMap()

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
            // FeedPro 原方法只跳过 Tab 排除条件，平板和 CangLan 开关仍由宿主判断。
            if (checkingFeedPro.get() == true) {
                param.result = false
                return@hookBefore
            }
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

        if (HookEnv.requireMinQQVersion(QQVersion.QQ_9_2_5)) {
            installFeedProTabAdaptation(qzoneFrameClass, getActivity)
        }
    }

    private fun installFeedProTabAdaptation(
        qzoneFrameClass: Class<*>,
        getActivity: Method,
    ) {
        val friendFeedProFragmentClass =
            "com.qzone.reborn.feedpro.fragment.QzoneFriendFeedProFragment".toClass
        val baseFeedProFragmentClass =
            "com.qzone.reborn.feedpro.fragment.QzoneBaseFeedProFragment".toClass
        val titlePartClass = requireClass(TITLE_PART)
        val titleViewClass =
            "com.qzone.reborn.feedpro.widget.QzoneFriendFeedProTitle".toClass
        val titleItemClass = requireClass(TITLE_ITEM)
        val multiTabFragmentClass = if (HookEnv.requireMinQQVersion(QQVersion.QQ_9_2_85)) {
            "com.qzone.reborn.feedpro.fragment.QzoneFriendFeedProMultiTabFragment".toClass
        } else null

        val isFeedPro = requireMethod(FEED_PRO_ENABLED)
        val feedProInstance = isFeedPro.declaringClass.findField {
            scope = declared
            type = isFeedPro.declaringClass
            isStatic = true
            requireUnique = true
        }
        val feedProEnabled = { isFeedPro.invoke(feedProInstance.get(null)) == true }

        val frameAppField = "com.tencent.mobileqq.app.Frame".toClass.findField { name = "app" }
        val mFragmentField = qzoneFrameClass.findField { name = "mFragment" }
        val mFragmentManagerField = qzoneFrameClass.findField { name = "mFragmentManager" }
        val mQzoneContainerField = qzoneFrameClass.findField { name = "mQzoneContainer" }
        val mQzoneTitleContainerField = qzoneFrameClass.findField { name = "mQzoneTitleContainer" }
        val mIsShowOldQZoneFrameField = qzoneFrameClass.findField { name = "mIsShowOldQZoneFrame" }
        val publishReceiver = requireMethod(PUBLISH_RECEIVER)
        val receiverFrameField = publishReceiver.declaringClass.findField {
            scope = declared
            type = qzoneFrameClass
            requireUnique = true
        }
        publishReceiver.hookBefore { param ->
            val frame = receiverFrameField.get(param.thisObject)
            val fragment = mFragmentField.get(frame) ?: return@hookBefore
            if (hostedFeedProFragments.containsKey(fragment)) {
                // FeedPro 标题自带发布队列接收器；旧接收器强转 QzoneFragmentImpl 会崩溃。
                param.result = null
            }
        }
        val ensureFragmentRemovedMethod = qzoneFrameClass.findMethod {
            name = "ensureFragmentRemoved"
            paramCount = 0
        }
        val dispatchSwitchStateMethod = qzoneFrameClass.findMethod {
            name = "dispatchSwitchState"
            paramTypes(boolean)
        }

        val fragmentClass = "androidx.fragment.app.Fragment".toClass
        val fragmentManagerClass = "androidx.fragment.app.FragmentManager".toClass
        val fragmentTransactionClass = "androidx.fragment.app.FragmentTransaction".toClass
        val getFragmentsMethod = fragmentManagerClass.findMethod {
            name = "getFragments"
            paramCount = 0
        }
        val beginTransactionMethod = fragmentManagerClass.findMethod {
            name = "beginTransaction"
            paramCount = 0
        }
        val addFragmentMethod = fragmentTransactionClass.findMethod {
            name = "add"
            paramTypes(fragmentClass, string)
        }
        val removeFragmentMethod = fragmentTransactionClass.findMethod {
            name = "remove"
            paramTypes(fragmentClass)
        }
        val commitNowMethod = fragmentTransactionClass.findMethod {
            name = "commitNowAllowingStateLoss"
            paramCount = 0
        }
        val lifecycleState = $$"androidx.lifecycle.Lifecycle$State".toClass
        val startedState = lifecycleState.getField("STARTED").get(null)
        val setMaxLifecycle = fragmentTransactionClass.findMethod {
            name = "setMaxLifecycle"
            paramTypes(fragmentClass, lifecycleState)
        }
        val getFragmentTagMethod = fragmentClass.findMethod {
            name = "getTag"
            paramCount = 0
        }
        val getFragmentViewMethod = fragmentClass.findMethod {
            name = "getView"
            paramCount = 0
        }
        val getParentFragmentMethod = fragmentClass.findMethod {
            name = "getParentFragment"
            paramCount = 0
        }
        val isHosted: (Any?) -> Boolean = { fragment ->
            isHostedInQzoneFrame(fragment) { current ->
                if (fragmentClass.isInstance(current)) {
                    getParentFragmentMethod.invoke(current)
                } else {
                    null
                }
            }
        }

        val multiTabChecker = multiTabFragmentClass?.let { requireMethod(MULTI_TAB_ENABLED) }
        val flagField = multiTabChecker?.parameterTypes?.single()?.let { flagType ->
            requireNotNull(flagType.declaringClass).findField {
                scope = declared
                type = flagType
                isStatic = true
                requireUnique = true
            }
        }
        val multiTabRefreshMethod = multiTabFragmentClass?.let { requireMethod(MULTI_TAB_REFRESH) }
        val multiTabPartField = multiTabFragmentClass?.findField {
            scope = declared
            type = multiTabRefreshMethod!!.declaringClass
            requireUnique = true
        }
        val basePartFragmentClass = "com.tencent.biz.richframework.part.BasePartFragment".toClass
        val multiTabCurrentFragmentMethod = multiTabFragmentClass?.findMethod {
            scope = declared
            paramCount = 0
            returnType = basePartFragmentClass
            requireUnique = true
        }
        val getPartManagerMethod = basePartFragmentClass.findMethod {
            name = "getPartManager"
            paramCount = 0
        }
        val onBackEventMethod = basePartFragmentClass.findMethod {
            name = "onBackEvent"
            paramCount = 0
            returnType = boolean
        }
        val broadcastMessageMethod = "com.tencent.biz.richframework.part.PartManager".toClass.findMethod {
            name = "broadcastMessage"
            paramTypes(string, obj)
        }

        val refreshHostedFragment: (Any) -> Unit = { fragment ->
            if (multiTabFragmentClass?.isInstance(fragment) == true) {
                multiTabRefreshMethod!!.invoke(multiTabPartField!!.get(fragment))
            } else {
                broadcastMessageMethod.invoke(getPartManagerMethod.invoke(fragment), SCROLL_TO_TOP_AND_REFRESH, null)
            }
        }

        val qzoneEnvInit = "com.qzone.app.QZoneRunInQQEnv".toClass.findMethod {
            name = "init"
            paramTypes(AppRuntime::class.java)
            returnType = boolean
        }
        val qzoneAccessibilityField = DexField(DexKitCache.cacheMap.getValue(ACCESSIBILITY_FIELD))
            .getFieldInstance(HookEnv.hostClassLoader, true).apply { isAccessible = true }
        val reeditInitMethod = requireMethod(REEDIT_INIT)

        qzoneFrameClass.findMethod {
            name = "initQzoneFrameFragment"
            paramCount = 0
        }.hookBefore { param ->
            if (!feedProEnabled()) return@hookBefore

            val frame = param.thisObject
            val activity = getActivity.invoke(frame) as? Activity ?: return@hookBefore
            val app = frameAppField.get(frame) as? AppRuntime ?: return@hookBefore
            val fragmentManager = mFragmentManagerField.get(frame) ?: return@hookBefore
            val container = mQzoneContainerField.get(frame) as? ViewGroup ?: return@hookBefore

            val accessibilityManager =
                activity.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
            qzoneAccessibilityField.setBoolean(null, accessibilityManager?.isEnabled == true)
            if (qzoneEnvInit.invoke(null, app) != true) {
                Log.w("ShowLebaStyleSetting: QZoneRunInQQEnv.init returned false, fallback to stock QzoneFrame")
                return@hookBefore
            }
            reeditInitMethod.invoke(null)

            val fragmentClassToCreate = if (multiTabChecker?.invoke(null, flagField!!.get(null)) == true) {
                multiTabFragmentClass
            } else {
                friendFeedProFragmentClass
            }
            ensureFragmentRemovedMethod.invoke(frame)
            val fragment = fragmentClassToCreate.getDeclaredConstructor().newInstance()
            hostedFeedProFragments[fragment] = true
            mFragmentField.set(frame, fragment)
            mIsShowOldQZoneFrameField.setBoolean(null, true)
            (mQzoneTitleContainerField.get(frame) as? View)?.visibility = View.GONE

            val transaction = beginTransactionMethod.invoke(fragmentManager)
            addFragmentMethod.invoke(transaction, fragment, QZONE_FRAME_FRAGMENT_TAG)
            setMaxLifecycle.invoke(transaction, fragment, startedState)
            commitNowMethod.invoke(transaction)

            val fragmentView = getFragmentViewMethod.invoke(fragment) as? View
            if (fragmentView != null) {
                (fragmentView.parent as? ViewGroup)?.removeView(fragmentView)
                container.addView(fragmentView)
            }
            param.result = null
        }

        qzoneFrameClass.findMethod {
            name = "ensureFragmentRemoved"
            paramCount = 0
        }.hookAfter { param ->
            val frame = param.thisObject
            val fragmentManager = mFragmentManagerField.get(frame) ?: return@hookAfter
            val fragments = (getFragmentsMethod.invoke(fragmentManager) as? List<*>)?.toList()
                ?: return@hookAfter
            val container = mQzoneContainerField.get(frame) as? ViewGroup
            var removedAny = false
            for (fragment in fragments) {
                if (fragment == null) continue
                val tag = getFragmentTagMethod.invoke(fragment) as? String
                if (!hostedFeedProFragments.containsKey(fragment) && tag != QZONE_FRAME_FRAGMENT_TAG) {
                    continue
                }
                val fragmentView = getFragmentViewMethod.invoke(fragment) as? View
                hostedFeedProFragments.remove(fragment)
                val transaction = beginTransactionMethod.invoke(fragmentManager)
                removeFragmentMethod.invoke(transaction, fragment)
                commitNowMethod.invoke(transaction)
                (fragmentView?.parent as? ViewGroup)?.removeView(fragmentView)
                removedAny = true
            }
            if (removedAny) {
                container?.removeAllViews()
            }
        }

        val qzoneEnvApiClass = "com.tencent.qzonehub.api.IQZoneEnvApi".toClass
        val onLeaveQZoneEnvMethod = qzoneEnvApiClass.findMethod {
            name = "onLeaveQZoneEnv"
            paramTypes(boolean, boolean)
        }
        val qzoneConfigClass = "common.config.service.QzoneConfig".toClass
        val qzoneConfigGetInstance = qzoneConfigClass.findMethod {
            name = "getInstance"
            paramCount = 0
        }
        val qzoneConfigGetInt = qzoneConfigClass.findMethod {
            name = "getConfig"
            paramTypes(string, string, int)
        }
        val immersiveSetStatusTextColor =
            "com.tencent.widget.immersive.ImmersiveUtils".toClass.findMethod {
                name = "setStatusTextColor"
                paramTypes(boolean, Window::class.java)
            }

        qzoneFrameClass.findMethod {
            name = "onSwitchOutofQzone"
            paramCount = 0
        }.hookBefore { param ->
            val frame = param.thisObject
            val fragment = mFragmentField.get(frame) ?: return@hookBefore
            if (!hostedFeedProFragments.containsKey(fragment)) return@hookBefore

            @Suppress("UNCHECKED_CAST")
            val api = QRoute.api(qzoneEnvApiClass as Class<QRouteApi>)
            onLeaveQZoneEnvMethod.invoke(api, false, true)
            val config = qzoneConfigGetInstance.invoke(null)
            val disableStatusRestore = qzoneConfigGetInt.invoke(
                config, "QZoneSetting", "disableChangeStatusColorOutQZone", 1,
            ) == 1
            if (!disableStatusRestore) {
                val window = (getActivity.invoke(frame) as Activity).window
                immersiveSetStatusTextColor.invoke(null, SimpleUIUtil.useDarkResource(), window)
            }
            dispatchSwitchStateMethod.invoke(frame, false)
            param.result = null
        }

        val friendFeedxApiClass = "com.qzone.reborn.api.IQZoneFriendFeedxApi".toClass
        val shouldRefreshMethod = friendFeedxApiClass.findMethod {
            name = "shouldRefresh"
            paramCount = 0
            returnType = boolean
        }
        val updateTitleStatus = requireMethod(TITLE_STATUS_BAR)
        val syncVisibleTitleStatus = {
            hostedTitleViews.keys.filterIsInstance<View>().filter { it.isShown }.forEach {
                updateTitleStatus.invoke(it)
            }
        }

        qzoneFrameClass.findMethod {
            name = "onSwitchToQzone"
            paramTypes(boolean)
        }.hookAfter { param ->
            val frame = param.thisObject
            val fragment = mFragmentField.get(frame) ?: return@hookAfter
            if (!hostedFeedProFragments.containsKey(fragment)) return@hookAfter

            @Suppress("UNCHECKED_CAST")
            val api = QRoute.api(friendFeedxApiClass as Class<QRouteApi>)
            if (shouldRefreshMethod.invoke(api) == true) refreshHostedFragment(fragment)
            val view = getFragmentViewMethod.invoke(fragment) as? View
            if (view?.isShown == true) syncVisibleTitleStatus() else view?.post { syncVisibleTitleStatus() }
        }

        qzoneFrameClass.findMethod {
            name = "onFrameTabClick"
            paramCount = 0
        }.hookAfter { param ->
            val fragment = mFragmentField.get(param.thisObject) ?: return@hookAfter
            if (!hostedFeedProFragments.containsKey(fragment)) return@hookAfter
            refreshHostedFragment(fragment)
        }

        qzoneFrameClass.findMethod {
            name = "notifyBackPressed"
            paramCount = 0
            returnType = boolean
        }.hookBefore { param ->
            val fragment = mFragmentField.get(param.thisObject) ?: return@hookBefore
            if (!hostedFeedProFragments.containsKey(fragment)) return@hookBefore

            var handled = basePartFragmentClass.isInstance(fragment) &&
                onBackEventMethod.invoke(fragment) == true
            if (!handled && multiTabFragmentClass?.isInstance(fragment) == true) {
                val currentSubFragment = multiTabCurrentFragmentMethod!!.invoke(fragment)
                if (currentSubFragment != null && basePartFragmentClass.isInstance(currentSubFragment)) {
                    handled = onBackEventMethod.invoke(currentSubFragment) == true
                }
            }
            if (handled) {
                param.result = true
            }
        }

        // 使用宿主真实的生命周期事务，子 Tab 随父 Fragment 一起暂停/恢复。
        val newResume = qzoneFrameClass.findField { name = "mEnableNewResume" }
        qzoneFrameClass.findMethod { name = "notifyCreate"; paramCount = 0 }.hookAfter { param ->
            val fragment = mFragmentField.get(param.thisObject) ?: return@hookAfter
            if (hostedFeedProFragments.containsKey(fragment)) {
                newResume.setBoolean(param.thisObject, true)
            }
        }

        isFeedPro.hookReplace { chain ->
            checkingFeedPro.set(true)
            try {
                chain.proceed()
            } finally {
                checkingFeedPro.remove()
            }
        }

        // QzoneFrame 重建主题页面；FeedPro 的独立 Activity 重开逻辑不适用于主页 Tab。
        friendFeedProFragmentClass.findMethod {
            name = "onPostThemeChanged"
            paramCount = 0
        }.hookBefore { param ->
            if (isHosted(param.thisObject)) param.result = null
        }

        installFeedProUiPolish(
            baseFeedProFragmentClass = baseFeedProFragmentClass,
            titlePartClass = titlePartClass,
            titleViewClass = titleViewClass,
            titleItemClass = titleItemClass,
            isHosted = isHosted,
        )
    }

    @SuppressLint("DiscouragedApi")
    private fun installFeedProUiPolish(
        baseFeedProFragmentClass: Class<*>,
        titlePartClass: Class<*>,
        titleViewClass: Class<*>,
        titleItemClass: Class<*>,
        isHosted: (Any?) -> Boolean,
    ) {
        val partClass = "com.tencent.biz.richframework.part.Part".toClass
        val getPartHostMethod = partClass.findMethod {
            name = "getPartHost"
            paramCount = 0
        }
        val getPartActivityMethod = partClass.findMethod {
            name = "getActivity"
            paramCount = 0
        }
        val getTitleMethod = titlePartClass.findMethod {
            scope = declared
            returnType = titleViewClass
            paramCount = 0
            requireUnique = true
        }
        val leftBtnField = titleViewClass.findField {
            scope = declared
            type = "com.qzone.reborn.feedpro.widget.title.QzoneFeedProTitleBtnV2".toClass
            requireUnique = true
        }
        val setDataMethod = "com.tencent.biz.richframework.widget.BaseWidgetView".toClass.findMethod {
            name = "setData"
            paramTypes(obj)
        }
        val titleItemCtor = titleItemClass.getDeclaredConstructor(
            Int::class.javaPrimitiveType, String::class.java, View.OnClickListener::class.java,
            View.OnLongClickListener::class.java, String::class.java, Boolean::class.javaPrimitiveType,
            Int::class.javaPrimitiveType, "kotlin.jvm.internal.DefaultConstructorMarker".toClass,
        )
        titlePartClass.findMethod {
            name = "onInitView"
            paramTypes(View::class.java)
        }.hookAfter { param ->
            val part = param.thisObject
            if (!isHosted(getPartHostMethod.invoke(part))) return@hookAfter

            val titleView = getTitleMethod.invoke(part) as? View ?: return@hookAfter
            hostedTitleViews[titleView] = true
            val leftBtn = leftBtnField.get(titleView) as? View ?: return@hookAfter
            val iconRes = titleView.resources.getIdentifier(
                "qui_list_select", "drawable", titleView.context.packageName,
            )
            check(iconRes != 0) { "Missing QQ style selector icon" }
            val clickListener = View.OnClickListener {
                val activity = getPartActivityMethod.invoke(part) as? QBaseActivity
                    ?: titleView.context as? QBaseActivity
                    ?: return@OnClickListener
                QRoute.api(ILebaUIStyleSettingApi::class.java).openStyleSetting(activity)
            }
            val titleItem = titleItemCtor.newInstance(
                iconRes, null, clickListener, null, STYLE_SETTING_CONTENT_DESC, false, 0x2a, null,
            )
            setDataMethod.invoke(leftBtn, titleItem)
            leftBtn.contentDescription = STYLE_SETTING_CONTENT_DESC
        }

        val getBlockPartMethod = baseFeedProFragmentClass.findMethod {
            name = "getBlockPart"
            paramCount = 0
        }
        val getBlockContainerMethod = getBlockPartMethod.returnType.findMethod {
            returnType = "com.qzone.reborn.base.QZoneBaseBlockContainer".toClass
            paramCount = 0
            requireUnique = true
        }
        val getRecyclerViewMethod = getBlockContainerMethod.returnType.findMethod {
            name = "getRecyclerView"
            paramCount = 0
        }

        baseFeedProFragmentClass.findMethod {
            name = "onViewCreatedAfterPartInit"
            paramTypes(View::class.java, Bundle::class.java)
        }.hookAfter { param ->
            val fragment = param.thisObject
            if (!isHosted(fragment)) return@hookAfter

            val blockPart = getBlockPartMethod.invoke(fragment) ?: return@hookAfter
            val blockContainer = getBlockContainerMethod.invoke(blockPart) ?: return@hookAfter
            val recyclerView = getRecyclerViewMethod.invoke(blockContainer) as? ViewGroup
                ?: return@hookAfter
            if (recyclerView.getTag(BOTTOM_PADDING_APPLIED_KEY) == true) return@hookAfter

            val bottomPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                BOTTOM_TAB_PADDING_DP,
                recyclerView.resources.displayMetrics,
            ).toInt()
            recyclerView.clipToPadding = false
            recyclerView.setPadding(
                recyclerView.paddingLeft,
                recyclerView.paddingTop,
                recyclerView.paddingRight,
                recyclerView.paddingBottom + bottomPx,
            )
            recyclerView.setTag(BOTTOM_PADDING_APPLIED_KEY, true)
        }

        "com.tencent.biz.richframework.part.ImmersivePartFragment".toClass.findMethod {
            name = "needAdjustImmersive"
            paramCount = 0
            returnType = boolean
        }.hookBefore { param ->
            if (isHosted(param.thisObject)) {
                param.result = false
            }
        }

        requireMethod(TITLE_STATUS_BAR).hookBefore { param ->
            val titleView = param.thisObject as? View ?: return@hookBefore
            if (hostedTitleViews.containsKey(titleView) && !titleView.isShown) {
                param.result = null
            }
        }
    }

    internal fun isHostedInQzoneFrame(
        fragment: Any?,
        parentProvider: (Any) -> Any?,
    ): Boolean {
        var current = fragment
        while (current != null) {
            if (hostedFeedProFragments.containsKey(current)) return true
            current = parentProvider(current)
        }
        return false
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

    internal fun registerHostedFragmentForTest(fragment: Any) {
        hostedFeedProFragments[fragment] = true
    }

    internal fun clearHostedFragmentsForTest() {
        hostedFeedProFragments.clear()
    }

    override fun getCacheKeys(): Set<String> =
        if (HookEnv.requireMinQQVersion(QQVersion.QQ_9_2_5)) {
            buildSet {
                addAll(listOf(
                    FEED_PRO_ENABLED, TITLE_STATUS_BAR, TITLE_ITEM, PUBLISH_RECEIVER,
                    TITLE_PART, ACCESSIBILITY_FIELD, REEDIT_INIT,
                ))
                if (HookEnv.requireMinQQVersion(QQVersion.QQ_9_2_85)) {
                    add(MULTI_TAB_ENABLED)
                    add(MULTI_TAB_REFRESH)
                }
            }
        } else {
            emptySet()
        }

    override fun execute(bridge: DexKitBridge, cache: MutableMap<String, String>, tracker: DexKitLookupTracker) {
        if (getCacheKeys().isEmpty()) return
        lookup(FEED_PRO_ENABLED, bridge, cache, tracker) {
            findMethod {
                matcher {
                    paramCount(0)
                    returnType("boolean")
                    usingEqStrings("QzoneFeedProABManager", "isFeedPro isFriendFeedTabMode")
                }
            }.single().descriptor
        }
        if (HookEnv.requireMinQQVersion(QQVersion.QQ_9_2_85)) {
            lookup(MULTI_TAB_ENABLED, bridge, cache, tracker) {
                findMethod {
                    matcher {
                        declaredClass("com.qzone.reborn.feedpro.activity.QzoneFriendFeedProActivity")
                        usingEqStrings("public_fragment_class", "mJumpSchema:")
                    }
                }.single().invokes.single { it.returnTypeName == "boolean" && it.paramCount == 1 }.descriptor
            }
            lookup(MULTI_TAB_REFRESH, bridge, cache, tracker) {
                findMethod {
                    searchPackages("com.qzone.reborn.feedpro.part")
                    matcher {
                        paramCount(0)
                        returnType("void")
                        usingEqStrings("SCROLL_TO_TOP_AND_REFRESH", "mViewPager")
                    }
                }.single().descriptor
            }
        }
        lookup(TITLE_STATUS_BAR, bridge, cache, tracker) {
            findMethod {
                matcher {
                    declaredClass("com.qzone.reborn.feedpro.widget.QzoneFriendFeedProTitle")
                    paramCount(0)
                    returnType("void")
                    usingEqStrings("null cannot be cast to non-null type android.app.Activity", "QzoneFriendFeedProTitle")
                }
            }.single().descriptor
        }
        lookup(TITLE_ITEM, bridge, cache, tracker) {
            findMethod {
                matcher {
                    declaredClass("com.qzone.reborn.feedpro.widget.QzoneFriendFeedProTitle")
                    paramCount(0)
                    returnType("com.qzone.reborn.feedpro.widget.title.QzoneFeedProTitleBtnV2")
                    invokeMethods {
                        add {
                            name = "<init>"
                            paramTypes(
                                "int", "java.lang.String", $$"android.view.View$OnClickListener",
                                $$"android.view.View$OnLongClickListener", "java.lang.String", "boolean",
                                "int", "kotlin.jvm.internal.DefaultConstructorMarker",
                            )
                        }
                    }
                }
            }.single().invokes.single { it.isConstructor && it.paramCount == 8 }.declaredClass!!.descriptor
        }
        lookup(PUBLISH_RECEIVER, bridge, cache, tracker) {
            findMethod {
                searchPackages("com.tencent.mobileqq.activity.leba")
                matcher {
                    name = "onReceive"
                    paramTypes("android.content.Context", "android.content.Intent")
                    returnType("void")
                    invokeMethods {
                        add {
                            declaredClass("cooperation.qzone.api.QzoneFragmentImpl")
                            name = "updatePublishBox"
                            paramTypes("android.content.Intent")
                        }
                    }
                }
            }.single().descriptor
        }
        lookup(TITLE_PART, bridge, cache, tracker) {
            findMethod {
                searchPackages("com.qzone.reborn.feedpro.part")
                matcher {
                    paramCount(0)
                    returnType("com.qzone.reborn.feedpro.widget.QzoneFriendFeedProTitle")
                }
            }.single().declaredClass!!.descriptor
        }
        val attachContext by lazy {
            bridge.findMethod {
                matcher {
                    declaredClass("com.qzone.reborn.feedx.fragment.QZoneFeedXOldFrameFragment")
                    name = "attachQQContext"
                    paramTypes("android.app.Activity", "mqq.app.AppRuntime")
                }
            }.single()
        }
        lookup(ACCESSIBILITY_FIELD, bridge, cache, tracker) {
            // 9.2.5 经 setter 写入，后续构建把同一写入内联到 attachQQContext。
            val write = attachContext.usingFields.singleOrNull {
                it.usingType == FieldUsingType.Write && it.field.typeName == "boolean"
            } ?: attachContext.invokes.single {
                it.paramTypeNames == listOf("boolean") && it.returnTypeName == "void"
            }.usingFields.single {
                it.usingType == FieldUsingType.Write && it.field.typeName == "boolean"
            }
            write.field.descriptor
        }
        lookup(REEDIT_INIT, bridge, cache, tracker) {
            attachContext.invokes.single {
                it.paramCount == 0 && it.returnTypeName == it.declaredClassName
            }.descriptor
        }
    }
}
