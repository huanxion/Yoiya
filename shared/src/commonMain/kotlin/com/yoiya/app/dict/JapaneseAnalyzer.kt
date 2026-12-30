package com.yoiya.app.dict

import com.atilika.kuromoji.ipadic.Tokenizer
import java.util.regex.Pattern

data class RubySegmentDto(
    val text: String,
    val ruby: String? = null
)

data class DictTokenInfoDto(
    val surface: String,
    val basicForm: String,
    val reading: String,
    val pos: String,
    val start: Int,
    val end: Int
)

data class DeinflectCandidate(
    val term: String,
    val reasons: List<String>,
    val rules: List<String>
)

private data class DeinflectRule(
    val kanaIn: String,
    val kanaOut: String,
    val rulesIn: List<String>,
    val rulesOut: List<String>,
    val reason: String
)

object JapaneseAnalyzer {
    @Volatile
    private var tokenizerInstance: Tokenizer? = null
    private val tokenizerLock = Any()

    private val KANJI_PATTERN = Regex("[\\u4E00-\\u9FFF\\u3400-\\u4DBF\\uF900-\\uFAFF々〆ヶヵ]")
    private val KANA_PATTERN = Regex("[\\u3040-\\u309F\\u30A0-\\u30FFー]")

    fun warmUp() {
        try {
            getTokenizer()
        } catch (_: Throwable) {
            // Lazy retry on demand
        }
    }

    fun getTokenizer(): Tokenizer {
        tokenizerInstance?.let { return it }
        synchronized(tokenizerLock) {
            tokenizerInstance?.let { return it }
            val created = Tokenizer()
            tokenizerInstance = created
            return created
        }
    }

    fun hasKanji(text: String): Boolean = KANJI_PATTERN.containsMatchIn(text)

    fun toHiragana(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '\u30A1'..'\u30F6') {
                sb.append((ch.code - 0x60).toChar())
            } else if (ch == '\u30FD') {
                sb.append('\u309D')
            } else if (ch == '\u30FE') {
                sb.append('\u309E')
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun alignKanjiRuby(surface: String, readingHiragana: String): List<RubySegmentDto> {
        if (surface.isEmpty()) return emptyList()
        if (!hasKanji(surface) || readingHiragana.isEmpty()) {
            return listOf(RubySegmentDto(text = surface))
        }
        val reading = toHiragana(readingHiragana)
        if (toHiragana(surface) == reading) {
            return listOf(RubySegmentDto(text = surface))
        }

        val chunks = mutableListOf<Pair<String, Boolean>>()
        var cur = StringBuilder()
        var curIsKanji = KANJI_PATTERN.containsMatchIn(surface[0].toString())
        for (ch in surface) {
            val k = KANJI_PATTERN.containsMatchIn(ch.toString())
            if (k == curIsKanji) {
                cur.append(ch)
            } else {
                chunks.add(cur.toString() to curIsKanji)
                cur = StringBuilder().append(ch)
                curIsKanji = k
            }
        }
        if (cur.isNotEmpty()) chunks.add(cur.toString() to curIsKanji)

        val patternBuilder = StringBuilder("^")
        for ((text, isKanji) in chunks) {
            if (isKanji) {
                patternBuilder.append("(.+?)")
            } else {
                val hira = toHiragana(text)
                if (KANA_PATTERN.containsMatchIn(text)) {
                    patternBuilder.append(Pattern.quote(hira))
                } else {
                    patternBuilder.append(Pattern.quote(text))
                }
            }
        }
        patternBuilder.append("$")

        try {
            val m = Pattern.compile(patternBuilder.toString()).matcher(reading)
            if (m.matches()) {
                val out = mutableListOf<RubySegmentDto>()
                var capIdx = 1
                for ((text, isKanji) in chunks) {
                    if (isKanji) {
                        val r = m.group(capIdx++)
                        if (!r.isNullOrEmpty() && r != text) {
                            out.add(RubySegmentDto(text = text, ruby = r))
                        } else {
                            out.add(RubySegmentDto(text = text))
                        }
                    } else {
                        out.add(RubySegmentDto(text = text))
                    }
                }
                return out
            }
        } catch (_: Throwable) {
            // fallback
        }
        return listOf(RubySegmentDto(text = surface, ruby = reading))
    }

    fun compactRubySegments(segments: List<RubySegmentDto>): List<RubySegmentDto> {
        val out = mutableListOf<RubySegmentDto>()
        for (seg in segments) {
            if (seg.text.isEmpty()) continue
            val prev = out.lastOrNull()
            if (prev != null && prev.ruby.isNullOrEmpty() && seg.ruby.isNullOrEmpty()) {
                out[out.lastIndex] = RubySegmentDto(text = prev.text + seg.text)
            } else {
                out.add(if (!seg.ruby.isNullOrEmpty()) RubySegmentDto(seg.text, seg.ruby) else RubySegmentDto(seg.text))
            }
        }
        return out
    }

    fun annotateJapaneseLine(line: String): List<RubySegmentDto> {
        if (line.isBlank()) return listOf(RubySegmentDto(text = line))
        if (!hasKanji(line)) return listOf(RubySegmentDto(text = line))

        val tokens = try {
            getTokenizer().tokenize(line)
        } catch (_: Throwable) {
            return listOf(RubySegmentDto(text = line))
        }

        val raw = mutableListOf<RubySegmentDto>()
        for (tok in tokens) {
            val surface = tok.surface ?: ""
            if (!hasKanji(surface)) {
                raw.add(RubySegmentDto(text = surface))
                continue
            }
            val readingKata = tok.reading?.takeIf { it.isNotEmpty() && it != "*" }
                ?: tok.pronunciation?.takeIf { it.isNotEmpty() && it != "*" }
            if (readingKata == null) {
                raw.add(RubySegmentDto(text = surface))
                continue
            }
            raw.addAll(alignKanjiRuby(surface, toHiragana(readingKata)))
        }
        return compactRubySegments(raw)
    }

    private data class RawMorphToken(
        var surface: String,
        var basicForm: String,
        var reading: String,
        var pos1: String,
        var pos2: String,
        var conjForm: String,
        val start: Int,
        var end: Int
    )

    private val AUX_SUBSIDIARY_RE = Regex(
        "^(?:いる|てる|いた|てた|いて|てて|おる|おく|とく|しまう|ちゃう|じゃう|じゃった|ちゃった|みる|くる|いく|あげる|くれる|もらう|やがる|すぎ|すぎる|過ぎる|やすい|にくい|がたい|づらい|っぽい|みたい|らしい|そう|よう|まい|たい|たく|たかった|ない|なく|なかった|ぬ|ず|ん|ます|ました|ません|ましょう|た|だ|て|で|れる|られる|せる|させる|ば)$"
    )

    private fun shouldMergeTokens(prev: RawMorphToken, cur: RawMorphToken): Boolean {
        if (cur.surface.isBlank() || prev.surface.isBlank()) return false
        if (prev.pos1 == "記号" || cur.pos1 == "記号" || cur.pos1 == "助詞") {
            if (cur.pos1 == "助詞" && cur.pos2 == "接続助詞" &&
                (cur.surface == "て" || cur.surface == "で") &&
                (prev.pos1 == "動詞" || prev.pos1 == "形容詞" || prev.pos1 == "助動詞")
            ) return true
            return false
        }
        if (prev.pos1 == "助詞") {
            if (prev.pos2 == "接続助詞" &&
                (prev.surface.endsWith("て") || prev.surface.endsWith("で")) &&
                cur.pos1 == "動詞" &&
                (cur.pos2 == "非自立" || AUX_SUBSIDIARY_RE.matches(cur.basicForm))
            ) return true
            return false
        }
        if (cur.pos1 == "助動詞" &&
            (prev.pos1 == "動詞" || prev.pos1 == "形容詞" || prev.pos1 == "助動詞" || prev.pos1 == "名詞")
        ) {
            if (prev.pos1 == "名詞" && (cur.surface == "だ" || cur.surface == "です" || cur.surface == "な")) return false
            return true
        }
        if (cur.pos2 == "接尾" &&
            (prev.pos1 == "動詞" || prev.pos1 == "形容詞" || prev.pos1 == "名詞" || prev.pos1 == "助動詞")
        ) return true
        if (prev.pos1 == "動詞" && cur.pos1 == "動詞") {
            if (cur.pos2 == "非自立" || cur.pos2 == "接尾" || prev.conjForm.startsWith("連用")) return true
        }
        if (prev.pos1 == "接頭詞" && (cur.pos1 == "名詞" || cur.pos1 == "動詞" || cur.pos1 == "形容詞")) {
            return true
        }
        if (prev.pos1 == "動詞" && cur.pos2 == "非自立" && AUX_SUBSIDIARY_RE.matches(cur.basicForm)) {
            return true
        }
        return false
    }

    fun tokenizeJapaneseSentence(sentence: String): List<DictTokenInfoDto> {
        if (sentence.isEmpty()) return emptyList()
        val tokens = try {
            getTokenizer().tokenize(sentence)
        } catch (_: Throwable) {
            return emptyList()
        }
        var cursor = 0
        val raw = tokens.map { tok ->
            val surface = tok.surface ?: ""
            val idx = sentence.indexOf(surface, cursor)
            val start = if (idx >= 0) idx else cursor
            val end = start + surface.length
            cursor = end
            val base = tok.baseForm?.takeIf { it.isNotEmpty() && it != "*" } ?: surface
            val reading = tok.reading?.takeIf { it.isNotEmpty() && it != "*" }?.let { toHiragana(it) }
                ?: toHiragana(surface)
            val pos1 = tok.partOfSpeechLevel1?.takeIf { it.isNotEmpty() && it != "*" } ?: ""
            val pos2 = tok.partOfSpeechLevel2?.takeIf { it.isNotEmpty() && it != "*" } ?: ""
            val conjForm = tok.conjugationForm?.takeIf { it.isNotEmpty() && it != "*" } ?: ""
            RawMorphToken(surface, base, reading, pos1, pos2, conjForm, start, end)
        }

        val merged = mutableListOf<RawMorphToken>()
        for (tok in raw) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.end == tok.start && shouldMergeTokens(prev, tok)) {
                prev.surface += tok.surface
                prev.reading += tok.reading
                prev.end = tok.end
                prev.conjForm = tok.conjForm
                if (prev.pos1 == "動詞" && tok.pos1 == "動詞" && tok.pos2 != "非自立") {
                    prev.basicForm = prev.surface.dropLast(tok.surface.length) + tok.basicForm
                } else if (prev.pos1 == "接頭詞") {
                    prev.basicForm = prev.surface.dropLast(tok.surface.length) + tok.basicForm
                    prev.pos1 = tok.pos1
                    prev.pos2 = tok.pos2
                }
            } else {
                merged.add(tok.copy())
            }
        }

        return merged.map { tok ->
            DictTokenInfoDto(
                surface = tok.surface,
                basicForm = tok.basicForm,
                reading = tok.reading,
                pos = listOf(tok.pos1, tok.pos2).filter { it.isNotEmpty() }.joinToString("・"),
                start = tok.start,
                end = tok.end
            )
        }
    }

    fun deinflect(source: String): List<DeinflectCandidate> =
        JapaneseDeinflector.deinflect(source).map { c ->
            DeinflectCandidate(
                term = c.text,
                reasons = JapaneseDeinflector.formatTraceLabels(c.trace),
                rules = emptyList()
            )
        }
}
