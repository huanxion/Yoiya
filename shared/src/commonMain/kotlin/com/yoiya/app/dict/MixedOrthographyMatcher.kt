package com.yoiya.app.dict

import com.yoiya.app.dict.JapaneseTextProcessor.toCodePoints

/**
 * Pure-Kotlin port of Fushi's `native/fushidicts/fushidicts_src/scan/mixed_orthography.cpp`.
 * Matches mixed kanji+kana queries such as `棚にあげる` -> `棚に上げる`, `目をつける` -> `目を付ける`,
 * while forbidding half-kanji-run splits like `足がく` -> `足掻く`.
 */
object MixedOrthographyMatcher {
    private const val MAX_KANJI_RUNS = 4
    private const val MAX_READINGS_PER_RUN = 6
    private const val MAX_CANDIDATES = 24
    private const val MAX_KANA_PER_KANJI = 6

    fun isKanji(cp: Int): Boolean =
        cp in 0x4E00..0x9FFF ||
            cp in 0x3400..0x4DBF ||
            cp in 0x20000..0x2A6DF ||
            cp in 0x2A700..0x2EBEF ||
            cp in 0x30000..0x3134F ||
            cp in 0xF900..0xFAFF ||
            cp in 0x2F800..0x2FA1F ||
            cp == 0x3005 || cp == 0x3006 || cp == 0x30F6

    fun isKana(cp: Int): Boolean {
        if (isKanji(cp)) return false
        return cp in 0x3041..0x3096 ||
            cp in 0x309D..0x309F ||
            cp in 0x30A1..0x30FA ||
            cp in 0x30FC..0x30FE
    }

    fun isMixed(text: String): Boolean {
        var hasKanji = false
        var hasKana = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (isKanji(cp)) hasKanji = true
            else if (isKana(cp)) hasKana = true
            if (hasKanji && hasKana) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun toHiragana(text: String): String {
        val cps = text.toCodePoints()
        var changed = false
        for (i in cps.indices) {
            val f = JapaneseTextProcessor.foldKanaCodePoint(cps[i])
            if (f != cps[i]) {
                cps[i] = f
                changed = true
            }
        }
        return if (changed) String(cps, 0, cps.size) else text
    }

    fun extractKanjiRuns(text: String): List<String> {
        val runs = mutableListOf<String>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (isKanji(cp)) {
                val start = i
                i += Character.charCount(cp)
                while (i < text.length) {
                    val nextCp = text.codePointAt(i)
                    if (!isKanji(nextCp)) break
                    i += Character.charCount(nextCp)
                }
                runs.add(text.substring(start, i))
            } else {
                i += Character.charCount(cp)
            }
        }
        return runs
    }

    private fun foldIfAllKana(text: String): String? {
        if (text.isEmpty()) return null
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = JapaneseTextProcessor.foldKanaCodePoint(text.codePointAt(i))
            if (!isKana(cp)) return null
            sb.appendCodePoint(cp)
            i += Character.charCount(text.codePointAt(i))
        }
        return sb.toString()
    }

    fun readingCandidates(text: String, runReadings: (String) -> List<String>): List<String> {
        val segments = mutableListOf<Pair<String, Boolean>>()
        var runs = 0
        var i = 0
        while (i < text.length) {
            val start = i
            val k = isKanji(text.codePointAt(i))
            i += Character.charCount(text.codePointAt(i))
            while (i < text.length) {
                val nextCp = text.codePointAt(i)
                if (isKanji(nextCp) != k) break
                i += Character.charCount(nextCp)
            }
            segments.add(text.substring(start, i) to k)
            if (k) runs++
        }
        if (runs == 0 || runs > MAX_KANJI_RUNS) return emptyList()

        var perRun = MAX_READINGS_PER_RUN
        while (perRun > 1) {
            var total = 1L
            repeat(runs) { total *= perRun }
            if (total <= MAX_CANDIDATES) break
            perRun--
        }

        val pieces = ArrayList<List<String>>(segments.size)
        var total = 1
        for ((part, isKanjiRun) in segments) {
            if (isKanjiRun) {
                val options = ArrayList<String>(perRun)
                for (rd in runReadings(part)) {
                    val folded = foldIfAllKana(rd) ?: continue
                    if (folded !in options) {
                        options.add(folded)
                        if (options.size >= perRun) break
                    }
                }
                if (options.isEmpty()) return emptyList()
                pieces.add(options)
                total *= options.size
            } else {
                val folded = toHiragana(part)
                pieces.add(listOf(folded))
            }
        }

        val mayRepeat = runs > 1
        val out = ArrayList<String>(total)
        val sb = StringBuilder()
        for (n in 0 until total) {
            sb.setLength(0)
            var rest = n
            for (opts in pieces) {
                sb.append(opts[rest % opts.size])
                rest /= opts.size
            }
            val cand = sb.toString()
            if (cand == text) continue
            if (mayRepeat && cand in out) continue
            out.add(cand)
        }
        return out
    }

    private fun matchFrom(q: IntArray, qi: Int, e: IntArray, ei: Int, r: IntArray, ri: Int): Boolean {
        if (ei == e.size) return qi == q.size && ri == r.size
        val c = e[ei]
        if (isKanji(c)) {
            var runEnd = ei
            while (runEnd < e.size && isKanji(e[runEnd])) runEnd++
            val runLen = runEnd - ei
            var literal = qi + runLen <= q.size
            if (literal) {
                for (k in 0 until runLen) {
                    if (q[qi + k] != e[ei + k]) {
                        literal = false
                        break
                    }
                }
            }
            val maxLen = minOf(MAX_KANA_PER_KANJI * runLen, r.size - ri)
            for (len in 1..maxLen) {
                if (literal && len >= runLen && matchFrom(q, qi + runLen, e, runEnd, r, ri + len)) {
                    return true
                }
                if (qi + len <= q.size) {
                    var same = true
                    for (k in 0 until len) {
                        val qc = q[qi + k]
                        if (!isKana(qc) || JapaneseTextProcessor.foldKanaCodePoint(qc) != JapaneseTextProcessor.foldKanaCodePoint(r[ri + k])) {
                            same = false
                            break
                        }
                    }
                    if (same && matchFrom(q, qi + len, e, runEnd, r, ri + len)) {
                        return true
                    }
                }
            }
            return false
        }
        if (isKana(c)) {
            if (qi < q.size && ri < r.size) {
                val fc = JapaneseTextProcessor.foldKanaCodePoint(c)
                if (JapaneseTextProcessor.foldKanaCodePoint(q[qi]) == fc &&
                    JapaneseTextProcessor.foldKanaCodePoint(r[ri]) == fc
                ) {
                    return matchFrom(q, qi + 1, e, ei + 1, r, ri + 1)
                }
            }
            return false
        }
        if (qi < q.size && q[qi] == c) {
            if (ri < r.size && r[ri] == c && matchFrom(q, qi + 1, e, ei + 1, r, ri + 1)) return true
            return matchFrom(q, qi + 1, e, ei + 1, r, ri)
        }
        return false
    }

    fun matchesMixedOrthography(query: String, expression: String, reading: String): Boolean {
        if (reading.isEmpty() || query == expression) return false
        return matchFrom(query.toCodePoints(), 0, expression.toCodePoints(), 0, reading.toCodePoints(), 0)
    }
}
