package com.yoiya.ui.components.markdown

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.platform.desktopHandCursor

private sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class CodeBlock(val lang: String, val code: String) : MdBlock
    data class BlockQuote(val lines: List<String>, val isThinking: Boolean) : MdBlock
    data class ListItem(val marker: String, val text: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

private val HEADING_REGEX = Regex("^(#{1,4})\\s+(.*)$")
private val ORDERED_REGEX = Regex("^(\\d+[.)])\\s+(.*)$")
private val UNORDERED_REGEX = Regex("^[-*+]\\s+(.*)$")
private val HR_REGEX = Regex("^([-*_])\\1{2,}$")
private val TABLE_SEP_REGEX = Regex("^\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?$")

private fun splitTableRow(line: String): List<String> =
    line.trim()
        .removePrefix("|")
        .removeSuffix("|")
        .split("|")
        .map { it.trim() }

private fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.isEmpty()) {
            i++
            continue
        }

        // Fenced code block
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val buf = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                if (buf.isNotEmpty()) buf.append('\n')
                buf.append(lines[i])
                i++
            }
            if (i < lines.size) i++
            blocks.add(MdBlock.CodeBlock(lang, buf.toString()))
            continue
        }

        // Horizontal rule
        if (HR_REGEX.matches(trimmed)) {
            blocks.add(MdBlock.Divider)
            i++
            continue
        }

        // Heading
        val hm = HEADING_REGEX.matchEntire(trimmed)
        if (hm != null) {
            blocks.add(MdBlock.Heading(hm.groupValues[1].length, hm.groupValues[2]))
            i++
            continue
        }

        // Blockquote (special-case reasoning model "> **思考过程**")
        if (trimmed.startsWith(">")) {
            val qLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                qLines.add(lines[i].trim().removePrefix(">").removePrefix(" "))
                i++
            }
            val first = qLines.firstOrNull()?.trim().orEmpty()
            val isThinking = first.contains("思考过程")
            val bodyLines = if (isThinking && qLines.size > 1) qLines.drop(1) else qLines
            blocks.add(MdBlock.BlockQuote(bodyLines, isThinking))
            continue
        }

        // GFM Table
        if (trimmed.contains("|") && i + 1 < lines.size && TABLE_SEP_REGEX.matches(lines[i + 1].trim())) {
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
                rows.add(splitTableRow(lines[i]))
                i++
            }
            blocks.add(MdBlock.Table(headers, rows))
            continue
        }

        // Ordered / unordered list items
        val om = ORDERED_REGEX.matchEntire(trimmed)
        if (om != null) {
            blocks.add(MdBlock.ListItem(om.groupValues[1], om.groupValues[2]))
            i++
            continue
        }
        val um = UNORDERED_REGEX.matchEntire(trimmed)
        if (um != null) {
            blocks.add(MdBlock.ListItem("•", um.groupValues[1]))
            i++
            continue
        }

        // Paragraph (group consecutive plain lines)
        val pBuf = StringBuilder(trimmed)
        i++
        while (i < lines.size) {
            val next = lines[i].trim()
            if (
                next.isEmpty() ||
                next.startsWith("```") ||
                next.startsWith(">") ||
                HR_REGEX.matches(next) ||
                HEADING_REGEX.matches(next) ||
                ORDERED_REGEX.matches(next) ||
                UNORDERED_REGEX.matches(next) ||
                (next.contains("|") && i + 1 < lines.size && TABLE_SEP_REGEX.matches(lines[i + 1].trim()))
            ) break
            pBuf.append('\n').append(next)
            i++
        }
        blocks.add(MdBlock.Paragraph(pBuf.toString()))
    }
    return blocks
}

private fun parseInlineMarkdown(
    text: String,
    primaryColor: Color,
    codeBg: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val len = text.length
    while (i < len) {
        // Bold **...**
        if (i + 1 < len && text[i] == '*' && text[i + 1] == '*') {
            val end = text.indexOf("**", i + 2)
            if (end > i + 2) {
                val startIdx = length
                append(text.substring(i + 2, end))
                addStyle(
                    SpanStyle(fontWeight = FontWeight.Bold, color = primaryColor),
                    startIdx,
                    length
                )
                i = end + 2
                continue
            }
        }
        // Strikethrough ~~...~~
        if (i + 1 < len && text[i] == '~' && text[i + 1] == '~') {
            val end = text.indexOf("~~", i + 2)
            if (end > i + 2) {
                val startIdx = length
                append(text.substring(i + 2, end))
                addStyle(
                    SpanStyle(textDecoration = TextDecoration.LineThrough),
                    startIdx,
                    length
                )
                i = end + 2
                continue
            }
        }
        // Inline code `...`
        if (text[i] == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                val startIdx = length
                append(text.substring(i + 1, end))
                addStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg),
                    startIdx,
                    length
                )
                i = end + 1
                continue
            }
        }
        // Italic *...*
        if (text[i] == '*' && (i + 1 >= len || text[i + 1] != ' ')) {
            val end = text.indexOf('*', i + 1)
            if (end > i + 1) {
                val startIdx = length
                append(text.substring(i + 1, end))
                addStyle(
                    SpanStyle(fontStyle = FontStyle.Italic),
                    startIdx,
                    length
                )
                i = end + 1
                continue
            }
        }
        // Markdown link [label](url)
        if (text[i] == '[') {
            val closeBracket = text.indexOf("](", i + 1)
            if (closeBracket > i + 1) {
                val closeParen = text.indexOf(')', closeBracket + 2)
                if (closeParen > closeBracket + 2) {
                    val startIdx = length
                    append(text.substring(i + 1, closeBracket))
                    addStyle(
                        SpanStyle(color = primaryColor, textDecoration = TextDecoration.Underline),
                        startIdx,
                        length
                    )
                    i = closeParen + 1
                    continue
                }
            }
        }
        append(text[i])
        i++
    }
}

/**
 * Pure-Compose streaming-friendly Markdown renderer matching `.md-body` styles
 * (headings, bold primary highlights, collapsible thinking block, code blocks, GFM tables).
 */
@Composable
fun ComposeMarkdown(
    content: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 13.5.sp,
    lineHeight: TextUnit = 21.sp,
    streaming: Boolean = false
) {
    val primary = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
    val blocks = remember(content) { parseMarkdownBlocks(content) }

    SelectionContainer {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            blocks.forEachIndexed { idx, block ->
                when (block) {
                    is MdBlock.Heading -> {
                        val hSize = when (block.level) {
                            1 -> (fontSize.value + 4f).sp
                            2 -> (fontSize.value + 2.5f).sp
                            3 -> (fontSize.value + 1f).sp
                            else -> fontSize
                        }
                        Text(
                            text = parseInlineMarkdown(block.text, primary, codeBg),
                            fontSize = hSize,
                            lineHeight = (hSize.value * 1.4f).sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = if (idx == 0) 0.dp else 4.dp)
                        )
                    }
                    is MdBlock.Paragraph -> {
                        Text(
                            text = parseInlineMarkdown(block.text, primary, codeBg),
                            fontSize = fontSize,
                            lineHeight = lineHeight,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    is MdBlock.ListItem -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = block.marker,
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                fontWeight = FontWeight.SemiBold,
                                color = primary
                            )
                            Text(
                                text = parseInlineMarkdown(block.text, primary, codeBg),
                                fontSize = fontSize,
                                lineHeight = lineHeight,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    is MdBlock.BlockQuote -> {
                        if (block.isThinking) {
                            ThinkingQuoteCard(
                                text = block.lines.joinToString("\n"),
                                isThinkingActive = streaming && idx == blocks.lastIndex,
                                fontSize = (fontSize.value - 1f).sp,
                                primary = primary,
                                codeBg = codeBg
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    .padding(horizontal = 10.dp, vertical = 7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(18.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(primary.copy(alpha = 0.7f))
                                        .padding(top = 2.dp)
                                )
                                Text(
                                    text = parseInlineMarkdown(block.lines.joinToString("\n"), primary, codeBg),
                                    fontSize = (fontSize.value - 0.5f).sp,
                                    lineHeight = lineHeight,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                            }
                        }
                    }
                    is MdBlock.CodeBlock -> {
                        val clipboard = LocalClipboardManager.current
                        var copied by remember(block.code) { mutableStateOf(false) }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = block.lang.ifBlank { "code" },
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                clipboard.setText(AnnotatedString(block.code))
                                                copied = true
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .desktopHandCursor(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            if (copied) LucideIcons.Check else LucideIcons.Copy,
                                            contentDescription = "复制代码",
                                            modifier = Modifier.size(12.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            if (copied) "已复制" else "复制",
                                            fontSize = 10.5.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                Text(
                                    text = block.code,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = (fontSize.value - 1f).sp,
                                    lineHeight = (fontSize.value * 1.45f).sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                    is MdBlock.Table -> {
                        val borderCol = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, borderCol),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest
                        ) {
                            Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                ) {
                                    block.headers.forEach { h ->
                                        Text(
                                            text = parseInlineMarkdown(h, primary, codeBg),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .widthIn(min = 80.dp, max = 240.dp)
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                block.rows.forEach { row ->
                                    HorizontalDivider(color = borderCol.copy(alpha = 0.5f))
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        block.headers.indices.forEach { colIdx ->
                                            val cell = row.getOrElse(colIdx) { "" }
                                            Text(
                                                text = parseInlineMarkdown(cell, primary, codeBg),
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                modifier = Modifier
                                                    .widthIn(min = 80.dp, max = 240.dp)
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is MdBlock.Divider -> {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                            modifier = Modifier.padding(vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingQuoteCard(
    text: String,
    isThinkingActive: Boolean,
    fontSize: TextUnit,
    primary: Color,
    codeBg: Color
) {
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .desktopHandCursor(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                if (expanded) LucideIcons.ChevronDown else LucideIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isThinkingActive) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.6.dp,
                    color = primary
                )
                Text(
                    text = "正在思考…",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = primary,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    text = "思考过程",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
            if (!expanded) {
                Text(
                    text = "点击展开",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
            }
        }
        AnimatedVisibility(
    visible = expanded,
    enter = YoiyaMotion.collapseEnter(),
    exit = YoiyaMotion.collapseExit()
) {
            Text(
                text = parseInlineMarkdown(text, primary, codeBg),
                fontSize = fontSize,
                lineHeight = (fontSize.value * 1.48f).sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 9.dp)
            )
        }
    }
}
