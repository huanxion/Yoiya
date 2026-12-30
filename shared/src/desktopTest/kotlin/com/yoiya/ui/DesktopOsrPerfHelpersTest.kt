package com.yoiya.ui

import com.yoiya.ui.components.dict.OsrDirtyRectMerger
import com.yoiya.ui.components.dict.OsrRect
import com.yoiya.ui.components.dict.OsrScrollClassifier
import com.yoiya.ui.components.dict.OsrWheelAccumulator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopOsrPerfHelpersTest {

    @Test
    fun emptyOrNullDirtyRectsCollapseToFullFrame() {
        val (nullRects, nullFull) = OsrDirtyRectMerger.normalize(null, 800, 600)
        assertTrue(nullFull)
        assertEquals(listOf(OsrRect(0, 0, 800, 600)), nullRects)

        val (emptyRects, emptyFull) = OsrDirtyRectMerger.normalize(emptyList(), 800, 600)
        assertTrue(emptyFull)
        assertEquals(listOf(OsrRect(0, 0, 800, 600)), emptyRects)
    }

    @Test
    fun smallHoverRectPreservedAndClamped() {
        val (rects, isFull) = OsrDirtyRectMerger.normalize(
            listOf(OsrRect(-10, 20, 40, 60)),
            width = 800,
            height = 600
        )
        assertFalse(isFull)
        assertEquals(listOf(OsrRect(0, 20, 40, 60)), rects)
    }

    @Test
    fun overlappingAndTouchingRectsMerge() {
        val (rects, isFull) = OsrDirtyRectMerger.normalize(
            listOf(
                OsrRect(10, 10, 50, 50),
                OsrRect(40, 30, 80, 70),
                OsrRect(80, 30, 100, 70)
            ),
            width = 800,
            height = 600
        )
        assertFalse(isFull)
        assertEquals(listOf(OsrRect(10, 10, 100, 70)), rects)
    }

    @Test
    fun largeDirtyAreaCollapsesToFullFrame() {
        val (rects, isFull) = OsrDirtyRectMerger.normalize(
            listOf(OsrRect(0, 0, 800, 400)), // 66.7% of 800x600
            width = 800,
            height = 600,
            fullThresholdRatio = 0.65
        )
        assertTrue(isFull)
        assertEquals(listOf(OsrRect(0, 0, 800, 600)), rects)
    }

    @Test
    fun standardMouseWheelNotchProducesHundredPixels() {
        val acc = OsrWheelAccumulator(defaultPixelsPerNotch = 100.0)
        assertEquals(0 to 100, acc.accumulate(0.0, 1.0, nowMs = 100L))
        assertEquals(0 to -100, acc.accumulate(0.0, -1.0, nowMs = 120L))
    }

    @Test
    fun customPixelsPerNotchOverrideIsApplied() {
        val acc = OsrWheelAccumulator(defaultPixelsPerNotch = 100.0)
        val fiveLines = 5.0 * (100.0 / 3.0)
        assertEquals(0 to 166, acc.accumulate(0.0, 1.0, nowMs = 100L, pixelsPerNotch = fiveLines))
    }

    @Test
    fun fineTouchpadDeltasAccumulateFractionally() {
        val acc = OsrWheelAccumulator(defaultPixelsPerNotch = 100.0)
        // 0.006 * 100.0 = 0.6 -> emit 0, keep 0.6
        assertEquals(0 to 0, acc.accumulate(0.0, 0.006, nowMs = 100L))
        // 0.6 + 0.6 = 1.2 -> emit 1, keep 0.2
        assertEquals(0 to 1, acc.accumulate(0.0, 0.006, nowMs = 116L))
        // 0.2 + 0.6 = 0.8 -> emit 0, keep 0.8
        assertEquals(0 to 0, acc.accumulate(0.0, 0.006, nowMs = 132L))
        // 0.8 + 0.6 = 1.4 -> emit 1, keep 0.4
        assertEquals(0 to 1, acc.accumulate(0.0, 0.006, nowMs = 148L))
        // 0.4 + 15.0 = 15.4 -> emit 15, keep 0.4
        assertEquals(0 to 15, acc.accumulate(0.0, 0.15, nowMs = 164L))
    }

    @Test
    fun directionReversalResetsOpposingRemainder() {
        val acc = OsrWheelAccumulator(defaultPixelsPerNotch = 100.0)
        // Keep +0.9
        assertEquals(0 to 0, acc.accumulate(0.0, 0.009, nowMs = 100L))
        // Reverse by -0.012 * 100.0 = -1.2 -> discards +0.9, emits -1, keeps -0.2
        assertEquals(0 to -1, acc.accumulate(0.0, -0.012, nowMs = 116L))
    }

    @Test
    fun horizontalAndVerticalAxesAreIndependent() {
        val acc = OsrWheelAccumulator(defaultPixelsPerNotch = 100.0)
        assertEquals(0 to 0, acc.accumulate(0.006, 0.006, nowMs = 100L))
        assertEquals(1 to 0, acc.accumulate(0.006, 0.0, nowMs = 116L))
        assertEquals(0 to 1, acc.accumulate(0.0, 0.006, nowMs = 132L))
    }

    @Test
    fun scrollClassifierDetectsTouchpadVsDiscreteWheel() {
        assertTrue(OsrScrollClassifier.isTouchpadDelta(0.0, 0.14))
        assertTrue(OsrScrollClassifier.isTouchpadDelta(-0.22, 0.0))
        assertTrue(OsrScrollClassifier.isTouchpadDelta(0.0, 1.35))
        assertTrue(OsrScrollClassifier.isTouchpadDelta(0.0, 1.0, preciseWheelRotation = 0.25))
        assertFalse(OsrScrollClassifier.isTouchpadDelta(0.0, 1.0, preciseWheelRotation = 1.0))
        assertFalse(OsrScrollClassifier.isTouchpadDelta(0.0, -3.0, preciseWheelRotation = -3.0))
        assertFalse(OsrScrollClassifier.isTouchpadDelta(0.0, 0.5, isBlockScroll = true))
    }
}
