package com.owo233.tcqt.features.appearance.liquidglass

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FloatingBarGeometryTest {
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
