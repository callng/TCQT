package com.owo233.tcqt.features.cleanup

import com.owo233.tcqt.annotations.RegisterAction
import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.dexkit.DexKitTask
import com.owo233.tcqt.core.env.QQVersion
import com.owo233.tcqt.core.hook.doNothing
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.base.BaseMatcher

@RegisterAction
object HideGroupFileAD : Feature(
    key = "hide_group_file_ad",
    name = "隐藏群文件广告",
    desc = "隐藏群文件页面中的底部浮层和更多推荐广告。",
    requires = Requires(host = Requires.Host.QQOnly, minQQVersion = QQVersion.QQ_9_3_75),
), DexKitTask {

    override fun install() {
        requireMethod(ON_FILE_LIST_LOADED).doNothing()
    }

    override fun getQueryMap(): Map<String, BaseMatcher> = mapOf(
        ON_FILE_LIST_LOADED to FindMethod().apply {
            searchPackages("group_file.group_file_home_modern.component.ad")
            matcher {
                paramTypes("int")
                returnType("void")
                usingEqStrings("onFileListLoaded fileCount=", "gf.home.GROUP_FILE_AD.VM")
            }
        }
    )

    private const val ON_FILE_LIST_LOADED = "group_file_ad_on_file_list_loaded"
}
