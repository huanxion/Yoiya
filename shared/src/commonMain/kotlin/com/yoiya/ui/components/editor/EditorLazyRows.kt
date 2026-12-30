package com.yoiya.ui.components.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yoiya.app.model.LyricBlock
import com.yoiya.app.model.LyricLine
import com.yoiya.app.model.LyricStanza
import kotlin.math.max

@Immutable
data class StanzaDraftLine(
    val lineId: String,
    val textFieldValue: TextFieldValue,
    val translation: String
)

enum class SliceEdge {
    Full,
    Top,
    Middle,
    Bottom
}

sealed interface EditorLazyRow {
    val key: String
    val contentType: String
    val blockIndex: Int

    data class SectionHeader(
        val block: LyricBlock.SectionBlock,
        override val blockIndex: Int,
        val hasBodyRows: Boolean
    ) : EditorLazyRow {
        override val key: String = "sec_h::${block.id}"
        override val contentType: String = "section_header"
    }

    data class SectionBottomCap(
        val sectionId: String,
        override val blockIndex: Int
    ) : EditorLazyRow {
        override val key: String = "sec_b::$sectionId"
        override val contentType: String = "section_cap"
    }

    data class StanzaHeader(
        val blockId: String,
        val stanza: LyricStanza,
        override val blockIndex: Int,
        val isInSection: Boolean,
        val isEditing: Boolean,
        val hasBodyRows: Boolean,
        val canMergeUp: Boolean,
        val canMergeSectionUp: Boolean,
        val canMergeSectionDown: Boolean
    ) : EditorLazyRow {
        override val key: String = "stz_h::$blockId::${stanza.id}"
        override val contentType: String = "stanza_header"
    }

    data class LyricLineItem(
        val blockId: String,
        val stanzaId: String,
        val line: LyricLine,
        override val blockIndex: Int,
        val isInSection: Boolean,
        val isLastInStanza: Boolean
    ) : EditorLazyRow {
        override val key: String = "ln::$blockId::$stanzaId::${line.id}"
        override val contentType: String = "lyric_line"
    }

    data class StanzaEditHint(
        val blockId: String,
        val stanzaId: String,
        override val blockIndex: Int,
        val isInSection: Boolean
    ) : EditorLazyRow {
        override val key: String = "eh::$blockId::$stanzaId"
        override val contentType: String = "edit_hint"
    }

    data class StanzaEditDraftItem(
        val blockId: String,
        val stanzaId: String,
        val draft: StanzaDraftLine,
        val draftIndex: Int,
        val draftSize: Int,
        override val blockIndex: Int,
        val isInSection: Boolean
    ) : EditorLazyRow {
        override val key: String = "ed::$blockId::$stanzaId::${draft.lineId}"
        override val contentType: String = "edit_draft"
    }

    data class StanzaEditFooter(
        val blockId: String,
        val stanza: LyricStanza,
        override val blockIndex: Int,
        val isInSection: Boolean
    ) : EditorLazyRow {
        override val key: String = "ef::$blockId::${stanza.id}"
        override val contentType: String = "edit_footer"
    }

    data class BlockSpacer(
        val spacerKey: String,
        val heightDp: Dp,
        val isInSection: Boolean,
        override val blockIndex: Int
    ) : EditorLazyRow {
        override val key: String = spacerKey
        override val contentType: String = "spacer"
    }

    data class AddStanzaAction(
        override val blockIndex: Int
    ) : EditorLazyRow {
        override val key: String = "__editor_add_actions__"
        override val contentType: String = "add_action"
    }
}

fun buildEditorLazyRows(
    blocks: List<LyricBlock>,
    editingStanzaKey: String?,
    stanzaEditDraft: List<StanzaDraftLine>,
    isCompact: Boolean
): List<EditorLazyRow> {
    val rows = ArrayList<EditorLazyRow>(blocks.size * 8 + 4)
    val blockGap = if (isCompact) 14.dp else 18.dp
    val sectionInnerGap = 12.dp

    blocks.forEachIndexed { blockIdx, block ->
        if (blockIdx > 0) {
            rows.add(
                EditorLazyRow.BlockSpacer(
                    spacerKey = "gap_blk::${block.id}",
                    heightDp = blockGap,
                    isInSection = false,
                    blockIndex = blockIdx
                )
            )
        }
        when (block) {
            is LyricBlock.StanzaBlock -> {
                val stz = block.stanza
                val isEditing = editingStanzaKey == "${block.id}::${stz.id}"
                val canMergeUp = blockIdx > 0 && blocks[blockIdx - 1] is LyricBlock.StanzaBlock
                val canMergeSecUp = blockIdx > 0 && blocks[blockIdx - 1] is LyricBlock.SectionBlock
                val canMergeSecDown = blockIdx + 1 < blocks.size && blocks[blockIdx + 1] is LyricBlock.SectionBlock
                appendStanzaRows(
                    rows = rows,
                    blockId = block.id,
                    stanza = stz,
                    blockIdx = blockIdx,
                    isInSection = false,
                    isEditing = isEditing,
                    stanzaEditDraft = stanzaEditDraft,
                    canMergeUp = canMergeUp,
                    canMergeSectionUp = canMergeSecUp,
                    canMergeSectionDown = canMergeSecDown
                )
            }
            is LyricBlock.SectionBlock -> {
                val hasBody = !block.collapsed && block.stanzas.isNotEmpty()
                rows.add(
                    EditorLazyRow.SectionHeader(
                        block = block,
                        blockIndex = blockIdx,
                        hasBodyRows = hasBody
                    )
                )
                if (!block.collapsed) {
                    block.stanzas.forEachIndexed { sIdx, stz ->
                        rows.add(
                            EditorLazyRow.BlockSpacer(
                                spacerKey = "gap_sec::${block.id}::${stz.id}",
                                heightDp = sectionInnerGap,
                                isInSection = true,
                                blockIndex = blockIdx
                            )
                        )
                        val isEditing = editingStanzaKey == "${block.id}::${stz.id}"
                        appendStanzaRows(
                            rows = rows,
                            blockId = block.id,
                            stanza = stz,
                            blockIdx = blockIdx,
                            isInSection = true,
                            isEditing = isEditing,
                            stanzaEditDraft = stanzaEditDraft,
                            canMergeUp = sIdx > 0,
                            canMergeSectionUp = false,
                            canMergeSectionDown = false
                        )
                    }
                    rows.add(
                        EditorLazyRow.SectionBottomCap(
                            sectionId = block.id,
                            blockIndex = blockIdx
                        )
                    )
                }
            }
        }
    }
    rows.add(EditorLazyRow.AddStanzaAction(blockIndex = blocks.size))
    return rows
}

private fun appendStanzaRows(
    rows: MutableList<EditorLazyRow>,
    blockId: String,
    stanza: LyricStanza,
    blockIdx: Int,
    isInSection: Boolean,
    isEditing: Boolean,
    stanzaEditDraft: List<StanzaDraftLine>,
    canMergeUp: Boolean,
    canMergeSectionUp: Boolean,
    canMergeSectionDown: Boolean
) {
    val hasBody = !stanza.collapsed && (isEditing || stanza.lines.isNotEmpty())
    rows.add(
        EditorLazyRow.StanzaHeader(
            blockId = blockId,
            stanza = stanza,
            blockIndex = blockIdx,
            isInSection = isInSection,
            isEditing = isEditing,
            hasBodyRows = hasBody,
            canMergeUp = canMergeUp,
            canMergeSectionUp = canMergeSectionUp,
            canMergeSectionDown = canMergeSectionDown
        )
    )
    if (stanza.collapsed) return
    if (isEditing) {
        rows.add(EditorLazyRow.StanzaEditHint(blockId, stanza.id, blockIdx, isInSection))
        val size = stanzaEditDraft.size
        stanzaEditDraft.forEachIndexed { dIdx, draft ->
            rows.add(
                EditorLazyRow.StanzaEditDraftItem(
                    blockId = blockId,
                    stanzaId = stanza.id,
                    draft = draft,
                    draftIndex = dIdx,
                    draftSize = size,
                    blockIndex = blockIdx,
                    isInSection = isInSection
                )
            )
        }
        rows.add(EditorLazyRow.StanzaEditFooter(blockId, stanza, blockIdx, isInSection))
    } else {
        val lastIdx = stanza.lines.lastIndex
        stanza.lines.forEachIndexed { lIdx, line ->
            rows.add(
                EditorLazyRow.LyricLineItem(
                    blockId = blockId,
                    stanzaId = stanza.id,
                    line = line,
                    blockIndex = blockIdx,
                    isInSection = isInSection,
                    isLastInStanza = lIdx == lastIdx
                )
            )
        }
    }
}

fun findRowIndexForBlock(rows: List<EditorLazyRow>, blockIndex: Int): Int {
    if (rows.isEmpty() || blockIndex <= 0) return 0
    val idx = rows.indexOfFirst { it !is EditorLazyRow.BlockSpacer && it.blockIndex == blockIndex }
    return if (idx >= 0) idx else 0
}

fun findRowIndexForLine(rows: List<EditorLazyRow>, lineId: String): Int {
    if (rows.isEmpty() || lineId.isBlank()) return -1
    return rows.indexOfFirst { it is EditorLazyRow.LyricLineItem && it.line.id == lineId }
}

/**
 * Wraps any row belonging to an expanded [LyricBlock.SectionBlock] so the outer
 * `surfaceContainerLow` fill and left/right 1dp hairline border remain seamless across slices.
 */
@Composable
fun SectionSliceWrapper(
    isInSection: Boolean,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (!isInSection) {
        Box(modifier = modifier.fillMaxWidth()) { content() }
        return
    }
    val bg = MaterialTheme.colorScheme.surfaceContainerLow
    val borderCol = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val padH = if (isCompact) 12.dp else 16.dp
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(bg)
            .drawBehind {
                val sw = 1.dp.toPx()
                val half = sw / 2f
                drawLine(borderCol, Offset(half, 0f), Offset(half, size.height), strokeWidth = sw)
                drawLine(borderCol, Offset(size.width - half, 0f), Offset(size.width - half, size.height), strokeWidth = sw)
            }
            .padding(horizontal = padH)
    ) {
        content()
    }
}

/**
 * Draws a continuous rounded-card slice (Full / Top / Middle / Bottom) using a single Path stroke
 * and matching clip shape so virtualized LazyColumn rows stitch together seamlessly.
 */
@Composable
fun StanzaSliceFrame(
    edge: SliceEdge,
    cornerRadius: Dp,
    backgroundColor: Color,
    borderColor: Color,
    topDividerColor: Color = Color.Transparent,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = remember(edge, cornerRadius) {
        when (edge) {
            SliceEdge.Full -> RoundedCornerShape(cornerRadius)
            SliceEdge.Top -> RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius)
            SliceEdge.Middle -> RoundedCornerShape(0.dp)
            SliceEdge.Bottom -> RoundedCornerShape(bottomStart = cornerRadius, bottomEnd = cornerRadius)
        }
    }
    val strokePath = remember { Path() }
    val density = LocalDensity.current
    val strokePx = with(density) { 1.dp.toPx() }
    val rPx = with(density) { cornerRadius.toPx() }

    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .drawWithContent {
                drawContent()
                val half = strokePx / 2f
                val w = size.width
                val h = size.height
                if (topDividerColor.alpha > 0.001f && (edge == SliceEdge.Middle || edge == SliceEdge.Bottom)) {
                    drawLine(
                        color = topDividerColor,
                        start = Offset(half, half),
                        end = Offset(w - half, half),
                        strokeWidth = strokePx
                    )
                }
                buildSliceBorderPath(
                    path = strokePath,
                    edge = edge,
                    left = half,
                    top = half,
                    right = w - half,
                    bottom = h - half,
                    radius = rPx.coerceAtMost(minOf(w, h) / 2f)
                )
                drawPath(
                    path = strokePath,
                    color = borderColor,
                    style = Stroke(width = strokePx)
                )
            },
        content = content
    )
}

private fun buildSliceBorderPath(
    path: Path,
    edge: SliceEdge,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    radius: Float
) {
    path.reset()
    when (edge) {
        SliceEdge.Full -> {
            path.addRoundRect(
                RoundRect(
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    cornerRadius = CornerRadius(radius, radius)
                )
            )
        }
        SliceEdge.Top -> {
            val d = radius * 2f
            path.moveTo(left, bottom)
            path.lineTo(left, top + radius)
            path.arcTo(Rect(left, top, left + d, top + d), 180f, 90f, false)
            path.lineTo(right - radius, top)
            path.arcTo(Rect(right - d, top, right, top + d), 270f, 90f, false)
            path.lineTo(right, bottom)
        }
        SliceEdge.Middle -> {
            path.moveTo(left, top)
            path.lineTo(left, bottom)
            path.moveTo(right, top)
            path.lineTo(right, bottom)
        }
        SliceEdge.Bottom -> {
            val d = radius * 2f
            path.moveTo(left, top)
            path.lineTo(left, bottom - radius)
            path.arcTo(Rect(left, bottom - d, left + d, bottom), 180f, -90f, false)
            path.lineTo(right - radius, bottom)
            path.arcTo(Rect(right - d, bottom - d, right, bottom), 90f, -90f, false)
            path.lineTo(right, top)
        }
    }
}

/**
 * Single-pass two-column desktop lyric row replacing `Row(Modifier.height(IntrinsicSize.Min))`.
 * Measures the left JP cell and right ZH cell exactly ONCE each, computes `max(leftH, rightH)`,
 * and draws both continuous card slice borders in one pass — eliminating double-measurement jank.
 */
@Composable
fun DesktopPairedColumnsLayout(
    edge: SliceEdge,
    cornerRadius: Dp,
    leftBg: Color,
    rightBg: Color,
    borderColor: Color,
    dividerColor: Color,
    gap: Dp = 14.dp,
    leftPadTop: Dp = 7.dp,
    leftPadBottom: Dp = 7.dp,
    leftPadH: Dp = 16.dp,
    rightPadTop: Dp = 6.dp,
    rightPadBottom: Dp = 6.dp,
    rightPadH: Dp = 14.dp,
    leftContent: @Composable () -> Unit,
    rightContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val gapPx = with(density) { gap.roundToPx() }
    val strokePx = with(density) { 1.dp.toPx() }
    val rPx = with(density) { cornerRadius.toPx() }
    val layoutDims = remember { IntArray(3) } // [colW, rowH, rightStartX]
    val fillPath = remember { Path() }
    val borderPath = remember { Path() }

    Layout(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val colW = layoutDims[0].toFloat()
                val rowH = layoutDims[1].toFloat()
                val rightX = layoutDims[2].toFloat()
                if (colW <= 0f || rowH <= 0f) return@drawBehind
                val half = strokePx / 2f
                val effR = rPx.coerceAtMost(minOf(colW, rowH) / 2f)

                fun drawColumnCell(xStart: Float, xEnd: Float, fillColor: Color) {
                    fillPath.reset()
                    when (edge) {
                        SliceEdge.Full -> fillPath.addRoundRect(
                            RoundRect(xStart, 0f, xEnd, rowH, CornerRadius(effR, effR))
                        )
                        SliceEdge.Top -> fillPath.addRoundRect(
                            RoundRect(
                                left = xStart, top = 0f, right = xEnd, bottom = rowH,
                                topLeftCornerRadius = CornerRadius(effR, effR),
                                topRightCornerRadius = CornerRadius(effR, effR)
                            )
                        )
                        SliceEdge.Middle -> fillPath.addRect(Rect(xStart, 0f, xEnd, rowH))
                        SliceEdge.Bottom -> fillPath.addRoundRect(
                            RoundRect(
                                left = xStart, top = 0f, right = xEnd, bottom = rowH,
                                bottomLeftCornerRadius = CornerRadius(effR, effR),
                                bottomRightCornerRadius = CornerRadius(effR, effR)
                            )
                        )
                    }
                    drawPath(fillPath, fillColor)
                    if (dividerColor.alpha > 0.001f && (edge == SliceEdge.Middle || edge == SliceEdge.Bottom)) {
                        drawLine(dividerColor, Offset(xStart + half, half), Offset(xEnd - half, half), strokePx)
                    }
                    buildSliceBorderPath(
                        path = borderPath,
                        edge = edge,
                        left = xStart + half,
                        top = half,
                        right = xEnd - half,
                        bottom = rowH - half,
                        radius = effR
                    )
                    drawPath(borderPath, borderColor, style = Stroke(width = strokePx))
                }

                drawColumnCell(0f, colW, leftBg)
                drawColumnCell(rightX, rightX + colW, rightBg)
            },
        content = {
            Box(
                modifier = Modifier.padding(
                    start = leftPadH,
                    end = leftPadH,
                    top = leftPadTop,
                    bottom = leftPadBottom
                )
            ) {
                leftContent()
            }
            Box(
                modifier = Modifier.padding(
                    start = rightPadH,
                    end = rightPadH,
                    top = rightPadTop,
                    bottom = rightPadBottom
                )
            ) {
                rightContent()
            }
        }
    ) { measurables, constraints ->
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
        val colW = ((maxW - gapPx) / 2).coerceAtLeast(0)
        val childConstraints = Constraints(
            minWidth = colW,
            maxWidth = colW,
            minHeight = 0,
            maxHeight = Constraints.Infinity
        )
        val leftPlaceable = measurables[0].measure(childConstraints)
        val rightPlaceable = measurables[1].measure(childConstraints)
        val rowH = max(leftPlaceable.height, rightPlaceable.height)
        val rightX = colW + gapPx
        layoutDims[0] = colW
        layoutDims[1] = rowH
        layoutDims[2] = rightX

        layout(maxW, rowH) {
            // Left JP bottom-aligned, right ZH vertically centered (matching previous IntrinsicSize.Min layout)
            leftPlaceable.placeRelative(0, rowH - leftPlaceable.height)
            rightPlaceable.placeRelative(rightX, (rowH - rightPlaceable.height) / 2)
        }
    }
}

@Composable
fun SectionCapSlice(
    isCompact: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.surfaceContainerLow
    val borderCol = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val padH = if (isCompact) 12.dp else 16.dp
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .height(padH)
            .clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
            .background(bg)
            .drawBehind {
                val sw = 1.dp.toPx()
                val half = sw / 2f
                val r = 22.dp.toPx().coerceAtMost(minOf(size.width, size.height))
                val d = r * 2f
                val p = Path().apply {
                    moveTo(half, 0f)
                    lineTo(half, size.height - half - r)
                    arcTo(Rect(half, size.height - half - d, half + d, size.height - half), 180f, -90f, false)
                    lineTo(size.width - half - r, size.height - half)
                    arcTo(Rect(size.width - half - d, size.height - half - d, size.width - half, size.height - half), 90f, -90f, false)
                    lineTo(size.width - half, 0f)
                }
                drawPath(p, borderCol, style = Stroke(width = sw))
            }
    )
}
