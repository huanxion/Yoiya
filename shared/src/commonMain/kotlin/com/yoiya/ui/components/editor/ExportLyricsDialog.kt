package com.yoiya.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoiya.app.model.SongProject
import com.yoiya.ui.components.ExpressiveDialog
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.rememberTextFileSaver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun sanitizeFilename(raw: String): String {
    val cleaned = raw.trim()
        .replace(Regex("[\\\\/:*?\"<>|]+"), "_")
        .replace(Regex("\\s+"), " ")
        .trim('.')
    return cleaned.ifBlank { "yoiya_lyrics" }.take(80)
}

@Composable
fun ExportLyricsDialog(
    project: SongProject,
    initialLayout: String,
    formatExport: (SongProject, format: String, layout: String) -> String,
    onEnsureSaved: suspend () -> Unit,
    onNotify: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var exportLayout by remember { mutableStateOf(if (initialLayout == "interleaved") "interleaved" else "stanza") }
    var exportFormat by remember { mutableStateOf("txt") }
    var savingFile by remember { mutableStateOf(false) }

    val previewText = remember(project, exportFormat, exportLayout) {
        formatExport(project, exportFormat, exportLayout)
    }
    var copied by remember(previewText) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

    val saveTextFile = rememberTextFileSaver { savedName, error ->
        savingFile = false
        when {
            error != null -> onNotify("导出失败：$error")
            !savedName.isNullOrBlank() -> {
                onNotify("已导出：$savedName")
                onDismiss()
            }
        }
    }

    fun triggerSave(fmt: String) {
        if (savingFile) return
        savingFile = true
        scope.launch {
            onEnsureSaved()
            val content = formatExport(project, fmt, exportLayout)
            val baseName = sanitizeFilename(
                if (project.translatedTitle.isNotBlank()) "${project.title}_${project.translatedTitle}"
                else project.title
            )
            val ext = if (fmt == "md") "md" else "txt"
            val mime = if (fmt == "md") "text/markdown" else "text/plain"
            saveTextFile("$baseName.$ext", mime, content)
            // If user cancels file dialog on Desktop without callback firing, unlock button soon
            savingFile = false
        }
    }

    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "预览与导出歌词",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "可直接复制全文，或导出为 TXT / Markdown 文件",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveSegmentedControl(
                        options = listOf("stanza" to "一段一段", "interleaved" to "一句一句"),
                        selected = exportLayout,
                        onSelect = { exportLayout = it },
                        height = 36.dp,
                        horizontalPadding = 10.dp,
                        fontSizeSp = 11.5f
                    )
                    Spacer(Modifier.weight(1f))
                    ExpressiveSegmentedControl(
                        options = listOf("txt" to "TXT", "md" to "MD"),
                        selected = exportFormat,
                        onSelect = { exportFormat = it },
                        height = 36.dp,
                        horizontalPadding = 12.dp,
                        fontSizeSp = 11.5f
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 200.dp, max = 380.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            RoundedCornerShape(16.dp)
                        )
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    SelectionContainer {
                        Text(
                            text = previewText,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            fontFamily = if (exportFormat == "md") FontFamily.Monospace else LocalTextStyle.current.fontFamily,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpressiveTonalButton(
                        text = "复制",
                        icon = if (copied) LucideIcons.Check else LucideIcons.Copy,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                        onClick = {
                            clipboard.setText(AnnotatedString(previewText))
                            copied = true
                        }
                    )
                    ExpressiveOutlinedButton(
                        text = ".txt",
                        icon = LucideIcons.Download,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                        enabled = !savingFile,
                        onClick = { triggerSave("txt") }
                    )
                    ExpressiveFilledButton(
                        text = ".md",
                        icon = LucideIcons.Download,
                        modifier = Modifier.weight(1f),
                        height = 36.dp,
                        enabled = !savingFile,
                        onClick = { triggerSave("md") }
                    )
                }
            }
        }
    }
}
