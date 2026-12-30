package com.yoiya.ui.components.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoiya.app.model.LyricLine
import com.yoiya.ui.components.ExpressiveDialog
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveTogglePill
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.icons.LucideIcons

private val PASTE_KANA_RE = Regex("[\\u3040-\\u309F\\u30A0-\\u30FF]")

data class PasteAlignRow(
    val lineId: String,
    val jpText: String,
    val existingTranslation: String,
    val candidateTranslation: String?
)

data class PasteAlignPreview(
    val rows: List<PasteAlignRow>,
    val parsedLineCount: Int,
    val matchedCount: Int,
    val extraLineCount: Int,
    val suggestsJapaneseFilter: Boolean
)

/**
 * Pure alignment helper so pasted translations from external text editors
 * map deterministically onto target lyric lines.
 */
fun alignPastedTranslations(
    rawText: String,
    targetLines: List<LyricLine>,
    ignoreBlankLines: Boolean = true,
    filterJapaneseLines: Boolean = false
): PasteAlignPreview {
    val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
    val rawLines = if (normalized.isEmpty()) emptyList() else normalized.split("\n")
    val hasInterleavedHint = run {
        val nonEmpty = rawLines.map { it.trim() }.filter { it.isNotEmpty() }
        val jpCount = nonEmpty.count { PASTE_KANA_RE.containsMatchIn(it) }
        val zhCount = nonEmpty.size - jpCount
        nonEmpty.size >= 2 && jpCount > 0 && zhCount > 0 &&
            nonEmpty.size >= (targetLines.size * 1.5).toInt().coerceAtLeast(2)
    }

    val candidates = rawLines.mapNotNull { raw ->
        val trimmed = raw.trim()
        if (ignoreBlankLines && trimmed.isEmpty()) return@mapNotNull null
        if (filterJapaneseLines && trimmed.isNotEmpty() && PASTE_KANA_RE.containsMatchIn(trimmed)) return@mapNotNull null
        trimmed
    }

    val rows = targetLines.mapIndexed { idx, line ->
        PasteAlignRow(
            lineId = line.id,
            jpText = line.plainText,
            existingTranslation = line.translation,
            candidateTranslation = candidates.getOrNull(idx)
        )
    }
    val matched = rows.count { it.candidateTranslation != null }
    val extra = (candidates.size - targetLines.size).coerceAtLeast(0)
    return PasteAlignPreview(
        rows = rows,
        parsedLineCount = candidates.size,
        matchedCount = matched,
        extraLineCount = extra,
        suggestsJapaneseFilter = !filterJapaneseLines && hasInterleavedHint
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasteAlignTranslationDialog(
    title: String,
    targetLines: List<LyricLine>,
    lyricFont: FontFamily?,
    onApply: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val inputFocus = remember { FocusRequester() }
    var rawText by remember { mutableStateOf("") }
    var ignoreBlankLines by remember { mutableStateOf(true) }
    var filterJapaneseLines by remember { mutableStateOf(false) }
    var applyMode by remember { mutableStateOf("overwrite") } // overwrite | emptyOnly

    val preview = remember(rawText, targetLines, ignoreBlankLines, filterJapaneseLines) {
        alignPastedTranslations(
            rawText = rawText,
            targetLines = targetLines,
            ignoreBlankLines = ignoreBlankLines,
            filterJapaneseLines = filterJapaneseLines
        )
    }
    val effectiveUpdates = remember(preview, applyMode) {
        buildMap {
            for (row in preview.rows) {
                val cand = row.candidateTranslation ?: continue
                if (applyMode == "emptyOnly" && row.existingTranslation.isNotBlank()) continue
                put(row.lineId, cand)
            }
        }
    }

    ExpressiveDialog(
        visible = true,
        onDismissRequest = onDismiss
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        LucideIcons.ClipboardPaste,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveTonalButton(
                        text = "粘贴剪贴板",
                        icon = LucideIcons.ClipboardPaste,
                        height = 36.dp,
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isNotEmpty()) rawText = clip
                        }
                    )
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp, max = 160.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { runCatching { inputFocus.requestFocus() } }
                        .padding(12.dp)
                ) {
                    if (rawText.isEmpty()) {
                        Text(
                            text = "粘贴从其他编辑器复制的译文段落（每行对应一句原词）…",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        )
                    }
                    BasicTextField(
                        value = rawText,
                        onValueChange = { rawText = it },
                        textStyle = LocalTextStyle.current.copy(
                            fontFamily = lyricFont ?: LocalTextStyle.current.fontFamily,
                            fontSize = 13.5.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 72.dp)
                            .verticalScroll(rememberScrollState())
                            .focusRequester(inputFocus)
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpressiveTogglePill(
                        text = "忽略空行",
                        selected = ignoreBlankLines,
                        height = 36.dp,
                        onClick = { ignoreBlankLines = !ignoreBlankLines }
                    )
                    ExpressiveTogglePill(
                        text = "过滤日文行",
                        selected = filterJapaneseLines,
                        height = 36.dp,
                        onClick = { filterJapaneseLines = !filterJapaneseLines }
                    )
                    ExpressiveSegmentedControl(
                        options = listOf("overwrite" to "覆盖全部", "emptyOnly" to "仅填空白"),
                        selected = applyMode,
                        onSelect = { applyMode = it },
                        height = 36.dp
                    )
                }

                if (rawText.isNotBlank()) {
                    val exact = preview.matchedCount == targetLines.size && preview.extraLineCount == 0
                    val statusBg = if (exact) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.tertiaryContainer
                    val statusFg = if (exact) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onTertiaryContainer
                    val statusText = buildString {
                        if (exact) {
                            append("已精确对应 ${preview.matchedCount} / ${targetLines.size} 行")
                        } else {
                            append("已对应 ${preview.matchedCount} / ${targetLines.size} 行")
                            if (preview.extraLineCount > 0) append("（多出 ${preview.extraLineCount} 行将被忽略）")
                            if (preview.matchedCount < targetLines.size) append("（剩余 ${targetLines.size - preview.matchedCount} 行保持原样）")
                        }
                        if (preview.suggestsJapaneseFilter) append(" · 检测到可能混入日文原句，可开启「过滤日文行」")
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = statusBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = statusText,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = statusFg,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 270.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(preview.rows, key = { idx, r -> "${r.lineId}_$idx" }) { idx, row ->
                            val willApply = row.lineId in effectiveUpdates
                            val displayZh = if (willApply) effectiveUpdates[row.lineId].orEmpty() else row.existingTranslation
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}. ${row.jpText.ifBlank { "（空行）" }}",
                                    fontFamily = lyricFont,
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        willApply -> displayZh.ifBlank { "（空）" }
                                        row.candidateTranslation != null && applyMode == "emptyOnly" -> "保留原译：$displayZh"
                                        else -> row.existingTranslation.ifBlank { "（未对应）" }
                                    },
                                    fontFamily = lyricFont,
                                    fontSize = 13.sp,
                                    color = if (willApply) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExpressiveOutlinedButton(text = "取消", height = 36.dp, onClick = requestDismiss)
                    ExpressiveFilledButton(
                        text = "确认回填 (${effectiveUpdates.size})",
                        icon = LucideIcons.Check,
                        height = 36.dp,
                        enabled = effectiveUpdates.isNotEmpty(),
                        onClick = { onApply(effectiveUpdates) }
                    )
                }
            }
        }
    }
}
