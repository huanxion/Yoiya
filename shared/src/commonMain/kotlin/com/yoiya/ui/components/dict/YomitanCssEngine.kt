package com.yoiya.ui.components.dict

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin high-fidelity Yomitan/Fushi CSS subset parser & cascade resolver.
 * Supports CSS nesting (`&`), custom variables (`var(--a, var(--b, fallback))`),
 * CJK data attributes (`[data-sc外字]`), logical properties (`padding-inline`),
 * pseudo-classes (`:first-child`, `:nth-child(n)`, `:not(...)`, `:lang(...)`),
 * combinators (` `, `>`, `+`), and `::before`/`::after` content.
 */

fun Color.toCssHex6(): String {
    val r = (red * 255f).roundToInt().coerceIn(0, 255)
    val g = (green * 255f).roundToInt().coerceIn(0, 255)
    val b = (blue * 255f).roundToInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

fun buildYomitanThemeVars(cs: ColorScheme, isDark: Boolean): Map<String, String> {
    val onSurf = cs.onSurface.toCssHex6()
    val onSurfVar = cs.onSurfaceVariant.toCssHex6()
    val primary = cs.primary.toCssHex6()
    val primaryC = cs.primaryContainer.toCssHex6()
    val secC = cs.secondaryContainer.toCssHex6()
    val tertC = cs.tertiaryContainer.toCssHex6()
    val surfLow = cs.surfaceContainerLow.toCssHex6()
    val surfLowest = cs.surfaceContainerLowest.toCssHex6()
    val surfHigh = cs.surfaceContainerHigh.toCssHex6()
    val outline = cs.outline.toCssHex6()
    val outlineVar = cs.outlineVariant.toCssHex6()
    return mapOf(
        "--md-sys-color-primary" to primary,
        "--md-sys-color-on-primary" to cs.onPrimary.toCssHex6(),
        "--md-sys-color-primary-container" to primaryC,
        "--md-sys-color-on-primary-container" to cs.onPrimaryContainer.toCssHex6(),
        "--md-sys-color-secondary" to cs.secondary.toCssHex6(),
        "--md-sys-color-secondary-container" to secC,
        "--md-sys-color-on-secondary-container" to cs.onSecondaryContainer.toCssHex6(),
        "--md-sys-color-tertiary-container" to tertC,
        "--md-sys-color-on-tertiary-container" to cs.onTertiaryContainer.toCssHex6(),
        "--md-sys-color-error" to cs.error.toCssHex6(),
        "--md-sys-color-background" to cs.background.toCssHex6(),
        "--md-sys-color-surface" to cs.surface.toCssHex6(),
        "--md-sys-color-on-surface" to onSurf,
        "--md-sys-color-on-surface-variant" to onSurfVar,
        "--md-sys-color-surface-container-lowest" to surfLowest,
        "--md-sys-color-surface-container-low" to surfLow,
        "--md-sys-color-surface-container" to cs.surfaceContainer.toCssHex6(),
        "--md-sys-color-surface-container-high" to surfHigh,
        "--md-sys-color-surface-container-highest" to cs.surfaceContainerHighest.toCssHex6(),
        "--md-sys-color-outline" to outline,
        "--md-sys-color-outline-variant" to outlineVar,
        // Yomitan / Fushi standard theme variables
        "--text-color" to onSurf,
        "--text-color-light1" to lerpColor(cs.onSurface, cs.surfaceContainerLow, 0.16f).toCssHex6(),
        "--text-color-light2" to onSurfVar,
        "--text-color-light4" to lerpColor(cs.onSurfaceVariant, cs.surfaceContainerLow, 0.30f).toCssHex6(),
        "--fg-subtle" to onSurfVar,
        "--fg-link" to primary,
        "--background-color" to surfLow,
        "--background-color-light" to surfLowest,
        "--bg-color" to surfLow,
        "--canvas-elevated" to surfHigh,
        "--accent-color" to primary,
        "--link-color" to primary,
        "--shadow-focus" to primary,
        "--light-border-color" to lerpColor(cs.outlineVariant, cs.surfaceContainerLow, 0.45f).toCssHex6(),
        "--medium-border-color" to outlineVar,
        "--border" to lerpColor(cs.outlineVariant, cs.surfaceContainerLow, 0.35f).toCssHex6(),
        "--gaiji-border" to outline,
        "--danger-color" to if (isDark) "#FF6B6B" else "#C62828",
        "--danger-color-lighter" to if (isDark) "#FF8787" else "#EF5350",
        "--flag-1" to if (isDark) "#FF7B7B" else "#D32F2F",
        "--state-review" to if (isDark) "#66BB6A" else "#2E7D32",
        "--tag-frequency-background-color" to if (isDark) "#4CAF50" else "#2E7D32",
        "--tag-part-of-speech-background-color" to secC,
        "--tag-dictionary-background-color" to primaryC,
        "--tag-archaism-background-color" to tertC,
        "--tag-default-background-color" to surfHigh,
        "--tag-text-color" to onSurf,
        "--headword-reading-text-color" to primary,
        "--notification-background-color-lighter" to surfHigh,
        "--button-default-icon-color-light" to onSurfVar,
        "--disabled-color-lighter" to lerpColor(cs.outline, cs.surfaceContainerLow, 0.65f).toCssHex6()
    )
}

fun toYomitanDataAttr(key: String): String {
    if (key.isEmpty()) return "data-sc"
    val camel = "sc" + key[0].uppercaseChar() + key.substring(1)
    return "data-" + camel.replace(Regex("[A-Z]")) { "-" + it.value.lowercase() }
}

// ==================== CSS Selector AST ====================

enum class CssCombinator { DESCENDANT, CHILD, NEXT_SIBLING }

data class CssAttrMatcher(
    val name: String,
    val op: String, // "", "=", "^=", "$=", "*=", "~="
    val value: String
)

data class CssSimpleSelector(
    val tag: String? = null, // null or "*" means wildcard
    val classes: List<String> = emptyList(),
    val id: String? = null,
    val attrs: List<CssAttrMatcher> = emptyList(),
    val pseudos: List<String> = emptyList(), // lowercase normalized pseudo-classes
    val notSelectors: List<CssSimpleSelector> = emptyList(),
    val themeRequirement: String? = null // "dark" / "light" / null
)

data class CssSelectorPart(
    val simple: CssSimpleSelector,
    val combinatorToNext: CssCombinator? = null
)

data class CssRule(
    val parts: List<CssSelectorPart>,
    val pseudoElement: String?, // "before", "after", null
    val declarations: Map<String, String>,
    val specId: Int,
    val specClassAttr: Int,
    val specTag: Int,
    val order: Int
)

class ParsedDictStylesheet(
    val lightVars: Map<String, String>,
    val darkVars: Map<String, String>,
    val rules: List<CssRule>
) {
    fun resolveVars(baseThemeVars: Map<String, String>, isDark: Boolean): Map<String, String> {
        val merged = HashMap<String, String>(baseThemeVars.size + lightVars.size + darkVars.size)
        merged.putAll(baseThemeVars)
        if (isDark) {
            merged.putAll(lightVars)
            merged.putAll(darkVars)
        } else {
            merged.putAll(darkVars)
            merged.putAll(lightVars)
        }
        return merged
    }

    companion object {
        val EMPTY = ParsedDictStylesheet(emptyMap(), emptyMap(), emptyList())
    }
}

object DictStylesheetCache {
    private val cache = ConcurrentHashMap<String, Pair<Int, ParsedDictStylesheet>>()

    fun get(dictId: String, rawCss: String?): ParsedDictStylesheet {
        if (rawCss.isNullOrBlank()) return ParsedDictStylesheet.EMPTY
        val hash = rawCss.hashCode()
        val existing = cache[dictId]
        if (existing != null && existing.first == hash) return existing.second
        val parsed = runCatching { parseDictStylesheet(rawCss) }.getOrDefault(ParsedDictStylesheet.EMPTY)
        if (cache.size > 48) cache.clear()
        cache[dictId] = hash to parsed
        return parsed
    }

    fun clear() {
        cache.clear()
    }
}

private fun stripCssComments(raw: String): String {
    val sb = StringBuilder(raw.length)
    var i = 0
    val n = raw.length
    var inStr: Char = '\u0000'
    while (i < n) {
        val ch = raw[i]
        if (inStr != '\u0000') {
            sb.append(ch)
            if (ch == '\\' && i + 1 < n) {
                sb.append(raw[i + 1])
                i += 2
                continue
            }
            if (ch == inStr) inStr = '\u0000'
            i++
            continue
        }
        if (ch == '"' || ch == '\'') {
            inStr = ch
            sb.append(ch)
            i++
            continue
        }
        if (ch == '/' && i + 1 < n && raw[i + 1] == '*') {
            val end = raw.indexOf("*/", i + 2)
            i = if (end < 0) n else end + 2
            continue
        }
        sb.append(ch)
        i++
    }
    return sb.toString()
}

private fun splitTopLevel(input: String, delimiter: Char): List<String> {
    val out = mutableListOf<String>()
    var depthParen = 0
    var depthBracket = 0
    var inStr: Char = '\u0000'
    var start = 0
    var i = 0
    while (i < input.length) {
        val ch = input[i]
        if (inStr != '\u0000') {
            if (ch == '\\' && i + 1 < input.length) {
                i += 2
                continue
            }
            if (ch == inStr) inStr = '\u0000'
        } else {
            when (ch) {
                '"', '\'' -> inStr = ch
                '(' -> depthParen++
                ')' -> if (depthParen > 0) depthParen--
                '[' -> depthBracket++
                ']' -> if (depthBracket > 0) depthBracket--
                delimiter -> if (depthParen == 0 && depthBracket == 0) {
                    val part = input.substring(start, i).trim()
                    if (part.isNotEmpty()) out.add(part)
                    start = i + 1
                }
            }
        }
        i++
    }
    val tail = input.substring(start).trim()
    if (tail.isNotEmpty()) out.add(tail)
    return out
}

private fun findMatchingBrace(css: String, openIdx: Int): Int {
    var depth = 0
    var inStr: Char = '\u0000'
    var i = openIdx
    while (i < css.length) {
        val ch = css[i]
        if (inStr != '\u0000') {
            if (ch == '\\' && i + 1 < css.length) {
                i += 2
                continue
            }
            if (ch == inStr) inStr = '\u0000'
        } else {
            when (ch) {
                '"', '\'' -> inStr = ch
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        i++
    }
    return css.length
}

private fun parseDeclarations(blockBody: String): LinkedHashMap<String, String> {
    val map = LinkedHashMap<String, String>()
    for (item in splitTopLevel(blockBody, ';')) {
        val colon = item.indexOf(':')
        if (colon <= 0) continue
        val prop = item.substring(0, colon).trim().lowercase()
        var value = item.substring(colon + 1).trim()
        // Strip !important flag
        if (value.endsWith("!important", ignoreCase = true)) {
            value = value.dropLast("!important".length).trim()
        }
        if (prop.isNotEmpty() && value.isNotEmpty()) {
            map[prop] = value
        }
    }
    return map
}

private fun parseDictStylesheet(rawCss: String): ParsedDictStylesheet {
    val clean = stripCssComments(rawCss.removePrefix("\uFEFF"))
        .replace(Regex("@charset\\s+[^;]+;", RegexOption.IGNORE_CASE), "")
        .replace(Regex("@import\\s+[^;]+;", RegexOption.IGNORE_CASE), "")

    val lightVars = LinkedHashMap<String, String>()
    val darkVars = LinkedHashMap<String, String>()
    val rules = mutableListOf<CssRule>()
    var orderSeq = 0

    fun processBlock(content: String, parentSelectors: List<String>?, depth: Int) {
        if (depth > 6) return
        var i = 0
        val n = content.length
        while (i < n) {
            while (i < n && content[i].isWhitespace()) i++
            if (i >= n) break
            // Find next '{' or ';' at top level
            var j = i
            var inStr: Char = '\u0000'
            while (j < n) {
                val ch = content[j]
                if (inStr != '\u0000') {
                    if (ch == '\\' && j + 1 < n) { j += 2; continue }
                    if (ch == inStr) inStr = '\u0000'
                } else {
                    if (ch == '"' || ch == '\'') inStr = ch
                    else if (ch == '{' || ch == ';') break
                }
                j++
            }
            if (j >= n) break
            if (content[j] == ';') {
                // Skip stray statement / declaration handled by caller
                i = j + 1
                continue
            }
            val rawHeader = content.substring(i, j).trim()
            val closeIdx = findMatchingBrace(content, j)
            val body = content.substring(j + 1, closeIdx.coerceAtMost(n))
            i = (closeIdx + 1).coerceAtMost(n)

            if (rawHeader.isEmpty()) continue
            if (rawHeader.startsWith("@")) {
                val lowerH = rawHeader.lowercase()
                if (lowerH.startsWith("@supports") || lowerH.startsWith("@layer")) {
                    processBlock(body, parentSelectors, depth + 1)
                } else if (lowerH.startsWith("@media") && lowerH.contains("prefers-color-scheme: dark")) {
                    // Wrap inside dark selector
                    processBlock(body, listOf("[data-theme=\"dark\"]"), depth + 1)
                }
                continue
            }

            val ownSelectors = splitTopLevel(rawHeader, ',')
            val expandedSelectors = if (parentSelectors.isNullOrEmpty()) {
                ownSelectors
            } else {
                buildList {
                    for (p in parentSelectors) {
                        for (s in ownSelectors) {
                            val combined = if (s.contains("&")) s.replace("&", p) else "$p $s"
                            add(combined.trim())
                        }
                    }
                }
            }

            // Separate direct declarations from nested rule blocks
            val directBuf = StringBuilder()
            var k = 0
            val bn = body.length
            var hasNested = false
            val nestedBuf = StringBuilder()
            while (k < bn) {
                while (k < bn && body[k].isWhitespace()) k++
                if (k >= bn) break
                var m = k
                var ns: Char = '\u0000'
                while (m < bn) {
                    val c = body[m]
                    if (ns != '\u0000') {
                        if (c == '\\' && m + 1 < bn) { m += 2; continue }
                        if (c == ns) ns = '\u0000'
                    } else {
                        if (c == '"' || c == '\'') ns = c
                        else if (c == ';' || c == '{') break
                    }
                    m++
                }
                if (m >= bn) {
                    val rem = body.substring(k).trim()
                    if (rem.contains(':')) directBuf.append(rem).append(';')
                    break
                }
                if (body[m] == ';') {
                    directBuf.append(body.substring(k, m)).append(';')
                    k = m + 1
                } else {
                    val endNest = findMatchingBrace(body, m)
                    nestedBuf.append(body.substring(k, (endNest + 1).coerceAtMost(bn))).append('\n')
                    hasNested = true
                    k = (endNest + 1).coerceAtMost(bn)
                }
            }

            val decls = parseDeclarations(directBuf.toString())
            if (decls.isNotEmpty()) {
                for (selRaw in expandedSelectors) {
                    val lowerSel = selRaw.lowercase().trim()
                    // Capture CSS custom property declarations from :root / body / theme selectors
                    val varEntries = decls.filterKeys { it.startsWith("--") }
                    if (varEntries.isNotEmpty() && (
                            lowerSel == ":root" || lowerSel == "body" || lowerSel == "html" ||
                                lowerSel.contains("data-theme")
                            )
                    ) {
                        if (lowerSel.contains("dark")) darkVars.putAll(varEntries)
                        else lightVars.putAll(varEntries)
                    }
                    if (lowerSel.contains(":hover") || lowerSel.contains(":focus") || lowerSel.contains(":active") || lowerSel.contains(":visited")) {
                        continue
                    }
                    val parsedRule = parseSelectorToRule(selRaw, decls, orderSeq++)
                    if (parsedRule != null) rules.add(parsedRule)
                }
            }
            if (hasNested) {
                processBlock(nestedBuf.toString(), expandedSelectors, depth + 1)
            }
        }
    }

    processBlock(clean, null, 0)
    return ParsedDictStylesheet(lightVars, darkVars, rules)
}

private fun parseSelectorToRule(
    rawSelector: String,
    decls: Map<String, String>,
    order: Int
): CssRule? {
    var sel = rawSelector.trim()
    if (sel.isEmpty()) return null

    // Detect pseudo-element ::before / ::after
    var pseudoElement: String? = null
    when {
        sel.endsWith("::before", ignoreCase = true) -> {
            pseudoElement = "before"
            sel = sel.dropLast("::before".length).trim()
        }
        sel.endsWith("::after", ignoreCase = true) -> {
            pseudoElement = "after"
            sel = sel.dropLast("::after".length).trim()
        }
        sel.contains("::marker", ignoreCase = true) || sel.contains("::details-content", ignoreCase = true) -> {
            return null
        }
    }

    // Handle leading theme qualifiers: `[data-theme="dark"] ...`, `body[data-theme="dark"] ...`
    var themeReq: String? = null
    val themePrefix = Regex("^(?:html|body|:root)?\\[data-theme=[\"']?(dark|light)[\"']?\\]\\s*", RegexOption.IGNORE_CASE)
    val tm = themePrefix.find(sel)
    if (tm != null) {
        themeReq = tm.groupValues[1].lowercase()
        sel = sel.substring(tm.range.last + 1).trim()
        if (sel.isEmpty()) return null
    }

    // Skip pure :root/html/body rules that only define variables
    val nonVarDecls = decls.filterKeys { !it.startsWith("--") }
    if (nonVarDecls.isEmpty()) return null
    if (sel == ":root" || sel == "html" || sel == "body") return null

    // Tokenize combinators & simple selectors
    val parts = mutableListOf<CssSelectorPart>()
    val tokens = tokenizeSelectorParts(sel) ?: return null
    var specId = 0
    var specClassAttr = 0
    var specTag = 0

    for ((simpleStr, comb) in tokens) {
        val simple = parseSimpleSelector(simpleStr, themeReq) ?: return null
        if (simple.id != null) specId++
        specClassAttr += simple.classes.size + simple.attrs.size + simple.pseudos.size + simple.notSelectors.size
        if (simple.tag != null && simple.tag != "*") specTag++
        parts.add(CssSelectorPart(simple, comb))
    }
    if (parts.isEmpty()) return null
    return CssRule(parts, pseudoElement, nonVarDecls, specId, specClassAttr, specTag, order)
}

private fun tokenizeSelectorParts(sel: String): List<Pair<String, CssCombinator?>>? {
    val rawTokens = mutableListOf<String>()
    val combs = mutableListOf<CssCombinator?>()
    val buf = StringBuilder()
    var depthParen = 0
    var depthBracket = 0
    var inStr: Char = '\u0000'
    var pendingComb: CssCombinator? = null
    var i = 0
    while (i < sel.length) {
        val ch = sel[i]
        if (inStr != '\u0000') {
            buf.append(ch)
            if (ch == '\\' && i + 1 < sel.length) { buf.append(sel[i + 1]); i += 2; continue }
            if (ch == inStr) inStr = '\u0000'
            i++
            continue
        }
        when {
            ch == '"' || ch == '\'' -> { inStr = ch; buf.append(ch) }
            ch == '(' -> { depthParen++; buf.append(ch) }
            ch == ')' -> { if (depthParen > 0) depthParen--; buf.append(ch) }
            ch == '[' -> { depthBracket++; buf.append(ch) }
            ch == ']' -> { if (depthBracket > 0) depthBracket--; buf.append(ch) }
            depthParen == 0 && depthBracket == 0 && (ch == '>' || ch == '+') -> {
                if (buf.isNotEmpty()) {
                    rawTokens.add(buf.toString().trim())
                    combs.add(if (ch == '>') CssCombinator.CHILD else CssCombinator.NEXT_SIBLING)
                    buf.setLength(0)
                } else if (combs.isNotEmpty()) {
                    combs[combs.lastIndex] = if (ch == '>') CssCombinator.CHILD else CssCombinator.NEXT_SIBLING
                }
                pendingComb = null
            }
            depthParen == 0 && depthBracket == 0 && ch.isWhitespace() -> {
                if (buf.isNotEmpty()) {
                    rawTokens.add(buf.toString().trim())
                    combs.add(CssCombinator.DESCENDANT)
                    buf.setLength(0)
                }
                pendingComb = CssCombinator.DESCENDANT
            }
            else -> buf.append(ch)
        }
        i++
    }
    if (buf.isNotEmpty()) {
        rawTokens.add(buf.toString().trim())
        combs.add(null)
    } else if (combs.isNotEmpty()) {
        combs[combs.lastIndex] = null
    }
    if (rawTokens.isEmpty()) return null
    return rawTokens.indices.map { idx -> rawTokens[idx] to (if (idx == rawTokens.lastIndex) null else combs[idx] ?: pendingComb) }
}

private fun parseSimpleSelector(raw: String, themeReq: String?): CssSimpleSelector? {
    var i = 0
    val n = raw.length
    var tag: String? = null
    var id: String? = null
    val classes = mutableListOf<String>()
    val attrs = mutableListOf<CssAttrMatcher>()
    val pseudos = mutableListOf<String>()
    val notSelectors = mutableListOf<CssSimpleSelector>()

    // Optional leading tag name or *
    val tagBuf = StringBuilder()
    while (i < n && raw[i] !in charArrayOf('.', '#', '[', ':')) {
        tagBuf.append(raw[i])
        i++
    }
    val t = tagBuf.toString().trim().lowercase()
    if (t.isNotEmpty()) tag = t

    while (i < n) {
        when (raw[i]) {
            '.' -> {
                i++
                val s = i
                while (i < n && raw[i] !in charArrayOf('.', '#', '[', ':')) i++
                val cls = raw.substring(s, i).trim()
                if (cls.isNotEmpty()) classes.add(cls)
            }
            '#' -> {
                i++
                val s = i
                while (i < n && raw[i] !in charArrayOf('.', '#', '[', ':')) i++
                id = raw.substring(s, i).trim()
            }
            '[' -> {
                val close = raw.indexOf(']', i + 1)
                if (close < 0) return null
                val inner = raw.substring(i + 1, close).trim()
                val m = Regex("^([^=~^$*|\\s]+)\\s*(\\^=|\\$=|\\*=|~=|=)?\\s*(.*)$").find(inner)
                if (m != null) {
                    val attrName = m.groupValues[1].trim().lowercase()
                    val op = m.groupValues[2].trim()
                    val attrVal = m.groupValues[3].trim().trim('"', '\'')
                    attrs.add(CssAttrMatcher(attrName, op, attrVal))
                }
                i = close + 1
            }
            ':' -> {
                i++
                if (i < n && raw[i] == ':') i++ // skip extra ':'
                val s = i
                while (i < n && raw[i] !in charArrayOf('.', '#', '[', ':', '(')) i++
                val pName = raw.substring(s, i).trim().lowercase()
                if (i < n && raw[i] == '(') {
                    var d = 0
                    val argStart = i + 1
                    while (i < n) {
                        if (raw[i] == '(') d++
                        else if (raw[i] == ')') {
                            d--
                            if (d == 0) break
                        }
                        i++
                    }
                    val arg = raw.substring(argStart, i.coerceAtMost(n)).trim()
                    i = (i + 1).coerceAtMost(n)
                    when (pName) {
                        "not" -> parseSimpleSelector(arg, null)?.let { notSelectors.add(it) }
                        "has" -> return null // unsupported dynamic selector
                        "is", "where" -> {
                            // Best effort: skip complex compound `:is(:lang(ja), ...)` safely without dropping rule
                        }
                        else -> pseudos.add("$pName($arg)")
                    }
                } else if (pName.isNotEmpty()) {
                    if (pName == "link") continue
                    pseudos.add(pName)
                }
            }
            else -> i++
        }
    }

    return CssSimpleSelector(
        tag = tag,
        classes = classes,
        id = id,
        attrs = attrs,
        pseudos = pseudos,
        notSelectors = notSelectors,
        themeRequirement = themeReq
    )
}

// ==================== Matching Against YomitanDomNode ====================

fun matchesSelector(
    rule: CssRule,
    node: YomitanDomNode,
    isDark: Boolean
): Boolean {
    val parts = rule.parts
    if (parts.isEmpty()) return false
    var curNode: YomitanDomNode? = node
    var partIdx = parts.lastIndex
    if (!matchesSimple(parts[partIdx].simple, curNode ?: return false, isDark)) return false
    partIdx--
    while (partIdx >= 0) {
        val part = parts[partIdx]
        val comb = part.combinatorToNext ?: CssCombinator.DESCENDANT
        when (comb) {
            CssCombinator.NEXT_SIBLING -> {
                val prev = curNode?.prevSibling() ?: return false
                if (!matchesSimple(part.simple, prev, isDark)) return false
                curNode = prev
            }
            CssCombinator.CHILD -> {
                val parent = curNode?.parent ?: return false
                if (!matchesSimple(part.simple, parent, isDark)) return false
                curNode = parent
            }
            CssCombinator.DESCENDANT -> {
                var anc = curNode?.parent
                var matched = false
                while (anc != null) {
                    if (matchesSimple(part.simple, anc, isDark)) {
                        curNode = anc
                        matched = true
                        break
                    }
                    anc = anc.parent
                }
                if (!matched) return false
            }
        }
        partIdx--
    }
    return true
}

private fun matchesSimple(
    sel: CssSimpleSelector,
    node: YomitanDomNode,
    isDark: Boolean
): Boolean {
    if (sel.themeRequirement == "dark" && !isDark) return false
    if (sel.themeRequirement == "light" && isDark) return false
    if (sel.tag != null && sel.tag != "*" && sel.tag != node.tag) return false
    if (sel.id != null && node.attrs["id"] != sel.id) return false
    for (cls in sel.classes) {
        val nodeCls = node.attrs["class"].orEmpty()
        if (nodeCls.split(' ').none { it == cls }) return false
    }
    for (am in sel.attrs) {
        val actual = node.attrs[am.name] ?: return false
        val ok = when (am.op) {
            "" -> true
            "=" -> actual == am.value
            "^=" -> actual.startsWith(am.value)
            "$=" -> actual.endsWith(am.value)
            "*=" -> actual.contains(am.value)
            "~=" -> actual.split(' ').any { it == am.value }
            else -> false
        }
        if (!ok) return false
    }
    for (p in sel.pseudos) {
        val ok = when {
            p == "first-child" -> node.siblingIndex == 0
            p == "last-child" -> node.siblingIndex == node.siblingCount - 1
            p == "only-child" -> node.siblingCount == 1
            p == "first-of-type" -> node.isFirstOfType()
            p == "last-of-type" -> node.isLastOfType()
            p.startsWith("nth-child(") -> {
                val n = p.removePrefix("nth-child(").removeSuffix(")").trim().toIntOrNull()
                n != null && (node.siblingIndex + 1) == n
            }
            p.startsWith("nth-last-of-type(") -> {
                val n = p.removePrefix("nth-last-of-type(").removeSuffix(")").trim().toIntOrNull()
                n != null && node.reverseTypeIndex() == n
            }
            p.startsWith("lang(") -> {
                val langArg = p.removePrefix("lang(").removeSuffix(")").trim().lowercase()
                val nodeLang = node.effectiveLang().lowercase()
                nodeLang == langArg || nodeLang.startsWith("$langArg-")
            }
            else -> true
        }
        if (!ok) return false
    }
    for (notSel in sel.notSelectors) {
        if (matchesSimple(notSel, node, isDark)) return false
    }
    return true
}

// ==================== CSS Value & Color Resolvers ====================

fun expandCssVars(raw: String, vars: Map<String, String>, depth: Int = 0): String {
    if (depth > 8 || !raw.contains("var(")) return raw
    val sb = StringBuilder(raw.length)
    var i = 0
    val n = raw.length
    while (i < n) {
        if (raw.startsWith("var(", i)) {
            var d = 1
            var j = i + 4
            while (j < n && d > 0) {
                if (raw[j] == '(') d++
                else if (raw[j] == ')') d--
                j++
            }
            val inner = raw.substring(i + 4, (j - 1).coerceAtLeast(i + 4)).trim()
            val comma = findTopLevelComma(inner)
            val varName = (if (comma >= 0) inner.substring(0, comma) else inner).trim()
            val fallback = if (comma >= 0) inner.substring(comma + 1).trim() else ""
            val resolved = vars[varName]?.takeIf { it.isNotBlank() }
            if (resolved != null) {
                sb.append(expandCssVars(resolved, vars, depth + 1))
            } else if (fallback.isNotEmpty()) {
                sb.append(expandCssVars(fallback, vars, depth + 1))
            }
            i = j
        } else {
            sb.append(raw[i])
            i++
        }
    }
    return sb.toString()
}

private fun findTopLevelComma(s: String): Int {
    var d = 0
    for (i in s.indices) {
        when (s[i]) {
            '(' -> d++
            ')' -> if (d > 0) d--
            ',' -> if (d == 0) return i
        }
    }
    return -1
}

private val NAMED_COLORS = mapOf(
    "black" to Color.Black,
    "white" to Color.White,
    "red" to Color(0xFFFF0000),
    "green" to Color(0xFF008000),
    "blue" to Color(0xFF0000FF),
    "gray" to Color(0xFF808080),
    "grey" to Color(0xFF808080),
    "lightgray" to Color(0xFFD3D3D3),
    "lightgrey" to Color(0xFFD3D3D3),
    "darkgray" to Color(0xFFA9A9A9),
    "darkgrey" to Color(0xFFA9A9A9),
    "silver" to Color(0xFFC0C0C0),
    "orange" to Color(0xFFFFA500),
    "yellow" to Color(0xFFFFFF00),
    "purple" to Color(0xFF800080),
    "brown" to Color(0xFFA52A2A),
    "navy" to Color(0xFF000080),
    "teal" to Color(0xFF008080),
    "crimson" to Color(0xFFDC143C),
    "transparent" to Color.Transparent
)

fun parseCssColor(rawInput: String, vars: Map<String, String>, inheritColor: Color? = null): Color? {
    val raw = expandCssVars(rawInput, vars).trim().lowercase()
    if (raw.isEmpty() || raw == "initial" || raw == "unset") return null
    if (raw == "inherit" || raw == "currentcolor") return inheritColor
    NAMED_COLORS[raw]?.let { return it }

    if (raw.startsWith("#")) {
        val hex = raw.substring(1)
        return try {
            when (hex.length) {
                3 -> {
                    val r = hex[0].toString().repeat(2).toInt(16)
                    val g = hex[1].toString().repeat(2).toInt(16)
                    val b = hex[2].toString().repeat(2).toInt(16)
                    Color(r, g, b)
                }
                4 -> {
                    val r = hex[0].toString().repeat(2).toInt(16)
                    val g = hex[1].toString().repeat(2).toInt(16)
                    val b = hex[2].toString().repeat(2).toInt(16)
                    val a = hex[3].toString().repeat(2).toInt(16)
                    Color(r, g, b, a)
                }
                6 -> {
                    val rgb = hex.toLong(16)
                    Color((0xFF000000L or rgb).toInt())
                }
                8 -> {
                    val r = hex.substring(0, 2).toInt(16)
                    val g = hex.substring(2, 4).toInt(16)
                    val b = hex.substring(4, 6).toInt(16)
                    val a = hex.substring(6, 8).toInt(16)
                    Color(r, g, b, a)
                }
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }

    if (raw.startsWith("rgb(") || raw.startsWith("rgba(")) {
        val inner = raw.substringAfter('(').substringBeforeLast(')').replace('/', ',')
        val nums = inner.split(Regex("[,\\s]+")).filter { it.isNotEmpty() }
        if (nums.size < 3) return null
        fun comp(s: String): Int = if (s.endsWith("%")) {
            (s.dropLast(1).toFloatOrNull()?.times(2.55f) ?: 0f).roundToInt().coerceIn(0, 255)
        } else {
            (s.toFloatOrNull() ?: 0f).roundToInt().coerceIn(0, 255)
        }
        val a = if (nums.size >= 4) {
            val av = nums[3]
            if (av.endsWith("%")) (av.dropLast(1).toFloatOrNull()?.div(100f) ?: 1f).coerceIn(0f, 1f)
            else (av.toFloatOrNull() ?: 1f).coerceIn(0f, 1f)
        } else 1f
        return Color(comp(nums[0]), comp(nums[1]), comp(nums[2]), (a * 255f).roundToInt().coerceIn(0, 255))
    }

    if (raw.startsWith("hsl(") || raw.startsWith("hsla(")) {
        val inner = raw.substringAfter('(').substringBeforeLast(')').replace('/', ',')
        val nums = inner.split(Regex("[,\\s]+")).filter { it.isNotEmpty() }
        if (nums.size < 3) return null
        val h = ((nums[0].replace("deg", "").toFloatOrNull() ?: 0f) % 360f + 360f) % 360f
        val s = (nums[1].removeSuffix("%").toFloatOrNull() ?: 0f) / 100f
        val l = (nums[2].removeSuffix("%").toFloatOrNull() ?: 0f) / 100f
        val a = if (nums.size >= 4) (nums[3].removeSuffix("%").let { if (nums[3].endsWith("%")) (it.toFloatOrNull() ?: 100f) / 100f else it.toFloatOrNull() ?: 1f }).coerceIn(0f, 1f) else 1f
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60 -> Triple(c, x, 0f)
            h < 120 -> Triple(x, c, 0f)
            h < 180 -> Triple(0f, c, x)
            h < 240 -> Triple(0f, x, c)
            h < 300 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = a
        )
    }

    if (raw.startsWith("color-mix(")) {
        val inner = raw.substringAfter('(').substringBeforeLast(')')
        val parts = splitTopLevel(inner, ',')
        if (parts.size >= 3) {
            val c1Str = parts[1].trim()
            val c2Str = parts[2].trim()
            val p1Match = Regex("(\\d+(?:\\.\\d+)?)%$").find(c1Str)
            val ratio1 = if (p1Match != null) (p1Match.groupValues[1].toFloatOrNull() ?: 50f) / 100f else 0.5f
            val c1Clean = if (p1Match != null) c1Str.removeSuffix(p1Match.value).trim() else c1Str
            val c2Clean = c2Str.replace(Regex("\\s*\\d+(?:\\.\\d+)?%$"), "").trim()
            val c1 = parseCssColor(c1Clean, vars, inheritColor) ?: return null
            val c2 = parseCssColor(c2Clean, vars, inheritColor) ?: Color.Transparent
            return lerpColor(c2, c1, ratio1.coerceIn(0f, 1f))
        }
    }

    return null
}

fun parseCssLengthPx(rawInput: String, vars: Map<String, String>, parentEm: Float, rootEm: Float): Float? {
    val raw = expandCssVars(rawInput, vars).trim().lowercase()
    if (raw.isEmpty() || raw == "auto" || raw == "none" || raw == "normal") return null
    val m = Regex("^(-?\\d*\\.?\\d+)(em|rem|px|pt|%)?$").find(raw) ?: return null
    val num = m.groupValues[1].toFloatOrNull() ?: return null
    return when (m.groupValues[2]) {
        "em" -> num * parentEm
        "rem" -> num * rootEm
        "px", "" -> num
        "pt" -> num * 1.333f
        "%" -> (num / 100f) * parentEm
        else -> num
    }
}

// ==================== Computed Style ====================

data class DictComputedStyle(
    val display: String = "inline",
    val color: Color? = null,
    val backgroundColor: Color? = null,
    val fontSizeSp: Float = 14f,
    val fontWeight: FontWeight? = null,
    val fontStyle: FontStyle? = null,
    val textDecoration: TextDecoration? = null,
    val lineHeightEm: Float? = null,
    val textAlign: TextAlign? = null,
    val opacity: Float = 1f,
    val paddingTopDp: Float = 0f,
    val paddingBottomDp: Float = 0f,
    val paddingStartDp: Float = 0f,
    val paddingEndDp: Float = 0f,
    val marginTopDp: Float = 0f,
    val marginBottomDp: Float = 0f,
    val marginStartDp: Float = 0f,
    val marginEndDp: Float = 0f,
    val borderColor: Color? = null,
    val borderTopWidthDp: Float = 0f,
    val borderBottomWidthDp: Float = 0f,
    val borderStartWidthDp: Float = 0f,
    val borderEndWidthDp: Float = 0f,
    val borderTopStartRadiusDp: Float = 0f,
    val borderTopEndRadiusDp: Float = 0f,
    val borderBottomEndRadiusDp: Float = 0f,
    val borderBottomStartRadiusDp: Float = 0f,
    val listStyleType: String? = null,
    val beforeContent: String? = null,
    val afterContent: String? = null,
    val beforeColor: Color? = null,
    val beforeOpacity: Float = 1f
) {
    val hasAnyBorder: Boolean
        get() = (borderColor != null) && (
            borderTopWidthDp > 0f || borderBottomWidthDp > 0f ||
                borderStartWidthDp > 0f || borderEndWidthDp > 0f
            )
    val hasUniformBorder: Boolean
        get() = hasAnyBorder &&
            borderTopWidthDp == borderBottomWidthDp &&
            borderTopWidthDp == borderStartWidthDp &&
            borderTopWidthDp == borderEndWidthDp
    val hasAnyPadding: Boolean
        get() = paddingTopDp > 0f || paddingBottomDp > 0f || paddingStartDp > 0f || paddingEndDp > 0f
    val hasAnyMargin: Boolean
        get() = marginTopDp > 0f || marginBottomDp > 0f || marginStartDp > 0f || marginEndDp > 0f
}

private fun defaultDisplayForTag(tag: String): String = when (tag) {
    "div", "p", "ul", "ol", "details", "summary", "table", "thead", "tbody", "tfoot", "tr" -> "block"
    "li" -> "list-item"
    "br" -> "br"
    else -> "inline"
}

private fun unquoteCssContent(raw: String): String? {
    val t = raw.trim()
    if (t.isEmpty() || t == "none" || t == "normal") return null
    val q = t.first()
    if ((q == '"' || q == '\'') && t.last() == q && t.length >= 2) {
        return t.substring(1, t.length - 1).replace("\\n", "\n").replace("\\\"", "\"").replace("\\'", "'")
    }
    return t
}

private fun parseBoxValues(
    raw: String,
    vars: Map<String, String>,
    parentEm: Float,
    rootEm: Float,
    clampNegative: Boolean
): FloatArray? {
    val parts = expandCssVars(raw, vars).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return null
    val vals = parts.mapNotNull { parseCssLengthPx(it, vars, parentEm, rootEm) }
        .map { if (clampNegative) it.coerceAtLeast(0f) else it }
    if (vals.isEmpty()) return null
    return when (vals.size) {
        1 -> floatArrayOf(vals[0], vals[0], vals[0], vals[0]) // top, right, bottom, left
        2 -> floatArrayOf(vals[0], vals[1], vals[0], vals[1])
        3 -> floatArrayOf(vals[0], vals[1], vals[2], vals[1])
        else -> floatArrayOf(vals[0], vals[1], vals[2], vals[3])
    }
}

private fun parseBorderShorthand(
    raw: String,
    vars: Map<String, String>,
    parentEm: Float,
    rootEm: Float,
    inheritColor: Color?
): Pair<Float, Color?> {
    val exp = expandCssVars(raw, vars).trim()
    if (exp.isEmpty() || exp.equals("none", ignoreCase = true) || exp == "0") return 0f to null
    var width = 1f
    var color: Color? = null
    val tokens = splitTopLevel(exp, ' ').flatMap { tok ->
        if (tok.contains('(')) listOf(tok) else tok.split(Regex("\\s+"))
    }.filter { it.isNotEmpty() }
    var styleIsNone = false
    for (t in tokens) {
        val tl = t.lowercase()
        when {
            tl == "none" || tl == "hidden" -> styleIsNone = true
            tl == "solid" || tl == "dashed" || tl == "dotted" || tl == "double" -> {}
            tl == "thin" -> width = 1f
            tl == "medium" -> width = 2f
            tl == "thick" -> width = 3f
            Regex("^\\d*\\.?\\d+(px|em|rem|pt)?$").matches(tl) -> {
                width = (parseCssLengthPx(tl, vars, parentEm, rootEm) ?: 1f).coerceAtLeast(0f)
            }
            else -> parseCssColor(t, vars, inheritColor)?.let { color = it }
        }
    }
    return if (styleIsNone) 0f to null else width to color
}

fun resolveDictNodeStyle(
    node: YomitanDomNode,
    stylesheet: ParsedDictStylesheet,
    vars: Map<String, String>,
    isDark: Boolean,
    parentStyle: DictComputedStyle,
    rootFontSizeSp: Float
): DictComputedStyle {
    val matched = mutableListOf<CssRule>()
    val matchedBefore = mutableListOf<CssRule>()
    val matchedAfter = mutableListOf<CssRule>()

    for (rule in stylesheet.rules) {
        if (!matchesSelector(rule, node, isDark)) continue
        when (rule.pseudoElement) {
            "before" -> matchedBefore.add(rule)
            "after" -> matchedAfter.add(rule)
            null -> matched.add(rule)
        }
    }

    val comparator = compareBy<CssRule>({ it.specId }, { it.specClassAttr }, { it.specTag }, { it.order })
    matched.sortWith(comparator)
    matchedBefore.sortWith(comparator)
    matchedAfter.sortWith(comparator)

    val merged = LinkedHashMap<String, String>()
    for (r in matched) merged.putAll(r.declarations)
    // Inline Yomitan JSON style overrides stylesheet rules
    for ((k, v) in node.inlineStyle) {
        val kebab = k.replace(Regex("[A-Z]")) { "-" + it.value.lowercase() }
        merged[kebab] = v
    }

    val beforeDecls = LinkedHashMap<String, String>().apply {
        matchedBefore.sortedWith(comparator).forEach { putAll(it.declarations) }
    }
    val afterDecls = LinkedHashMap<String, String>().apply {
        matchedAfter.sortedWith(comparator).forEach { putAll(it.declarations) }
    }

    var display = merged["display"]?.lowercase() ?: defaultDisplayForTag(node.tag)
    if (display == "flex" || display == "grid" || display == "flow-root") display = "block"
    if (display == "inline-flex") display = "inline-block"

    val color = merged["color"]?.let { parseCssColor(it, vars, parentStyle.color) } ?: parentStyle.color
    val bgColor = (merged["background-color"] ?: merged["background"])?.let {
        if (it.contains("gradient", ignoreCase = true)) null else parseCssColor(it, vars, color)
    }

    var fontSizeSp = parentStyle.fontSizeSp
    merged["font-size"]?.let { fsRaw ->
        val exp = expandCssVars(fsRaw, vars).trim().lowercase()
        val computed = when (exp) {
            "x-small" -> rootFontSizeSp * 0.72f
            "small" -> rootFontSizeSp * 0.85f
            "medium" -> rootFontSizeSp
            "large" -> rootFontSizeSp * 1.15f
            "x-large" -> rootFontSizeSp * 1.35f
            "smaller" -> parentStyle.fontSizeSp * 0.86f
            "larger" -> parentStyle.fontSizeSp * 1.15f
            else -> parseCssLengthPx(exp, vars, parentStyle.fontSizeSp, rootFontSizeSp)
        }
        if (computed != null && computed.isFinite()) {
            // Clamp extreme dictionary font-size multipliers so Compose stays balanced & readable
            fontSizeSp = computed.coerceIn(rootFontSizeSp * 0.62f, rootFontSizeSp * 1.75f)
        }
    }

    val fontWeight = merged["font-weight"]?.lowercase()?.let {
        when (it) {
            "bold", "700", "800", "900", "bolder" -> FontWeight.Bold
            "600" -> FontWeight.SemiBold
            "500" -> FontWeight.Medium
            "normal", "400" -> FontWeight.Normal
            "300", "200", "100", "lighter" -> FontWeight.Light
            else -> parentStyle.fontWeight
        }
    } ?: parentStyle.fontWeight

    val fontStyle = merged["font-style"]?.lowercase()?.let {
        when (it) {
            "italic", "oblique" -> FontStyle.Italic
            "normal" -> FontStyle.Normal
            else -> parentStyle.fontStyle
        }
    } ?: parentStyle.fontStyle

    val decoRaw = (merged["text-decoration-line"] ?: merged["text-decoration"])?.lowercase()
    val textDeco = when {
        decoRaw == null -> parentStyle.textDecoration
        decoRaw.contains("none") -> TextDecoration.None
        decoRaw.contains("underline") && decoRaw.contains("line-through") ->
            TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
        decoRaw.contains("underline") -> TextDecoration.Underline
        decoRaw.contains("line-through") -> TextDecoration.LineThrough
        else -> parentStyle.textDecoration
    }

    val lineHeightEm = merged["line-height"]?.let { lh ->
        val exp = expandCssVars(lh, vars).trim().lowercase()
        when {
            exp == "normal" -> null
            exp.endsWith("em") -> exp.removeSuffix("em").toFloatOrNull()
            exp.endsWith("%") -> exp.removeSuffix("%").toFloatOrNull()?.div(100f)
            else -> exp.toFloatOrNull()
        }?.coerceIn(1.05f, 2.4f)
    } ?: parentStyle.lineHeightEm

    val textAlign = merged["text-align"]?.lowercase()?.let {
        when (it) {
            "center" -> TextAlign.Center
            "right", "end" -> TextAlign.End
            "left", "start" -> TextAlign.Start
            else -> parentStyle.textAlign
        }
    } ?: parentStyle.textAlign

    val opacity = merged["opacity"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f

    // Padding (clamped >= 0 since Compose rejects negative padding)
    var pTop = 0f; var pBottom = 0f; var pStart = 0f; var pEnd = 0f
    merged["padding"]?.let { raw ->
        parseBoxValues(raw, vars, fontSizeSp, rootFontSizeSp, clampNegative = true)?.let {
            pTop = it[0]; pEnd = it[1]; pBottom = it[2]; pStart = it[3]
        }
    }
    merged["padding-block"]?.let { raw ->
        parseBoxValues(raw, vars, fontSizeSp, rootFontSizeSp, true)?.let { pTop = it[0]; pBottom = it[2] }
    }
    merged["padding-inline"]?.let { raw ->
        parseBoxValues(raw, vars, fontSizeSp, rootFontSizeSp, true)?.let { pStart = it[3]; pEnd = it[1] }
    }
    (merged["padding-top"] ?: merged["padding-block-start"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> pTop = v.coerceAtLeast(0f) }
    }
    (merged["padding-bottom"] ?: merged["padding-block-end"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> pBottom = v.coerceAtLeast(0f) }
    }
    (merged["padding-left"] ?: merged["padding-inline-start"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> pStart = v.coerceAtLeast(0f) }
    }
    (merged["padding-right"] ?: merged["padding-inline-end"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> pEnd = v.coerceAtLeast(0f) }
    }

    // Margins (clamped >= 0)
    var mTop = 0f; var mBottom = 0f; var mStart = 0f; var mEnd = 0f
    merged["margin"]?.let { raw ->
        parseBoxValues(raw, vars, fontSizeSp, rootFontSizeSp, true)?.let {
            mTop = it[0]; mEnd = it[1]; mBottom = it[2]; mStart = it[3]
        }
    }
    merged["margin-block"]?.let { raw ->
        parseBoxValues(raw, vars, fontSizeSp, rootFontSizeSp, true)?.let { mTop = it[0]; mBottom = it[2] }
    }
    merged["margin-inline"]?.let { raw ->
        parseBoxValues(raw, vars, fontSizeSp, rootFontSizeSp, true)?.let { mStart = it[3]; mEnd = it[1] }
    }
    (merged["margin-top"] ?: merged["margin-block-start"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> mTop = v.coerceAtLeast(0f) }
    }
    (merged["margin-bottom"] ?: merged["margin-block-end"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> mBottom = v.coerceAtLeast(0f) }
    }
    (merged["margin-left"] ?: merged["margin-inline-start"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> mStart = v.coerceAtLeast(0f) }
    }
    (merged["margin-right"] ?: merged["margin-inline-end"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> mEnd = v.coerceAtLeast(0f) }
    }

    // Borders
    var bTop = 0f; var bBottom = 0f; var bStart = 0f; var bEnd = 0f
    var bColor: Color? = null
    merged["border"]?.let { raw ->
        val (w, c) = parseBorderShorthand(raw, vars, fontSizeSp, rootFontSizeSp, color)
        bTop = w; bBottom = w; bStart = w; bEnd = w
        if (c != null) bColor = c
    }
    (merged["border-top"] ?: merged["border-block-start"])?.let { raw ->
        val (w, c) = parseBorderShorthand(raw, vars, fontSizeSp, rootFontSizeSp, color)
        bTop = w; if (c != null) bColor = c
    }
    (merged["border-bottom"] ?: merged["border-block-end"])?.let { raw ->
        val (w, c) = parseBorderShorthand(raw, vars, fontSizeSp, rootFontSizeSp, color)
        bBottom = w; if (c != null) bColor = c
    }
    (merged["border-left"] ?: merged["border-inline-start"])?.let { raw ->
        val (w, c) = parseBorderShorthand(raw, vars, fontSizeSp, rootFontSizeSp, color)
        bStart = w; if (c != null) bColor = c
    }
    (merged["border-right"] ?: merged["border-inline-end"])?.let { raw ->
        val (w, c) = parseBorderShorthand(raw, vars, fontSizeSp, rootFontSizeSp, color)
        bEnd = w; if (c != null) bColor = c
    }
    merged["border-width"]?.let { raw ->
        parseBoxValues(raw, vars, fontSizeSp, rootFontSizeSp, true)?.let {
            bTop = it[0]; bEnd = it[1]; bBottom = it[2]; bStart = it[3]
        }
    }
    merged["border-color"]?.let { raw ->
        parseCssColor(raw, vars, color)?.let { bColor = it }
    }
    if (bColor == null && (bTop > 0f || bBottom > 0f || bStart > 0f || bEnd > 0f)) {
        bColor = parseCssColor("var(--light-border-color)", vars, color)
    }

    // Border radius
    var rTS = 0f; var rTE = 0f; var rBE = 0f; var rBS = 0f
    merged["border-radius"]?.let { raw ->
        parseBoxValues(raw, vars, fontSizeSp, rootFontSizeSp, true)?.let {
            rTS = it[0]; rTE = it[1]; rBE = it[2]; rBS = it[3]
        }
    }
    (merged["border-top-left-radius"] ?: merged["border-radius-topleft"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> rTS = v.coerceAtLeast(0f) }
    }
    (merged["border-top-right-radius"] ?: merged["border-radius-topright"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> rTE = v.coerceAtLeast(0f) }
    }
    (merged["border-bottom-right-radius"] ?: merged["border-radius-bottomright"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> rBE = v.coerceAtLeast(0f) }
    }
    (merged["border-bottom-left-radius"] ?: merged["border-radius-bottomleft"])?.let {
        parseCssLengthPx(it, vars, fontSizeSp, rootFontSizeSp)?.let { v -> rBS = v.coerceAtLeast(0f) }
    }

    val listStyle = merged["list-style-type"] ?: parentStyle.listStyleType
    val beforeContent = beforeDecls["content"]?.let(::unquoteCssContent)
    val afterContent = afterDecls["content"]?.let(::unquoteCssContent)
    val beforeColor = beforeDecls["color"]?.let { parseCssColor(it, vars, color) } ?: color
    val beforeOpacity = beforeDecls["opacity"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f

    return DictComputedStyle(
        display = display,
        color = color,
        backgroundColor = bgColor,
        fontSizeSp = fontSizeSp,
        fontWeight = fontWeight,
        fontStyle = fontStyle,
        textDecoration = textDeco,
        lineHeightEm = lineHeightEm,
        textAlign = textAlign,
        opacity = opacity,
        paddingTopDp = pTop.coerceAtMost(28f),
        paddingBottomDp = pBottom.coerceAtMost(28f),
        paddingStartDp = pStart.coerceAtMost(32f),
        paddingEndDp = pEnd.coerceAtMost(32f),
        marginTopDp = mTop.coerceAtMost(24f),
        marginBottomDp = mBottom.coerceAtMost(24f),
        marginStartDp = mStart.coerceAtMost(32f),
        marginEndDp = mEnd.coerceAtMost(32f),
        borderColor = bColor,
        borderTopWidthDp = bTop.coerceAtMost(4f),
        borderBottomWidthDp = bBottom.coerceAtMost(4f),
        borderStartWidthDp = bStart.coerceAtMost(4f),
        borderEndWidthDp = bEnd.coerceAtMost(4f),
        borderTopStartRadiusDp = rTS.coerceAtMost(20f),
        borderTopEndRadiusDp = rTE.coerceAtMost(20f),
        borderBottomEndRadiusDp = rBE.coerceAtMost(20f),
        borderBottomStartRadiusDp = rBS.coerceAtMost(20f),
        listStyleType = listStyle,
        beforeContent = beforeContent,
        afterContent = afterContent,
        beforeColor = beforeColor,
        beforeOpacity = beforeOpacity
    )
}
