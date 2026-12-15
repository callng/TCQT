package com.owo233.tcqt.features.appearance.liquidglass

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PendingBarVisibilityTest {
    private class Layer(var alpha: Float)

    private fun pending(keepLastFrame: Boolean = false) =
        PendingBarVisibility<Layer>(keepLastFrame, { it.alpha }, { layer, alpha -> layer.alpha = alpha })

    @Test fun coldStartAllowsDrawingAndRestoresBothLayers() {
        val pending = pending()
        val tab = Layer(1f)
        val blur = Layer(0.45f)
        repeat(3) {
            assertTrue(pending.shouldDraw())
            pending.hide(tab)
            pending.hide(blur)
            assertEquals(0f, tab.alpha)
            assertEquals(0f, blur.alpha)
        }
        pending.restore()
        assertEquals(1f, tab.alpha)
        assertEquals(0.45f, blur.alpha)
    }

    @Test fun themeRefreshSkipsOnlyOneDrawEvenWhenInstallationIsDelayed() {
        val pending = pending(keepLastFrame = true)
        assertFalse(pending.shouldDraw())
        repeat(5) { assertTrue(pending.shouldDraw()) }
    }

    @Test fun releasePreservesNativeChangesAndOriginallyTransparentLayers() {
        val pending = pending()
        val tab = Layer(0f)
        val blur = Layer(1f)
        pending.hide(tab)
        pending.hide(blur)
        blur.alpha = 0.65f
        pending.restore()
        assertEquals(0f, tab.alpha)
        assertEquals(0.65f, blur.alpha)
        blur.alpha = 0f
        pending.restore()
        assertEquals(0f, blur.alpha)
    }

    @Test fun retryRestoresTheLatestAlphaSetByTheHost() {
        val pending = pending()
        val tab = Layer(1f)
        pending.hide(tab)
        tab.alpha = 0.4f
        pending.hide(tab)
        pending.restore()
        assertEquals(0.4f, tab.alpha)
    }
}
