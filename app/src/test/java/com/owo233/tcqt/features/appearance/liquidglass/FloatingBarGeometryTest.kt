package com.owo233.tcqt.features.appearance.liquidglass

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FloatingBarGeometryTest {
    @Test fun bottomMarginClearsTheWindowInsetOnReturnToFullscreen() {
        val anchor = FloatingBarAnchor(3.125f)
        val position = FloatingBottomBarPosition.BOTTOM
        assertEquals(38 - 44, anchor.margin(position, 44, 0))
        assertEquals(64 + 25 - 44, anchor.margin(position, 44, 64))
        assertEquals(64 + 25 - 44, anchor.margin(position, 44, null))
        assertEquals(38 - 44, anchor.margin(position, 44, 0))
        assertEquals(38 - 44, anchor.margin(position, 44, null))
    }

    @Test fun positionAndShadowChangesPreserveTheConfiguredGap() {
        val anchor = FloatingBarAnchor(4f)
        val moderate = FloatingBottomBarPosition.MODERATE
        assertEquals(112 - 56, anchor.margin(moderate, 56, 0))
        assertEquals(64 + 48 - 56, anchor.margin(moderate, 56, 64))
        assertEquals(64 + 32 - 56, anchor.margin(FloatingBottomBarPosition.BOTTOM, 56, null))
        assertEquals(64 + 48 - 42, anchor.margin(moderate, 42, null))
        assertEquals(112 - 56, FloatingBarAnchor(4f).margin(moderate, 56, null))
    }

    @Test fun pressExcludesShadowAndTransparentCorners() {
        assertFalse(FloatingBarGeometry.containsPill(250f, -11f, 400, 64))
        assertFalse(FloatingBarGeometry.containsPill(250f, 65f, 400, 64))
        assertFalse(FloatingBarGeometry.containsPill(-1f, 32f, 400, 64))
        assertFalse(FloatingBarGeometry.containsPill(400f, 32f, 400, 64))
        assertFalse(FloatingBarGeometry.containsPill(2f, 2f, 400, 64))
        assertFalse(FloatingBarGeometry.containsPill(398f, 62f, 400, 64))
    }

    @Test fun pressIncludesBothRoundedEndsAndAllTabs() {
        assertTrue(FloatingBarGeometry.containsPill(1f, 32f, 400, 64))
        assertTrue(FloatingBarGeometry.containsPill(399f, 32f, 400, 64))
        for (slot in 0..3) {
            assertTrue(FloatingBarGeometry.containsPill(50f + slot * 100, 1f, 400, 64))
        }
    }

    @Test fun largeScaleFitsViewportIncludingShadow() {
        val geometry = FloatingBarGeometry.fromBase(64, 250, 64, 14, 4, 1.2f, 1000)
        assertTrue(geometry.totalWidth + geometry.shadowPadding * 2 <= 1000)
        assertEquals(geometry.tabWidth * 4 + geometry.horizontalPadding * 2, geometry.totalWidth)
        assertEquals(77, geometry.barHeight)
    }
    @Test fun narrowWindowsKeepAllSlotsAndSymmetricPadding() {
        for (width in 20..400) {
            val geometry = FloatingBarGeometry.fromBase(64, 100, 64, 14, 5, 1.2f, width)
            assertTrue(geometry.tabWidth > 0)
            assertTrue(geometry.totalWidth + geometry.shadowPadding * 2 <= width)
            assertEquals(geometry.tabWidth * 5 + geometry.horizontalPadding * 2, geometry.totalWidth)
        }
    }
    @Test fun defaultBudgetPreservesExistingGeometry() {
        val geometry = FloatingBarGeometry.fromBase(64, 76, 64, 14, 4, 1f)
        assertEquals(312, geometry.totalWidth)
        assertEquals(76, geometry.tabWidth)
        assertEquals(14, geometry.shadowPadding)
    }
}
