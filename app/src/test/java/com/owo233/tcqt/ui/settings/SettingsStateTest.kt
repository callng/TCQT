package com.owo233.tcqt.ui.settings

import androidx.compose.foundation.text.input.clearText
import androidx.compose.ui.text.TextRange
import com.owo233.tcqt.core.action.ActionUiType
import com.owo233.tcqt.core.config.ConfigBackupManager.Result
import com.owo233.tcqt.ui.settings.model.CategoryDirectory
import com.owo233.tcqt.ui.settings.model.SettingFeature
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsStateTest {
    @Test fun `category counts only main switches and keeps navigation entries visible`() {
        val toggle = SettingFeature(
            "reply", "直接回复", "", 0, "通知", listOf("通知"), null, 0, ActionUiType.SWITCH,
            emptyList(), emptyList(), emptyList(),
        )
        val entry = toggle.copy(key = "channels", label = "通知渠道管理", order = 1, uiType = ActionUiType.ENTRY)
        val directory = CategoryDirectory(listOf(toggle, entry))

        val category = directory.categoriesAt("") { true }.single()
        assertEquals(1, category.totalFeatureCount)
        assertEquals(1, category.enabledCount)
        assertEquals(0, directory.categoriesAt("") { it == entry.key }.single().enabledCount)
        assertEquals(listOf(toggle, entry), directory.featuresAt("通知"))
    }

    @Test fun `directory indexes repeated names and hoists only a single matching leaf`() {
        fun entry(key: String, path: String, order: Int, label: String = key) = SettingFeature(
            key, label, "", order, path, path.split('/'), null, 0, ActionUiType.SWITCH,
            emptyList(), emptyList(), emptyList(),
        )
        val directory = CategoryDirectory(listOf(
            entry("other", "外观", 0),
            entry("quick", "聊天/快捷", 1, "快捷"),
            entry("normal", "聊天", 2),
            entry("nested", "聊天/聊天", 3),
            entry("another", "聊天/聊天", 4, "聊天"),
            entry("root", "根功能", 5, "根功能"),
        ))
        val enabled = mutableSetOf("quick", "nested")
        val root = directory.categoriesAt("", enabled::contains)
        assertEquals(listOf("聊天", "外观"), root.map { it.label })
        assertEquals(4, root.first().totalFeatureCount)
        assertEquals(2, root.first().enabledCount)
        enabled.add("normal")
        assertEquals(3, directory.categoriesAt("", enabled::contains).first().enabledCount)
        assertEquals("聊天/聊天", directory.categoriesAt("聊天", enabled::contains).single().fullPath)
        assertEquals(listOf("root"), directory.featuresAt("").map { it.key })
        assertEquals(listOf("quick", "normal"), directory.featuresAt("聊天").map { it.key })
        assertEquals(listOf("nested", "another"), directory.featuresAt("聊天/聊天").map { it.key })
    }

    @Test fun `history replaces the input while middle edits keep the selection`() {
        val search = SettingsSearchState({ "" }, {}, { throw it })
        search.enter(SettingsRoute())
        val field = checkNotNull(search.session).input
        search.update("消息")
        assertEquals(TextRange(2), field.selection)
        field.edit {
            replace(1, 1, "新")
            selection = TextRange(2)
        }
        assertEquals("消新息", search.query)
        assertEquals(TextRange(2), field.selection)
        field.clearText()
        assertEquals("", search.query)
        assertEquals(TextRange.Zero, field.selection)
    }

    @Test fun `transfer runs off caller thread and applies a restore once on the caller thread`() = runBlocking {
        val caller = Thread.currentThread()
        val restored = Result.Restored(1, mapOf("enabled" to true))
        val applied = mutableListOf<Map<String, Any>>()
        val transfer = SettingsTransfer(this) { values ->
            assertEquals(caller, Thread.currentThread())
            applied.add(values)
        }
        val job = checkNotNull(transfer.start {
            assertTrue(Thread.currentThread() !== caller)
            restored
        })
        assertTrue(transfer.busy)
        assertEquals(null, transfer.start { error("duplicate operation") })
        job.join()
        assertFalse(transfer.busy)
        assertEquals(listOf(restored.settings), applied)
        assertEquals(null, transfer.start { error("result still pending") })
        assertEquals(restored, transfer.takeResult())
        assertEquals(null, transfer.takeResult())
    }

    @Test fun `failed transfers and backup leave unsaved settings intact`() = runBlocking {
        val session = SettingsEditSession()
        session.reload(mapOf("text" to "original"))
        session.update("text", "draft")
        val transfer = SettingsTransfer(this, session::reload)
        for (outcome in listOf(Result.InvalidFile, Result.BackupFailed, Result.BackedUp)) {
            checkNotNull(transfer.start { outcome }).join()
            assertEquals(outcome, transfer.takeResult())
            assertEquals(1, session.changeCount)
            assertEquals("draft", session.string("text"))
        }
    }

    @Test fun `reverting a value removes its draft`() {
        val session = SettingsEditSession()
        session.reload(mapOf("enabled" to false, "count" to 2, "name" to "old"))
        session.update("enabled", true)
        session.update("count", 3)
        assertEquals(2, session.changeCount)
        session.update("count", 2)
        assertEquals(1, session.changeCount)
        assertTrue(session.boolean("enabled"))
        assertFailsWith<IllegalArgumentException> { session.update("name", 1) }
    }
    @Test fun `failed save retains drafts and successful save commits once`() {
        val session = SettingsEditSession()
        session.reload(mapOf("a" to 1, "b" to "old"))
        session.update("a", 2)
        session.update("b", "new")
        assertFailsWith<IllegalStateException> { session.save { error("storage unavailable") } }
        assertEquals(2, session.changeCount)
        var commits = 0
        session.save { assertEquals(mapOf("a" to 2, "b" to "new"), it); commits++ }
        session.save { commits++ }
        assertEquals(1, commits)
        assertEquals(0, session.changeCount)
        assertEquals("new", session.string("b"))
    }
    @Test fun `restore invalidates stale drafts`() {
        val session = SettingsEditSession()
        session.reload(mapOf("key" to 1))
        session.update("key", 2)
        session.reload(mapOf("key" to 3))
        assertEquals(0, session.changeCount)
        assertEquals(3, session.int("key"))
    }
    @Test fun `search history trims deduplicates bounds and records only saved edits`() {
        var encoded = "[]"
        val state = SettingsSearchState({ encoded }, { encoded = it }, { throw it })
        state.load()
        state.enter(SettingsRoute())
        state.update(" draft ")
        state.rememberEdit()
        assertTrue(state.history.isEmpty())
        state.commitQueries()
        assertEquals(listOf("draft"), state.history.toList())
        repeat(40) { state.add("word$it") }
        state.add(" word39 ")
        assertEquals(SettingsSearchState.MAX_HISTORY_SIZE, state.history.size)
        assertEquals("word39", state.history.first())
        state.exit()
        assertEquals("", state.query)
        assertFalse(state.active)
    }
    @Test fun `search leaves the directory in place and retains the outgoing results only for the fade`() {
        val directory = SettingsRoute(key = "chat")
        val search = SettingsSearchState({ "[]" }, {}, { throw it })
        search.enter(directory)
        search.update("复读")
        val outgoing = checkNotNull(search.session)
        outgoing.initialFocusPending = false
        assertEquals(directory, outgoing.owner)
        search.exit()
        assertEquals("", search.query)
        assertEquals("复读", outgoing.query)
        search.enter(directory)
        assertEquals("", search.query)
        assertTrue(checkNotNull(search.session).initialFocusPending)
    }
    @Test fun `search ranks exact then title then description with Unicode matching`() {
        val entries = listOf(
            FeatureSearch.Entry("desc", "other", "复读", 1),
            FeatureSearch.Entry("partial", "消息复读", "", 0),
            FeatureSearch.Entry("exact", "复读", "", 0),
            FeatureSearch.Entry("unmatched", "nothing", "", 0),
        )
        assertEquals(listOf("exact", "desc", "partial"), FeatureSearch.rank(entries, " 复读 "))
        assertTrue(FeatureSearch.rank(entries, " ").isEmpty())
    }
    @Test fun `picker cancellation and invalid keys never start an import`() = runBlocking {
        var applied = 0
        val importer = PngImportCoordinator<String>(this, { it == "icon" }, { it }, { _, _ -> applied++ }, {}, { throw it })
        assertFalse(importer.select("unknown"))
        assertTrue(importer.select("icon"))
        assertFalse(importer.select("icon"))
        importer.receive(null)
        assertEquals(0, applied)
        assertFalse(importer.isImporting)
    }
    @Test fun `cancelled import cannot overwrite a new selection`() = runBlocking(Dispatchers.Unconfined) {
        val first = CompletableDeferred<String>()
        val applied = mutableListOf<String>()
        val busy = mutableListOf<Boolean>()
        val importer = PngImportCoordinator<String>(this, { true }, { if (it == "first") first.await() else it },
            { _, value -> applied += value }, { busy += it }, { throw it })
        importer.select("icon"); importer.receive("first")
        assertTrue(importer.isImporting)
        importer.cancel()
        importer.select("icon"); importer.receive("second")
        first.complete("late")
        yield()
        assertEquals(listOf("second"), applied)
        assertFalse(importer.isImporting)
        assertEquals(false, busy.last())
    }
    @Test fun `failed image reads release import state and preserve the draft`() = runBlocking(Dispatchers.Unconfined) {
        var failures = 0
        var applied = false
        val importer = PngImportCoordinator<String>(this, { true }, { error("invalid PNG") },
            { _, _ -> applied = true }, {}, { failures++ })
        importer.select("icon"); importer.receive("bad")
        yield()
        assertEquals(1, failures)
        assertFalse(applied)
        assertFalse(importer.isImporting)
    }
}
