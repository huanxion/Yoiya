package com.yoiya.ui.components.dict

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonParser
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.app.model.extractPlainGlossText
import com.yoiya.ui.components.ExpressiveChip
import java.io.File

/**
 * Unified Fushi dictionary result renderer:
 * - Android: native android.webkit.WebView
 * - Desktop: pure-Compose Skia Off-Screen Rendering (CefBrowserOsrWithHandler -> ImageBitmap)
 *   with warm persistent sessions keyed by [slotKey] ("main" / "popup") and zero SwingPanel.
 */
@Composable
expect fun DictHtmlWebView(
    payload: DictLookupPayload,
    dictStyles: Map<String, String>,
    savedKeys: Set<String>,
    compact: Boolean,
    compactMeta: Boolean,
    expandMode: String,
    fontScale: Float,
    showAskAi: Boolean,
    showDeepL: Boolean,
    containerColor: Color? = null,
    bottomContentPaddingDp: Int = 18,
    horizontalContentPaddingDp: Int = 8,
    slotKey: String = "main",
    dictsDir: File? = null,
    legacyFushiDictsDir: File? = null,
    modifier: Modifier = Modifier,
    onLookupTerm: (String) -> Unit,
    onToggleSave: (expression: String, reading: String, summary: String) -> Unit,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
    onAskAi: ((String) -> Unit)? = null,
    onDeepL: ((String) -> Unit)? = null,
    onOpenExternalUrl: (String) -> Unit
)

internal fun dispatchDictBridgeAction(
    rawJson: String,
    onLookupTerm: (String) -> Unit,
    onToggleSave: (expression: String, reading: String, summary: String) -> Unit,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
    onAskAi: ((String) -> Unit)?,
    onDeepL: ((String) -> Unit)?,
    onOpenExternalUrl: (String) -> Unit
) {
    val obj = try {
        JsonParser.parseString(rawJson).asJsonObject
    } catch (_: Throwable) {
        return
    }
    when (obj.get("type")?.asString) {
        "lookupTerm" -> obj.get("term")?.asString?.takeIf { it.isNotBlank() }?.let(onLookupTerm)
        "toggleSave" -> {
            val expr = obj.get("expression")?.asString ?: return
            val reading = obj.get("reading")?.asString ?: ""
            val summary = obj.get("summary")?.asString ?: ""
            onToggleSave(expr, reading, summary)
        }
        "speak" -> obj.get("text")?.asString?.takeIf { it.isNotBlank() }?.let(onSpeak)
        "copy" -> obj.get("text")?.asString?.takeIf { it.isNotBlank() }?.let(onCopy)
        "askAi" -> obj.get("text")?.asString?.takeIf { it.isNotBlank() }?.let { onAskAi?.invoke(it) }
        "deepL" -> obj.get("text")?.asString?.takeIf { it.isNotBlank() }?.let { onDeepL?.invoke(it) }
        "openUrl" -> obj.get("url")?.asString?.takeIf { it.isNotBlank() }?.let(onOpenExternalUrl)
    }
}

/**
 * Pure-Compose fallback ONLY used on Desktop while KCEF/Chromium downloads
 * for the first time or fails offline.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DictPlainFallbackView(
    payload: DictLookupPayload,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (payload.entries.isEmpty() && payload.kanji.isEmpty()) {
            Text(
                text = "未在已启用词典中查到匹配词条",
                fontSize = (13.5f * fontScale).sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 20.dp)
            )
            return@Column
        }
        payload.entries.take(24).forEachIndexed { idx, entry ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = entry.expression,
                            fontSize = (16f * fontScale).sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (entry.reading.isNotBlank() && entry.reading != entry.expression) {
                            Text(
                                text = entry.reading,
                                fontSize = (12.5f * fontScale).sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = entry.dictTitle,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (entry.deinflectReasons.isNotEmpty() || entry.pitches.isNotEmpty() || entry.frequencies.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        entry.deinflectReasons.take(3).forEach { ExpressiveChip(it, tone = "tertiary") }
                        entry.pitches.take(2).forEach { ExpressiveChip("[${it.position}]", tone = "primary") }
                        entry.frequencies.take(2).forEach { ExpressiveChip("#${it.displayValue}", tone = "secondary") }
                    }
                }
                val glossText = entry.glossaryJson.mapNotNull { g ->
                    extractPlainGlossText(g)
                        .replace(Regex("[ \\t]+"), " ")
                        .replace(Regex("\\n{2,}"), "\n")
                        .trim()
                        .takeIf { it.isNotEmpty() }
                }.take(4).joinToString("\n")
                if (glossText.isNotEmpty()) {
                    Text(
                        text = glossText,
                        fontSize = (13f * fontScale).sp,
                        lineHeight = (19f * fontScale).sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f)
                    )
                }
            }
            if (idx == 0 && payload.entries.size > 1) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            }
        }
    }
}
