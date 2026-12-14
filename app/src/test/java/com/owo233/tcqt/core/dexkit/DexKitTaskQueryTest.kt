package com.owo233.tcqt.core.dexkit

import com.owo233.tcqt.api.Feature
import com.owo233.tcqt.api.Requires
import com.owo233.tcqt.core.action.ActionDescriptor
import com.owo233.tcqt.core.action.ActionPriority
import com.owo233.tcqt.core.action.ActionProcess
import com.owo233.tcqt.core.action.ActionRegistry
import org.luckypray.dexkit.query.FindClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DexKitTaskQueryTest {
    private object MainTask : Feature(key = "main_task", name = "主进程任务"), DexKitTask {
        var builds = 0
        override fun install() = Unit
        override fun getQueryMap() = mapOf("main" to FindClass()).also { builds++ }
    }

    private object MsfTask : Feature(key = "msf_task", name = "消息进程任务"), DexKitTask {
        override fun install() = Unit
        override fun getCacheKeys() = setOf("msf")
    }

    private val descriptors = listOf(
        ActionDescriptor(MainTask::class.java, setOf(ActionProcess.MAIN), ActionPriority.EARLY),
        ActionDescriptor(MsfTask::class.java, setOf(ActionProcess.MSF), ActionPriority.EARLY),
    )
    private val cache = mapOf("main" to "LMain;", "msf" to "LMsf;")

    @Test
    fun startupCollectsKeysOnceInMainAndSkipsUnrelatedTasksInOtherProcesses() {
        MainTask.builds = 0
        val msf = DexKitFinder.planStartup(ActionProcess.MSF, descriptors, cache, true, true)
        ActionRegistry.buildPlan(ActionProcess.MSF, msf.skippedActions)
        assertEquals(0, MainTask.builds)
        assertTrue(msf.skippedActions.isEmpty())
        assertFalse(msf.needsFind)

        val main = DexKitFinder.planStartup(ActionProcess.MAIN, descriptors, cache, true, true)
        ActionRegistry.buildPlan(ActionProcess.MAIN, main.skippedActions)
        assertEquals(1, MainTask.builds)
        assertTrue(main.skippedActions.isEmpty())
        assertFalse(main.needsFind)
    }

    @Test
    fun mainScansMissingAndObsoleteKeysButDoesNotRescanKnownFailures() {
        val missing = DexKitFinder.planStartup(ActionProcess.MAIN, descriptors, cache - "msf", true, true)
        assertTrue(missing.needsFind)
        val msf = DexKitFinder.planStartup(ActionProcess.MSF, descriptors, emptyMap(), false, false)
        assertFalse(msf.needsFind)
        assertEquals(setOf<Class<*>>(MsfTask::class.java), msf.skippedActions)

        val stale = DexKitFinder.planStartup(ActionProcess.MAIN, descriptors, cache + ("old" to ""), true, true)
        assertTrue(stale.needsFind)
        val failed = DexKitFinder.planStartup(ActionProcess.MAIN, descriptors, cache + ("main" to ""), true, true)
        assertEquals(setOf<Class<*>>(MainTask::class.java), failed.skippedActions)
        assertFalse(failed.needsFind)
    }

    @Test
    fun moduleChangeReusesDescriptorsUntilRescanButHostChangeBlocksThem() {
        val module = DexKitFinder.planStartup(ActionProcess.MAIN, descriptors, cache, true, false)
        assertTrue(module.needsFind)
        assertTrue(module.skippedActions.isEmpty())
        val host = DexKitFinder.planStartup(ActionProcess.MAIN, descriptors, cache, false, false)
        assertTrue(host.needsFind)
        assertTrue(MainTask::class.java in host.skippedActions)
    }

    @Test
    fun unavailableFeaturesAreSkippedBeforeCollectingTheirKeysOrQueries() {
        val unavailable = object : Feature(
            key = "unavailable",
            name = "不支持当前宿主的功能",
            requires = Requires(extraCondition = { false }),
        ), DexKitTask {
            override fun install() = Unit
            override fun getCacheKeys(): Nothing = error("Unavailable keys must not be collected")
            override fun getQueryMap(): Nothing = error("Unavailable queries must not be built")
        }

        assertTrue(selectDexKitTasks(listOf(unavailable)).isEmpty())
    }

    @Test
    fun sharedKeysKeepOnlyAvailableOwnersAndIgnoreTheEnableSwitch() {
        val unavailable = object : Feature(
            key = "unavailable",
            name = "不支持的功能",
            requires = Requires(extraCondition = { false }),
        ), DexKitTask {
            override fun install() = Unit
            override fun getCacheKeys() = setOf("shared", "unavailableOnly")
        }
        val available = object : Feature(
            key = "available",
            name = "支持但未启用的功能",
            defaultEnabled = false,
        ), DexKitTask {
            override fun install() = Unit
            override fun canRun(): Nothing = error("Scan eligibility must not check the switch")
            override fun getCacheKeys() = setOf("shared")
        }

        val selected = selectDexKitTasks(listOf(unavailable, available))
        assertEquals(listOf(available), selected.keys.toList())
        assertEquals(setOf("shared"), selected.getValue(available))
    }

    @Test
    fun featureRequirementsAreReevaluatedOnEachSelection() {
        var allowed = false
        val task = object : Feature(
            key = "conditional",
            name = "条件功能",
            requires = Requires(extraCondition = { allowed }),
        ), DexKitTask {
            override fun install() = Unit
            override fun getCacheKeys() = setOf("conditional")
        }

        assertTrue(selectDexKitTasks(listOf(task)).isEmpty())
        allowed = true
        assertEquals(listOf(task), selectDexKitTasks(listOf(task)).keys.toList())
        allowed = false
        assertTrue(selectDexKitTasks(listOf(task)).isEmpty())
    }

    @Test
    fun onlyKeysDeclaredForCurrentHostAreQueried() {
        val task = object : DexKitTask {
            override fun getQueryMap() = mapOf("current" to FindClass(), "legacy" to FindClass())
            override fun getCacheKeys() = setOf("current")
        }
        assertEquals(setOf("current"), task.activeQueries().keys)
    }

    @Test
    fun hostWithNoDexKitDependenciesDoesNotBuildOrExecuteLegacyQueries() {
        val task = object : DexKitTask {
            override fun getCacheKeys() = emptySet<String>()
            override fun getQueryMap(): Nothing = error("Legacy queries must not be built for this host")
        }
        assertTrue(task.activeQueries().isEmpty())
    }

    @Test
    fun defaultTasksStillUseTheirEntireDeclaredQueryMap() {
        val task = object : DexKitTask {
            override fun getQueryMap() = mapOf("one" to FindClass(), "two" to FindClass())
        }
        assertEquals(setOf("one", "two"), task.activeQueries().keys)
    }
}
