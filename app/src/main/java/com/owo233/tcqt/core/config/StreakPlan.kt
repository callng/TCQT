package com.owo233.tcqt.core.config

import kotlinx.serialization.Serializable
import java.time.LocalTime

internal data class StreakPlan(
    val targets: ContactTargetSelection,
    val message: String,
    val time: LocalTime,
) {
    val tokens = targets.toCompactTokens().split(',')

    fun due(owner: String, account: String?, now: LocalTime): Boolean =
        owner.isNotBlank() && owner == account && now >= time

    // A manual test is independent of the schedule and must never reserve a daily attempt.
    suspend fun testOnce(
        owner: String, token: String, currentAccount: () -> String?,
        prepare: (String, String) -> suspend () -> Int?,
    ): String {
        if (token !in tokens) return "对象已变更，请重新选择"
        if (owner.isBlank() || owner != currentAccount()) return "账号不符，未发送"
        val send = prepare(token, message)
        if (owner != currentAccount()) return "账号已切换，未发送"
        return when (val code = send()) {
            0 -> "QQ 返回发送成功，请在会话中核对"
            null -> "等待回调超时，结果待核实，请勿重复发送"
            else -> "QQ 返回失败，错误码 $code"
        }
    }

    companion object {
        const val KEY = "auto_streak"
        const val TARGETS = "$KEY.targets"
        const val MESSAGE = "$KEY.message"
        const val TIME = "$KEY.time"
        const val OWNER = "$KEY.owner"

        private val WHITESPACE = Regex("\\s+")
        private val CLOCK = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")

        fun normalizeMessage(text: String): String =
            text.trim().replace(WHITESPACE, " ").also {
                require(it.length in 1..120) { "续火消息需为 1 至 120 个字符" }
            }

        fun parseClock(clock: String): LocalTime {
            val value = clock.trim()
            require(value.matches(CLOCK)) { "续火时间请使用 24 小时制 HH:mm" }
            return LocalTime.parse(value)
        }

        fun parse(raw: String, text: String, clock: String): StreakPlan {
            val targets = ContactTargetSelection.parse(raw)
            require(!targets.isEmpty()) { "请选择续火对象" }
            require(targets.friendUids.all { it.startsWith("u_") && it.length > 2 }) {
                "好友缺少 NT UID，请重新选择"
            }
            return StreakPlan(targets, normalizeMessage(text), parseClock(clock))
        }
    }
}

@Serializable
internal data class StreakRecord(
    val day: String,
    val attempts: Int,
    val state: State,
    val retryAt: Long = 0,
) {
    enum class State { UNKNOWN, SENT, FAILED }

    // Persist UNKNOWN before handing off to QQ. A lost callback or process death must not cause a resend.
    fun reserve(today: String, now: Long): StreakRecord? {
        val count = if (day == today) attempts else 0
        if (count > 0 && (state != State.FAILED || count >= 6 || now < retryAt)) return null
        return StreakRecord(today, count + 1, State.UNKNOWN)
    }

    fun finish(code: Int?, now: Long) = when (code) {
        null -> this
        0 -> copy(state = State.SENT)
        else -> copy(state = State.FAILED, retryAt = now + 300_000)
    }
}
