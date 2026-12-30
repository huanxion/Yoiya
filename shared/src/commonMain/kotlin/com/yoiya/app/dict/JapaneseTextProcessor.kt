package com.yoiya.app.dict

import java.text.Normalizer

data class TextVariant(
    val text: String,
    val steps: Int,
    val minRewrite: Int,
    val maxRewrite: Int
)

/**
 * Pure-Kotlin port of Fushi's `native/fushidicts/fushidicts_src/text_processor/text_processor.cpp`
 * Japanese preprocessing pipeline and rewrite boundary guards.
 */
object JapaneseTextProcessor {
    private const val KATAKANA_SMALL_KA = 0x30F5
    private const val KATAKANA_SMALL_KE = 0x30F6
    private const val KANA_PROLONGED_SOUND_MARK = 0x30FC
    private const val HIRAGANA_SMALL_TSU = 0x3063
    private const val KATAKANA_SMALL_TSU = 0x30C3
    private const val KATAKANA_MIDDLE_DOT = 0x30FB

    private const val HIRA_START = 0x3041
    private const val HIRA_END = 0x3096
    private const val KATA_START = 0x30A1
    private const val KATA_END = 0x30F6

    private const val KANJI_ITERATION_MARK = 0x3005
    private const val HIRA_ITERATION_MARK = 0x309D
    private const val HIRA_VOICED_ITERATION_MARK = 0x309E
    private const val KATA_ITERATION_MARK = 0x30FD
    private const val KATA_VOICED_ITERATION_MARK = 0x30FE
    private const val DAKUTEN = 0x3099

    private const val KANJI_NUMBERS = "〇一二三四五六七八九"

    private val KANA_TO_VOWEL: HashMap<Int, Char> by lazy {
        val table = mapOf(
            'a' to "ぁあかがさざただなはばぱまゃやらゎわヵァアカガサザタダナハバパマャヤラヮワヵヷ",
            'i' to "ぃいきぎしじちぢにひびぴみりゐィイキギシジチヂニヒビピミリヰヸ",
            'u' to "ぅうくぐすずっつづぬふぶぷむゅゆるゥウクグスズッツヅヌフブプムュユルヴ",
            'e' to "ぇえけげせぜてでねへべぺめれゑヶェエケゲセゼテデネヘベペメレヱヶヹ",
            'o' to "ぉおこごそぞとどのほぼぽもょよろをォオコゴソゾトドノホボポモョヨロヲヺ"
        )
        HashMap<Int, Char>(200).apply {
            for ((vowel, chars) in table) {
                for (cp in chars.toCodePoints()) {
                    putIfAbsent(cp, vowel)
                }
            }
        }
    }

    private val KANJI_VARIANTS: HashMap<Int, Int> by lazy {
        val map = HashMap<Int, Int>(2400)
        try {
            val stream = JapaneseTextProcessor::class.java.classLoader
                ?.getResourceAsStream("dict/kanji_variants.tsv")
                ?: JapaneseTextProcessor::class.java.getResourceAsStream("/dict/kanji_variants.tsv")
            stream?.bufferedReader(Charsets.UTF_8)?.useLines { lines ->
                for (line in lines) {
                    val tab = line.indexOf('\t')
                    if (tab <= 0 || tab >= line.length - 1) continue
                    val v = line.codePointAt(0)
                    val p = line.codePointAt(tab + 1)
                    if (v != p) map[v] = p
                }
            }
        } catch (_: Throwable) {
            // Leave empty if resource unavailable
        }
        map
    }

    fun kanjiVariantCount(): Int = KANJI_VARIANTS.size

    fun String.toCodePoints(): IntArray {
        val count = codePointCount(0, length)
        val out = IntArray(count)
        var i = 0
        var idx = 0
        while (i < length) {
            val cp = codePointAt(i)
            out[idx++] = cp
            i += Character.charCount(cp)
        }
        return out
    }

    fun codePointsToString(cps: IntArray): String = String(cps, 0, cps.size)

    fun isHiragana(cp: Int): Boolean = cp in 0x3041..0x309F

    fun isKatakana(cp: Int): Boolean = cp in 0x30A1..0x30FA || cp in 0xFF66..0xFF9F

    fun isSokuon(cp: Int): Boolean = cp == HIRAGANA_SMALL_TSU || cp == KATAKANA_SMALL_TSU

    private fun isEmphatic(cp: Int): Boolean =
        cp == HIRAGANA_SMALL_TSU || cp == KATAKANA_SMALL_TSU || cp == KANA_PROLONGED_SOUND_MARK

    fun foldKanaCodePoint(cp: Int): Int = when {
        cp in KATA_START..KATA_END -> cp - 0x60
        cp == KATA_ITERATION_MARK || cp == KATA_VOICED_ITERATION_MARK -> cp - 0x60
        else -> cp
    }

    private fun getProlongedHiragana(prev: Int): Int = when (KANA_TO_VOWEL[prev]) {
        'a' -> 'あ'.code
        'i' -> 'い'.code
        'u' -> 'う'.code
        'e' -> 'え'.code
        'o' -> 'う'.code
        else -> 0
    }

    private fun nfkc(cps: IntArray): IntArray {
        var hasNul = false
        for (cp in cps) {
            if (cp == 0) {
                hasNul = true
                break
            }
        }
        if (hasNul) {
            // Split around NUL bytes so Normalizer never treats them unexpectedly
            val out = mutableListOf<Int>()
            var start = 0
            for (i in cps.indices) {
                if (cps[i] == 0) {
                    if (i > start) {
                        val norm = Normalizer.normalize(String(cps, start, i - start), Normalizer.Form.NFKC)
                        norm.toCodePoints().forEach { out.add(it) }
                    }
                    out.add(0)
                    start = i + 1
                }
            }
            if (start < cps.size) {
                val norm = Normalizer.normalize(String(cps, start, cps.size - start), Normalizer.Form.NFKC)
                norm.toCodePoints().forEach { out.add(it) }
            }
            return out.toIntArray()
        }
        val orig = String(cps, 0, cps.size)
        val norm = Normalizer.normalize(orig, Normalizer.Form.NFKC)
        return if (norm == orig) cps else norm.toCodePoints()
    }

    private fun katakanaToHiragana(cps: IntArray): IntArray {
        val out = IntArray(cps.size)
        var changed = false
        val offset = HIRA_START - KATA_START
        for (i in cps.indices) {
            var c = cps[i]
            when (c) {
                KATAKANA_SMALL_KA, KATAKANA_SMALL_KE -> {}
                KANA_PROLONGED_SOUND_MARK -> {
                    if (i > 0) {
                        val prolonged = getProlongedHiragana(out[i - 1])
                        if (prolonged != 0) {
                            c = prolonged
                            changed = true
                        }
                    }
                }
                else -> {
                    if (c in KATA_START..KATA_END) {
                        c += offset
                        changed = true
                    }
                }
            }
            out[i] = c
        }
        return if (changed) out else cps
    }

    private fun hiraganaToKatakana(cps: IntArray): IntArray {
        val out = IntArray(cps.size)
        var changed = false
        val offset = KATA_START - HIRA_START
        for (i in cps.indices) {
            var c = cps[i]
            if (c in HIRA_START..HIRA_END) {
                c += offset
                changed = true
            }
            out[i] = c
        }
        return if (changed) out else cps
    }

    private fun collapseEmphaticSequences(cps: IntArray): IntArray {
        var left = 0
        while (left < cps.size && isEmphatic(cps[left])) left++
        var right = cps.size - 1
        while (right >= 0 && isEmphatic(cps[right])) right--
        if (left > right) return cps

        var changed = false
        val out = ArrayList<Int>(cps.size)
        for (i in 0 until left) out.add(cps[i])
        var cur = -1
        for (i in left..right) {
            val c = cps[i]
            if (isEmphatic(c)) {
                if (cur != c) {
                    cur = c
                    out.add(c)
                } else {
                    changed = true
                }
            } else {
                cur = -1
                out.add(c)
            }
        }
        if (!changed) return cps
        for (i in (right + 1) until cps.size) out.add(cps[i])
        return out.toIntArray()
    }

    private fun alphanumericToFullwidth(cps: IntArray): IntArray {
        val out = IntArray(cps.size)
        var changed = false
        for (i in cps.indices) {
            val c = cps[i]
            val mapped = when (c) {
                in '0'.code..'9'.code -> c + (0xFF10 - 0x30)
                in 'A'.code..'Z'.code -> c + (0xFF21 - 0x41)
                in 'a'.code..'z'.code -> c + (0xFF41 - 0x61)
                else -> c
            }
            if (mapped != c) changed = true
            out[i] = mapped
        }
        return if (changed) out else cps
    }

    private fun standardizeKanji(cps: IntArray): IntArray {
        val variants = KANJI_VARIANTS
        if (variants.isEmpty()) return cps
        var out: IntArray? = null
        for (i in cps.indices) {
            val c = cps[i]
            val parent = variants[c]
            if (parent != null) {
                if (out == null) out = cps.copyOf()
                out[i] = parent
            }
        }
        return out ?: cps
    }

    private fun addDakuten(kana: Int): Int {
        val pair = String(intArrayOf(kana, DAKUTEN), 0, 2)
        val composed = Normalizer.normalize(pair, Normalizer.Form.NFC)
        return if (composed.codePointCount(0, composed.length) == 1) composed.codePointAt(0) else kana
    }

    private fun expandIterationMarks(cps: IntArray): IntArray {
        if (cps.size < 2) return cps
        var out: IntArray? = null
        var i = 0
        while (i < cps.size) {
            if (i + 1 < cps.size) {
                val expanded = when (cps[i + 1]) {
                    KANJI_ITERATION_MARK, HIRA_ITERATION_MARK, KATA_ITERATION_MARK -> cps[i]
                    HIRA_VOICED_ITERATION_MARK, KATA_VOICED_ITERATION_MARK -> addDakuten(cps[i])
                    else -> 0
                }
                if (expanded != 0) {
                    if (out == null) out = cps.copyOf()
                    out[i + 1] = expanded
                    i += 2
                    continue
                }
            }
            i++
        }
        return out ?: cps
    }

    private fun numbersToKanji(cps: IntArray): IntArray {
        var out: IntArray? = null
        for (i in cps.indices) {
            val c = cps[i]
            if (c in 0xFF10..0xFF19) {
                if (out == null) out = cps.copyOf()
                out[i] = KANJI_NUMBERS[c - 0xFF10].code
            }
        }
        return out ?: cps
    }

    private fun stripMiddleDots(cps: IntArray): IntArray {
        if (cps.size < 3) return cps
        var hasInterior = false
        for (i in 1 until cps.size - 1) {
            if (cps[i] == KATAKANA_MIDDLE_DOT) {
                hasInterior = true
                break
            }
        }
        if (!hasInterior) return cps
        val out = ArrayList<Int>(cps.size)
        for (i in cps.indices) {
            if (cps[i] != KATAKANA_MIDDLE_DOT || i == 0 || i == cps.lastIndex) {
                out.add(cps[i])
            }
        }
        return out.toIntArray()
    }

    private fun katakanaWordLength(cps: IntArray): Int {
        var start = cps.size
        while (start > 0 && (isKatakana(cps[start - 1]) || cps[start - 1] == KANA_PROLONGED_SOUND_MARK)) {
            start--
        }
        while (start < cps.size && cps[start] == KANA_PROLONGED_SOUND_MARK) {
            start++
        }
        return if (start > 0 && start < cps.size && isHiragana(cps[start - 1])) cps.size - start else 0
    }

    private fun maxRewrite(source: IntArray, variant: IntArray): Int {
        var length = 0
        var s = source.size
        while (s > 0 && length < variant.size) {
            val sc = source[s - 1]
            val removable = isSokuon(sc) || sc == KATAKANA_MIDDLE_DOT
            if (removable && !isSokuon(variant[variant.size - length - 1])) {
                return length
            }
            s--
            length++
        }
        return Int.MAX_VALUE
    }

    private fun compareCodePoints(a: IntArray, b: IntArray): Int {
        val minLen = minOf(a.size, b.size)
        for (i in 0 until minLen) {
            if (a[i] != b[i]) return a[i].compareTo(b[i])
        }
        return a.size.compareTo(b.size)
    }

    private fun normalizeVariants(list: MutableList<Pair<IntArray, Int>>) {
        list.sortWith { a, b ->
            val cmp = compareCodePoints(a.first, b.first)
            if (cmp != 0) cmp else a.second.compareTo(b.second)
        }
        var write = 0
        for (read in list.indices) {
            if (write == 0 || !list[read].first.contentEquals(list[write - 1].first)) {
                list[write++] = list[read]
            }
        }
        while (list.size > write) list.removeAt(list.lastIndex)
    }

    private val PROCESSORS: List<(IntArray) -> List<IntArray>> = listOf(
        { cps -> listOf(nfkc(cps)) },
        { cps -> listOf(katakanaToHiragana(cps), hiraganaToKatakana(cps)) },
        { cps -> listOf(collapseEmphaticSequences(cps)) },
        { cps -> listOf(alphanumericToFullwidth(cps)) },
        { cps -> listOf(standardizeKanji(cps)) },
        { cps -> listOf(expandIterationMarks(cps)) },
        { cps -> listOf(numbersToKanji(cps)) },
        { cps -> listOf(stripMiddleDots(cps)) }
    )

    fun process(src: String, nextChar: Int = 0): List<TextVariant> {
        val sourceCps = src.toCodePoints()
        val katakanaWord = katakanaWordLength(sourceCps)
        if (katakanaWord > 0 && (isKatakana(nextChar) || nextChar == KANA_PROLONGED_SOUND_MARK)) {
            return listOf(TextVariant(text = src, steps = 0, minRewrite = katakanaWord, maxRewrite = 0))
        }

        val variants = ArrayList<Pair<IntArray, Int>>(8)
        variants.add(sourceCps to 0)

        for (processor in PROCESSORS) {
            val baseSize = variants.size
            for (i in 0 until baseSize) {
                val (curCps, curSteps) = variants[i]
                for (processed in processor(curCps)) {
                    if (processed === curCps || processed.contentEquals(curCps)) continue
                    variants.add(processed to (curSteps + 1))
                }
            }
            if (variants.size != baseSize) {
                normalizeVariants(variants)
            }
        }

        return variants.map { (cps, steps) ->
            TextVariant(
                text = if (cps === sourceCps) src else codePointsToString(cps),
                steps = steps,
                minRewrite = katakanaWord,
                maxRewrite = maxRewrite(sourceCps, cps)
            )
        }
    }

    fun rewrittenChars(variant: String, deinflected: String): Int {
        var vi = 0
        var di = 0
        while (vi < variant.length && di < deinflected.length) {
            val vcp = variant.codePointAt(vi)
            val dcp = deinflected.codePointAt(di)
            if (vcp != dcp) break
            vi += Character.charCount(vcp)
            di += Character.charCount(dcp)
        }
        return variant.codePointCount(vi, variant.length)
    }

    fun rewriteAllowed(variant: TextVariant, deinflected: String): Boolean {
        if (variant.minRewrite == 0 && variant.maxRewrite == Int.MAX_VALUE) return true
        val rewritten = rewrittenChars(variant.text, deinflected)
        return rewritten <= variant.maxRewrite && (rewritten == 0 || rewritten >= variant.minRewrite)
    }
}
