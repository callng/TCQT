package com.owo233.tcqt.features.appearance

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShowLebaStyleSettingTest {

    @Test
    fun `explicit leba list style never shows qzone frame`() {
        var queriedSimpleUi = false
        assertFalse(
            ShowLebaStyleSetting.resolveNeedShowQzoneFrame(
                style = 1,
                isSimpleUi = true,
                isSimpleUiQzoneEnabled = {
                    queriedSimpleUi = true
                    true
                },
            )
        )
        assertFalse(queriedSimpleUi)
    }

    @Test
    fun `explicit qzone feed style always shows qzone frame`() {
        var queriedSimpleUi = false
        assertTrue(
            ShowLebaStyleSetting.resolveNeedShowQzoneFrame(
                style = 2,
                isSimpleUi = false,
                isSimpleUiQzoneEnabled = {
                    queriedSimpleUi = true
                    false
                },
            )
        )
        assertFalse(queriedSimpleUi)
    }

    @Test
    fun `unset style follows simple ui fallback`() {
        assertFalse(
            ShowLebaStyleSetting.resolveNeedShowQzoneFrame(
                style = 0,
                isSimpleUi = false,
                isSimpleUiQzoneEnabled = { true },
            )
        )
        assertTrue(
            ShowLebaStyleSetting.resolveNeedShowQzoneFrame(
                style = 0,
                isSimpleUi = true,
                isSimpleUiQzoneEnabled = { true },
            )
        )
        assertFalse(
            ShowLebaStyleSetting.resolveNeedShowQzoneFrame(
                style = 0,
                isSimpleUi = true,
                isSimpleUiQzoneEnabled = { false },
            )
        )
    }
}
