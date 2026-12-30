package com.yoiya.ui.components.dict

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerIcon
import com.google.gson.JsonParser
import com.yoiya.app.dict.DictMediaStore
import dev.datlag.kcef.KCEF
import dev.datlag.kcef.KCEFBrowser
import dev.datlag.kcef.KCEFClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.browser.CefMessageRouter
import org.cef.browser.CefRendering
import org.cef.callback.CefQueryCallback
import org.cef.handler.CefLifeSpanHandlerAdapter
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefMessageRouterHandlerAdapter
import org.cef.handler.CefRenderHandlerAdapter
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefScreenInfo
import org.cef.network.CefRequest
import com.sun.net.httpserver.HttpServer
import java.awt.Cursor
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.io.File
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import javax.swing.JPanel
import javax.swing.SwingUtilities
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure-Compose off-screen Chromium session (zero SwingPanel / zero GLCanvas).
 * Uses opaque OSR with dirty-rect partial uploads via [DesktopOsrFramePresenter].
 */
class OsrBrowserSession internal constructor(
    val slotKey: String,
    client: KCEFClient,
    initialUrl: String
) {
    private val dummySource = JPanel()
    private val lifecycleLock = Any()
    private val resizeLock = Any()
    private var attachCount: Int = 0
    private var activeToken: Any? = null
    private val screenBounds: Rectangle = detectScreenBounds()
    val targetFrameRate: Int = detectMonitorRefreshRate()
    val presenter = DesktopOsrFramePresenter(slotKey)
    private val wheelAccumulator = OsrWheelAccumulator(defaultPixelsPerNotch = 100.0)

    private var lastMoveX: Int = Int.MIN_VALUE
    private var lastMoveY: Int = Int.MIN_VALUE
    private var lastMoveMods: Int = 0
    private var lastMoveMs: Long = 0L

    @Volatile private var targetWidthPx: Int = 0
    @Volatile private var targetHeightPx: Int = 0
    @Volatile private var lastPaintedWidthPx: Int = 0
    @Volatile private var lastPaintedHeightPx: Int = 0
    @Volatile private var lastViewportEventMs: Long = 0L
    private var pendingResizeTask: ScheduledFuture<*>? = null
    private var watchdogTask: ScheduledFuture<*>? = null

    @Volatile var viewW: Int = 480
        private set

    @Volatile var viewH: Int = 360
        private set

    @Volatile var scaleFactor: Double = detectInitialScaleFactor()
        private set

    @Volatile private var targetDensity: Float = scaleFactor.toFloat()

    @Volatile var disposed: Boolean = false
        private set

    @Volatile var activeActionHandler: ((String) -> Unit)? = null
    @Volatile var activeExternalUrlHandler: ((String) -> Unit)? = null

    var cursorIcon by mutableStateOf<PointerIcon>(PointerIcon.Default)
        private set

    var mainLoaded by mutableStateOf(false)
        private set

    var shellReadyTick by mutableIntStateOf(0)
        private set

    var ackedSeq by mutableIntStateOf(-1)
        private set

    private var lastRenderJson: String? = null
    private var lastThemeJson: String? = null
    private var lastFontScale: Float = -1f
    private var lastSavedKeysJson: String? = null

    private val renderHandler = object : CefRenderHandlerAdapter() {
        override fun getViewRect(browser: CefBrowser?): Rectangle =
            Rectangle(0, 0, max(16, viewW), max(16, viewH))

        override fun getScreenInfo(browser: CefBrowser?, screenInfo: CefScreenInfo?): Boolean {
            if (screenInfo == null) return false
            val screenRect = Rectangle(
                0,
                0,
                max(screenBounds.width, max(16, viewW)),
                max(screenBounds.height, max(16, viewH))
            )
            screenInfo.Set(scaleFactor, 32, 8, false, screenRect, screenRect)
            return true
        }

        override fun getDeviceScaleFactor(browser: CefBrowser?): Double = scaleFactor

        override fun getScreenPoint(browser: CefBrowser?, viewPoint: Point?): Point =
            if (viewPoint != null) Point(viewPoint.x, viewPoint.y) else Point(0, 0)

        override fun onCursorChange(browser: CefBrowser?, cursorType: Int): Boolean {
            val icon = when (cursorType) {
                Cursor.HAND_CURSOR -> PointerIcon.Hand
                Cursor.TEXT_CURSOR -> PointerIcon.Text
                Cursor.CROSSHAIR_CURSOR -> PointerIcon.Crosshair
                else -> PointerIcon.Default
            }
            if (cursorIcon != icon) {
                SwingUtilities.invokeLater {
                    if (!disposed) cursorIcon = icon
                }
            }
            return true
        }

        override fun onPaint(
            browser: CefBrowser?,
            popup: Boolean,
            dirtyRects: Array<out Rectangle>?,
            buffer: ByteBuffer?,
            width: Int,
            height: Int
        ) {
            if (disposed || popup || buffer == null || width <= 0 || height <= 0) return
            val byteCount = width * height * 4
            if (buffer.capacity() < byteCount) return
            presenter.onPaint(dirtyRects, buffer, width, height, opaque = true)
            lastPaintedWidthPx = width
            lastPaintedHeightPx = height
        }
    }

    val browser: KCEFBrowser = client.createBrowser(
        initialUrl,
        CefRendering.CefRenderingWithHandler(renderHandler, dummySource),
        false
    )

    init {
        browser.createImmediately()
        runCatching { browser.setWindowlessFrameRate(targetFrameRate) }
        browser.setWindowVisibility(true)
        browser.wasResized(max(16, viewW), max(16, viewH))
    }

    internal fun onBrowserCreated(cefBrowser: CefBrowser?) {
        if (disposed) return
        runCatching { cefBrowser?.setWindowlessFrameRate(targetFrameRate) }
        runCatching { browser.setWindowlessFrameRate(targetFrameRate) }
        if (presenter.perfEnabled) {
            runCatching {
                browser.getWindowlessFrameRate().thenAccept { fps ->
                    presenter.cefReportedFps = fps
                    println("[Yoiya-OSR-Perf][$slotKey] CEF confirmed windowlessFrameRate=$fps (target=$targetFrameRate)")
                }
            }
        }
    }

    internal fun matchesBrowser(other: CefBrowser?): Boolean {
        if (other == null) return false
        if (other === browser) return true
        val myId = try { browser.identifier } catch (_: Throwable) { -1 }
        val otherId = try { other.identifier } catch (_: Throwable) { -2 }
        return myId >= 0 && myId == otherId
    }

    internal fun onMainFrameLoaded() {
        runCatching { browser.setWindowlessFrameRate(targetFrameRate) }
        SwingUtilities.invokeLater {
            if (!disposed) {
                mainLoaded = true
                shellReadyTick++
            }
        }
    }

    internal fun handleBridgeMessage(rawJson: String) {
        val parsed = try {
            JsonParser.parseString(rawJson).asJsonObject
        } catch (_: Throwable) {
            null
        }
        val type = parsed?.get("type")?.asString
        when (type) {
            "ready" -> {
                SwingUtilities.invokeLater {
                    if (!disposed) shellReadyTick++
                }
                return
            }
            "rendered" -> {
                val seq = try { parsed.get("seq")?.asInt ?: 0 } catch (_: Throwable) { 0 }
                SwingUtilities.invokeLater {
                    if (!disposed && seq >= ackedSeq) ackedSeq = seq
                }
                return
            }
        }
        SwingUtilities.invokeLater {
            if (!disposed) {
                activeActionHandler?.invoke(rawJson)
            }
        }
    }

    fun updateViewport(token: Any, widthPx: Int, heightPx: Int, density: Float) {
        if (disposed || widthPx <= 0 || heightPx <= 0) return
        val isOwner = synchronized(lifecycleLock) { token === activeToken }
        if (!isOwner) return
        val safeDensity = density.coerceAtLeast(0.75f)
        synchronized(resizeLock) {
            val sameTarget = widthPx == targetWidthPx &&
                heightPx == targetHeightPx &&
                abs(safeDensity - targetDensity) <= 0.005f
            val alreadyPainted = abs(lastPaintedWidthPx - widthPx) <= 3 &&
                abs(lastPaintedHeightPx - heightPx) <= 3
            val hasPending = !(pendingResizeTask?.isDone ?: true)
            val hasWatchdog = !(watchdogTask?.isDone ?: true)
            if (sameTarget && (alreadyPainted || hasPending || hasWatchdog)) {
                return
            }
            targetWidthPx = widthPx
            targetHeightPx = heightPx
            targetDensity = safeDensity
            val now = System.currentTimeMillis()
            val isColdOrSettled = (now - lastViewportEventMs) > 250L
            lastViewportEventMs = now
            pendingResizeTask?.cancel(false)
            watchdogTask?.cancel(false)
            watchdogTask = null
            val delayMs = if (isColdOrSettled) 0L else 70L
            pendingResizeTask = DesktopOsrDictPool.ensureResizeExecutor().schedule(
                { commitViewportToCef() },
                delayMs,
                TimeUnit.MILLISECONDS
            )
        }
    }

    private fun commitViewportToCef() {
        if (disposed) return
        val reqW: Int
        val reqH: Int
        val reqD: Float
        synchronized(resizeLock) {
            reqW = targetWidthPx
            reqH = targetHeightPx
            reqD = targetDensity
        }
        if (reqW <= 0 || reqH <= 0) return
        val newW = (reqW / reqD).roundToInt().coerceAtLeast(16)
        val newH = (reqH / reqD).roundToInt().coerceAtLeast(16)
        val newScale = reqD.toDouble()
        val scaleChanged = abs(newScale - scaleFactor) > 0.01
        val alreadySettled = abs(lastPaintedWidthPx - reqW) <= 3 &&
            abs(lastPaintedHeightPx - reqH) <= 3 &&
            viewW == newW &&
            viewH == newH &&
            !scaleChanged
        if (alreadySettled) return
        viewW = newW
        viewH = newH
        scaleFactor = newScale
        try {
            if (scaleChanged) browser.notifyScreenInfoChanged()
            browser.wasResized(newW, newH)
            invalidateView()
        } catch (_: Throwable) {
        }
        synchronized(resizeLock) {
            if (!disposed) {
                watchdogTask?.cancel(false)
                watchdogTask = DesktopOsrDictPool.ensureResizeExecutor().schedule(
                    { verifyOrRecoverViewport(1) },
                    180L,
                    TimeUnit.MILLISECONDS
                )
            }
        }
    }

    private fun verifyOrRecoverViewport(attempt: Int) {
        if (disposed) return
        val wantW: Int
        val wantH: Int
        val wantD: Float
        synchronized(resizeLock) {
            if (pendingResizeTask?.isDone == false) return
            wantW = targetWidthPx
            wantH = targetHeightPx
            wantD = targetDensity
        }
        if (wantW <= 0 || wantH <= 0) return
        if (abs(lastPaintedWidthPx - wantW) <= 3 && abs(lastPaintedHeightPx - wantH) <= 3) return
        val newW = (wantW / wantD).roundToInt().coerceAtLeast(16)
        val newH = (wantH / wantD).roundToInt().coerceAtLeast(16)
        viewW = newW
        viewH = newH
        scaleFactor = wantD.toDouble()
        // Zero-flash CEF #3826 deadlock reset: keep existing frameImage on screen during toggle.
        try {
            browser.setWindowVisibility(false)
            try {
                Thread.sleep(40L)
            } catch (_: InterruptedException) {
            }
        } catch (_: Throwable) {
        } finally {
            if (!disposed) {
                try {
                    browser.setWindowVisibility(true)
                    browser.notifyScreenInfoChanged()
                    browser.wasResized(newW, newH)
                    invalidateView()
                } catch (_: Throwable) {
                }
            }
        }
        if (attempt < 2 && !disposed) {
            synchronized(resizeLock) {
                if (!disposed && pendingResizeTask?.isDone != false) {
                    watchdogTask = DesktopOsrDictPool.ensureResizeExecutor().schedule(
                        { verifyOrRecoverViewport(attempt + 1) },
                        250L,
                        TimeUnit.MILLISECONDS
                    )
                }
            }
        }
    }

    private fun invalidateView() {
        if (disposed) return
        runCatching {
            val innerField = kcefInnerBrowserField ?: return
            val inner = innerField.get(browser) ?: return
            val invMethod = resolveInvalidateMethod(inner.javaClass) ?: return
            invMethod.invoke(inner)
        }
    }

    fun attach(
        token: Any = Any(),
        actionHandler: (String) -> Unit,
        externalUrlHandler: (String) -> Unit
    ): Any {
        synchronized(lifecycleLock) {
            activeToken = token
            activeActionHandler = actionHandler
            activeExternalUrlHandler = externalUrlHandler
            attachCount++
            if (!disposed) {
                runCatching { browser.setWindowVisibility(true) }
            }
        }
        return token
    }

    fun detach(token: Any) {
        synchronized(lifecycleLock) {
            if (activeToken === token) {
                activeToken = null
                activeActionHandler = null
                activeExternalUrlHandler = null
            }
            attachCount = (attachCount - 1).coerceAtLeast(0)
            wheelAccumulator.reset()
            // Keep warm OSR sessions visible permanently: idle static HTML costs ~0% CPU
            // and never toggling visibility eliminates compositor freeze races during crossfades.
        }
    }

    fun setVisible(visible: Boolean) {
        if (disposed) return
        try {
            browser.setWindowVisibility(visible)
            if (visible) {
                browser.wasResized(max(16, viewW), max(16, viewH))
            }
        } catch (_: Throwable) {
        }
    }

    fun executeJs(js: String) {
        if (disposed) return
        try {
            browser.executeJavaScript(js, "https://yoiya.local/", 0)
        } catch (_: Throwable) {
        }
    }

    fun needsThemePush(themeJson: String): Boolean {
        if (lastThemeJson == themeJson) return false
        lastThemeJson = themeJson
        return true
    }

    fun needsRenderPush(renderJson: String): Boolean {
        if (lastRenderJson == renderJson) return false
        lastRenderJson = renderJson
        wheelAccumulator.reset()
        return true
    }

    fun resetScrollAccumulator() {
        wheelAccumulator.reset()
    }

    fun needsFontScalePush(scale: Float): Boolean {
        if (kotlin.math.abs(lastFontScale - scale) < 0.001f) return false
        lastFontScale = scale
        return true
    }

    fun needsSavedKeysPush(keysJson: String): Boolean {
        if (lastSavedKeysJson == keysJson) return false
        lastSavedKeysJson = keysJson
        return true
    }

    fun sendMouse(
        id: Int,
        xDip: Int,
        yDip: Int,
        modifiers: Int = 0,
        clickCount: Int = 0,
        button: Int = MouseEvent.NOBUTTON
    ) {
        if (disposed) return
        val now = System.currentTimeMillis()
        if (id == MouseEvent.MOUSE_MOVED) {
            if (xDip == lastMoveX && yDip == lastMoveY && modifiers == lastMoveMods) return
            if (now - lastMoveMs < 8L) return
            lastMoveX = xDip
            lastMoveY = yDip
            lastMoveMods = modifiers
            lastMoveMs = now
        }
        try {
            val ev = MouseEvent(
                dummySource,
                id,
                now,
                modifiers,
                xDip,
                yDip,
                clickCount,
                false,
                button
            )
            browser.sendMouseEvent(ev)
        } catch (_: Throwable) {
        }
    }

    fun sendWheelDelta(
        xDip: Int,
        yDip: Int,
        dxDelta: Double,
        dyDelta: Double,
        modifiers: Int = 0,
        pixelsPerNotch: Double = 100.0
    ) {
        if (disposed) return
        val safeModifiers = modifiers and InputEvent.CTRL_DOWN_MASK.inv()
        val now = System.currentTimeMillis()
        val (pixelsX, pixelsY) = wheelAccumulator.accumulate(dxDelta, dyDelta, now, pixelsPerNotch)
        if (pixelsY != 0) {
            // Strip SHIFT_DOWN_MASK so jcef.dll always routes vertical deltas to deltaY = -pixelsY.
            sendWheelUnits(xDip, yDip, pixelsY, safeModifiers and InputEvent.SHIFT_DOWN_MASK.inv(), now)
        }
        if (pixelsX != 0) {
            // jcef.dll does NOT negate deltaX on SHIFT_DOWN; negate here so positive dxDelta scrolls right (deltaX < 0).
            sendWheelUnits(xDip, yDip, -pixelsX, safeModifiers or InputEvent.SHIFT_DOWN_MASK, now)
        }
    }

    private fun sendWheelUnits(xDip: Int, yDip: Int, units: Int, modifiers: Int, nowMs: Long) {
        if (disposed || units == 0) return
        try {
            val ev = MouseWheelEvent(
                dummySource,
                MouseEvent.MOUSE_WHEEL,
                nowMs,
                modifiers,
                xDip,
                yDip,
                xDip,
                yDip,
                0,
                false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL,
                1,
                units,
                units.toDouble()
            )
            browser.sendMouseWheelEvent(ev)
        } catch (_: Throwable) {
        }
    }

    fun scrollBy(xDip: Int, yDip: Int, dxDip: Double, dyDip: Double) {
        if (disposed) return
        val sx = String.format(Locale.US, "%.2f", dxDip)
        val sy = String.format(Locale.US, "%.2f", dyDip)
        executeJs("window.__osrScrollBy && window.__osrScrollBy($xDip, $yDip, $sx, $sy);")
    }

    fun sendWheel(xDip: Int, yDip: Int, wheelRotation: Double, modifiers: Int = 0) {
        if (disposed) return
        try {
            val ev = MouseWheelEvent(
                dummySource,
                MouseEvent.MOUSE_WHEEL,
                System.currentTimeMillis(),
                modifiers,
                xDip,
                yDip,
                xDip,
                yDip,
                0,
                false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL,
                3,
                wheelRotation.roundToInt().let { if (it == 0 && wheelRotation != 0.0) (if (wheelRotation > 0) 1 else -1) else it },
                wheelRotation
            )
            browser.sendMouseWheelEvent(ev)
        } catch (_: Throwable) {
        }
    }

    fun sendKey(id: Int, keyCode: Int, keyChar: Char = KeyEvent.CHAR_UNDEFINED, modifiers: Int = 0) {
        if (disposed) return
        try {
            val ev = KeyEvent(
                dummySource,
                id,
                System.currentTimeMillis(),
                modifiers,
                keyCode,
                keyChar
            )
            browser.sendKeyEvent(ev)
        } catch (_: Throwable) {
        }
    }

    fun copySelection() {
        executeJs(
            "(function(){try{var s=(window.getSelection&&window.getSelection().toString())||'';if(s&&window.__postDictAction){window.__postDictAction({type:'copy',text:s});}}catch(e){}})();"
        )
    }

    internal fun dispose() {
        if (disposed) return
        disposed = true
        synchronized(resizeLock) {
            pendingResizeTask?.cancel(false)
            pendingResizeTask = null
            watchdogTask?.cancel(false)
            watchdogTask = null
        }
        activeActionHandler = null
        activeExternalUrlHandler = null
        try {
            browser.setCloseAllowed()
            browser.close(true)
            browser.dispose()
        } catch (_: Throwable) {
        }
        presenter.dispose()
    }

    companion object {
        private val kcefInnerBrowserField: Field? = runCatching {
            KCEFBrowser::class.java.getDeclaredField("browser").apply { isAccessible = true }
        }.getOrNull()

        @Volatile
        private var cachedInvalidateMethod: Method? = null

        private fun resolveInvalidateMethod(startClass: Class<*>): Method? {
            cachedInvalidateMethod?.let { return it }
            var cls: Class<*>? = startClass
            while (cls != null) {
                try {
                    val m = cls.getDeclaredMethod("invalidate").apply { isAccessible = true }
                    cachedInvalidateMethod = m
                    return m
                } catch (_: NoSuchMethodException) {
                    cls = cls.superclass
                } catch (_: Throwable) {
                    return null
                }
            }
            return null
        }

        private fun detectInitialScaleFactor(): Double {
            return runCatching {
                val tx = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .defaultScreenDevice
                    .defaultConfiguration
                    .defaultTransform
                tx.scaleX.takeIf { it.isFinite() && it > 0.0 }?.coerceIn(0.75, 4.0) ?: 1.0
            }.getOrDefault(1.0)
        }

        private fun detectMonitorRefreshRate(): Int {
            val overrideStr = (System.getenv("YOIYA_OSR_FPS") ?: System.getProperty("yoiya.osr.fps"))
                ?.trim().orEmpty()
            overrideStr.toIntOrNull()?.let { return it.coerceIn(30, 240) }
            return runCatching {
                val maxHz = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .screenDevices
                    .maxOfOrNull { it.displayMode.refreshRate }
                    ?: 0
                if (maxHz > 0) maxHz.coerceIn(60, 144) else 60
            }.getOrDefault(60)
        }

        private fun detectScreenBounds(): Rectangle {
            return runCatching {
                val b = GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .defaultScreenDevice
                    .defaultConfiguration
                    .bounds
                Rectangle(0, 0, max(1280, b.width), max(800, b.height))
            }.getOrElse {
                Rectangle(0, 0, 1920, 1080)
            }
        }
    }
}

/**
 * Pool keeping 2 warm persistent off-screen Chromium dictionary sessions ("main" and "popup")
 * so switching tabs or opening the Editor lookup popup is instantaneous with zero black frames.
 */
object DesktopOsrDictPool {
    private val sessions = ConcurrentHashMap<String, OsrBrowserSession>()
    private val sessionList = CopyOnWriteArrayList<OsrBrowserSession>()

    @Volatile
    private var sharedClient: KCEFClient? = null

    @Volatile
    private var messageRouter: CefMessageRouter? = null

    @Volatile
    private var localServer: HttpServer? = null

    @Volatile
    private var localOrigin: String = ""

    @Volatile
    private var dictsDir: File? = null

    @Volatile
    private var legacyFushiDictsDir: File? = null

    fun configureMediaDirs(dictsDir: File?, legacyFushiDictsDir: File?) {
        if (dictsDir != null) this.dictsDir = dictsDir
        if (legacyFushiDictsDir != null) this.legacyFushiDictsDir = legacyFushiDictsDir
    }

    @Volatile
    private var resizeExecutor: ScheduledExecutorService? = null

    @Synchronized
    internal fun ensureResizeExecutor(): ScheduledExecutorService {
        resizeExecutor?.takeIf { !it.isShutdown }?.let { return it }
        return Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "Yoiya-OSR-Resize").apply { isDaemon = true }
        }.also { resizeExecutor = it }
    }

    private val fontResourceMap = mapOf(
        "/fonts/HarmonyOS_Sans_SC_Regular.ttf" to "fonts/HarmonyOS_Sans_SC_Regular.ttf",
        "/fonts/HarmonyOS_Sans_SC_Medium.ttf" to "fonts/HarmonyOS_Sans_SC_Medium.ttf",
        "/fonts/HarmonyOS_Sans_SC_Bold.ttf" to "fonts/HarmonyOS_Sans_SC_Bold.ttf"
    )

    private val fontCache = ConcurrentHashMap<String, ByteArray>()

    @Synchronized
    private fun ensureHttpServer(): String {
        localOrigin.takeIf { it.isNotEmpty() && localServer != null }?.let { return it }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val origin = "http://127.0.0.1:$port"
        val fontFaceCss = """
            <style id="yoiya-font-face">
            @font-face {
              font-family: "YoiyaHarmony";
              src: url("$origin/fonts/HarmonyOS_Sans_SC_Regular.ttf") format("truetype");
              font-weight: 400;
              font-style: normal;
              font-display: swap;
            }
            @font-face {
              font-family: "YoiyaHarmony";
              src: url("$origin/fonts/HarmonyOS_Sans_SC_Medium.ttf") format("truetype");
              font-weight: 500;
              font-style: normal;
              font-display: swap;
            }
            @font-face {
              font-family: "YoiyaHarmony";
              src: url("$origin/fonts/HarmonyOS_Sans_SC_Bold.ttf") format("truetype");
              font-weight: 600 700;
              font-style: normal;
              font-display: swap;
            }
            </style>
        """.trimIndent()
        val shellBytes = buildDictShellHtml(extraHeadCss = fontFaceCss).toByteArray(StandardCharsets.UTF_8)

        server.createContext("/shell.html") { exchange ->
            try {
                exchange.responseHeaders.set("Content-Type", "text/html; charset=utf-8")
                exchange.responseHeaders.set("Cache-Control", "no-store")
                exchange.sendResponseHeaders(200, shellBytes.size.toLong())
                exchange.responseBody.use { it.write(shellBytes) }
            } catch (_: Throwable) {
                exchange.close()
            }
        }
        for ((route, resPath) in fontResourceMap) {
            server.createContext(route) { exchange ->
                try {
                    val bytes = fontCache.getOrPut(resPath) {
                        DesktopOsrDictPool::class.java.classLoader
                            .getResourceAsStream(resPath)
                            ?.use { it.readBytes() }
                            ?: ByteArray(0)
                    }
                    if (bytes.isEmpty()) {
                        exchange.sendResponseHeaders(404, -1)
                        exchange.close()
                    } else {
                        exchange.responseHeaders.set("Content-Type", "font/ttf")
                        exchange.responseHeaders.set("Access-Control-Allow-Origin", "*")
                        exchange.responseHeaders.set("Cache-Control", "public, max-age=31536000")
                        exchange.sendResponseHeaders(200, bytes.size.toLong())
                        exchange.responseBody.use { it.write(bytes) }
                    }
                } catch (_: Throwable) {
                    exchange.close()
                }
            }
        }
        server.createContext(DictMediaStore.MEDIA_URL_PREFIX) { exchange ->
            try {
                val rawPath = exchange.requestURI?.rawPath.orEmpty()
                val parsed = DictMediaStore.parseMediaRequestPath(rawPath)
                val media = parsed?.let { (dictId, relPath) ->
                    DictMediaStore.resolveMedia(
                        dictsDir = dictsDir,
                        dictId = dictId,
                        rawPath = relPath,
                        legacyFushiDir = legacyFushiDictsDir
                    )
                }
                if (media == null) {
                    exchange.sendResponseHeaders(404, -1)
                    exchange.close()
                } else {
                    exchange.responseHeaders.set("Content-Type", media.mimeType)
                    exchange.responseHeaders.set("Access-Control-Allow-Origin", "*")
                    exchange.responseHeaders.set("Cache-Control", "no-cache")
                    exchange.sendResponseHeaders(200, media.contentLength)
                    media.openStream().use { inp ->
                        exchange.responseBody.use { out ->
                            inp.copyTo(out)
                        }
                    }
                }
            } catch (_: Throwable) {
                runCatching { exchange.close() }
            }
        }
        server.executor = Executors.newFixedThreadPool(2) { r ->
            Thread(r, "Yoiya-OSR-Assets").apply { isDaemon = true }
        }
        server.start()
        localServer = server
        localOrigin = origin
        println("[Yoiya-OSR] Local asset server ready at $origin")
        return origin
    }

    private fun findSession(browser: CefBrowser?): OsrBrowserSession? {
        if (browser == null) return null
        return sessionList.firstOrNull { !it.disposed && it.matchesBrowser(browser) }
    }

    @Synchronized
    private fun ensureClient(): KCEFClient? {
        sharedClient?.let { return it }
        val client = try {
            KCEF.newClientOrNullBlocking()
        } catch (t: Throwable) {
            System.err.println("[Yoiya-OSR] newClient failed: ${t.message}")
            null
        } ?: return null

        val routerConfig = CefMessageRouter.CefMessageRouterConfig(
            "yoiyaCefQuery",
            "yoiyaCefQueryCancel"
        )
        val router = CefMessageRouter.create(routerConfig, object : CefMessageRouterHandlerAdapter() {
            override fun onQuery(
                browser: CefBrowser?,
                frame: CefFrame?,
                queryId: Long,
                request: String?,
                persistent: Boolean,
                callback: CefQueryCallback?
            ): Boolean {
                val sess = findSession(browser)
                if (sess != null && !request.isNullOrBlank()) {
                    sess.handleBridgeMessage(request)
                }
                callback?.success("ok")
                return true
            }
        })
        client.addMessageRouter(router)
        client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
            override fun onAfterCreated(browser: CefBrowser?) {
                findSession(browser)?.onBrowserCreated(browser)
            }
        })
        client.addLoadHandler(object : CefLoadHandlerAdapter() {
            override fun onLoadEnd(browser: CefBrowser?, frame: CefFrame?, httpStatusCode: Int) {
                if (frame?.isMain == true) {
                    findSession(browser)?.onMainFrameLoaded()
                }
            }
        })
        client.addRequestHandler(object : CefRequestHandlerAdapter() {
            override fun onBeforeBrowse(
                browser: CefBrowser?,
                frame: CefFrame?,
                request: CefRequest?,
                userGesture: Boolean,
                isRedirect: Boolean
            ): Boolean {
                val url = request?.url ?: return false
                val allowedOrigin = localOrigin
                if (
                    url.startsWith("about:blank", ignoreCase = true) ||
                    url.startsWith("data:", ignoreCase = true) ||
                    url.startsWith("https://yoiya.local/", ignoreCase = true) ||
                    (allowedOrigin.isNotEmpty() && url.startsWith("$allowedOrigin/", ignoreCase = true))
                ) {
                    return false
                }
                if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                    val sess = findSession(browser)
                    SwingUtilities.invokeLater {
                        sess?.activeExternalUrlHandler?.invoke(url)
                    }
                    return true
                }
                return false
            }
        })

        messageRouter = router
        sharedClient = client
        return client
    }

    @Synchronized
    fun getOrCreateSession(slotKey: String): OsrBrowserSession? {
        sessions[slotKey]?.takeIf { !it.disposed }?.let { return it }
        val client = ensureClient() ?: return null
        val origin = try {
            ensureHttpServer()
        } catch (t: Throwable) {
            System.err.println("[Yoiya-OSR] asset server failed: ${t.message}")
            return null
        }
        val created = try {
            OsrBrowserSession(slotKey = slotKey, client = client, initialUrl = "$origin/shell.html")
        } catch (t: Throwable) {
            System.err.println("[Yoiya-OSR] createBrowser($slotKey) failed: ${t.stackTraceToString()}")
            return null
        }
        sessions[slotKey] = created
        sessionList.add(created)
        println("[Yoiya-OSR] Created warm session '$slotKey'")
        return created
    }

    fun prewarm(slotKey: String) {
        getOrCreateSession(slotKey)
    }

    @Synchronized
    fun disposeAll() {
        for (s in sessionList) {
            s.dispose()
        }
        sessionList.clear()
        sessions.clear()
        try {
            messageRouter?.dispose()
        } catch (_: Throwable) {
        }
        messageRouter = null
        try {
            sharedClient?.dispose()
        } catch (_: Throwable) {
        }
        sharedClient = null
        try {
            localServer?.stop(0)
        } catch (_: Throwable) {
        }
        localServer = null
        localOrigin = ""
        try {
            resizeExecutor?.shutdownNow()
        } catch (_: Throwable) {
        }
        resizeExecutor = null
        fontCache.clear()
    }
}
