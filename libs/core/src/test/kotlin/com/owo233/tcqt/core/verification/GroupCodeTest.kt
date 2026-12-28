package com.owo233.tcqt.core.verification

import kotlin.test.Test
import kotlin.test.assertEquals

class GroupCodeTest {
    private val key = "12345678901234567890123456789012".encodeToByteArray()

    @Test
    fun matchesTelegramChallengeResponses() {
        assertEquals("836216", GroupCode.generate(key, "72918463"))
        assertEquals("674017", GroupCode.generate(key, "19384726"))
        assertEquals("515689", GroupCode.generate(key, "99999999"))
    }

    @Test
    fun preservesLeadingZeroesInBothCodes() {
        assertEquals("372129", GroupCode.generate(key, "00000000"))
        assertEquals("009531", GroupCode.generate(key, "00000008"))
        assertEquals("612641", GroupCode.generate(key, "00123456"))
    }
}
