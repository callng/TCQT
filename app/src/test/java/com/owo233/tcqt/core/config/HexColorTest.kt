package com.owo233.tcqt.core.config

import com.owo233.tcqt.ui.component.wheelPointToHueSat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HexColorTest {

    @Test
    fun `解析带井号和不带井号的六位颜色`() {
        assertEquals(0xFF12ABEF.toInt(), parseHexColor("#12abef"))
        assertEquals(0xFF12ABEF.toInt(), parseHexColor("12ABEF"))
    }

    @Test
    fun `拒绝不完整或非十六进制颜色`() {
        assertNull(parseHexColor("#12AB"))
        assertNull(parseHexColor("#12ABEG"))
    }

    @Test
    fun `格式化颜色为大写六位十六进制`() {
        assertEquals("#12ABEF", formatHexColor(0xFF12ABEF.toInt()))
        assertEquals("#000000", formatHexColor(0xFF000000.toInt()))
        assertEquals("#FFFFFF", formatHexColor(0x00FFFFFF))
    }

    @Test
    fun `色轮坐标转换为色相与饱和度`() {
        val (hRed, sRed) = wheelPointToHueSat(100f, 0f, 100f)
        assertEquals(0f, hRed, 0.01f)
        assertEquals(1f, sRed, 0.01f)

        val (hBlue, sBlue) = wheelPointToHueSat(-50f, -86.60254f, 100f)
        assertEquals(240f, hBlue, 0.05f)
        assertEquals(1f, sBlue, 0.01f)

        val (_, sClamped) = wheelPointToHueSat(200f, 0f, 100f)
        assertEquals(1f, sClamped, 0.01f)
    }
}
