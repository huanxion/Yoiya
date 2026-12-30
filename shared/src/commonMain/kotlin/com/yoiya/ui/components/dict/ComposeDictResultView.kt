package com.yoiya.ui.components.dict

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.app.model.DictFullEntry
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.app.model.FreqInfo
import com.yoiya.app.model.PitchInfo
import com.yoiya.app.model.extractPlainGlossText
import com.yoiya.ui.components.ExpressiveChip
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaElevation.yoiyaCardShadow

private fun shortDictName(title: String): String = title
    .replace(Regex("\\s*\\[\\d{4}-\\d{2}-\\d{2}\\]\\s*"), "")
    .replace(Regex("（.*?）|\\(.*?\\)"), "")
    .trim()

private data class HeadwordGroup(
    val key: String,
    val expression: String,
    val reading: String,
    val matchedText: String,
    val deinflectReasons: List<String>,
    val pitches: MutableList<PitchInfo>,
    val frequencies: MutableList<FreqInfo>,
    val entries: MutableList<DictFullEntry>
)

@Composable
private fun PitchAccentDiagram(
    pitch: PitchInfo,
    showLabel: Boolean
) {
    val moras = remember(pitch.reading) {
        val codePoints = mutableListOf<String>()
        var i = 0
        val s = pitch.reading
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val len = Character.charCount(cp)
            codePoints.add(s.substring(i, i + len))
            i += len
        }
        codePoints
    }
    if (moras.isEmpty()) return
    val pos = pitch.position
    fun isHigh(i: Int): Boolean = when (pos) {
        0 -> i > 0
        1 -> i == 0
        else -> i > 0 && i < pos
    }
    val fg = MaterialTheme.colorScheme.onSecondaryContainer
    val err = MaterialTheme.colorScheme.error
    val stepDp = 12f
    val padDp = 5f
    val widthDp = (padDp * 2f + (moras.size - 1).coerceAtLeast(0) * stepDp).coerceAtLeast(20f)

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (showLabel) {
            Text(
                text = shortDictName(pitch.dictTitle),
                fontSize = 10.5.sp,
                color = fg.copy(alpha = 0.78f),
                maxLines = 1
            )
        }
        Canvas(
            modifier = Modifier
                .width(widthDp.dp)
                .height(18.dp)
        ) {
            val path = Path()
            val stepPx = stepDp.dp.toPx()
            val padPx = padDp.dp.toPx()
            val highY = 4.dp.toPx()
            val lowY = 14.dp.toPx()
            val pts = moras.indices.map { i ->
                Offset(padPx + i * stepPx, if (isHigh(i)) highY else lowY)
            }
            pts.forEachIndexed { idx, pt ->
                if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            drawPath(
                path = path,
                color = fg,
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            pts.forEachIndexed { idx, pt ->
                val isDrop = pos == idx + 1
                drawCircle(
                    color = if (isDrop) err else fg,
                    radius = if (isDrop) 2.7.dp.toPx() else 2.dp.toPx(),
                    center = pt
                )
            }
        }
        Text(
            text = "[$pos]",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg
        )
    }
}

/**
 * Pure-Compose high-fidelity Fushi-style dictionary result view.
 * Zero WebView overhead, instant rendering, native scrolling, and full theme parity.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposeDictResultView(
    payload: DictLookupPayload,
    dictStyles: Map<String, String>,
    savedKeys: Set<String>,
    compact: Boolean,
    compactMeta: Boolean,
    expandMode: String,
    fontScale: Float,
    showAskAi: Boolean,
    showDeepL: Boolean,
    horizontalContentPaddingDp: Int = if (compact) 12 else 4,
    modifier: Modifier = Modifier,
    onLookupTerm: (String) -> Unit,
    onToggleSave: (expression: String, reading: String, summary: String) -> Unit,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
    onAskAi: ((String) -> Unit)? = null,
    onDeepL: ((String) -> Unit)? = null,
    onOpenExternalUrl: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val isDark = cs.background.luminance() < 0.5f
    val baseThemeVars = remember(cs, isDark) { buildYomitanThemeVars(cs, isDark) }
    val dangerColor = if (isDark) Color(0xFFFF6B6B) else Color(0xFFC62828)
    val rootFontSizeSp = (13.8f * fontScale.coerceIn(0.8f, 1.35f))

    val scrollState = rememberScrollState()
    val overrideOpen = remember(payload, expandMode) { mutableStateMapOf<String, Boolean>() }
    val overrideAuxOpen = remember(payload) { mutableStateMapOf<String, Boolean>() }

    val groups = remember(payload) {
        val map = linkedMapOf<String, HeadwordGroup>()
        for (e in payload.entries) {
            val normReading = e.reading.ifEmpty { e.expression }
            val key = "${e.expression}|$normReading"
            val g = map.getOrPut(key) {
                HeadwordGroup(
                    key = key,
                    expression = e.expression,
                    reading = normReading,
                    matchedText = e.matchedText,
                    deinflectReasons = e.deinflectReasons,
                    pitches = mutableListOf(),
                    frequencies = mutableListOf(),
                    entries = mutableListOf()
                )
            }
            for (p in e.pitches) {
                if (g.pitches.none { it.dictId == p.dictId && it.position == p.position }) {
                    g.pitches.add(p)
                }
            }
            for (f in e.frequencies) {
                if (g.frequencies.none { it.dictId == f.dictId && it.displayValue == f.displayValue }) {
                    g.frequencies.add(f)
                }
            }
            g.entries.add(e)
        }
        val list = map.values.toList()
        for (g in list) {
            g.entries.sortWith(compareBy<DictFullEntry>({ it.dictPriority }, { -it.score }, { it.sequence }))
        }
        list
    }

    Box(modifier = modifier) {
        SelectionContainer(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalContentPaddingDp.dp, vertical = if (compact) 4.dp else 6.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp)
            ) {
                if (groups.isEmpty() && payload.kanji.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            LucideIcons.BookOpen,
                            contentDescription = null,
                            tint = cs.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = "未在已启用词典中查到匹配词条",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = cs.onSurfaceVariant
                        )
                        Text(
                            text = "可在「设置 → 词典」启用更多词典或导入词典包",
                            fontSize = 12.sp,
                            color = cs.onSurfaceVariant.copy(alpha = 0.78f)
                        )
                    }
                    return@Column
                }

                groups.forEach { group ->
                    val isSaved = group.key in savedKeys ||
                        (group.reading == group.expression && "${group.expression}|" in savedKeys)
                    val showPitches = if (compactMeta) group.pitches.take(1) else group.pitches.take(8)
                    val showFreqs = if (compactMeta) group.frequencies.take(1) else group.frequencies.take(8)
                    val dictSections = remember(group.entries) { groupEntriesByDictionary(group.entries) }

                    val cardShape = RoundedCornerShape(if (compact) 16.dp else 20.dp)
                    Surface(
                        modifier = Modifier.fillMaxWidth().yoiyaCardShadow(cardShape, 4.dp),
                        shape = cardShape,
                        color = cs.surfaceContainerLowest,
                        border = YoiyaBorder.cardBorder(lightAlpha = 0.30f, darkAlpha = 0.48f)
                    ) {
                        Column(
                            modifier = Modifier.padding(
                                horizontal = if (compact) 12.dp else 16.dp,
                                vertical = if (compact) 11.dp else 14.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 9.dp)
                        ) {
                            // Headword top bar
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                FlowRow(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = group.expression,
                                        fontSize = (if (compact) 19f else 23f * fontScale).sp,
                                        fontWeight = FontWeight.Bold,
                                        lineHeight = (if (compact) 24f else 29f * fontScale).sp,
                                        color = cs.onSurface
                                    )
                                    if (group.reading.isNotBlank() && group.reading != group.expression) {
                                        Text(
                                            text = group.reading,
                                            fontSize = (if (compact) 13f else 14.5f * fontScale).sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = cs.primary,
                                            modifier = Modifier.align(Alignment.Bottom).padding(bottom = 2.dp)
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    DictIconBtn("朗读发音", LucideIcons.Volume2) {
                                        onSpeak(group.reading.ifBlank { group.expression })
                                    }
                                    DictIconBtn("复制词头", LucideIcons.Copy) {
                                        onCopy(group.expression)
                                    }
                                    DictIconBtn(
                                        tooltip = if (isSaved) "取消收藏" else "收藏到生词本",
                                        icon = LucideIcons.Star,
                                        tint = if (isSaved) Color(0xFFE6A100) else cs.onSurfaceVariant
                                    ) {
                                        val firstGloss = firstPrimaryGlossaryForSummary(dictSections, group.entries)
                                        val summary = firstGloss?.let {
                                            extractPlainGlossText(it).replace(Regex("\\s+"), " ").trim().take(56)
                                        }.orEmpty()
                                        onToggleSave(group.expression, group.reading, summary)
                                    }
                                    if (showDeepL && onDeepL != null) {
                                        DictIconBtn("DeepL 直译", LucideIcons.Languages) {
                                            onDeepL(group.expression)
                                        }
                                    }
                                    if (showAskAi && onAskAi != null) {
                                        DictIconBtn("问 AI 详解此词", LucideIcons.Sparkles, tint = cs.primary) {
                                            onAskAi(group.expression)
                                        }
                                    }
                                }
                            }

                            // Meta strip: deinflection + pitch accent SVG + frequencies
                            if (group.deinflectReasons.isNotEmpty() || showPitches.isNotEmpty() || showFreqs.isNotEmpty()) {
                                if (compactMeta) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (group.deinflectReasons.isNotEmpty()) {
                                            ExpressiveChip(
                                                "${group.matchedText} → ${group.deinflectReasons.joinToString(" · ")}",
                                                tone = "tertiary"
                                            )
                                        }
                                        showPitches.forEach { p -> PitchAccentDiagram(p, showLabel = false) }
                                        showFreqs.forEach { f ->
                                            ExpressiveChip("${shortDictName(f.dictTitle)} #${f.displayValue}")
                                        }
                                    }
                                } else {
                                    if (group.deinflectReasons.isNotEmpty()) {
                                        ExpressiveChip(
                                            "${group.matchedText} → ${group.deinflectReasons.joinToString(" · ")}",
                                            tone = "tertiary"
                                        )
                                    }
                                    if (showPitches.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            showPitches.forEach { p -> PitchAccentDiagram(p, showLabel = true) }
                                        }
                                    }
                                    if (showFreqs.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            showFreqs.forEach { f ->
                                                ExpressiveChip("${shortDictName(f.dictTitle)} #${f.displayValue}")
                                            }
                                        }
                                    }
                                }
                            }

                            // Collapsible dictionary sections (merged per dictionary)
                            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                dictSections.forEachIndexed { dictIdx, section ->
                                    val secKey = "${group.key}::${section.dictId}"
                                    val defaultOpen = if (expandMode == "all") true else dictIdx == 0
                                    val isOpen = overrideOpen[secKey] ?: defaultOpen
                                    val sheet = remember(section.dictId, dictStyles[section.dictId]) {
                                        DictStylesheetCache.get(section.dictId, dictStyles[section.dictId])
                                    }
                                    val resolvedVars = remember(sheet, baseThemeVars, isDark) {
                                        sheet.resolveVars(baseThemeVars, isDark)
                                    }

                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(cs.surfaceContainerLow)
                                            .padding(0.dp)
                                    ) {
                                        Surface(
                                            onClick = { overrideOpen[secKey] = !isOpen },
                                            color = cs.surfaceContainer.copy(alpha = 0.85f),
                                            modifier = Modifier.fillMaxWidth().desktopHandCursor()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                FlowRow(
                                                    modifier = Modifier.weight(1f),
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    ExpressiveChip(section.dictTitle.ifBlank { "词典" }, tone = "primary")
                                                    section.mainCountHint?.let { hint ->
                                                        ExpressiveChip(hint)
                                                    }
                                                    section.auxHeaderHint?.let { hint ->
                                                        ExpressiveChip(hint, tone = "secondary")
                                                    }
                                                    section.headerDefTags.forEach { t ->
                                                        ExpressiveChip(t)
                                                    }
                                                }
                                                Icon(
                                                    if (isOpen) LucideIcons.ChevronDown else LucideIcons.ChevronRight,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(15.dp),
                                                    tint = cs.onSurfaceVariant
                                                )
                                            }
                                        }
                                        AnimatedVisibility(
    visible = isOpen,
    enter = YoiyaMotion.collapseEnter(),
    exit = YoiyaMotion.collapseExit()
) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                section.mainEntries.forEachIndexed { itemIdx, item ->
                                                    if (itemIdx > 0) {
                                                        HorizontalDivider(
                                                            color = cs.outlineVariant.copy(alpha = 0.42f)
                                                        )
                                                    }
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                    ) {
                                                        if (item.displayTags.isNotEmpty()) {
                                                            FlowRow(
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                item.displayTags.forEach { tag ->
                                                                    Surface(
                                                                        shape = CircleShape,
                                                                        color = cs.surfaceContainerHigh
                                                                    ) {
                                                                        Text(
                                                                            text = tag,
                                                                            fontSize = 10.sp,
                                                                            fontWeight = FontWeight.SemiBold,
                                                                            color = cs.onSurfaceVariant,
                                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        }
                                                        GlossaryListContent(
                                                            glossaryJson = item.entry.glossaryJson,
                                                            stylesheet = sheet,
                                                            vars = resolvedVars,
                                                            isDark = isDark,
                                                            rootFontSizeSp = rootFontSizeSp,
                                                            primaryColor = cs.primary,
                                                            dangerColor = dangerColor,
                                                            onLookupTerm = onLookupTerm,
                                                            onOpenExternalUrl = onOpenExternalUrl
                                                        )
                                                    }
                                                }

                                                if (section.auxEntries.isNotEmpty()) {
                                                    val auxKey = "${group.key}::${section.dictId}::aux"
                                                    val defaultAuxOpen = section.mainEntries.isEmpty()
                                                    val isAuxOpen = overrideAuxOpen[auxKey] ?: defaultAuxOpen
                                                    val distinctAuxKinds = section.auxEntries.mapNotNull { it.auxKind }.distinct().size
                                                    val showAuxBadge = section.auxEntries.size > 1 || distinctAuxKinds > 1

                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(cs.surfaceContainer.copy(alpha = 0.55f))
                                                    ) {
                                                        Surface(
                                                            onClick = { overrideAuxOpen[auxKey] = !isAuxOpen },
                                                            color = Color.Transparent,
                                                            shape = RoundedCornerShape(10.dp),
                                                            border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.42f)),
                                                            modifier = Modifier.fillMaxWidth().desktopHandCursor()
                                                        ) {
                                                            Row(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.SpaceBetween
                                                            ) {
                                                                Text(
                                                                    text = section.auxSectionTitle ?: "附属条目",
                                                                    fontSize = 11.5.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = cs.onSurfaceVariant
                                                                )
                                                                Icon(
                                                                    if (isAuxOpen) LucideIcons.ChevronDown else LucideIcons.ChevronRight,
                                                                    contentDescription = null,
                                                                    modifier = Modifier.size(14.dp),
                                                                    tint = cs.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                        AnimatedVisibility(
    visible = isAuxOpen,
    enter = YoiyaMotion.collapseEnter(),
    exit = YoiyaMotion.collapseExit()
) {
                                                            Column(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                                verticalArrangement = Arrangement.spacedBy(7.dp)
                                                            ) {
                                                                section.auxEntries.forEachIndexed { auxIdx, auxItem ->
                                                                    if (auxIdx > 0) {
                                                                        HorizontalDivider(
                                                                            color = cs.outlineVariant.copy(alpha = 0.36f)
                                                                        )
                                                                    }
                                                                    Column(
                                                                        modifier = Modifier.fillMaxWidth(),
                                                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                                                    ) {
                                                                        if (showAuxBadge && auxItem.auxKind != null) {
                                                                            Surface(
                                                                                shape = CircleShape,
                                                                                color = cs.secondaryContainer
                                                                            ) {
                                                                                Text(
                                                                                    text = auxItem.auxKind.headerShort,
                                                                                    fontSize = 10.sp,
                                                                                    fontWeight = FontWeight.SemiBold,
                                                                                    color = cs.onSecondaryContainer,
                                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                                                )
                                                                            }
                                                                        }
                                                                        GlossaryListContent(
                                                                            glossaryJson = auxItem.entry.glossaryJson,
                                                                            stylesheet = sheet,
                                                                            vars = resolvedVars,
                                                                            isDark = isDark,
                                                                            rootFontSizeSp = rootFontSizeSp,
                                                                            primaryColor = cs.primary,
                                                                            dangerColor = dangerColor,
                                                                            onLookupTerm = onLookupTerm,
                                                                            onOpenExternalUrl = onOpenExternalUrl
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
                                }
                            }
                        }
                    }
                }

                // Kanji cards
                if (payload.kanji.isNotEmpty()) {
                    Text(
                        text = "汉字解析",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 2.dp)
                    )
                    val cols = if (compact) 1 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        payload.kanji.chunked(cols).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { k ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = cs.surfaceContainerLow,
                                        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(11.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.Bottom,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(k.character, fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
                                                Text(
                                                    k.dictTitle,
                                                    fontSize = 11.sp,
                                                    color = cs.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (k.onyomi.isNotEmpty()) {
                                                Text("音：${k.onyomi.joinToString("、")}", fontSize = 12.sp)
                                            }
                                            if (k.kunyomi.isNotEmpty()) {
                                                Text("训：${k.kunyomi.joinToString("、")}", fontSize = 12.sp)
                                            }
                                            if (k.meanings.isNotEmpty()) {
                                                Text(
                                                    k.meanings.take(6).joinToString("; "),
                                                    fontSize = 12.sp,
                                                    color = cs.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                                if (rowItems.size < cols) {
                                    Box(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
        DesktopVerticalScrollbar(scrollState)
    }
}

@Composable
private fun GlossaryListContent(
    glossaryJson: com.google.gson.JsonArray,
    stylesheet: ParsedDictStylesheet,
    vars: Map<String, String>,
    isDark: Boolean,
    rootFontSizeSp: Float,
    primaryColor: Color,
    dangerColor: Color,
    onLookupTerm: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    if (glossaryJson.size() == 1) {
        YomitanGlossaryNodeView(
            glossaryNode = glossaryJson[0],
            stylesheet = stylesheet,
            vars = vars,
            isDark = isDark,
            rootFontSizeSp = rootFontSizeSp,
            primaryColor = primaryColor,
            dangerColor = dangerColor,
            onLookupTerm = onLookupTerm,
            onOpenExternalUrl = onOpenExternalUrl
        )
    } else if (glossaryJson.size() > 1) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            for (gi in 0 until glossaryJson.size()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${gi + 1}.",
                        fontSize = (rootFontSizeSp * 0.92f).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryColor.copy(alpha = 0.8f),
                        modifier = Modifier.padding(top = 1.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        YomitanGlossaryNodeView(
                            glossaryNode = glossaryJson[gi],
                            stylesheet = stylesheet,
                            vars = vars,
                            isDark = isDark,
                            rootFontSizeSp = rootFontSizeSp,
                            primaryColor = primaryColor,
                            dangerColor = dangerColor,
                            onLookupTerm = onLookupTerm,
                            onOpenExternalUrl = onOpenExternalUrl
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DictIconBtn(
    tooltip: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    DesktopTooltip(tooltip) {
        Box(
            modifier = Modifier
                .size(29.dp)
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .desktopHandCursor(),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = tooltip, tint = tint, modifier = Modifier.size(15.dp))
        }
    }
}
