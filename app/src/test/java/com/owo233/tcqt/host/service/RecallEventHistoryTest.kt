package com.owo233.tcqt.host.service

import com.owo233.tcqt.core.config.SettingsBackend
import com.owo233.tcqt.core.config.SettingsStore
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecallEventHistoryTest {
    private val key = RecallManager.MessageKey("u_self", 1, "u_peer", 3920)
    @get:Rule val folder = TemporaryFolder()
    private var stored = mapOf<String, Any>("messages" to Json.encodeToString(listOf(key)))
    private var failWrite = false

    private fun owner() = StoredRecallHistory(SettingsStore(folder.root, "RecalledMessages") {
        object : SettingsBackend {
            override fun read() = stored
            override fun replace(values: Map<String, Any>) {
                check(!failWrite)
                stored = values
            }
            override fun close() = Unit
        }
    })

    @Test
    fun independentOwnersSeeLegacyMessagesAdditionsAndRemovals() {
        val main = owner()
        val msf = owner()
        val first = key.copy(msgSeq = 101)
        val second = key.copy(msgSeq = 102)
        assertTrue(main.containsAny(setOf(key)))
        assertFalse(msf.containsAny(setOf(first)))
        assertTrue(main.add(first))
        assertTrue(msf.containsAny(setOf(first)))
        assertTrue(msf.add(second))
        assertFalse(main.add(second))
        assertTrue(main.remove(key))
        assertFalse(msf.containsAny(setOf(key)))
        assertEquals(listOf(first, second), Json.decodeFromString<List<RecallManager.MessageKey>>(stored["messages"] as String))
        assertFalse(owner().add(first))
    }

    @Test
    fun failedCommitCanBeRetriedByTheSameOwner() {
        val history = owner()
        val added = key.copy(msgSeq = 42)
        failWrite = true
        assertFailsWith<IllegalStateException> { history.add(added) }
        assertFalse(history.containsAny(setOf(added)))
        failWrite = false
        assertTrue(history.add(added))
        assertTrue(owner().containsAny(setOf(added)))
    }

    @Test
    fun simultaneousOwnersOnlyClaimAnEventOnceAndKeepTheNewest2048() {
        val messages = (1L..2048L).map { key.copy(msgSeq = it) }
        stored = mapOf("messages" to Json.encodeToString(messages))
        val owners = listOf(owner(), owner())
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(2)
        try {
            val claims = owners.map { history -> pool.submit(Callable { start.await(); history.add(key) }) }
            start.countDown()
            assertEquals(1, claims.count { it.get(5, TimeUnit.SECONDS) })
            val saved = Json.decodeFromString<List<RecallManager.MessageKey>>(stored["messages"] as String)
            assertEquals(messages.drop(1) + key, saved)
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun refreshCannotLaunchSecondLookupWhileFirstGrayTipIsPending() {
        val history = RecallEventHistory<RecallManager.MessageKey>(2048)
        var pendingLookups = 0
        // This claim happens before the async query, not after its callback.
        if (history.add(key)) pendingLookups++
        repeat(20) { if (history.add(key)) pendingLookups++ }
        assertEquals(1, pendingLookups)
    }

    @Test
    fun rememberedRecallSuppressesReplayAfterSerializationAndRestart() {
        val before = RecallEventHistory<RecallManager.MessageKey>(2048)
        before.add(key)
        // Same JSON representation and identity used by RecallManager's existing FastKV data.
        val stored = Json.encodeToString(before.snapshot())
        val after = RecallEventHistory<RecallManager.MessageKey>(2048)
        after.restore(Json.decodeFromString<List<RecallManager.MessageKey>>(stored))
        assertFalse(after.add(key))
        assertTrue(after.containsAny(setOf(key)))
    }

    @Test
    fun allowingOwnRecallOnlyRemovesThatAccountAndMessageProtection() {
        val history = RecallEventHistory<RecallManager.MessageKey>(2048)
        val otherAccount = key.copy(account = "u_other")
        val otherMessage = key.copy(msgSeq = 3921)
        listOf(key, otherAccount, otherMessage).forEach { history.add(it) }
        assertTrue(history.remove(key))
        assertFalse(history.remove(key))
        assertEquals(listOf(otherAccount, otherMessage), history.snapshot())
    }

    @Test
    fun simultaneousLiveAndSyncCallbacksClaimExactlyOnce() {
        val history = RecallEventHistory<RecallManager.MessageKey>(2048)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(4)
        try {
            val futures = (1..40).map {
                pool.submit(Callable { start.await(); history.add(key) })
            }
            start.countDown()
            assertEquals(1, futures.count { it.get(5, TimeUnit.SECONDS) })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun distinctMessagesAccountsPeersAndChatTypesAreIndependent() {
        val history = RecallEventHistory<RecallManager.MessageKey>(2048)
        listOf(key, key.copy(msgSeq = 3921), key.copy(account = "u_other"),
            key.copy(peerId = "u_other"), key.copy(chatType = 2)
        ).forEach { assertTrue(history.add(it)) }
        assertEquals(5, history.snapshot().size)
    }

    @Test
    fun replayDoesNotRefreshAgeOrDisplaceOtherRetainedMarkers() {
        val history = RecallEventHistory<RecallManager.MessageKey>(2)
        val second = key.copy(msgSeq = 3921)
        val third = key.copy(msgSeq = 3922)
        history.add(key)
        history.add(second)
        assertFalse(history.add(key))
        history.add(third)
        assertEquals(listOf(second, third), history.snapshot())
        assertFalse(history.containsAny(setOf(key)))
    }
}
