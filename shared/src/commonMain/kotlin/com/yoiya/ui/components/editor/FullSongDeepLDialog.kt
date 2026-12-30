package com.yoiya.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.yoiya.app.model.LyricBlock
import com.yoiya.app.model.LyricLine
import com.yoiya.app.model.SongProject
import com.yoiya.ui.components.ExpressiveDialog
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveProgressBar
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class DeepLBatchRequest(
    val lines: List<String>,
    val stanzaIds: List<String>,
    val contextText: String?,
    val targetLang: String,
    val sourceLang: String,
    val onProgress: (done: Int, total: Int, stage: String) -> Unit,
    val onPartialTranslated: (Map<Int, String>) -> Unit
)

private data class SongDeepLItem(
    val stanzaLabel: String,
    val stanzaKey: String,
    val songOrder: Int,
    val line: LyricLine
)

@Composable
fun FullSongDeepLDialog(
    project: SongProject,
    lyricFont: FontFamily?,
    translateBatchFn: suspend (DeepLBatchRequest) -> List<String>,
    onApplyMap: (Map<String, String>) -> Unit,
    onNotify: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    val allItems = remember(project.blocks) {
        buildList {
            var order = 0
            project.blocks.forEachIndexed { bIdx, blk ->
                when (blk) {
                    is LyricBlock.StanzaBlock -> {
                        val key = "b${bIdx}_s0"
                        val lbl = blk.stanza.title.ifBlank { "段落" }
                        blk.stanza.lines.forEach { l ->
                            if (l.plainText.isNotBlank()) {
                                add(SongDeepLItem(lbl, key, order++, l))
                            }
                        }
                    }
                    is LyricBlock.SectionBlock -> blk.stanzas.forEachIndexed { sIdx, s ->
                        val key = "b${bIdx}_s${sIdx}"
                        val lbl = listOf(blk.title, s.title).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "分区" }
                        s.lines.forEach { l ->
                            if (l.plainText.isNotBlank()) {
                                add(SongDeepLItem(lbl, key, order++, l))
                            }
                        }
                    }
                }
            }
        }
    }

    var mode by remember { mutableStateOf("untranslated") } // untranslated | all
    val targetItems = remember(allItems, mode) {
        if (mode == "untranslated") allItems.filter { it.line.translation.isBlank() } else allItems
    }
    val translatedMap = remember { mutableStateMapOf<String, String>() }
    var running by remember { mutableStateOf(false) }
    var doneCount by remember { mutableIntStateOf(0) }
    var totalCount by remember { mutableIntStateOf(0) }
    var stageLabel by remember { mutableStateOf("正在整曲提交翻译…") }
    var errorMsg by remember { mutableStateOf("") }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var runGeneration by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose {
            runGeneration += 1
            activeJob?.cancel()
        }
    }

    fun startTranslate() {
        if (targetItems.isEmpty() || running) return
        val currentGen = runGeneration + 1
        runGeneration = currentGen
        running = true
        errorMsg = ""
        doneCount = 0
        totalCount = targetItems.size
        stageLabel = "正在整曲提交翻译…"
        translatedMap.clear()
        val snapshot = targetItems.toList()
        val stanzaGroupIds = buildList(snapshot.size) {
            var groupIdx = 0
            snapshot.forEachIndexed { i, item ->
                if (i > 0) {
                    val prev = snapshot[i - 1]
                    if (item.stanzaKey != prev.stanzaKey || item.songOrder != prev.songOrder + 1) {
                        groupIdx += 1
                    }
                }
                add("g$groupIdx")
            }
        }
        val fullSongContext = if (snapshot.size < allItems.size) {
            buildString {
                var prevKey: String? = null
                for (item in allItems) {
                    val sanitized = item.line.plainText.replace(Regex("[\r\n]+"), " ").trim()
                    if (sanitized.isEmpty()) continue
                    if (prevKey != null) {
                        append(if (item.stanzaKey == prevKey) "\n" else "\n\n")
                    }
                    append(sanitized)
                    prevKey = item.stanzaKey
                }
            }.ifBlank { null }
        } else {
            null
        }
        val job = scope.launch {
            try {
                val outputs = translateBatchFn(
                    DeepLBatchRequest(
                        lines = snapshot.map { it.line.plainText },
                        stanzaIds = stanzaGroupIds,
                        contextText = fullSongContext,
                        targetLang = "ZH",
                        sourceLang = "JA",
                        onProgress = { done, _, stage ->
                            scope.launch(Dispatchers.Main.immediate) {
                                if (runGeneration == currentGen && running) {
                                    doneCount = done.coerceIn(0, snapshot.size)
                                    if (stage.isNotBlank()) stageLabel = stage
                                }
                            }
                        },
                        onPartialTranslated = { partial ->
                            scope.launch(Dispatchers.Main.immediate) {
                                if (runGeneration == currentGen && running) {
                                    for ((idx, tr) in partial) {
                                        val item = snapshot.getOrNull(idx) ?: continue
                                        val cleaned = tr.trim()
                                        if (cleaned.isNotEmpty()) {
                                            translatedMap[item.line.id] = cleaned
                                        }
                                    }
                                }
                            }
                        }
                    )
                )
                if (runGeneration == currentGen) {
                    snapshot.forEachIndexed { idx, item ->
                        val out = outputs.getOrNull(idx)?.trim().orEmpty()
                        if (out.isNotEmpty()) {
                            translatedMap[item.line.id] = out
                        }
                    }
                    doneCount = snapshot.size
                }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Throwable) {
                if (runGeneration == currentGen) {
                    errorMsg = err.message ?: "DeepL 批量翻译失败"
                }
            } finally {
                if (runGeneration == currentGen) {
                    running = false
                    activeJob = null
                }
            }
        }
        activeJob = job
    }

    val untranslatedCount = remember(allItems) { allItems.count { it.line.translation.isBlank() } }

    ExpressiveDialog(
        visible = true,
        onDismissRequest = {
            if (running) activeJob?.cancel()
            onDismiss()
        }
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .widthIn(max = 640.dp)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            LucideIcons.Languages,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text("DeepL 全文翻译", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    IconButton(
                        onClick = {
                            if (running) activeJob?.cancel()
                            requestDismiss()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                    }
                }

                ExpressiveSegmentedControl(
                    options = listOf(
                        "untranslated" to "仅翻译未译句 ($untranslatedCount)",
                        "all" to "翻译全部句子 (${allItems.size})"
                    ),
                    selected = mode,
                    onSelect = { if (!running) mode = it },
                    fullWidth = true,
                    height = 36.dp
                )

                Text(
                    text = "默认整曲合并提交以保留完整上下文，返回后再按段按句自动对齐拆分；若局部行数偏差，将自动按段补齐。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (running || totalCount > 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = when {
                                    running && doneCount == 0 -> "$stageLabel（共 $totalCount 句）"
                                    running -> "$stageLabel $doneCount / $totalCount 句"
                                    else -> "已完成 ${translatedMap.size} / $totalCount 句"
                                },
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (running && doneCount == 0) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        } else {
                            ExpressiveProgressBar(
                                progress = if (totalCount > 0) doneCount.toFloat() / totalCount.toFloat() else 0f,
                                height = 6.dp
                            )
                        }
                    }
                }

                if (errorMsg.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(errorMsg, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 320.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    if (targetItems.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (mode == "untranslated") "全部句子均已翻译，可切换到「翻译全部句子」重新生成" else "暂无可翻译的日文歌词",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(targetItems, key = { it.line.id }) { item ->
                                val tr = translatedMap[item.line.id]
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = item.line.plainText,
                                        fontFamily = lyricFont,
                                        fontSize = 13.5.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = tr ?: if (running) "等待翻译…" else "（尚未翻译）",
                                        fontFamily = lyricFont,
                                        fontSize = 13.sp,
                                        color = if (tr != null) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(
                        text = if (running) "停止" else "关闭",
                        height = 36.dp,
                        onClick = {
                            if (running) {
                                runGeneration += 1
                                activeJob?.cancel()
                                running = false
                                activeJob = null
                            } else {
                                requestDismiss()
                            }
                        }
                    )
                    if (translatedMap.isNotEmpty() && !running) {
                        ExpressiveTonalButton(
                            text = "复制全部",
                            icon = LucideIcons.Copy,
                            height = 36.dp,
                            onClick = {
                                val text = targetItems.mapNotNull { translatedMap[it.line.id] }.joinToString("\n")
                                clipboard.setText(AnnotatedString(text))
                                onNotify("已复制 ${translatedMap.size} 句译文")
                            }
                        )
                    }
                    if (!running && translatedMap.isEmpty()) {
                        ExpressiveFilledButton(
                            text = "开始翻译",
                            icon = LucideIcons.Languages,
                            height = 36.dp,
                            enabled = targetItems.isNotEmpty(),
                            onClick = { startTranslate() }
                        )
                    } else if (!running && translatedMap.isNotEmpty()) {
                        ExpressiveTonalButton(
                            text = "重新翻译",
                            icon = LucideIcons.RefreshCw,
                            height = 36.dp,
                            onClick = { startTranslate() }
                        )
                        ExpressiveFilledButton(
                            text = "一键回填 (${translatedMap.size})",
                            icon = LucideIcons.Check,
                            height = 36.dp,
                            onClick = {
                                onApplyMap(translatedMap.toMap())
                                onNotify("已回填 ${translatedMap.size} 句 DeepL 译文（支持撤回）")
                                requestDismiss()
                            }
                        )
                    }
                }
            }
        }
    }
}
