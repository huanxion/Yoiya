package com.yoiya.ui.components.dict

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap
import org.jetbrains.skia.Rect as SkRect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceOrigin
import org.jetbrains.skia.impl.BufferUtil
import org.jetbrains.skia.impl.Native
import java.awt.Rectangle
import java.lang.reflect.Method
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Zero-allocation CEF OSR frame presenter.
 *
 * - CEF thread writes only dirty rectangles into a reusable CPU raster staging [Surface]
 *   via direct pointer [Pixmap] (`BufferUtil.getPointerFromByteBuffer`).
 * - Swing EDT uploads only accumulated dirty rectangles into a persistent Skia GPU
 *   render-target [Surface] (Path A), or a strip-tiled raster cache of 256px horizontal
 *   bands when no [DirectContext] is available (Path B).
 * - Exposes [frameVersion] so Compose `Canvas` redraws with zero recompositions per frame.
 */
class DesktopOsrFramePresenter(private val slotKey: String) {
    private val frameLock = Any()

    // Shared (guarded by frameLock) CPU staging state
    private var stagingSurface: Surface? = null
    private var stagingW = 0
    private var stagingH = 0
    private var stagingOpaque = true
    private val srcPixmap = Pixmap()
    private val stagingPeekPixmap = Pixmap()
    private val subUploadPixmap = Pixmap()
    private var fallbackScratch = ByteArray(0)
    private var fallbackBitmap: Bitmap? = null
    private val pendingDirtyRects = ArrayList<OsrRect>(8)
    private var pendingFullUpload = false

    // EDT-only GPU render-target state
    private var gpuSurface: Surface? = null
    private var gpuW = 0
    private var gpuH = 0
    private var gpuOpaque = true
    private var gpuContextPtr = 0L
    private var gpuRenderTargetUnsupported = false

    // EDT-only strip-tiled raster fallback state
    private class StripTile(
        val top: Int,
        val height: Int,
        val bitmap: Bitmap,
        val surface: Surface,
        var image: Image? = null
    ) {
        fun close() {
            runCatching { image?.close() }
            image = null
            runCatching { surface.close() }
            runCatching { bitmap.close() }
        }
    }

    private var stripTiles: Array<StripTile>? = null
    private var stripW = 0
    private var stripH = 0
    private var stripOpaque = true

    @Volatile
    private var disposed = false

    private val frameFlushScheduled = AtomicBoolean(false)

    var frameVersion by mutableLongStateOf(0L)
        private set

    // Opt-in performance telemetry (`YOIYA_OSR_PERF=1` or `-Dyoiya.osr.perf=1`)
    val perfEnabled: Boolean = isPerfLoggingEnabled()

    @Volatile
    var cefReportedFps: Int = -1

    private var paintFrames = 0
    private var drawFrames = 0
    private var totalPaintNs = 0L
    private var totalUploadNs = 0L
    private var totalDirtyRatio = 0.0
    private var lastLogMs = System.currentTimeMillis()
    private var activePathName = "INIT"

    fun onPaint(
        dirtyRects: Array<out Rectangle>?,
        buffer: ByteBuffer,
        width: Int,
        height: Int,
        opaque: Boolean
    ) {
        if (disposed || width <= 0 || height <= 0) return
        val rowBytes = width * 4
        val byteCount = rowBytes * height
        if (buffer.capacity() < byteCount) return

        val startNs = if (perfEnabled) System.nanoTime() else 0L
        val alphaType = if (opaque) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL
        val srcAddr = if (buffer.isDirect) {
            runCatching { BufferUtil.getPointerFromByteBuffer(buffer) }.getOrDefault(0L)
        } else {
            0L
        }

        val rawOsrRects = if (dirtyRects.isNullOrEmpty()) {
            null
        } else {
            ArrayList<OsrRect>(dirtyRects.size).apply {
                for (r in dirtyRects) {
                    if (r.width > 0 && r.height > 0) {
                        add(OsrRect(r.x, r.y, r.x + r.width, r.y + r.height))
                    }
                }
            }
        }
        val (normalizedRects, isFull) = OsrDirtyRectMerger.normalize(rawOsrRects, width, height)
        if (normalizedRects.isEmpty()) return

        synchronized(frameLock) {
            if (disposed) return
            val sizeChanged = stagingSurface == null ||
                stagingW != width ||
                stagingH != height ||
                stagingOpaque != opaque
            if (sizeChanged) {
                runCatching { stagingSurface?.close() }
                val info = ImageInfo(width, height, ColorType.BGRA_8888, alphaType)
                stagingSurface = Surface.makeRaster(info)
                stagingW = width
                stagingH = height
                stagingOpaque = opaque
                pendingDirtyRects.clear()
                pendingFullUpload = true
            }
            val stage = stagingSurface ?: return

            val effectiveFull = isFull || sizeChanged
            val rectsToCopy = if (effectiveFull) {
                listOf(OsrRect(0, 0, width, height))
            } else {
                normalizedRects
            }

            if (srcAddr != 0L) {
                for (r in rectsToCopy) {
                    val subAddr = srcAddr + (r.top.toLong() * width + r.left.toLong()) * 4L
                    val subInfo = ImageInfo(r.width, r.height, ColorType.BGRA_8888, alphaType)
                    srcPixmap.reset(subInfo, subAddr, rowBytes)
                    stage.writePixels(srcPixmap, r.left, r.top)
                }
            } else {
                val dup = buffer.duplicate()
                val bmp = fallbackBitmap ?: Bitmap().also { fallbackBitmap = it }
                for (r in rectsToCopy) {
                    val subRowBytes = r.width * 4
                    val needed = subRowBytes * r.height
                    if (fallbackScratch.size < needed) {
                        fallbackScratch = ByteArray(needed)
                    }
                    if (r.left == 0 && r.width == width) {
                        dup.position(r.top * rowBytes)
                        dup.get(fallbackScratch, 0, needed)
                    } else {
                        var dstOff = 0
                        for (y in r.top until r.bottom) {
                            dup.position(y * rowBytes + r.left * 4)
                            dup.get(fallbackScratch, dstOff, subRowBytes)
                            dstOff += subRowBytes
                        }
                    }
                    val subInfo = ImageInfo(r.width, r.height, ColorType.BGRA_8888, alphaType)
                    bmp.installPixels(subInfo, fallbackScratch, subRowBytes)
                    stage.writePixels(bmp, r.left, r.top)
                }
            }

            if (effectiveFull) {
                pendingFullUpload = true
                pendingDirtyRects.clear()
            } else if (!pendingFullUpload) {
                pendingDirtyRects.addAll(rectsToCopy)
                if (pendingDirtyRects.size > 16) {
                    val (merged, becameFull) = OsrDirtyRectMerger.normalize(
                        pendingDirtyRects,
                        stagingW,
                        stagingH
                    )
                    pendingDirtyRects.clear()
                    if (becameFull) {
                        pendingFullUpload = true
                    } else {
                        pendingDirtyRects.addAll(merged)
                    }
                }
            }

            if (perfEnabled) {
                paintFrames++
                totalPaintNs += System.nanoTime() - startNs
                val totalArea = (width.toLong() * height.toLong()).coerceAtLeast(1L).toDouble()
                val dirtyArea = if (effectiveFull) totalArea else rectsToCopy.sumOf { it.area }.toDouble()
                totalDirtyRatio += (dirtyArea / totalArea).coerceIn(0.0, 1.0)
            }
        }

        if (frameFlushScheduled.compareAndSet(false, true)) {
            SwingUtilities.invokeLater {
                frameFlushScheduled.set(false)
                if (!disposed) {
                    frameVersion++
                }
            }
        }
    }

    fun drawToSkiaCanvas(skCanvas: Canvas, dstWidthPx: Float, dstHeightPx: Float) {
        if (disposed || dstWidthPx <= 0f || dstHeightPx <= 0f) return
        // Ensure Compose draw scope subscribes to frameVersion invalidations.
        val currentVersion = frameVersion
        if (currentVersion < 0L) return

        val directContext = if (!gpuRenderTargetUnsupported) {
            resolveOwnerSurface(skCanvas)?.recordingContext
        } else {
            null
        }

        if (directContext != null) {
            if (drawViaGpuSurface(skCanvas, directContext, dstWidthPx, dstHeightPx)) {
                recordDrawPerf("GPU_SURFACE")
                return
            }
        }
        if (drawViaStripRaster(skCanvas, dstWidthPx, dstHeightPx)) {
            recordDrawPerf("STRIP_RASTER")
        }
    }

    private fun drawViaGpuSurface(
        skCanvas: Canvas,
        directContext: DirectContext,
        dstWidthPx: Float,
        dstHeightPx: Float
    ): Boolean {
        val ctxPtr = resolveNativePtr(directContext)
        val uploadStartNs = if (perfEnabled) System.nanoTime() else 0L
        var didUpload = false
        val readyW: Int
        val readyH: Int

        synchronized(frameLock) {
            if (disposed || stagingSurface == null || stagingW <= 0 || stagingH <= 0) return false
            val needsRecreate = gpuSurface == null ||
                gpuW != stagingW ||
                gpuH != stagingH ||
                gpuOpaque != stagingOpaque ||
                gpuContextPtr != ctxPtr
            if (needsRecreate) {
                closeGpuSurfaceEdt()
                closeStripTilesEdt()
                val alphaType = if (stagingOpaque) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL
                val created = runCatching {
                    Surface.makeRenderTarget(
                        directContext,
                        true,
                        ImageInfo.makeN32(stagingW, stagingH, alphaType),
                        0,
                        SurfaceOrigin.TOP_LEFT,
                        null,
                        false
                    )
                }.getOrNull() ?: runCatching {
                    Surface.makeRenderTarget(
                        directContext,
                        true,
                        ImageInfo.makeN32Premul(stagingW, stagingH),
                        0,
                        SurfaceOrigin.TOP_LEFT,
                        null,
                        false
                    )
                }.getOrNull()
                if (created == null) {
                    gpuRenderTargetUnsupported = true
                    return false
                }
                gpuSurface = created
                gpuW = stagingW
                gpuH = stagingH
                gpuOpaque = stagingOpaque
                gpuContextPtr = ctxPtr
                pendingFullUpload = true
                pendingDirtyRects.clear()
            }

            val dst = gpuSurface ?: return false
            val stage = stagingSurface ?: return false
            if (pendingFullUpload || pendingDirtyRects.isNotEmpty()) {
                if (stage.peekPixels(stagingPeekPixmap)) {
                    val alphaType = if (stagingOpaque) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL
                    if (pendingFullUpload) {
                        dst.writePixels(stagingPeekPixmap, 0, 0)
                    } else {
                        val (rects, becameFull) = if (pendingDirtyRects.size > 1) {
                            OsrDirtyRectMerger.normalize(pendingDirtyRects, stagingW, stagingH)
                        } else {
                            pendingDirtyRects to false
                        }
                        if (becameFull) {
                            dst.writePixels(stagingPeekPixmap, 0, 0)
                        } else {
                            val baseAddr = stagingPeekPixmap.addr
                            val rowBytes = stagingPeekPixmap.rowBytes
                            for (r in rects) {
                                val subAddr = baseAddr + (r.top.toLong() * stagingW + r.left.toLong()) * 4L
                                val subInfo = ImageInfo(r.width, r.height, ColorType.BGRA_8888, alphaType)
                                subUploadPixmap.reset(subInfo, subAddr, rowBytes)
                                dst.writePixels(subUploadPixmap, r.left, r.top)
                            }
                        }
                    }
                    didUpload = true
                }
                pendingDirtyRects.clear()
                pendingFullUpload = false
            }
            readyW = gpuW
            readyH = gpuH
        }

        if (didUpload && perfEnabled) {
            totalUploadNs += System.nanoTime() - uploadStartNs
        }

        val surf = gpuSurface ?: return false
        val dw = dstWidthPx.roundToInt()
        val dh = dstHeightPx.roundToInt()
        if (dw == readyW && dh == readyH) {
            surf.draw(skCanvas, 0, 0, null)
        } else {
            val snap = surf.makeImageSnapshot()
            try {
                skCanvas.drawImageRect(
                    snap,
                    SkRect.makeWH(readyW.toFloat(), readyH.toFloat()),
                    SkRect.makeWH(dstWidthPx, dstHeightPx),
                    SamplingMode.LINEAR,
                    null,
                    false
                )
            } finally {
                snap.close()
            }
        }
        return true
    }

    private fun drawViaStripRaster(
        skCanvas: Canvas,
        dstWidthPx: Float,
        dstHeightPx: Float
    ): Boolean {
        val uploadStartNs = if (perfEnabled) System.nanoTime() else 0L
        var didUpload = false
        val readyW: Int
        val readyH: Int

        synchronized(frameLock) {
            if (disposed || stagingSurface == null || stagingW <= 0 || stagingH <= 0) return false
            val alphaType = if (stagingOpaque) ColorAlphaType.OPAQUE else ColorAlphaType.PREMUL
            val needsRecreate = stripTiles == null ||
                stripW != stagingW ||
                stripH != stagingH ||
                stripOpaque != stagingOpaque
            if (needsRecreate) {
                closeStripTilesEdt()
                val numStrips = (stagingH + STRIP_HEIGHT - 1) / STRIP_HEIGHT
                val created = Array(numStrips) { idx ->
                    val top = idx * STRIP_HEIGHT
                    val h = min(STRIP_HEIGHT, stagingH - top)
                    val info = ImageInfo(stagingW, h, ColorType.BGRA_8888, alphaType)
                    val bmp = Bitmap()
                    bmp.allocPixels(info)
                    val px = bmp.peekPixels()
                        ?: throw IllegalStateException("Failed to peek allocated strip bitmap pixels")
                    val surf = Surface.makeRasterDirect(px)
                    StripTile(top = top, height = h, bitmap = bmp, surface = surf)
                }
                stripTiles = created
                stripW = stagingW
                stripH = stagingH
                stripOpaque = stagingOpaque
                pendingFullUpload = true
                pendingDirtyRects.clear()
            }

            val tiles = stripTiles ?: return false
            val stage = stagingSurface ?: return false
            if (pendingFullUpload || pendingDirtyRects.isNotEmpty()) {
                if (stage.peekPixels(stagingPeekPixmap)) {
                    val baseAddr = stagingPeekPixmap.addr
                    val rowBytes = stagingPeekPixmap.rowBytes
                    if (pendingFullUpload) {
                        for (t in tiles) {
                            t.image?.close()
                            t.image = null
                            val subAddr = baseAddr + t.top.toLong() * rowBytes
                            val subInfo = ImageInfo(stagingW, t.height, ColorType.BGRA_8888, alphaType)
                            subUploadPixmap.reset(subInfo, subAddr, rowBytes)
                            t.surface.writePixels(subUploadPixmap, 0, 0)
                            t.image = t.surface.makeImageSnapshot()
                        }
                    } else {
                        val (rects, becameFull) = if (pendingDirtyRects.size > 1) {
                            OsrDirtyRectMerger.normalize(pendingDirtyRects, stagingW, stagingH)
                        } else {
                            pendingDirtyRects to false
                        }
                        if (becameFull) {
                            for (t in tiles) {
                                t.image?.close()
                                t.image = null
                                val subAddr = baseAddr + t.top.toLong() * rowBytes
                                val subInfo = ImageInfo(stagingW, t.height, ColorType.BGRA_8888, alphaType)
                                subUploadPixmap.reset(subInfo, subAddr, rowBytes)
                                t.surface.writePixels(subUploadPixmap, 0, 0)
                                t.image = t.surface.makeImageSnapshot()
                            }
                        } else {
                            val dirtyFlags = BooleanArray(tiles.size)
                            for (r in rects) {
                                val firstIdx = (r.top / STRIP_HEIGHT).coerceIn(0, tiles.lastIndex)
                                val lastIdx = ((r.bottom - 1) / STRIP_HEIGHT).coerceIn(0, tiles.lastIndex)
                                for (idx in firstIdx..lastIdx) {
                                    dirtyFlags[idx] = true
                                }
                            }
                            for (idx in tiles.indices) {
                                if (!dirtyFlags[idx]) continue
                                val t = tiles[idx]
                                // Close old snapshot before writing so Skia writes in-place without COW copy.
                                t.image?.close()
                                t.image = null
                                val tileBottom = t.top + t.height
                                for (r in rects) {
                                    val itTop = max(t.top, r.top)
                                    val itBottom = min(tileBottom, r.bottom)
                                    if (itBottom <= itTop) continue
                                    val subAddr = baseAddr + (itTop.toLong() * stagingW + r.left.toLong()) * 4L
                                    val subInfo = ImageInfo(
                                        r.width,
                                        itBottom - itTop,
                                        ColorType.BGRA_8888,
                                        alphaType
                                    )
                                    subUploadPixmap.reset(subInfo, subAddr, rowBytes)
                                    t.surface.writePixels(subUploadPixmap, r.left, itTop - t.top)
                                }
                                t.image = t.surface.makeImageSnapshot()
                            }
                        }
                    }
                    didUpload = true
                }
                pendingDirtyRects.clear()
                pendingFullUpload = false
            }
            readyW = stripW
            readyH = stripH
        }

        if (didUpload && perfEnabled) {
            totalUploadNs += System.nanoTime() - uploadStartNs
        }

        val tiles = stripTiles ?: return false
        val dw = dstWidthPx.roundToInt()
        val dh = dstHeightPx.roundToInt()
        if (dw == readyW && dh == readyH) {
            for (t in tiles) {
                t.image?.let { skCanvas.drawImage(it, 0f, t.top.toFloat()) }
            }
        } else {
            skCanvas.save()
            skCanvas.scale(dstWidthPx / readyW.toFloat(), dstHeightPx / readyH.toFloat())
            for (t in tiles) {
                t.image?.let { skCanvas.drawImage(it, 0f, t.top.toFloat()) }
            }
            skCanvas.restore()
        }
        return true
    }

    private fun recordDrawPerf(pathName: String) {
        if (!perfEnabled) return
        activePathName = pathName
        drawFrames++
        val now = System.currentTimeMillis()
        val elapsedMs = now - lastLogMs
        if (elapsedMs >= 1000L && (paintFrames > 0 || drawFrames > 0)) {
            val pf: Int
            val df: Int
            val avgPaintMs: Double
            val avgUploadMs: Double
            val avgDirtyPct: Double
            synchronized(frameLock) {
                pf = paintFrames
                df = drawFrames
                avgPaintMs = if (pf > 0) (totalPaintNs / pf) / 1_000_000.0 else 0.0
                avgUploadMs = if (df > 0) (totalUploadNs / df) / 1_000_000.0 else 0.0
                avgDirtyPct = if (pf > 0) (totalDirtyRatio / pf) * 100.0 else 0.0
                paintFrames = 0
                drawFrames = 0
                totalPaintNs = 0L
                totalUploadNs = 0L
                totalDirtyRatio = 0.0
                lastLogMs = now
            }
            val scale = 1000.0 / elapsedMs.toDouble()
            println(
                String.format(
                    java.util.Locale.US,
                    "[Yoiya-OSR-Perf][%s] path=%s cefFps=%d paintFps=%.1f drawFps=%.1f avgPaint=%.2fms avgUpload=%.2fms avgDirty=%.1f%% size=%dx%d",
                    slotKey,
                    activePathName,
                    cefReportedFps,
                    pf * scale,
                    df * scale,
                    avgPaintMs,
                    avgUploadMs,
                    avgDirtyPct,
                    stagingW,
                    stagingH
                )
            )
        }
    }

    private fun closeGpuSurfaceEdt() {
        runCatching { gpuSurface?.close() }
        gpuSurface = null
        gpuW = 0
        gpuH = 0
        gpuContextPtr = 0L
    }

    private fun closeStripTilesEdt() {
        stripTiles?.forEach { it.close() }
        stripTiles = null
        stripW = 0
        stripH = 0
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        synchronized(frameLock) {
            runCatching { stagingSurface?.close() }
            stagingSurface = null
            runCatching { srcPixmap.close() }
            runCatching { stagingPeekPixmap.close() }
            runCatching { subUploadPixmap.close() }
            runCatching { fallbackBitmap?.close() }
            fallbackBitmap = null
            fallbackScratch = ByteArray(0)
            pendingDirtyRects.clear()
            pendingFullUpload = false
        }
        val closeEdt = Runnable {
            closeGpuSurfaceEdt()
            closeStripTilesEdt()
        }
        if (SwingUtilities.isEventDispatchThread()) {
            closeEdt.run()
        } else {
            SwingUtilities.invokeLater(closeEdt)
        }
    }

    companion object {
        private const val STRIP_HEIGHT = 256

        private val canvasOwnerMethod: Method? = runCatching {
            Canvas::class.java.getMethod("get_owner\$skiko")
        }.getOrNull()

        private val nativePtrMethod: Method? = runCatching {
            Native::class.java.getMethod("get_ptr\$skiko")
        }.getOrNull()

        private fun resolveOwnerSurface(canvas: Canvas): Surface? {
            return runCatching {
                canvasOwnerMethod?.invoke(canvas) as? Surface
            }.getOrNull()
        }

        private fun resolveNativePtr(nativeObj: Native): Long {
            return runCatching {
                (nativePtrMethod?.invoke(nativeObj) as? Long) ?: System.identityHashCode(nativeObj).toLong()
            }.getOrDefault(System.identityHashCode(nativeObj).toLong())
        }

        private fun isPerfLoggingEnabled(): Boolean {
            val env = System.getenv("YOIYA_OSR_PERF")?.trim()
            val prop = System.getProperty("yoiya.osr.perf")?.trim()
            return env == "1" || env.equals("true", ignoreCase = true) ||
                prop == "1" || prop.equals("true", ignoreCase = true)
        }
    }
}
