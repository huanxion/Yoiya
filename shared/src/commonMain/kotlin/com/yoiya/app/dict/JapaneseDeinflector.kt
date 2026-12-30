package com.yoiya.app.dict

import com.google.gson.JsonObject
import com.google.gson.JsonParser

data class DeinflectionCandidate(
    val text: String,
    val conditions: Long,
    val trace: List<String>
)

/**
 * Pure-Kotlin port of Fushi's `deinflector.cpp`, `pos_required.hpp`, and `lookup.cpp::filter_by_pos`,
 * driven by Fushi/Yomitan's full `ja_transforms.json` (22 conditions, 57 groups, 929 rules).
 */
object JapaneseDeinflector {
    const val REQUIRES_POS_BIT: Long = 1L shl 63

    private val WHITESPACE_REGEX = Regex("[\\s\\t\\n\\r\\f\\u000B]+")

    private val INFLECTION_TAGS = setOf(
        "past", "participle", "plural", "present", "singular",
        "gerund", "indicative", "subjunctive", "preterite", "comparative",
        "superlative", "third-person", "second-person", "first-person", "first/second/third-person"
    )

    private class CompiledRule(
        val groupName: String,
        val fromSuffix: String,
        val toSuffix: String,
        val conditionsIn: Long,
        val conditionsOut: Long
    )

    private class LoadedData(
        val conditionBits: Map<String, Long>,
        val rulesBySuffix: Map<String, List<CompiledRule>>,
        val maxSuffixLen: Int,
        val totalRules: Int,
        val labelsZh: Map<String, String>
    )

    private val data: LoadedData by lazy { loadTransforms() }

    private fun openResource(name: String) =
        JapaneseDeinflector::class.java.classLoader?.getResourceAsStream("dict/$name")
            ?: JapaneseDeinflector::class.java.getResourceAsStream("/dict/$name")

    private fun loadTransforms(): LoadedData {
        val labelsZh = mutableMapOf<String, String>()
        try {
            openResource("ja_transform_labels_zh.json")?.bufferedReader(Charsets.UTF_8)?.use { r ->
                val obj = JsonParser.parseString(r.readText()).asJsonObject
                for ((k, v) in obj.entrySet()) {
                    if (v.isJsonPrimitive) labelsZh[k] = v.asString
                }
            }
        } catch (_: Throwable) {
            // Fallback to raw group names
        }

        val jsonText = openResource("ja_transforms.json")?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: return LoadedData(emptyMap(), emptyMap(), 0, 0, labelsZh)

        val root = JsonParser.parseString(jsonText).asJsonObject
        val condObj = root.getAsJsonObject("conditions") ?: JsonObject()
        val rawBits = linkedMapOf<String, Long>()
        val subCondsMap = linkedMapOf<String, List<String>>()
        var bitIdx = 0
        for ((name, el) in condObj.entrySet()) {
            if (bitIdx >= 62) break // Reserve bit 63 for REQUIRES_POS_BIT
            rawBits[name] = 1L shl bitIdx
            bitIdx++
            if (el.isJsonObject) {
                val subs = el.asJsonObject.getAsJsonArray("subConditions")
                    ?.mapNotNull { if (it.isJsonPrimitive) it.asString else null }
                    .orEmpty()
                if (subs.isNotEmpty()) subCondsMap[name] = subs
            }
        }

        val expandedBits = mutableMapOf<String, Long>()
        fun expand(name: String, visiting: MutableSet<String>): Long {
            expandedBits[name]?.let { return it }
            if (!visiting.add(name)) return rawBits[name] ?: 0L
            var mask = rawBits[name] ?: 0L
            for (sub in subCondsMap[name].orEmpty()) {
                mask = mask or expand(sub, visiting)
            }
            visiting.remove(name)
            expandedBits[name] = mask
            return mask
        }
        for (name in rawBits.keys) {
            expand(name, mutableSetOf())
        }

        fun resolveMask(arr: com.google.gson.JsonArray?): Long {
            if (arr == null) return 0L
            var mask = 0L
            for (el in arr) {
                if (el.isJsonPrimitive) {
                    mask = mask or (expandedBits[el.asString] ?: 0L)
                }
            }
            return mask
        }

        val rulesBySuffix = HashMap<String, MutableList<CompiledRule>>()
        var maxLen = 0
        var total = 0
        val transformsObj = root.getAsJsonObject("transforms") ?: JsonObject()
        for ((groupKey, el) in transformsObj.entrySet()) {
            if (!el.isJsonObject) continue
            val tObj = el.asJsonObject
            val groupName = tObj.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.ifBlank { groupKey } ?: groupKey
            val rulesArr = tObj.getAsJsonArray("rules") ?: continue
            for (rEl in rulesArr) {
                if (!rEl.isJsonObject) continue
                val ro = rEl.asJsonObject
                val type = ro.get("type")?.asString ?: "suffix"
                if (type != "suffix") continue
                val fromSuffix = ro.get("fromSuffix")?.asString ?: continue
                val toSuffix = ro.get("toSuffix")?.asString ?: ""
                if (fromSuffix.isEmpty()) continue
                val condIn = resolveMask(ro.getAsJsonArray("conditionsIn"))
                var condOut = resolveMask(ro.getAsJsonArray("conditionsOut"))
                val reqPos = ro.get("requiresPartOfSpeech")?.takeIf { it.isJsonPrimitive }?.asBoolean == true
                if (reqPos) condOut = condOut or REQUIRES_POS_BIT
                rulesBySuffix.getOrPut(fromSuffix) { mutableListOf() }.add(
                    CompiledRule(groupName, fromSuffix, toSuffix, condIn, condOut)
                )
                if (fromSuffix.length > maxLen) maxLen = fromSuffix.length
                total++
            }
        }

        return LoadedData(expandedBits, rulesBySuffix, maxLen, total, labelsZh)
    }

    fun loadedRuleCount(): Int = data.totalRules
    fun loadedConditionCount(): Int = data.conditionBits.size

    private fun admits(currentConditions: Long, ruleIn: Long): Boolean {
        val pos = currentConditions and REQUIRES_POS_BIT.inv()
        return pos == 0L || (pos and ruleIn) != 0L
    }

    private fun chain(currentConditions: Long, ruleOut: Long): Long {
        return ruleOut or (currentConditions and REQUIRES_POS_BIT)
    }

    fun deinflect(source: String): List<DeinflectionCandidate> {
        if (source.isEmpty()) return emptyList()
        val d = data
        val results = ArrayList<DeinflectionCandidate>(24)
        val initial = DeinflectionCandidate(source, 0L, emptyList())
        results.add(initial)

        val seenIndex = HashMap<Pair<String, Long>, Int>(32)
        seenIndex[source to 0L] = 0

        var i = 0
        val maxDepth = 8
        val maxResults = 160
        while (i < results.size && results.size < maxResults) {
            val cur = results[i++]
            if (cur.trace.size >= maxDepth) continue
            val term = cur.text
            val maxSuffix = minOf(d.maxSuffixLen, term.length)
            for (len in 1..maxSuffix) {
                val suffix = term.substring(term.length - len)
                val matchingRules = d.rulesBySuffix[suffix] ?: continue
                for (rule in matchingRules) {
                    if (!admits(cur.conditions, rule.conditionsIn)) continue
                    val nextTerm = term.substring(0, term.length - len) + rule.toSuffix
                    if (nextTerm.isEmpty() || nextTerm == term) continue
                    val nextCond = chain(cur.conditions, rule.conditionsOut)
                    val nextTrace = ArrayList<String>(cur.trace.size + 1)
                    nextTrace.addAll(cur.trace)
                    nextTrace.add(rule.groupName)

                    val key = nextTerm to nextCond
                    val existingIdx = seenIndex[key]
                    if (existingIdx != null) {
                        if (nextTrace.size < results[existingIdx].trace.size) {
                            results[existingIdx] = DeinflectionCandidate(nextTerm, nextCond, nextTrace)
                        }
                        continue
                    }
                    if (results.size >= maxResults) break
                    seenIndex[key] = results.size
                    results.add(DeinflectionCandidate(nextTerm, nextCond, nextTrace))
                }
                if (results.size >= maxResults) break
            }
        }
        return results
    }

    fun rulesToConditions(rules: String): Long {
        if (rules.isBlank()) return 0L
        val bits = data.conditionBits
        var mask = 0L
        for (token in rules.trim().split(WHITESPACE_REGEX)) {
            if (token == "*") return -1L
            mask = mask or (bits[token] ?: 0L)
        }
        return mask
    }

    fun explicitRules(rules: String): String {
        if (rules.isBlank()) return ""
        return rules.trim().split(WHITESPACE_REGEX)
            .filter { it.isNotEmpty() && it != "*" }
            .joinToString(" ")
    }

    fun rowMatchesPos(rowRules: String, deinflectionConditions: Long, isWildcardDict: Boolean): Boolean {
        if (deinflectionConditions == 0L) return true
        val effectiveRules = if (rowRules.isBlank() && isWildcardDict) "*" else rowRules
        val requiresPos = (deinflectionConditions and REQUIRES_POS_BIT) != 0L
        val posCond = deinflectionConditions and REQUIRES_POS_BIT.inv()
        return if (requiresPos) {
            val own = explicitRules(effectiveRules)
            if (own.isEmpty()) false
            else posCond == 0L || (rulesToConditions(own) and posCond) != 0L
        } else {
            (rulesToConditions(effectiveRules) and posCond) != 0L
        }
    }

    fun rowsSharePos(rulesA: String, rulesB: String): Boolean {
        val ca = rulesToConditions(rulesA)
        val cb = rulesToConditions(rulesB)
        if (ca == -1L || cb == -1L || (ca and cb) != 0L) return true
        val tokensA = rulesA.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        val tokensB = rulesB.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }.toSet()
        return tokensA.any { it in tokensB }
    }

    fun isInflectionLabel(label: String): Boolean {
        if (label.startsWith("redirected from")) return false
        return label.trim().split(WHITESPACE_REGEX).any { it in INFLECTION_TAGS }
    }

    fun formatTraceLabels(trace: List<String>): List<String> {
        if (trace.isEmpty()) return emptyList()
        val map = data.labelsZh
        return trace.map { map[it] ?: it }
    }
}
