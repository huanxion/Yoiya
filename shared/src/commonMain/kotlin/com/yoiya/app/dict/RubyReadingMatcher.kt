package com.yoiya.app.dict

import com.yoiya.app.dict.JapaneseTextProcessor.toCodePoints

data class RubyReadingSpan(
    val start: Int,
    val end: Int,
    val reading: String
)

/**
 * Pure-Kotlin port of Fushi's `native/fushidicts/fushidicts_src/scan/ruby_reading.cpp`.
 * Scores agreement between source ruby annotations and dictionary headword readings:
 * `1` (match), `0` (indeterminate), `-1` (conflict).
 */
class RubyReadingMatcher(readings: List<RubyReadingSpan>) {
    private class Span(val start: Int, val end: Int, val reading: IntArray)
    private class Token(val wildcard: Boolean, val literal: IntArray)

    private val spans: List<Span> = readings
        .filter { it.end > it.start && it.reading.isNotBlank() }
        .map { Span(it.start, it.end, foldedCodePoints(it.reading)) }
        .sortedBy { it.start }

    fun isEmpty(): Boolean = spans.isEmpty()

    fun agreement(matched: String, expression: String, reading: String): Int {
        if (spans.isEmpty()) return 0
        val source = matched.toCodePoints()
        val headword = expression.toCodePoints()
        val target = foldedCodePoints(reading.ifEmpty { expression })
        if (target.isEmpty()) return 0

        var prefix = 0
        while (prefix < source.size && prefix < headword.size && source[prefix] == headword[prefix]) {
            prefix++
        }
        // Never slice through the middle of a ruby base span
        for (sp in spans) {
            if (sp.start < prefix && prefix < sp.end) {
                prefix = sp.start
            }
        }

        val tokens = ArrayList<Token>()
        val litBuf = ArrayList<Int>()
        fun flushLiteral() {
            if (litBuf.isNotEmpty()) {
                tokens.add(Token(false, litBuf.toIntArray()))
                litBuf.clear()
            }
        }
        fun pushLiteral(cps: IntArray) {
            for (c in cps) litBuf.add(c)
        }
        fun pushWildcard() {
            flushLiteral()
            if (tokens.isEmpty() || !tokens.last().wildcard) {
                tokens.add(Token(true, IntArray(0)))
            }
        }

        var i = 0
        fun plainUntil(end: Int) {
            while (i < end) {
                val c = source[i]
                if (MixedOrthographyMatcher.isKana(c)) {
                    litBuf.add(JapaneseTextProcessor.foldKanaCodePoint(c))
                } else {
                    pushWildcard()
                }
                i++
            }
        }

        var usedRuby = false
        for (sp in spans) {
            if (sp.start < i || sp.end > prefix) continue
            plainUntil(sp.start)
            pushLiteral(sp.reading)
            usedRuby = true
            i = sp.end
        }
        if (!usedRuby) return 0
        plainUntil(prefix)
        flushLiteral()

        return if (matchPrefix(tokens, 0, target, 0)) 1 else -1
    }

    private fun matchPrefix(tokens: List<Token>, ti: Int, reading: IntArray, ri: Int): Boolean {
        if (ti == tokens.size) return true
        val tok = tokens[ti]
        if (!tok.wildcard) {
            if (ri + tok.literal.size > reading.size) return false
            for (k in tok.literal.indices) {
                if (reading[ri + k] != tok.literal[k]) return false
            }
            return matchPrefix(tokens, ti + 1, reading, ri + tok.literal.size)
        }
        for (next in (ri + 1)..reading.size) {
            if (matchPrefix(tokens, ti + 1, reading, next)) return true
        }
        return false
    }

    companion object {
        private fun foldedCodePoints(s: String): IntArray {
            val cps = s.toCodePoints()
            for (i in cps.indices) {
                cps[i] = JapaneseTextProcessor.foldKanaCodePoint(cps[i])
            }
            return cps
        }
    }
}
