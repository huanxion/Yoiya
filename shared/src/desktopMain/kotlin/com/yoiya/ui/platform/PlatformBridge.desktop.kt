package com.yoiya.ui.platform

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import com.sun.jna.platform.win32.Advapi32
import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.Kernel32
import com.sun.jna.platform.win32.WinBase
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.platform.win32.WinReg
import com.yoiya.app.model.AppDisplayName
import com.yoiya.app.model.CoverColorExtraction
import com.yoiya.app.model.PickedFileData
import com.yoiya.app.model.SystemAccentInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

actual object PlatformInfo {
    actual val name: String = "Desktop (${System.getProperty("os.name") ?: "JVM"})"
    actual val isDesktop: Boolean = true
}

private const val WIN_REG_DWM = "Software\\Microsoft\\Windows\\DWM"
private const val WIN_REG_PERSONALIZE = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"
private const val WIN_REG_EXPLORER_ACCENT = "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\Accent"

private fun isWindowsOs(): Boolean =
    (System.getProperty("os.name") ?: "").lowercase().contains("win")

private fun readWinDword(subKey: String, valueName: String): Int? {
    return try {
        if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, subKey, valueName)) {
            Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, subKey, valueName)
        } else null
    } catch (_: Throwable) {
        null
    }
}

private fun queryWindowsAccentNow(): SystemAccentInfo {
    val fallback = SystemAccentInfo(hex = "#6750A4", isDark = false, source = "default")
    if (!isWindowsOs()) return fallback
    return try {
        // Windows stores AccentColor / AccentColorMenu as little-endian AABBGGRR (low byte = R).
        val accentRaw = readWinDword(WIN_REG_DWM, "AccentColor")
            ?: readWinDword(WIN_REG_EXPLORER_ACCENT, "AccentColorMenu")
            ?: 0
        val lightVal = readWinDword(WIN_REG_PERSONALIZE, "AppsUseLightTheme")
        val (hex, src) = if (accentRaw != 0) {
            val unsigned = accentRaw.toLong() and 0xFFFFFFFFL
            val r = (unsigned and 0xFFL).toInt()
            val g = ((unsigned ushr 8) and 0xFFL).toInt()
            val b = ((unsigned ushr 16) and 0xFFL).toInt()
            String.format("#%02X%02X%02X", r, g, b) to "windows-dwm"
        } else {
            fallback.hex to "default"
        }
        SystemAccentInfo(hex = hex, isDark = lightVal == 0, source = src)
    } catch (_: Throwable) {
        fallback
    }
}

@Composable
actual fun rememberSystemAccent(): SystemAccentInfo {
    var accent by remember { mutableStateOf(queryWindowsAccentNow()) }
    DisposableEffect(Unit) {
        if (!isWindowsOs()) return@DisposableEffect onDispose {}
        val stopEvent = Kernel32.INSTANCE.CreateEvent(null, true, false, null)
        val dwmEvent = Kernel32.INSTANCE.CreateEvent(null, false, false, null)
        val themeEvent = Kernel32.INSTANCE.CreateEvent(null, false, false, null)
        val dwmKeyRef = WinReg.HKEYByReference()
        val themeKeyRef = WinReg.HKEYByReference()
        val dwmOpenOk = try {
            Advapi32.INSTANCE.RegOpenKeyEx(
                WinReg.HKEY_CURRENT_USER,
                WIN_REG_DWM,
                0,
                WinNT.KEY_NOTIFY,
                dwmKeyRef
            ) == 0
        } catch (_: Throwable) { false }
        val themeOpenOk = try {
            Advapi32.INSTANCE.RegOpenKeyEx(
                WinReg.HKEY_CURRENT_USER,
                WIN_REG_PERSONALIZE,
                0,
                WinNT.KEY_NOTIFY,
                themeKeyRef
            ) == 0
        } catch (_: Throwable) { false }

        if (stopEvent == null || (!dwmOpenOk && !themeOpenOk)) {
            if (dwmOpenOk) runCatching { Advapi32.INSTANCE.RegCloseKey(dwmKeyRef.value) }
            if (themeOpenOk) runCatching { Advapi32.INSTANCE.RegCloseKey(themeKeyRef.value) }
            if (stopEvent != null) runCatching { Kernel32.INSTANCE.CloseHandle(stopEvent) }
            if (dwmEvent != null) runCatching { Kernel32.INSTANCE.CloseHandle(dwmEvent) }
            if (themeEvent != null) runCatching { Kernel32.INSTANCE.CloseHandle(themeEvent) }
            return@DisposableEffect onDispose {}
        }

        val activeHandles = mutableListOf<WinNT.HANDLE>(stopEvent)
        val dwmIdx = if (dwmOpenOk && dwmEvent != null) {
            activeHandles.add(dwmEvent)
            activeHandles.lastIndex
        } else -1
        val themeIdx = if (themeOpenOk && themeEvent != null) {
            activeHandles.add(themeEvent)
            activeHandles.lastIndex
        } else -1
        val handleArray = activeHandles.toTypedArray()

        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val watcher = Thread {
            try {
                while (!cancelled.get()) {
                    if (dwmIdx >= 0 && dwmEvent != null) {
                        Advapi32.INSTANCE.RegNotifyChangeKeyValue(
                            dwmKeyRef.value,
                            false,
                            WinNT.REG_NOTIFY_CHANGE_LAST_SET,
                            dwmEvent,
                            true
                        )
                    }
                    if (themeIdx >= 0 && themeEvent != null) {
                        Advapi32.INSTANCE.RegNotifyChangeKeyValue(
                            themeKeyRef.value,
                            false,
                            WinNT.REG_NOTIFY_CHANGE_LAST_SET,
                            themeEvent,
                            true
                        )
                    }
                    val waitRes = Kernel32.INSTANCE.WaitForMultipleObjects(
                        handleArray.size,
                        handleArray,
                        false,
                        WinBase.INFINITE
                    )
                    if (cancelled.get() || waitRes == WinBase.WAIT_OBJECT_0 || waitRes == WinBase.WAIT_FAILED) {
                        break
                    }
                    // Short debounce to coalesce rapid multi-value registry writes
                    Thread.sleep(60L)
                    if (cancelled.get()) break
                    val next = queryWindowsAccentNow()
                    javax.swing.SwingUtilities.invokeLater {
                        if (!cancelled.get()) {
                            val cur = accent
                            if (cur.hex != next.hex || cur.isDark != next.isDark || cur.source != next.source) {
                                accent = next.copy(revision = cur.revision + 1)
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                if (dwmOpenOk) runCatching { Advapi32.INSTANCE.RegCloseKey(dwmKeyRef.value) }
                if (themeOpenOk) runCatching { Advapi32.INSTANCE.RegCloseKey(themeKeyRef.value) }
                runCatching { Kernel32.INSTANCE.CloseHandle(stopEvent) }
                if (dwmEvent != null) runCatching { Kernel32.INSTANCE.CloseHandle(dwmEvent) }
                if (themeEvent != null) runCatching { Kernel32.INSTANCE.CloseHandle(themeEvent) }
            }
        }.apply {
            name = "Yoiya-WinAccentWatcher"
            isDaemon = true
            start()
        }

        onDispose {
            cancelled.set(true)
            runCatching { Kernel32.INSTANCE.SetEvent(stopEvent) }
            runCatching { watcher.join(300L) }
        }
    }
    return accent
}

@Composable
actual fun rememberPlatformNativeDynamicColorScheme(
    isDark: Boolean,
    refreshKey: Int
): ColorScheme? = null

actual suspend fun extractCoverColor(
    coverUrl: String,
    coversDir: File,
    coverRevision: Int
): CoverColorExtraction? = withContext(Dispatchers.IO) {
    val cacheKey = buildCoverColorCacheKey(coverUrl, coversDir, coverRevision)
    if (cacheKey != null) {
        getCachedCoverColor(cacheKey)?.let { return@withContext it }
    }
    val bytes = loadCoverBytes(coverUrl, coversDir) ?: return@withContext null
    try {
        val orig = ImageIO.read(ByteArrayInputStream(bytes)) ?: return@withContext null
        val targetSize = 128
        val scaled = BufferedImage(targetSize, targetSize, BufferedImage.TYPE_INT_ARGB)
        val g = scaled.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(orig, 0, 0, targetSize, targetSize, null)
        g.dispose()
        val pixels = scaled.getRGB(0, 0, targetSize, targetSize, null, 0, targetSize)
        val extracted = extractCoverColorFromArgbPixels(pixels)
        if (extracted != null && cacheKey != null) {
            putCachedCoverColor(cacheKey, extracted)
        }
        extracted
    } catch (_: Throwable) {
        null
    }
}

actual suspend fun extractDominantColor(coverUrl: String, coversDir: File): String? =
    extractCoverColor(coverUrl, coversDir, 0)?.hex

actual fun getLanUrls(port: Int): List<String> {
    val urls = mutableListOf<String>()
    try {
        val ifaces = NetworkInterface.getNetworkInterfaces()
        while (ifaces.hasMoreElements()) {
            val iface = ifaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            val addrs = iface.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress) {
                    urls.add("http://${addr.hostAddress}:$port")
                }
            }
        }
    } catch (_: Throwable) {
    }
    return urls.distinct()
}

@Composable
actual fun rememberMultiFilePicker(
    mimeTypes: List<String>,
    extensions: List<String>,
    onResult: (List<PickedFileData>) -> Unit
): () -> Unit {
    val scope = rememberCoroutineScope()
    return {
        scope.launch {
            val picked = withContext(Dispatchers.IO) {
                val files = pickFilesNativeOrSwing(
                    title = "选择文件",
                    extensions = extensions,
                    multiple = true
                )
                files.mapNotNull { f ->
                    try {
                        PickedFileData(name = f.name, bytes = f.readBytes())
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
            if (picked.isNotEmpty()) onResult(picked)
        }
    }
}

@Composable
actual fun rememberFolderFilesPicker(
    extensions: List<String>,
    onResult: (List<PickedFileData>) -> Unit
): () -> Unit {
    val scope = rememberCoroutineScope()
    val extSet = remember(extensions) { extensions.map { it.lowercase().trimStart('.') }.toSet() }
    return rememberDirectoryPicker(title = "选择文件夹") { dirPath ->
        if (dirPath.isNullOrBlank()) return@rememberDirectoryPicker
        scope.launch {
            val picked = withContext(Dispatchers.IO) {
                val root = File(dirPath)
                if (!root.exists() || !root.isDirectory) return@withContext emptyList()
                root.walkTopDown()
                    .maxDepth(5)
                    .filter { it.isFile }
                    .filter { extSet.isEmpty() || it.extension.lowercase() in extSet }
                    .take(300)
                    .mapNotNull { f ->
                        try {
                            PickedFileData(name = f.name, bytes = f.readBytes())
                        } catch (_: Throwable) {
                            null
                        }
                    }
                    .toList()
            }
            onResult(picked)
        }
    }
}

@Composable
actual fun rememberCompressedImagePicker(
    maxSizePx: Int,
    jpegQuality: Int,
    onResult: (dataUrl: String?) -> Unit
): () -> Unit {
    val scope = rememberCoroutineScope()
    return {
        scope.launch {
            val dataUrl = withContext(Dispatchers.IO) {
                val file = pickFilesNativeOrSwing(
                    title = "选择封面图片",
                    extensions = listOf("png", "jpg", "jpeg", "webp", "bmp", "gif"),
                    multiple = false
                ).firstOrNull() ?: return@withContext null
                try {
                    val orig = ImageIO.read(file) ?: return@withContext null
                    val maxDim = maxOf(orig.width, orig.height, 1)
                    val ratio = minOf(1.0, maxSizePx.toDouble() / maxDim.toDouble())
                    val w = maxOf(1, (orig.width * ratio).toInt())
                    val h = maxOf(1, (orig.height * ratio).toInt())
                    val scaled = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
                    val g = scaled.createGraphics()
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                    g.color = java.awt.Color.WHITE
                    g.fillRect(0, 0, w, h)
                    g.drawImage(orig, 0, 0, w, h, null)
                    g.dispose()

                    val bos = ByteArrayOutputStream()
                    val writers = ImageIO.getImageWritersByFormatName("jpeg")
                    if (writers.hasNext()) {
                        val writer = writers.next()
                        val param = writer.defaultWriteParam
                        param.compressionMode = ImageWriteParam.MODE_EXPLICIT
                        param.compressionQuality = (jpegQuality.coerceIn(50, 95)) / 100f
                        ImageIO.createImageOutputStream(bos).use { ios ->
                            writer.output = ios
                            writer.write(null, IIOImage(scaled, null, null), param)
                        }
                        writer.dispose()
                    } else {
                        ImageIO.write(scaled, "jpeg", bos)
                    }
                    "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bos.toByteArray())
                } catch (_: Throwable) {
                    null
                }
            }
            onResult(dataUrl)
        }
    }
}

private fun pickFilesNativeOrSwing(
    title: String,
    extensions: List<String>,
    multiple: Boolean
): Array<File> {
    var result: Array<File> = emptyArray()
    try {
        javax.swing.SwingUtilities.invokeAndWait {
            val dialog = java.awt.FileDialog(null as java.awt.Frame?, title, java.awt.FileDialog.LOAD)
            dialog.isMultipleMode = multiple
            if (extensions.isNotEmpty()) {
                val pattern = extensions.joinToString(";") { "*.$it" }
                dialog.file = pattern
                val extSet = extensions.map { it.lowercase() }.toSet()
                dialog.setFilenameFilter { _, name ->
                    val ext = name.substringAfterLast('.', "").lowercase()
                    ext in extSet
                }
            }
            dialog.isVisible = true
            result = dialog.files ?: emptyArray()
            dialog.dispose()
        }
        return result
    } catch (_: Throwable) {
        javax.swing.SwingUtilities.invokeAndWait {
            val chooser = JFileChooser()
            chooser.dialogTitle = title
            chooser.isMultiSelectionEnabled = multiple
            if (extensions.isNotEmpty()) {
                val label = extensions.joinToString(", ") { "*.$it" }
                chooser.fileFilter = FileNameExtensionFilter(label, *extensions.toTypedArray())
            }
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                result = if (multiple) chooser.selectedFiles else arrayOf(chooser.selectedFile)
            }
        }
        return result
    }
}

private val desktopHarmonyFontFamily: FontFamily? by lazy {
    val loader = PlatformInfo::class.java.classLoader
    fun loadFont(resourcePath: String, identity: String, weight: FontWeight) =
        loader.getResourceAsStream(resourcePath)?.use { stream ->
            Font(
                identity = identity,
                data = stream.readBytes(),
                weight = weight,
                style = FontStyle.Normal
            )
        }
    try {
        val regular = loadFont("fonts/HarmonyOS_Sans_SC_Regular.ttf", "HarmonyOS_Sans_SC_Regular", FontWeight.Normal)
        val medium = loadFont("fonts/HarmonyOS_Sans_SC_Medium.ttf", "HarmonyOS_Sans_SC_Medium", FontWeight.Medium)
        val semiBold = loadFont("fonts/HarmonyOS_Sans_SC_Medium.ttf", "HarmonyOS_Sans_SC_SemiBold", FontWeight.SemiBold)
        val bold = loadFont("fonts/HarmonyOS_Sans_SC_Bold.ttf", "HarmonyOS_Sans_SC_Bold", FontWeight.Bold)
        val fonts = listOfNotNull(regular, medium, semiBold, bold)
        if (fonts.isNotEmpty()) FontFamily(fonts) else null
    } catch (_: Throwable) {
        null
    }
}

actual fun platformDefaultFontFamily(): FontFamily? = desktopHarmonyFontFamily

actual fun platformJapaneseFontFamily(): FontFamily? = desktopHarmonyFontFamily

actual fun platformNoFontPaddingStyle(): PlatformTextStyle? = null

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
actual fun platformAnimatedDialogProperties(
    dismissOnBackPress: Boolean,
    dismissOnClickOutside: Boolean
): androidx.compose.ui.window.DialogProperties = androidx.compose.ui.window.DialogProperties(
    dismissOnBackPress = dismissOnBackPress,
    dismissOnClickOutside = dismissOnClickOutside,
    usePlatformDefaultWidth = false,
    scrimColor = androidx.compose.ui.graphics.Color.Transparent
)

@Composable
actual fun DisablePlatformDialogDim() {
    // Desktop scrim is already disabled via DialogProperties.scrimColor = Color.Transparent
}

private val desktopLxgwFontFamily: FontFamily? by lazy {
    val loader = PlatformInfo::class.java.classLoader
    val bytes: ByteArray? = try {
        loader.getResourceAsStream("fonts/LXGWWenKai-Regular.ttf")?.use { it.readBytes() }
    } catch (_: Throwable) {
        null
    } ?: run {
        val localAppData = System.getenv("LOCALAPPDATA")
        val f = if (!localAppData.isNullOrBlank()) {
            File(localAppData, "Microsoft/Windows/Fonts/LXGWWenKai-Regular.ttf")
        } else null
        if (f != null && f.exists() && f.isFile) {
            try { f.readBytes() } catch (_: Throwable) { null }
        } else null
    }
    if (bytes == null) return@lazy null
    try {
        FontFamily(
            Font(identity = "LXGWWenKai_Regular", data = bytes, weight = FontWeight.Normal, style = FontStyle.Normal),
            Font(identity = "LXGWWenKai_Medium", data = bytes, weight = FontWeight.Medium, style = FontStyle.Normal),
            Font(identity = "LXGWWenKai_SemiBold", data = bytes, weight = FontWeight.SemiBold, style = FontStyle.Normal),
            Font(identity = "LXGWWenKai_Bold", data = bytes, weight = FontWeight.Bold, style = FontStyle.Normal)
        )
    } catch (_: Throwable) {
        null
    }
}

fun preloadDesktopLxgwFont() {
    desktopLxgwFontFamily
}

@Composable
actual fun rememberLxgwFontFamily(): FontFamily? = desktopLxgwFontFamily

@Composable
actual fun rememberBinaryFilePicker(
    mimeTypes: List<String>,
    extensions: List<String>,
    tmpDir: File,
    onResult: (PickedBinaryFile?, error: String?) -> Unit
): () -> Unit {
    val scope = rememberCoroutineScope()
    return {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    val file = pickFilesNativeOrSwing(
                        title = "选择文件",
                        extensions = extensions,
                        multiple = false
                    ).firstOrNull() ?: return@withContext null to null
                    PickedBinaryFile(file = file, displayName = file.name, isTempCopy = false) to null
                } catch (err: Throwable) {
                    null to (err.message ?: err.toString())
                }
            }
            if (res.first != null || res.second != null) {
                onResult(res.first, res.second)
            }
        }
    }
}

@Composable
actual fun rememberBinaryFileSaver(
    onResult: (savedName: String?, error: String?) -> Unit
): (suggestedFilename: String, mimeType: String, sourceFile: File, deleteSourceAfter: Boolean) -> Unit {
    val scope = rememberCoroutineScope()
    return { suggestedFilename, _, sourceFile, deleteSourceAfter ->
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    val chosen = saveFileNativeOrSwing("保存文件", suggestedFilename)
                        ?: return@withContext null to null
                    sourceFile.inputStream().use { inp ->
                        chosen.outputStream().use { out ->
                            inp.copyTo(out)
                        }
                    }
                    chosen.name to null
                } catch (err: Throwable) {
                    null to (err.message ?: err.toString())
                } finally {
                    if (deleteSourceAfter) {
                        try {
                            sourceFile.delete()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
            if (res.first != null || res.second != null) {
                onResult(res.first, res.second)
            }
        }
    }
}

@Composable
actual fun rememberTextFileSaver(
    onResult: (savedName: String?, error: String?) -> Unit
): (suggestedFilename: String, mimeType: String, content: String) -> Unit {
    val scope = rememberCoroutineScope()
    return { suggestedFilename, _, content ->
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val chosenFile = saveFileNativeOrSwing("导出歌词", suggestedFilename)
                        ?: return@withContext null to null
                    chosenFile.writeText(content, Charsets.UTF_8)
                    chosenFile.name to null
                } catch (err: Throwable) {
                    null to (err.message ?: err.toString())
                }
            }
            if (result.first != null || result.second != null) {
                onResult(result.first, result.second)
            }
        }
    }
}

private fun saveFileNativeOrSwing(title: String, suggestedFilename: String): File? {
    var chosen: File? = null
    try {
        javax.swing.SwingUtilities.invokeAndWait {
            val dialog = java.awt.FileDialog(null as java.awt.Frame?, title, java.awt.FileDialog.SAVE)
            dialog.file = suggestedFilename
            dialog.isVisible = true
            val dir = dialog.directory
            val file = dialog.file
            if (dir != null && file != null) {
                chosen = File(dir, file)
            }
            dialog.dispose()
        }
        return chosen
    } catch (_: Throwable) {
        javax.swing.SwingUtilities.invokeAndWait {
            val chooser = JFileChooser()
            chooser.dialogTitle = title
            chooser.selectedFile = File(suggestedFilename)
            if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) {
                chosen = chooser.selectedFile
            }
        }
        return chosen
    }
}

@Composable
actual fun rememberExternalUrlOpener(): (String) -> Unit {
    val scope = rememberCoroutineScope()
    return { rawUrl ->
        val trimmed = rawUrl.trim()
        if (trimmed.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                try {
                    if (java.awt.Desktop.isDesktopSupported()) {
                        java.awt.Desktop.getDesktop().browse(java.net.URI(trimmed))
                    } else {
                        ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", trimmed).start()
                    }
                } catch (_: Throwable) {
                    try {
                        ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", trimmed).start()
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }
}

@Composable
actual fun rememberJapaneseSpeaker(): (String) -> Unit {
    return remember {
        { rawText: String ->
            val clean = rawText.trim()
            if (clean.isNotEmpty()) {
                Thread {
                    try {
                        val b64 = Base64.getEncoder().encodeToString(clean.toByteArray(Charsets.UTF_8))
                        val script = """
                            Add-Type -AssemblyName System.Speech
                            ${'$'}s = New-Object System.Speech.Synthesis.SpeechSynthesizer
                            ${'$'}v = ${'$'}s.GetInstalledVoices() | Where-Object { ${'$'}_.VoiceInfo.Culture.Name -like 'ja*' } | Select-Object -First 1
                            if (${'$'}v) { ${'$'}s.SelectVoice(${'$'}v.VoiceInfo.Name) }
                            ${'$'}s.Rate = -1
                            ${'$'}t = [System.Text.Encoding]::UTF8.GetString([System.Convert]::FromBase64String('$b64'))
                            ${'$'}s.Speak(${'$'}t)
                            ${'$'}s.Dispose()
                        """.trimIndent()
                        val proc = ProcessBuilder(
                            "powershell.exe",
                            "-NoProfile",
                            "-NonInteractive",
                            "-WindowStyle", "Hidden",
                            "-Command", script
                        ).redirectErrorStream(true).start()
                        proc.waitFor(12, TimeUnit.SECONDS)
                    } catch (_: Throwable) {
                    }
                }.apply {
                    isDaemon = true
                    start()
                }
            }
        }
    }
}

@Composable
actual fun rememberLocalizedAppName(): String = remember { AppDisplayName.current() }
