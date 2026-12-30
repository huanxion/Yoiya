package com.yoiya.ui.components.dict

import kotlin.math.max
import kotlin.math.min

/**
 * Pixel rectangle in top-left origin coordinates `[left, right) x [top, bottom)`.
 */
data class OsrRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Long get() = width.toLong() * height.toLong()
    val isEmpty: Boolean get() = right <= left || bottom <= top

    fun intersects(other: OsrRect): Boolean =
        left < other.right && right > other.left && top < other.bottom && bottom > other.top

    fun overlapsOrTouches(other: OsrRect): Boolean =
        left <= other.right && right >= other.left && top <= other.bottom && bottom >= other.top

    fun union(other: OsrRect): OsrRect = OsrRect(
        left = min(left, other.left),
        top = min(top, other.top),
        right = max(right, other.right),
        bottom = max(bottom, other.bottom)
    )
}

/**
 * Normalizes and coalesces CEF `onPaint` dirty rectangles to keep partial
 * `writePixels` uploads fast while collapsing near-full repaints into a single upload.
 */
object OsrDirtyRectMerger {
    private const val MAX_RECT_COUNT = 16

    fun normalize(
        rawRects: List<OsrRect>?,
        width: Int,
        height: Int,
        fullThresholdRatio: Double = 0.65
    ): Pair<List<OsrRect>, Boolean> {
        if (width <= 0 || height <= 0) return emptyList<OsrRect>() to false
        val fullRect = OsrRect(0, 0, width, height)
        val totalArea = fullRect.area
        if (rawRects.isNullOrEmpty()) return listOf(fullRect) to true

        val clamped = ArrayList<OsrRect>(rawRects.size)
        for (r in rawRects) {
            val l = r.left.coerceIn(0, width)
            val t = r.top.coerceIn(0, height)
            val ri = r.right.coerceIn(0, width)
            val b = r.bottom.coerceIn(0, height)
            if (ri <= l || b <= t) continue
            if (l == 0 && t == 0 && ri == width && b == height) {
                return listOf(fullRect) to true
            }
            clamped.add(OsrRect(l, t, ri, b))
        }
        if (clamped.isEmpty()) return emptyList<OsrRect>() to false

        // Merge overlapping or touching rectangles iteratively.
        val merged = mergeOverlapping(clamped)
        var dirtyArea = 0L
        for (r in merged) {
            dirtyArea += r.area
        }
        if (dirtyArea.toDouble() >= totalArea.toDouble() * fullThresholdRatio) {
            return listOf(fullRect) to true
        }

        if (merged.size > MAX_RECT_COUNT) {
            var bbox = merged[0]
            for (i in 1 until merged.size) {
                bbox = bbox.union(merged[i])
            }
            return if (bbox.area.toDouble() >= totalArea.toDouble() * fullThresholdRatio) {
                listOf(fullRect) to true
            } else {
                listOf(bbox) to false
            }
        }

        return merged to false
    }

    private fun mergeOverlapping(input: List<OsrRect>): List<OsrRect> {
        val result = ArrayList<OsrRect>(input)
        var changed = true
        while (changed && result.size > 1) {
            changed = false
            var i = 0
            while (i < result.size) {
                var a = result[i]
                var j = i + 1
                while (j < result.size) {
                    val b = result[j]
                    if (a.overlapsOrTouches(b)) {
                        a = a.union(b)
                        result[i] = a
                        result.removeAt(j)
                        changed = true
                    } else {
                        j++
                    }
                }
                i++
            }
        }
        return result
    }
}

/**
 * Accumulates fractional Compose Desktop `scrollDelta` values (from mouse wheels
 * and precision touchpads) into integer CSS pixel deltas for `jcef.dll`'s
 * `N_SendMouseWheelEvent`, which passes `getUnitsToScroll()` unscaled to CEF.
 */
class OsrWheelAccumulator(
    val defaultPixelsPerNotch: Double = 100.0,
    private val staleResetMs: Long = 240L
) {
    private var remX: Double = 0.0
    private var remY: Double = 0.0
    private var lastEventMs: Long = 0L
    private var hasEvent: Boolean = false

    /**
     * Returns `(pixelsX, pixelsY)` to dispatch with `scrollAmount = 1` and
     * `wheelRotation = pixels`. Same sign as Compose `scrollDelta`:
     * positive `dy` = scroll down, positive `dx` = scroll right.
     */
    fun accumulate(
        dxDelta: Double,
        dyDelta: Double,
        nowMs: Long,
        pixelsPerNotch: Double = defaultPixelsPerNotch
    ): Pair<Int, Int> {
        if (hasEvent && (nowMs - lastEventMs) > staleResetMs) {
            remX = 0.0
            remY = 0.0
        }
        hasEvent = true
        lastEventMs = nowMs

        val scaledX = dxDelta * pixelsPerNotch
        val scaledY = dyDelta * pixelsPerNotch

        if (scaledX != 0.0) {
            if ((scaledX > 0.0 && remX < 0.0) || (scaledX < 0.0 && remX > 0.0)) {
                remX = 0.0
            }
            remX += scaledX
        }
        if (scaledY != 0.0) {
            if ((scaledY > 0.0 && remY < 0.0) || (scaledY < 0.0 && remY > 0.0)) {
                remY = 0.0
            }
            remY += scaledY
        }

        val pixelsX = remX.toInt()
        val pixelsY = remY.toInt()
        remX -= pixelsX.toDouble()
        remY -= pixelsY.toDouble()
        return pixelsX to pixelsY
    }

    fun reset() {
        remX = 0.0
        remY = 0.0
        lastEventMs = 0L
        hasEvent = false
    }
}

/**
 * Classifies whether a desktop scroll event originates from a precision touchpad
 * (fine fractional delta) versus a discrete mouse wheel notch.
 */
object OsrScrollClassifier {
    fun isTouchpadDelta(
        dxDelta: Double,
        dyDelta: Double,
        preciseWheelRotation: Double? = null,
        isBlockScroll: Boolean = false
    ): Boolean {
        if (isBlockScroll) return false
        fun isFractional(v: Double): Boolean {
            val av = kotlin.math.abs(v)
            if (av < 1e-4) return false
            val frac = av - kotlin.math.floor(av)
            return frac > 0.02 && frac < 0.98
        }
        if (preciseWheelRotation != null && isFractional(preciseWheelRotation)) return true
        return isFractional(dxDelta) || isFractional(dyDelta)
    }
}
