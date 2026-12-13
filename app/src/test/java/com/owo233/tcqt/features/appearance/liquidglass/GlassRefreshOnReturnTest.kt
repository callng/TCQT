package com.owo233.tcqt.features.appearance.liquidglass

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassRefreshOnReturnTest {
    private val glass = NewViewBarInstaller.GlassRefreshOnReturn()

    @Test fun waitsForRestAfterMiniAppCloses() {
        assertFalse(glass.shouldRefresh(true, 0f, 1f))
        assertFalse(glass.shouldRefresh(false, 0f, 1f))
        assertFalse(glass.shouldRefresh(true, 188.72f, 1f))
        assertTrue(glass.shouldRefresh(true, 0f, 1f))
        repeat(60) { assertFalse(glass.shouldRefresh(true, 0f, 1f)) }
    }

    @Test fun refreshesOncePerDirectReturn() {
        repeat(5) {
            assertFalse(glass.shouldRefresh(false, 0f, 1f))
            assertTrue(glass.shouldRefresh(true, 0f, 1f))
            assertFalse(glass.shouldRefresh(true, 0f, 1f))
        }
    }

    @Test fun partialPullCanReturnWithoutHiding() {
        assertFalse(glass.shouldRefresh(true, 16f, 0.6f))
        assertFalse(glass.shouldRefresh(true, 0f, 0.8f))
        assertTrue(glass.shouldRefresh(true, 0f, 1f))
        assertFalse(glass.shouldRefresh(true, 0f, 1f))
    }

    @Test fun reinstallDoesNotInheritPendingRefresh() {
        assertFalse(glass.shouldRefresh(false, 0f, 0f))
        val replacement = NewViewBarInstaller.GlassRefreshOnReturn()
        assertFalse(replacement.shouldRefresh(true, 0f, 1f))
    }
}
