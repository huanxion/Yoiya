package com.yoiya.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.yoiya.app.ai.AiTranslateService
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictionaryService
import com.yoiya.app.dict.FushiBlobReader
import com.yoiya.app.dict.JapaneseAnalyzer
import com.yoiya.app.model.AppDisplayName
import com.yoiya.app.model.PickedFileData
import com.yoiya.app.repo.YoiyaRepository
import com.yoiya.app.scrape.LyricsScraperService
import com.yoiya.ui.YoiyaApp
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveStickyHeader
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopWindowChrome
import com.yoiya.ui.platform.LocalDesktopWindowChrome
import com.yoiya.ui.platform.initYoiyaImageLoader
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.NavTab
import com.yoiya.ui.state.SettingsSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import java.io.File
import javax.imageio.ImageIO

private fun resolveDesktopDataDir(): File {
    val candidates = listOf(
        File("data"),
        File("../data")
    )
    for (c in candidates) {
        if (File(c, LocalDb.DB_FILENAME).exists() || File(c, LocalDb.LEGACY_DB_FILENAME).exists()) {
            return c.canonicalFile
        }
    }
    val localAppData = System.getenv("LOCALAPPDATA")
    return if (!localAppData.isNullOrBlank()) {
        val yoiyaRoot = File(localAppData, "Yoiya")
        val yoiyaData = File(yoiyaRoot, "data")
        val legacyRoot = File(localAppData, "TransEasy")
        val legacyData = File(legacyRoot, "data")
        if (!File(yoiyaData, LocalDb.DB_FILENAME).exists() && File(legacyData, LocalDb.LEGACY_DB_FILENAME).exists()) {
            if (!yoiyaRoot.exists() && runCatching { legacyRoot.renameTo(yoiyaRoot) }.getOrDefault(false)) {
                yoiyaData
            } else {
                legacyData
            }
        } else {
            yoiyaData.apply { mkdirs() }
        }
    } else {
        val home = System.getProperty("user.home")
        val yoiyaRoot = File(home, ".yoiya")
        val yoiyaData = File(yoiyaRoot, "data")
        val legacyRoot = File(home, ".transeasy")
        val legacyData = File(legacyRoot, "data")
        if (!File(yoiyaData, LocalDb.DB_FILENAME).exists() && File(legacyData, LocalDb.LEGACY_DB_FILENAME).exists()) {
            if (!yoiyaRoot.exists() && runCatching { legacyRoot.renameTo(yoiyaRoot) }.getOrDefault(false)) {
                yoiyaData
            } else {
                legacyData
            }
        } else {
            yoiyaData.apply { mkdirs() }
        }
    }
}

fun main() {
    System.setProperty("java.net.useSystemProxies", "true")
    System.setProperty("sun.awt.noerasebackground", "true")
    val dataDir = resolveDesktopDataDir()
    val instanceLock = DesktopSingleInstance.acquireOrFocusExisting(dataDir) ?: return
    initYoiyaImageLoader()
    if (System.getProperty("skiko.renderApi").isNullOrBlank()) {
        val override = (System.getenv("YOIYA_RENDER_API") ?: System.getenv("TRANSEASY_RENDER_API"))
            ?.trim().orEmpty()
        System.setProperty("skiko.renderApi", override.ifEmpty { "OPENGL" })
    }
    application {
        val localDb = remember { LocalDb(dataDir) }
        val blobReader = remember { FushiBlobReader(localDb.fushiDictsDir, localDb.dictsDir) }
        val dictService = remember { DictionaryService(localDb, blobReader) }
        val scraper = remember { LyricsScraperService(localDb) }
        val ai = remember { AiTranslateService() }
        val repository = remember {
            YoiyaRepository(
                localDb = localDb,
                blobReader = blobReader,
                dictService = dictService,
                scraper = scraper,
                ai = ai,
                runtimeLabel = "Desktop JVM (sqlite-jdbc 直连)"
            )
        }

        remember {
            com.yoiya.ui.components.dict.DesktopOsrDictPool.configureMediaDirs(localDb.dictsDir, localDb.fushiDictsDir)
            com.yoiya.ui.components.dict.DesktopKcefManager.ensureInitialized(dataDir)
            Thread {
                JapaneseAnalyzer.warmUp()
                com.yoiya.ui.platform.preloadDesktopLxgwFont()
            }.start()
            true
        }

        DisposableEffect(Unit) {
            onDispose {
                com.yoiya.ui.components.dict.DesktopKcefManager.dispose()
                repository.stopLanHostServer()
                dictService.dictPool.closeAll()
                blobReader.closeAll()
                localDb.close()
                instanceLock.release()
            }
        }

        val initialBounds = remember {
            runCatching {
                val work = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
                val w = minOf(1200, (work.width * 0.88).toInt()).coerceAtLeast(minOf(480, work.width))
                val h = minOf(780, (work.height * 0.88).toInt()).coerceAtLeast(minOf(520, work.height))
                w.dp to h.dp
            }.getOrElse { 1120.dp to 720.dp }
        }
        val windowState = rememberWindowState(
            width = initialBounds.first,
            height = initialBounds.second,
            position = WindowPosition(Alignment.Center)
        )
        val appScope = rememberCoroutineScope()
        val store = remember { AppStore(repository, appScope) }
        val appIconPainter = remember {
            runCatching {
                val stream = object {}.javaClass.classLoader?.getResourceAsStream("icons/yoiya_256.png")
                stream?.use { BitmapPainter(ImageIO.read(it).toComposeImageBitmap()) }
            }.getOrNull()
        }

        Window(
            onCloseRequest = ::exitApplication,
            title = remember { AppDisplayName.current() },
            icon = appIconPainter,
            undecorated = true,
            transparent = false,
            state = windowState,
            onPreviewKeyEvent = { event ->
                if (event.type != KeyEventType.KeyDown) return@Window false
                val ctrl = event.isCtrlPressed
                val shift = event.isShiftPressed
                if (event.key == Key.Escape && store.overlayBackHandler?.invoke() == true) {
                    return@Window true
                }
                if (store.isEditorVisible) {
                    when {
                        ctrl && !shift && event.key == Key.Z -> {
                            store.editorActions?.undo()
                            return@Window true
                        }
                        (ctrl && shift && event.key == Key.Z) || (ctrl && event.key == Key.Y) -> {
                            store.editorActions?.redo()
                            return@Window true
                        }
                        ctrl && event.key == Key.S -> {
                            store.editorActions?.saveNow()
                            return@Window true
                        }
                        (ctrl && !shift && event.key == Key.J) || (event.isAltPressed && event.key == Key.DirectionDown) -> {
                            store.editorActions?.jumpNextUntranslated()
                            return@Window true
                        }
                        ctrl && event.key == Key.C -> {
                            if (store.editorActions?.copyRubySelection() == true) {
                                return@Window true
                            }
                            return@Window false
                        }
                        event.key == Key.Escape -> {
                            if (store.editorActions?.handleBack() == true) return@Window true
                            store.closeEditor()
                            return@Window true
                        }
                    }
                }
                when {
                    ctrl && event.key == Key.N -> {
                        store.setNewSongModalOpen(true); true
                    }
                    ctrl && event.key == Key.Comma -> {
                        store.selectTab(NavTab.Settings); true
                    }
                    ctrl && event.key == Key.One -> {
                        store.selectTab(NavTab.Projects); true
                    }
                    ctrl && event.key == Key.Two -> {
                        store.selectTab(NavTab.Dictionary); true
                    }
                    ctrl && event.key == Key.Three -> {
                        store.selectTab(NavTab.Search); true
                    }
                    ctrl && event.key == Key.Four -> {
                        store.selectTab(NavTab.Settings); true
                    }
                    ctrl && event.key == Key.F -> {
                        store.requestFocusSearch(); true
                    }
                    event.key == Key.F5 || (ctrl && event.key == Key.R) -> {
                        store.refreshProjects()
                        store.notify("已刷新项目列表")
                        true
                    }
                    event.key == Key.Escape -> {
                        when {
                            store.newSongOpen -> {
                                val handled = store.newSongBackHandler?.invoke() ?: false
                                if (!handled) store.setNewSongModalOpen(false)
                                true
                            }
                            store.isEditorVisible -> { store.closeEditor(); true }
                            else -> false
                        }
                    }
                    else -> false
                }
            }
        ) {
            var isDragOver by remember { mutableStateOf(false) }
            val isWindows = remember { (System.getProperty("os.name") ?: "").lowercase().contains("win") }
            var nativeMaximized by remember { mutableStateOf(false) }
            var nativeMaxHovered by remember { mutableStateOf(false) }
            var nativeCloseHovered by remember { mutableStateOf(false) }
            var framelessHook by remember { mutableStateOf<WindowsFramelessHook?>(null) }

            LaunchedEffect(window) {
                window.minimumSize = Dimension(480, 520)
                runCatching {
                    val cl = object {}.javaClass.classLoader
                    val images = listOf(16, 24, 32, 48, 64, 128, 256).mapNotNull { size ->
                        cl?.getResourceAsStream("icons/yoiya_${size}.png")?.use { ImageIO.read(it) }
                    }
                    if (images.isNotEmpty()) {
                        window.iconImages = images
                    }
                }
                instanceLock.registerWindow(window)
            }

            // Win11 native frameless merged-titlebar hook (rounded corners, shadow, resize, Aero Snap, Snap Layouts, HTCLOSE)
            DisposableEffect(window) {
                val hook = WindowsFramelessHook(
                    window = window,
                    onMaximizedChanged = { nativeMaximized = it },
                    onMaxButtonHoverChanged = { nativeMaxHovered = it },
                    onCloseButtonHoverChanged = { nativeCloseHovered = it },
                    onCloseRequested = ::exitApplication
                )
                hook.install()
                framelessHook = hook
                onDispose {
                    framelessHook = null
                    hook.uninstall()
                }
            }

            // Native AWT drag-and-drop import for .txt references and .zip dictionaries
            DisposableEffect(window) {
                val dropTarget = object : DropTarget() {
                    init {
                        addDropTargetListener(object : DropTargetAdapter() {
                            override fun dragEnter(dtde: DropTargetDragEvent) {
                                if (dtde.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                                    isDragOver = true
                                    dtde.acceptDrag(DnDConstants.ACTION_COPY)
                                } else {
                                    dtde.rejectDrag()
                                }
                            }

                            override fun dragExit(dte: DropTargetEvent) {
                                isDragOver = false
                            }

                            override fun drop(dtde: DropTargetDropEvent) {
                                isDragOver = false
                                try {
                                    dtde.acceptDrop(DnDConstants.ACTION_COPY)
                                    @Suppress("UNCHECKED_CAST")
                                    val files = (dtde.transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>)
                                        ?.filter { it.isFile }
                                        .orEmpty()
                                    dtde.dropComplete(true)

                                    val txts = files.filter { it.name.lowercase().endsWith(".txt") }
                                    val zips = files.filter { it.name.lowercase().endsWith(".zip") }
                                    if (txts.isEmpty() && zips.isEmpty()) {
                                        store.notify("暂仅支持拖入 .txt 参考歌词 或 .zip 词典包")
                                        return
                                    }
                                    appScope.launch {
                                        if (txts.isNotEmpty()) {
                                            try {
                                                val picked = withContext(Dispatchers.IO) {
                                                    txts.map { PickedFileData(it.name, it.readBytes()) }
                                                }
                                                val res = repository.importReferenceFiles(picked, annotateRuby = true)
                                                store.refreshProjects()
                                                store.notify("已拖入导入 ${res.count} 首参考歌词")
                                            } catch (err: Throwable) {
                                                store.notify("参考歌词导入失败：${err.message}")
                                            }
                                        }
                                        if (zips.isNotEmpty()) {
                                            try {
                                                val picked = withContext(Dispatchers.IO) {
                                                    zips.map { PickedFileData(it.name, it.readBytes()) }
                                                }
                                                val jobs = repository.importLocalDictFiles(picked)
                                                store.selectTab(NavTab.Settings)
                                                store.selectSettingsSection(SettingsSection.Dictionaries)
                                                store.notify("已加入 ${jobs.size} 个词典包导入队列")
                                            } catch (err: Throwable) {
                                                store.notify("词典导入失败：${err.message}")
                                            }
                                        }
                                    }
                                } catch (err: Throwable) {
                                    dtde.dropComplete(false)
                                    store.notify("拖拽导入失败：${err.message}")
                                }
                            }
                        })
                    }
                }
                val prev = window.dropTarget
                window.dropTarget = dropTarget
                onDispose { window.dropTarget = prev }
            }

            val chrome = remember(windowState.placement, isWindows, nativeMaximized, nativeMaxHovered, nativeCloseHovered, framelessHook) {
                DesktopWindowChrome(
                    isMaximized = if (isWindows) nativeMaximized else (windowState.placement == WindowPlacement.Maximized),
                    isMaximizeHovered = isWindows && nativeMaxHovered,
                    isCloseHovered = isWindows && nativeCloseHovered,
                    nativeSnapLayoutsSupported = isWindows,
                    onMinimize = {
                        if (!isWindows || framelessHook?.minimize() != true) {
                            windowState.isMinimized = true
                        }
                    },
                    onToggleMaximize = {
                        if (!isWindows || framelessHook?.toggleMaximize() != true) {
                            windowState.placement = if (windowState.placement == WindowPlacement.Maximized) {
                                WindowPlacement.Floating
                            } else {
                                WindowPlacement.Maximized
                            }
                        }
                    },
                    onClose = ::exitApplication,
                    onTitleBarBoundsChanged = { framelessHook?.updateTitleBarRect(it) },
                    onMinButtonBoundsChanged = { framelessHook?.updateMinButtonRect(it) },
                    onMaxButtonBoundsChanged = { framelessHook?.updateMaxButtonRect(it) },
                    onCloseButtonBoundsChanged = { framelessHook?.updateCloseButtonRect(it) },
                    draggableArea = { mod, content ->
                        if (isWindows) {
                            Box(
                                modifier = mod.onGloballyPositioned { coords ->
                                    framelessHook?.updateTitleBarRect(coords.boundsInWindow())
                                }
                            ) { content() }
                        } else {
                            WindowDraggableArea(modifier = mod) { content() }
                        }
                    }
                )
            }

            CompositionLocalProvider(LocalDesktopWindowChrome provides chrome) {
                Box(modifier = Modifier.fillMaxSize()) {
                    YoiyaApp(store = store)

                    // Drag-and-drop visual feedback overlay
                    if (isDragOver) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.96f),
                                border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
                                shadowElevation = 12.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 44.dp, vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        LucideIcons.Upload,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Text(
                                        "松开以导入文件",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp
                                    )
                                    Text(
                                        "支持 .txt 参考歌词 与 .zip 词典包（可一次拖入多个）",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
