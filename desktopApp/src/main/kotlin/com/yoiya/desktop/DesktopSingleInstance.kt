package com.yoiya.desktop

import com.sun.jna.Native
import com.yoiya.app.model.AppDisplayName
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.platform.win32.WinUser
import java.awt.Frame
import java.awt.Window
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.JOptionPane
import javax.swing.SwingUtilities

/**
 * OS-level single-instance guard for Yoiya Desktop.
 *
 * Uses a kernel `FileLock` on `<dataDir>/.yoiya-desktop.lock` so stale files
 * after a crash never block relaunch, plus a loopback-only control socket so a
 * second launch brings the existing window to the foreground instead of colliding
 * with Chromium's `kcef-cache` ProcessSingleton lock.
 */
class DesktopSingleInstance private constructor(
    private val raf: RandomAccessFile,
    private val channel: FileChannel,
    private val fileLock: FileLock,
    private val portFile: File,
    private val serverSocket: ServerSocket,
    private val winMutexHandle: WinNT.HANDLE?
) {
    private val released = AtomicBoolean(false)

    @Volatile
    private var targetWindow: Window? = null

    init {
        Thread({
            while (!released.get()) {
                try {
                    val client = serverSocket.accept()
                    client.use { sock ->
                        sock.soTimeout = 1000
                        val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                        val line = reader.readLine()?.trim()
                        if (line == "FOCUS") {
                            focusRegisteredWindow()
                            sock.getOutputStream().write("OK\n".toByteArray(Charsets.UTF_8))
                            sock.getOutputStream().flush()
                        }
                    }
                } catch (_: Throwable) {
                    if (released.get()) break
                }
            }
        }, "yoiya-single-instance").apply {
            isDaemon = true
            start()
        }
    }

    fun registerWindow(window: Window?) {
        targetWindow = window
    }

    private fun focusRegisteredWindow() {
        val window = targetWindow ?: return
        SwingUtilities.invokeLater {
            try {
                if (window is Frame && (window.extendedState and Frame.ICONIFIED) != 0) {
                    window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
                }
                if (!window.isVisible) {
                    window.isVisible = true
                }
                if (isWindows()) {
                    runCatching {
                        val ptr = Native.getComponentPointer(window)
                        if (ptr != null) {
                            val hwnd = HWND(ptr)
                            User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_RESTORE)
                            User32.INSTANCE.SetForegroundWindow(hwnd)
                        }
                    }
                }
                val prevTop = window.isAlwaysOnTop
                window.isAlwaysOnTop = true
                window.toFront()
                window.requestFocus()
                window.isAlwaysOnTop = prevTop
            } catch (_: Throwable) {
            }
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        runCatching { serverSocket.close() }
        runCatching { if (portFile.exists()) portFile.delete() }
        runCatching { fileLock.release() }
        runCatching { channel.close() }
        runCatching { raf.close() }
        if (winMutexHandle != null) {
            runCatching { Kernel32.INSTANCE.CloseHandle(winMutexHandle) }
        }
    }

    companion object {
        private const val LOCK_FILENAME = ".yoiya-desktop.lock"
        private const val PORT_FILENAME = ".yoiya-desktop.port"
        const val WINDOWS_APP_MUTEX_NAME = "YoiyaSingleInstanceMutex"

        private fun isWindows(): Boolean =
            (System.getProperty("os.name") ?: "").lowercase().contains("win")

        fun acquireOrFocusExisting(
            dataDir: File,
            showDialogIfUnresponsive: Boolean = true
        ): DesktopSingleInstance? {
            dataDir.mkdirs()
            val lockFile = File(dataDir, LOCK_FILENAME)
            val portFile = File(dataDir, PORT_FILENAME)

            val raf = RandomAccessFile(lockFile, "rw")
            val channel = raf.channel
            val fileLock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null
            } catch (_: Throwable) {
                null
            }

            if (fileLock == null) {
                runCatching { channel.close() }
                runCatching { raf.close() }
                val focused = tryFocusExistingInstance(portFile)
                if (focused) {
                    println("[Yoiya] Existing instance focused; exiting duplicate launch.")
                } else if (showDialogIfUnresponsive) {
                    runCatching {
                        val appName = AppDisplayName.current()
                        JOptionPane.showMessageDialog(
                            null,
                            "$appName 桌面端已在运行中，请先切回或关闭现有窗口。",
                            appName,
                            JOptionPane.INFORMATION_MESSAGE
                        )
                    }
                }
                return null
            }

            val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
            val pid = runCatching { ProcessHandle.current().pid() }.getOrDefault(-1L)
            runCatching {
                portFile.writeText("${server.localPort}\n$pid", Charsets.UTF_8)
            }
            val winMutex = if (isWindows()) {
                runCatching {
                    Kernel32.INSTANCE.CreateMutex(null, false, WINDOWS_APP_MUTEX_NAME)
                }.onFailure { err ->
                    System.err.println("[Yoiya] Failed to create Win32 mutex $WINDOWS_APP_MUTEX_NAME: ${err.message}")
                }.getOrNull()
            } else {
                null
            }
            return DesktopSingleInstance(raf, channel, fileLock, portFile, server, winMutex)
        }

        private fun tryFocusExistingInstance(portFile: File): Boolean {
            val port = runCatching {
                if (!portFile.exists()) return false
                portFile.readLines(Charsets.UTF_8).firstOrNull()?.trim()?.toIntOrNull()
            }.getOrNull() ?: return false
            if (port !in 1..65535) return false

            return try {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress("127.0.0.1", port), 800)
                    sock.soTimeout = 800
                    sock.getOutputStream().write("FOCUS\n".toByteArray(Charsets.UTF_8))
                    sock.getOutputStream().flush()
                    val reply = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                        .readLine()?.trim()
                    reply == "OK"
                }
            } catch (_: Throwable) {
                false
            }
        }
    }
}
