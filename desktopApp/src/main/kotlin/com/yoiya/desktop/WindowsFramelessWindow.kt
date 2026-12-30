package com.yoiya.desktop

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.geometry.Rect
import com.sun.jna.Callback
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.BaseTSD.LONG_PTR
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.LRESULT
import com.sun.jna.platform.win32.WinDef.POINT
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinDef.WPARAM
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import javax.swing.SwingUtilities
import kotlin.math.roundToInt

@Structure.FieldOrder("cxLeftWidth", "cxRightWidth", "cyTopHeight", "cyBottomHeight")
private class DwmMargins(
    @JvmField var cxLeftWidth: Int = 0,
    @JvmField var cxRightWidth: Int = 0,
    @JvmField var cyTopHeight: Int = 0,
    @JvmField var cyBottomHeight: Int = 0
) : Structure()

@Structure.FieldOrder("cbSize", "dwFlags", "hwndTrack", "dwHoverTime")
private class TrackMouseEventStruct(
    @JvmField var cbSize: Int = 0,
    @JvmField var dwFlags: Int = 0,
    @JvmField var hwndTrack: HWND? = null,
    @JvmField var dwHoverTime: Int = 0
) : Structure()

private interface DwmapiLib : StdCallLibrary {
    fun DwmExtendFrameIntoClientArea(hwnd: HWND, pMarInset: DwmMargins): Int
    fun DwmSetWindowAttribute(hwnd: HWND, dwAttribute: Int, pvAttribute: Pointer, cbAttribute: Int): Int

    companion object {
        val INSTANCE: DwmapiLib? = runCatching {
            Native.load("dwmapi", DwmapiLib::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }.getOrNull()
    }
}

private interface User32Ex : StdCallLibrary {
    fun GetWindowLongPtrW(hWnd: HWND, nIndex: Int): LONG_PTR
    fun SetWindowLongPtrW(hWnd: HWND, nIndex: Int, dwNewLong: LONG_PTR): LONG_PTR
    fun SetWindowLongPtrW(hWnd: HWND, nIndex: Int, lpNewWndProc: Callback): LONG_PTR
    fun CallWindowProcW(lpPrevWndFunc: LONG_PTR, hWnd: HWND, msg: Int, wParam: WPARAM, lParam: LPARAM): LRESULT
    fun IsZoomed(hWnd: HWND): Boolean
    fun SetWindowPos(hWnd: HWND, hWndInsertAfter: HWND?, X: Int, Y: Int, cx: Int, cy: Int, uFlags: Int): Boolean
    fun EnumChildWindows(hWndParent: HWND, lpEnumFunc: WinUser.WNDENUMPROC, data: Pointer?): Boolean
    fun TrackMouseEvent(lpEventTrack: TrackMouseEventStruct): Boolean
    fun GetDpiForWindow(hWnd: HWND): Int
    fun ScreenToClient(hWnd: HWND, lpPoint: POINT): Boolean

    companion object {
        val INSTANCE: User32Ex? = runCatching {
            Native.load("user32", User32Ex::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }.getOrNull()
    }
}

private interface WinWndProc : Callback {
    fun callback(hWnd: HWND, msg: Int, wParam: WPARAM, lParam: LPARAM): LRESULT
}

/**
 * Windows 11 frameless merged-titlebar hook:
 * - Removes native title bar via WM_NCCALCSIZE while keeping WS_CAPTION / WS_THICKFRAME
 * - Preserves DWM rounded corners, drop shadow, Aero Snap, Win11 Snap Layouts, native animations
 * - Insets maximized client rect to monitor rcWork so top-right close button satisfies Fitts's law
 * - Routes HTCAPTION / HTMAXBUTTON / resize-border WM_NCHITTEST from child SkiaLayer HWNDs to parent
 */
class WindowsFramelessHook(
    private val window: ComposeWindow,
    private val onMaximizedChanged: (Boolean) -> Unit = {},
    private val onMaxButtonHoverChanged: (Boolean) -> Unit = {},
    private val onCloseButtonHoverChanged: (Boolean) -> Unit = {},
    private val onCloseRequested: () -> Unit = {}
) {
    private var parentHwnd: HWND? = null
    private var origParentProc: LONG_PTR? = null
    private var parentProcRef: WinWndProc? = null
    private val childHooks = mutableListOf<Triple<HWND, LONG_PTR, WinWndProc>>()
    private val hookedChildHwnds = mutableSetOf<Long>()
    private var installed = false

    @Volatile private var titleBarRect: Rect? = null
    @Volatile private var minBtnRect: Rect? = null
    @Volatile private var maxBtnRect: Rect? = null
    @Volatile private var closeBtnRect: Rect? = null
    @Volatile private var maxBtnHovered = false
    @Volatile private var maxBtnPressed = false
    @Volatile private var closeBtnHovered = false
    @Volatile private var closeBtnPressed = false

    fun updateTitleBarRect(rect: Rect) { titleBarRect = rect }
    fun updateMinButtonRect(rect: Rect) { minBtnRect = rect }
    fun updateMaxButtonRect(rect: Rect) { maxBtnRect = rect }
    fun updateCloseButtonRect(rect: Rect) { closeBtnRect = rect }

    fun minimize(): Boolean {
        val hwnd = parentHwnd ?: return false
        if (!installed) return false
        return runCatching {
            User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_MINIMIZE)
            true
        }.getOrDefault(false)
    }

    fun toggleMaximize(): Boolean {
        val hwnd = parentHwnd ?: return false
        val u32 = User32Ex.INSTANCE ?: return false
        if (!installed) return false
        return runCatching {
            val zoomed = u32.IsZoomed(hwnd)
            User32.INSTANCE.ShowWindow(hwnd, if (zoomed) WinUser.SW_RESTORE else WinUser.SW_MAXIMIZE)
            true
        }.getOrDefault(false)
    }

    fun install() {
        val os = (System.getProperty("os.name") ?: "").lowercase()
        if (!os.contains("win")) return
        val u32 = User32Ex.INSTANCE ?: return
        val dwm = DwmapiLib.INSTANCE

        try {
            val ptrLong = window.windowHandle
            if (ptrLong == 0L) return
            val hwnd = HWND(Pointer(ptrLong))
            parentHwnd = hwnd

            // Keep native frame styles so Win11 Aero Snap, Snap Layouts, animations & shadows stay active
            val curStyle = u32.GetWindowLongPtrW(hwnd, GWL_STYLE).toLong()
            val newStyle = curStyle or
                WS_CAPTION or
                WS_THICKFRAME or
                WS_MINIMIZEBOX or
                WS_MAXIMIZEBOX or
                WS_SYSMENU
            u32.SetWindowLongPtrW(hwnd, GWL_STYLE, LONG_PTR(newStyle))

            // Enable Win11 rounded corners (DWMWA_WINDOW_CORNER_PREFERENCE = 33, DWMWCP_ROUND = 2)
            if (dwm != null) {
                runCatching {
                    val cornerMem = Memory(4)
                    cornerMem.setInt(0, DWMWCP_ROUND)
                    dwm.DwmSetWindowAttribute(hwnd, DWMWA_WINDOW_CORNER_PREFERENCE, cornerMem, 4)
                }
                runCatching {
                    val margins = DwmMargins(0, 0, 1, 0)
                    dwm.DwmExtendFrameIntoClientArea(hwnd, margins)
                }
            }

            // Subclass top-level parent window
            val prevProc = u32.GetWindowLongPtrW(hwnd, GWL_WNDPROC)
            origParentProc = prevProc
            val myParentProc = object : WinWndProc {
                override fun callback(hWnd: HWND, msg: Int, wParam: WPARAM, lParam: LPARAM): LRESULT {
                    return try {
                        handleParentMessage(u32, prevProc, hWnd, msg, wParam, lParam)
                    } catch (_: Throwable) {
                        u32.CallWindowProcW(prevProc, hWnd, msg, wParam, lParam)
                    }
                }
            }
            parentProcRef = myParentProc
            u32.SetWindowLongPtrW(hwnd, GWL_WNDPROC, myParentProc)

            // Subclass existing child HWNDs (SkiaLayer AWT canvas)
            hookChildWindows(u32, hwnd)

            // Recompute non-client frame immediately and clamp initial non-maximized bounds to work area
            u32.SetWindowPos(
                hwnd,
                null,
                0,
                0,
                0,
                0,
                SWP_FRAMECHANGED or SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER
            )
            val zoomed = u32.IsZoomed(hwnd)
            if (!zoomed) {
                clampWindowToWorkArea(hwnd)
            }
            SwingUtilities.invokeLater { onMaximizedChanged(zoomed) }
            installed = true
        } catch (_: Throwable) {
            // Safely degrade if running under unexpected OS / JVM security policy
        }
    }

    private fun hookChildWindows(u32: User32Ex, hwnd: HWND) {
        runCatching {
            val childProcCallback = WinUser.WNDENUMPROC { childHwnd, _ ->
                val rawPtr = Pointer.nativeValue(childHwnd.pointer)
                if (rawPtr != 0L && hookedChildHwnds.add(rawPtr)) {
                    runCatching {
                        val prevChild = u32.GetWindowLongPtrW(childHwnd, GWL_WNDPROC)
                        if (prevChild.toLong() != 0L) {
                            val myChildProc = object : WinWndProc {
                                override fun callback(h: HWND, m: Int, w: WPARAM, l: LPARAM): LRESULT {
                                    if (m == WM_NCHITTEST) {
                                        val hit = computeHitTest(u32, hwnd, l)
                                        if (hit != HTCLIENT) {
                                            return LRESULT(HTTRANSPARENT.toLong())
                                        }
                                    }
                                    return u32.CallWindowProcW(prevChild, h, m, w, l)
                                }
                            }
                            childHooks.add(Triple(childHwnd, prevChild, myChildProc))
                            u32.SetWindowLongPtrW(childHwnd, GWL_WNDPROC, myChildProc)
                        }
                    }
                }
                true
            }
            u32.EnumChildWindows(hwnd, childProcCallback, null)
        }
    }

    private fun setMaxButtonHovered(hWnd: HWND, u32: User32Ex, hovered: Boolean) {
        if (hovered) {
            if (!maxBtnHovered) {
                maxBtnHovered = true
                SwingUtilities.invokeLater { onMaxButtonHoverChanged(true) }
            }
            runCatching {
                val tme = TrackMouseEventStruct(
                    cbSize = TrackMouseEventStruct().size(),
                    dwFlags = TME_NONCLIENT or TME_LEAVE,
                    hwndTrack = hWnd,
                    dwHoverTime = 0
                )
                u32.TrackMouseEvent(tme)
            }
        } else if (maxBtnHovered) {
            maxBtnHovered = false
            SwingUtilities.invokeLater { onMaxButtonHoverChanged(false) }
        }
    }

    private fun setCloseButtonHovered(hWnd: HWND, u32: User32Ex, hovered: Boolean) {
        if (hovered) {
            if (!closeBtnHovered) {
                closeBtnHovered = true
                SwingUtilities.invokeLater { onCloseButtonHoverChanged(true) }
            }
            runCatching {
                val tme = TrackMouseEventStruct(
                    cbSize = TrackMouseEventStruct().size(),
                    dwFlags = TME_NONCLIENT or TME_LEAVE,
                    hwndTrack = hWnd,
                    dwHoverTime = 0
                )
                u32.TrackMouseEvent(tme)
            }
        } else if (closeBtnHovered) {
            closeBtnHovered = false
            SwingUtilities.invokeLater { onCloseButtonHoverChanged(false) }
        }
    }

    private fun clampWindowToWorkArea(hwnd: HWND) {
        val u32 = User32Ex.INSTANCE ?: return
        val hMon = User32.INSTANCE.MonitorFromWindow(hwnd, WinUser.MONITOR_DEFAULTTONEAREST) ?: return
        val mi = WinUser.MONITORINFO()
        mi.cbSize = mi.size()
        if (!User32.INSTANCE.GetMonitorInfo(hMon, mi).booleanValue()) return
        val work = mi.rcWork
        val workW = work.right - work.left
        val workH = work.bottom - work.top
        if (workW <= 0 || workH <= 0) return

        val rect = RECT()
        if (!User32.INSTANCE.GetWindowRect(hwnd, rect)) return
        val curW = rect.right - rect.left
        val curH = rect.bottom - rect.top
        val targetW = curW.coerceAtMost(workW)
        val targetH = curH.coerceAtMost(workH)
        val targetX = rect.left.coerceIn(work.left, (work.right - targetW).coerceAtLeast(work.left))
        val targetY = rect.top.coerceIn(work.top, (work.bottom - targetH).coerceAtLeast(work.top))
        if (targetX != rect.left || targetY != rect.top || targetW != curW || targetH != curH) {
            u32.SetWindowPos(hwnd, null, targetX, targetY, targetW, targetH, SWP_NOZORDER)
        }
    }

    private fun handleParentMessage(
        u32: User32Ex,
        prevProc: LONG_PTR,
        hWnd: HWND,
        msg: Int,
        wParam: WPARAM,
        lParam: LPARAM
    ): LRESULT {
        when (msg) {
            WM_GETMINMAXINFO -> {
                val hMon = User32.INSTANCE.MonitorFromWindow(hWnd, WinUser.MONITOR_DEFAULTTONEAREST)
                val mi = WinUser.MONITORINFO()
                mi.cbSize = mi.size()
                if (hMon != null && User32.INSTANCE.GetMonitorInfo(hMon, mi).booleanValue()) {
                    val work = mi.rcWork
                    val mon = mi.rcMonitor
                    val workW = (work.right - work.left).coerceAtLeast(1)
                    val workH = (work.bottom - work.top).coerceAtLeast(1)
                    val dpi = runCatching { u32.GetDpiForWindow(hWnd).takeIf { it > 0 } ?: 96 }.getOrDefault(96)
                    val minW = ((480 * dpi) / 96).coerceAtMost(workW)
                    val minH = ((520 * dpi) / 96).coerceAtMost(workH)
                    val mmiPtr = Pointer(lParam.toLong())
                    // ptMaxSize
                    mmiPtr.setInt(8, workW)
                    mmiPtr.setInt(12, workH)
                    // ptMaxPosition
                    mmiPtr.setInt(16, work.left - mon.left)
                    mmiPtr.setInt(20, work.top - mon.top)
                    // ptMinTrackSize
                    mmiPtr.setInt(24, minW)
                    mmiPtr.setInt(28, minH)
                    // ptMaxTrackSize (prevents non-maximized window from ever exceeding monitor work area)
                    mmiPtr.setInt(32, workW)
                    mmiPtr.setInt(36, workH)
                    return LRESULT(0)
                }
            }

            WM_NCCALCSIZE -> {
                if (wParam.toLong() != 0L) {
                    if (u32.IsZoomed(hWnd)) {
                        // Fit maximized client rect to monitor work area across all DPIs
                        val rectPtr = Pointer(lParam.toLong())
                        val hMon = User32.INSTANCE.MonitorFromWindow(hWnd, WinUser.MONITOR_DEFAULTTONEAREST)
                        val mi = WinUser.MONITORINFO()
                        mi.cbSize = mi.size()
                        if (hMon != null && User32.INSTANCE.GetMonitorInfo(hMon, mi).booleanValue()) {
                            val work = mi.rcWork
                            val mon = mi.rcMonitor
                            val autoHideAdjust = if (
                                work.left == mon.left &&
                                work.top == mon.top &&
                                work.right == mon.right &&
                                work.bottom == mon.bottom
                            ) 1 else 0
                            rectPtr.setInt(0, work.left)
                            rectPtr.setInt(4, work.top)
                            rectPtr.setInt(8, work.right)
                            rectPtr.setInt(12, work.bottom - autoHideAdjust)
                        }
                    }
                    return LRESULT(0)
                }
            }

            WM_NCHITTEST -> {
                return LRESULT(computeHitTest(u32, hWnd, lParam).toLong())
            }

            WM_NCMOUSEMOVE -> {
                val ht = wParam.toInt()
                setMaxButtonHovered(hWnd, u32, ht == HTMAXBUTTON)
                setCloseButtonHovered(hWnd, u32, ht == HTCLOSE)
            }

            WM_NCMOUSELEAVE, WM_MOUSEMOVE -> {
                setMaxButtonHovered(hWnd, u32, false)
                setCloseButtonHovered(hWnd, u32, false)
            }

            WM_NCLBUTTONDOWN -> {
                when (wParam.toInt()) {
                    HTMAXBUTTON -> {
                        maxBtnPressed = true
                        // Swallow to prevent DefWindowProc drawing legacy non-client button chrome
                        return LRESULT(0)
                    }
                    HTCLOSE -> {
                        closeBtnPressed = true
                        return LRESULT(0)
                    }
                }
            }

            WM_NCLBUTTONUP -> {
                when (wParam.toInt()) {
                    HTMAXBUTTON -> {
                        val wasPressed = maxBtnPressed
                        maxBtnPressed = false
                        if (wasPressed) toggleMaximize()
                        return LRESULT(0)
                    }
                    HTCLOSE -> {
                        val wasPressed = closeBtnPressed
                        closeBtnPressed = false
                        if (wasPressed) SwingUtilities.invokeLater { onCloseRequested() }
                        return LRESULT(0)
                    }
                }
            }

            WM_SIZE -> {
                hookChildWindows(u32, hWnd)
                val state = wParam.toInt()
                if (state == SIZE_MAXIMIZED || state == SIZE_RESTORED) {
                    val zoomed = state == SIZE_MAXIMIZED
                    maxBtnPressed = false
                    closeBtnPressed = false
                    setMaxButtonHovered(hWnd, u32, false)
                    setCloseButtonHovered(hWnd, u32, false)
                    SwingUtilities.invokeLater { onMaximizedChanged(zoomed) }
                }
            }

            WM_PARENTNOTIFY -> {
                hookChildWindows(u32, hWnd)
            }
        }
        return u32.CallWindowProcW(prevProc, hWnd, msg, wParam, lParam)
    }

    private fun rectContains(rect: Rect?, x: Float, y: Float): Boolean {
        if (rect == null || rect.width <= 0f || rect.height <= 0f) return false
        return x >= rect.left && x < rect.right && y >= rect.top && y < rect.bottom
    }

    private fun computeHitTest(u32: User32Ex, hWnd: HWND, lParam: LPARAM): Int {
        val screenX = (lParam.toLong() and 0xFFFFL).toShort().toInt()
        val screenY = ((lParam.toLong() ushr 16) and 0xFFFFL).toShort().toInt()
        val zoomed = u32.IsZoomed(hWnd)

        // Priority 1: outer resize border ONLY when not maximized (ensures top-right 1x1px hits Close when maximized)
        if (!zoomed) {
            val resizeHit = hitTestResizeBorder(u32, hWnd, screenX, screenY)
            if (resizeHit != HTCLIENT) {
                return resizeHit
            }
        }

        // Priority 2: title bar buttons & drag area in physical client pixels
        val pt = POINT(screenX, screenY)
        if (u32.ScreenToClient(hWnd, pt)) {
            val cx = pt.x.toFloat()
            val cy = pt.y.toFloat()
            val closeR = closeBtnRect
            if (closeR != null && closeR.width > 0f && closeR.height > 0f) {
                if (if (zoomed) (cx >= closeR.left && cy < closeR.bottom) else (cx >= closeR.left && cx <= closeR.right + 1f && cy >= closeR.top && cy < closeR.bottom)) {
                    return HTCLOSE
                }
            }
            val maxR = maxBtnRect
            if (maxR != null && maxR.width > 0f && maxR.height > 0f) {
                if (if (zoomed) (cx >= maxR.left && cx < maxR.right && cy < maxR.bottom) else rectContains(maxR, cx, cy)) {
                    return HTMAXBUTTON
                }
            }
            val minR = minBtnRect
            if (minR != null && minR.width > 0f && minR.height > 0f) {
                if (if (zoomed) (cx >= minR.left && cx < minR.right && cy < minR.bottom) else rectContains(minR, cx, cy)) {
                    return HTCLIENT
                }
            }
            val titleR = titleBarRect
            if (titleR != null && titleR.width > 0f && titleR.height > 0f) {
                if (if (zoomed) (cy < titleR.bottom) else rectContains(titleR, cx, cy)) {
                    return HTCAPTION
                }
            }
        }

        return HTCLIENT
    }

    private fun hitTestResizeBorder(u32: User32Ex, hWnd: HWND, x: Int, y: Int): Int {
        val rect = RECT()
        if (!User32.INSTANCE.GetWindowRect(hWnd, rect)) return HTCLIENT
        val dpi = runCatching { u32.GetDpiForWindow(hWnd).takeIf { it > 0 } ?: 96 }.getOrDefault(96)
        val edge = ((5 * dpi) / 96f).roundToInt().coerceAtLeast(4)
        val corner = ((10 * dpi) / 96f).roundToInt().coerceAtLeast(8)

        val onLeftEdge = x in rect.left until (rect.left + edge)
        val onRightEdge = x in (rect.right - edge) until rect.right
        val onTopEdge = y in rect.top until (rect.top + edge)
        val onBottomEdge = y in (rect.bottom - edge) until rect.bottom

        val nearLeft = x in rect.left until (rect.left + corner)
        val nearRight = x in (rect.right - corner) until rect.right
        val nearTop = y in rect.top until (rect.top + corner)
        val nearBottom = y in (rect.bottom - corner) until rect.bottom

        return when {
            nearTop && nearLeft -> HTTOPLEFT
            nearTop && nearRight -> HTTOPRIGHT
            nearBottom && nearLeft -> HTBOTTOMLEFT
            nearBottom && nearRight -> HTBOTTOMRIGHT
            onLeftEdge -> HTLEFT
            onRightEdge -> HTRIGHT
            onTopEdge -> HTTOP
            onBottomEdge -> HTBOTTOM
            else -> HTCLIENT
        }
    }

    fun uninstall() {
        if (!installed) return
        installed = false
        val u32 = User32Ex.INSTANCE ?: return
        childHooks.forEach { (child, orig, _) ->
            runCatching { u32.SetWindowLongPtrW(child, GWL_WNDPROC, orig) }
        }
        childHooks.clear()
        hookedChildHwnds.clear()
        val hwnd = parentHwnd
        val orig = origParentProc
        if (hwnd != null && orig != null && orig.toLong() != 0L) {
            runCatching { u32.SetWindowLongPtrW(hwnd, GWL_WNDPROC, orig) }
        }
        parentProcRef = null
    }

    companion object {
        private const val GWL_WNDPROC = -4
        private const val GWL_STYLE = -16

        private const val WS_CAPTION = 0x00C00000L
        private const val WS_THICKFRAME = 0x00040000L
        private const val WS_MINIMIZEBOX = 0x00020000L
        private const val WS_MAXIMIZEBOX = 0x00010000L
        private const val WS_SYSMENU = 0x00080000L

        private const val WM_SIZE = 0x0005
        private const val WM_GETMINMAXINFO = 0x0024
        private const val WM_NCCALCSIZE = 0x0083
        private const val WM_NCHITTEST = 0x0084
        private const val WM_NCMOUSEMOVE = 0x00A0
        private const val WM_NCLBUTTONDOWN = 0x00A1
        private const val WM_NCLBUTTONUP = 0x00A2
        private const val WM_MOUSEMOVE = 0x0200
        private const val WM_PARENTNOTIFY = 0x0210
        private const val WM_NCMOUSELEAVE = 0x02A2

        private const val SIZE_RESTORED = 0
        private const val SIZE_MAXIMIZED = 2

        private const val TME_LEAVE = 0x00000002
        private const val TME_NONCLIENT = 0x00000010

        private const val HTTRANSPARENT = -1
        private const val HTCLIENT = 1
        private const val HTCAPTION = 2
        private const val HTMAXBUTTON = 9
        private const val HTLEFT = 10
        private const val HTRIGHT = 11
        private const val HTTOP = 12
        private const val HTTOPLEFT = 13
        private const val HTTOPRIGHT = 14
        private const val HTBOTTOM = 15
        private const val HTBOTTOMLEFT = 16
        private const val HTBOTTOMRIGHT = 17
        private const val HTCLOSE = 20

        private const val SWP_NOSIZE = 0x0001
        private const val SWP_NOMOVE = 0x0002
        private const val SWP_NOZORDER = 0x0004
        private const val SWP_FRAMECHANGED = 0x0020

        private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
        private const val DWMWCP_ROUND = 2
    }
}
