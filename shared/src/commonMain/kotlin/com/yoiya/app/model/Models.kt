package com.yoiya.app.model

import androidx.compose.runtime.Immutable
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

@Immutable
data class SongProjectSummary(
    val id: String,
    val kind: String,
    val title: String,
    val translatedTitle: String,
    val artist: String,
    val vocalist: String,
    val album: String,
    val coverUrl: String,
    val youtubeUrl: String,
    val stanzaCount: Int,
    val lineCount: Int,
    val translatedCount: Int,
    val createdAt: String,
    val updatedAt: String
) {
    val progressPct: Int
        get() = if (lineCount > 0) ((translatedCount * 100) / lineCount).coerceIn(0, 100) else 0

    companion object {
        fun fromJson(o: JsonObject): SongProjectSummary = SongProjectSummary(
            id = o.str("id"),
            kind = o.str("kind", "project"),
            title = o.str("title"),
            translatedTitle = o.str("translatedTitle"),
            artist = o.str("artist"),
            vocalist = o.str("vocalist"),
            album = o.str("album"),
            coverUrl = o.str("coverUrl"),
            youtubeUrl = o.str("youtubeUrl"),
            stanzaCount = o.int("stanzaCount"),
            lineCount = o.int("lineCount"),
            translatedCount = o.int("translatedCount"),
            createdAt = o.str("createdAt"),
            updatedAt = o.str("updatedAt")
        )
    }
}

data class SongSearchCandidate(
    val id: String,
    val source: String,
    val title: String,
    val translatedTitle: String = "",
    val artist: String,
    val vocalist: String = "",
    val album: String = "",
    val coverUrl: String = "",
    val youtubeUrl: String = "",
    val vocadbId: Int? = null,
    val niconicoUrl: String = "",
    val releaseDate: String = "",
    val durationSec: Int? = null
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("source", source)
        addProperty("title", title)
        if (translatedTitle.isNotEmpty()) addProperty("translatedTitle", translatedTitle)
        addProperty("artist", artist)
        if (vocalist.isNotEmpty()) addProperty("vocalist", vocalist)
        if (album.isNotEmpty()) addProperty("album", album)
        if (coverUrl.isNotEmpty()) addProperty("coverUrl", coverUrl)
        if (youtubeUrl.isNotEmpty()) addProperty("youtubeUrl", youtubeUrl)
        if (vocadbId != null) addProperty("vocadbId", vocadbId)
        if (niconicoUrl.isNotEmpty()) addProperty("niconicoUrl", niconicoUrl)
        if (releaseDate.isNotEmpty()) addProperty("releaseDate", releaseDate)
        if (durationSec != null) addProperty("durationSec", durationSec)
    }

    companion object {
        fun fromJson(o: JsonObject): SongSearchCandidate = SongSearchCandidate(
            id = o.str("id"),
            source = o.str("source"),
            title = o.str("title"),
            translatedTitle = o.str("translatedTitle"),
            artist = o.str("artist"),
            vocalist = o.str("vocalist"),
            album = o.str("album"),
            coverUrl = o.str("coverUrl"),
            youtubeUrl = o.str("youtubeUrl"),
            vocadbId = o.get("vocadbId")?.takeIf { !it.isJsonNull }?.let {
                try { it.asInt } catch (_: Throwable) { null }
            },
            niconicoUrl = o.str("niconicoUrl"),
            releaseDate = o.str("releaseDate"),
            durationSec = o.get("durationSec")?.takeIf { !it.isJsonNull }?.let {
                try { it.asInt } catch (_: Throwable) { null }
            }
        )
    }
}

@Immutable
data class SongSearchSourceStatus(
    val source: String,
    val status: String,
    val count: Int,
    val message: String? = null
) {
    companion object {
        fun fromJson(o: JsonObject): SongSearchSourceStatus = SongSearchSourceStatus(
            source = o.str("source"),
            status = o.str("status", "error"),
            count = o.int("count", 0),
            message = o.strOrNull("message")
        )
    }
}

@Immutable
data class ManualSearchLink(
    val source: String,
    val label: String,
    val url: String,
    val reason: String? = null
) {
    companion object {
        fun fromJson(o: JsonObject): ManualSearchLink = ManualSearchLink(
            source = o.str("source"),
            label = o.str("label", o.str("source")),
            url = o.str("url"),
            reason = o.strOrNull("reason")
        )
    }
}

data class SongSearchPayload(
    val candidates: List<SongSearchCandidate>,
    val sources: List<SongSearchSourceStatus>,
    val manualSearchLinks: List<ManualSearchLink>
) {
    companion object {
        fun fromJson(o: JsonObject): SongSearchPayload = SongSearchPayload(
            candidates = o.getAsJsonArray("candidates")
                ?.mapNotNull { if (it.isJsonObject) SongSearchCandidate.fromJson(it.asJsonObject) else null }
                .orEmpty(),
            sources = o.getAsJsonArray("sources")
                ?.mapNotNull { if (it.isJsonObject) SongSearchSourceStatus.fromJson(it.asJsonObject) else null }
                .orEmpty(),
            manualSearchLinks = o.getAsJsonArray("manualSearchLinks")
                ?.mapNotNull { if (it.isJsonObject) ManualSearchLink.fromJson(it.asJsonObject) else null }
                .orEmpty()
        )
    }
}

data class ScrapeResultPayload(
    val candidate: SongSearchCandidate,
    val localCoverUrl: String,
    val selectedSource: String,
    val blocks: List<LyricBlock>,
    val sourceUrlsJson: JsonObject,
    val scrapedSources: List<ScrapedSourceSnapshot>
) {
    companion object {
        fun fromJson(o: JsonObject): ScrapeResultPayload = ScrapeResultPayload(
            candidate = o.getAsJsonObject("candidate")?.let { SongSearchCandidate.fromJson(it) }
                ?: SongSearchCandidate(id = "", source = "", title = "", artist = ""),
            localCoverUrl = o.str("localCoverUrl"),
            selectedSource = o.str("selectedSource", "none"),
            blocks = o.getAsJsonArray("blocks")
                ?.mapNotNull { if (it.isJsonObject) LyricBlock.fromJson(it.asJsonObject) else null }
                .orEmpty(),
            sourceUrlsJson = o.getAsJsonObject("sourceUrls")?.deepCopy() ?: JsonObject(),
            scrapedSources = o.getAsJsonArray("scrapedSources")
                ?.mapNotNull { if (it.isJsonObject) ScrapedSourceSnapshot.fromJson(it.asJsonObject) else null }
                .orEmpty()
        )
    }
}

data class DictionaryInfo(
    val id: String,
    val title: String,
    val revision: String,
    val priority: Int,
    val enabled: Boolean,
    val format: String,
    val termCount: Int,
    val metaCount: Int,
    val kanjiCount: Int,
    val sourceId: String? = null,
    val installedAt: String = "",
    val storageVersion: Int = 0,
    val contentMd5: String = "",
    val sizeBytes: Long = 0L,
    val updatedAt: String = ""
) {
    companion object {
        fun fromJson(o: JsonObject): DictionaryInfo = DictionaryInfo(
            id = o.str("id"),
            title = o.str("title"),
            revision = o.str("revision"),
            priority = o.int("priority", 100),
            enabled = o.bool("enabled", true),
            format = o.str("format", "yomitan"),
            termCount = o.int("termCount"),
            metaCount = o.int("metaCount"),
            kanjiCount = o.int("kanjiCount"),
            sourceId = o.strOrNull("sourceId"),
            installedAt = o.str("installedAt"),
            storageVersion = o.int("storageVersion", 0),
            contentMd5 = o.str("contentMd5"),
            sizeBytes = o.get("sizeBytes")?.takeIf { !it.isJsonNull }?.let {
                try { it.asLong } catch (_: Throwable) { 0L }
            } ?: 0L,
            updatedAt = o.str("updatedAt")
        )
    }
}

data class RecommendedPack(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val category: String,
    val repo: String,
    val assetPattern: String,
    val directUrl: String? = null,
    val estimatedSize: String,
    val recommended: Boolean,
    val installed: Boolean,
    val installedDictId: String? = null,
    val installedRevision: String? = null
) {
    companion object {
        fun fromJson(o: JsonObject): RecommendedPack = RecommendedPack(
            id = o.str("id"),
            title = o.str("title"),
            subtitle = o.str("subtitle"),
            description = o.str("description"),
            category = o.str("category"),
            repo = o.str("repo"),
            assetPattern = o.str("assetPattern"),
            directUrl = o.strOrNull("directUrl"),
            estimatedSize = o.str("estimatedSize"),
            recommended = o.bool("recommended"),
            installed = o.bool("installed"),
            installedDictId = o.strOrNull("installedDictId"),
            installedRevision = o.strOrNull("installedRevision")
        )
    }
}

data class DictJobStatus(
    val id: String,
    val packId: String? = null,
    val title: String,
    val phase: String,
    val progress: Int,
    val message: String,
    val importedTerms: Int,
    val importedMeta: Int,
    val importedKanji: Int,
    val error: String? = null,
    val dictId: String? = null
) {
    val isActive: Boolean get() = phase != "done" && phase != "error"

    companion object {
        fun fromJson(o: JsonObject): DictJobStatus = DictJobStatus(
            id = o.str("id"),
            packId = o.strOrNull("packId"),
            title = o.str("title"),
            phase = o.str("phase", "resolving"),
            progress = o.int("progress"),
            message = o.str("message"),
            importedTerms = o.int("importedTerms"),
            importedMeta = o.int("importedMeta"),
            importedKanji = o.int("importedKanji"),
            error = o.strOrNull("error"),
            dictId = o.strOrNull("dictId")
        )
    }
}

data class AiProviderConfig(
    val id: String,
    val name: String,
    val protocol: String,
    val apiKey: String,
    val baseUrl: String,
    val model: String,
    val models: List<String>,
    val enabled: Boolean,
    val isCustom: Boolean = false
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("name", name)
        addProperty("protocol", protocol)
        addProperty("apiKey", apiKey)
        addProperty("baseUrl", baseUrl)
        addProperty("model", model)
        add("models", JsonArray().apply { models.forEach { add(it) } })
        addProperty("enabled", enabled)
        if (isCustom) addProperty("isCustom", true)
    }

    companion object {
        fun fromJson(o: JsonObject): AiProviderConfig = AiProviderConfig(
            id = o.str("id"),
            name = o.str("name"),
            protocol = o.str("protocol", "openai"),
            apiKey = o.str("apiKey"),
            baseUrl = o.str("baseUrl"),
            model = o.str("model"),
            models = o.strList("models"),
            enabled = o.bool("enabled", true),
            isCustom = o.bool("isCustom", false)
        )
    }
}

data class EditorToolbarItemConfig(
    val id: String,
    val visible: Boolean
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("visible", visible)
    }

    companion object {
        val DEFAULT = listOf(
            EditorToolbarItemConfig("undo", true),
            EditorToolbarItemConfig("rubyEdit", true),
            EditorToolbarItemConfig("toggleRuby", true),
            EditorToolbarItemConfig("sources", false),
            EditorToolbarItemConfig("deepl", true),
            EditorToolbarItemConfig("ai", true),
            EditorToolbarItemConfig("export", true),
            EditorToolbarItemConfig("save", false)
        )

        fun fromJson(o: JsonObject): EditorToolbarItemConfig = EditorToolbarItemConfig(
            id = o.str("id"),
            visible = o.bool("visible", true)
        )
    }
}

data class AppSettings(
    val themeMode: String = "system",
    val colorSource: String = "system",
    val colorVariant: String = "tonalSpot",
    val customSeedColor: String = "#6750A4",
    val rubyFontScale: Float = 0.56f,
    val showRuby: Boolean = true,
    val useLxgwLyricFont: Boolean = true,
    val editorToolbarItems: List<EditorToolbarItemConfig> = EditorToolbarItemConfig.DEFAULT,
    val editorToolbarShowLabels: Boolean = false,
    val projectListLayout: String = "auto",
    val projectSortBy: String = "updatedAt",
    val projectSortOrder: String = "desc",
    val editorAutoRestorePosition: Boolean = true,
    val exportLayout: String = "stanza",
    val dictCompactMeta: Boolean = true,
    val dictExpandMode: String = "first",
    val dictPopupFontScale: Float = 1.0f,
    val dictAutoLookup: Boolean = true,
    val searchTapLookup: Boolean = false,
    val dictFreqSortMode: String = "harmonic",
    val dictFreqSortDictId: String = "",
    val dictWebSearchEngine: String = "google",
    val dictWebSearchCustomUrl: String = "",
    val dictWebSearchAppendImi: Boolean = true,
    val aiProvider: String = "deepseek",
    val aiProviders: List<AiProviderConfig> = emptyList(),
    val deepseekApiKey: String = "",
    val deepseekBaseUrl: String = "https://api.deepseek.com/v1",
    val deepseekModel: String = "deepseek-flash",
    val geminiApiKey: String = "",
    val geminiBaseUrl: String = "https://generativelanguage.googleapis.com",
    val geminiModel: String = "gemini-helium",
    val deeplApiKey: String = "",
    val deeplMode: String = "free",
    val deeplCustomUrl: String = "",
    val systemPrompt: String = "",
    val httpProxy: String = "",
    val githubMirror: String = "",
    val referenceDirHint: String = "",
    val defaultLyricSourceOrder: List<String> = DEFAULT_SOURCE_ORDER,
    val enabledLyricSources: List<String> = DEFAULT_ENABLED_SOURCES,
    val lyricfindApiKey: String = ""
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("themeMode", themeMode)
        addProperty("colorSource", colorSource)
        addProperty("colorVariant", colorVariant)
        addProperty("customSeedColor", customSeedColor)
        addProperty("rubyFontScale", rubyFontScale)
        addProperty("showRuby", showRuby)
        addProperty("useLxgwLyricFont", useLxgwLyricFont)
        add("editorToolbarItems", JsonArray().apply { editorToolbarItems.forEach { add(it.toJson()) } })
        addProperty("editorToolbarShowLabels", editorToolbarShowLabels)
        addProperty("projectListLayout", projectListLayout)
        addProperty("projectSortBy", projectSortBy)
        addProperty("projectSortOrder", projectSortOrder)
        addProperty("editorAutoRestorePosition", editorAutoRestorePosition)
        addProperty("exportLayout", exportLayout)
        addProperty("dictCompactMeta", dictCompactMeta)
        addProperty("dictExpandMode", dictExpandMode)
        addProperty("dictPopupFontScale", dictPopupFontScale)
        addProperty("dictAutoLookup", dictAutoLookup)
        addProperty("searchTapLookup", searchTapLookup)
        addProperty("dictFreqSortMode", dictFreqSortMode)
        addProperty("dictFreqSortDictId", dictFreqSortDictId)
        addProperty("dictWebSearchEngine", dictWebSearchEngine)
        addProperty("dictWebSearchCustomUrl", dictWebSearchCustomUrl)
        addProperty("dictWebSearchAppendImi", dictWebSearchAppendImi)
        addProperty("aiProvider", aiProvider)
        add("aiProviders", JsonArray().apply { aiProviders.forEach { add(it.toJson()) } })
        addProperty("deepseekApiKey", deepseekApiKey)
        addProperty("deepseekBaseUrl", deepseekBaseUrl)
        addProperty("deepseekModel", deepseekModel)
        addProperty("geminiApiKey", geminiApiKey)
        addProperty("geminiBaseUrl", geminiBaseUrl)
        addProperty("geminiModel", geminiModel)
        addProperty("deeplApiKey", deeplApiKey)
        addProperty("deeplMode", deeplMode)
        addProperty("deeplCustomUrl", deeplCustomUrl)
        addProperty("systemPrompt", systemPrompt)
        addProperty("httpProxy", httpProxy)
        addProperty("githubMirror", githubMirror)
        addProperty("referenceDirHint", referenceDirHint)
        add("defaultLyricSourceOrder", JsonArray().apply { defaultLyricSourceOrder.forEach { add(it) } })
        add("enabledLyricSources", JsonArray().apply { enabledLyricSources.forEach { add(it) } })
        addProperty("lyricfindApiKey", lyricfindApiKey)
    }

    companion object {
        val DEFAULT_SOURCE_ORDER = listOf(
            "vocaWiki", "lrclib", "netease", "qq",
            "hmiku", "vocaloidWiki", "youtube", "vocadb", "utaten", "lyricfind"
        )
        val DEFAULT_ENABLED_SOURCES = listOf(
            "vocaWiki", "lrclib", "netease", "qq"
        )

        fun fromJson(o: JsonObject): AppSettings {
            val tb = o.getAsJsonArray("editorToolbarItems")
                ?.mapNotNull { if (it.isJsonObject) EditorToolbarItemConfig.fromJson(it.asJsonObject) else null }
                ?.takeIf { it.isNotEmpty() }
                ?: EditorToolbarItemConfig.DEFAULT
            val provs = o.getAsJsonArray("aiProviders")
                ?.mapNotNull { if (it.isJsonObject) AiProviderConfig.fromJson(it.asJsonObject) else null }
                .orEmpty()
            return AppSettings(
                themeMode = o.str("themeMode", "system"),
                colorSource = o.str("colorSource", "system"),
                colorVariant = o.str("colorVariant", "tonalSpot"),
                customSeedColor = o.str("customSeedColor", "#6750A4"),
                rubyFontScale = o.float("rubyFontScale", 0.56f),
                showRuby = o.bool("showRuby", true),
                useLxgwLyricFont = o.bool("useLxgwLyricFont", true),
                editorToolbarItems = tb,
                editorToolbarShowLabels = o.bool("editorToolbarShowLabels", false),
                projectListLayout = o.str("projectListLayout", "auto"),
                projectSortBy = o.str("projectSortBy", "updatedAt"),
                projectSortOrder = o.str("projectSortOrder", "desc"),
                editorAutoRestorePosition = o.bool("editorAutoRestorePosition", true),
                exportLayout = o.str("exportLayout", "stanza"),
                dictCompactMeta = o.bool("dictCompactMeta", true),
                dictExpandMode = o.str("dictExpandMode", "first"),
                dictPopupFontScale = o.float("dictPopupFontScale", 1.0f).coerceIn(0.84f, 1.24f),
                dictAutoLookup = o.bool("dictAutoLookup", true),
                searchTapLookup = o.bool("searchTapLookup", false),
                dictFreqSortMode = o.str("dictFreqSortMode", "harmonic"),
                dictFreqSortDictId = o.str("dictFreqSortDictId", ""),
                dictWebSearchEngine = o.str("dictWebSearchEngine", "google").ifBlank { "google" },
                dictWebSearchCustomUrl = o.str("dictWebSearchCustomUrl", ""),
                dictWebSearchAppendImi = o.bool("dictWebSearchAppendImi", true),
                aiProvider = o.str("aiProvider", "deepseek"),
                aiProviders = provs,
                deepseekApiKey = o.str("deepseekApiKey"),
                deepseekBaseUrl = o.str("deepseekBaseUrl", "https://api.deepseek.com/v1"),
                deepseekModel = o.str("deepseekModel", "deepseek-flash"),
                geminiApiKey = o.str("geminiApiKey"),
                geminiBaseUrl = o.str("geminiBaseUrl", "https://generativelanguage.googleapis.com"),
                geminiModel = o.str("geminiModel", "gemini-helium"),
                deeplApiKey = o.str("deeplApiKey"),
                deeplMode = o.str("deeplMode", "free"),
                deeplCustomUrl = o.str("deeplCustomUrl"),
                systemPrompt = o.str("systemPrompt"),
                httpProxy = o.str("httpProxy"),
                githubMirror = o.str("githubMirror"),
                referenceDirHint = o.str("referenceDirHint"),
                defaultLyricSourceOrder = o.strList("defaultLyricSourceOrder").ifEmpty { DEFAULT_SOURCE_ORDER },
                enabledLyricSources = o.strList("enabledLyricSources").ifEmpty { DEFAULT_ENABLED_SOURCES },
                lyricfindApiKey = o.str("lyricfindApiKey")
            )
        }
    }
}

val DICT_WEB_SEARCH_ENGINES: List<Pair<String, String>> = listOf(
    "google" to "Google",
    "bing" to "Bing",
    "baidu" to "百度",
    "duckduckgo" to "DuckDuckGo",
    "weblio" to "Weblio 日语词典",
    "jisho" to "Jisho",
    "custom" to "自定义 URL"
)

fun buildDictWebSearchUrl(
    word: String,
    engine: String,
    customUrl: String,
    appendImi: Boolean
): String {
    val cleanWord = word.trim()
    val normEngine = engine.trim().lowercase()
    val generalQuery = if (appendImi && cleanWord.isNotEmpty()) "$cleanWord 意味" else cleanWord
    val encodedGeneral = java.net.URLEncoder.encode(generalQuery, "UTF-8")
    val encodedBare = java.net.URLEncoder.encode(cleanWord, "UTF-8")
    return when (normEngine) {
        "bing" -> "https://www.bing.com/search?q=$encodedGeneral"
        "baidu" -> "https://www.baidu.com/s?wd=$encodedGeneral"
        "duckduckgo" -> "https://duckduckgo.com/?q=$encodedGeneral"
        "weblio" -> "https://www.weblio.jp/content/$encodedBare"
        "jisho" -> "https://jisho.org/search/$encodedBare"
        "custom" -> {
            val tpl = customUrl.trim()
            val isValidHttp = tpl.startsWith("https://", ignoreCase = true) ||
                tpl.startsWith("http://", ignoreCase = true)
            if (!isValidHttp) {
                "https://www.google.com/search?q=$encodedGeneral"
            } else if (tpl.contains("{q}")) {
                tpl.replace("{q}", encodedGeneral)
            } else {
                tpl + encodedGeneral
            }
        }
        else -> "https://www.google.com/search?q=$encodedGeneral"
    }
}

data class EditorPosition(
    val projectId: String,
    val lastLineId: String = "",
    val blockIndex: Int = 0,
    val scrollOffset: Int = 0,
    val updatedAt: String = ""
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("projectId", projectId)
        addProperty("lastLineId", lastLineId)
        addProperty("blockIndex", blockIndex)
        addProperty("scrollOffset", scrollOffset)
        addProperty("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JsonObject): EditorPosition = EditorPosition(
            projectId = o.str("projectId"),
            lastLineId = o.str("lastLineId"),
            blockIndex = o.int("blockIndex", 0).coerceAtLeast(0),
            scrollOffset = o.int("scrollOffset", 0).coerceAtLeast(0),
            updatedAt = o.str("updatedAt")
        )
    }
}

data class SystemAccentInfo(
    val hex: String = "#6750A4",
    val isDark: Boolean = false,
    val source: String = "default",
    val revision: Int = 0
)

data class CoverColorExtraction(
    val hex: String,
    val isAchromatic: Boolean = false
)

data class LastCoverColorState(
    val projectId: String = "",
    val title: String = "",
    val coverUrl: String = "",
    val seedHex: String = "",
    val isAchromatic: Boolean = false
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("projectId", projectId)
        addProperty("title", title)
        addProperty("coverUrl", coverUrl)
        addProperty("seedHex", seedHex)
        addProperty("isAchromatic", isAchromatic)
    }

    companion object {
        fun fromJson(o: JsonObject): LastCoverColorState = LastCoverColorState(
            projectId = o.str("projectId"),
            title = o.str("title"),
            coverUrl = o.str("coverUrl"),
            seedHex = o.str("seedHex"),
            isAchromatic = o.bool("isAchromatic", false)
        )
    }
}

data class ResolvedThemeSeedInfo(
    val hex: String,
    val sourceLabel: String,
    val isAchromatic: Boolean = false,
    val useNativeAndroidDynamic: Boolean = false
)

data class PickedFileData(
    val name: String,
    val bytes: ByteArray
)

data class ImportReferenceResult(
    val count: Int,
    val failed: List<Pair<String, String>>
)

data class CoverEnrichJobStatus(
    val running: Boolean = false,
    val total: Int = 0,
    val done: Int = 0,
    val found: Int = 0,
    val failed: Int = 0,
    val currentTitle: String = ""
)

internal fun JsonObject.str(key: String, default: String = ""): String {
    val el = get(key) ?: return default
    return if (el.isJsonNull) default else try { el.asString } catch (_: Throwable) { default }
}

internal fun JsonObject.strOrNull(key: String): String? {
    val el = get(key) ?: return null
    return if (el.isJsonNull) null else try { el.asString.takeIf { it.isNotBlank() } } catch (_: Throwable) { null }
}

internal fun JsonObject.int(key: String, default: Int = 0): Int {
    val el = get(key) ?: return default
    return if (el.isJsonNull) default else try { el.asInt } catch (_: Throwable) { default }
}

internal fun JsonObject.float(key: String, default: Float = 0f): Float {
    val el = get(key) ?: return default
    return if (el.isJsonNull) default else try { el.asFloat } catch (_: Throwable) { default }
}

internal fun JsonObject.bool(key: String, default: Boolean = false): Boolean {
    val el = get(key) ?: return default
    return if (el.isJsonNull) default else try { el.asBoolean } catch (_: Throwable) { default }
}

internal fun JsonObject.strList(key: String): List<String> {
    val arr = getAsJsonArray(key) ?: return emptyList()
    return arr.mapNotNull { if (it.isJsonNull) null else try { it.asString } catch (_: Throwable) { null } }
}

// ==================== Editor / Lyric Models ====================

@Immutable
data class RubySegment(
    val text: String,
    val ruby: String? = null
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("text", text)
        if (!ruby.isNullOrEmpty()) addProperty("ruby", ruby)
    }

    companion object {
        fun fromJson(o: JsonObject): RubySegment = RubySegment(
            text = o.str("text"),
            ruby = o.strOrNull("ruby")
        )
    }
}

@Immutable
data class LyricLine(
    val id: String,
    val segments: List<RubySegment>,
    val translation: String = "",
    val note: String? = null
) {
    val plainText: String get() = segments.joinToString("") { it.text }

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        add("segments", JsonArray().apply { segments.forEach { add(it.toJson()) } })
        addProperty("translation", translation)
        if (!note.isNullOrEmpty()) addProperty("note", note)
    }

    companion object {
        fun fromJson(o: JsonObject): LyricLine {
            val segs = o.getAsJsonArray("segments")
                ?.mapNotNull { if (it.isJsonObject) RubySegment.fromJson(it.asJsonObject) else null }
                ?.takeIf { it.isNotEmpty() }
                ?: listOf(RubySegment(""))
            return LyricLine(
                id = o.str("id"),
                segments = segs,
                translation = o.str("translation"),
                note = o.strOrNull("note")
            )
        }
    }
}

@Immutable
data class LyricStanza(
    val id: String,
    val title: String = "",
    val collapsed: Boolean = false,
    val lines: List<LyricLine>
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        if (title.isNotEmpty()) addProperty("title", title)
        addProperty("collapsed", collapsed)
        add("lines", JsonArray().apply { lines.forEach { add(it.toJson()) } })
    }

    companion object {
        fun fromJson(o: JsonObject): LyricStanza {
            val ls = o.getAsJsonArray("lines")
                ?.mapNotNull { if (it.isJsonObject) LyricLine.fromJson(it.asJsonObject) else null }
                .orEmpty()
            return LyricStanza(
                id = o.str("id"),
                title = o.str("title"),
                collapsed = o.bool("collapsed", false),
                lines = ls
            )
        }
    }
}

@Immutable
sealed class LyricBlock {
    abstract val id: String
    abstract fun toJson(): JsonObject

    @Immutable
    data class StanzaBlock(
        override val id: String,
        val stanza: LyricStanza
    ) : LyricBlock() {
        override fun toJson(): JsonObject = JsonObject().apply {
            addProperty("id", id)
            addProperty("type", "stanza")
            add("stanza", stanza.toJson())
        }
    }

    @Immutable
    data class SectionBlock(
        override val id: String,
        val title: String = "大段",
        val collapsed: Boolean = false,
        val stanzas: List<LyricStanza>
    ) : LyricBlock() {
        override fun toJson(): JsonObject = JsonObject().apply {
            addProperty("id", id)
            addProperty("type", "section")
            addProperty("title", title)
            addProperty("collapsed", collapsed)
            add("stanzas", JsonArray().apply { stanzas.forEach { add(it.toJson()) } })
        }
    }

    companion object {
        fun fromJson(o: JsonObject): LyricBlock? {
            val id = o.str("id")
            val type = o.str("type", "stanza")
            return if (type == "section") {
                val stanzas = o.getAsJsonArray("stanzas")
                    ?.mapNotNull { if (it.isJsonObject) LyricStanza.fromJson(it.asJsonObject) else null }
                    .orEmpty()
                SectionBlock(
                    id = id,
                    title = o.str("title", "大段"),
                    collapsed = o.bool("collapsed", false),
                    stanzas = stanzas
                )
            } else {
                val stzObj = o.getAsJsonObject("stanza") ?: return null
                StanzaBlock(id = id, stanza = LyricStanza.fromJson(stzObj))
            }
        }
    }
}

data class ScrapedSourceSnapshot(
    val source: String,
    val label: String,
    val url: String? = null,
    val manualUrl: String? = null,
    val status: String = "ok",
    val message: String? = null,
    val hasRuby: Boolean = false,
    val lineCount: Int = 0,
    val rawJson: JsonObject
) {
    fun toJson(): JsonObject = rawJson.deepCopy()

    companion object {
        fun fromJson(o: JsonObject): ScrapedSourceSnapshot = ScrapedSourceSnapshot(
            source = o.str("source"),
            label = o.str("label", o.str("source")),
            url = o.strOrNull("url"),
            manualUrl = o.strOrNull("manualUrl"),
            status = o.str("status", "ok"),
            message = o.strOrNull("message"),
            hasRuby = o.bool("hasRuby", false),
            lineCount = o.int("lineCount", 0),
            rawJson = o.deepCopy()
        )
    }
}

data class SongProject(
    val id: String,
    val kind: String = "project",
    val title: String,
    val translatedTitle: String = "",
    val artist: String = "",
    val vocalist: String = "",
    val album: String = "",
    val coverUrl: String = "",
    val youtubeUrl: String = "",
    val sourceUrlsJson: JsonObject = JsonObject(),
    val blocks: List<LyricBlock> = emptyList(),
    val scrapedSources: List<ScrapedSourceSnapshot> = emptyList(),
    val tags: List<String> = emptyList(),
    val createdAt: String = "",
    val updatedAt: String = ""
) {
    fun toSummary(): SongProjectSummary {
        var stanzaCount = 0
        var lineCount = 0
        var translatedCount = 0
        fun countStz(s: LyricStanza) {
            stanzaCount++
            lineCount += s.lines.size
            translatedCount += s.lines.count { it.translation.isNotBlank() }
        }
        blocks.forEach { b ->
            when (b) {
                is LyricBlock.StanzaBlock -> countStz(b.stanza)
                is LyricBlock.SectionBlock -> b.stanzas.forEach(::countStz)
            }
        }
        return SongProjectSummary(
            id = id,
            kind = kind,
            title = title,
            translatedTitle = translatedTitle,
            artist = artist,
            vocalist = vocalist,
            album = album,
            coverUrl = coverUrl,
            youtubeUrl = youtubeUrl,
            stanzaCount = stanzaCount,
            lineCount = lineCount,
            translatedCount = translatedCount,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("kind", kind)
        addProperty("title", title)
        addProperty("translatedTitle", translatedTitle)
        addProperty("artist", artist)
        addProperty("vocalist", vocalist)
        addProperty("album", album)
        addProperty("coverUrl", coverUrl)
        addProperty("youtubeUrl", youtubeUrl)
        add("sourceUrls", sourceUrlsJson.deepCopy())
        add("blocks", JsonArray().apply { blocks.forEach { add(it.toJson()) } })
        add("scrapedSources", JsonArray().apply { scrapedSources.forEach { add(it.toJson()) } })
        add("tags", JsonArray().apply { tags.forEach { add(it) } })
        if (createdAt.isNotEmpty()) addProperty("createdAt", createdAt)
        if (updatedAt.isNotEmpty()) addProperty("updatedAt", updatedAt)
    }

    companion object {
        fun fromJson(o: JsonObject): SongProject {
            val blks = o.getAsJsonArray("blocks")
                ?.mapNotNull { if (it.isJsonObject) LyricBlock.fromJson(it.asJsonObject) else null }
                .orEmpty()
            val snaps = o.getAsJsonArray("scrapedSources")
                ?.mapNotNull { if (it.isJsonObject) ScrapedSourceSnapshot.fromJson(it.asJsonObject) else null }
                .orEmpty()
            val srcUrls = o.getAsJsonObject("sourceUrls")?.deepCopy() ?: JsonObject()
            return SongProject(
                id = o.str("id"),
                kind = o.str("kind", "project"),
                title = o.str("title"),
                translatedTitle = o.str("translatedTitle"),
                artist = o.str("artist"),
                vocalist = o.str("vocalist"),
                album = o.str("album"),
                coverUrl = o.str("coverUrl"),
                youtubeUrl = o.str("youtubeUrl"),
                sourceUrlsJson = srcUrls,
                blocks = blks,
                scrapedSources = snaps,
                tags = o.strList("tags"),
                createdAt = o.str("createdAt"),
                updatedAt = o.str("updatedAt")
            )
        }
    }
}

// ==================== Quick Dictionary Preview Models ====================

@Immutable
data class TextSpan(
    val start: Int,
    val end: Int,
    val text: String = ""
)

data class DictQuickEntry(
    val dictTitle: String,
    val expression: String,
    val reading: String,
    val tags: List<String>,
    val pitches: List<Int>,
    val frequencies: List<String>,
    val glossSummaries: List<String>,
    val deinflectReasons: List<String>
)

data class DictQuickResult(
    val query: String,
    val offset: Int,
    val matchedSpan: TextSpan? = null,
    val entries: List<DictQuickEntry> = emptyList(),
    val kanjiSummaries: List<String> = emptyList()
)

fun extractPlainGlossText(el: JsonElement, maxDepth: Int = 10): String {
    if (maxDepth <= 0 || el.isJsonNull) return ""
    return when {
        el.isJsonPrimitive -> el.asString
        el.isJsonArray -> {
            el.asJsonArray.mapNotNull {
                val t = extractPlainGlossText(it, maxDepth - 1).trim()
                t.takeIf { s -> s.isNotEmpty() }
            }.joinToString(" ")
        }
        el.isJsonObject -> {
            val obj = el.asJsonObject
            val tag = obj.get("tag")?.asString ?: ""
            val content = obj.get("content")
            val text = if (content != null) extractPlainGlossText(content, maxDepth - 1) else ""
            when (tag) {
                "br" -> "\n"
                "li" -> if (text.isNotBlank()) "• ${text.trim()}\n" else ""
                "div", "p", "tr" -> if (text.isNotBlank()) "${text.trim()}\n" else ""
                "rt" -> "" // omit inline furigana clutter in compact preview
                "th", "td" -> if (text.isNotBlank()) "${text.trim()} " else ""
                else -> text
            }
        }
        else -> ""
    }
}

fun parseDictQuickResult(o: JsonObject): DictQuickResult {
    val query = o.str("query")
    val offset = o.int("offset", 0)
    val spanObj = o.getAsJsonObject("matchedSpan")
    val span = spanObj?.let {
        TextSpan(
            start = it.int("start", offset),
            end = it.int("end", offset),
            text = it.str("text")
        )
    }
    val entries = o.getAsJsonArray("entries")?.mapNotNull { el ->
        if (!el.isJsonObject) return@mapNotNull null
        val eo = el.asJsonObject
        val defTags = eo.strList("definitionTags")
        val termTags = eo.strList("termTags")
        val tags = (defTags + termTags).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(5)
        val pitches = eo.getAsJsonArray("pitches")
            ?.mapNotNull { if (it.isJsonObject) it.asJsonObject.int("position", -1).takeIf { p -> p >= 0 } else null }
            ?.distinct()
            ?.take(3)
            .orEmpty()
        val freqs = eo.getAsJsonArray("frequencies")
            ?.mapNotNull { if (it.isJsonObject) it.asJsonObject.strOrNull("displayValue") else null }
            ?.distinct()
            ?.take(3)
            .orEmpty()
        val glosses = eo.getAsJsonArray("glossary")?.mapNotNull { g ->
            extractPlainGlossText(g)
                .replace(Regex("[ \\t]+"), " ")
                .replace(Regex("\\n{2,}"), "\n")
                .trim()
                .takeIf { it.isNotEmpty() }
                ?.let { if (it.length > 260) it.take(260) + "…" else it }
        }?.take(4).orEmpty()
        DictQuickEntry(
            dictTitle = eo.str("dictTitle"),
            expression = eo.str("expression"),
            reading = eo.str("reading"),
            tags = tags,
            pitches = pitches,
            frequencies = freqs,
            glossSummaries = glosses,
            deinflectReasons = eo.strList("deinflectReasons")
        )
    }?.take(24).orEmpty()

    val kanji = o.getAsJsonArray("kanji")?.mapNotNull { el ->
        if (!el.isJsonObject) return@mapNotNull null
        val ko = el.asJsonObject
        val ch = ko.str("character")
        val meanings = ko.strList("meanings").take(3).joinToString(" / ")
        val on = ko.strList("onyomi").take(2).joinToString("・")
        val kun = ko.strList("kunyomi").take(2).joinToString("・")
        val parts = listOfNotNull(
            on.takeIf { it.isNotEmpty() }?.let { "音:$it" },
            kun.takeIf { it.isNotEmpty() }?.let { "训:$it" },
            meanings.takeIf { it.isNotEmpty() }
        )
        if (ch.isEmpty() || parts.isEmpty()) null else "$ch · ${parts.joinToString("  ")}"
    }?.distinct()?.take(4).orEmpty()

    return DictQuickResult(
        query = query,
        offset = offset,
        matchedSpan = span,
        entries = entries,
        kanjiSummaries = kanji
    )
}

// ==================== Full Dictionary / Search / AI Models ====================

@Immutable
data class DictTokenInfo(
    val surface: String,
    val basicForm: String,
    val reading: String,
    val pos: String,
    val start: Int,
    val end: Int
)

@Immutable
data class PitchInfo(
    val dictId: String,
    val dictTitle: String,
    val reading: String,
    val position: Int
)

@Immutable
data class FreqInfo(
    val dictId: String,
    val dictTitle: String,
    val displayValue: String
)

@Immutable
data class DictFullEntry(
    val dictId: String,
    val dictTitle: String,
    val dictPriority: Int,
    val expression: String,
    val reading: String,
    val definitionTags: List<String>,
    val termTags: List<String>,
    val score: Int,
    val glossaryJson: JsonArray,
    val deinflectReasons: List<String>,
    val matchedText: String,
    val matchedLength: Int,
    val pitches: List<PitchInfo>,
    val frequencies: List<FreqInfo>,
    val sequence: Long = 0L
)

@Immutable
data class DictKanjiEntry(
    val dictId: String,
    val dictTitle: String,
    val character: String,
    val onyomi: List<String>,
    val kunyomi: List<String>,
    val meanings: List<String>
)

data class DictLookupPayload(
    val query: String,
    val offset: Int,
    val matchedSpan: TextSpan? = null,
    val tokens: List<DictTokenInfo> = emptyList(),
    val entries: List<DictFullEntry> = emptyList(),
    val kanji: List<DictKanjiEntry> = emptyList(),
    val rawJson: JsonObject = JsonObject()
)

fun parseDictLookupPayload(o: JsonObject): DictLookupPayload {
    val query = o.str("query")
    val offset = o.int("offset", 0)
    val span = o.getAsJsonObject("matchedSpan")?.let {
        TextSpan(
            start = it.int("start", offset),
            end = it.int("end", offset),
            text = it.str("text")
        )
    }
    val tokens = o.getAsJsonArray("tokens")?.mapNotNull { el ->
        if (!el.isJsonObject) return@mapNotNull null
        val t = el.asJsonObject
        DictTokenInfo(
            surface = t.str("surface"),
            basicForm = t.str("basicForm"),
            reading = t.str("reading"),
            pos = t.str("pos"),
            start = t.int("start", 0),
            end = t.int("end", 0)
        )
    }.orEmpty()
    val entries = o.getAsJsonArray("entries")?.mapNotNull { el ->
        if (!el.isJsonObject) return@mapNotNull null
        val e = el.asJsonObject
        val pitches = e.getAsJsonArray("pitches")?.mapNotNull { pe ->
            if (!pe.isJsonObject) return@mapNotNull null
            val p = pe.asJsonObject
            PitchInfo(
                dictId = p.str("dictId"),
                dictTitle = p.str("dictTitle"),
                reading = p.str("reading"),
                position = p.int("position", 0)
            )
        }.orEmpty()
        val freqs = e.getAsJsonArray("frequencies")?.mapNotNull { fe ->
            if (!fe.isJsonObject) return@mapNotNull null
            val f = fe.asJsonObject
            FreqInfo(
                dictId = f.str("dictId"),
                dictTitle = f.str("dictTitle"),
                displayValue = f.str("displayValue")
            )
        }.orEmpty()
        val gloss = e.getAsJsonArray("glossary") ?: JsonArray()
        DictFullEntry(
            dictId = e.str("dictId"),
            dictTitle = e.str("dictTitle"),
            dictPriority = e.int("dictPriority", 100),
            expression = e.str("expression"),
            reading = e.str("reading"),
            definitionTags = e.strList("definitionTags"),
            termTags = e.strList("termTags"),
            score = e.int("score", 0),
            glossaryJson = gloss,
            deinflectReasons = e.strList("deinflectReasons"),
            matchedText = e.str("matchedText"),
            matchedLength = e.int("matchedLength", 0),
            pitches = pitches,
            frequencies = freqs,
            sequence = e.get("sequence")?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asLong ?: 0L
        )
    }.orEmpty()
    val kanji = o.getAsJsonArray("kanji")?.mapNotNull { el ->
        if (!el.isJsonObject) return@mapNotNull null
        val k = el.asJsonObject
        DictKanjiEntry(
            dictId = k.str("dictId"),
            dictTitle = k.str("dictTitle"),
            character = k.str("character"),
            onyomi = k.strList("onyomi"),
            kunyomi = k.strList("kunyomi"),
            meanings = k.strList("meanings")
        )
    }.orEmpty()
    return DictLookupPayload(
        query = query,
        offset = offset,
        matchedSpan = span,
        tokens = tokens,
        entries = entries,
        kanji = kanji,
        rawJson = o
    )
}

@Immutable
data class SavedVocabItem(
    val expression: String,
    val reading: String,
    val summary: String = "",
    val savedAt: String = ""
) {
    val key: String get() = "$expression|$reading"

    companion object {
        fun fromJson(o: JsonObject): SavedVocabItem = SavedVocabItem(
            expression = o.str("expression"),
            reading = o.str("reading"),
            summary = o.str("summary"),
            savedAt = o.str("savedAt")
        )
    }
}

@Immutable
data class LyricSearchHit(
    val projectId: String,
    val kind: String,
    val title: String,
    val translatedTitle: String,
    val artist: String,
    val coverUrl: String,
    val blockId: String,
    val stanzaId: String,
    val lineId: String,
    val lineIndex: Int,
    val jpText: String,
    val segments: List<RubySegment>,
    val translation: String,
    val prevJp: String? = null,
    val nextJp: String? = null,
    val matchedJpSpan: TextSpan? = null,
    val matchedZhSpan: TextSpan? = null,
    val matchBadge: String? = null
) {
    companion object {
        private fun parseSpan(o: JsonObject?): TextSpan? {
            if (o == null) return null
            val s = o.int("start", -1)
            val e = o.int("end", -1)
            if (s < 0 || e <= s) return null
            return TextSpan(start = s, end = e, text = o.str("text"))
        }

        fun fromJson(o: JsonObject): LyricSearchHit {
            val segs = o.getAsJsonArray("segments")
                ?.mapNotNull { if (it.isJsonObject) RubySegment.fromJson(it.asJsonObject) else null }
                .orEmpty()
            return LyricSearchHit(
                projectId = o.str("projectId"),
                kind = o.str("kind", "project"),
                title = o.str("title"),
                translatedTitle = o.str("translatedTitle"),
                artist = o.str("artist"),
                coverUrl = o.str("coverUrl"),
                blockId = o.str("blockId"),
                stanzaId = o.str("stanzaId"),
                lineId = o.str("lineId"),
                lineIndex = o.int("lineIndex", 0),
                jpText = o.str("jpText"),
                segments = segs,
                translation = o.str("translation"),
                prevJp = o.strOrNull("prevJp"),
                nextJp = o.strOrNull("nextJp"),
                matchedJpSpan = parseSpan(o.getAsJsonObject("matchedJpSpan")),
                matchedZhSpan = parseSpan(o.getAsJsonObject("matchedZhSpan")),
                matchBadge = o.strOrNull("matchBadge")
            )
        }
    }
}

@Immutable
data class AiChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val createdAt: String = ""
)

@Immutable
data class AiChatSessionSummary(
    val id: String,
    val projectId: String,
    val projectTitle: String,
    val title: String,
    val providerId: String,
    val model: String,
    val messageCount: Int,
    val preview: String,
    val createdAt: String,
    val updatedAt: String
) {
    companion object {
        fun fromJson(o: JsonObject): AiChatSessionSummary = AiChatSessionSummary(
            id = o.str("id"),
            projectId = o.str("projectId"),
            projectTitle = o.str("projectTitle"),
            title = o.str("title"),
            providerId = o.str("providerId"),
            model = o.str("model"),
            messageCount = o.int("messageCount", 0),
            preview = o.str("preview"),
            createdAt = o.str("createdAt"),
            updatedAt = o.str("updatedAt")
        )
    }
}
