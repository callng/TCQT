package com.owo233.tcqt.features.appearance.liquidglass

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TabContentAlignerTest {

    // Real QQ TabView measurements at density 3.1875:
    // icon canvas: top=0, height=172, glyph: [16..108] (92px)
    // title: top=106 (bottom margin 19px in 172px), height=47, bottom=153
    private val out = FloatArray(2)

    @Test
    fun native54dpRemainsCenteredWithoutDrift() {
        TabContentAligner.solveAlignment(
            targetCellHeight = 172,
            iconTop = 0,
            iconHeight = 172,
            glyphTop = 16,
            glyphBottom = 108,
            hasTitle = true,
            titleTop = 106,
            titleHeight = 47,
            containerStretch = 0,
            nativeCanvasHeight = 172,
            out = out,
        )
        val visualGlyphTop = 16f + out[0]
        val visualTitleBottom = 106f + out[1] + 47f
        assertEquals(visualGlyphTop, 172f - visualTitleBottom, 0.01f)
        assertEquals(1.5f, out[0], 0.01f)
        assertEquals(1.5f, out[1], 0.01f)
    }

    @Test
    fun classicKsu64dpAndNewViewAlignWithIdenticalBaseline() {
        // Classic (KernelSU FloatingBottomBar): 64dp (204px) bar
        // NewView: 64dp (204px) and 1.1x (224px) both center symmetrically and keep -2px gap
        for (barH in listOf(204, 224)) {
            TabContentAligner.solveAlignment(
                targetCellHeight = barH,
                iconTop = 0,
                iconHeight = 172,
                glyphTop = 16,
                glyphBottom = 108,
                hasTitle = true,
                titleTop = 106,
                titleHeight = 47,
                containerStretch = 0,
                nativeCanvasHeight = 172,
                out = out,
            )
            val top = 16f + out[0]
            val bottom = 106f + out[1] + 47f
            assertEquals(top, barH - bottom, 0.01f)
            assertEquals(-2f, (106f + out[1]) - (108f + out[0]), 0.01f)
        }
    }

    @Test
    fun miniWindowTransientStretchProducesZeroJump() {
        // Mini-window transient frame: cell stretched to 282px, title bottom-anchored to top=216
        TabContentAligner.solveAlignment(
            targetCellHeight = 179,
            iconTop = 0,
            iconHeight = 172,
            glyphTop = 16,
            glyphBottom = 108,
            hasTitle = true,
            titleTop = 216,
            titleHeight = 47,
            containerStretch = 282 - 172,
            nativeCanvasHeight = 172,
            out = out,
        )
        val visualGlyphTop = 16f + out[0]
        val visualTitleTop = 216f + out[1]
        val visualTitleBottom = visualTitleTop + 47f
        assertEquals(visualGlyphTop, 179f - visualTitleBottom, 0.01f)
        // Native gap (-2px) between glyph bottom (108 + out[0]) and title top (216 + out[1]) is preserved
        assertEquals(-2f, visualTitleTop - (108f + out[0]), 0.01f)
    }

    @Test
    fun newViewScaleExtremesStayCentered() {
        for (targetH in listOf(163, 245)) {
            TabContentAligner.solveAlignment(
                targetCellHeight = targetH,
                iconTop = 0,
                iconHeight = 172,
                glyphTop = 16,
                glyphBottom = 108,
                hasTitle = true,
                titleTop = 106,
                titleHeight = 47,
                containerStretch = 0,
                nativeCanvasHeight = 172,
                out = out,
            )
            val top = 16f + out[0]
            val bottom = 106f + out[1] + 47f
            assertEquals(top, targetH - bottom, 0.01f)
        }
    }

    @Test
    fun iconOnlyModeCentersGlyphDeadCenter() {
        val expected = mapOf(172 to 24f, 179 to 27.5f, 204 to 40f)
        for ((targetH, expectedTy) in expected) {
            TabContentAligner.solveAlignment(
                targetCellHeight = targetH,
                iconTop = 0,
                iconHeight = 172,
                glyphTop = 16,
                glyphBottom = 108,
                hasTitle = false,
                titleTop = 0,
                titleHeight = 0,
                containerStretch = 0,
                nativeCanvasHeight = 172,
                out = out,
            )
            assertEquals(expectedTy, out[0], 0.01f)
            assertEquals(0f, out[1], 0.01f)
        }
    }

    @Test
    fun preLottieFallbackWithOverlappingCanvasAndStretch() {
        // Normal 56dp (179px)
        TabContentAligner.solveAlignment(
            targetCellHeight = 179,
            iconTop = 0,
            iconHeight = 172,
            glyphTop = 0,
            glyphBottom = 0,
            hasTitle = true,
            titleTop = 106,
            titleHeight = 47,
            containerStretch = 0,
            nativeCanvasHeight = 172,
            out = out,
        )
        assertEquals(3.5f, out[0], 0.01f)
        assertEquals(3.5f, out[1], 0.01f)

        // Mini-window transient stretch (282px)
        TabContentAligner.solveAlignment(
            targetCellHeight = 179,
            iconTop = 0,
            iconHeight = 172,
            glyphTop = 0,
            glyphBottom = 0,
            hasTitle = true,
            titleTop = 216,
            titleHeight = 47,
            containerStretch = 110,
            nativeCanvasHeight = 172,
            out = out,
        )
        assertEquals(3.5f, out[0], 0.01f)
        assertEquals(216f + out[1], 106f + 3.5f, 0.01f)
    }

    @Test
    fun compactIconAboveTitlePreservesNativeGap() {
        // Compact icon [10..90] (80px), gap 10px, title [100..140] (40px)
        // Total group height = 130px; in 200px cell, groupTop = 35px
        TabContentAligner.solveAlignment(
            targetCellHeight = 200,
            iconTop = 10,
            iconHeight = 80,
            glyphTop = 0,
            glyphBottom = 0,
            hasTitle = true,
            titleTop = 100,
            titleHeight = 40,
            containerStretch = 0,
            nativeCanvasHeight = 80,
            out = out,
        )
        assertEquals(25f, out[0], 0.01f)
        assertEquals(25f, out[1], 0.01f)
        val visualTop = 10f + out[0]
        val visualBottom = 100f + out[1] + 40f
        assertTrue(abs(visualTop - (200f - visualBottom)) < 0.01f)
    }
}
