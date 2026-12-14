package com.owo233.tcqt.core.config

import com.owo233.tcqt.core.config.TCQTSetting.Setting
import com.owo233.tcqt.core.config.TCQTSetting.SettingType
import com.owo233.tcqt.features.appearance.ChatGroups
import com.owo233.tcqt.features.chat.RepeatMessage
import com.owo233.tcqt.features.chat.ShowMsgInfo
import com.owo233.tcqt.features.message.MsgAntiRecall
import kotlinx.serialization.json.Json
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ConfigRestorePlanTest {
    private val schema = mapOf(
        "enabled" to Setting("enabled", SettingType.BOOLEAN, false),
        "mask" to Setting("mask", SettingType.INT_MULTI, 0),
    )
    private fun backup(items: String, version: Int = 1) =
        """{"marker":"TCQT_CONFIG_BACKUP","version":$version,"settings":[$items]}"""
    private val enabled = """{"key":"enabled","type":"BOOLEAN","value":"true"}"""

    @Test fun restoredSnapshotIncludesDefaultsAndExcludesLocalMetadata() {
        val definitions = schema + ("text" to Setting("text", SettingType.STRING, "default"))
        val plan = ConfigRestorePlan.decode(backup(enabled), definitions)
        val restored = TCQTSetting.snapshot(definitions, plan.values)
        assertEquals(mapOf<String, Any>("enabled" to true, "mask" to 0, "text" to "default"), restored)
        val stored = mapOf("backup_directory_uri" to "local", "text" to "  hello  ", "mask" to 7)
        assertEquals(mapOf<String, Any>("enabled" to false, "text" to "  hello  ", "mask" to 7),
            TCQTSetting.snapshot(definitions, stored))
    }

    @Test fun validatesStructuredStringsUsingRegisteredFeatureDefinitionsBeforeCommitting() {
        val definitions = mutableMapOf<String, Setting<out Any>>()
        listOf(ChatGroups, MsgAntiRecall, ShowMsgInfo, RepeatMessage).forEach {
            SettingsRegistry.registerInto(it, definitions)
        }
        fun decode(key: String, value: String): ConfigRestorePlan {
            val item = Json.encodeToString(mapOf("key" to key, "type" to "STRING", "value" to value))
            return ConfigRestorePlan.decode(backup("$enabled,$item"), definitions + schema)
        }
        val invalid = listOf(
            "chat_groups.config" to "{",
            "chat_groups.config" to """{"accountz":{}}""",
            "chat_groups.config" to """{"orders":{"a":["all","all"]}}""",
            "msg_anti_recall.targets" to """{"groups":[{"groupCode":"bad"}]}""",
            "msg_anti_recall.targets" to "g:100,f:",
            "msg_anti_recall.targets" to "{broken",
            "msg_anti_recall.targets" to """{"unrecognized":[]}""",
            "repeat_message.icon" to "not a png",
            "repeat_message.icon" to "bm90IGEgcG5n",
            "show_msg_info.text_color" to "#xyz",
        )
        invalid.forEach { (key, value) ->
            assertFailsWith<IllegalArgumentException>(key) { decode(key, value) }
        }
        val valid = listOf(
            "chat_groups.config" to """{"accounts":{"a":[{"id":"custom:1","name":"学习"}]}}""",
            "chat_groups.config" to "{}",
            "msg_anti_recall.targets" to "g:100,f:u_test",
            "msg_anti_recall.targets" to """{"friends":[{"uid":"u_test"}],"future":true}""",
            "msg_anti_recall.targets" to ContactTargetSelection.parse("g:100").serialize(),
            "repeat_message.icon" to "",
            "show_msg_info.text_color" to "#ABCDEF",
            "show_msg_info.format" to "{free text",
        )
        valid.forEach { (key, value) -> assertEquals(value, decode(key, value).values[key], key) }
    }

    @Test fun rejectsMalformedBackupsBeforeWriting() {
        val bad = listOf("{}", "[]", "{", backup(enabled, 0),
            backup(enabled.replace("true", "invalid")),
            backup(enabled.replace("BOOLEAN", "STRING")),
            backup("$enabled,$enabled"), backup(enabled.replace("BOOLEAN", "FUTURE")))
        bad.forEach { assertFailsWith<IllegalArgumentException> { ConfigRestorePlan.decode(it, schema) } }
        assertFailsWith<ConfigRestorePlan.VersionMismatch> { ConfigRestorePlan.decode(backup(enabled, 2), schema) }
    }

    @Test fun unknownOnlyBackupCannotEraseSettings() {
        assertFailsWith<IllegalArgumentException> {
            ConfigRestorePlan.decode(backup(enabled.replace("enabled", "future")), schema)
        }
        assertEquals(mapOf("enabled" to true), ConfigRestorePlan.decode(
            backup("$enabled,${enabled.replace("enabled", "future")}"), schema).values)
    }

    @Test fun validatesIntegerCompatibilityAndOverflow() {
        val item = """{"key":"mask","type":"INT","value":"7"}"""
        assertEquals(mapOf("mask" to 7), ConfigRestorePlan.decode(backup(item), schema).values)
        assertFailsWith<IllegalArgumentException> {
            ConfigRestorePlan.decode(backup(item.replace("7", "2147483648")), schema)
        }
    }

    @Test fun replacementPreservesLocalMetadataAndFailurePreservesAllValues() {
        val directory = Files.createTempDirectory("tcqt-restore").toFile()
        var data: Map<String, Any> = mapOf("enabled" to false, "mask" to 3, "backup_directory_uri" to "local")
        var fail = true
        val store = SettingsStore(directory, "test") { object : SettingsBackend {
            override fun read() = data
            override fun replace(values: Map<String, Any>) { check(!fail); data = values.toMap() }
            override fun close() = Unit
        } }
        try {
            val plan = ConfigRestorePlan.decode(backup(enabled), schema)
            assertFailsWith<IllegalStateException> { plan.applyTo(store) }
            assertEquals(mapOf("enabled" to false, "mask" to 3, "backup_directory_uri" to "local"), store.all())
            fail = false
            plan.applyTo(store)
            assertEquals(mapOf("enabled" to true, "backup_directory_uri" to "local"), store.all())
            ConfigRestorePlan.decode(backup(""), schema).applyTo(store)
            assertEquals(mapOf("backup_directory_uri" to "local"), store.all())
        } finally { directory.deleteRecursively() }
    }

    @Test fun limitsInputBeforeDecoding() {
        assertFailsWith<IllegalArgumentException> {
            ConfigRestorePlan.read(ByteArray(ConfigRestorePlan.MAX_BYTES + 1).inputStream())
        }
    }
}
