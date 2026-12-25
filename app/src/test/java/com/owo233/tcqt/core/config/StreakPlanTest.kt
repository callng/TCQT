package com.owo233.tcqt.core.config

import com.owo233.tcqt.host.service.StreakJournal
import com.owo233.tcqt.ui.settings.FeatureCatalog
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

class StreakPlanTest {
    private val plan = StreakPlan.parse("g:123456,f:u_test,g:123456", " hello\n  world ", "00:01")
    private val day = "20261213"
    private val fresh = StreakRecord(day, 0, StreakRecord.State.UNKNOWN)

    @Test
    fun manualTestOnlySendsToChosenRecipientAndReportsCallback() = runBlocking {
        val calls = mutableListOf<Pair<String, String>>()
        for ((code, hint) in listOf(0 to "成功", 17 to "错误码 17", null to "超时")) {
            val result = plan.testOnce("100", "f:u_test", { "100" }) { token, text ->
                suspend { calls.add(token to text); code }
            }
            assertTrue(hint in result)
        }
        assertEquals(List(3) { "f:u_test" to "hello world" }, calls)
    }

    @Test
    fun testBlocksUnlistedPeerAndAccountSwitchBeforeDispatch() = runBlocking {
        val unexpected: (String, String) -> suspend () -> Int? = { _, _ -> error("unexpected preparation") }
        assertTrue("重新选择" in plan.testOnce("100", "g:999999", { "100" }, unexpected))
        assertTrue("未发送" in plan.testOnce("100", "f:u_test", { "200" }, unexpected))
        var current = "100"
        val result = plan.testOnce("100", "g:123456", { current }) { _, _ ->
            current = "200"
            suspend { error("sent after account switch") }
        }
        assertTrue("未发送" in result)
    }

    @Test
    fun summarySeparatesPendingFailedAndUnknown() {
        val attempt = assertNotNull(fresh.reserve(day, 0))
        val records = listOf(fresh, attempt, attempt.finish(1, 0), attempt.finish(0, 0))
        assertEquals("已发送 1 · 待发送 1 · 失败 1 · 待核实 1", StreakJournal.statusText(records))
    }

    @Test
    fun everyWheelSelectionRoundTrips() {
        for (hour in 0..23) for (minute in 0..59) {
            val time = LocalTime.of(hour, minute)
            assertEquals(time, StreakPlan.parse("g:123456", "test", time.toString()).time)
        }
    }

    @Test
    fun pickerAndTextFieldsAreInGeneratedCatalog() {
        val item = FeatureCatalog.getAllFeatures().single { it.key == StreakPlan.KEY }
        assertEquals(listOf(StreakPlan.TARGETS, StreakPlan.MESSAGE, StreakPlan.TIME), item.textAreas.map { it.key })
        assertTrue(item.textAreas.first().isContactPicker)
        assertFalse(item.textAreas.any { it.key == StreakPlan.OWNER })
    }

    @Test
    fun savedContactsRoundTrip() {
        assertEquals(listOf("g:123456", "f:u_test"), plan.tokens)
        assertEquals("hello world", plan.message)
        assertEquals(plan, StreakPlan.parse(plan.targets.serialize(), plan.message, plan.time.toString()))
    }

    @Test
    fun rejectsAmbiguousTargetsAndInvalidInputs() {
        for (raw in listOf("u:123456", "unknown", "", "g:123456,f:123456")) {
            assertFailsWith<IllegalArgumentException> {
                StreakPlan.parse(raw, "abc", "00:01")
            }
        }
        for (time in listOf("24:00", "00:60", "12:00:00", "1:30")) {
            assertFailsWith<IllegalArgumentException> { StreakPlan.parse("f:u_test", "abc", time) }
        }
        for (text in listOf("  ", "x".repeat(121))) {
            assertFailsWith<IllegalArgumentException> { StreakPlan.parse("f:u_test", text, "13:02") }
        }
    }

    @Test
    fun coldStartAndAccountSwitch() {
        assertFalse(plan.due("100", "100", LocalTime.MIDNIGHT))
        assertTrue(plan.due("100", "100", LocalTime.of(0, 1)))
        assertTrue(plan.due("100", "100", LocalTime.NOON))
        assertFalse(plan.due("100", "200", LocalTime.NOON))
        assertFalse(plan.due("100", null, LocalTime.NOON))
        assertFalse(plan.due("", "", LocalTime.NOON))
    }

    @Test
    fun restartTimeoutAndSuccessDoNotRepeatUntilTomorrow() {
        val pending = assertNotNull(fresh.reserve(day, 0))
        for (record in listOf(pending, pending.finish(null, 1), pending.finish(0, 1))) {
            val restored = Json.decodeFromString<StreakRecord>(Json.encodeToString(record))
            assertNull(restored.reserve(day, 600_000))
            assertEquals(1, restored.reserve("20261214", 600_000)?.attempts)
        }
    }

    @Test
    fun onlyExplicitFailuresRetryAndOnlySixTimes() {
        var record = fresh
        repeat(6) { index ->
            val now = index * 300_000L
            record = assertNotNull(record.reserve(day, now)).finish(1, now)
            assertNull(record.reserve(day, now + 299_999))
        }
        assertEquals(6, record.attempts)
        assertNull(record.reserve(day, 1_800_000))
        assertEquals(1, record.reserve("20261214", 1_800_000)?.attempts)
    }
}
