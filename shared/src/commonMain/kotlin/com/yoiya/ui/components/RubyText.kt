package com.yoiya.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.yoiya.app.model.RubySegment
import com.yoiya.app.model.TextSpan
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.platformJapaneseFontFamily
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private data class RubyAtom(
    val segIndex: Int,
    val text: String,
    val ruby: String?,
    val startOffset: Int,
    val endOffset: Int
)

private data class MeasuredRubyAtom(
    val atom: RubyAtom,
    val baseLayout: TextLayoutResult,
    val rubyLayout: TextLayoutResult?,
    val width: Int,
    val height: Int,
    val effTopOffset: Int,
    val baseline: Int
)

private data class PlacedRubyAtom(
    val measured: MeasuredRubyAtom,
    val index: Int,
    val x: Int,
    val y: Int
)

private fun isRunBreakChar(cp: Int): Boolean {
    if (Character.isWhitespace(cp)) return true
    return when (cp.toChar()) {
        '、', '。', '！', '？', '「', '」', '『', '』', '（', '）', '(', ')', '，', '．', '…', '・', '—', '―' -> true
        else -> false
    }
}

private val RUBY_ATOM_SHAPE = RoundedCornerShape(4.dp)

private fun buildRubyAtoms(segments: List<RubySegment>, rubyEditMode: Boolean): List<RubyAtom> {
    val atoms = mutableListOf<RubyAtom>()
    var offset = 0
    segments.forEachIndexed { segIdx, seg ->
        val txt = seg.text
        if (txt.isEmpty()) return@forEachIndexed
        if (rubyEditMode || !seg.ruby.isNullOrEmpty()) {
            atoms.add(
                RubyAtom(
                    segIndex = segIdx,
                    text = txt,
                    ruby = seg.ruby,
                    startOffset = offset,
                    endOffset = offset + txt.length
                )
            )
            offset += txt.length
        } else {
            // Group consecutive plain characters into natural runs (up to 16 code points,
            // breaking on whitespace/CJK punctuation) for native HarfBuzz kerning & fewer Text nodes.
            var i = 0
            while (i < txt.length) {
                val runStartIdx = i
                val runStartOffset = offset
                val firstCp = txt.codePointAt(i)
                val firstLen = Character.charCount(firstCp)
                i += firstLen
                offset += firstLen
                if (!isRunBreakChar(firstCp)) {
                    var cpCount = 1
                    while (i < txt.length && cpCount < 16) {
                        val nextCp = txt.codePointAt(i)
                        if (isRunBreakChar(nextCp)) break
                        val nextLen = Character.charCount(nextCp)
                        i += nextLen
                        offset += nextLen
                        cpCount++
                    }
                }
                atoms.add(
                    RubyAtom(
                        segIndex = segIdx,
                        text = txt.substring(runStartIdx, i),
                        ruby = null,
                        startOffset = runStartOffset,
                        endOffset = offset
                    )
                )
            }
        }
    }
    return atoms
}

private fun buildHighlightedAnnotatedString(
    text: String,
    baseOffset: Int,
    highlightSpan: TextSpan?,
    selectionRange: IntRange?,
    primaryColor: Color
): AnnotatedString {
    val len = text.length
    val hasHl = highlightSpan != null && highlightSpan.end > baseOffset && highlightSpan.start < baseOffset + len
    val hasSel = selectionRange != null && !selectionRange.isEmpty() &&
        (selectionRange.last + 1) > baseOffset && selectionRange.first < baseOffset + len
    if (!hasHl && !hasSel) return AnnotatedString(text)

    return buildAnnotatedString {
        append(text)
        if (hasHl) {
            val s = (highlightSpan.start - baseOffset).coerceIn(0, len)
            val e = (highlightSpan.end - baseOffset).coerceIn(s, len)
            if (e > s) {
                addStyle(
                    SpanStyle(background = primaryColor.copy(alpha = 0.20f)),
                    start = s,
                    end = e
                )
            }
        }
        if (hasSel) {
            val s = (selectionRange.first - baseOffset).coerceIn(0, len)
            val e = (selectionRange.last + 1 - baseOffset).coerceIn(s, len)
            if (e > s) {
                addStyle(
                    SpanStyle(background = primaryColor.copy(alpha = 0.28f)),
                    start = s,
                    end = e
                )
            }
        }
    }
}

private fun overlapsSpan(start: Int, end: Int, span: TextSpan?): Boolean {
    if (span == null || span.end <= span.start) return false
    return start < span.end && end > span.start
}

private fun overlapsRange(start: Int, end: Int, range: IntRange?): Boolean {
    if (range == null || range.isEmpty()) return false
    val rStart = range.first
    val rEndExclusive = range.last + 1
    return start < rEndExclusive && end > rStart
}

private fun findAtomIndexAt(rects: List<Rect>, pos: Offset, nearestFallback: Boolean): Int {
    if (rects.isEmpty()) return -1
    for (i in rects.indices) {
        if (rects[i].contains(pos)) return i
    }
    if (!nearestFallback) return -1
    var bestIdx = -1
    var bestScore = Float.MAX_VALUE
    for (i in rects.indices) {
        val r = rects[i]
        val dx = when {
            pos.x < r.left -> r.left - pos.x
            pos.x > r.right -> pos.x - r.right
            else -> 0f
        }
        val dy = when {
            pos.y < r.top -> r.top - pos.y
            pos.y > r.bottom -> pos.y - r.bottom
            else -> 0f
        }
        // Heavily favor atoms on the same visual line when dragging horizontally
        val score = dy * 4f + dx
        if (score < bestScore) {
            bestScore = score
            bestIdx = i
        }
    }
    return bestIdx
}

/**
 * Custom Compose Ruby text layout with:
 * - Wrap-aware flow layout and bottom/baseline alignment across ruby and plain atoms
 * - Per-atom width = max(baseWidth, rubyWidth) so adjacent furigana never overlap
 * - Exact character-offset tap lookup and cross-segment matchedSpan highlighting
 * - Desktop mouse drag selection (distinguished from click) & hover feedback
 * - Mobile long-press menu without consuming scroll drags
 * - Ruby edit mode with dashed borders around each segment
 * - Full intrinsic height support for IntrinsicSize.Min paired rows
 */
@Composable
fun RubyText(
    segments: List<RubySegment>,
    showRuby: Boolean,
    rubyFontScale: Float,
    rubyEditMode: Boolean = false,
    highlightSpan: TextSpan? = null,
    selectionRange: IntRange? = null,
    baseFontSizeSp: Float = 16.5f,
    fontFamilyOverride: FontFamily? = null,
    modifier: Modifier = Modifier,
    onLookupClick: ((fullLine: String, charOffset: Int, anchorInWindow: Rect) -> Unit)? = null,
    onEditSegment: ((segIndex: Int, anchorInWindow: Rect) -> Unit)? = null,
    onLongPress: ((fullLine: String, selectedText: String?, anchorInWindow: Rect) -> Unit)? = null,
    onSelectionChange: ((IntRange?) -> Unit)? = null
) {
    val fullLine = remember(segments) { segments.joinToString("") { it.text } }
    if (fullLine.isEmpty()) {
        var emptyPosInWindow by remember { mutableStateOf(Offset.Zero) }
        var emptySize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        val latestLp by rememberUpdatedState(onLongPress)
        Text(
            text = "（空行 · 点击或右键编辑原文）",
            fontSize = (baseFontSizeSp - 1.5f).coerceAtLeast(12f).sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = modifier
                .onGloballyPositioned { coords ->
                    emptyPosInWindow = coords.positionInWindow()
                    emptySize = coords.size
                }
                .then(if (PlatformInfo.isDesktop) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val ev = awaitPointerEvent(pass = PointerEventPass.Main)
                            if (ev.type == PointerEventType.Press) {
                                val r = Rect(
                                    emptyPosInWindow,
                                    Offset(
                                        emptyPosInWindow.x + emptySize.width.coerceAtLeast(40),
                                        emptyPosInWindow.y + emptySize.height.coerceAtLeast(24)
                                    )
                                )
                                latestLp?.invoke("", null, r)
                                ev.changes.firstOrNull()?.consume()
                            }
                        }
                    }
                }
        )
        return
    }

    val atoms = remember(segments, rubyEditMode) { buildRubyAtoms(segments, rubyEditMode) }
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val scope = rememberCoroutineScope()

    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    // Pure-Writer-grade soft charcoal ink for airy WenKai rendering
    val inkColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)

    val scaledRubySp = (baseFontSizeSp * rubyFontScale.coerceIn(0.4f, 0.9f)).coerceIn(8f, 16f)
    val rubySlotFactor = if (PlatformInfo.isDesktop) 1.18f else 0.98f
    val rubySlotHeightPx = with(density) { (scaledRubySp * rubySlotFactor).sp.roundToPx() }
    val rubySlotHeightDp = with(density) { rubySlotHeightPx.toDp() }
    val rubyGapPx = if (PlatformInfo.isDesktop) with(density) { 1.dp.roundToPx() } else 0
    val platformTextStyle = if (PlatformInfo.isDesktop) null else platformNoFontPaddingStyle()
    val baseLineHeightSp = (baseFontSizeSp * 1.08f).sp
    // Only force ja-JP locale when using system fallback font; let LXGW WenKai shape its native glyphs cleanly
    val effectiveLocale = remember(fontFamilyOverride) {
        if (fontFamilyOverride == null) LocaleList("ja-JP") else null
    }
    val fallbackJaFont = remember { platformJapaneseFontFamily() } ?: LocalTextStyle.current.fontFamily
    val jaFontFamily = fontFamilyOverride ?: fallbackJaFont
    val jaLineHeightStyle = remember {
        LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Proportional,
            trim = LineHeightStyle.Trim.None
        )
    }
    val baseTextStyle = remember(baseFontSizeSp, baseLineHeightSp, inkColor, jaFontFamily, effectiveLocale, platformTextStyle) {
        TextStyle(
            fontFamily = jaFontFamily,
            fontSize = baseFontSizeSp.sp,
            lineHeight = baseLineHeightSp,
            letterSpacing = 0.3.sp,
            color = inkColor,
            localeList = effectiveLocale,
            platformStyle = platformTextStyle,
            lineHeightStyle = jaLineHeightStyle
        )
    }
    val rubyTextStyle = remember(scaledRubySp, primaryColor, jaFontFamily, effectiveLocale, platformTextStyle) {
        TextStyle(
            fontFamily = jaFontFamily,
            fontSize = scaledRubySp.sp,
            lineHeight = (scaledRubySp * 1.12f).sp,
            fontWeight = FontWeight.Medium,
            color = primaryColor,
            localeList = effectiveLocale,
            platformStyle = platformTextStyle,
            lineHeightStyle = jaLineHeightStyle
        )
    }
    val lineSpacingPx = with(density) { 6.dp.roundToPx() }
    val atomGapPx = 0
    val dragThresholdPx = with(density) { 5.dp.toPx() }
    val touchSlopPx = max(viewConfig.touchSlop, with(density) { 8.dp.toPx() })
    val underlineStrokePx = with(density) { 2.dp.toPx() }
    val dashEffect = remember(density) {
        with(density) {
            PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()), 0f)
        }
    }

    val hasInteractions = rubyEditMode ||
        onLookupClick != null ||
        onEditSegment != null ||
        onLongPress != null ||
        onSelectionChange != null
    val latestFullLine by rememberUpdatedState(fullLine)
    val latestSelectionRange by rememberUpdatedState(selectionRange)
    val latestOnLookup by rememberUpdatedState(onLookupClick)
    val latestOnEdit by rememberUpdatedState(onEditSegment)
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    val latestOnSelectionChange by rememberUpdatedState(onSelectionChange)

    fun selectedSubstring(range: IntRange?): String? {
        if (range == null || range.isEmpty()) return null
        val s = range.first.coerceIn(0, latestFullLine.length)
        val e = (range.last + 1).coerceIn(s, latestFullLine.length)
        return latestFullLine.substring(s, e).takeIf { it.isNotEmpty() }
    }

    // Fast Path A: when Ruby is hidden and not editing Ruby segments, render the ENTIRE line
    // as ONE single Text(AnnotatedString) for native Pure-Writer subpixel kerning & ~20× faster layout!
    if (!showRuby && !rubyEditMode) {
        var containerOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
        var layoutResult by remember(fullLine) { mutableStateOf<TextLayoutResult?>(null) }
        val latestLayout by rememberUpdatedState(layoutResult)
        val plainAnnotated = remember(fullLine, highlightSpan, selectionRange, primaryColor) {
            buildHighlightedAnnotatedString(
                text = fullLine,
                baseOffset = 0,
                highlightSpan = highlightSpan,
                selectionRange = selectionRange,
                primaryColor = primaryColor
            )
        }
        val plainTextStyle = remember(baseFontSizeSp, inkColor, jaFontFamily, effectiveLocale) {
            TextStyle(
                fontFamily = jaFontFamily,
                fontSize = baseFontSizeSp.sp,
                lineHeight = (baseFontSizeSp * 1.32f).sp,
                letterSpacing = 0.3.sp,
                color = inkColor,
                localeList = effectiveLocale
            )
        }

        fun offsetToWindowRect(off: Int): Rect {
            val lr = latestLayout ?: return Rect(containerOffsetInWindow, containerOffsetInWindow + Offset(40f, 24f))
            val safe = off.coerceIn(0, (latestFullLine.length - 1).coerceAtLeast(0))
            return try {
                lr.getBoundingBox(safe).translate(containerOffsetInWindow)
            } catch (_: Throwable) {
                Rect(containerOffsetInWindow, containerOffsetInWindow + Offset(40f, 24f))
            }
        }

        val plainGestureMod = Modifier
            .onGloballyPositioned { coords -> containerOffsetInWindow = coords.positionInWindow() }
            .then(
                if (!hasInteractions) Modifier
                else Modifier
                    .then(if (PlatformInfo.isDesktop) Modifier.pointerHoverIcon(PointerIcon.Text) else Modifier)
                    .pointerInput(fullLine) {
                var longPressJob: Job? = null
                var downId = -1L
                var downPos = Offset.Zero
                var downOffset = -1
                var longPressFired = false
                var movedPastSlop = false
                var draggingSelection = false

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Main)
                        val change = event.changes.firstOrNull() ?: continue
                        when (event.type) {
                            PointerEventType.Move -> {
                                if (downId != -1L && change.id.value == downId) {
                                    val dist = hypot(
                                        (change.position.x - downPos.x).toDouble(),
                                        (change.position.y - downPos.y).toDouble()
                                    ).toFloat()
                                    if (PlatformInfo.isDesktop) {
                                        if (dist > dragThresholdPx && !longPressFired) {
                                            longPressJob?.cancel()
                                            longPressJob = null
                                            draggingSelection = true
                                            movedPastSlop = true
                                            val lr = latestLayout
                                            if (lr != null && downOffset >= 0 && latestFullLine.isNotEmpty()) {
                                                val curOff = lr.getOffsetForPosition(change.position).coerceIn(0, latestFullLine.lastIndex)
                                                val s = min(downOffset, curOff)
                                                val e = max(downOffset, curOff)
                                                latestOnSelectionChange?.invoke(s..e)
                                            }
                                            change.consume()
                                        }
                                    } else if (dist > touchSlopPx) {
                                        movedPastSlop = true
                                        longPressJob?.cancel()
                                        longPressJob = null
                                    }
                                }
                            }
                            PointerEventType.Press -> {
                                if (PlatformInfo.isDesktop && event.buttons.isSecondaryPressed) {
                                    longPressJob?.cancel()
                                    longPressJob = null
                                    val hitOff = latestLayout?.getOffsetForPosition(change.position)
                                        ?.coerceIn(0, (latestFullLine.length - 1).coerceAtLeast(0)) ?: 0
                                    latestOnLongPress?.invoke(
                                        latestFullLine,
                                        selectedSubstring(latestSelectionRange),
                                        offsetToWindowRect(hitOff)
                                    )
                                    change.consume()
                                    continue
                                }
                                if (event.changes.size == 1) {
                                    downId = change.id.value
                                    downPos = change.position
                                    downOffset = latestLayout?.getOffsetForPosition(change.position)
                                        ?.coerceIn(0, (latestFullLine.length - 1).coerceAtLeast(0)) ?: -1
                                    longPressFired = false
                                    movedPastSlop = false
                                    draggingSelection = false
                                    val lpCb = latestOnLongPress
                                    if (lpCb != null) {
                                        longPressJob?.cancel()
                                        val captureOff = downOffset.coerceAtLeast(0)
                                        longPressJob = scope.launch {
                                            delay(480L)
                                            longPressFired = true
                                            lpCb(latestFullLine, selectedSubstring(latestSelectionRange), offsetToWindowRect(captureOff))
                                        }
                                    }
                                } else {
                                    longPressJob?.cancel()
                                    longPressJob = null
                                    movedPastSlop = true
                                }
                            }
                            PointerEventType.Release -> {
                                if (downId != -1L && change.id.value == downId) {
                                    longPressJob?.cancel()
                                    longPressJob = null
                                    val wasDrag = draggingSelection
                                    val wasMoved = movedPastSlop
                                    val wasLp = longPressFired
                                    val tapOff = downOffset
                                    downId = -1L
                                    draggingSelection = false
                                    if (!wasDrag && !wasMoved && !wasLp && tapOff >= 0 && latestFullLine.isNotEmpty()) {
                                        val hadSelection = latestSelectionRange != null
                                        if (hadSelection) latestOnSelectionChange?.invoke(null)
                                        val lookupCb = latestOnLookup
                                        lookupCb?.invoke(latestFullLine, tapOff, offsetToWindowRect(tapOff))
                                        if (lookupCb != null || hadSelection) change.consume()
                                    } else if (wasDrag) {
                                        change.consume()
                                    }
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }
            )

        val plainUnderlineMod = if (highlightSpan != null && highlightSpan.end > highlightSpan.start) {
            Modifier.drawBehind {
                val lr = latestLayout ?: return@drawBehind
                val s = highlightSpan.start.coerceIn(0, fullLine.length)
                val e = highlightSpan.end.coerceIn(s, fullLine.length)
                if (e <= s) return@drawBehind
                var segLine = -1
                var segLeft = 0f
                var segRight = 0f
                var segBottom = 0f
                for (ch in s until e) {
                    val box = try { lr.getBoundingBox(ch) } catch (_: Throwable) { continue }
                    val lineIdx = lr.getLineForOffset(ch)
                    if (segLine == -1) {
                        segLine = lineIdx
                        segLeft = box.left
                        segRight = box.right
                        segBottom = box.bottom
                    } else if (lineIdx == segLine) {
                        segLeft = min(segLeft, box.left)
                        segRight = max(segRight, box.right)
                        segBottom = max(segBottom, box.bottom)
                    } else {
                        val y = segBottom - underlineStrokePx / 2f
                        drawLine(
                            color = primaryColor,
                            start = Offset(segLeft, y),
                            end = Offset(segRight, y),
                            strokeWidth = underlineStrokePx
                        )
                        segLine = lineIdx
                        segLeft = box.left
                        segRight = box.right
                        segBottom = box.bottom
                    }
                }
                if (segLine != -1 && segRight > segLeft) {
                    val y = segBottom - underlineStrokePx / 2f
                    drawLine(
                        color = primaryColor,
                        start = Offset(segLeft, y),
                        end = Offset(segRight, y),
                        strokeWidth = underlineStrokePx
                    )
                }
            }
        } else Modifier

        Text(
            text = plainAnnotated,
            style = plainTextStyle,
            onTextLayout = { layoutResult = it },
            modifier = modifier.then(plainGestureMod).then(plainUnderlineMod)
        )
        return
    }

    val placedRects = remember(atoms) { mutableListOf<Rect>() }
    val atomTextLayouts = remember(atoms) { mutableMapOf<Int, TextLayoutResult>() }
    val atomTopOffsets = remember(atoms) { mutableMapOf<Int, Float>() }
    val latestPlacedRects by rememberUpdatedState(placedRects)
    var containerOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    var hoveredAtomIdx by remember { mutableStateOf(-1) }

    val latestAtoms by rememberUpdatedState(atoms)
    val latestRubyEditMode by rememberUpdatedState(rubyEditMode)

    fun resolveCharOffset(atomIdx: Int, posInContainer: Offset): Int {
        val atom = latestAtoms.getOrNull(atomIdx) ?: return 0
        if (atom.ruby != null || atom.text.length <= 1) return atom.startOffset
        val rect = latestPlacedRects.getOrNull(atomIdx) ?: return atom.startOffset
        val lr = atomTextLayouts[atomIdx] ?: return atom.startOffset
        val localTopOffset = atomTopOffsets[atomIdx] ?: if (showRuby) rubySlotHeightPx.toFloat() else 0f
        val localPos = Offset(
            (posInContainer.x - rect.left).coerceAtLeast(0f),
            (posInContainer.y - rect.top - localTopOffset).coerceAtLeast(0f)
        )
        val localOff = try {
            lr.getOffsetForPosition(localPos).coerceIn(0, (atom.text.length - 1).coerceAtLeast(0))
        } catch (_: Throwable) {
            0
        }
        return (atom.startOffset + localOff).coerceIn(atom.startOffset, (atom.endOffset - 1).coerceAtLeast(atom.startOffset))
    }

    fun atomWindowRect(idx: Int): Rect {
        val local = latestPlacedRects.getOrNull(idx)
            ?: return Rect(
                containerOffsetInWindow,
                containerOffsetInWindow + Offset(40f, 24f)
            )
        return local.translate(containerOffsetInWindow)
    }

    val gestureModifier = Modifier
        .onGloballyPositioned { coords ->
            containerOffsetInWindow = coords.positionInWindow()
        }
        .then(
            if (!hasInteractions) Modifier
            else Modifier
                .then(
                    if (PlatformInfo.isDesktop) {
                        Modifier.pointerHoverIcon(if (rubyEditMode) PointerIcon.Hand else PointerIcon.Text)
                    } else {
                        Modifier
                    }
                )
                .pointerInput(fullLine, rubyEditMode) {
            var longPressJob: Job? = null
            var downId = -1L
            var downPos = Offset.Zero
            var downAtomIdx = -1
            var longPressFired = false
            var movedPastSlop = false
            var draggingSelection = false

            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Main)
                    val change = event.changes.firstOrNull() ?: continue

                    when (event.type) {
                        PointerEventType.Move -> {
                            if (PlatformInfo.isDesktop && !event.buttons.isPrimaryPressed && !event.buttons.isSecondaryPressed) {
                                hoveredAtomIdx = findAtomIndexAt(latestPlacedRects, change.position, nearestFallback = false)
                            }
                            if (downId != -1L && change.id.value == downId) {
                                val dist = hypot(
                                    (change.position.x - downPos.x).toDouble(),
                                    (change.position.y - downPos.y).toDouble()
                                ).toFloat()

                                if (PlatformInfo.isDesktop) {
                                    if (dist > dragThresholdPx && !longPressFired && !latestRubyEditMode) {
                                        longPressJob?.cancel()
                                        longPressJob = null
                                        draggingSelection = true
                                        movedPastSlop = true
                                        val curIdx = findAtomIndexAt(latestPlacedRects, change.position, nearestFallback = true)
                                        if (downAtomIdx >= 0 && curIdx >= 0) {
                                            val offA = resolveCharOffset(downAtomIdx, downPos)
                                            val offB = resolveCharOffset(curIdx, change.position)
                                            val s = min(offA, offB)
                                            val e = max(offA, offB)
                                            if (e >= s) {
                                                latestOnSelectionChange?.invoke(s..e)
                                            }
                                        }
                                        change.consume()
                                    }
                                } else {
                                    // Mobile: never consume move events so outer LazyColumn scrolls smoothly
                                    if (dist > touchSlopPx) {
                                        movedPastSlop = true
                                        longPressJob?.cancel()
                                        longPressJob = null
                                    }
                                }
                            }
                        }

                        PointerEventType.Exit -> {
                            if (PlatformInfo.isDesktop) hoveredAtomIdx = -1
                        }

                        PointerEventType.Press -> {
                            // Desktop right-click triggers context menu immediately
                            if (PlatformInfo.isDesktop && event.buttons.isSecondaryPressed) {
                                longPressJob?.cancel()
                                longPressJob = null
                                val hitIdx = findAtomIndexAt(latestPlacedRects, change.position, nearestFallback = true)
                                val rect = atomWindowRect(if (hitIdx >= 0) hitIdx else 0)
                                val selText = selectedSubstring(latestSelectionRange)
                                latestOnLongPress?.invoke(latestFullLine, selText, rect)
                                change.consume()
                                continue
                            }

                            // Primary press / touch down
                            if (event.changes.size == 1) {
                                downId = change.id.value
                                downPos = change.position
                            downAtomIdx = findAtomIndexAt(latestPlacedRects, change.position, nearestFallback = false)
                            longPressFired = false
                            movedPastSlop = false
                            draggingSelection = false

                            val lpCb = latestOnLongPress
                            if (lpCb != null && !latestRubyEditMode) {
                                longPressJob?.cancel()
                                val captureIdx = if (downAtomIdx >= 0) downAtomIdx else findAtomIndexAt(latestPlacedRects, change.position, nearestFallback = true)
                                    longPressJob = scope.launch {
                                        delay(480L)
                                        longPressFired = true
                                        lpCb(latestFullLine, selectedSubstring(latestSelectionRange), atomWindowRect(captureIdx))
                                    }
                                }
                            } else {
                                // Multi-touch cancels single tap/long-press
                                longPressJob?.cancel()
                                longPressJob = null
                                movedPastSlop = true
                            }
                        }

                        PointerEventType.Release -> {
                            if (downId != -1L && change.id.value == downId) {
                                longPressJob?.cancel()
                                longPressJob = null
                                val wasDrag = draggingSelection
                                val wasMoved = movedPastSlop
                                val wasLp = longPressFired
                                val tapIdx = downAtomIdx
                                downId = -1L
                                draggingSelection = false

                                if (!wasDrag && !wasMoved && !wasLp && tapIdx >= 0) {
                                    // Clear selection on plain click
                                    val hadSelection = latestSelectionRange != null
                                    if (hadSelection) {
                                        latestOnSelectionChange?.invoke(null)
                                    }
                                    val atom = latestAtoms.getOrNull(tapIdx)
                                    if (atom != null) {
                                        val rect = atomWindowRect(tapIdx)
                                        if (latestRubyEditMode) {
                                            latestOnEdit?.invoke(atom.segIndex, rect)
                                            if (latestOnEdit != null || hadSelection) change.consume()
                                        } else {
                                            val charOff = resolveCharOffset(tapIdx, downPos)
                                            val lookupCb = latestOnLookup
                                            lookupCb?.invoke(latestFullLine, charOff, rect)
                                            if (lookupCb != null || hadSelection) change.consume()
                                        }
                                    }
                                } else if (wasDrag) {
                                    change.consume()
                                }
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
        )

    // Fast Path B: when Ruby is visible and not in edit mode, measure and draw the ENTIRE line
    // inside ONE SINGLE Compose node using TextMeasurer + Canvas drawText (~5-8x faster on open/scroll!).
    if (showRuby && !rubyEditMode) {
        val textMeasurer = rememberTextMeasurer(cacheSize = 64)
        val measuredAtoms = remember(atoms, baseTextStyle, rubyTextStyle, rubySlotHeightPx, rubyGapPx, textMeasurer) {
            atoms.mapIndexed { idx, atom ->
                val baseLayout = textMeasurer.measure(
                    text = AnnotatedString(atom.text),
                    style = baseTextStyle,
                    maxLines = 1,
                    softWrap = false
                )
                val rubyLayout = atom.ruby?.takeIf { it.isNotEmpty() }?.let { rb ->
                    textMeasurer.measure(
                        text = AnnotatedString(rb),
                        style = rubyTextStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                val rtH = rubyLayout?.size?.height ?: 0
                val effTop = max(rubySlotHeightPx, if (rubyLayout != null) rtH + rubyGapPx else 0)
                val w = max(baseLayout.size.width, rubyLayout?.size?.width ?: 0)
                val h = effTop + baseLayout.size.height
                val baseBl = baseLayout.lastBaseline.roundToInt().takeIf { it > 0 } ?: baseLayout.size.height
                atomTextLayouts[idx] = baseLayout
                atomTopOffsets[idx] = effTop.toFloat()
                MeasuredRubyAtom(
                    atom = atom,
                    baseLayout = baseLayout,
                    rubyLayout = rubyLayout,
                    width = w,
                    height = h,
                    effTopOffset = effTop,
                    baseline = effTop + baseBl
                )
            }
        }
        val placedAtoms = remember(measuredAtoms) { mutableListOf<PlacedRubyAtom>() }
        val highlightCornerPx = with(density) { 4.dp.toPx() }
        val fastMeasurePolicy = remember(measuredAtoms, lineSpacingPx, atomGapPx, placedRects, placedAtoms) {
            object : MeasurePolicy {
                override fun MeasureScope.measure(
                    measurables: List<Measurable>,
                    constraints: Constraints
                ): MeasureResult {
                    val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
                    data class RowBuf(
                        val items: MutableList<Int> = mutableListOf(),
                        var w: Int = 0,
                        var maxAbove: Int = 0,
                        var maxBelow: Int = 0
                    ) {
                        val h: Int get() = maxAbove + maxBelow
                    }
                    val rows = mutableListOf<RowBuf>()
                    var cur = RowBuf()
                    for (i in measuredAtoms.indices) {
                        val m = measuredAtoms[i]
                        val bl = m.baseline
                        val below = (m.height - bl).coerceAtLeast(0)
                        val gap = if (cur.items.isNotEmpty()) atomGapPx else 0
                        if (cur.items.isNotEmpty() && cur.w + gap + m.width > maxW) {
                            rows.add(cur)
                            cur = RowBuf()
                        }
                        val actualGap = if (cur.items.isNotEmpty()) atomGapPx else 0
                        cur.items.add(i)
                        cur.w += actualGap + m.width
                        cur.maxAbove = max(cur.maxAbove, bl)
                        cur.maxBelow = max(cur.maxBelow, below)
                    }
                    if (cur.items.isNotEmpty()) rows.add(cur)

                    val totalWidth = rows.maxOfOrNull { it.w } ?: 0
                    val totalHeight = if (rows.isEmpty()) 0 else {
                        rows.sumOf { it.h } + lineSpacingPx * (rows.size - 1)
                    }
                    val layoutW = totalWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
                    val layoutH = totalHeight.coerceIn(constraints.minHeight, constraints.maxHeight)

                    placedAtoms.clear()
                    placedRects.clear()
                    repeat(measuredAtoms.size) { placedRects.add(Rect.Zero) }
                    var y = 0
                    for (row in rows) {
                        var x = 0
                        for (idx in row.items) {
                            val m = measuredAtoms[idx]
                            val topY = y + (row.maxAbove - m.baseline)
                            placedAtoms.add(PlacedRubyAtom(m, idx, x, topY))
                            placedRects[idx] = Rect(
                                left = x.toFloat(),
                                top = topY.toFloat(),
                                right = (x + m.width).toFloat(),
                                bottom = (topY + m.height).toFloat()
                            )
                            x += m.width + atomGapPx
                        }
                        y += row.h + lineSpacingPx
                    }

                    return layout(layoutW, layoutH) {}
                }

                private fun computeHeight(width: Int): Int {
                    if (measuredAtoms.isEmpty()) return 0
                    val maxW = if (width > 0 && width != Constraints.Infinity) width else Int.MAX_VALUE
                    var curW = 0
                    var curAbove = 0
                    var curBelow = 0
                    var totalH = 0
                    var rowCount = 0
                    for (m in measuredAtoms) {
                        val bl = m.baseline
                        val below = (m.height - bl).coerceAtLeast(0)
                        val gap = if (curW > 0) atomGapPx else 0
                        if (curW > 0 && curW + gap + m.width > maxW) {
                            totalH += curAbove + curBelow
                            rowCount++
                            curW = 0
                            curAbove = 0
                            curBelow = 0
                        }
                        curW += (if (curW > 0) atomGapPx else 0) + m.width
                        curAbove = max(curAbove, bl)
                        curBelow = max(curBelow, below)
                    }
                    if (curAbove > 0 || curBelow > 0) {
                        totalH += curAbove + curBelow
                        rowCount++
                    }
                    return totalH + if (rowCount > 1) lineSpacingPx * (rowCount - 1) else 0
                }

                override fun IntrinsicMeasureScope.minIntrinsicHeight(
                    measurables: List<IntrinsicMeasurable>,
                    width: Int
                ): Int = computeHeight(width)

                override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                    measurables: List<IntrinsicMeasurable>,
                    width: Int
                ): Int = computeHeight(width)

                override fun IntrinsicMeasureScope.minIntrinsicWidth(
                    measurables: List<IntrinsicMeasurable>,
                    height: Int
                ): Int = measuredAtoms.maxOfOrNull { it.width } ?: 0

                override fun IntrinsicMeasureScope.maxIntrinsicWidth(
                    measurables: List<IntrinsicMeasurable>,
                    height: Int
                ): Int = measuredAtoms.sumOf { it.width } +
                    if (measuredAtoms.size > 1) atomGapPx * (measuredAtoms.size - 1) else 0
            }
        }

        Layout(
            content = {},
            measurePolicy = fastMeasurePolicy,
            modifier = modifier
                .then(gestureModifier)
                .drawBehind {
                    val cr = CornerRadius(highlightCornerPx, highlightCornerPx)
                    for (pa in placedAtoms) {
                        val m = pa.measured
                        val atom = m.atom
                        val isHovered = PlatformInfo.isDesktop && hoveredAtomIdx == pa.index
                        val isLookupActive = overlapsSpan(atom.startOffset, atom.endOffset, highlightSpan)
                        val isSelected = overlapsRange(atom.startOffset, atom.endOffset, selectionRange)
                        val px = pa.x.toFloat()
                        val py = pa.y.toFloat()
                        val pw = m.width.toFloat()
                        val ph = m.height.toFloat()

                        if (m.rubyLayout != null) {
                            val bg = when {
                                isSelected -> primaryColor.copy(alpha = 0.28f)
                                isLookupActive -> primaryColor.copy(alpha = 0.20f)
                                isHovered -> primaryColor.copy(alpha = 0.12f)
                                else -> Color.Transparent
                            }
                            if (bg.alpha > 0f) {
                                drawRoundRect(color = bg, topLeft = Offset(px, py), size = Size(pw, ph), cornerRadius = cr)
                            }
                            if (isLookupActive) {
                                val uy = py + ph - underlineStrokePx / 2f
                                drawLine(primaryColor, Offset(px, uy), Offset(px + pw, uy), strokeWidth = underlineStrokePx)
                            }
                            val rt = m.rubyLayout
                            val rtX = px + (m.width - rt.size.width) / 2f
                            val rtY = py + (m.effTopOffset - rt.size.height - rubyGapPx).coerceAtLeast(0).toFloat()
                            drawText(rt, topLeft = Offset(rtX, rtY))
                        } else {
                            if (isHovered) {
                                drawRoundRect(
                                    color = primaryColor.copy(alpha = 0.12f),
                                    topLeft = Offset(px, py),
                                    size = Size(pw, ph),
                                    cornerRadius = cr
                                )
                            }
                            val lr = m.baseLayout
                            val baseTopY = py + m.effTopOffset.toFloat()
                            val baseLeftX = px + (m.width - lr.size.width) / 2f
                            if (isSelected && selectionRange != null) {
                                val s = (selectionRange.first - atom.startOffset).coerceIn(0, atom.text.length)
                                val e = (selectionRange.last + 1 - atom.startOffset).coerceIn(s, atom.text.length)
                                var l = Float.MAX_VALUE
                                var r = -1f
                                var t = Float.MAX_VALUE
                                var b = -1f
                                for (ch in s until e) {
                                    val box = try { lr.getBoundingBox(ch) } catch (_: Throwable) { continue }
                                    l = min(l, box.left); r = max(r, box.right)
                                    t = min(t, box.top); b = max(b, box.bottom)
                                }
                                if (r > l && b > t) {
                                    drawRect(
                                        color = primaryColor.copy(alpha = 0.28f),
                                        topLeft = Offset(baseLeftX + l, baseTopY + t),
                                        size = Size(r - l, b - t)
                                    )
                                }
                            }
                            if (isLookupActive && highlightSpan != null) {
                                val s = (highlightSpan.start - atom.startOffset).coerceIn(0, atom.text.length)
                                val e = (highlightSpan.end - atom.startOffset).coerceIn(s, atom.text.length)
                                var l = Float.MAX_VALUE
                                var r = -1f
                                var t = Float.MAX_VALUE
                                var b = -1f
                                for (ch in s until e) {
                                    val box = try { lr.getBoundingBox(ch) } catch (_: Throwable) { continue }
                                    l = min(l, box.left); r = max(r, box.right)
                                    t = min(t, box.top); b = max(b, box.bottom)
                                }
                                if (r > l && b > t) {
                                    drawRect(
                                        color = primaryColor.copy(alpha = 0.20f),
                                        topLeft = Offset(baseLeftX + l, baseTopY + t),
                                        size = Size(r - l, b - t)
                                    )
                                    val uy = py + ph - underlineStrokePx / 2f
                                    drawLine(
                                        color = primaryColor,
                                        start = Offset(baseLeftX + l, uy),
                                        end = Offset(baseLeftX + r, uy),
                                        strokeWidth = underlineStrokePx
                                    )
                                }
                            }
                        }
                        val bl = m.baseLayout
                        val bx = px + (m.width - bl.size.width) / 2f
                        val by = py + m.effTopOffset.toFloat()
                        drawText(bl, topLeft = Offset(bx, by))
                    }
                }
        )
        return
    }

    val measurePolicy = remember(lineSpacingPx, atomGapPx, placedRects) {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints
            ): MeasureResult {
                val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
                val childConstraints = Constraints(
                    minWidth = 0,
                    maxWidth = maxW,
                    minHeight = 0,
                    maxHeight = Constraints.Infinity
                )
                val placeables = measurables.map { it.measure(childConstraints) }

                data class RowBuf(
                    val items: MutableList<Int> = mutableListOf(),
                    var w: Int = 0,
                    var maxAbove: Int = 0,
                    var maxBelow: Int = 0
                ) {
                    val h: Int get() = maxAbove + maxBelow
                }
                val baselines = IntArray(placeables.size) { i ->
                    val p = placeables[i]
                    val bl = p[LastBaseline]
                    if (bl != AlignmentLine.Unspecified) bl else p.height
                }
                val rows = mutableListOf<RowBuf>()
                var cur = RowBuf()
                for (i in placeables.indices) {
                    val p = placeables[i]
                    val bl = baselines[i]
                    val below = (p.height - bl).coerceAtLeast(0)
                    val gap = if (cur.items.isNotEmpty()) atomGapPx else 0
                    if (cur.items.isNotEmpty() && cur.w + gap + p.width > maxW) {
                        rows.add(cur)
                        cur = RowBuf()
                    }
                    val actualGap = if (cur.items.isNotEmpty()) atomGapPx else 0
                    cur.items.add(i)
                    cur.w += actualGap + p.width
                    cur.maxAbove = max(cur.maxAbove, bl)
                    cur.maxBelow = max(cur.maxBelow, below)
                }
                if (cur.items.isNotEmpty()) rows.add(cur)

                val totalWidth = rows.maxOfOrNull { it.w } ?: 0
                val totalHeight = if (rows.isEmpty()) 0 else {
                    rows.sumOf { it.h } + lineSpacingPx * (rows.size - 1)
                }
                val layoutW = totalWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
                val layoutH = totalHeight.coerceIn(constraints.minHeight, constraints.maxHeight)

                placedRects.clear()
                repeat(placeables.size) { placedRects.add(Rect.Zero) }

                return layout(layoutW, layoutH) {
                    var y = 0
                    for (row in rows) {
                        var x = 0
                        for (idx in row.items) {
                            val p = placeables[idx]
                            val bl = baselines[idx]
                            val topY = y + (row.maxAbove - bl)
                            p.placeRelative(x, topY)
                            placedRects[idx] = Rect(
                                left = x.toFloat(),
                                top = topY.toFloat(),
                                right = (x + p.width).toFloat(),
                                bottom = (topY + p.height).toFloat()
                            )
                            x += p.width + atomGapPx
                        }
                        y += row.h + lineSpacingPx
                    }
                }
            }

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int
            ): Int = computeFlowHeight(measurables, width, lineSpacingPx, atomGapPx)

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int
            ): Int = computeFlowHeight(measurables, width, lineSpacingPx, atomGapPx)

            override fun IntrinsicMeasureScope.minIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int
            ): Int = measurables.maxOfOrNull { it.minIntrinsicWidth(height) } ?: 0

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int
            ): Int = measurables.sumOf { it.maxIntrinsicWidth(height) } +
                if (measurables.size > 1) atomGapPx * (measurables.size - 1) else 0
        }
    }

    Layout(
        modifier = modifier.then(gestureModifier),
        measurePolicy = measurePolicy,
        content = {
            atoms.forEachIndexed { idx, atom ->
                val isLookupActive = !rubyEditMode && overlapsSpan(atom.startOffset, atom.endOffset, highlightSpan)
                val isSelected = !rubyEditMode && overlapsRange(atom.startOffset, atom.endOffset, selectionRange)
                val isHovered = PlatformInfo.isDesktop && hoveredAtomIdx == idx

                val bgColor = when {
                    rubyEditMode && isHovered -> primaryContainer.copy(alpha = 0.72f)
                    isSelected -> primaryColor.copy(alpha = 0.28f)
                    isLookupActive -> primaryColor.copy(alpha = 0.20f)
                    isHovered -> primaryColor.copy(alpha = 0.12f)
                    else -> Color.Transparent
                }

                val shape = RUBY_ATOM_SHAPE
                val hasRuby = showRuby && !atom.ruby.isNullOrEmpty()
                val atomModifier = if (rubyEditMode || isSelected || isLookupActive || isHovered) {
                    Modifier
                        .then(if (rubyEditMode) Modifier.padding(horizontal = 1.dp, vertical = 1.dp) else Modifier)
                        .clip(shape)
                        .background(bgColor)
                        .then(
                            if (rubyEditMode) {
                                Modifier.drawBehind {
                                    val sw = 1.dp.toPx()
                                    drawRoundRect(
                                        color = primaryColor.copy(alpha = 0.45f),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                                            width = sw,
                                            pathEffect = dashEffect
                                        ),
                                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx())
                                    )
                                }
                            } else if (isLookupActive) {
                                Modifier.drawBehind {
                                    val y = size.height - underlineStrokePx / 2f
                                    drawLine(
                                        color = primaryColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = underlineStrokePx
                                    )
                                }
                            } else {
                                Modifier
                            }
                        )
                        .then(if (rubyEditMode) Modifier.padding(horizontal = 2.dp) else Modifier)
                } else Modifier

                if (hasRuby) {
                    RubyAtomLayout(
                        showRuby = true,
                        hasRuby = true,
                        rubySlotHeightPx = rubySlotHeightPx,
                        rubyGapPx = rubyGapPx,
                        modifier = atomModifier,
                        content = {
                            Text(
                                text = atom.text,
                                style = baseTextStyle,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = atom.ruby.orEmpty(),
                                style = rubyTextStyle,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                } else {
                    // Fast path for plain runs: AnnotatedString preserves partial highlights & native kerning
                    val runAnnotated = buildHighlightedAnnotatedString(
                        text = atom.text,
                        baseOffset = atom.startOffset,
                        highlightSpan = if (!rubyEditMode) highlightSpan else null,
                        selectionRange = if (!rubyEditMode) selectionRange else null,
                        primaryColor = primaryColor
                    )
                    val runHasHl = !rubyEditMode && highlightSpan != null &&
                        highlightSpan.end > atom.startOffset && highlightSpan.start < atom.endOffset
                    val runUnderlineMod = if (runHasHl) {
                        Modifier.drawBehind {
                            val lr = atomTextLayouts[idx] ?: return@drawBehind
                            val s = (highlightSpan.start - atom.startOffset).coerceIn(0, atom.text.length)
                            val e = (highlightSpan.end - atom.startOffset).coerceIn(s, atom.text.length)
                            if (e <= s) return@drawBehind
                            var segLeft = Float.MAX_VALUE
                            var segRight = -1f
                            var segBottom = 0f
                            for (ch in s until e) {
                                val box = try { lr.getBoundingBox(ch) } catch (_: Throwable) { continue }
                                segLeft = min(segLeft, box.left)
                                segRight = max(segRight, box.right)
                                segBottom = max(segBottom, box.bottom)
                            }
                            if (segRight > segLeft) {
                                val y = if (showRuby) {
                                    size.height - underlineStrokePx / 2f
                                } else {
                                    segBottom - underlineStrokePx / 2f
                                }
                                drawLine(
                                    color = primaryColor,
                                    start = Offset(segLeft, y),
                                    end = Offset(segRight, y),
                                    strokeWidth = underlineStrokePx
                                )
                            }
                        }
                    } else Modifier
                    val runMod = Modifier
                        .then(
                            when {
                                rubyEditMode -> atomModifier
                                isHovered -> Modifier.clip(shape).background(primaryColor.copy(alpha = 0.12f))
                                else -> Modifier
                            }
                        )
                        .then(runUnderlineMod)
                        .then(if (showRuby) Modifier.padding(top = rubySlotHeightDp) else Modifier)
                    Text(
                        text = runAnnotated,
                        style = baseTextStyle,
                        maxLines = 1,
                        softWrap = false,
                        onTextLayout = { lr -> atomTextLayouts[idx] = lr },
                        modifier = runMod
                    )
                }
            }
        }
    )
}

/**
 * Custom atom layout placing optional furigana above base text, sizing width to
 * max(baseWidth, rubyWidth), and explicitly exposing LastBaseline from the base text
 * so mixed CJK/kana/fallback-font glyphs align pixel-accurately on a single baseline.
 */
@Composable
private fun RubyAtomLayout(
    showRuby: Boolean,
    hasRuby: Boolean,
    rubySlotHeightPx: Int,
    rubyGapPx: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val topOffset = if (showRuby) rubySlotHeightPx else 0
    val policy = remember(topOffset, hasRuby, rubyGapPx) {
        object : MeasurePolicy {
            override fun MeasureScope.measure(
                measurables: List<Measurable>,
                constraints: Constraints
            ): MeasureResult {
                val base = measurables.getOrNull(0)?.measure(
                    Constraints(minWidth = 0, maxWidth = constraints.maxWidth, minHeight = 0, maxHeight = Constraints.Infinity)
                )
                val rt = if (hasRuby) {
                    measurables.getOrNull(1)?.measure(
                        Constraints(minWidth = 0, maxWidth = constraints.maxWidth, minHeight = 0, maxHeight = Constraints.Infinity)
                    )
                } else null

                val baseW = base?.width ?: 0
                val baseH = base?.height ?: 0
                val rtW = rt?.width ?: 0
                val rtH = rt?.height ?: 0

                val effectiveTopOffset = if (showRuby) max(topOffset, rtH + rubyGapPx) else 0
                val width = max(baseW, rtW).coerceIn(constraints.minWidth, constraints.maxWidth)
                val height = (effectiveTopOffset + baseH).coerceIn(constraints.minHeight, constraints.maxHeight)

                val baseBl = base?.let {
                    val fb = it[LastBaseline]
                    if (fb != AlignmentLine.Unspecified) fb else {
                        val f0 = it[FirstBaseline]
                        if (f0 != AlignmentLine.Unspecified) f0 else baseH
                    }
                } ?: baseH

                return layout(
                    width = width,
                    height = height,
                    alignmentLines = mapOf(LastBaseline to (effectiveTopOffset + baseBl))
                ) {
                    rt?.placeRelative(
                        x = (width - rtW) / 2,
                        y = (effectiveTopOffset - rtH - rubyGapPx).coerceAtLeast(0)
                    )
                    base?.placeRelative(
                        x = (width - baseW) / 2,
                        y = effectiveTopOffset
                    )
                }
            }

            override fun IntrinsicMeasureScope.minIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int
            ): Int {
                val bw = measurables.getOrNull(0)?.minIntrinsicWidth(height) ?: 0
                val rw = if (hasRuby) measurables.getOrNull(1)?.minIntrinsicWidth(height) ?: 0 else 0
                return max(bw, rw)
            }

            override fun IntrinsicMeasureScope.maxIntrinsicWidth(
                measurables: List<IntrinsicMeasurable>,
                height: Int
            ): Int {
                val bw = measurables.getOrNull(0)?.maxIntrinsicWidth(height) ?: 0
                val rw = if (hasRuby) measurables.getOrNull(1)?.maxIntrinsicWidth(height) ?: 0 else 0
                return max(bw, rw)
            }

            override fun IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int
            ): Int = topOffset + (measurables.getOrNull(0)?.minIntrinsicHeight(width) ?: 0)

            override fun IntrinsicMeasureScope.maxIntrinsicHeight(
                measurables: List<IntrinsicMeasurable>,
                width: Int
            ): Int = topOffset + (measurables.getOrNull(0)?.maxIntrinsicHeight(width) ?: 0)
        }
    }
    Layout(
        content = content,
        modifier = modifier,
        measurePolicy = policy
    )
}

private fun computeFlowHeight(
    measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>,
    width: Int,
    lineSpacingPx: Int,
    atomGapPx: Int
): Int {
    if (measurables.isEmpty()) return 0
    val maxW = if (width > 0 && width != Constraints.Infinity) width else Int.MAX_VALUE
    var curW = 0
    var curH = 0
    var totalH = 0
    var rowCount = 0
    for (m in measurables) {
        val mw = m.maxIntrinsicWidth(Constraints.Infinity).coerceAtLeast(1)
        val mh = m.maxIntrinsicHeight(mw)
        val gap = if (curW > 0) atomGapPx else 0
        if (curW > 0 && curW + gap + mw > maxW) {
            totalH += curH
            rowCount++
            curW = 0
            curH = 0
        }
        curW += (if (curW > 0) atomGapPx else 0) + mw
        curH = max(curH, mh)
    }
    if (curH > 0) {
        totalH += curH
        rowCount++
    }
    return totalH + if (rowCount > 1) lineSpacingPx * (rowCount - 1) else 0
}
