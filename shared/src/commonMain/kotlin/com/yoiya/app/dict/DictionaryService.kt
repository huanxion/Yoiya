package com.yoiya.app.dict

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

data class DictLookupOptions(
    val standaloneQuery: Boolean = false,
    val frequencyMode: String = "harmonic", // "harmonic" | "auto" | "single" | "disabled"
    val frequencyDictId: String = "",
    val primaryReading: String? = null,
    val rubyReadings: List<RubyReadingSpan> = emptyList(),
    val maxHeadwords: Int = 20,
    val scanLength: Int = 16
)

class DictionaryService(
    private val localDb: LocalDb,
    val blobReader: FushiBlobReader,
    val dictPool: DictDatabasePool = DictDatabasePool(localDb.dictsDir)
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val jobs = ConcurrentHashMap<String, JsonObject>()
    private val dictRulesWildcardCache = ConcurrentHashMap<String, Boolean>()

    fun invalidateDictCaches() {
        dictRulesWildcardCache.clear()
    }

    private data class PackDef(
        val id: String,
        val title: String,
        val subtitle: String,
        val description: String,
        val category: String,
        val repo: String,
        val assetPattern: String,
        val directUrl: String? = null,
        val estimatedSize: String,
        val recommended: Boolean
    )

    companion object {
        private const val JMDICT_BASE = "https://github.com/yomidevs/jmdict-yomitan/releases/latest/download"
        private const val MARV_BASE = "https://raw.githubusercontent.com/MarvNC/yomitan-dictionaries/master/dl"
        private const val KUUUUBE_BASE = "https://github.com/Kuuuube/yomitan-dictionaries/raw/main/dictionaries"
        private const val WTY_BASE = "https://huggingface.co/datasets/daxida/wty-release/resolve/main/latest/dict"

        private val RECOMMENDED_PACKS = listOf(
            PackDef("jitendex-zh", "Jitendex 中文版（日中核心）", "greyindex/jitendex-yomitan-zh", "基于 Jitendex / JMdict 的高质量简体中文释义词典，去重校订，术力口歌词精翻首选。", "zh", "greyindex/jitendex-yomitan-zh", "^jitendex-yomitan-zh-full-review-dedup.*\\.zip$", null, "≈ 45 MB", true),
            PackDef("wty-ja-zh", "Wiktionary 日中词典", "Fushi 源 · HuggingFace wty", "维基词典日中版，收录大量新词、外来语与网络表达，补充 JMdict。", "zh", "daxida/wty-release", "wty-ja-zh\\.zip", "$WTY_BASE/ja/zh/wty-ja-zh.zip", "≈ 10 MB", true),
            PackDef("jitendex-en", "Jitendex (English)", "Fushi 源 · stephenmk", "免费日英主词典，结构化释义与例句排版极清晰。", "en", "stephenmk/stephenmk.github.io", "^jitendex-yomitan\\.zip$", "https://github.com/stephenmk/stephenmk.github.io/releases/latest/download/jitendex-yomitan.zip", "≈ 37 MB", false),
            PackDef("jmdict-en", "JMdict (English)", "Fushi 源 · yomidevs", "权威开源日英辞典，每日自动构建。", "en", "yomidevs/jmdict-yomitan", "^JMdict_english\\.zip$", "$JMDICT_BASE/JMdict_english.zip", "≈ 22 MB", false),
            PackDef("jmdict-en-examples", "JMdict English + 例句", "Fushi 源 · yomidevs", "带 Tatoeba 例句的 JMdict 英文版。", "en", "yomidevs/jmdict-yomitan", "^JMdict_english_with_examples\\.zip$", "$JMDICT_BASE/JMdict_english_with_examples.zip", "≈ 35 MB", false),
            PackDef("wty-ja-en", "Wiktionary JA-EN", "Fushi 源 · HuggingFace wty", "维基词典日英版，补充词源与口语解释。", "en", "daxida/wty-release", "wty-ja-en\\.zip", "$WTY_BASE/ja/en/wty-ja-en.zip", "≈ 15 MB", false),
            PackDef("nico-pixiv", "Nico-Pixiv 百科事典", "Fushi 源 · MarvNC", "Niconico + Pixiv 双百科，查术力口梗、网络流行语、亚文化典故极其好用。", "ja", "MarvNC/yomitan-dictionaries", "Nico-Pixiv", "$MARV_BASE/%5BOther%5D%20Nico-Pixiv.zip", "≈ 55 MB", true),
            PackDef("pixiv-pedia", "Pixiv 百科事典", "Fushi 源 · MarvNC", "ACGN 与二次元流行文化百科辞典（纯日文）。", "ja", "MarvNC/yomitan-dictionaries", "Pixiv", "$MARV_BASE/%5BMonolingual%5D%20Pixiv.zip", "≈ 30 MB", false),
            PackDef("wty-ja-ja", "Wiktionary 日日辞典", "Fushi 源 · HuggingFace wty", "日本語版ウィクショナリー，免费国语辞典型参考资源。", "ja", "daxida/wty-release", "wty-ja-ja\\.zip", "$WTY_BASE/ja/ja/wty-ja-ja.zip", "≈ 13 MB", false),
            PackDef("fukugougo-kigen", "複合語起源", "Fushi 源 · MarvNC", "日语复合词与惯用语词源考据辞典。", "ja", "MarvNC/yomitan-dictionaries", "複合語起源", "$MARV_BASE/%5BOther%5D%20%E8%A4%87%E5%90%88%E8%AA%9E%E8%B5%B7%E6%BA%90.zip", "≈ 3 MB", false),
            PackDef("surasura", "surasura 読解補助", "Fushi 源 · MarvNC", "轻量日文读解辅助辞典，释义简明易懂。", "ja", "MarvNC/yomitan-dictionaries", "surasura", "$MARV_BASE/%5BMonolingual%5D%20surasura.zip", "≈ 2 MB", false),
            PackDef("nihongo-bunkei", "日本語文型辞典（语法句型）", "Fushi 源 · HuangAntimony", "经典日语语法句型辞典，查歌词中各种文语/书面/接续表达。", "grammar", "HuangAntimony/Nihongo-Bunkei-Jiten", "Nihongo-Bunkei-Jiten\\.zip", "https://github.com/HuangAntimony/Nihongo-Bunkei-Jiten/releases/latest/download/Nihongo-Bunkei-Jiten.zip", "≈ 5 MB", true),
            PackDef("kanjium-pitch", "Kanjium 音调辞典（Pitch Accent）", "toasted-nutbread", "为查词结果叠加高低音调核与 SVG 折线图。", "pitch", "toasted-nutbread/yomichan-pitch-accent-dictionary", "^kanjium_pitch_accents\\.zip$", "https://github.com/toasted-nutbread/yomichan-pitch-accent-dictionary/releases/latest/download/kanjium_pitch_accents.zip", "≈ 1.6 MB", true),
            PackDef("kanjidic-en", "KANJIDIC (English)", "Fushi 源 · yomidevs", "常用与罕见日语汉字的音读、训读、部首、笔画与释义。", "kanji", "yomidevs/jmdict-yomitan", "^KANJIDIC_english\\.zip$", "$JMDICT_BASE/KANJIDIC_english.zip", "≈ 5 MB", false),
            PackDef("the-kanji-map", "TheKanjiMap（汉字拆解）", "Fushi 源 · MarvNC", "汉字字形部件拆解与构成关系。", "kanji", "MarvNC/yomitan-dictionaries", "TheKanjiMap", "$MARV_BASE/%5BKanji%5D%20TheKanjiMap.zip", "≈ 1 MB", false),
            PackDef("wty-kanji", "Wiktionary Kanji", "Fushi 源 · MarvNC", "维基词典来源的汉字释义与异读补充。", "kanji", "MarvNC/yomitan-dictionaries", "Wiktionary", "$MARV_BASE/%5BKanji%5D%20Wiktionary.zip", "≈ 4 MB", false),
            PackDef("jpdb-freq", "JPDB Frequency（动漫/小说/歌词）", "Fushi 源 · MarvNC", "源自 jpdb.io 现代媒体语料库，直观判断词汇常见度。", "freq", "MarvNC/jpdb-freq-list", "^Freq\\.JPDB.*\\.zip$", "https://github.com/MarvNC/jpdb-freq-list/releases/download/2022-05-09/Freq.JPDB_2022-05-10T03_27_02.930Z.zip", "≈ 1 MB", true),
            PackDef("bccwj-combined", "BCCWJ 合并词频（SUW+LUW）", "Fushi 源 · Kuuuube", "日本现代书面语平衡语料库长短单位合并版。", "freq", "Kuuuube/yomitan-dictionaries", "BCCWJ_SUW_LUW_combined\\.zip", "$KUUUUBE_BASE/BCCWJ_SUW_LUW_combined.zip", "≈ 1 MB", false),
            PackDef("aozora-freq", "青空文库词频（文学作品）", "Fushi 源 · MarvNC", "基于青空文库日本经典文学统计的词频表，适合古风/文学歌词。", "freq", "MarvNC/yomitan-dictionaries", "Aozora", "$MARV_BASE/%5BFreq%5D%20Aozora%20Bunko.zip", "≈ 1 MB", false),
            PackDef("jpdb-kanji-freq", "JPDB 汉字频率", "Fushi 源 · MarvNC", "来自 jpdb.io 的汉字常用度排名。", "freq", "MarvNC/yomitan-dictionaries", "JPDB Kanji", "$MARV_BASE/%5BKanji%20Frequency%5D%20JPDB%20Kanji.zip", "≈ 1 MB", false),
            PackDef("innocent-kanji-freq", "Innocent Corpus 汉字频率", "Fushi 源 · MarvNC", "基于轻小说语料库的汉字频率统计。", "freq", "MarvNC/yomitan-dictionaries", "Innocent", "$MARV_BASE/%5BKanji%20Frequency%5D%20Innocent%20Corpus%20Kanji.zip", "≈ 1 MB", false),
            PackDef("wiki-kanji-freq", "Wikipedia 汉字频率", "Fushi 源 · MarvNC", "基于日文维基百科统计的汉字频率。", "freq", "MarvNC/yomitan-dictionaries", "Wikipedia", "$MARV_BASE/%5BKanji%20Frequency%5D%20Wikipedia.zip", "≈ 1 MB", false),
            PackDef("jmnedict", "JMnedict（人名・地名）", "Fushi 源 · yomidevs", "涵盖日本地名、人名、作品名、组织等大量专有名词读音。", "names", "yomidevs/jmdict-yomitan", "^JMnedict\\.zip$", "$JMDICT_BASE/JMnedict.zip", "≈ 12 MB", false),
            PackDef("jmdict-forms", "JMdict Forms（异体与变形表）", "Fushi 源 · yomidevs", "收录同一词条的不同汉字/假名写法与读音对照。", "forms", "yomidevs/jmdict-yomitan", "^JMdict_forms\\.zip$", "$JMDICT_BASE/JMdict_forms.zip", "≈ 5 MB", false),
            PackDef("jitai", "字体 (Jitai)", "Fushi 源 · MarvNC", "日语汉字字体变体与写法对照。", "forms", "MarvNC/yomitan-dictionaries", "jitai", "$MARV_BASE/%5BKanji%5D%20jitai.zip", "≈ 1 MB", false),
            PackDef("mozc-variants", "mozc 異体字（汉字变体）", "Fushi 源 · MarvNC", "收录新旧字体与异体字对应关系（如「櫻/桜」「壓/圧」）。", "forms", "MarvNC/yomitan-dictionaries", "mozc", "$MARV_BASE/%5BKanji%5D%20mozc%20Kanji%20Variants.zip", "≈ 1 MB", false)
        )
    }

    fun getRecommendedPacksWithStatus(): JsonArray {
        val installed = localDb.listDictionaries()
        val arr = JsonArray()
        for (p in RECOMMENDED_PACKS) {
            var matchObj: JsonObject? = null
            for (el in installed) {
                val o = el.asJsonObject
                if (o.get("sourceId")?.asString == p.id) {
                    matchObj = o
                    break
                }
            }
            arr.add(JsonObject().apply {
                addProperty("id", p.id)
                addProperty("title", p.title)
                addProperty("subtitle", p.subtitle)
                addProperty("description", p.description)
                addProperty("category", p.category)
                addProperty("repo", p.repo)
                addProperty("assetPattern", p.assetPattern)
                if (p.directUrl != null) addProperty("directUrl", p.directUrl)
                addProperty("estimatedSize", p.estimatedSize)
                addProperty("recommended", p.recommended)
                addProperty("installed", matchObj != null)
                if (matchObj != null) {
                    addProperty("installedDictId", matchObj.get("id")?.asString ?: "")
                    addProperty("installedRevision", matchObj.get("revision")?.asString ?: "")
                }
            })
        }
        return arr
    }

    fun getJob(jobId: String): JsonObject? = jobs[jobId]?.deepCopy()
    fun listJobs(): JsonArray = JsonArray().apply {
        jobs.values.forEach { add(it.deepCopy()) }
    }

    private fun createJob(title: String, packId: String? = null): JsonObject {
        val id = "job_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        val job = JsonObject().apply {
            addProperty("id", id)
            if (packId != null) addProperty("packId", packId)
            addProperty("title", title)
            addProperty("phase", "resolving")
            addProperty("progress", 0)
            addProperty("message", "准备中…")
            addProperty("importedTerms", 0)
            addProperty("importedMeta", 0)
            addProperty("importedKanji", 0)
        }
        jobs[id] = job
        return job
    }

    // ==================== Fushi-Aligned Lookup Engine ====================

    private data class ScanSlice(
        val text: String,
        val start: Int,
        val end: Int,
        val isExactStart: Boolean,
        val nextChar: Int
    )

    private data class CandidateInvocation(
        val slice: ScanSlice,
        val variant: TextVariant,
        val deinflection: DeinflectionCandidate
    )

    private data class RawTermRow(
        val id: Long,
        val dictId: String,
        val dictTitle: String,
        val dictPriority: Int,
        val expr: String,
        val reading: String,
        val defTags: String,
        val rules: String,
        val score: Int,
        val glossJson: String,
        val termTags: String,
        val sequence: Long = 0L
    )

    private data class HeadwordKey(val expression: String, val reading: String)

    private class HeadwordBucket(
        val expression: String,
        val reading: String,
        var matchedText: String,
        var matchedLength: Int,
        var start: Int,
        var end: Int,
        var isExactStart: Boolean,
        var deinflected: String,
        var trace: List<String>,
        var preprocessorSteps: Int,
        var unlabeledRedirect: Int,
        var rubyAgreement: Int = 0,
        var maxScore: Int = Int.MIN_VALUE,
        var bestDictPriority: Int = Int.MAX_VALUE,
        val rows: MutableList<RawTermRow> = mutableListOf(),
        val rowDedupe: MutableSet<String> = mutableSetOf(),
        val freqMinByDict: MutableMap<String, Int> = mutableMapOf(),
        val frequencies: MutableList<JsonObject> = mutableListOf(),
        var harmonicMean: Double = Double.POSITIVE_INFINITY
    ) {
        val chainLength: Int get() = trace.size + unlabeledRedirect

        fun addRow(r: RawTermRow) {
            val dKey = "${r.dictId}|${r.expr}|${r.reading}|${r.defTags}|${r.glossJson}"
            if (!rowDedupe.add(dKey)) return
            rows.add(r)
            if (r.score > maxScore) maxScore = r.score
            if (r.dictPriority < bestDictPriority) bestDictPriority = r.dictPriority
        }
    }

    private data class RedirectTarget(
        val formOf: String,
        val trace: List<String>,
        val unlabeled: Boolean,
        val sourceDictId: String,
        val sourceRules: String,
        val slice: ScanSlice,
        val variant: TextVariant
    )

    private data class FreqMetaItem(
        val dictId: String,
        val dictTitle: String,
        val reading: String,
        val value: Int?,
        val displayValue: String
    )

    private val BOUNDARY_REGEX = Regex("[\\s\\u3000、。,.!?！？「」『』（）()\\[\\]【】・…―─]")
    private val KANSAI_PROTECTED_SUFFIXES = arrayOf("ために", "ためには", "ためにも", "ための", "たびに", "たびには")

    private fun moreDirect(chainA: Int, stepsA: Int, chainB: Int, stepsB: Int): Boolean =
        if (chainA != chainB) chainA < chainB else stepsA < stepsB

    private fun hasKansaiRule(trace: List<String>): Boolean =
        trace.any { it == "kansai-ben" || it.startsWith("kansai-ben") }

    private fun protectedStructureFollows(window: String, endChars: Int): Boolean {
        if (endChars >= window.length) return false
        val rest = window.substring(endChars)
        return KANSAI_PROTECTED_SUFFIXES.any { rest.startsWith(it) }
    }

    private fun kansaiShortMatchWins(
        window: String,
        shortEnd: Int,
        shortTrace: List<String>,
        longEnd: Int,
        longTrace: List<String>
    ): Boolean =
        shortTrace.isEmpty() &&
            longEnd > shortEnd &&
            hasKansaiRule(longTrace) &&
            protectedStructureFollows(window, shortEnd)

    private data class TermRowKey(val dictId: String, val rowId: Long)

    private data class EnabledDictInfo(
        val id: String,
        val title: String,
        val priority: Int,
        val termCount: Int,
        val metaCount: Int,
        val kanjiCount: Int,
        val storageVersion: Int
    ) {
        val isStandalone: Boolean get() = storageVersion >= 1
    }

    private fun loadEnabledDictInfos(): List<EnabledDictInfo> = localDb.withDb { d ->
        d.query(
            """SELECT id, title, priority, term_count, meta_count, kanji_count, storage_version
               FROM dictionaries WHERE enabled = 1 ORDER BY priority ASC, installed_at ASC"""
        ) { c ->
            EnabledDictInfo(
                id = c.getString(0) ?: "",
                title = c.getString(1) ?: "",
                priority = c.getInt(2),
                termCount = c.getInt(3),
                metaCount = c.getInt(4),
                kanjiCount = c.getInt(5),
                storageVersion = c.getInt(6)
            )
        }
    }

    private fun fetchTermRowsByKeys(
        enabledDicts: List<EnabledDictInfo>,
        keys: Collection<String>,
        byExpr: Boolean,
        byReading: Boolean
    ): List<RawTermRow> {
        if (keys.isEmpty() || (!byExpr && !byReading) || enabledDicts.isEmpty()) return emptyList()
        val seenIds = HashSet<TermRowKey>(keys.size * 4)
        val out = ArrayList<RawTermRow>(keys.size * 4)
        val chunks = keys.chunked(400)

        val standaloneTermDicts = enabledDicts.filter { it.isStandalone && it.termCount > 0 }
        val hasLegacyTermDicts = enabledDicts.any { !it.isStandalone && it.termCount > 0 }

        for (info in standaloneTermDicts) {
            dictPool.withDictDb(info.id) { dd ->
                fun runStandalone(col: String, chunk: List<String>) {
                    val ph = chunk.joinToString(",") { "?" }
                    val sql = """
                        SELECT id, expression, reading, definition_tags, rules, score, glossary_json, term_tags, sequence
                        FROM terms
                        WHERE $col IN ($ph)
                    """.trimIndent()
                    dd.query(sql, chunk) { c ->
                        val id = c.getLong(0)
                        if (seenIds.add(TermRowKey(info.id, id))) {
                            out.add(
                                RawTermRow(
                                    id = id,
                                    dictId = info.id,
                                    dictTitle = info.title,
                                    dictPriority = info.priority,
                                    expr = c.getString(1) ?: "",
                                    reading = c.getString(2) ?: "",
                                    defTags = c.getString(3) ?: "",
                                    rules = c.getString(4) ?: "",
                                    score = c.getInt(5),
                                    glossJson = c.getString(6) ?: "[]",
                                    termTags = c.getString(7) ?: "",
                                    sequence = c.getLong(8)
                                )
                            )
                        }
                        Unit
                    }
                }
                for (chunk in chunks) {
                    if (byExpr) runStandalone("expression", chunk)
                    if (byReading) runStandalone("reading", chunk)
                }
            }
        }

        if (hasLegacyTermDicts) {
            localDb.withDb { d ->
                fun runLegacy(col: String, chunk: List<String>) {
                    val ph = chunk.joinToString(",") { "?" }
                    val sql = """
                        SELECT t.id, t.dict_id, d.title AS dict_title, d.priority AS dict_priority,
                               t.expression, t.reading, t.definition_tags, t.rules, t.score, t.glossary_json, t.term_tags, t.sequence
                        FROM dict_terms t
                        JOIN dictionaries d ON d.id = t.dict_id
                        WHERE d.enabled = 1 AND d.storage_version = 0 AND t.$col IN ($ph)
                    """.trimIndent()
                    d.query(sql, chunk) { c ->
                        val id = c.getLong(0)
                        val dictId = c.getString(1) ?: ""
                        if (seenIds.add(TermRowKey(dictId, id))) {
                            out.add(
                                RawTermRow(
                                    id = id,
                                    dictId = dictId,
                                    dictTitle = c.getString(2) ?: "",
                                    dictPriority = c.getInt(3),
                                    expr = c.getString(4) ?: "",
                                    reading = c.getString(5) ?: "",
                                    defTags = c.getString(6) ?: "",
                                    rules = c.getString(7) ?: "",
                                    score = c.getInt(8),
                                    glossJson = c.getString(9) ?: "[]",
                                    termTags = c.getString(10) ?: "",
                                    sequence = c.getLong(11)
                                )
                            )
                        }
                        Unit
                    }
                }
                for (chunk in chunks) {
                    if (byExpr) runLegacy("expression", chunk)
                    if (byReading) runLegacy("reading", chunk)
                }
            }
        }
        return out
    }

    private fun parseGlossaryCached(
        row: RawTermRow,
        cache: MutableMap<TermRowKey, JsonArray>
    ): JsonArray {
        val key = TermRowKey(row.dictId, row.id)
        cache[key]?.let { return it }
        val arr: JsonArray = try {
            val parsed = JsonParser.parseString(row.glossJson)
            if (parsed.isJsonObject && parsed.asJsonObject.get("__fushiBlob")?.asBoolean == true) {
                val obj = parsed.asJsonObject
                val off = obj.get("offset")?.asLong ?: 0L
                val len = obj.get("len")?.asInt ?: 0
                blobReader.readFushiGlossary(row.dictId, off, len)
            } else if (parsed.isJsonArray) {
                parsed.asJsonArray
            } else {
                JsonArray().apply { add(parsed) }
            }
        } catch (_: Throwable) {
            JsonArray()
        }
        cache[key] = arr
        return arr
    }

    private fun isPureKanaChar(ch: Char): Boolean =
        ch in '\u3041'..'\u3096' || ch in '\u30A1'..'\u30FA' || ch == 'ー'

    // Small yoon/vowel kana and prolonged sound mark cannot start a new syllable;
    // cutting right before them splits e.g. じゃ -> じ | ゃ. Deliberately excludes っ/ッ.
    private fun isNonInitialCombiningKana(cp: Int): Boolean = when (cp) {
        0x3041, 0x3043, 0x3045, 0x3047, 0x3049, 0x3083, 0x3085, 0x3087, 0x308E,
        0x30A1, 0x30A3, 0x30A5, 0x30A7, 0x30A9, 0x30E3, 0x30E5, 0x30E7, 0x30EE, 0x30F5, 0x30F6,
        0x30FC -> true
        else -> false
    }

    private fun isSuspiciousKanaToken(tok: DictTokenInfoDto, idx: Int, prev: DictTokenInfoDto?): Boolean {
        if (tok.surface.length != 1 || !isPureKanaChar(tok.surface[0])) return false
        if (tok.pos.startsWith("フィラー") || tok.pos.startsWith("感動詞")) return true
        if (tok.pos.startsWith("助動詞") && (idx == 0 || prev == null || prev.pos.startsWith("記号"))) {
            return true
        }
        return false
    }

    private fun refineTokensWithDictionary(
        q: String,
        initialTokens: List<DictTokenInfoDto>,
        enabledDicts: List<EnabledDictInfo>
    ): List<DictTokenInfoDto> {
        if (initialTokens.size < 2 || enabledDicts.isEmpty()) return initialTokens
        if (initialTokens.indices.none { isSuspiciousKanaToken(initialTokens[it], it, initialTokens.getOrNull(it - 1)) }) {
            return initialTokens
        }

        val standaloneTermDicts = enabledDicts.filter { it.isStandalone && it.termCount > 0 }
        val hasLegacyTermDicts = enabledDicts.any { !it.isStandalone && it.termCount > 0 }

        var tokens = initialTokens
        for (pass in 0 until 3) {
            val badIdx = tokens.indices.firstOrNull { idx ->
                val t = tokens[idx]
                isSuspiciousKanaToken(t, idx, tokens.getOrNull(idx - 1)) &&
                    t.start + 1 < q.length &&
                    isPureKanaChar(q[t.start + 1])
            } ?: break

            val start = tokens[badIdx].start
            val remaining = q.length - start
            val maxLen = remaining.coerceAtMost(6)
            val candidates = ArrayList<String>(maxLen)
            for (len in 2..maxLen) {
                val ch = q[start + len - 1]
                if (ch.isWhitespace() || BOUNDARY_REGEX.matches(ch.toString())) break
                if (len == remaining && remaining > 3) continue
                candidates.add(q.substring(start, start + len))
            }
            if (candidates.isEmpty()) break

            val dictsByCand = HashMap<String, MutableSet<String>>()
            val ph = candidates.joinToString(",") { "?" }

            for (info in standaloneTermDicts) {
                dictPool.withDictDb(info.id) { dd ->
                    dd.query("SELECT DISTINCT expression FROM terms WHERE expression IN ($ph)", candidates) { c ->
                        val k = c.getString(0) ?: ""
                        if (k.isNotEmpty()) dictsByCand.getOrPut(k) { HashSet() }.add(info.id)
                        Unit
                    }
                    dd.query("SELECT DISTINCT reading FROM terms WHERE reading IN ($ph)", candidates) { c ->
                        val k = c.getString(0) ?: ""
                        if (k.isNotEmpty()) dictsByCand.getOrPut(k) { HashSet() }.add(info.id)
                        Unit
                    }
                }
            }

            if (hasLegacyTermDicts) {
                localDb.withDb { d ->
                    val exprSql = """
                        SELECT DISTINCT t.expression, t.dict_id
                        FROM dict_terms t
                        JOIN dictionaries d ON d.id = t.dict_id
                        WHERE d.enabled = 1 AND d.storage_version = 0 AND t.expression IN ($ph)
                    """.trimIndent()
                    d.query(exprSql, candidates) { c ->
                        val k = c.getString(0) ?: ""
                        val did = c.getString(1) ?: ""
                        if (k.isNotEmpty() && did.isNotEmpty()) {
                            dictsByCand.getOrPut(k) { HashSet() }.add(did)
                        }
                        Unit
                    }
                    val readSql = """
                        SELECT DISTINCT t.reading, t.dict_id
                        FROM dict_terms t
                        JOIN dictionaries d ON d.id = t.dict_id
                        WHERE d.enabled = 1 AND d.storage_version = 0 AND t.reading IN ($ph)
                    """.trimIndent()
                    d.query(readSql, candidates) { c ->
                        val k = c.getString(0) ?: ""
                        val did = c.getString(1) ?: ""
                        if (k.isNotEmpty() && did.isNotEmpty()) {
                            dictsByCand.getOrPut(k) { HashSet() }.add(did)
                        }
                        Unit
                    }
                }
            }

            val hitCands = candidates.filter { (dictsByCand[it]?.size ?: 0) >= 1 }
            if (hitCands.isEmpty()) break
            val multiDictCands = hitCands.filter { (dictsByCand[it]?.size ?: 0) >= 2 }
            val evalCands = if (multiDictCands.isNotEmpty()) multiDictCands else hitCands

            var bestCand: String? = null
            var bestSuffixTokens: List<DictTokenInfoDto> = emptyList()
            var bestScore = Int.MIN_VALUE

            for (cand in evalCands) {
                val suffixStart = start + cand.length
                val suffix = q.substring(suffixStart)
                val suffixTokens = if (suffix.isEmpty()) emptyList() else JapaneseAnalyzer.tokenizeJapaneseSentence(suffix)
                if (suffixTokens.isNotEmpty() && isSuspiciousKanaToken(suffixTokens[0], 0, null)) {
                    continue
                }
                val dictCount = dictsByCand[cand]?.size ?: 0
                val suffixStartsWithParticle = suffixTokens.firstOrNull()?.pos?.startsWith("助詞") == true
                val suffixHasSuspicious = suffixTokens.indices.any { idx ->
                    isSuspiciousKanaToken(suffixTokens[idx], idx, suffixTokens.getOrNull(idx - 1))
                }
                val score = (if (!suffixHasSuspicious) 200 else 0) +
                    (if (suffixStartsWithParticle) 100 else 0) +
                    dictCount.coerceAtMost(20) * 5 - cand.length
                if (score > bestScore) {
                    bestScore = score
                    bestCand = cand
                    bestSuffixTokens = suffixTokens
                }
            }

            if (bestCand == null) break
            val suffixOffset = start + bestCand.length
            val merged = ArrayList<DictTokenInfoDto>(badIdx + 1 + bestSuffixTokens.size)
            merged.addAll(tokens.subList(0, badIdx))
            merged.add(
                DictTokenInfoDto(
                    surface = bestCand,
                    basicForm = bestCand,
                    reading = JapaneseAnalyzer.toHiragana(bestCand),
                    pos = "辞書",
                    start = start,
                    end = suffixOffset
                )
            )
            for (st in bestSuffixTokens) {
                merged.add(st.copy(start = st.start + suffixOffset, end = st.end + suffixOffset))
            }
            tokens = merged
        }
        return tokens
    }

    fun lookupDictionary(query: String, offsetRaw: Int = 0): JsonObject =
        lookupDictionary(query, offsetRaw, DictLookupOptions())

    fun lookupDictionary(query: String, offsetRaw: Int, options: DictLookupOptions): JsonObject {
        val q = query.trim()
        if (q.isEmpty()) {
            return JsonObject().apply {
                addProperty("query", "")
                addProperty("offset", 0)
                add("tokens", JsonArray())
                add("entries", JsonArray())
                add("kanji", JsonArray())
            }
        }

        val safeOffset = offsetRaw.coerceIn(0, (q.length - 1).coerceAtLeast(0))
        val scanLen = options.scanLength.coerceIn(1, 32)

        val enabledDicts = loadEnabledDictInfos()

        // Kuromoji is used ONLY for the UI token strip, never injected into lookup candidates.
        // Repair broken hiragana splits (e.g. あ | だに | なる -> あだ | に | なる) via enabled dicts.
        val rawTokens = JapaneseAnalyzer.tokenizeJapaneseSentence(q)
        val tokens = refineTokensWithDictionary(q, rawTokens, enabledDicts)
        val activeTokenIdx = tokens.indexOfFirst { safeOffset >= it.start && safeOffset < it.end }
        val activeToken = tokens.getOrNull(activeTokenIdx)

        // Stage 1: Generate candidate scan slices
        val scanWindowEnd = (safeOffset + scanLen).coerceAtMost(q.length)
        val scanWindow = q.substring(safeOffset, scanWindowEnd)
        val slices = ArrayList<ScanSlice>(scanLen + 12)

        for (len in scanWindow.length downTo 1) {
            val sub = scanWindow.substring(0, len)
            if (sub.isBlank()) continue
            val nextCp = if (safeOffset + len < q.length) q.codePointAt(safeOffset + len) else 0
            if (nextCp != 0 && isNonInitialCombiningKana(nextCp)) continue
            slices.add(ScanSlice(sub, safeOffset, safeOffset + len, true, nextCp))
        }

        if (!options.standaloneQuery && safeOffset > 0) {
            val coveringRuby = options.rubyReadings
                .firstOrNull { safeOffset >= it.start && safeOffset < it.end }
            val coveringRubyStart = if (coveringRuby != null && (coveringRuby.end - coveringRuby.start) >= 2) {
                coveringRuby.start
            } else 0

            var tokenStart = activeToken?.start ?: 0
            if (activeToken != null &&
                activeToken.surface.length == 1 &&
                !activeToken.pos.startsWith("助詞") &&
                !activeToken.pos.startsWith("記号") &&
                activeTokenIdx > 0
            ) {
                val prev = tokens[activeTokenIdx - 1]
                val prevIsContentWord = prev.end == activeToken.start &&
                    prev.surface.isNotBlank() &&
                    !prev.pos.startsWith("助詞") &&
                    !prev.pos.startsWith("記号") &&
                    !prev.pos.startsWith("接続詞") &&
                    !prev.pos.startsWith("フィラー") &&
                    !prev.pos.startsWith("感動詞") &&
                    !prev.pos.startsWith("助動詞") &&
                    !(prev.surface.length == 1 && prev.surface[0] in "のがをにはでとへもやか")
                if (prevIsContentWord) {
                    tokenStart = prev.start
                }
            }

            val minBackStart = maxOf((safeOffset - 6).coerceAtLeast(0), tokenStart, coveringRubyStart)
            for (s in (safeOffset - 1) downTo minBackStart) {
                if (BOUNDARY_REGEX.matches(q[s].toString())) break
                val ch = q[s]
                if (ch in "のがをにはでとへもやか" && s + 1 < q.length && JapaneseAnalyzer.hasKanji(q[s + 1].toString())) {
                    break
                }
                val maxLen = (q.length - s).coerceAtMost(scanLen)
                for (len in maxLen downTo (safeOffset - s + 1)) {
                    val sub = q.substring(s, s + len)
                    if (BOUNDARY_REGEX.matches(sub.last().toString())) continue
                    val nextCp = if (s + len < q.length) q.codePointAt(s + len) else 0
                    if (nextCp != 0 && isNonInitialCombiningKana(nextCp)) continue
                    slices.add(ScanSlice(sub, s, s + len, false, nextCp))
                }
            }
        }

        // Stage 2: Japanese text preprocessing + Yomitan/Fushi deinflection
        val invocations = ArrayList<CandidateInvocation>(slices.size * 8)
        val allLookupKeys = LinkedHashSet<String>()
        val mixedTexts = LinkedHashSet<String>()

        for (slice in slices) {
            val variants = JapaneseTextProcessor.process(slice.text, slice.nextChar)
            for (variant in variants) {
                val deinflections = JapaneseDeinflector.deinflect(variant.text)
                for (d in deinflections) {
                    if (!JapaneseTextProcessor.rewriteAllowed(variant, d.text)) continue
                    invocations.add(CandidateInvocation(slice, variant, d))
                    allLookupKeys.add(d.text)
                    if (MixedOrthographyMatcher.isMixed(d.text)) {
                        mixedTexts.add(d.text)
                    }
                }
            }
        }

        val glossaryCache = HashMap<TermRowKey, JsonArray>()
        val headwordMap = LinkedHashMap<HeadwordKey, HeadwordBucket>()
        val redirectTargets = ArrayList<RedirectTarget>()
        val enabledFreqDictIds = ArrayList<String>()

        // Refresh wildcard flag cache for enabled term dicts
        for (info in enabledDicts) {
            if (info.termCount > 0 && !dictRulesWildcardCache.containsKey(info.id)) {
                val hasRules = if (info.isStandalone) {
                    dictPool.withDictDb(info.id) { dd ->
                        dd.query("SELECT 1 FROM terms WHERE rules != '' LIMIT 1") { 1 }.isNotEmpty()
                    } ?: false
                } else {
                    localDb.withDb { d ->
                        d.query(
                            "SELECT 1 FROM dict_terms WHERE dict_id = ? AND rules != '' LIMIT 1",
                            listOf(info.id)
                        ) { 1 }.isNotEmpty()
                    }
                }
                dictRulesWildcardCache[info.id] = !hasRules
            }
            if (info.metaCount > 0 && info.termCount == 0 && !Regex("NHK|アクセント|大辞林|三省堂|新明解|pitch", RegexOption.IGNORE_CASE).containsMatchIn(info.title)) {
                enabledFreqDictIds.add(info.id)
            }
        }

        // Stage 3: Indexed SQLite batch fetch (expression & reading separately, NO LENGTH LIMIT bias)
        val rowsByKey = HashMap<String, MutableList<RawTermRow>>(allLookupKeys.size * 2)
        val fetchedRows = fetchTermRowsByKeys(enabledDicts, allLookupKeys, byExpr = true, byReading = true)
        for (r in fetchedRows) {
            rowsByKey.getOrPut(r.expr) { mutableListOf() }.add(r)
            if (r.reading.isNotEmpty() && r.reading != r.expr) {
                rowsByKey.getOrPut(r.reading) { mutableListOf() }.add(r)
            }
        }

        // Stage 4: Mixed orthography (kanji+kana) batched lookup
        val mixedCandidatesByText = HashMap<String, List<String>>()
        val mixedRowsByReading = HashMap<String, MutableList<RawTermRow>>()
        if (mixedTexts.isNotEmpty()) {
            val kanjiRuns = LinkedHashSet<String>()
            for (mt in mixedTexts) {
                kanjiRuns.addAll(MixedOrthographyMatcher.extractKanjiRuns(mt))
            }
            if (kanjiRuns.isNotEmpty()) {
                val runRows = fetchTermRowsByKeys(enabledDicts, kanjiRuns, byExpr = true, byReading = false)
                val votesByRun = HashMap<String, MutableMap<String, Int>>()
                for (r in runRows) {
                    if (r.reading.isEmpty()) continue
                    val hira = MixedOrthographyMatcher.toHiragana(r.reading)
                    val votes = votesByRun.getOrPut(r.expr) { mutableMapOf() }
                    votes[hira] = (votes[hira] ?: 0) + 1
                }
                val runReadingsCache = HashMap<String, List<String>>()
                for ((run, votes) in votesByRun) {
                    runReadingsCache[run] = votes.entries.sortedByDescending { it.value }.map { it.key }
                }
                val allMixedReadings = LinkedHashSet<String>()
                for (mt in mixedTexts) {
                    val cands = MixedOrthographyMatcher.readingCandidates(mt) { run ->
                        runReadingsCache[run].orEmpty()
                    }
                    if (cands.isNotEmpty()) {
                        mixedCandidatesByText[mt] = cands
                        allMixedReadings.addAll(cands)
                    }
                }
                if (allMixedReadings.isNotEmpty()) {
                    val mixedFetched = fetchTermRowsByKeys(enabledDicts, allMixedReadings, byExpr = false, byReading = true)
                    for (r in mixedFetched) {
                        mixedRowsByReading.getOrPut(r.reading) { mutableListOf() }.add(r)
                    }
                }
            }
        }

        fun mergeIntoHeadwordMap(
            rows: List<RawTermRow>,
            deinflectedText: String,
            trace: List<String>,
            slice: ScanSlice,
            variant: TextVariant,
            unlabeledRedirect: Int
        ) {
            if (rows.isEmpty()) return
            val grouped = LinkedHashMap<HeadwordKey, MutableList<RawTermRow>>()
            for (r in rows) {
                val normReading = r.reading.ifEmpty { r.expr }
                grouped.getOrPut(HeadwordKey(r.expr, normReading)) { mutableListOf() }.add(r)
            }
            for ((key, groupRows) in grouped) {
                val existing = headwordMap[key]
                if (existing == null) {
                    val bucket = HeadwordBucket(
                        expression = key.expression,
                        reading = key.reading,
                        matchedText = slice.text,
                        matchedLength = slice.text.length,
                        start = slice.start,
                        end = slice.end,
                        isExactStart = slice.isExactStart,
                        deinflected = deinflectedText,
                        trace = trace,
                        preprocessorSteps = variant.steps,
                        unlabeledRedirect = unlabeledRedirect
                    )
                    groupRows.forEach { bucket.addRow(it) }
                    headwordMap[key] = bucket
                } else {
                    val newChain = trace.size + unlabeledRedirect
                    val oldChain = existing.chainLength
                    val incomingBeats = when {
                        slice.isExactStart && existing.isExactStart &&
                            kansaiShortMatchWins(
                                scanWindow,
                                slice.end - safeOffset,
                                trace,
                                existing.end - safeOffset,
                                existing.trace
                            ) -> true
                        slice.isExactStart && existing.isExactStart &&
                            kansaiShortMatchWins(
                                scanWindow,
                                existing.end - safeOffset,
                                existing.trace,
                                slice.end - safeOffset,
                                trace
                            ) -> false
                        slice.text.length != existing.matchedLength -> slice.text.length > existing.matchedLength
                        slice.isExactStart != existing.isExactStart -> slice.isExactStart
                        newChain != oldChain || variant.steps != existing.preprocessorSteps ->
                            moreDirect(newChain, variant.steps, oldChain, existing.preprocessorSteps)
                        else -> false
                    }
                    if (incomingBeats) {
                        existing.matchedText = slice.text
                        existing.matchedLength = slice.text.length
                        existing.start = slice.start
                        existing.end = slice.end
                        existing.isExactStart = slice.isExactStart
                        existing.deinflected = deinflectedText
                        existing.trace = trace
                        existing.preprocessorSteps = variant.steps
                        existing.unlabeledRedirect = unlabeledRedirect
                    }
                    groupRows.forEach { existing.addRow(it) }
                }
            }
        }

        fun filterRedirectsAndCollect(
            rows: List<RawTermRow>,
            inv: CandidateInvocation,
            follow: Boolean
        ): List<RawTermRow> {
            if (rows.isEmpty()) return emptyList()
            val kept = ArrayList<RawTermRow>(rows.size)
            val parsedRedirects = HashMap<TermRowKey, List<GlossaryRedirect>>()
            val nonRedirectDictsByKey = HashMap<HeadwordKey, MutableSet<String>>()

            for (r in rows) {
                val hKey = HeadwordKey(r.expr, r.reading.ifEmpty { r.expr })
                if (RedirectGlossaryResolver.mayBeSmallRedirectBlob(r.glossJson)) {
                    val gloss = parseGlossaryCached(r, glossaryCache)
                    val redirects = RedirectGlossaryResolver.parseRedirects(gloss)
                    if (redirects != null) {
                        parsedRedirects[TermRowKey(r.dictId, r.id)] = redirects
                        continue
                    }
                }
                kept.add(r)
                nonRedirectDictsByKey.getOrPut(hKey) { HashSet() }.add(r.dictId)
            }

            if (follow && parsedRedirects.isNotEmpty()) {
                for (r in rows) {
                    val redirects = parsedRedirects[TermRowKey(r.dictId, r.id)] ?: continue
                    val hKey = HeadwordKey(r.expr, r.reading.ifEmpty { r.expr })
                    val hasDefInSameDict = nonRedirectDictsByKey[hKey]?.contains(r.dictId) == true
                    if (inv.deinflection.trace.isNotEmpty() && hasDefInSameDict) continue
                    for (redir in redirects) {
                        if (redir.formOf == r.expr) continue
                        if (inv.deinflection.trace.isNotEmpty() && redir.rules.any { JapaneseDeinflector.isInflectionLabel(it) }) continue
                        val chained = if (redir.rules.isEmpty()) {
                            inv.deinflection.trace
                        } else {
                            inv.deinflection.trace + redir.rules
                        }
                        redirectTargets.add(
                            RedirectTarget(
                                formOf = redir.formOf,
                                trace = chained,
                                unlabeled = redir.rules.isEmpty(),
                                sourceDictId = r.dictId,
                                sourceRules = r.rules,
                                slice = inv.slice,
                                variant = inv.variant
                            )
                        )
                    }
                }
            }
            return kept
        }

        // Stage 5: Apply per-row POS filtering, redirect handling, and headword merge
        for (inv in invocations) {
            val directRows = rowsByKey[inv.deinflection.text]
            if (!directRows.isNullOrEmpty()) {
                val posPassed = directRows.filter { r ->
                    JapaneseDeinflector.rowMatchesPos(
                        r.rules,
                        inv.deinflection.conditions,
                        dictRulesWildcardCache[r.dictId] == true
                    )
                }
                val kept = filterRedirectsAndCollect(posPassed, inv, follow = true)
                mergeIntoHeadwordMap(kept, inv.deinflection.text, inv.deinflection.trace, inv.slice, inv.variant, 0)
            }

            val mixedCands = mixedCandidatesByText[inv.deinflection.text]
            if (!mixedCands.isNullOrEmpty()) {
                val mixedMatched = ArrayList<RawTermRow>()
                for (cand in mixedCands) {
                    val cRows = mixedRowsByReading[cand] ?: continue
                    for (r in cRows) {
                        if (!MixedOrthographyMatcher.matchesMixedOrthography(inv.deinflection.text, r.expr, r.reading)) continue
                        if (!JapaneseDeinflector.rowMatchesPos(r.rules, inv.deinflection.conditions, dictRulesWildcardCache[r.dictId] == true)) continue
                        mixedMatched.add(r)
                    }
                }
                if (mixedMatched.isNotEmpty()) {
                    val kept = filterRedirectsAndCollect(mixedMatched, inv, follow = true)
                    mergeIntoHeadwordMap(kept, inv.deinflection.text, inv.deinflection.trace, inv.slice, inv.variant, 0)
                }
            }
        }

        // 1-hop redirect follow with landing check (BUG-6172)
        if (redirectTargets.isNotEmpty()) {
            val targetKeys = redirectTargets.mapTo(LinkedHashSet()) { it.formOf }
            val targetRowsAll = fetchTermRowsByKeys(enabledDicts, targetKeys, byExpr = true, byReading = true)
            val targetRowsByKey = HashMap<String, MutableList<RawTermRow>>()
            for (r in targetRowsAll) {
                targetRowsByKey.getOrPut(r.expr) { mutableListOf() }.add(r)
                if (r.reading.isNotEmpty() && r.reading != r.expr) {
                    targetRowsByKey.getOrPut(r.reading) { mutableListOf() }.add(r)
                }
            }

            val seenFollow = HashSet<String>()
            for (target in redirectTargets) {
                val fKey = "${target.formOf}|${target.slice.start}|${target.slice.end}|${target.trace.size}|${target.unlabeled}"
                if (!seenFollow.add(fKey)) continue
                val tRows = targetRowsByKey[target.formOf] ?: continue

                // Check redirect lands in source dict
                val sourcePos = JapaneseDeinflector.explicitRules(target.sourceRules)
                var anyRow = false
                var samePosRow = false
                var samePosLemma = false
                var anyLemma = false
                val kept = ArrayList<RawTermRow>(tRows.size)
                for (r in tRows) {
                    val isRedir = RedirectGlossaryResolver.mayBeSmallRedirectBlob(r.glossJson) &&
                        RedirectGlossaryResolver.parseRedirects(parseGlossaryCached(r, glossaryCache)) != null
                    if (r.dictId == target.sourceDictId) {
                        val posMatch = sourcePos.isNotEmpty() && JapaneseDeinflector.rowsSharePos(sourcePos, r.rules)
                        anyRow = true
                        samePosRow = samePosRow || posMatch
                        samePosLemma = samePosLemma || (posMatch && !isRedir)
                        anyLemma = anyLemma || !isRedir
                    }
                    if (!isRedir) kept.add(r)
                }
                val lands = if (!anyRow) true else if (samePosRow) samePosLemma else anyLemma
                if (!lands || kept.isEmpty()) continue

                mergeIntoHeadwordMap(
                    kept,
                    target.formOf,
                    target.trace,
                    target.slice,
                    target.variant,
                    if (target.unlabeled) 1 else 0
                )
            }
        }

        // Stage 6: Ruby agreement + Frequency enrichment (BEFORE sorting & truncation)
        if (options.rubyReadings.isNotEmpty()) {
            for (hw in headwordMap.values) {
                val shifted = options.rubyReadings.mapNotNull { sp ->
                    val s = sp.start - hw.start
                    val e = sp.end - hw.start
                    if (e <= 0 || s >= hw.matchedLength) null
                    else RubyReadingSpan(s.coerceAtLeast(0), e.coerceAtMost(hw.matchedLength), sp.reading)
                }
                if (shifted.isNotEmpty()) {
                    hw.rubyAgreement = RubyReadingMatcher(shifted).agreement(hw.matchedText, hw.expression, hw.reading)
                }
            }
        }

        val allExprs = headwordMap.values.mapTo(LinkedHashSet()) { it.expression }
        if (allExprs.isNotEmpty() && options.frequencyMode != "disabled") {
            val freqByExpr = HashMap<String, MutableList<Pair<Int, FreqMetaItem>>>()
            val standaloneMetaDicts = enabledDicts.filter { it.isStandalone && it.metaCount > 0 }
            val hasLegacyMetaDicts = enabledDicts.any { !it.isStandalone && it.metaCount > 0 }

            fun collectFreqRow(dictPriority: Int, dictId: String, dictTitle: String, expr: String, dataJson: String) {
                val parsed: JsonElement = try {
                    JsonParser.parseString(dataJson)
                } catch (_: Throwable) {
                    return
                }
                var reading = ""
                var numVal: Int? = null
                var dispVal = ""
                if (parsed.isJsonPrimitive && parsed.asJsonPrimitive.isNumber) {
                    numVal = parsed.asInt
                    dispVal = numVal.toString()
                } else if (parsed.isJsonObject) {
                    val obj = parsed.asJsonObject
                    reading = obj.get("reading")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString ?: ""
                    val inner = obj.getAsJsonObject("frequency") ?: obj
                    if (inner.has("value") && inner.get("value").isJsonPrimitive && inner.get("value").asJsonPrimitive.isNumber) {
                        numVal = inner.get("value").asInt
                    }
                    dispVal = when {
                        inner.has("displayValue") && !inner.get("displayValue").isJsonNull -> inner.get("displayValue").asString
                        numVal != null -> numVal.toString()
                        else -> ""
                    }
                }
                if (dispVal.isNotEmpty() || numVal != null) {
                    freqByExpr.getOrPut(expr) { mutableListOf() }.add(
                        dictPriority to FreqMetaItem(dictId, dictTitle, reading, numVal, dispVal)
                    )
                }
            }

            val exprChunks = allExprs.chunked(400)
            for (info in standaloneMetaDicts) {
                dictPool.withDictDb(info.id) { dd ->
                    for (chunk in exprChunks) {
                        val ph = chunk.joinToString(",") { "?" }
                        dd.query(
                            "SELECT expression, data_json FROM meta WHERE mode = 'freq' AND expression IN ($ph)",
                            chunk
                        ) { c ->
                            collectFreqRow(info.priority, info.id, info.title, c.getString(0) ?: "", c.getString(1) ?: "{}")
                            Unit
                        }
                    }
                }
            }
            if (hasLegacyMetaDicts) {
                localDb.withDb { d ->
                    for (chunk in exprChunks) {
                        val ph = chunk.joinToString(",") { "?" }
                        val sql = """
                            SELECT d.priority, m.dict_id, d.title AS dict_title, m.expression, m.data_json
                            FROM dict_meta m
                            JOIN dictionaries d ON d.id = m.dict_id
                            WHERE d.enabled = 1 AND d.storage_version = 0 AND m.mode = 'freq' AND m.expression IN ($ph)
                            ORDER BY d.priority ASC
                        """.trimIndent()
                        d.query(sql, chunk) { c ->
                            collectFreqRow(c.getInt(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getString(3) ?: "", c.getString(4) ?: "{}")
                            Unit
                        }
                    }
                }
            }

            for (hw in headwordMap.values) {
                val items = freqByExpr[hw.expression]?.sortedBy { it.first }?.map { it.second } ?: continue
                val seenF = HashSet<String>()
                for (it in items) {
                    val rdOk = it.reading.isEmpty() ||
                        it.reading == hw.reading ||
                        (hw.expression == hw.reading && it.reading == hw.expression)
                    if (!rdOk) continue
                    val fk = "${it.dictId}|${it.displayValue}"
                    if (seenF.add(fk)) {
                        hw.frequencies.add(JsonObject().apply {
                            addProperty("dictId", it.dictId)
                            addProperty("dictTitle", it.dictTitle)
                            addProperty("displayValue", it.displayValue)
                            if (it.value != null) addProperty("value", it.value)
                        })
                    }
                    val v = it.value
                    if (v != null && v > 0) {
                        val curMin = hw.freqMinByDict[it.dictId]
                        if (curMin == null || v < curMin) hw.freqMinByDict[it.dictId] = v
                    }
                }
                if (hw.freqMinByDict.isNotEmpty()) {
                    var sumRecip = 0.0
                    for (v in hw.freqMinByDict.values) {
                        sumRecip += 1.0 / v.toDouble()
                    }
                    if (sumRecip > 0.0) {
                        hw.harmonicMean = hw.freqMinByDict.size.toDouble() / sumRecip
                    }
                }
            }
        }

        // Stage 7: Standalone 1-char kana noise suppression & Fushi total-order sorting
        // Keep multi-char prefix matches (e.g. あだ inside あだになる) and 1-char kanji words.
        var candidates = headwordMap.values.toList()
        if (options.standaloneQuery && safeOffset == 0) {
            val hasMultiCharMatch = candidates.any { it.matchedLength >= 2 }
            if (hasMultiCharMatch) {
                candidates = candidates.filter {
                    it.matchedLength >= 2 || JapaneseAnalyzer.hasKanji(it.matchedText)
                }
            }
        }

        val primaryRd = options.primaryReading?.takeIf { it.isNotBlank() }
        val freqMode = options.frequencyMode
        val singleFreqDictId = options.frequencyDictId

        // Predicate + question particle か collision guard (e.g. 見えるか？ -> 見える before rare 見えるか/見える化)
        val nextTokAfterActive = if (activeToken != null) tokens.getOrNull(activeTokenIdx + 1) else null
        val isPredicatePlusKa = activeToken != null &&
            nextTokAfterActive != null &&
            nextTokAfterActive.start == activeToken.end &&
            nextTokAfterActive.surface == "か" &&
            nextTokAfterActive.pos.startsWith("助詞") &&
            (activeToken.pos.startsWith("動詞") || activeToken.pos.startsWith("形容詞"))
        val predicateBestHarmonic = if (isPredicatePlusKa) {
            val tok = activeToken!!
            candidates
                .filter { it.start == tok.start && it.end == tok.end }
                .minOfOrNull { it.harmonicMean }
        } else null
        val hasActivePredicateHit = isPredicatePlusKa &&
            candidates.any { it.start == activeToken!!.start && it.end == activeToken.end }
        fun isDemotedPredicateKaCollision(hw: HeadwordBucket): Boolean {
            if (!hasActivePredicateHit) return false
            val tok = activeToken ?: return false
            val nextTok = nextTokAfterActive ?: return false
            if (hw.start != tok.start || hw.end != nextTok.end) return false
            if (!hw.matchedText.endsWith("か")) return false
            val h = hw.harmonicMean
            val predFreq = predicateBestHarmonic ?: Double.POSITIVE_INFINITY
            return !h.isFinite() || h > 20_000.0 || (predFreq.isFinite() && h > predFreq * 20.0)
        }

        val sortedHeadwords = candidates.sortedWith { a, b ->
            if (primaryRd != null) {
                val pa = a.reading == primaryRd
                val pb = b.reading == primaryRd
                if (pa != pb) return@sortedWith if (pa) -1 else 1
            }
            if (!options.standaloneQuery && activeToken != null) {
                val crossA = a.start > activeToken.start && a.end > activeToken.end
                val crossB = b.start > activeToken.start && b.end > activeToken.end
                if (crossA != crossB) return@sortedWith if (crossA) 1 else -1
            }
            if (hasActivePredicateHit) {
                val kaA = isDemotedPredicateKaCollision(a)
                val kaB = isDemotedPredicateKaCollision(b)
                if (kaA != kaB) return@sortedWith if (kaA) 1 else -1
            }
            if (a.matchedLength != b.matchedLength) return@sortedWith b.matchedLength.compareTo(a.matchedLength)
            if (!options.standaloneQuery && activeToken != null) {
                val tokA = a.start == activeToken.start && a.end == activeToken.end
                val tokB = b.start == activeToken.start && b.end == activeToken.end
                if (tokA != tokB) return@sortedWith if (tokA) -1 else 1
            }
            if (a.isExactStart != b.isExactStart) return@sortedWith if (a.isExactStart) -1 else 1
            if (a.rubyAgreement != b.rubyAgreement) return@sortedWith b.rubyAgreement.compareTo(a.rubyAgreement)

            val chainA = a.chainLength
            val chainB = b.chainLength
            if (chainA != chainB) return@sortedWith chainA.compareTo(chainB)
            if (a.preprocessorSteps != b.preprocessorSteps) return@sortedWith a.preprocessorSteps.compareTo(b.preprocessorSteps)

            val exactExprA = a.expression == a.deinflected
            val exactExprB = b.expression == b.deinflected
            if (exactExprA != exactExprB) return@sortedWith if (exactExprA) -1 else 1

            when (freqMode) {
                "harmonic" -> {
                    val fa = a.harmonicMean
                    val fb = b.harmonicMean
                    if (fa != fb) return@sortedWith fa.compareTo(fb)
                }
                "auto" -> {
                    for (fid in enabledFreqDictIds) {
                        val va = a.freqMinByDict[fid] ?: Int.MAX_VALUE
                        val vb = b.freqMinByDict[fid] ?: Int.MAX_VALUE
                        if (va != vb) return@sortedWith va.compareTo(vb)
                    }
                }
                "single" -> {
                    if (singleFreqDictId.isNotBlank()) {
                        val va = a.freqMinByDict[singleFreqDictId] ?: Int.MAX_VALUE
                        val vb = b.freqMinByDict[singleFreqDictId] ?: Int.MAX_VALUE
                        if (va != vb) return@sortedWith va.compareTo(vb)
                    }
                }
            }

            if (a.maxScore != b.maxScore) return@sortedWith b.maxScore.compareTo(a.maxScore)

            val selfRdA = a.expression == a.reading
            val selfRdB = b.expression == b.reading
            if (selfRdA != selfRdB) return@sortedWith if (selfRdA) -1 else 1

            if (a.bestDictPriority != b.bestDictPriority) return@sortedWith a.bestDictPriority.compareTo(b.bestDictPriority)

            val exprCmp = a.expression.compareTo(b.expression)
            if (exprCmp != 0) return@sortedWith exprCmp
            a.reading.compareTo(b.reading)
        }

        val winningHeadwords = sortedHeadwords.take(options.maxHeadwords.coerceIn(1, 60))

        // Stage 8: Lazy pitch enrichment, lazy blob decompression, and kanji info ONLY for winning headwords
        val outEntries = JsonArray()
        if (winningHeadwords.isNotEmpty()) {
            val winExprs = winningHeadwords.mapTo(LinkedHashSet()) { it.expression }
            val pitchByExpr = HashMap<String, MutableList<Pair<Int, JsonObject>>>()
            val standaloneMetaDicts = enabledDicts.filter { it.isStandalone && it.metaCount > 0 }
            val hasLegacyMetaDicts = enabledDicts.any { !it.isStandalone && it.metaCount > 0 }

            fun collectPitchRow(dictPriority: Int, dictId: String, dictTitle: String, expr: String, dataJson: String) {
                val parsed: JsonElement = try {
                    JsonParser.parseString(dataJson)
                } catch (_: Throwable) {
                    return
                }
                if (parsed.isJsonObject) {
                    val obj = parsed.asJsonObject
                    val reading = obj.get("reading")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString ?: ""
                    val pitches = obj.getAsJsonArray("pitches") ?: return
                    val list = pitchByExpr.getOrPut(expr) { mutableListOf() }
                    for (pe in pitches) {
                        if (!pe.isJsonObject) continue
                        val po = pe.asJsonObject
                        list.add(dictPriority to JsonObject().apply {
                            addProperty("dictId", dictId)
                            addProperty("dictTitle", dictTitle)
                            addProperty("reading", reading)
                            addProperty("position", po.get("position")?.asInt ?: 0)
                            po.get("nasal")?.takeIf { it.isJsonArray }?.let { add("nasal", it.deepCopy()) }
                            po.get("devoice")?.takeIf { it.isJsonArray }?.let { add("devoice", it.deepCopy()) }
                        })
                    }
                }
            }

            val winChunks = winExprs.chunked(400)
            for (info in standaloneMetaDicts) {
                dictPool.withDictDb(info.id) { dd ->
                    for (chunk in winChunks) {
                        val mp = chunk.joinToString(",") { "?" }
                        dd.query(
                            "SELECT expression, data_json FROM meta WHERE mode = 'pitch' AND expression IN ($mp)",
                            chunk
                        ) { c ->
                            collectPitchRow(info.priority, info.id, info.title, c.getString(0) ?: "", c.getString(1) ?: "{}")
                            Unit
                        }
                    }
                }
            }
            if (hasLegacyMetaDicts) {
                localDb.withDb { d ->
                    for (chunk in winChunks) {
                        val mp = chunk.joinToString(",") { "?" }
                        val metaSql = """
                            SELECT d.priority, m.dict_id, d.title AS dict_title, m.expression, m.data_json
                            FROM dict_meta m
                            JOIN dictionaries d ON d.id = m.dict_id
                            WHERE d.enabled = 1 AND d.storage_version = 0 AND m.mode = 'pitch' AND m.expression IN ($mp)
                            ORDER BY d.priority ASC
                        """.trimIndent()
                        d.query(metaSql, chunk) { c ->
                            collectPitchRow(c.getInt(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getString(3) ?: "", c.getString(4) ?: "{}")
                            Unit
                        }
                    }
                }
            }

            for (hw in winningHeadwords) {
                val pArr = JsonArray()
                val seenP = HashSet<String>()
                for (p in pitchByExpr[hw.expression]?.sortedBy { it.first }?.map { it.second }.orEmpty()) {
                    val pr = p.get("reading")?.asString ?: ""
                    if (pr.isNotEmpty() && pr != hw.reading) continue
                    val pk = "${p.get("dictId")?.asString}|${p.get("position")?.asInt}"
                    if (seenP.add(pk)) pArr.add(p)
                }
                val fArr = JsonArray().apply { hw.frequencies.forEach { add(it) } }
                val traceLabels = JapaneseDeinflector.formatTraceLabels(hw.trace)
                val traceArr = JsonArray().apply { traceLabels.forEach { add(it) } }

                hw.rows.sortWith(compareBy<RawTermRow>({ it.dictPriority }, { -it.score }, { it.sequence }, { it.id }))
                for (r in hw.rows) {
                    val glossary = parseGlossaryCached(r, glossaryCache)
                    outEntries.add(JsonObject().apply {
                        addProperty("dictId", r.dictId)
                        addProperty("dictTitle", r.dictTitle)
                        addProperty("dictPriority", r.dictPriority)
                        addProperty("expression", hw.expression)
                        addProperty("reading", hw.reading)
                        add("definitionTags", splitTags(r.defTags))
                        add("termTags", splitTags(r.termTags))
                        add("rules", splitTags(r.rules))
                        addProperty("score", r.score)
                        addProperty("sequence", r.sequence)
                        add("glossary", glossary)
                        add("deinflectReasons", traceArr.deepCopy())
                        addProperty("matchedText", hw.matchedText)
                        addProperty("matchedLength", hw.matchedLength)
                        add("pitches", pArr.deepCopy())
                        add("frequencies", fArr.deepCopy())
                    })
                }
            }
        }

        val topHw = winningHeadwords.firstOrNull()
        val kanjiSource = topHw?.matchedText ?: scanWindow.take(6)
        val kanjiChars = kanjiSource.toCharArray()
            .map { it.toString() }
            .filter { JapaneseAnalyzer.hasKanji(it) }
            .distinct()
            .take(6)
        val kanjiArr = JsonArray()
        if (kanjiChars.isNotEmpty()) {
            val kp = kanjiChars.joinToString(",") { "?" }
            val kanjiRows = ArrayList<Pair<Int, JsonObject>>()
            val standaloneKanjiDicts = enabledDicts.filter { it.isStandalone && it.kanjiCount > 0 }
            val hasLegacyKanjiDicts = enabledDicts.any { !it.isStandalone && it.kanjiCount > 0 }

            for (info in standaloneKanjiDicts) {
                dictPool.withDictDb(info.id) { dd ->
                    dd.query(
                        """SELECT character, onyomi, kunyomi, tags, meanings_json, stats_json
                           FROM kanji WHERE character IN ($kp)""",
                        kanjiChars
                    ) { c ->
                        kanjiRows.add(info.priority to JsonObject().apply {
                            addProperty("dictId", info.id)
                            addProperty("dictTitle", info.title)
                            addProperty("character", c.getString(0) ?: "")
                            add("onyomi", splitTags(c.getString(1) ?: ""))
                            add("kunyomi", splitTags(c.getString(2) ?: ""))
                            add("tags", splitTags(c.getString(3) ?: ""))
                            add("meanings", localDb.safeParseArray(c.getString(4)))
                            add("stats", localDb.safeParseObject(c.getString(5)))
                        })
                        Unit
                    }
                }
            }

            if (hasLegacyKanjiDicts) {
                localDb.withDb { d ->
                    d.query(
                        """SELECT d.priority, k.dict_id, d.title AS dict_title, k.character, k.onyomi, k.kunyomi, k.tags, k.meanings_json, k.stats_json
                           FROM dict_kanji k
                           JOIN dictionaries d ON d.id = k.dict_id
                           WHERE d.enabled = 1 AND d.storage_version = 0 AND k.character IN ($kp)
                           ORDER BY d.priority ASC""",
                        kanjiChars
                    ) { c ->
                        kanjiRows.add(c.getInt(0) to JsonObject().apply {
                            addProperty("dictId", c.getString(1) ?: "")
                            addProperty("dictTitle", c.getString(2) ?: "")
                            addProperty("character", c.getString(3) ?: "")
                            add("onyomi", splitTags(c.getString(4) ?: ""))
                            add("kunyomi", splitTags(c.getString(5) ?: ""))
                            add("tags", splitTags(c.getString(6) ?: ""))
                            add("meanings", localDb.safeParseArray(c.getString(7)))
                            add("stats", localDb.safeParseObject(c.getString(8)))
                        })
                        Unit
                    }
                }
            }

            kanjiRows.sortedBy { it.first }.forEach { kanjiArr.add(it.second) }
        }

        val matchedSpan = topHw?.let {
            JsonObject().apply {
                addProperty("start", it.start)
                addProperty("end", it.end)
                addProperty("text", it.matchedText)
            }
        } ?: activeToken?.let {
            JsonObject().apply {
                addProperty("start", it.start)
                addProperty("end", it.end)
                addProperty("text", it.surface)
            }
        }

        val tokensArr = JsonArray().apply {
            for (t in tokens) {
                add(JsonObject().apply {
                    addProperty("surface", t.surface)
                    addProperty("basicForm", t.basicForm)
                    addProperty("reading", t.reading)
                    addProperty("pos", t.pos)
                    addProperty("start", t.start)
                    addProperty("end", t.end)
                })
            }
        }

        return JsonObject().apply {
            addProperty("query", q)
            addProperty("offset", safeOffset)
            if (matchedSpan != null) add("matchedSpan", matchedSpan)
            add("tokens", tokensArr)
            add("entries", outEntries)
            add("kanji", kanjiArr)
        }
    }

    private fun splitTags(s: String): JsonArray = JsonArray().apply {
        s.split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { add(it) }
    }

    // ==================== Download & Import Jobs ====================

    fun startRecommendedPackDownload(packId: String, githubMirror: String = ""): JsonObject {
        val pack = RECOMMENDED_PACKS.firstOrNull { it.id == packId }
            ?: throw IllegalArgumentException("未知的词典包: $packId")
        val job = createJob(pack.title, pack.id)
        scope.launch {
            try {
                job.addProperty("phase", "resolving")
                job.addProperty("message", "正在解析下载地址…")
                var dlUrl = pack.directUrl
                if (dlUrl == null) {
                    val apiUrl = "https://api.github.com/repos/${pack.repo}/releases/latest"
                    val req = Request.Builder().url(apiUrl).header("Accept", "application/vnd.github+json").build()
                    http.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) error("GitHub API HTTP ${res.code}")
                        val obj = JsonParser.parseString(res.body?.string() ?: "{}").asJsonObject
                        val assets = obj.getAsJsonArray("assets") ?: JsonArray()
                        val re = Regex(pack.assetPattern)
                        for (a in assets) {
                            val ao = a.asJsonObject
                            val name = ao.get("name")?.asString ?: ""
                            if (re.containsMatchIn(name)) {
                                dlUrl = ao.get("browser_download_url")?.asString
                                break
                            }
                        }
                    }
                }
                val finalUrl = dlUrl?.let { u ->
                    if (githubMirror.isNotBlank() && u.contains("github.com")) {
                        "${githubMirror.trimEnd('/')}/$u"
                    } else u
                } ?: error("未找到匹配的词典压缩包")

                job.addProperty("phase", "downloading")
                job.addProperty("message", "正在下载 ${pack.title}…")
                val tmpZip = File(localDb.tmpDir, "${UUID.randomUUID()}.zip")
                val dlReq = Request.Builder().url(finalUrl).header("User-Agent", "Yoiya/1.0").build()
                http.newCall(dlReq).execute().use { res ->
                    if (!res.isSuccessful) error("下载失败 HTTP ${res.code}")
                    val total = res.body?.contentLength() ?: -1L
                    var readTotal = 0L
                    res.body?.byteStream()?.use { input ->
                        FileOutputStream(tmpZip).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                readTotal += n
                                if (total > 0) {
                                    val pct = ((readTotal * 55L) / total).toInt().coerceIn(1, 55)
                                    job.addProperty("progress", pct)
                                }
                            }
                        }
                    }
                }
                importLocalZipFileInternal(tmpZip, "${pack.id}.zip", pack.id, job, deleteAfter = true)
            } catch (err: Throwable) {
                job.addProperty("phase", "error")
                job.addProperty("error", err.message ?: err.toString())
                job.addProperty("message", "失败：${err.message ?: err}")
            }
        }
        return job.deepCopy()
    }

    fun startLocalZipImport(zipFile: File, origName: String, deleteAfter: Boolean = true): JsonObject {
        val job = createJob(origName)
        scope.launch {
            try {
                importLocalZipFileInternal(zipFile, origName, null, job, deleteAfter)
            } catch (err: Throwable) {
                job.addProperty("phase", "error")
                job.addProperty("error", err.message ?: err.toString())
                job.addProperty("message", "导入失败：${err.message ?: err}")
            }
        }
        return job.deepCopy()
    }

    fun startLocalDirectoryImport(dirPath: String): List<JsonObject> {
        val dir = File(dirPath.trim().trim('"'))
        if (!dir.exists() || !dir.isDirectory) {
            throw IllegalArgumentException("目录不存在或无法访问：${dir.path}")
        }
        val zips = dir.listFiles()
            ?.filter { it.isFile && it.name.lowercase().endsWith(".zip") }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        if (zips.isEmpty()) {
            throw IllegalArgumentException("该目录下未找到 .zip / .fushi.zip 词典包")
        }
        return zips.map { f ->
            startLocalZipImport(f, f.name, deleteAfter = false)
        }
    }

    fun importLocalZipBlocking(
        zipFile: File,
        origName: String,
        sourceId: String? = null
    ): JsonObject {
        val job = createJob(origName, sourceId)
        importLocalZipFileInternal(zipFile, origName, sourceId, job, deleteAfter = false)
        if (job.get("phase")?.asString == "error") {
            val msg = job.get("error")?.takeIf { !it.isJsonNull }?.asString
                ?: job.get("message")?.takeIf { !it.isJsonNull }?.asString
                ?: "导入失败"
            error(msg)
        }
        return job.deepCopy()
    }

    private fun importLocalZipFileInternal(
        zipFile: File,
        origName: String,
        sourceId: String?,
        job: JsonObject,
        deleteAfter: Boolean
    ) {
        try {
            // Fast path: precompiled .yydict.zip / legacy .tedict.zip (zero JSON parsing, instant install)
            if (DictPackageCodec.isDictPackage(zipFile)) {
                job.addProperty("phase", "importing")
                job.addProperty("progress", 65)
                job.addProperty("message", "正在快速安装预编译词典包…")
                val imported = DictPackageCodec.importDictPackage(
                    localDb = localDb,
                    dictPool = dictPool,
                    blobReader = blobReader,
                    zipFile = zipFile,
                    sourceIdOverride = sourceId
                )
                invalidateDictCaches()
                job.addProperty("dictId", imported.dictId)
                job.addProperty("title", imported.title)
                job.addProperty("importedTerms", imported.termCount)
                job.addProperty("importedMeta", imported.metaCount)
                job.addProperty("importedKanji", imported.kanjiCount)
                job.addProperty("phase", "done")
                job.addProperty("progress", 100)
                job.addProperty(
                    "message",
                    "已快速安装 ${imported.title}（${imported.termCount} 词条 / ${imported.metaCount} 音调词频 / ${imported.kanjiCount} 汉字）"
                )
                return
            }

            job.addProperty("phase", "extracting")
            job.addProperty("progress", 58)
            job.addProperty("message", "正在解析压缩包…")

            ZipFile(zipFile).use { zf ->
                val entries = zf.entries().toList()
                val isFushi = entries.any { it.name.startsWith("dictionaryResources/") }
                if (isFushi) {
                    importFushiZipEntries(zf, entries, job)
                    return
                }

                val indexEntry = entries.firstOrNull { it.name.endsWith("index.json") }
                    ?: error("压缩包内未找到 Yomitan index.json、.yydict.zip / .tedict.zip 清单或 Fushi dictionaryResources/")
                val idxJson = zf.getInputStream(indexEntry).bufferedReader().use {
                    JsonParser.parseString(it.readText()).asJsonObject
                }
                val title = idxJson.get("title")?.asString ?: origName.removeSuffix(".zip")
                val revision = idxJson.get("revision")?.asString ?: ""
                val dictId = "yom_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                val now = Instant.now().toString()
                val outDir = dictPool.dictDir(dictId).apply { mkdirs() }
                val tmpDbFile = File(localDb.tmpDir, "yom_${dictId}.db")
                val rootPrefix = indexEntry.name.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }

                val cssEntry = entries.firstOrNull { it.name.endsWith("styles.css", ignoreCase = true) }
                if (cssEntry != null) {
                    try {
                        val cssText = zf.getInputStream(cssEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                        if (cssText.isNotBlank()) blobReader.saveDictionaryStyle(dictId, cssText)
                    } catch (_: Throwable) {
                    }
                }

                job.addProperty("phase", "importing")
                job.addProperty("dictId", dictId)
                job.addProperty("title", title)
                job.addProperty("message", "正在导入 $title…")

                val termBanks = entries.filter { it.name.matches(Regex(".*/?term_bank_\\d+\\.json$")) }
                val metaBanks = entries.filter { it.name.matches(Regex(".*/?term_meta_bank_\\d+\\.json$")) }
                val kanjiBanks = entries.filter { it.name.matches(Regex(".*/?kanji_bank_\\d+\\.json$")) }
                val totalBanks = (termBanks.size + metaBanks.size + kanjiBanks.size).coerceAtLeast(1)
                var doneBanks = 0
                var termCount = 0
                var metaCount = 0
                var kanjiCount = 0

                try {
                    for (entry in entries) {
                        if (entry.isDirectory || !entry.name.startsWith(rootPrefix)) continue
                        val rel = entry.name.removePrefix(rootPrefix)
                        if (DictMediaStore.isExtractableYomitanAsset(rel)) {
                            DictMediaStore.extractZipEntryToMedia(zf, entry, outDir, rel)
                        }
                    }
                    dictPool.createAndPopulateDictDb(tmpDbFile) { d ->
                        d.prepare(
                            "INSERT INTO terms (expression, reading, definition_tags, rules, score, glossary_json, sequence, term_tags) VALUES (?,?,?,?,?,?,?,?)"
                        ).use { insTerm ->
                            for (entry in termBanks) {
                                val arr = zf.getInputStream(entry).bufferedReader().use {
                                    JsonParser.parseString(it.readText()).asJsonArray
                                }
                                d.inTransaction {
                                    for (rowEl in arr) {
                                        if (!rowEl.isJsonArray) continue
                                        val row = rowEl.asJsonArray
                                        if (row.size() < 6) continue
                                        insTerm.clearBindings()
                                        insTerm.bindString(1, row.get(0).asString)
                                        insTerm.bindString(2, row.get(1).asString)
                                        insTerm.bindString(3, if (row.get(2).isJsonNull) "" else row.get(2).asString)
                                        insTerm.bindString(4, if (row.get(3).isJsonNull) "" else row.get(3).asString)
                                        insTerm.bindLong(5, if (row.get(4).isJsonNull) 0L else row.get(4).asLong)
                                        insTerm.bindString(6, row.get(5).toString())
                                        insTerm.bindLong(7, if (row.size() > 6 && !row.get(6).isJsonNull) row.get(6).asLong else 0L)
                                        insTerm.bindString(8, if (row.size() > 7 && !row.get(7).isJsonNull) row.get(7).asString else "")
                                        insTerm.executeInsert()
                                        termCount++
                                    }
                                }
                                doneBanks++
                                job.addProperty("progress", 60 + (doneBanks * 38) / totalBanks)
                                job.addProperty("importedTerms", termCount)
                            }
                        }

                        d.prepare(
                            "INSERT INTO meta (expression, mode, data_json) VALUES (?,?,?)"
                        ).use { insMeta ->
                            for (entry in metaBanks) {
                                val arr = zf.getInputStream(entry).bufferedReader().use {
                                    JsonParser.parseString(it.readText()).asJsonArray
                                }
                                d.inTransaction {
                                    for (rowEl in arr) {
                                        if (!rowEl.isJsonArray) continue
                                        val row = rowEl.asJsonArray
                                        if (row.size() < 3) continue
                                        insMeta.clearBindings()
                                        insMeta.bindString(1, row.get(0).asString)
                                        insMeta.bindString(2, row.get(1).asString)
                                        insMeta.bindString(3, row.get(2).toString())
                                        insMeta.executeInsert()
                                        metaCount++
                                    }
                                }
                                doneBanks++
                                job.addProperty("importedMeta", metaCount)
                            }
                        }

                        d.prepare(
                            "INSERT INTO kanji (character, onyomi, kunyomi, tags, meanings_json, stats_json) VALUES (?,?,?,?,?,?)"
                        ).use { insKanji ->
                            for (entry in kanjiBanks) {
                                val arr = zf.getInputStream(entry).bufferedReader().use {
                                    JsonParser.parseString(it.readText()).asJsonArray
                                }
                                d.inTransaction {
                                    for (rowEl in arr) {
                                        if (!rowEl.isJsonArray) continue
                                        val row = rowEl.asJsonArray
                                        if (row.size() < 5) continue
                                        insKanji.clearBindings()
                                        insKanji.bindString(1, row.get(0).asString)
                                        insKanji.bindString(2, if (row.get(1).isJsonNull) "" else row.get(1).asString)
                                        insKanji.bindString(3, if (row.get(2).isJsonNull) "" else row.get(2).asString)
                                        insKanji.bindString(4, if (row.get(3).isJsonNull) "" else row.get(3).asString)
                                        insKanji.bindString(5, row.get(4).toString())
                                        insKanji.bindString(6, if (row.size() > 5 && !row.get(5).isJsonNull) row.get(5).toString() else "{}")
                                        insKanji.executeInsert()
                                        kanjiCount++
                                    }
                                }
                                doneBanks++
                                job.addProperty("importedKanji", kanjiCount)
                            }
                        }
                    }

                    val finalDbFile = dictPool.dictDbFile(dictId)
                    DictPackageCodec.replaceFileAtomically(tmpDbFile, finalDbFile)
                    DictPackageCodec.writeDictMetaJson(
                        targetFile = dictPool.dictMetaFile(dictId),
                        id = dictId,
                        title = title,
                        revision = revision,
                        format = "yomitan",
                        sourceId = sourceId,
                        termCount = termCount,
                        metaCount = metaCount,
                        kanjiCount = kanjiCount
                    )
                    val dbMd5 = DictPackageCodec.computeFileMd5(finalDbFile)
                    val sizeBytes = DictPackageCodec.computeDirSizeBytes(outDir)
                    localDb.withDb { d ->
                        d.exec(
                            """
                            INSERT INTO dictionaries (
                              id, title, revision, priority, enabled, format,
                              term_count, meta_count, kanji_count, source_id, installed_at,
                              storage_version, content_md5, size_bytes, updated_at
                            ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                            """.trimIndent(),
                            listOf(
                                dictId, title, revision, 50, 1, "yomitan",
                                termCount, metaCount, kanjiCount, sourceId, now,
                                1, dbMd5, sizeBytes, now
                            )
                        )
                    }
                } catch (err: Throwable) {
                    tmpDbFile.delete()
                    outDir.deleteRecursively()
                    throw err
                }

                invalidateDictCaches()
                job.addProperty("phase", "done")
                job.addProperty("progress", 100)
                job.addProperty("message", "已导入 $title（$termCount 词条 / $metaCount 音调词频 / $kanjiCount 汉字）")
            }
        } finally {
            if (deleteAfter) {
                try {
                    zipFile.delete()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun importFushiZipEntries(
        zf: ZipFile,
        entries: List<java.util.zip.ZipEntry>,
        job: JsonObject
    ) {
        val grouped = linkedMapOf<String, MutableList<java.util.zip.ZipEntry>>()
        for (e in entries) {
            if (e.isDirectory || !e.name.startsWith("dictionaryResources/")) continue
            val rest = e.name.removePrefix("dictionaryResources/")
            val slash = rest.indexOf('/')
            if (slash <= 0) continue
            val dirName = rest.substring(0, slash)
            grouped.getOrPut(dirName) { mutableListOf() }.add(e)
        }
        if (grouped.isEmpty()) error("Fushi 备份包内未找到 dictionaryResources/ 子目录")

        var totalTerms = 0
        var totalMeta = 0
        var importedCount = 0
        val dirs = grouped.entries.toList()

        for ((idx, entryPair) in dirs.withIndex()) {
            val (dirName, dirEntries) = entryPair
            val keyEntry = dirEntries.firstOrNull { it.name.endsWith("/key.index") } ?: continue
            val blobEntry = dirEntries.firstOrNull { it.name.endsWith("/blobs.bin") || it.name.endsWith("/blobs3.bin") } ?: continue
            val zstdEntry = dirEntries.firstOrNull { it.name.endsWith("/dict.zstd") }
            val cssEntry = dirEntries.firstOrNull { it.name.endsWith("/styles.css") }
            val indexMetaEntry = dirEntries.firstOrNull { it.name.endsWith("/index.json") }
            val mediaIdxEntry = dirEntries.firstOrNull { it.name.endsWith("/${DictMediaStore.FUSHI_MEDIA_IDX}") }
            val mediaBinEntry = dirEntries.firstOrNull { it.name.endsWith("/${DictMediaStore.FUSHI_MEDIA_BIN}") }
            val isV2Format = blobEntry.name.endsWith("blobs3.bin") ||
                zstdEntry != null ||
                dirEntries.any { it.name.endsWith("/.fushidicts_2") || it.name.endsWith("/.fushidicts_3") }

            val dictId = "fushi_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            val outDir = dictPool.dictDir(dictId).apply { mkdirs() }
            val tmpDbFile = File(localDb.tmpDir, "fushi_${dictId}.db")
            val blobFile = File(outDir, if (blobEntry.name.endsWith("blobs3.bin")) "blobs3.bin" else "blobs.bin")
            zf.getInputStream(blobEntry).use { inp -> FileOutputStream(blobFile).use { inp.copyTo(it) } }
            if (zstdEntry != null) {
                val zFile = File(outDir, "dict.zstd")
                zf.getInputStream(zstdEntry).use { inp -> FileOutputStream(zFile).use { inp.copyTo(it) } }
            }
            if (cssEntry != null) {
                try {
                    val cssFile = File(outDir, "styles.css")
                    zf.getInputStream(cssEntry).use { inp -> FileOutputStream(cssFile).use { inp.copyTo(it) } }
                } catch (_: Throwable) {
                }
            }
            var dictTitle = dirName
            var dictRevision = "fushi"
            if (indexMetaEntry != null) {
                try {
                    val idxText = zf.getInputStream(indexMetaEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    File(outDir, "index.json").writeText(idxText, Charsets.UTF_8)
                    val idxObj = JsonParser.parseString(idxText).asJsonObject
                    idxObj.get("title")?.takeIf { it.isJsonPrimitive && it.asString.isNotBlank() }?.let { dictTitle = it.asString }
                    idxObj.get("revision")?.takeIf { it.isJsonPrimitive && it.asString.isNotBlank() }?.let { dictRevision = it.asString }
                } catch (_: Throwable) {
                }
            }
            val keyBytes = zf.getInputStream(keyEntry).use { it.readBytes() }
            val blobBytes = blobFile.readBytes()
            val offsets = collectFushiOffsets(keyBytes, blobBytes)
            val dirPrefix = "dictionaryResources/$dirName/"

            val now = Instant.now().toString()
            var tCount = 0
            var mCount = 0
            try {
                if (mediaIdxEntry != null && mediaBinEntry != null) {
                    val idxFile = File(outDir, DictMediaStore.FUSHI_MEDIA_IDX)
                    val binFile = File(outDir, DictMediaStore.FUSHI_MEDIA_BIN)
                    zf.getInputStream(mediaIdxEntry).use { inp -> FileOutputStream(idxFile).use { inp.copyTo(it) } }
                    zf.getInputStream(mediaBinEntry).use { inp -> FileOutputStream(binFile).use { inp.copyTo(it) } }
                }
                for (e in dirEntries) {
                    if (e.isDirectory || !e.name.startsWith(dirPrefix)) continue
                    val rel = e.name.removePrefix(dirPrefix)
                    if (DictMediaStore.isExtractableFushiAsset(rel)) {
                        DictMediaStore.extractZipEntryToMedia(zf, e, outDir, rel)
                    }
                }
                dictPool.createAndPopulateDictDb(tmpDbFile) { d ->
                    d.prepare(
                        "INSERT INTO terms (expression, reading, definition_tags, rules, score, glossary_json, sequence, term_tags) VALUES (?,?,?,?,?,?,?,?)"
                    ).use { insTerm ->
                        d.prepare(
                            "INSERT INTO meta (expression, mode, data_json) VALUES (?,?,?)"
                        ).use { insMeta ->
                            val chunks = offsets.chunked(10000)
                            for (chunk in chunks) {
                                d.inTransaction {
                                    for (off in chunk) {
                                        if (off < 0 || off >= blobBytes.size) continue
                                        val typeByte = blobBytes[off].toInt() and 0xFF
                                        if (typeByte == 0x00) {
                                            val rec = parseTerm00(blobBytes, off, isV2Format) ?: continue
                                            insTerm.clearBindings()
                                            insTerm.bindString(1, rec.expr)
                                            insTerm.bindString(2, rec.reading)
                                            insTerm.bindString(3, rec.defTags)
                                            insTerm.bindString(4, rec.rules)
                                            insTerm.bindLong(5, rec.score.toLong())
                                            insTerm.bindString(6, "{\"__fushiBlob\":true,\"offset\":${rec.glossOff},\"len\":${rec.glossLen}}")
                                            insTerm.bindLong(7, (tCount + 1).toLong())
                                            insTerm.bindString(8, rec.termTags)
                                            insTerm.executeInsert()
                                            tCount++
                                        } else if (typeByte == 0x03) {
                                            val m = parseMeta03(blobBytes, off) ?: continue
                                            insMeta.clearBindings()
                                            insMeta.bindString(1, m.expr)
                                            insMeta.bindString(2, m.mode)
                                            insMeta.bindString(3, m.dataJson)
                                            insMeta.executeInsert()
                                            mCount++
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val finalDbFile = dictPool.dictDbFile(dictId)
                DictPackageCodec.replaceFileAtomically(tmpDbFile, finalDbFile)
                DictPackageCodec.writeDictMetaJson(
                    targetFile = dictPool.dictMetaFile(dictId),
                    id = dictId,
                    title = dictTitle,
                    revision = dictRevision,
                    format = "fushi",
                    sourceId = "fushi:$dictTitle",
                    termCount = tCount,
                    metaCount = mCount,
                    kanjiCount = 0
                )
                val dbMd5 = DictPackageCodec.computeFileMd5(finalDbFile)
                val sizeBytes = DictPackageCodec.computeDirSizeBytes(outDir)
                localDb.withDb { d ->
                    d.exec(
                        """
                        INSERT INTO dictionaries (
                          id, title, revision, priority, enabled, format,
                          term_count, meta_count, kanji_count, source_id, installed_at,
                          storage_version, content_md5, size_bytes, updated_at
                        ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                        """.trimIndent(),
                        listOf(
                            dictId, dictTitle, dictRevision, 50, 1, "fushi",
                            tCount, mCount, 0, "fushi:$dictTitle", now,
                            1, dbMd5, sizeBytes, now
                        )
                    )
                }
            } catch (err: Throwable) {
                tmpDbFile.delete()
                outDir.deleteRecursively()
                throw err
            }
            totalTerms += tCount
            totalMeta += mCount
            importedCount++
            job.addProperty("progress", 60 + ((idx + 1) * 38) / dirs.size)
            job.addProperty("importedTerms", totalTerms)
            job.addProperty("importedMeta", totalMeta)
            job.addProperty("message", "[${idx + 1}/${dirs.size}] 已导入 $dictTitle")
        }

        invalidateDictCaches()
        job.addProperty("phase", "done")
        job.addProperty("progress", 100)
        job.addProperty("message", "导入完成：$importedCount 本 Fushi 词典（$totalTerms 词条 / $totalMeta 音调词频）")
    }

    private fun readU32LE(buf: ByteArray, off: Int): Long {
        if (off < 0 || off + 4 > buf.size) return -1L
        return ByteBuffer.wrap(buf, off, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    }

    private fun readI32LE(buf: ByteArray, off: Int): Int {
        if (off < 0 || off + 4 > buf.size) return 0
        return ByteBuffer.wrap(buf, off, 4).order(ByteOrder.LITTLE_ENDIAN).int
    }

    private fun readU64LE(buf: ByteArray, off: Int): Long {
        if (off < 0 || off + 8 > buf.size) return -1L
        return ByteBuffer.wrap(buf, off, 8).order(ByteOrder.LITTLE_ENDIAN).long
    }

    private fun readU16LE(buf: ByteArray, off: Int): Int {
        if (off < 0 || off + 2 > buf.size) return -1
        return ByteBuffer.wrap(buf, off, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
    }

    private fun collectFushiOffsets(keyBuf: ByteArray, blobBuf: ByteArray): List<Int> {
        if (keyBuf.size < 64) return emptyList()
        val magic = String(keyBuf, 0, 8, Charsets.US_ASCII)
        if (magic != "FDKEYIX1") return emptyList()
        val bucketCount = readU64LE(keyBuf, 16)
        if (bucketCount <= 0L) return emptyList()
        val offsets = LinkedHashSet<Int>()
        val blobLen = blobBuf.size.toLong()
        var b = 0L
        while (b < bucketCount) {
            val baseLong = 64L + b * 64L
            if (baseLong + 64L > keyBuf.size.toLong()) break
            val base = baseLong.toInt()
            for (s in 0 until 8) {
                val hash = readU32LE(keyBuf, base + s * 4)
                val offLong = readU32LE(keyBuf, base + 32 + s * 4)
                if (hash == 0L && offLong == 0L) continue
                if (offLong < 0L || offLong >= blobLen) continue
                val off = offLong.toInt()
                val t = blobBuf[off].toInt() and 0xFF
                if (t == 0x00 || t == 0x01 || t == 0x03) {
                    offsets.add(off)
                } else if (off + 4 <= blobBuf.size) {
                    val count = readU32LE(blobBuf, off)
                    if (count in 1L..19999L && offLong + 4L + count * 8L <= blobLen) {
                        var j = 0L
                        while (j < count) {
                            val recOffLong = readU64LE(blobBuf, (offLong + 4L + j * 8L).toInt())
                            if (recOffLong in 0L until blobLen) {
                                val rt = blobBuf[recOffLong.toInt()].toInt() and 0xFF
                                if (rt == 0x00 || rt == 0x01 || rt == 0x03) {
                                    offsets.add(recOffLong.toInt())
                                }
                            }
                            j++
                        }
                    }
                }
            }
            b++
        }
        return offsets.toList().sorted()
    }

    private data class FushiTermRec(
        val expr: String,
        val reading: String,
        val defTags: String,
        val rules: String,
        val termTags: String,
        val score: Int,
        val glossOff: Long,
        val glossLen: Int
    )

    private data class FushiMetaRec(val expr: String, val mode: String, val dataJson: String)

    private fun parseTerm00(buf: ByteArray, off: Int, isV2Format: Boolean): FushiTermRec? {
        return try {
            var p = off + 1
            if (p + 2 > buf.size) return null
            val exprLen = readU16LE(buf, p); p += 2
            if (exprLen <= 0 || p + exprLen + 2 > buf.size) return null
            val expr = String(buf, p, exprLen, Charsets.UTF_8); p += exprLen

            val rLen = readU16LE(buf, p); p += 2
            if (rLen < 0 || p + rLen + 12 > buf.size) return null
            val reading = String(buf, p, rLen, Charsets.UTF_8); p += rLen

            val glossOff = readU64LE(buf, p); p += 8
            val glossLenLong = readU32LE(buf, p); p += 4
            if (glossOff < 0L || glossLenLong <= 0L || glossOff + glossLenLong > buf.size.toLong()) return null

            var defTags = ""
            if (p < buf.size) {
                val dLen = buf[p++].toInt() and 0xFF
                if (dLen in 1..199 && p + dLen <= buf.size) {
                    defTags = String(buf, p, dLen, Charsets.UTF_8); p += dLen
                } else if (dLen >= 200) {
                    return null
                }
            }

            var rules = ""
            if (p < buf.size) {
                val ruLen = buf[p++].toInt() and 0xFF
                if (ruLen in 1..199 && p + ruLen <= buf.size) {
                    rules = String(buf, p, ruLen, Charsets.UTF_8); p += ruLen
                } else if (ruLen >= 200) {
                    return null
                }
            }

            var termTags = ""
            if (p < buf.size) {
                val ttLen = buf[p++].toInt() and 0xFF
                if (ttLen in 1..199 && p + ttLen <= buf.size) {
                    termTags = String(buf, p, ttLen, Charsets.UTF_8); p += ttLen
                }
            }

            val score = if (isV2Format && p + 4 <= buf.size) readI32LE(buf, p) else 0
            FushiTermRec(expr, reading, defTags, rules, termTags, score, glossOff, glossLenLong.toInt())
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseMeta03(buf: ByteArray, off: Int): FushiMetaRec? {
        return try {
            var p = off + 1
            if (p + 2 > buf.size) return null
            val exprLen = readU16LE(buf, p); p += 2
            if (exprLen <= 0 || p + exprLen + 1 > buf.size) return null
            val expr = String(buf, p, exprLen, Charsets.UTF_8); p += exprLen

            val modeLen = buf[p++].toInt() and 0xFF
            if (modeLen !in 1..16 || p + modeLen + 2 > buf.size) return null
            val mode = String(buf, p, modeLen, Charsets.US_ASCII); p += modeLen
            if (mode != "freq" && mode != "pitch" && mode != "ipa") return null

            val rLen = readU16LE(buf, p); p += 2
            if (rLen < 0 || p + rLen > buf.size) return null
            val reading = String(buf, p, rLen, Charsets.UTF_8); p += rLen

            when (mode) {
                "freq" -> {
                    if (p + 6 > buf.size) return null
                    val value = readI32LE(buf, p); p += 4
                    val dispLen = readU16LE(buf, p); p += 2
                    val disp = if (dispLen in 1..127 && p + dispLen <= buf.size) {
                        String(buf, p, dispLen, Charsets.UTF_8)
                    } else value.toString()
                    val obj = JsonObject().apply {
                        addProperty("reading", reading)
                        add("frequency", JsonObject().apply {
                            addProperty("value", value)
                            addProperty("displayValue", disp)
                        })
                    }
                    FushiMetaRec(expr, "freq", obj.toString())
                }
                "pitch" -> {
                    if (p + 2 > buf.size) return null
                    val count = readU16LE(buf, p); p += 2
                    if (count !in 1..24) return null
                    val pitches = JsonArray()
                    for (i in 0 until count) {
                        if (p + 10 > buf.size) break
                        val pos = readU16LE(buf, p)
                        if (pos !in 0..60) break
                        pitches.add(JsonObject().apply { addProperty("position", pos) })
                        p += 10
                    }
                    if (pitches.size() == 0) return null
                    val obj = JsonObject().apply {
                        addProperty("reading", reading)
                        add("pitches", pitches)
                    }
                    FushiMetaRec(expr, "pitch", obj.toString())
                }
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }
}
