package com.yoiya.app.dict

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.net.URLDecoder

data class GlossaryRedirect(
    val formOf: String,
    val rules: List<String>
)

/**
 * Pure-Kotlin port of Fushi's `native/fushidicts/fushidicts_src/util/redirect_glossary.cpp`.
 * Detects pure redirect-only Yomitan `[formOf, [rules...]]` and Jitendex `redirect-glossary`
 * structured-content cards so lookup can follow 1 hop and drop empty redirect cards.
 */
object RedirectGlossaryResolver {
    private const val JITENDEX_REDIRECT_MARKER = "redirect-glossary"
    private const val MAX_INLINE_BYTES = 4096
    private const val MAX_FUSHI_COMPRESSED_BYTES = 2048
    private val BLOB_LEN_REGEX = Regex("\"len\"\\s*:\\s*(\\d+)")

    fun mayBeSmallRedirectBlob(glossaryJson: String): Boolean {
        if (glossaryJson.isEmpty()) return false
        if (glossaryJson.contains("\"__fushiBlob\"")) {
            val m = BLOB_LEN_REGEX.find(glossaryJson) ?: return false
            val len = m.groupValues[1].toIntOrNull() ?: return false
            return len in 1..MAX_FUSHI_COMPRESSED_BYTES
        }
        if (glossaryJson.length > MAX_INLINE_BYTES) return false
        val trimmed = glossaryJson.trimStart()
        if (!trimmed.startsWith("[")) return false
        return trimmed.startsWith("[[") ||
            trimmed.contains(JITENDEX_REDIRECT_MARKER)
    }

    fun parseRedirects(glossary: JsonArray): List<GlossaryRedirect>? {
        if (glossary.size() == 0) return null
        val redirects = mutableListOf<GlossaryRedirect>()
        val linkTargets = mutableListOf<String>()
        for (item in glossary) {
            val formOf = parseFormOfItem(item)
            if (formOf != null) {
                redirects.add(formOf)
            } else if (!collectRedirectCard(item, linkTargets)) {
                return null
            }
        }
        for (target in linkTargets) {
            if (redirects.none { it.formOf == target }) {
                redirects.add(GlossaryRedirect(target, emptyList()))
            }
        }
        return if (redirects.isNotEmpty()) redirects else null
    }

    private fun parseFormOfItem(item: JsonElement): GlossaryRedirect? {
        if (!item.isJsonArray) return null
        val arr = item.asJsonArray
        if (arr.size() != 2) return null
        val targetEl = arr.get(0)
        val rulesEl = arr.get(1)
        if (!targetEl.isJsonPrimitive || !targetEl.asJsonPrimitive.isString) return null
        if (!rulesEl.isJsonArray) return null
        val target = targetEl.asString
        if (target.isEmpty()) return null
        val rules = mutableListOf<String>()
        for (r in rulesEl.asJsonArray) {
            if (!r.isJsonPrimitive || !r.asJsonPrimitive.isString) return null
            rules.add(r.asString)
        }
        return GlossaryRedirect(target, rules)
    }

    private fun collectRedirectCard(item: JsonElement, targets: MutableList<String>): Boolean {
        if (!item.isJsonObject) return false
        val obj = item.asJsonObject
        if (obj.get("type")?.takeIf { it.isJsonPrimitive }?.asString != "structured-content") return false
        val content = obj.get("content") ?: return false
        if (content.isJsonArray) {
            val arr = content.asJsonArray
            if (arr.size() == 0) return false
            for (node in arr) {
                if (!isRedirectCardNode(node)) return false
            }
        } else if (!isRedirectCardNode(content)) {
            return false
        }
        collectLinkTargets(content, targets)
        return true
    }

    private fun isRedirectCardNode(node: JsonElement): Boolean {
        if (!node.isJsonObject) return false
        val data = node.asJsonObject.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: return false
        return data.get("content")?.takeIf { it.isJsonPrimitive }?.asString == JITENDEX_REDIRECT_MARKER
    }

    private fun collectLinkTargets(node: JsonElement, targets: MutableList<String>) {
        when {
            node.isJsonArray -> for (child in node.asJsonArray) collectLinkTargets(child, targets)
            node.isJsonObject -> {
                val obj = node.asJsonObject
                if (obj.get("tag")?.takeIf { it.isJsonPrimitive }?.asString == "a") {
                    val href = obj.get("href")?.takeIf { it.isJsonPrimitive }?.asString
                    if (!href.isNullOrEmpty()) {
                        val target = parseQueryLinkTarget(href)
                        if (target.isNotEmpty()) targets.add(target)
                    }
                }
                obj.get("content")?.let { collectLinkTargets(it, targets) }
            }
        }
    }

    fun parseQueryLinkTarget(href: String): String {
        if (!href.startsWith("?")) return ""
        for (pair in href.substring(1).split('&')) {
            if (pair.startsWith("query=")) {
                return try {
                    URLDecoder.decode(pair.substring(6), "UTF-8")
                } catch (_: Throwable) {
                    pair.substring(6)
                }
            }
        }
        return ""
    }
}
