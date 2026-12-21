package com.owo233.tcqt.loader.validation

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Looper
import com.owo233.tcqt.core.action.ActionProcess
import com.owo233.tcqt.core.dexkit.DexKitCache
import com.owo233.tcqt.core.dexkit.DexKitLookupTracker
import com.owo233.tcqt.core.env.HookEnv
import com.owo233.tcqt.core.env.HybridClassLoader
import com.owo233.tcqt.core.hook.HookEngineManager
import com.owo233.tcqt.core.hook.HookParam
import com.owo233.tcqt.core.hook.IHookEngine
import com.owo233.tcqt.core.hook.Unhook
import com.owo233.tcqt.features.appearance.ShowLebaStyleSetting
import dalvik.system.PathClassLoader
import org.json.JSONArray
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import java.lang.reflect.Member
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import kotlin.system.exitProcess

/** Runs the production query and install paths in an isolated app_process with a QQ DEX fixture. */
object LebaFeedProCompatibilityMain {
    @SuppressLint("UnsafeDynamicallyLoadedCode", "DuplicateCreateDexKit")
    @JvmStatic
    fun main(args: Array<String>) {
        try {
            require(args.size == 3) { "Expected library, QQ fixture and manifest versionCode" }
            println("phase=load-library")
            System.load(args[0])
            @Suppress("DEPRECATION")
            if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
            val hostLoader = PathClassLoader(args[1], ClassLoader.getSystemClassLoader().parent)
            HybridClassLoader.setHostClassLoader(hostLoader)
            HybridClassLoader.inject(javaClass.classLoader!!)
            HookEnv.setHostClassLoader(hostLoader)
            HookEnv.setHostAppPackageName(HookEnv.QQ_PACKAGE)
            HookEnv.setVersionCode(args[2].toLong())
            val cache = linkedMapOf<String, String>()
            val tracker = DexKitLookupTracker()
            println("phase=query")
            DexKitBridge.create(args[1]).use { bridge ->
                ShowLebaStyleSetting.execute(bridge, cache, tracker)
            }
            check(cache.keys == ShowLebaStyleSetting.getCacheKeys())
            check(cache.keys.all(tracker::isSucceeded)) { "Unresolved queries: $cache" }
            val hasMultiTab = cache.containsKey("leba_feed_pro_multi_tab_enabled")
            check(cache.size == if (hasMultiTab) 9 else 7)
            DexKitCache::class.java.getDeclaredField("cacheMap").apply { isAccessible = true }.set(null, cache)
            val hooks = mutableListOf<Member>()
            val beforeCallbacks = linkedMapOf<Member, (HookParam) -> Unit>()
            println("phase=install")
            HookEngineManager.engine = Proxy.newProxyInstance(
                IHookEngine::class.java.classLoader, arrayOf(IHookEngine::class.java),
            ) { _, method, values ->
                check(method.name in setOf("hookBefore", "hookAfter", "hookReplace"))
                hooks += values[0] as Member
                if (method.name == "hookBefore") {
                    @Suppress("UNCHECKED_CAST")
                    val callback = values[2] as (HookParam) -> Unit
                    beforeCallbacks[values[0] as Member] = callback
                }
                println("registered=${(values[0] as Member).name}")
                Unhook { }
            } as IHookEngine
            ShowLebaStyleSetting.onRun(Application(), ActionProcess.MAIN)
            check(hooks.size == 18) { "Expected the complete FeedPro adapter: $hooks" }
            check(hooks.any { it.name == "initQzoneFrameFragment" })
            check(hooks.any { it.name == "onSwitchOutofQzone" })
            check(hooks.any { it.name == "needAdjustImmersive" })
            val publishReceiver = hooks.single { it.name == "onReceive" } as Method
            val onReceive = beforeCallbacks.getValue(publishReceiver)
            val frameClass = hostLoader.loadClass("com.tencent.mobileqq.activity.leba.QzoneFrame")
            val unsafeClass = Class.forName("sun.misc.Unsafe")
            val unsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
            val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
            // Skip QQ constructors: exercise the actual receiver and callback without starting QQ services.
            val frame = allocate.invoke(unsafe, frameClass)
            val receiver = publishReceiver.declaringClass.getDeclaredConstructor(frameClass)
                .apply { isAccessible = true }.newInstance(frame)
            val fragmentField = frameClass.getDeclaredField("mFragment").apply { isAccessible = true }
            val intent = Intent("qzone_publish_queue_notify")
            val suppressedFragments = mutableListOf<String>()
            val fragmentNames = buildList {
                add("QzoneFriendFeedProFragment")
                if (hasMultiTab) add("QzoneFriendFeedProMultiTabFragment")
            }
            for (name in fragmentNames) {
                val fragment = allocate.invoke(unsafe, hostLoader.loadClass("com.qzone.reborn.feedpro.fragment.$name"))
                fragmentField.set(frame, fragment)
                var reproduced = false
                try {
                    publishReceiver.invoke(receiver, null, intent)
                } catch (failure: InvocationTargetException) {
                    check(failure.cause is ClassCastException) { "Unexpected failure: $failure" }
                    reproduced = true
                }
                check(reproduced) { "Original receiver must reproduce the reported cast failure" }
                ShowLebaStyleSetting.registerHostedFragmentForTest(fragment)
                val param = BroadcastParam(publishReceiver, receiver, intent)
                onReceive(param)
                check(param.intercepted && param.result == null) { "Hosted receiver was not intercepted" }
                suppressedFragments += name
                ShowLebaStyleSetting.clearHostedFragmentsForTest()
            }
            val legacyFragment = allocate.invoke(
                unsafe, hostLoader.loadClass("com.qzone.reborn.feedx.fragment.QZoneFeedXOldFrameFragment"),
            )
            fragmentField.set(frame, legacyFragment)
            check(!BroadcastParam(publishReceiver, receiver, intent).also(onReceive).intercepted)
            fragmentField.set(frame, null)
            check(!BroadcastParam(publishReceiver, receiver, intent).also(onReceive).intercepted)
            publishReceiver.invoke(receiver, null, intent)
            val feedProReceiver = hostLoader.loadClass(
                "com.qzone.reborn.feedpro.part.QzoneFriendFeedProTitlePart\$registerPublishBroadcast\$1",
            ).getDeclaredMethod("onReceive", Context::class.java, Intent::class.java)
            check(feedProReceiver !in hooks) { "FeedPro must retain its own publish-queue receiver" }
            println(JSONObject().put("queries", JSONObject(cache as Map<*, *>))
                .put("versionCode", args[2].toLong()).put("hasMultiTab", hasMultiTab)
                .put("broadcastRegression", JSONObject().put("originalCastReproduced", true)
                    .put("hostedSuppressed", JSONArray(suppressedFragments))
                    .put("legacyAndNullPreserved", true).put("feedProReceiverUntouched", true))
                .put("hooks", JSONArray(hooks.map(Member::toString))).put("passed", true))
            exitProcess(0)
        } catch (failure: Throwable) {
            failure.printStackTrace()
            exitProcess(1)
        }
    }

    private class BroadcastParam(
        override val method: Member,
        override val thisObject: Any,
        intent: Intent,
    ) : HookParam {
        override var args: Array<Any?> = arrayOf(null, intent)
        override var throwable: Throwable? = null
        var intercepted = false
            private set
        override var result: Any? = null
            set(value) {
                field = value
                intercepted = true
            }
    }
}
