package com.yoiya.app.dict

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.util.LinkedHashMap

data class CorpusSearchOptions(
    val morphologicalMatch: Boolean = false,
    val advancedSyntax: Boolean = false
)

data class MatchHighlight(
    val start: Int,
    val end: Int,
    val text: String
)

data class CorpusLineMatch(
    val matched: Boolean,
    val jpSpan: MatchHighlight? = null,
    val zhSpan: MatchHighlight? = null,
    val badge: String? = null
)

internal enum class SearchField {
    ANY, JP, ZH, RUBY, TITLE, ARTIST
}

internal data class ParsedClause(
    val negated: Boolean,
    val field: SearchField,
    val rawTerm: String,
    val isRegex: Boolean = false,
    val isQuoted: Boolean = false,
    val isWildcard: Boolean = false,
    val compiledRegex: Regex? = null
)

private data class RawLineToken(
    val surface: String,
    val baseForm: String,
    val readingHira: String,
    val pos1: String,
    val start: Int,
    val end: Int
)

private data class CachedLineAnalysis(
    val rawTokens: List<RawLineToken>,
    val mergedSpans: List<Pair<Int, Int>>
)

internal data class QueryMorphInfo(
    val raw: String,
    val isLemma: Boolean,
    val lemma: String,
    val readingHira: String,
    val isPureKana: Boolean
)

/**
 * Pure-Kotlin corpus search engine supporting:
 * 1. Plain substring search with highlight spans
 * 2. Morphological search (`morphologicalMatch = true`):
 *    - Lemma (dictionary form) query expands to all conjugated forms via Kuromoji + deinflection
 *    - Inflected (special form) query matches ONLY that exact surface form
 * 3. Advanced query syntax (`advancedSyntax = true`):
 *    - `*` and `?` wildcards
 *    - Space = AND, `|` / `OR` = OR, `-term` = NOT, `"phrase"` = quoted exact
 *    - Field prefixes: `jp:`, `zh:`, `ruby:`, `title:`, `artist:`
 *    - `/regex/` regular expressions
 */
object CorpusSearchEngine {
    private const val MAX_CACHE_SIZE = 4000

    private val lineCacheLock = Any()
    private val lineCache = object : LinkedHashMap<String, CachedLineAnalysis>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedLineAnalysis>?): Boolean =
            size > MAX_CACHE_SIZE
    }

    private val PURE_KANA_RE = Regex("^[\\u3040-\\u309F\\u30A0-\\u30FFー]+$")
    private val KANA_OR_KANJI_RE = Regex("[\\u3040-\\u309F\\u30A0-\\u30FF\\u4E00-\\u9FFF\\u3400-\\u4DBF々〆ヶヵ]")
    private val INFLECTABLE_POS = setOf("動詞", "形容詞", "形容動詞")

    private fun isPureKana(text: String): Boolean = text.isNotEmpty() && PURE_KANA_RE.matches(text)

    private fun hasJapanese(text: String): Boolean = KANA_OR_KANJI_RE.containsMatchIn(text)

    private fun analyzeLineCached(jpText: String): CachedLineAnalysis {
        if (jpText.isEmpty()) return CachedLineAnalysis(emptyList(), emptyList())
        synchronized(lineCacheLock) {
            lineCache[jpText]?.let { return it }
        }
        val rawTokens = try {
            val toks = JapaneseAnalyzer.getTokenizer().tokenize(jpText)
            var cursor = 0
            toks.map { tok ->
                val surface = tok.surface ?: ""
                val idx = jpText.indexOf(surface, cursor)
                val start = if (idx >= 0) idx else cursor
                val end = start + surface.length
                cursor = end
                val base = tok.baseForm?.takeIf { it.isNotEmpty() && it != "*" } ?: surface
                val reading = tok.reading?.takeIf { it.isNotEmpty() && it != "*" }
                    ?.let { JapaneseAnalyzer.toHiragana(it) }
                    ?: JapaneseAnalyzer.toHiragana(surface)
                val pos1 = tok.partOfSpeechLevel1?.takeIf { it.isNotEmpty() && it != "*" } ?: ""
                RawLineToken(surface, base, reading, pos1, start, end)
            }
        } catch (_: Throwable) {
            emptyList()
        }
        val mergedSpans = try {
            JapaneseAnalyzer.tokenizeJapaneseSentence(jpText).map { it.start to it.end }
        } catch (_: Throwable) {
            emptyList()
        }
        val analysis = CachedLineAnalysis(rawTokens, mergedSpans)
        synchronized(lineCacheLock) {
            lineCache[jpText] = analysis
        }
        return analysis
    }

    internal fun analyzeQueryMorph(queryRaw: String): QueryMorphInfo {
        val q = queryRaw.trim()
        if (q.isEmpty() || !hasJapanese(q)) {
            return QueryMorphInfo(q, isLemma = false, lemma = q, readingHira = "", isPureKana = false)
        }
        val pureKana = isPureKana(q)
        val tokens = try {
            JapaneseAnalyzer.getTokenizer().tokenize(q)
        } catch (_: Throwable) {
            return QueryMorphInfo(q, isLemma = false, lemma = q, readingHira = JapaneseAnalyzer.toHiragana(q), isPureKana = pureKana)
        }
        if (tokens.isEmpty()) {
            return QueryMorphInfo(q, isLemma = false, lemma = q, readingHira = JapaneseAnalyzer.toHiragana(q), isPureKana = pureKana)
        }

        // Handle 1-token verbs / adjectives / nouns
        if (tokens.size == 1) {
            val t = tokens[0]
            val surface = t.surface ?: q
            val base = t.baseForm?.takeIf { it.isNotEmpty() && it != "*" } ?: surface
            val pos1 = t.partOfSpeechLevel1?.takeIf { it.isNotEmpty() && it != "*" } ?: ""
            val conj = t.conjugationForm?.takeIf { it.isNotEmpty() && it != "*" } ?: ""
            val reading = t.reading?.takeIf { it.isNotEmpty() && it != "*" }
                ?.let { JapaneseAnalyzer.toHiragana(it) }
                ?: JapaneseAnalyzer.toHiragana(q)

            if (pos1 in INFLECTABLE_POS) {
                val isBaseForm = (surface == base) && (conj.isEmpty() || conj == "基本形")
                // Double check via deinflector for edge cases like colloquial contractions
                if (!isBaseForm) {
                    return QueryMorphInfo(q, isLemma = false, lemma = q, readingHira = reading, isPureKana = pureKana)
                }
                return QueryMorphInfo(q, isLemma = true, lemma = base, readingHira = reading, isPureKana = pureKana)
            }
            // Non-inflectable single token: check if deinflector says it's a conjugated form of a known verb/adj
            // e.g., colloquial forms Kuromoji might misclassify as a single noun/interjection
            val deinflected = JapaneseDeinflector.deinflect(q)
            val hasVerbTrace = deinflected.any { it.trace.isNotEmpty() && it.text != q && it.text.length >= 2 }
            if (hasVerbTrace && pos1 !in setOf("名詞", "副詞", "感動詞", "接続詞")) {
                return QueryMorphInfo(q, isLemma = false, lemma = q, readingHira = reading, isPureKana = pureKana)
            }
            return QueryMorphInfo(q, isLemma = true, lemma = base, readingHira = reading, isPureKana = pureKana)
        }

        // Handle 2-token noun + する (e.g., 愛する / 恋する tokenized as 愛 + する)
        if (tokens.size == 2) {
            val t0 = tokens[0]
            val t1 = tokens[1]
            val p0 = t0.partOfSpeechLevel1 ?: ""
            val s1 = t1.surface ?: ""
            val b1 = t1.baseForm ?: s1
            val c1 = t1.conjugationForm ?: ""
            if (p0 == "名詞" && s1 == "する" && b1 == "する" && (c1.isEmpty() || c1 == "*" || c1 == "基本形")) {
                val r0 = t0.reading?.takeIf { it.isNotEmpty() && it != "*" }?.let { JapaneseAnalyzer.toHiragana(it) }
                    ?: JapaneseAnalyzer.toHiragana(t0.surface ?: "")
                return QueryMorphInfo(q, isLemma = true, lemma = q, readingHira = r0 + "する", isPureKana = pureKana)
            }
        }

        // Multi-token expressions (e.g. 食べた, 生きてる, 食べない, 死にたい, 美しかった) => inflected / specific form
        val reading = tokens.joinToString("") { tok ->
            tok.reading?.takeIf { it.isNotEmpty() && it != "*" }?.let { JapaneseAnalyzer.toHiragana(it) }
                ?: JapaneseAnalyzer.toHiragana(tok.surface ?: "")
        }
        return QueryMorphInfo(q, isLemma = false, lemma = q, readingHira = reading, isPureKana = pureKana)
    }

    private fun expandToMergedSpan(analysis: CachedLineAnalysis, rawStart: Int, rawEnd: Int): Pair<Int, Int> {
        for ((mStart, mEnd) in analysis.mergedSpans) {
            if (mStart <= rawStart && rawEnd <= mEnd) {
                return mStart to mEnd
            }
        }
        return rawStart to rawEnd
    }

    private fun matchJpMorph(jpText: String, info: QueryMorphInfo): Pair<MatchHighlight, String?>? {
        if (jpText.isEmpty() || info.raw.isEmpty()) return null

        // Always allow direct substring match first
        val directIdx = jpText.indexOf(info.raw, ignoreCase = true)
        if (!info.isLemma) {
            // Inflected / special form: strict exact surface match ONLY (no expansion to other conjugations)
            return if (directIdx >= 0) {
                MatchHighlight(directIdx, directIdx + info.raw.length, jpText.substring(directIdx, directIdx + info.raw.length)) to null
            } else {
                null
            }
        }

        val analysis = analyzeLineCached(jpText)
        val qLemma = info.lemma
        val qReading = info.readingHira

        // 1. Check Kuromoji token baseForm matches
        for (i in analysis.rawTokens.indices) {
            val tok = analysis.rawTokens[i]
            val exactLemmaHit = tok.baseForm == qLemma || tok.baseForm == info.raw
            val kanaLemmaHit = info.isPureKana && qReading.isNotEmpty() &&
                tok.pos1 in INFLECTABLE_POS &&
                run {
                    val baseTok = try {
                        JapaneseAnalyzer.getTokenizer().tokenize(tok.baseForm).firstOrNull()
                    } catch (_: Throwable) {
                        null
                    }
                    val baseReading = baseTok?.reading?.takeIf { it.isNotEmpty() && it != "*" }
                        ?.let { JapaneseAnalyzer.toHiragana(it) }
                    baseReading == qReading
                }

            if (exactLemmaHit || kanaLemmaHit) {
                val (mStart, mEnd) = expandToMergedSpan(analysis, tok.start, tok.end)
                val matchedText = jpText.substring(mStart.coerceIn(0, jpText.length), mEnd.coerceIn(mStart, jpText.length))
                val badge = if (matchedText != info.raw) "原形 · $matchedText" else null
                return MatchHighlight(mStart, mEnd, matchedText) to badge
            }

            // 2. Suru compound verb check (e.g., 愛 + し + てる for lemma 愛する)
            if (qLemma.endsWith("する") && qLemma.length > 2 && i + 1 < analysis.rawTokens.size) {
                val stem = qLemma.removeSuffix("する")
                val nextTok = analysis.rawTokens[i + 1]
                if ((tok.surface == stem || tok.baseForm == stem) && nextTok.baseForm == "する") {
                    val (mStart, mEnd) = expandToMergedSpan(analysis, tok.start, nextTok.end)
                    val finalStart = minOf(tok.start, mStart)
                    val finalEnd = maxOf(nextTok.end, mEnd)
                    val matchedText = jpText.substring(finalStart.coerceIn(0, jpText.length), finalEnd.coerceIn(finalStart, jpText.length))
                    val badge = if (matchedText != info.raw) "原形 · $matchedText" else null
                    return MatchHighlight(finalStart, finalEnd, matchedText) to badge
                }
            }
        }

        // 3. Fallback: deinflect merged sentence chunks (catches colloquialisms like 食べてる / 食べちゃった / わかんない)
        for ((mStart, mEnd) in analysis.mergedSpans) {
            if (mStart < 0 || mEnd <= mStart || mEnd > jpText.length) continue
            val chunk = jpText.substring(mStart, mEnd)
            if (chunk.length < 2) continue
            val candidates = JapaneseDeinflector.deinflect(chunk)
            if (candidates.any { c -> c.text == qLemma || (info.isPureKana && qReading.isNotEmpty() && JapaneseAnalyzer.toHiragana(c.text) == qReading) }) {
                val badge = if (chunk != info.raw) "原形 · $chunk" else null
                return MatchHighlight(mStart, mEnd, chunk) to badge
            }
        }

        // 4. Direct substring match fallback
        if (directIdx >= 0) {
            val matched = jpText.substring(directIdx, directIdx + info.raw.length)
            return MatchHighlight(directIdx, directIdx + info.raw.length, matched) to null
        }

        // 5. Optional mixed orthography fallback for pure lemma queries (e.g., 食べる vs たべる on tokens)
        if (MixedOrthographyMatcher.isMixed(info.raw)) {
            for (tok in analysis.rawTokens) {
                if (MixedOrthographyMatcher.matchesMixedOrthography(info.raw, tok.baseForm, tok.readingHira)) {
                    val (mStart, mEnd) = expandToMergedSpan(analysis, tok.start, tok.end)
                    val matchedText = jpText.substring(mStart.coerceIn(0, jpText.length), mEnd.coerceIn(mStart, jpText.length))
                    return MatchHighlight(mStart, mEnd, matchedText) to "原形 · $matchedText"
                }
            }
        }

        return null
    }

    private fun wildcardToRegex(pattern: String): Regex {
        val sb = StringBuilder()
        var i = 0
        while (i < pattern.length) {
            val ch = pattern[i]
            when (ch) {
                '\\' -> {
                    if (i + 1 < pattern.length) {
                        sb.append(Regex.escape(pattern[i + 1].toString()))
                        i++
                    } else {
                        sb.append("\\\\")
                    }
                }
                '*' -> sb.append(".*?")
                '?' -> sb.append('.')
                else -> sb.append(Regex.escape(ch.toString()))
            }
            i++
        }
        return Regex(sb.toString(), setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    }

    private fun hasUnescapedWildcard(term: String): Boolean {
        var i = 0
        while (i < term.length) {
            val ch = term[i]
            if (ch == '\\') {
                i += 2
                continue
            }
            if (ch == '*' || ch == '?') return true
            i++
        }
        return false
    }

    internal fun parseAdvancedQuery(rawQuery: String): List<List<ParsedClause>> {
        val tokens = mutableListOf<String>()
        var i = 0
        val n = rawQuery.length
        while (i < n) {
            while (i < n && rawQuery[i].isWhitespace()) i++
            if (i >= n) break
            val start = i
            if (rawQuery[i] == '|') {
                tokens.add("|")
                i++
                continue
            }
            val sb = StringBuilder()
            var inQuotes = false
            var inRegex = false
            while (i < n) {
                val ch = rawQuery[i]
                if (!inQuotes && !inRegex && (ch.isWhitespace() || ch == '|')) break
                if (ch == '"' && !inRegex) {
                    inQuotes = !inQuotes
                    sb.append(ch)
                    i++
                    continue
                }
                if (ch == '/' && !inQuotes) {
                    val isStartOfRegex = sb.isEmpty() ||
                        sb.toString() == "-" ||
                        sb.toString().endsWith(":")
                    if (isStartOfRegex) {
                        inRegex = true
                        sb.append(ch)
                        i++
                        continue
                    } else if (inRegex && rawQuery[i - 1] != '\\') {
                        inRegex = false
                        sb.append(ch)
                        i++
                        continue
                    }
                }
                if (inRegex && ch == '\\' && i + 1 < n) {
                    sb.append(ch)
                    sb.append(rawQuery[i + 1])
                    i += 2
                    continue
                }
                sb.append(ch)
                i++
            }
            if (sb.isNotEmpty() || i > start) {
                tokens.add(sb.toString())
            }
        }

        val orGroups = mutableListOf<MutableList<ParsedClause>>()
        var curGroup = mutableListOf<ParsedClause>()

        for (rawTok in tokens) {
            if (rawTok == "|" || rawTok == "OR") {
                if (curGroup.isNotEmpty()) {
                    orGroups.add(curGroup)
                    curGroup = mutableListOf()
                }
                continue
            }
            var body = rawTok
            var negated = false
            if (body.startsWith("-") && body.length > 1) {
                negated = true
                body = body.substring(1)
            }
            var field = SearchField.ANY
            val colonIdx = body.indexOf(':')
            if (colonIdx > 0 && !body.startsWith("\"") && !body.startsWith("/")) {
                val prefix = body.substring(0, colonIdx).lowercase()
                val mapped = when (prefix) {
                    "jp" -> SearchField.JP
                    "zh" -> SearchField.ZH
                    "ruby" -> SearchField.RUBY
                    "title" -> SearchField.TITLE
                    "artist" -> SearchField.ARTIST
                    else -> null
                }
                if (mapped != null) {
                    field = mapped
                    body = body.substring(colonIdx + 1)
                }
            }
            if (body.isEmpty()) continue

            when {
                body.length >= 2 && body.startsWith("/") && body.endsWith("/") -> {
                    val pat = body.substring(1, body.length - 1)
                    val regex = try {
                        Regex(pat, setOf(RegexOption.IGNORE_CASE))
                    } catch (err: Throwable) {
                        throw IllegalArgumentException("正则表达式语法错误：/$pat/（${err.message ?: "无法解析"}）")
                    }
                    curGroup.add(
                        ParsedClause(
                            negated = negated,
                            field = field,
                            rawTerm = pat,
                            isRegex = true,
                            compiledRegex = regex
                        )
                    )
                }
                body.length >= 2 && body.startsWith("\"") && body.endsWith("\"") -> {
                    val inner = body.substring(1, body.length - 1)
                    if (inner.isNotEmpty()) {
                        curGroup.add(
                            ParsedClause(
                                negated = negated,
                                field = field,
                                rawTerm = inner,
                                isQuoted = true
                            )
                        )
                    }
                }
                hasUnescapedWildcard(body) -> {
                    curGroup.add(
                        ParsedClause(
                            negated = negated,
                            field = field,
                            rawTerm = body,
                            isWildcard = true,
                            compiledRegex = wildcardToRegex(body)
                        )
                    )
                }
                else -> {
                    curGroup.add(
                        ParsedClause(
                            negated = negated,
                            field = field,
                            rawTerm = body
                        )
                    )
                }
            }
        }
        if (curGroup.isNotEmpty()) orGroups.add(curGroup)
        return orGroups
    }

    private fun findLiteralSpan(text: String, term: String): MatchHighlight? {
        val idx = text.indexOf(term, ignoreCase = true)
        if (idx < 0) return null
        return MatchHighlight(idx, idx + term.length, text.substring(idx, idx + term.length))
    }

    private fun findRegexSpan(text: String, regex: Regex): MatchHighlight? {
        val m = regex.find(text) ?: return null
        if (m.value.isEmpty()) return null
        return MatchHighlight(m.range.first, m.range.last + 1, m.value)
    }

    private fun evaluateClause(
        clause: ParsedClause,
        jpText: String,
        zhText: String,
        rubyText: String,
        title: String,
        translatedTitle: String,
        artist: String,
        lineIndex: Int,
        morphologicalMatch: Boolean,
        morphCache: MutableMap<String, QueryMorphInfo>
    ): CorpusLineMatch {
        fun matchText(text: String, allowMorph: Boolean): Pair<MatchHighlight, String?>? {
            if (text.isEmpty()) return null
            if (clause.compiledRegex != null) {
                return findRegexSpan(text, clause.compiledRegex)?.let { it to null }
            }
            if (allowMorph && morphologicalMatch && !clause.isQuoted && !clause.isWildcard && !clause.isRegex) {
                val info = morphCache.getOrPut(clause.rawTerm) { analyzeQueryMorph(clause.rawTerm) }
                return matchJpMorph(text, info)
            }
            return findLiteralSpan(text, clause.rawTerm)?.let { it to null }
        }

        val hitJp: Pair<MatchHighlight, String?>? = when (clause.field) {
            SearchField.ANY, SearchField.JP -> matchText(jpText, allowMorph = true)
            else -> null
        }
        val hitZh: MatchHighlight? = when (clause.field) {
            SearchField.ANY, SearchField.ZH -> matchText(zhText, allowMorph = false)?.first
            else -> null
        }
        val hitRuby = when (clause.field) {
            SearchField.ANY, SearchField.RUBY -> matchText(rubyText, allowMorph = false) != null
            else -> false
        }
        val hitTitle = when (clause.field) {
            SearchField.TITLE -> (matchText(title, allowMorph = false) != null || matchText(translatedTitle, allowMorph = false) != null)
            else -> false
        }
        val hitArtist = when (clause.field) {
            SearchField.ARTIST -> matchText(artist, allowMorph = false) != null
            else -> false
        }

        val matched = hitJp != null || hitZh != null || hitRuby || hitTitle || hitArtist
        return CorpusLineMatch(
            matched = matched,
            jpSpan = hitJp?.first,
            zhSpan = hitZh,
            badge = hitJp?.second
        )
    }

    internal fun matchLine(
        queryRaw: String,
        options: CorpusSearchOptions,
        jpText: String,
        zhText: String,
        rubyText: String,
        title: String,
        translatedTitle: String,
        artist: String,
        lineIndex: Int,
        parsedGroups: List<List<ParsedClause>>? = null,
        morphCache: MutableMap<String, QueryMorphInfo> = mutableMapOf()
    ): CorpusLineMatch {
        val q = queryRaw.trim()
        if (q.isEmpty()) return CorpusLineMatch(false)

        if (!options.advancedSyntax) {
            if (options.morphologicalMatch) {
                val info = morphCache.getOrPut(q) { analyzeQueryMorph(q) }
                val jpHit = matchJpMorph(jpText, info)
                val zhHit = findLiteralSpan(zhText, q)
                val rubyHit = rubyText.contains(q, ignoreCase = true)
                val metaHit = lineIndex == 0 && (
                    title.contains(q, ignoreCase = true) ||
                        translatedTitle.contains(q, ignoreCase = true) ||
                        artist.contains(q, ignoreCase = true)
                    )
                val matched = jpHit != null || zhHit != null || rubyHit || metaHit
                return CorpusLineMatch(
                    matched = matched,
                    jpSpan = jpHit?.first,
                    zhSpan = zhHit,
                    badge = jpHit?.second
                )
            } else {
                val jpHit = findLiteralSpan(jpText, q)
                val zhHit = findLiteralSpan(zhText, q)
                val rubyHit = rubyText.contains(q, ignoreCase = true)
                val metaHit = lineIndex == 0 && (
                    title.contains(q, ignoreCase = true) ||
                        translatedTitle.contains(q, ignoreCase = true) ||
                        artist.contains(q, ignoreCase = true)
                    )
                val matched = jpHit != null || zhHit != null || rubyHit || metaHit
                return CorpusLineMatch(
                    matched = matched,
                    jpSpan = jpHit,
                    zhSpan = zhHit,
                    badge = null
                )
            }
        }

        val groups = parsedGroups ?: parseAdvancedQuery(q)
        if (groups.isEmpty()) return CorpusLineMatch(false)

        for (andClauses in groups) {
            var allOk = true
            var firstJpSpan: MatchHighlight? = null
            var firstZhSpan: MatchHighlight? = null
            var firstBadge: String? = null
            for (clause in andClauses) {
                val res = evaluateClause(
                    clause = clause,
                    jpText = jpText,
                    zhText = zhText,
                    rubyText = rubyText,
                    title = title,
                    translatedTitle = translatedTitle,
                    artist = artist,
                    lineIndex = lineIndex,
                    morphologicalMatch = options.morphologicalMatch,
                    morphCache = morphCache
                )
                if (clause.negated) {
                    if (res.matched) {
                        allOk = false
                        break
                    }
                } else {
                    if (!res.matched) {
                        allOk = false
                        break
                    }
                    if (firstJpSpan == null && res.jpSpan != null) firstJpSpan = res.jpSpan
                    if (firstZhSpan == null && res.zhSpan != null) firstZhSpan = res.zhSpan
                    if (firstBadge == null && res.badge != null) firstBadge = res.badge
                }
            }
            if (allOk) {
                return CorpusLineMatch(
                    matched = true,
                    jpSpan = firstJpSpan,
                    zhSpan = firstZhSpan,
                    badge = firstBadge
                )
            }
        }
        return CorpusLineMatch(false)
    }

    fun searchProjects(
        projects: List<JsonObject>,
        qRaw: String,
        limit: Int,
        options: CorpusSearchOptions
    ): JsonObject {
        val q = qRaw.trim()
        val hits = JsonArray()
        if (q.isEmpty()) {
            return JsonObject().apply {
                addProperty("query", "")
                add("hits", hits)
                addProperty("total", 0)
            }
        }
        val safeLimit = limit.coerceIn(10, 200)
        val parsedGroups = if (options.advancedSyntax) parseAdvancedQuery(q) else null
        val morphCache = mutableMapOf<String, QueryMorphInfo>()

        outer@ for (proj in projects) {
            val title = proj.get("title")?.asString ?: ""
            val trTitle = proj.get("translatedTitle")?.asString ?: ""
            val artist = proj.get("artist")?.asString ?: ""

            fun checkStanza(blockId: String, stanzaId: String, lines: JsonArray): Boolean {
                for (i in 0 until lines.size()) {
                    val lineEl = lines.get(i)
                    if (!lineEl.isJsonObject) continue
                    val line = lineEl.asJsonObject
                    val segs = line.getAsJsonArray("segments") ?: JsonArray()
                    val jpText = buildString {
                        for (s in segs) if (s.isJsonObject) append(s.asJsonObject.get("text")?.asString ?: "")
                    }
                    val rubyText = buildString {
                        for (s in segs) if (s.isJsonObject) append(s.asJsonObject.get("ruby")?.asString ?: "")
                    }
                    val zhText = line.get("translation")?.asString ?: ""
                    val res = matchLine(
                        queryRaw = q,
                        options = options,
                        jpText = jpText,
                        zhText = zhText,
                        rubyText = rubyText,
                        title = title,
                        translatedTitle = trTitle,
                        artist = artist,
                        lineIndex = i,
                        parsedGroups = parsedGroups,
                        morphCache = morphCache
                    )
                    if (res.matched) {
                        val hit = JsonObject().apply {
                            addProperty("projectId", proj.get("id")?.asString ?: "")
                            addProperty("kind", proj.get("kind")?.asString ?: "project")
                            addProperty("title", title)
                            addProperty("translatedTitle", trTitle)
                            addProperty("artist", artist)
                            addProperty("coverUrl", proj.get("coverUrl")?.asString ?: "")
                            addProperty("blockId", blockId)
                            addProperty("stanzaId", stanzaId)
                            addProperty("lineId", line.get("id")?.asString ?: "")
                            addProperty("lineIndex", i)
                            addProperty("jpText", jpText)
                            add("segments", segs.deepCopy())
                            addProperty("translation", zhText)
                            if (res.jpSpan != null) {
                                add("matchedJpSpan", JsonObject().apply {
                                    addProperty("start", res.jpSpan.start)
                                    addProperty("end", res.jpSpan.end)
                                    addProperty("text", res.jpSpan.text)
                                })
                            }
                            if (res.zhSpan != null) {
                                add("matchedZhSpan", JsonObject().apply {
                                    addProperty("start", res.zhSpan.start)
                                    addProperty("end", res.zhSpan.end)
                                    addProperty("text", res.zhSpan.text)
                                })
                            }
                            if (!res.badge.isNullOrBlank()) {
                                addProperty("matchBadge", res.badge)
                            }
                            if (i > 0) {
                                val prevSegs = lines.get(i - 1).asJsonObject.getAsJsonArray("segments") ?: JsonArray()
                                addProperty("prevJp", buildString {
                                    for (s in prevSegs) if (s.isJsonObject) append(s.asJsonObject.get("text")?.asString ?: "")
                                })
                            }
                            if (i < lines.size() - 1) {
                                val nextSegs = lines.get(i + 1).asJsonObject.getAsJsonArray("segments") ?: JsonArray()
                                addProperty("nextJp", buildString {
                                    for (s in nextSegs) if (s.isJsonObject) append(s.asJsonObject.get("text")?.asString ?: "")
                                })
                            }
                        }
                        hits.add(hit)
                        if (hits.size() >= safeLimit) return true
                    }
                }
                return false
            }

            val blocks = proj.getAsJsonArray("blocks") ?: JsonArray()
            for (b in blocks) {
                if (!b.isJsonObject) continue
                val bo = b.asJsonObject
                val bid = bo.get("id")?.asString ?: ""
                if (bo.get("type")?.asString == "stanza") {
                    val stz = bo.getAsJsonObject("stanza") ?: continue
                    if (checkStanza(bid, stz.get("id")?.asString ?: "", stz.getAsJsonArray("lines") ?: JsonArray())) {
                        break@outer
                    }
                } else {
                    val stanzas = bo.getAsJsonArray("stanzas") ?: JsonArray()
                    for (s in stanzas) {
                        if (!s.isJsonObject) continue
                        val so = s.asJsonObject
                        if (checkStanza(bid, so.get("id")?.asString ?: "", so.getAsJsonArray("lines") ?: JsonArray())) {
                            break@outer
                        }
                    }
                }
            }
        }

        return JsonObject().apply {
            addProperty("query", q)
            add("hits", hits)
            addProperty("total", hits.size())
        }
    }
}
