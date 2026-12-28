package com.owo233.tcqt.core.verification

import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** HMAC-SHA256 of the eight ASCII digits, with HOTP dynamic truncation. */
object GroupCode {

    const val CHALLENGE_LENGTH = 8

    fun generate(key: ByteArray, challenge: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        val digest = mac.doFinal(challenge.encodeToByteArray())
        val offset = digest.last().toInt() and 0x0f
        val value = ByteBuffer.wrap(digest).getInt(offset) and Int.MAX_VALUE
        return (value % 1_000_000).toString().padStart(6, '0')
    }
}
