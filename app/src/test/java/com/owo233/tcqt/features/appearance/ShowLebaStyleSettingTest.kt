package com.owo233.tcqt.features.appearance

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShowLebaStyleSettingTest {

    @AfterTest
    fun tearDown() {
        ShowLebaStyleSetting.clearHostedFragmentsForTest()
    }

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

    @Test
    fun `hosted fragment scope matches root and child sub-tabs only`() {
        val hostedRoot = Any()
        val hostedChild = Any()
        val standaloneRoot = Any()
        val standaloneChild = Any()
        val parents = mapOf(
            hostedChild to hostedRoot,
            standaloneChild to standaloneRoot,
        )
        ShowLebaStyleSetting.registerHostedFragmentForTest(hostedRoot)

        assertTrue(ShowLebaStyleSetting.isHostedInQzoneFrame(hostedRoot) { parents[it] })
        assertTrue(ShowLebaStyleSetting.isHostedInQzoneFrame(hostedChild) { parents[it] })
        assertFalse(ShowLebaStyleSetting.isHostedInQzoneFrame(standaloneRoot) { parents[it] })
        assertFalse(ShowLebaStyleSetting.isHostedInQzoneFrame(standaloneChild) { parents[it] })
        assertFalse(ShowLebaStyleSetting.isHostedInQzoneFrame(null) { parents[it] })
    }
}
