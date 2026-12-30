package com.yoiya.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoiya.app.model.PickedFileData
import com.yoiya.app.repo.YoiyaRepository
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.rememberDirectoryPicker
import com.yoiya.ui.platform.rememberFolderFilesPicker
import com.yoiya.ui.platform.rememberMultiFilePicker
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaRadius
import kotlinx.coroutines.launch

@Composable
fun ImportRefDialog(
    open: Boolean,
    initialDirHint: String,
    repository: YoiyaRepository,
    initialTargetKind: String = "reference",
    onOpenProject: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onImported: () -> Unit,
    onNotify: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val pasteFocus = remember { FocusRequester() }

    var targetKind by remember(open, initialTargetKind) {
        mutableStateOf(if (initialTargetKind == "project") "project" else "reference")
    }
    var sourceMode by remember(open) { mutableStateOf("file") } // file | paste
    var dirPath by remember(open) { mutableStateOf(initialDirHint) }
    var pasteTitle by remember(open) { mutableStateOf("") }
    var pasteTranslatedTitle by remember(open) { mutableStateOf("") }
    var pasteContent by remember(open) { mutableStateOf("") }
    var annotateRuby by remember(open) { mutableStateOf(true) }
    var importing by remember(open) { mutableStateOf(false) }
    var resultMsg by remember(open) { mutableStateOf("") }
    var lastImportedProjectId by remember(open) { mutableStateOf<String?>(null) }

    val targetLabel = if (targetKind == "project") "翻译" else "参考库"

    val pickRefDirectory = rememberDirectoryPicker(title = "选择歌词文件夹") { path ->
        if (!path.isNullOrBlank()) dirPath = path
    }

    fun importPickedTxtFiles(picked: List<PickedFileData>, emptyMsg: String) {
        val txtFiles = picked.filter { it.name.lowercase().endsWith(".txt") }
        if (txtFiles.isEmpty()) {
            onNotify(emptyMsg)
            return
        }
        importing = true
        resultMsg = ""
        lastImportedProjectId = null
        scope.launch {
            try {
                val res = repository.importReferenceFiles(txtFiles, annotateRuby, targetKind)
                onImported()
                resultMsg = "成功导入 ${res.count} 首到「$targetLabel」" +
                    if (res.failed.isNotEmpty()) "，失败 ${res.failed.size} 首" else ""
                onNotify("已导入 ${res.count} 首到「$targetLabel」")
            } catch (err: Throwable) {
                onNotify("导入失败：${err.message}")
            } finally {
                importing = false
            }
        }
    }

    fun submitPasted(openAfter: Boolean) {
        if (pasteContent.isBlank() || importing) return
        importing = true
        resultMsg = ""
        lastImportedProjectId = null
        scope.launch {
            try {
                val proj = repository.importPastedLyrics(
                    content = pasteContent,
                    targetKind = targetKind,
                    title = pasteTitle,
                    translatedTitle = pasteTranslatedTitle,
                    annotateRuby = annotateRuby
                )
                onImported()
                if (openAfter && onOpenProject != null) {
                    onNotify("已导入「${proj.title}」到「$targetLabel」")
                    onDismiss()
                    onOpenProject(proj.id)
                } else {
                    lastImportedProjectId = proj.id
                    resultMsg = "成功导入「${proj.title}」到「$targetLabel」"
                    onNotify("已导入「${proj.title}」")
                    pasteContent = ""
                    pasteTitle = ""
                    pasteTranslatedTitle = ""
                }
            } catch (err: Throwable) {
                onNotify("导入失败：${err.message ?: err}")
            } finally {
                importing = false
            }
        }
    }

    val pickFiles = rememberMultiFilePicker(
        mimeTypes = listOf("text/plain", "text/*"),
        extensions = listOf("txt")
    ) { picked ->
        importPickedTxtFiles(picked, "请选择 .txt 文件")
    }

    val pickFolderFiles = rememberFolderFilesPicker(
        extensions = listOf("txt")
    ) { picked ->
        importPickedTxtFiles(picked, "所选文件夹中未找到 .txt 文件")
    }

    ExpressiveDialog(
        visible = open,
        onDismissRequest = onDismiss
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            tonalElevation = 0.dp,
            border = YoiyaBorder.cardBorder(),
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "导入歌词",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(20.dp))
                    }
                }

                // Target selector: 我的翻译 / 参考库
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("导入到", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ExpressiveSegmentedControl(
                        options = listOf("project" to "我的翻译", "reference" to "参考库"),
                        selected = targetKind,
                        onSelect = { targetKind = it },
                        fullWidth = true,
                        height = 36.dp,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Source mode selector: 文件 / 粘贴文本
                ExpressiveSegmentedControl(
                    options = listOf("file" to "文件 / 文件夹", "paste" to "粘贴文本"),
                    selected = sourceMode,
                    onSelect = { sourceMode = it },
                    fullWidth = true,
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "自动识别纯日文、「日文段 / 空行 / 中文段」与「一句日文 / 一句中文」交替三种排版。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { annotateRuby = !annotateRuby },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = annotateRuby, onCheckedChange = { annotateRuby = it })
                    Text(
                        text = "导入时自动为日文生成 Ruby 假名注音",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                if (sourceMode == "file") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !importing) { pickFiles() },
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = YoiyaBorder.cardBorder()
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 22.dp, horizontal = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = LucideIcons.Upload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            )
                            Text(
                                text = "点击选择多个 .txt 歌词文件",
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "支持一次选中多首导入到「$targetLabel」",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    if (PlatformInfo.isDesktop) {
                        ExpressiveCard(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            elevation = 0.dp,
                            contentPadding = 14.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    LucideIcons.FolderInput,
                                    null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("从本机文件夹路径批量导入", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                            Box(modifier = Modifier.padding(top = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ExpressiveFormField(
                                        value = dirPath,
                                        onValueChange = { dirPath = it },
                                        placeholder = "例如：D:\\Lyrics\\参考翻译",
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    ExpressiveOutlinedButton(
                                        text = "浏览…",
                                        height = 36.dp,
                                        onClick = pickRefDirectory
                                    )
                                    ExpressiveTonalButton(
                                        text = if (importing) "导入中…" else "导入",
                                        height = 36.dp,
                                        enabled = !importing && dirPath.isNotBlank(),
                                        onClick = {
                                            importing = true
                                            resultMsg = ""
                                            lastImportedProjectId = null
                                            scope.launch {
                                                try {
                                                    val res = repository.importReferenceDir(dirPath, annotateRuby, targetKind)
                                                    onImported()
                                                    resultMsg = "成功批量导入 ${res.count} 首到「$targetLabel」" +
                                                        if (res.failed.isNotEmpty()) "，失败 ${res.failed.size} 首" else ""
                                                    onNotify("已批量导入 ${res.count} 首到「$targetLabel」")
                                                } catch (err: Throwable) {
                                                    onNotify("目录导入失败：${err.message}")
                                                } finally {
                                                    importing = false
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !importing) { pickFolderFiles() },
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = YoiyaBorder.cardBorder()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (importing) {
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        imageVector = LucideIcons.FolderInput,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text("选择文件夹批量导入", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(
                                        "自动扫描并导入目录及其子目录下的全部 .txt 文件",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Paste mode
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExpressiveFormField(
                            value = pasteTitle,
                            onValueChange = { pasteTitle = it },
                            label = "曲名（留空自动识别）",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        ExpressiveFormField(
                            value = pasteTranslatedTitle,
                            onValueChange = { pasteTranslatedTitle = it },
                            label = "中文译名（可选）",
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("歌词文本", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ExpressiveTonalButton(
                            text = "粘贴剪贴板",
                            icon = LucideIcons.ClipboardPaste,
                            height = 36.dp,
                            onClick = {
                                val clip = clipboard.getText()?.text.orEmpty()
                                if (clip.isNotEmpty()) pasteContent = clip
                            }
                        )
                    }

                    var pasteFocused by remember { mutableStateOf(false) }
                    val fieldShape = RoundedCornerShape(YoiyaRadius.Field)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp, max = 260.dp)
                            .clip(fieldShape)
                            .background(
                                if (pasteFocused) MaterialTheme.colorScheme.surfaceContainerLowest
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            )
                            .border(
                                border = if (pasteFocused) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                else YoiyaBorder.cardBorder(),
                                shape = fieldShape
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { runCatching { pasteFocus.requestFocus() } }
                            .padding(12.dp)
                    ) {
                        if (pasteContent.isEmpty()) {
                            Text(
                                text = "粘贴纯日文、段对段双语或句对句交替歌词…",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                            )
                        }
                        BasicTextField(
                            value = pasteContent,
                            onValueChange = { pasteContent = it },
                            textStyle = LocalTextStyle.current.copy(
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 136.dp)
                                .verticalScroll(rememberScrollState())
                                .focusRequester(pasteFocus)
                                .onFocusChanged { pasteFocused = it.isFocused }
                        )
                    }
                }

                if (resultMsg.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = resultMsg,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            val pid = lastImportedProjectId
                            if (pid != null && onOpenProject != null) {
                                ExpressiveOutlinedButton(
                                    text = "打开编辑",
                                    height = 36.dp,
                                    onClick = {
                                        requestDismiss()
                                        onOpenProject(pid)
                                    }
                                )
                            }
                        }
                    }
                }

                // Unified 36dp footer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(text = "关闭", height = 36.dp, onClick = requestDismiss)
                    if (sourceMode == "paste") {
                        ExpressiveTonalButton(
                            text = if (importing) "导入中…" else "导入",
                            height = 36.dp,
                            enabled = !importing && pasteContent.isNotBlank(),
                            onClick = { submitPasted(openAfter = false) }
                        )
                        if (onOpenProject != null) {
                            ExpressiveFilledButton(
                                text = "导入并编辑",
                                icon = LucideIcons.Check,
                                height = 36.dp,
                                enabled = !importing && pasteContent.isNotBlank(),
                                onClick = { submitPasted(openAfter = true) }
                            )
                        }
                    }
                }
            }
        }
    }
}
