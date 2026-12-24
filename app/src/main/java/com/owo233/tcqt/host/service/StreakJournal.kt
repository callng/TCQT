package com.owo233.tcqt.host.service

import com.owo233.tcqt.core.config.ContactTargetSelection
import com.owo233.tcqt.core.config.SettingsStore
import com.owo233.tcqt.core.config.StreakRecord
import com.owo233.tcqt.core.env.HookEnv
import kotlinx.serialization.json.Json
import mqq.app.MobileQQ
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

internal object StreakJournal {
    private val store by lazy {
        SettingsStore(File(HookEnv.moduleDataPath, "auto_streak"), "daily")
    }

    // Unlike QQInterfaces.appRuntime, never block the settings thread while QQ is logging in.
    fun account(): String? = runCatching {
        MobileQQ.getMobileQQ().peekAppRuntime()?.takeIf { it.isLogin }
            ?.currentAccountUin?.takeIf { it.isNotBlank() && it != "0" }
    }.getOrNull()

    fun day(): String = LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)

    fun summary(owner: String, raw: String): String {
        if (owner.isEmpty()) return "启用并保存后绑定当前账号"
        val prefix = "账号尾号 ${owner.takeLast(4)}"
        if (account() != owner) return "$prefix · 当前账号不符，已暂停"
        val targets = ContactTargetSelection.parse(raw)
        if (targets.isEmpty()) return "$prefix · 未选择对象"
        val today = day()
        val records = targets.toCompactTokens().split(',').map { read(owner, it, today) }
        return "$prefix · 共 ${records.size} 个对象\n${statusText(records)}"
    }

    internal fun statusText(records: List<StreakRecord>): String {
        val sent = records.count { it.state == StreakRecord.State.SENT }
        val unknown = records.count { it.attempts > 0 && it.state == StreakRecord.State.UNKNOWN }
        val failed = records.count { it.state == StreakRecord.State.FAILED }
        val pending = records.size - sent - unknown - failed
        return buildList {
            add("已发送 $sent")
            add("待发送 $pending")
            if (failed > 0) add("失败 $failed")
            if (unknown > 0) add("待核实 $unknown")
        }.joinToString(" · ")
    }

    fun read(owner: String, token: String, today: String): StreakRecord {
        val raw = store["$owner/$token"] as? String
        val saved = raw?.let { Json.decodeFromString<StreakRecord>(it) }?.takeIf { it.day == today }
        if (saved?.state == StreakRecord.State.SENT) return saved
        return saved ?: StreakRecord(today, 0, StreakRecord.State.UNKNOWN)
    }

    fun write(owner: String, token: String, record: StreakRecord) {
        store.put("$owner/$token", Json.encodeToString(record))
    }
}
