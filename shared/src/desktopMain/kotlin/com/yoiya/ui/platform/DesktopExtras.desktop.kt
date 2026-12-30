package com.yoiya.ui.platform

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

actual fun Modifier.desktopHandCursor(): Modifier = this.pointerHoverIcon(PointerIcon.Hand)

actual fun Modifier.desktopHorizontalResizeCursor(): Modifier =
    this.pointerHoverIcon(PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)))

@OptIn(ExperimentalFoundationApi::class)
@Composable
actual fun DesktopTooltip(
    text: String,
    content: @Composable () -> Unit
) {
    TooltipArea(
        tooltip = {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                shadowElevation = 4.dp
            ) {
                Text(
                    text = text,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        },
        delayMillis = 420,
        content = content
    )
}

@Composable
private fun desktopScrollbarStyle() = LocalScrollbarStyle.current.copy(
    thickness = 8.dp,
    unhoverColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
    hoverColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    shape = CircleShape
)

private class SafeScrollbarAdapter(
    private val delegate: ScrollbarAdapter
) : ScrollbarAdapter {
    override val viewportSize: Double
        get() {
            val v = try { delegate.viewportSize } catch (_: Throwable) { 0.0 }
            return if (v.isFinite() && v > 0.0) v else 1.0
        }

    override val contentSize: Double
        get() {
            val vp = viewportSize
            val v = try { delegate.contentSize } catch (_: Throwable) { 0.0 }
            return if (v.isFinite() && v > 0.0) maxOf(v, vp) else vp
        }

    override val scrollOffset: Double
        get() {
            val c = contentSize
            val vp = viewportSize
            val maxOff = (c - vp).coerceAtLeast(0.0)
            if (maxOff <= 0.0) return 0.0
            val v = try { delegate.scrollOffset } catch (_: Throwable) { 0.0 }
            return if (v.isFinite()) v.coerceIn(0.0, maxOff) else 0.0
        }

    override suspend fun scrollTo(scrollOffset: Double) {
        if (!scrollOffset.isFinite()) return
        val maxOff = (contentSize - viewportSize).coerceAtLeast(0.0)
        try {
            delegate.scrollTo(scrollOffset.coerceIn(0.0, maxOff))
        } catch (_: Throwable) {
        }
    }
}

@Composable
actual fun BoxScope.DesktopVerticalScrollbar(
    scrollState: ScrollState,
    modifier: Modifier
) {
    val rawAdapter = rememberScrollbarAdapter(scrollState)
    val safeAdapter = remember(rawAdapter) { SafeScrollbarAdapter(rawAdapter) }
    VerticalScrollbar(
        adapter = safeAdapter,
        modifier = modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(end = 5.dp, top = 6.dp, bottom = 6.dp),
        style = desktopScrollbarStyle()
    )
}

@Composable
actual fun BoxScope.DesktopVerticalScrollbar(
    lazyListState: LazyListState,
    modifier: Modifier
) {
    val rawAdapter = rememberScrollbarAdapter(lazyListState)
    val safeAdapter = remember(rawAdapter) { SafeScrollbarAdapter(rawAdapter) }
    VerticalScrollbar(
        adapter = safeAdapter,
        modifier = modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(end = 5.dp, top = 6.dp, bottom = 6.dp),
        style = desktopScrollbarStyle()
    )
}

@Composable
actual fun BoxScope.DesktopVerticalScrollbar(
    lazyGridState: LazyGridState,
    modifier: Modifier
) {
    val rawAdapter = rememberScrollbarAdapter(lazyGridState)
    val safeAdapter = remember(rawAdapter) { SafeScrollbarAdapter(rawAdapter) }
    VerticalScrollbar(
        adapter = safeAdapter,
        modifier = modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(end = 5.dp, top = 6.dp, bottom = 6.dp),
        style = desktopScrollbarStyle()
    )
}

@Composable
actual fun rememberDirectoryPicker(
    title: String,
    onResult: (String?) -> Unit
): () -> Unit {
    val scope = rememberCoroutineScope()
    return {
        scope.launch {
            val selected = withContext(Dispatchers.IO) {
                val os = (System.getProperty("os.name") ?: "").lowercase()
                if (os.contains("win")) {
                    try {
                        val safeTitle = title.replace("'", "''")
                        val ps = """
                            Add-Type -AssemblyName System.Windows.Forms
                            [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
                            __d = New-Object System.Windows.Forms.FolderBrowserDialog
                            __d.Description = '$safeTitle'
                            __d.UseDescriptionForTitle = __true
                            __d.ShowNewFolderButton = __true
                            if (__d.ShowDialog() -eq [System.Windows.Forms.DialogResult]::OK) {
                                Write-Output __d.SelectedPath
                            }
                        """.trimIndent().replace("__", "$")
                        val proc = ProcessBuilder(
                            "powershell.exe",
                            "-NoProfile",
                            "-NonInteractive",
                            "-STA",
                            "-Command",
                            ps
                        ).redirectErrorStream(false).start()
                        val out = proc.inputStream.bufferedReader(Charsets.UTF_8).readText().trim()
                        proc.waitFor()
                        out.takeIf { it.isNotBlank() && File(it).isDirectory }
                    } catch (_: Throwable) {
                        fallbackSwingDirectoryPicker(title)
                    }
                } else {
                    fallbackSwingDirectoryPicker(title)
                }
            }
            onResult(selected)
        }
    }
}

private fun fallbackSwingDirectoryPicker(title: String): String? {
    var chosen: File? = null
    SwingUtilities.invokeAndWait {
        val chooser = JFileChooser()
        chooser.dialogTitle = title
        chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
            chosen = chooser.selectedFile
        }
    }
    return chosen?.absolutePath
}
