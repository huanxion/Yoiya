package com.yoiya.ui.components.dict

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.platform.desktopHandCursor
import java.net.URLDecoder
import kotlin.math.max

/**
 * Immutable DOM node parsed from Yomitan/Fushi structured-content JSON.
 */
class YomitanDomNode(
    val tag: String, // "#text" for text leaves
    val text: String = "",
    val attrs: Map<String, String> = emptyMap(),
    val inlineStyle: Map<String, String> = emptyMap(),
    val href: String? = null,
    val title: String? = null,
    val lang: String? = null,
    val open: Boolean = false,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val isImage: Boolean = false,
    val imagePath: String? = null,
    val imageAlt: String? = null,
    val children: List<YomitanDomNode> = emptyList(),
    var parent: YomitanDomNode? = null,
    var siblingIndex: Int = 0,
    var siblingCount: Int = 1
) {
    fun prevSibling(): YomitanDomNode? {
        val p = parent ?: return null
        return if (siblingIndex > 0) p.children.getOrNull(siblingIndex - 1) else null
    }

    fun isFirstOfType(): Boolean {
        val p = parent ?: return true
        for (i in 0 until siblingIndex) {
            if (p.children[i].tag == tag) return false
        }
        return true
    }

    fun isLastOfType(): Boolean {
        val p = parent ?: return true
        for (i in (siblingIndex + 1) until p.children.size) {
            if (p.children[i].tag == tag) return false
        }
        return true
    }

    fun reverseTypeIndex(): Int {
        val p = parent ?: return 1
        var count = 0
        for (i in p.children.lastIndex downTo siblingIndex) {
            if (p.children[i].tag == tag) count++
        }
        return count.coerceAtLeast(1)
    }

    fun effectiveLang(): String {
        var cur: YomitanDomNode? = this
        while (cur != null) {
            if (!cur.lang.isNullOrBlank()) return cur.lang
            cur = cur.parent
        }
        return "ja"
    }

    fun plainText(): String = buildString {
        if (tag == "#text") {
            append(text)
        } else {
            for (c in children) {
                if (c.tag == "rt" || c.tag == "rp") continue
                append(c.plainText())
            }
        }
    }
}

fun parseYomitanDom(el: JsonElement?, maxDepth: Int = 24): List<YomitanDomNode> {
    if (el == null || el.isJsonNull || maxDepth <= 0) return emptyList()
    return when {
        el.isJsonPrimitive -> {
            val s = el.asString
            if (s.isEmpty()) emptyList() else listOf(YomitanDomNode(tag = "#text", text = s))
        }
        el.isJsonArray -> {
            val out = mutableListOf<YomitanDomNode>()
            for (child in el.asJsonArray) {
                out.addAll(parseYomitanDom(child, maxDepth - 1))
            }
            out
        }
        el.isJsonObject -> {
            val obj = el.asJsonObject
            val type = obj.get("type")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
            if (type == "text") {
                val txt = obj.get("text")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                return if (txt.isEmpty()) emptyList() else listOf(YomitanDomNode(tag = "#text", text = txt))
            }
            if (type == "structured-content") {
                return parseYomitanDom(obj.get("content"), maxDepth - 1)
            }
            val tag = (obj.get("tag")?.takeIf { it.isJsonPrimitive }?.asString ?: "span").lowercase()
            val attrs = LinkedHashMap<String, String>()
            obj.getAsJsonObject("data")?.let { dataObj ->
                for ((k, v) in dataObj.entrySet()) {
                    if (v.isJsonPrimitive) {
                        attrs[toYomitanDataAttr(k).lowercase()] = v.asString
                    }
                }
            }
            obj.get("title")?.takeIf { it.isJsonPrimitive }?.asString?.let { attrs["title"] = it }
            obj.get("lang")?.takeIf { it.isJsonPrimitive }?.asString?.let { attrs["lang"] = it }
            val href = obj.get("href")?.takeIf { it.isJsonPrimitive }?.asString
            if (href != null) attrs["href"] = href

            val styleMap = LinkedHashMap<String, String>()
            obj.getAsJsonObject("style")?.let { stObj ->
                for ((k, v) in stObj.entrySet()) {
                    if (!v.isJsonPrimitive) continue
                    val p = v.asJsonPrimitive
                    val strVal = if (p.isNumber && k in NUMERIC_EM_KEYS) {
                        "${p.asDouble}em"
                    } else {
                        p.asString
                    }
                    styleMap[k] = strVal
                }
            }

            val isImg = type == "image" || tag == "img"
            val imgPath = obj.get("path")?.takeIf { it.isJsonPrimitive }?.asString
            val imgAlt = obj.get("alt")?.takeIf { it.isJsonPrimitive }?.asString
            val rawChildren = if (isImg) emptyList() else parseYomitanDom(obj.get("content"), maxDepth - 1)

            val node = YomitanDomNode(
                tag = if (isImg) "img" else tag,
                attrs = attrs,
                inlineStyle = styleMap,
                href = href,
                title = attrs["title"],
                lang = attrs["lang"],
                open = obj.get("open")?.takeIf { it.isJsonPrimitive }?.asBoolean == true,
                colSpan = obj.get("colSpan")?.takeIf { it.isJsonPrimitive }?.asInt ?: 1,
                rowSpan = obj.get("rowSpan")?.takeIf { it.isJsonPrimitive }?.asInt ?: 1,
                isImage = isImg,
                imagePath = imgPath,
                imageAlt = imgAlt,
                children = rawChildren
            )
            linkChildren(node)
            listOf(node)
        }
        else -> emptyList()
    }
}

private val NUMERIC_EM_KEYS = setOf("marginTop", "marginRight", "marginBottom", "marginLeft")

private fun linkChildren(parent: YomitanDomNode) {
    val total = parent.children.size
    parent.children.forEachIndexed { idx, child ->
        child.parent = parent
        child.siblingIndex = idx
        child.siblingCount = total
    }
}

private fun estimateTextWidthEm(text: String): Float {
    var w = 0f
    for (ch in text) {
        w += when {
            ch.code > 0x2E80 -> 1.02f
            ch == ' ' -> 0.30f
            ch.code in 0x0021..0x007E -> 0.56f
            else -> 0.78f
        }
    }
    return w
}

private fun roundedShapeFromStyle(st: DictComputedStyle): RoundedCornerShape = RoundedCornerShape(
    topStart = st.borderTopStartRadiusDp.dp,
    topEnd = st.borderTopEndRadiusDp.dp,
    bottomEnd = st.borderBottomEndRadiusDp.dp,
    bottomStart = st.borderBottomStartRadiusDp.dp
)

private fun Modifier.applyDictBoxDecor(st: DictComputedStyle): Modifier {
    val shape = roundedShapeFromStyle(st)
    var m = this
    if (st.hasAnyMargin) {
        m = m.padding(
            start = st.marginStartDp.dp,
            top = st.marginTopDp.dp,
            end = st.marginEndDp.dp,
            bottom = st.marginBottomDp.dp
        )
    }
    if (st.opacity < 0.99f) {
        m = m.alpha(st.opacity)
    }
    val bg = st.backgroundColor
    if (bg != null && bg != Color.Transparent) {
        m = m.clip(shape).background(bg, shape)
    }
    if (st.hasUniformBorder && st.borderColor != null) {
        m = m.border(st.borderTopWidthDp.dp, st.borderColor, shape)
    } else if (st.hasAnyBorder && st.borderColor != null) {
        val bc = st.borderColor
        val bt = st.borderTopWidthDp
        val bb = st.borderBottomWidthDp
        val bs = st.borderStartWidthDp
        val be = st.borderEndWidthDp
        m = m.drawBehind {
            if (bt > 0f) {
                val px = bt.dp.toPx()
                drawLine(bc, Offset(0f, px / 2f), Offset(size.width, px / 2f), strokeWidth = px)
            }
            if (bb > 0f) {
                val px = bb.dp.toPx()
                drawLine(bc, Offset(0f, size.height - px / 2f), Offset(size.width, size.height - px / 2f), strokeWidth = px)
            }
            if (bs > 0f) {
                val px = bs.dp.toPx()
                drawLine(bc, Offset(px / 2f, 0f), Offset(px / 2f, size.height), strokeWidth = px)
            }
            if (be > 0f) {
                val px = be.dp.toPx()
                drawLine(bc, Offset(size.width - px / 2f, 0f), Offset(size.width - px / 2f, size.height), strokeWidth = px)
            }
        }
    }
    if (st.hasAnyPadding) {
        m = m.padding(
            start = st.paddingStartDp.dp,
            top = st.paddingTopDp.dp,
            end = st.paddingEndDp.dp,
            bottom = st.paddingBottomDp.dp
        )
    }
    return m
}

private val ACCENT_IMG_REGEX = Regex("アクセント|accent|downstep", RegexOption.IGNORE_CASE)
private val QUERY_LINK_REGEX = Regex("^\\?query=([^&#]+)")

private fun decodeQueryTerm(href: String): String? {
    val m = QUERY_LINK_REGEX.find(href) ?: return null
    val raw = m.groupValues[1].replace("+", " ")
    return try {
        URLDecoder.decode(raw, "UTF-8")
    } catch (_: Throwable) {
        raw
    }
}

private fun isBlockNode(
    node: YomitanDomNode,
    stylesheet: ParsedDictStylesheet,
    vars: Map<String, String>,
    isDark: Boolean,
    parentStyle: DictComputedStyle,
    rootFontSizeSp: Float
): Boolean {
    if (node.tag == "#text" || node.tag == "br" || node.tag == "img" || node.tag == "ruby") return false
    if (node.tag in setOf("div", "p", "ul", "ol", "li", "details", "summary", "table", "thead", "tbody", "tfoot", "tr")) {
        val st = resolveDictNodeStyle(node, stylesheet, vars, isDark, parentStyle, rootFontSizeSp)
        return st.display != "inline" && st.display != "inline-block"
    }
    val st = resolveDictNodeStyle(node, stylesheet, vars, isDark, parentStyle, rootFontSizeSp)
    return st.display == "block" || st.display == "list-item"
}

private class InlineBuilderContext(
    val builder: AnnotatedString.Builder,
    val inlineContents: MutableMap<String, InlineTextContent>,
    val stylesheet: ParsedDictStylesheet,
    val vars: Map<String, String>,
    val isDark: Boolean,
    val rootFontSizeSp: Float,
    val primaryColor: Color,
    val dangerColor: Color,
    val onLookupTerm: (String) -> Unit,
    val onOpenExternalUrl: (String) -> Unit
) {
    private var idSeq = 0
    fun nextId(prefix: String): String = "${prefix}_${idSeq++}"
}

private fun extractRubyBaseAndRt(node: YomitanDomNode): Pair<String, String> {
    val base = StringBuilder()
    val rt = StringBuilder()
    for (c in node.children) {
        when (c.tag) {
            "rt" -> rt.append(c.plainText())
            "rp" -> {}
            else -> base.append(c.plainText())
        }
    }
    return base.toString() to rt.toString()
}

private fun appendInlineNode(
    ctx: InlineBuilderContext,
    node: YomitanDomNode,
    parentStyle: DictComputedStyle
) {
    if (node.tag == "#text") {
        val t = node.text
        if (t.isNotEmpty()) {
            ctx.builder.append(t)
        }
        return
    }
    if (node.tag == "br") {
        ctx.builder.append('\n')
        return
    }

    val st = resolveDictNodeStyle(node, ctx.stylesheet, ctx.vars, ctx.isDark, parentStyle, ctx.rootFontSizeSp)
    if (st.display == "none") return

    if (node.isImage) {
        val path = node.imagePath.orEmpty()
        if (ACCENT_IMG_REGEX.containsMatchIn(path)) {
            val sIdx = ctx.builder.pushStyle(SpanStyle(color = ctx.dangerColor, fontWeight = FontWeight.Bold))
            ctx.builder.append("┐")
            ctx.builder.pop(sIdx)
        } else if (!node.imageAlt.isNullOrBlank()) {
            val sIdx = ctx.builder.pushStyle(
                SpanStyle(
                    fontSize = (st.fontSizeSp * 0.85f).sp,
                    color = (st.color ?: ctx.primaryColor).copy(alpha = 0.82f)
                )
            )
            ctx.builder.append(node.imageAlt)
            ctx.builder.pop(sIdx)
        }
        return
    }

    // ::before content
    st.beforeContent?.takeIf { it.isNotEmpty() }?.let { bc ->
        val bi = ctx.builder.pushStyle(
            SpanStyle(
                color = (st.beforeColor ?: st.color ?: Color.Unspecified).copy(alpha = st.beforeOpacity),
                fontSize = st.fontSizeSp.sp
            )
        )
        ctx.builder.append(bc)
        ctx.builder.pop(bi)
    }

    // True superscript <ruby> via InlineTextContent
    if (node.tag == "ruby") {
        val (baseText, rtText) = extractRubyBaseAndRt(node)
        if (baseText.isEmpty()) return
        if (rtText.isEmpty()) {
            ctx.builder.append(baseText)
            return
        }
        val rubyScale = 0.56f
        val baseW = estimateTextWidthEm(baseText)
        val rtW = estimateTextWidthEm(rtText) * rubyScale
        val widthEm = (max(baseW, rtW) + 0.08f).coerceIn(0.6f, 24f)
        val id = ctx.nextId("rb")
        val textCol = st.color ?: Color.Unspecified
        val fs = st.fontSizeSp.sp
        val rtFs = (st.fontSizeSp * rubyScale).coerceAtLeast(7.5f).sp
        val fw = st.fontWeight
        ctx.inlineContents[id] = InlineTextContent(
            placeholder = Placeholder(
                width = widthEm.em,
                height = 1.66f.em,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextBottom
            )
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    text = rtText,
                    fontSize = rtFs,
                    lineHeight = rtFs,
                    color = textCol.let { if (it == Color.Unspecified) Color.Unspecified else it.copy(alpha = 0.85f) },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
                Text(
                    text = baseText,
                    fontSize = fs,
                    lineHeight = (st.fontSizeSp * 1.05f).sp,
                    fontWeight = fw,
                    color = textCol,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip
                )
            }
        }
        ctx.builder.appendInlineContent(id, baseText)
        return
    }

    // Inline-block pill/badge (e.g. 外字 circular/bordered badges in Japanese dictionaries!)
    if (st.display == "inline-block" && (st.hasAnyBorder || (st.backgroundColor != null && st.backgroundColor != Color.Transparent))) {
        val label = node.plainText()
        if (label.isNotEmpty() && label.length <= 16) {
            val id = ctx.nextId("bd")
            val textW = estimateTextWidthEm(label)
            val padEm = ((st.paddingStartDp + st.paddingEndDp + 4f) / st.fontSizeSp.coerceAtLeast(8f)).coerceIn(0.25f, 1.4f)
            val widthEm = (textW + padEm).coerceIn(0.9f, 18f)
            val heightEm = 1.38f
            val fg = st.color ?: Color.Unspecified
            val fs = st.fontSizeSp.sp
            val fw = st.fontWeight
            val decorMod = Modifier.applyDictBoxDecor(
                st.copy(
                    marginTopDp = 0f,
                    marginBottomDp = 0f,
                    marginStartDp = 0f,
                    marginEndDp = 0f,
                    paddingTopDp = st.paddingTopDp.coerceAtLeast(0.5f),
                    paddingBottomDp = st.paddingBottomDp.coerceAtLeast(0.5f),
                    paddingStartDp = st.paddingStartDp.coerceAtLeast(2.5f),
                    paddingEndDp = st.paddingEndDp.coerceAtLeast(2.5f)
                )
            )
            ctx.inlineContents[id] = InlineTextContent(
                placeholder = Placeholder(
                    width = widthEm.em,
                    height = heightEm.em,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) {
                Box(
                    modifier = decorMod,
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = fs,
                        lineHeight = fs,
                        fontWeight = fw,
                        color = fg,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            ctx.builder.appendInlineContent(id, label)
            return
        }
    }

    // Handle <a> links (?query=... internal lookup or external URL)
    if (node.tag == "a" && !node.href.isNullOrBlank()) {
        val href = node.href
        val qTerm = decodeQueryTerm(href)
        val linkColor = st.color ?: ctx.primaryColor
        val linkStyle = TextLinkStyles(
            style = SpanStyle(
                color = linkColor,
                fontWeight = st.fontWeight,
                fontStyle = st.fontStyle,
                textDecoration = st.textDecoration ?: TextDecoration.None
            )
        )
        val annotation = when {
            qTerm != null -> LinkAnnotation.Clickable(
                tag = "dict_q_$qTerm",
                styles = linkStyle,
                linkInteractionListener = { ctx.onLookupTerm(qTerm) }
            )
            href.startsWith("http://") || href.startsWith("https://") -> LinkAnnotation.Clickable(
                tag = "dict_url_$href",
                styles = linkStyle,
                linkInteractionListener = { ctx.onOpenExternalUrl(href) }
            )
            else -> null
        }
        if (annotation != null) {
            val lIdx = ctx.builder.pushLink(annotation)
            for (c in node.children) appendInlineNode(ctx, c, st)
            ctx.builder.pop(lIdx)
            st.afterContent?.takeIf { it.isNotEmpty() }?.let { ctx.builder.append(it) }
            return
        }
    }

    val spanStyle = SpanStyle(
        color = st.color ?: Color.Unspecified,
        background = st.backgroundColor ?: Color.Unspecified,
        fontSize = if (st.fontSizeSp != parentStyle.fontSizeSp) st.fontSizeSp.sp else androidx.compose.ui.unit.TextUnit.Unspecified,
        fontWeight = st.fontWeight,
        fontStyle = st.fontStyle,
        textDecoration = st.textDecoration
    )
    val pushed = ctx.builder.pushStyle(spanStyle)
    for (c in node.children) appendInlineNode(ctx, c, st)
    ctx.builder.pop(pushed)

    st.afterContent?.takeIf { it.isNotEmpty() }?.let { ctx.builder.append(it) }
}

@Composable
private fun RenderInlineRun(
    nodes: List<YomitanDomNode>,
    parentStyle: DictComputedStyle,
    stylesheet: ParsedDictStylesheet,
    vars: Map<String, String>,
    isDark: Boolean,
    rootFontSizeSp: Float,
    primaryColor: Color,
    dangerColor: Color,
    onLookupTerm: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    val built = remember(nodes, vars, isDark, parentStyle, rootFontSizeSp) {
        val sb = AnnotatedString.Builder()
        val inlineMap = LinkedHashMap<String, InlineTextContent>()
        val ctx = InlineBuilderContext(
            builder = sb,
            inlineContents = inlineMap,
            stylesheet = stylesheet,
            vars = vars,
            isDark = isDark,
            rootFontSizeSp = rootFontSizeSp,
            primaryColor = primaryColor,
            dangerColor = dangerColor,
            onLookupTerm = onLookupTerm,
            onOpenExternalUrl = onOpenExternalUrl
        )
        for (n in nodes) {
            appendInlineNode(ctx, n, parentStyle)
        }
        sb.toAnnotatedString() to inlineMap
    }
    val annotated = built.first
    if (annotated.text.isEmpty() && built.second.isEmpty()) return
    val lineHeightSp = (parentStyle.fontSizeSp * (parentStyle.lineHeightEm ?: 1.60f)).sp
    Text(
        text = annotated,
        inlineContent = built.second,
        style = TextStyle(
            color = parentStyle.color ?: MaterialTheme.colorScheme.onSurface,
            fontSize = parentStyle.fontSizeSp.sp,
            lineHeight = lineHeightSp,
            fontWeight = parentStyle.fontWeight,
            fontStyle = parentStyle.fontStyle,
            textDecoration = parentStyle.textDecoration,
            textAlign = parentStyle.textAlign ?: TextAlign.Unspecified
        )
    )
}

@Composable
private fun RenderDomChildren(
    children: List<YomitanDomNode>,
    parentStyle: DictComputedStyle,
    stylesheet: ParsedDictStylesheet,
    vars: Map<String, String>,
    isDark: Boolean,
    rootFontSizeSp: Float,
    primaryColor: Color,
    dangerColor: Color,
    onLookupTerm: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    val inlineRun = mutableListOf<YomitanDomNode>()

    @Composable
    fun flushInline() {
        if (inlineRun.isEmpty()) return
        val snapshot = inlineRun.toList()
        inlineRun.clear()
        RenderInlineRun(
            nodes = snapshot,
            parentStyle = parentStyle,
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

    for (child in children) {
        if (isBlockNode(child, stylesheet, vars, isDark, parentStyle, rootFontSizeSp)) {
            flushInline()
            RenderBlockNode(
                node = child,
                parentStyle = parentStyle,
                stylesheet = stylesheet,
                vars = vars,
                isDark = isDark,
                rootFontSizeSp = rootFontSizeSp,
                primaryColor = primaryColor,
                dangerColor = dangerColor,
                onLookupTerm = onLookupTerm,
                onOpenExternalUrl = onOpenExternalUrl
            )
        } else {
            inlineRun.add(child)
        }
    }
    flushInline()
}

@Composable
private fun RenderBlockNode(
    node: YomitanDomNode,
    parentStyle: DictComputedStyle,
    stylesheet: ParsedDictStylesheet,
    vars: Map<String, String>,
    isDark: Boolean,
    rootFontSizeSp: Float,
    primaryColor: Color,
    dangerColor: Color,
    onLookupTerm: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    val st = resolveDictNodeStyle(node, stylesheet, vars, isDark, parentStyle, rootFontSizeSp)
    if (st.display == "none") return

    when (node.tag) {
        "details" -> {
            val summaryNode = node.children.firstOrNull { it.tag == "summary" }
            val bodyNodes = node.children.filter { it !== summaryNode }
            var expanded by remember(node) { mutableStateOf(node.open) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = !expanded }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .desktopHandCursor(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        if (expanded) LucideIcons.ChevronDown else LucideIcons.ChevronRight,
                        contentDescription = null,
                        tint = primaryColor,
                        modifier = Modifier.size(14.dp)
                    )
                    if (summaryNode != null) {
                        RenderInlineRun(
                            nodes = summaryNode.children,
                            parentStyle = st.copy(color = primaryColor, fontWeight = FontWeight.SemiBold, fontSizeSp = (st.fontSizeSp * 0.94f)),
                            stylesheet = stylesheet,
                            vars = vars,
                            isDark = isDark,
                            rootFontSizeSp = rootFontSizeSp,
                            primaryColor = primaryColor,
                            dangerColor = dangerColor,
                            onLookupTerm = onLookupTerm,
                            onOpenExternalUrl = onOpenExternalUrl
                        )
                    } else {
                        Text("详情", fontSize = (st.fontSizeSp * 0.94f).sp, fontWeight = FontWeight.SemiBold, color = primaryColor)
                    }
                }
                AnimatedVisibility(
    visible = expanded,
    enter = YoiyaMotion.collapseEnter(),
    exit = YoiyaMotion.collapseExit()
) {
                    Column(modifier = Modifier.padding(start = 10.dp, end = 8.dp, bottom = 7.dp)) {
                        RenderDomChildren(
                            children = bodyNodes,
                            parentStyle = st,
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
        "ul", "ol" -> {
            val isOrdered = node.tag == "ol"
            val listStyle = st.listStyleType?.trim()?.trim('"', '\'')?.lowercase()
            val showBullet = listStyle != "none"
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .applyDictBoxDecor(st)
                    .padding(start = if (showBullet) 4.dp else 0.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                var itemNum = 1
                node.children.forEach { li ->
                    if (li.tag == "li") {
                        val liStyle = resolveDictNodeStyle(li, stylesheet, vars, isDark, st, rootFontSizeSp)
                        if (liStyle.display != "none") {
                            val marker = when {
                                !showBullet || liStyle.listStyleType == "none" -> null
                                isOrdered -> "${itemNum++}."
                                !liStyle.listStyleType.isNullOrBlank() &&
                                    liStyle.listStyleType.lowercase() !in setOf("disc", "circle", "square", "decimal") ->
                                    liStyle.listStyleType.trim('"', '\'')
                                else -> "•"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .applyDictBoxDecor(liStyle),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (marker != null) {
                                    Text(
                                        text = marker,
                                        fontSize = liStyle.fontSizeSp.sp,
                                        lineHeight = (liStyle.fontSizeSp * (liStyle.lineHeightEm ?: 1.6f)).sp,
                                        color = (liStyle.color ?: MaterialTheme.colorScheme.onSurface).copy(alpha = 0.72f),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    RenderDomChildren(
                                        children = li.children,
                                        parentStyle = liStyle,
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
                    } else {
                        RenderBlockNode(
                            node = li,
                            parentStyle = st,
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
        "table" -> {
            val rows = mutableListOf<YomitanDomNode>()
            fun collectRows(n: YomitanDomNode) {
                for (c in n.children) {
                    if (c.tag == "tr") rows.add(c)
                    else if (c.tag in setOf("thead", "tbody", "tfoot")) collectRows(c)
                }
            }
            collectRows(node)
            val borderCol = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            Surface(
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .horizontalScroll(rememberScrollState()),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, borderCol),
                color = MaterialTheme.colorScheme.surfaceContainerLowest
            ) {
                Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                    rows.forEachIndexed { rIdx, tr ->
                        val cells = tr.children.filter { it.tag == "td" || it.tag == "th" }
                        val isHeaderRow = rIdx == 0 && cells.any { it.tag == "th" }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (isHeaderRow) MaterialTheme.colorScheme.surfaceContainerHigh
                                    else Color.Transparent
                                )
                        ) {
                            cells.forEach { cell ->
                                val cs = resolveDictNodeStyle(cell, stylesheet, vars, isDark, st, rootFontSizeSp)
                                Box(
                                    modifier = Modifier
                                        .widthIn(min = 52.dp, max = 260.dp)
                                        .border(0.5.dp, borderCol.copy(alpha = 0.55f))
                                        .padding(horizontal = 7.dp, vertical = 4.dp)
                                ) {
                                    RenderDomChildren(
                                        children = cell.children,
                                        parentStyle = if (cell.tag == "th") cs.copy(fontWeight = FontWeight.Bold) else cs,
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
        }
        else -> {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .applyDictBoxDecor(st)
            ) {
                if (!st.beforeContent.isNullOrEmpty()) {
                    Text(
                        text = st.beforeContent,
                        fontSize = st.fontSizeSp.sp,
                        color = (st.beforeColor ?: st.color ?: MaterialTheme.colorScheme.onSurface)
                            .copy(alpha = st.beforeOpacity)
                    )
                }
                RenderDomChildren(
                    children = node.children,
                    parentStyle = st,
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

/**
 * High-fidelity pure-Compose Yomitan/Fushi structured-content renderer.
 */
@Composable
fun YomitanGlossaryNodeView(
    glossaryNode: JsonElement,
    stylesheet: ParsedDictStylesheet,
    vars: Map<String, String>,
    isDark: Boolean,
    rootFontSizeSp: Float,
    primaryColor: Color,
    dangerColor: Color,
    onLookupTerm: (String) -> Unit,
    onOpenExternalUrl: (String) -> Unit
) {
    val nodes = remember(glossaryNode) { parseYomitanDom(glossaryNode) }
    val rootStyle = DictComputedStyle(
        display = "block",
        color = MaterialTheme.colorScheme.onSurface,
        fontSizeSp = rootFontSizeSp,
        lineHeightEm = 1.62f
    )
    Column(modifier = Modifier.fillMaxWidth()) {
        RenderDomChildren(
            children = nodes,
            parentStyle = rootStyle,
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
