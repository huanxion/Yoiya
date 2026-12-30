package com.yoiya.app.repo

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.ai.AiTranslateService
import com.yoiya.app.backup.BackupCategory
import com.yoiya.app.backup.BackupExportOptions
import com.yoiya.app.backup.BackupExportResult
import com.yoiya.app.backup.BackupExportService
import com.yoiya.app.backup.BackupInspectResult
import com.yoiya.app.backup.BackupProgress
import com.yoiya.app.backup.BackupRestoreService
import com.yoiya.app.backup.MergeConflictPolicy
import com.yoiya.app.backup.RestorePointInfo
import com.yoiya.app.backup.RestorePointManager
import com.yoiya.app.backup.RestoreResult
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictLookupOptions
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.DictStorageMigrator
import com.yoiya.app.dict.DictionaryService
import com.yoiya.app.dict.ExportedDictPackage
import com.yoiya.app.dict.FushiBlobReader
import com.yoiya.app.dict.ImportedDictResult
import com.yoiya.app.dict.JapaneseAnalyzer
import com.yoiya.app.dict.MigrationProgress
import com.yoiya.app.dict.RubyReadingSpan
import com.yoiya.app.model.AiChatMessage
import com.yoiya.app.model.AiChatSessionSummary
import com.yoiya.app.model.AiProviderConfig
import com.yoiya.app.model.AppSettings
import com.yoiya.app.model.CoverEnrichJobStatus
import com.yoiya.app.model.DictJobStatus
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.app.model.DictQuickResult
import com.yoiya.app.model.DictionaryInfo
import com.yoiya.app.model.EditorPosition
import com.yoiya.app.model.ImportReferenceResult
import com.yoiya.app.model.LastCoverColorState
import com.yoiya.app.model.LyricBlock
import com.yoiya.app.model.LyricSearchHit
import com.yoiya.app.model.ManualSearchLink
import com.yoiya.app.model.PickedFileData
import com.yoiya.app.model.RecommendedPack
import com.yoiya.app.model.RubySegment
import com.yoiya.app.model.SavedVocabItem
import com.yoiya.app.model.ScrapeResultPayload
import com.yoiya.app.model.ScrapedSourceSnapshot
import com.yoiya.app.model.SongProject
import com.yoiya.app.model.SongProjectSummary
import com.yoiya.app.model.SongSearchCandidate
import com.yoiya.app.model.SongSearchPayload
import com.yoiya.app.model.parseDictLookupPayload
import com.yoiya.app.model.parseDictQuickResult
import com.yoiya.app.packs.PackBuildOptions
import com.yoiya.app.packs.PackBuildResult
import com.yoiya.app.packs.PackBuilderService
import com.yoiya.app.packs.PackCatalog
import com.yoiya.app.packs.PackCatalogItem
import com.yoiya.app.packs.PackCatalogService
import com.yoiya.app.packs.PackInstallProgress
import com.yoiya.app.packs.PackInstallResult
import com.yoiya.app.packs.PackInstallerService
import com.yoiya.app.packs.PackSourceConfig
import com.yoiya.app.packs.PackSourceStore
import com.yoiya.app.scrape.LyricsScraperService
import com.yoiya.app.sync.LanInterconnectStore
import com.yoiya.app.sync.LanSyncHostServer
import com.yoiya.app.sync.PairedPeerInfo
import com.yoiya.app.sync.SyncCompareAction
import com.yoiya.app.sync.SyncConfig
import com.yoiya.app.sync.SyncConfigStore
import com.yoiya.app.sync.SyncDiffPreview
import com.yoiya.app.sync.SyncOrchestrator
import com.yoiya.app.sync.SyncProgress
import com.yoiya.app.sync.SyncRunReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.Call
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext

data class InitialSnapshot(
    val settings: AppSettings,
    val projects: List<SongProjectSummary>,
    val lastCoverColor: LastCoverColorState? = null
)

class YoiyaRepository(
    val localDb: LocalDb,
    val blobReader: FushiBlobReader,
    val dictService: DictionaryService,
    val scraper: LyricsScraperService,
    val ai: AiTranslateService,
    val runtimeLabel: String
) {
    val dataDir: File get() = localDb.dataDir
    val coversDir: File get() = localDb.coversDir

    private val kvLastCoverColor = "last_cover_color_state"

    // ==================== Projects ====================

    suspend fun loadInitialSnapshot(kind: String): InitialSnapshot =
        withContext(Dispatchers.IO) {
            purgeLegacyBuiltinDictionariesInternal()
            val loadedSettings = getSettingsInternal()
            val loadedProjects = localDb.listProjects(kind).mapNotNull {
                if (it.isJsonObject) SongProjectSummary.fromJson(it.asJsonObject) else null
            }
            val lastCover = getLastCoverColorStateInternal()
            InitialSnapshot(
                settings = loadedSettings,
                projects = loadedProjects,
                lastCoverColor = lastCover
            )
        }

    private fun getLastCoverColorStateInternal(): LastCoverColorState? {
        return try {
            val raw = localDb.getDeviceKv(kvLastCoverColor) ?: return null
            val el = JsonParser.parseString(raw)
            if (!el.isJsonObject) return null
            val state = LastCoverColorState.fromJson(el.asJsonObject)
            if (state.projectId.isBlank() && state.coverUrl.isBlank() && state.seedHex.isBlank()) null else state
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun saveLastCoverColorState(state: LastCoverColorState) = withContext(Dispatchers.IO) {
        try {
            localDb.setDeviceKv(kvLastCoverColor, state.toJson().toString())
        } catch (_: Throwable) {
        }
    }

    suspend fun listProjects(kind: String): List<SongProjectSummary> = withContext(Dispatchers.IO) {
        localDb.listProjects(kind).mapNotNull {
            if (it.isJsonObject) SongProjectSummary.fromJson(it.asJsonObject) else null
        }
    }

    suspend fun updateProjectInfo(
        id: String,
        title: String,
        translatedTitle: String,
        artist: String,
        vocalist: String,
        album: String,
        coverUrl: String,
        youtubeUrl: String,
        kind: String
    ): Unit = withContext(Dispatchers.IO) {
        val existing = localDb.getProject(id) ?: error("未找到该项目")
        val effectiveCover = scraper.localizeCoverUrl(coverUrl)
        existing.addProperty("title", title)
        existing.addProperty("translatedTitle", translatedTitle)
        existing.addProperty("artist", artist)
        existing.addProperty("vocalist", vocalist)
        existing.addProperty("album", album)
        existing.addProperty("coverUrl", effectiveCover)
        existing.addProperty("youtubeUrl", youtubeUrl)
        existing.addProperty("kind", if (kind == "reference") "reference" else "project")
        localDb.saveProject(existing)
    }

    suspend fun moveProjectKind(id: String, nextKind: String): Unit = withContext(Dispatchers.IO) {
        val existing = localDb.getProject(id) ?: error("未找到该项目")
        existing.addProperty("kind", if (nextKind == "reference") "reference" else "project")
        localDb.saveProject(existing)
    }

    suspend fun deleteProject(id: String): Boolean = withContext(Dispatchers.IO) {
        val kind = localDb.getProject(id)?.get("kind")?.asString ?: "project"
        val deleted = localDb.deleteProject(id)
        if (deleted) {
            val deviceId = SyncConfigStore.load(localDb).deviceId
            localDb.recordTombstone(kind, id, deviceId)
        }
        deleted
    }

    suspend fun listAllEditorPositions(): Map<String, EditorPosition> = withContext(Dispatchers.IO) {
        val out = LinkedHashMap<String, EditorPosition>()
        for (obj in localDb.listAllEditorPositions()) {
            val pos = EditorPosition.fromJson(obj)
            if (pos.projectId.isNotBlank()) out[pos.projectId] = pos
        }
        out
    }

    suspend fun getEditorPosition(projectId: String): EditorPosition? = withContext(Dispatchers.IO) {
        localDb.getEditorPosition(projectId)?.let { EditorPosition.fromJson(it) }
    }

    suspend fun saveEditorPosition(
        projectId: String,
        lastLineId: String,
        blockIndex: Int,
        scrollOffset: Int
    ): Unit = withContext(Dispatchers.IO) {
        if (projectId.isNotBlank()) {
            localDb.saveEditorPosition(projectId, lastLineId, blockIndex, scrollOffset)
        }
    }

    suspend fun getProject(id: String): SongProject? = withContext(Dispatchers.IO) {
        localDb.getProject(id)?.let { SongProject.fromJson(it) }
    }

    suspend fun saveProject(project: SongProject): SongProject = withContext(Dispatchers.IO) {
        val saved = localDb.saveProject(project.toJson())
        SongProject.fromJson(saved)
    }

    suspend fun annotateLines(lines: List<String>): List<List<RubySegment>> =
        withContext(Dispatchers.IO) {
            lines.map { line ->
                if (line.isBlank()) listOf(RubySegment(""))
                else JapaneseAnalyzer.annotateJapaneseLine(line).map { RubySegment(it.text, it.ruby) }
            }
        }

    suspend fun enrichSingleCover(id: String): SongProject? = withContext(Dispatchers.IO) {
        val proj = localDb.getProject(id) ?: return@withContext null
        val title = proj.get("title")?.asString ?: ""
        val trTitle = proj.get("translatedTitle")?.asString ?: ""
        val artist = proj.get("artist")?.asString ?: ""
        val existingCover = (proj.get("coverUrl")?.asString ?: "").trim()
        // First try localizing the existing remote/inline cover without replacing it
        if (existingCover.startsWith("http://", ignoreCase = true) ||
            existingCover.startsWith("https://", ignoreCase = true) ||
            existingCover.startsWith("data:image/", ignoreCase = true)
        ) {
            val localized = scraper.localizeCoverUrl(existingCover)
            if (isValidLocalCover(localized)) {
                proj.addProperty("coverUrl", localized)
                return@withContext SongProject.fromJson(localDb.saveProject(proj))
            }
        }
        val queries = buildCoverSearchQueries(title, artist, trTitle)
        if (queries.isEmpty()) return@withContext null
        val includeQq = getSettingsInternal().enabledLyricSources.let { it.isEmpty() || "qq" in it }
        var pickedObj: Pair<JsonObject, String>? = null
        for (query in queries) {
            val res = scraper.searchSongsMultiSource(query, includeQq)
            val cands = res.getAsJsonArray("candidates") ?: JsonArray()
            val hit = downloadFirstValidCandidateCover(cands)
            if (hit != null) {
                pickedObj = hit
                break
            }
        }
        val (picked, localCover) = pickedObj ?: return@withContext null
        proj.addProperty("coverUrl", localCover)
        if (artist.isBlank()) picked.get("artist")?.asString?.takeIf { it.isNotBlank() }?.let { proj.addProperty("artist", it) }
        if ((proj.get("vocalist")?.asString ?: "").isBlank()) picked.get("vocalist")?.asString?.takeIf { it.isNotBlank() }?.let { proj.addProperty("vocalist", it) }
        if ((proj.get("album")?.asString ?: "").isBlank()) picked.get("album")?.asString?.takeIf { it.isNotBlank() }?.let { proj.addProperty("album", it) }
        if ((proj.get("youtubeUrl")?.asString ?: "").isBlank()) picked.get("youtubeUrl")?.asString?.takeIf { it.isNotBlank() }?.let { proj.addProperty("youtubeUrl", it) }
        SongProject.fromJson(localDb.saveProject(proj))
    }

    suspend fun rebuildFromSnapshot(
        chosen: ScrapedSourceSnapshot,
        all: List<ScrapedSourceSnapshot>
    ): List<LyricBlock> = withContext(Dispatchers.IO) {
        val allArr = JsonArray().apply { all.forEach { add(it.toJson()) } }
        val blocksArr = scraper.buildBlocksFromSnapshot(chosen.toJson(), allArr)
        blocksArr.mapNotNull { if (it.isJsonObject) LyricBlock.fromJson(it.asJsonObject) else null }
    }

    suspend fun parseManualLyrics(
        content: String,
        label: String,
        existing: List<ScrapedSourceSnapshot>
    ): Pair<List<LyricBlock>, ScrapedSourceSnapshot> = withContext(Dispatchers.IO) {
        val existingArr = JsonArray().apply { existing.forEach { add(it.toJson()) } }
        val res = scraper.parseManualPastedLyrics(content, label, existingArr)
        val blocksArr = res.getAsJsonArray("blocks") ?: JsonArray()
        val blocks = blocksArr.mapNotNull { if (it.isJsonObject) LyricBlock.fromJson(it.asJsonObject) else null }
        val snapObj = res.getAsJsonObject("snapshot") ?: error("解析未返回快照")
        blocks to ScrapedSourceSnapshot.fromJson(snapObj)
    }

    private fun buildLookupOptions(
        standaloneQuery: Boolean,
        rubyReadings: List<RubyReadingSpan>,
        primaryReading: String?
    ): DictLookupOptions {
        val s = getSettingsInternal()
        return DictLookupOptions(
            standaloneQuery = standaloneQuery,
            frequencyMode = s.dictFreqSortMode,
            frequencyDictId = s.dictFreqSortDictId,
            primaryReading = primaryReading,
            rubyReadings = rubyReadings
        )
    }

    suspend fun lookupDictionaryQuick(
        query: String,
        offset: Int,
        standaloneQuery: Boolean = false,
        rubyReadings: List<RubyReadingSpan> = emptyList(),
        primaryReading: String? = null
    ): DictQuickResult =
        withContext(Dispatchers.IO) {
            val opts = buildLookupOptions(standaloneQuery, rubyReadings, primaryReading)
            parseDictQuickResult(dictService.lookupDictionary(query, offset, opts))
        }

    suspend fun lookupDictionaryFull(
        query: String,
        offset: Int,
        standaloneQuery: Boolean = false,
        rubyReadings: List<RubyReadingSpan> = emptyList(),
        primaryReading: String? = null
    ): DictLookupPayload =
        withContext(Dispatchers.IO) {
            val opts = buildLookupOptions(standaloneQuery, rubyReadings, primaryReading)
            parseDictLookupPayload(dictService.lookupDictionary(query, offset, opts))
        }

    @Volatile
    private var cachedDictStyles: Map<String, String>? = null

    fun invalidateDictStylesCache() {
        cachedDictStyles = null
    }

    suspend fun getAllDictionaryStyles(forceRefresh: Boolean = false): Map<String, String> =
        withContext(Dispatchers.IO) {
            if (!forceRefresh) {
                cachedDictStyles?.let { return@withContext it }
            }
            val obj = blobReader.getAllDictionaryStyles()
            val map = linkedMapOf<String, String>()
            for ((k, v) in obj.entrySet()) {
                if (v.isJsonPrimitive) map[k] = v.asString
            }
            cachedDictStyles = map
            map
        }

    suspend fun listDictHistory(): List<String> = withContext(Dispatchers.IO) {
        localDb.listDictHistory()
    }

    suspend fun pushDictHistory(term: String): List<String> = withContext(Dispatchers.IO) {
        localDb.pushDictHistory(term)
    }

    suspend fun clearDictHistory(): Unit = withContext(Dispatchers.IO) {
        localDb.clearDictHistory()
    }

    suspend fun listSavedVocab(): List<SavedVocabItem> = withContext(Dispatchers.IO) {
        localDb.listSavedVocab().mapNotNull {
            if (it.isJsonObject) SavedVocabItem.fromJson(it.asJsonObject) else null
        }
    }

    suspend fun toggleSavedVocab(
        expression: String,
        reading: String,
        summary: String
    ): Pair<Boolean, List<SavedVocabItem>> = withContext(Dispatchers.IO) {
        val (saved, arr) = localDb.toggleSavedVocab(expression, reading, summary)
        val list = arr.mapNotNull {
            if (it.isJsonObject) SavedVocabItem.fromJson(it.asJsonObject) else null
        }
        saved to list
    }

    suspend fun searchLyrics(
        query: String,
        scope: String,
        limit: Int = 80,
        morphologicalMatch: Boolean = false,
        advancedSyntax: Boolean = false
    ): List<LyricSearchHit> =
        withContext(Dispatchers.IO) {
            val res = localDb.searchLyrics(
                qRaw = query,
                scope = scope,
                limit = limit,
                morphologicalMatch = morphologicalMatch,
                advancedSyntax = advancedSyntax
            )
            res.getAsJsonArray("hits")?.mapNotNull {
                if (it.isJsonObject) LyricSearchHit.fromJson(it.asJsonObject) else null
            }.orEmpty()
        }

    suspend fun translateWithDeepL(
        text: String,
        targetLang: String,
        sourceLang: String,
        settings: AppSettings
    ): String = withContext(Dispatchers.IO) {
        val res = ai.translateWithDeepL(text, settings.toJson(), targetLang, sourceLang)
        res.get("text")?.asString ?: ""
    }

    suspend fun translateBatchWithDeepL(
        lines: List<String>,
        targetLang: String,
        sourceLang: String,
        settings: AppSettings,
        stanzaIds: List<String>? = null,
        contextText: String? = null,
        onProgress: ((done: Int, total: Int, stage: String) -> Unit)? = null,
        onPartialTranslated: ((Map<Int, String>) -> Unit)? = null
    ): List<String> {
        val callRef = AtomicReference<Call?>(null)
        val job = coroutineContext.job
        val handle = job.invokeOnCompletion { cause ->
            if (cause != null) {
                try {
                    callRef.get()?.cancel()
                } catch (_: Throwable) {
                }
            }
        }
        return try {
            withContext(Dispatchers.IO) {
                ai.translateBatchWithDeepL(
                    lines = lines,
                    settings = settings.toJson(),
                    targetLang = targetLang,
                    sourceLang = sourceLang,
                    stanzaIds = stanzaIds,
                    contextText = contextText,
                    isCancelled = { !isActive },
                    onCallCreated = { call ->
                        callRef.set(call)
                        if (!isActive) call.cancel()
                    },
                    onProgress = { done, total, stage ->
                        if (isActive) onProgress?.invoke(done, total, stage)
                    },
                    onPartialTranslated = { partial ->
                        if (isActive) onPartialTranslated?.invoke(partial)
                    }
                )
            }
        } finally {
            handle.dispose()
        }
    }

    // ==================== AI Chat History ====================

    suspend fun listAiSessions(
        projectId: String? = null,
        standaloneOnly: Boolean = false,
        limit: Int = 200
    ): List<AiChatSessionSummary> = withContext(Dispatchers.IO) {
        localDb.listAiSessions(projectId, standaloneOnly, limit).mapNotNull {
            if (it.isJsonObject) AiChatSessionSummary.fromJson(it.asJsonObject) else null
        }
    }

    suspend fun getAiSessionMessages(sessionId: String): List<AiChatMessage> = withContext(Dispatchers.IO) {
        localDb.getAiSessionMessages(sessionId).map { o ->
            AiChatMessage(
                id = o.get("id")?.asString ?: "",
                role = o.get("role")?.asString ?: "user",
                content = o.get("content")?.asString ?: "",
                createdAt = o.get("createdAt")?.asString ?: ""
            )
        }
    }

    suspend fun saveAiSession(
        sessionId: String,
        projectId: String,
        projectTitle: String,
        title: String,
        providerId: String,
        model: String,
        messages: List<AiChatMessage>
    ): AiChatSessionSummary = withContext(Dispatchers.IO) {
        val obj = localDb.upsertAiSessionWithMessages(
            sessionId = sessionId,
            projectId = projectId,
            projectTitle = projectTitle,
            title = title,
            providerId = providerId,
            model = model,
            messages = messages.map { Triple(it.id, it.role, it.content) }
        )
        AiChatSessionSummary.fromJson(obj)
    }

    suspend fun renameAiSession(sessionId: String, newTitle: String): Boolean = withContext(Dispatchers.IO) {
        localDb.renameAiSession(sessionId, newTitle)
    }

    suspend fun deleteAiSession(sessionId: String): Boolean = withContext(Dispatchers.IO) {
        localDb.deleteAiSession(sessionId)
    }

    fun formatProjectExport(
        project: SongProject,
        format: String,
        layout: String
    ): String = if (format == "md") {
        scraper.exportProjectToMarkdown(project.toJson(), layout)
    } else {
        scraper.exportProjectToTxt(project.toJson(), layout)
    }

    suspend fun importReferenceFiles(
        files: List<PickedFileData>,
        annotateRuby: Boolean,
        targetKind: String = "reference"
    ): ImportReferenceResult = withContext(Dispatchers.IO) {
        var count = 0
        val failed = mutableListOf<Pair<String, String>>()
        for (file in files) {
            try {
                val text = file.bytes.toString(Charsets.UTF_8)
                val proj = scraper.parseImportedLyricsText(
                    content = text,
                    filename = file.name,
                    targetKind = targetKind,
                    annotateRuby = annotateRuby
                )
                localDb.saveProject(proj)
                count++
            } catch (err: Throwable) {
                failed.add(file.name to (err.message ?: err.toString()))
            }
        }
        ImportReferenceResult(count = count, failed = failed)
    }

    suspend fun importReferenceDir(
        dirPath: String,
        annotateRuby: Boolean,
        targetKind: String = "reference"
    ): ImportReferenceResult = withContext(Dispatchers.IO) {
        val dir = File(dirPath.trim().trim('"'))
        if (!dir.exists() || !dir.isDirectory) {
            error("目录不存在或无法访问：${dir.path}")
        }
        val txtFiles = dir.listFiles()
            ?.filter { it.isFile && it.name.lowercase().endsWith(".txt") }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        if (txtFiles.isEmpty()) {
            error("该目录下未找到 .txt 歌词文件")
        }
        var count = 0
        val failed = mutableListOf<Pair<String, String>>()
        for (f in txtFiles) {
            try {
                val text = f.readText(Charsets.UTF_8)
                val proj = scraper.parseImportedLyricsText(
                    content = text,
                    filename = f.name,
                    targetKind = targetKind,
                    annotateRuby = annotateRuby
                )
                localDb.saveProject(proj)
                count++
            } catch (err: Throwable) {
                failed.add(f.name to (err.message ?: err.toString()))
            }
        }
        ImportReferenceResult(count = count, failed = failed)
    }

    suspend fun importPastedLyrics(
        content: String,
        targetKind: String,
        title: String,
        translatedTitle: String,
        artist: String = "",
        annotateRuby: Boolean
    ): SongProject = withContext(Dispatchers.IO) {
        val projJson = scraper.parseImportedLyricsText(
            content = content,
            filename = "",
            targetKind = targetKind,
            titleOverride = title,
            translatedTitleOverride = translatedTitle,
            artistOverride = artist,
            annotateRuby = annotateRuby
        )
        SongProject.fromJson(localDb.saveProject(projJson))
    }

    suspend fun searchSongs(query: String): List<SongSearchCandidate> = withContext(Dispatchers.IO) {
        val enabled = getSettingsInternal().enabledLyricSources.toSet()
        val includeQq = enabled.isEmpty() || "qq" in enabled
        val res = scraper.searchSongsMultiSource(query, includeQq)
        val arr = res.getAsJsonArray("candidates") ?: JsonArray()
        arr.mapNotNull { if (it.isJsonObject) SongSearchCandidate.fromJson(it.asJsonObject) else null }
    }

    suspend fun searchSongsDetailed(query: String): SongSearchPayload = withContext(Dispatchers.IO) {
        val enabled = getSettingsInternal().enabledLyricSources.toSet()
        val includeQq = enabled.isEmpty() || "qq" in enabled
        val res = scraper.searchSongsMultiSource(query, includeQq)
        SongSearchPayload.fromJson(res)
    }

    suspend fun fetchSongFull(candidate: SongSearchCandidate): ScrapeResultPayload = withContext(Dispatchers.IO) {
        val s = getSettingsInternal()
        val enabled = s.enabledLyricSources.toSet().ifEmpty { AppSettings.DEFAULT_ENABLED_SOURCES.toSet() }
        val order = s.defaultLyricSourceOrder.ifEmpty { AppSettings.DEFAULT_SOURCE_ORDER }
        val res = scraper.scrapeSongFull(
            candidate = candidate.toJson(),
            sourceOrder = order,
            enabledSources = enabled,
            lyricfindApiKey = s.lyricfindApiKey
        )
        ScrapeResultPayload.fromJson(res)
    }

    suspend fun createProject(
        kind: String = "project",
        title: String,
        translatedTitle: String = "",
        artist: String = "",
        vocalist: String = "",
        album: String = "",
        coverUrl: String = "",
        youtubeUrl: String = "",
        sourceUrlsJson: JsonObject = JsonObject(),
        blocks: List<LyricBlock> = emptyList(),
        scrapedSources: List<ScrapedSourceSnapshot> = emptyList()
    ): SongProject = withContext(Dispatchers.IO) {
        val effectiveCover = if (coverUrl.isNotBlank()) scraper.localizeCoverUrl(coverUrl) else ""
        val obj = JsonObject().apply {
            addProperty("kind", if (kind == "reference") "reference" else "project")
            addProperty("title", title)
            addProperty("translatedTitle", translatedTitle)
            addProperty("artist", artist)
            addProperty("vocalist", vocalist)
            addProperty("album", album)
            addProperty("coverUrl", effectiveCover)
            addProperty("youtubeUrl", youtubeUrl)
            add("sourceUrls", sourceUrlsJson.deepCopy())
            add("blocks", JsonArray().apply { blocks.forEach { add(it.toJson()) } })
            add("scrapedSources", JsonArray().apply { scrapedSources.forEach { add(it.toJson()) } })
        }
        val saved = localDb.saveProject(obj)
        SongProject.fromJson(saved)
    }

    private fun isValidLocalCover(url: String): Boolean {
        if (!url.startsWith("/covers/")) return false
        val rel = url.removePrefix("/covers/").trimStart('/')
        if (rel.isBlank() || rel.contains("..") || rel.contains('\\')) return false
        val f = File(localDb.coversDir, rel)
        return f.exists() && f.isFile && f.length() >= 200L
    }

    private fun needsCoverRepair(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.startsWith("/covers/")) return !isValidLocalCover(trimmed)
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("data:image/", ignoreCase = true)
        ) return true
        return false
    }

    private fun downloadFirstValidCandidateCover(cands: JsonArray): Pair<JsonObject, String>? {
        val tried = hashSetOf<String>()
        for (el in cands) {
            if (tried.size >= 8) break
            if (!el.isJsonObject) continue
            val obj = el.asJsonObject
            val remoteCover = obj.get("coverUrl")?.asString?.trim().orEmpty()
            if (remoteCover.isEmpty() || !tried.add(remoteCover)) continue
            val localCover = scraper.downloadCoverLocally(remoteCover)
            if (isValidLocalCover(localCover)) {
                return obj to localCover
            }
        }
        return null
    }

    /**
     * Silently localizes all lingering `http(s)://` and `data:image/` covers into `/covers/<hash>.<ext>`
     * without making extra search requests or modifying `updated_at` sort order.
     */
    suspend fun healRemoteCoversSilently(): Int = withContext(Dispatchers.IO) {
        val targets = localDb.getAllProjectsFull(null).filter { proj ->
            val u = (proj.get("coverUrl")?.asString ?: "").trim()
            u.startsWith("http://", ignoreCase = true) ||
                u.startsWith("https://", ignoreCase = true) ||
                u.startsWith("data:image/", ignoreCase = true)
        }
        if (targets.isEmpty()) return@withContext 0
        var healed = 0
        for (proj in targets) {
            val id = proj.get("id")?.asString?.takeIf { it.isNotBlank() } ?: continue
            val existingCover = (proj.get("coverUrl")?.asString ?: "").trim()
            val localized = runCatching { scraper.localizeCoverUrl(existingCover) }.getOrDefault("")
            if (isValidLocalCover(localized)) {
                val newHash = localDb.computeProjectContentHash(
                    kind = proj.get("kind")?.asString ?: "project",
                    title = proj.get("title")?.asString ?: "",
                    translatedTitle = proj.get("translatedTitle")?.asString ?: "",
                    artist = proj.get("artist")?.asString ?: "",
                    vocalist = proj.get("vocalist")?.asString ?: "",
                    album = proj.get("album")?.asString ?: "",
                    coverUrl = localized,
                    youtubeUrl = proj.get("youtubeUrl")?.asString ?: "",
                    sourceUrlsJson = (proj.get("sourceUrls")?.takeIf { it.isJsonObject } ?: JsonObject()).toString(),
                    blocksJson = (proj.get("blocks")?.takeIf { it.isJsonArray } ?: JsonArray()).toString(),
                    tagsJson = (proj.get("tags")?.takeIf { it.isJsonArray } ?: JsonArray()).toString()
                )
                localDb.withDb { d ->
                    d.exec(
                        "UPDATE projects SET cover_url = ?, content_hash = ? WHERE id = ?",
                        listOf(localized, newHash, id)
                    )
                }
                healed++
            }
        }
        healed
    }

    suspend fun enrichMissingCovers(
        kind: String,
        onProgress: (CoverEnrichJobStatus) -> Unit
    ): CoverEnrichJobStatus = withContext(Dispatchers.IO) {
        val missing = localDb.getAllProjectsFull(kind).filter {
            needsCoverRepair(it.get("coverUrl")?.asString ?: "")
        }
        if (missing.isEmpty()) {
            val done = CoverEnrichJobStatus(running = false, total = 0, done = 0, found = 0, failed = 0)
            onProgress(done)
            return@withContext done
        }
        val includeQq = getSettingsInternal().enabledLyricSources.let { it.isEmpty() || "qq" in it }
        var doneCount = 0
        var foundCount = 0
        var failedCount = 0
        onProgress(CoverEnrichJobStatus(running = true, total = missing.size, done = 0, found = 0, failed = 0))

        for (proj in missing) {
            val title = proj.get("title")?.asString ?: ""
            val trTitle = proj.get("translatedTitle")?.asString ?: ""
            val artist = proj.get("artist")?.asString ?: ""
            val existingCover = (proj.get("coverUrl")?.asString ?: "").trim()
            onProgress(
                CoverEnrichJobStatus(
                    running = true,
                    total = missing.size,
                    done = doneCount,
                    found = foundCount,
                    failed = failedCount,
                    currentTitle = title.ifBlank { trTitle }
                )
            )
            try {
                // First try localizing the user's existing remote/inline cover without replacing it
                if (existingCover.startsWith("http://", ignoreCase = true) ||
                    existingCover.startsWith("https://", ignoreCase = true) ||
                    existingCover.startsWith("data:image/", ignoreCase = true)
                ) {
                    val localized = scraper.localizeCoverUrl(existingCover)
                    if (isValidLocalCover(localized)) {
                        proj.addProperty("coverUrl", localized)
                        localDb.saveProject(proj)
                        foundCount++
                        doneCount++
                        continue
                    }
                }
                val queries = buildCoverSearchQueries(title, artist, trTitle)
                if (queries.isNotEmpty()) {
                    var pickedPair: Pair<JsonObject, String>? = null
                    for (query in queries) {
                        val res = scraper.searchSongsMultiSource(query, includeQq)
                        val cands = res.getAsJsonArray("candidates") ?: JsonArray()
                        val hit = downloadFirstValidCandidateCover(cands)
                        if (hit != null) {
                            pickedPair = hit
                            break
                        }
                    }
                    if (pickedPair != null) {
                        val (picked, localCover) = pickedPair
                        proj.addProperty("coverUrl", localCover)
                        if (artist.isBlank()) picked.get("artist")?.asString?.takeIf { it.isNotBlank() }?.let { proj.addProperty("artist", it) }
                        if ((proj.get("vocalist")?.asString ?: "").isBlank()) picked.get("vocalist")?.asString?.takeIf { it.isNotBlank() }?.let { proj.addProperty("vocalist", it) }
                        if ((proj.get("album")?.asString ?: "").isBlank()) picked.get("album")?.asString?.takeIf { it.isNotBlank() }?.let { proj.addProperty("album", it) }
                        if ((proj.get("youtubeUrl")?.asString ?: "").isBlank()) picked.get("youtubeUrl")?.asString?.takeIf { it.isNotBlank() }?.let { proj.addProperty("youtubeUrl", it) }
                        localDb.saveProject(proj)
                        foundCount++
                    } else {
                        failedCount++
                    }
                } else {
                    failedCount++
                }
            } catch (_: Throwable) {
                failedCount++
            }
            doneCount++
        }
        val finalStatus = CoverEnrichJobStatus(
            running = false,
            total = missing.size,
            done = doneCount,
            found = foundCount,
            failed = failedCount
        )
        onProgress(finalStatus)
        finalStatus
    }

    // ==================== Settings ====================

    private fun getSettingsInternal(): AppSettings = AppSettings.fromJson(localDb.getSettings())

    suspend fun getSettings(): AppSettings = withContext(Dispatchers.IO) {
        getSettingsInternal()
    }

    suspend fun updateSettings(patch: JsonObject): AppSettings = withContext(Dispatchers.IO) {
        AppSettings.fromJson(localDb.updateSettings(patch))
    }

    // ==================== Dictionaries ====================

    suspend fun listDictionaries(): List<DictionaryInfo> = withContext(Dispatchers.IO) {
        localDb.listDictionaries().mapNotNull {
            if (it.isJsonObject) DictionaryInfo.fromJson(it.asJsonObject) else null
        }
    }

    suspend fun getRecommendedPacks(): List<RecommendedPack> = withContext(Dispatchers.IO) {
        dictService.getRecommendedPacksWithStatus().mapNotNull {
            if (it.isJsonObject) RecommendedPack.fromJson(it.asJsonObject) else null
        }
    }

    suspend fun getDictJobs(): List<DictJobStatus> = withContext(Dispatchers.IO) {
        dictService.listJobs().mapNotNull {
            if (it.isJsonObject) DictJobStatus.fromJson(it.asJsonObject) else null
        }
    }

    suspend fun toggleDictionary(id: String, enabled: Boolean): List<DictionaryInfo> = withContext(Dispatchers.IO) {
        localDb.updateDictionary(id, enabled = enabled, priority = null)
        dictService.invalidateDictCaches()
        localDb.listDictionaries().mapNotNull {
            if (it.isJsonObject) DictionaryInfo.fromJson(it.asJsonObject) else null
        }
    }

    suspend fun reorderDictionaries(orderedIds: List<String>): List<DictionaryInfo> = withContext(Dispatchers.IO) {
        localDb.reorderDictionaries(orderedIds)
        dictService.invalidateDictCaches()
        localDb.listDictionaries().mapNotNull {
            if (it.isJsonObject) DictionaryInfo.fromJson(it.asJsonObject) else null
        }
    }

    suspend fun deleteDictionary(id: String): List<DictionaryInfo> = withContext(Dispatchers.IO) {
        dictService.dictPool.closeDict(id)
        localDb.deleteDictionary(id)
        blobReader.cleanupFushiDictFiles(id)
        dictService.invalidateDictCaches()
        invalidateDictStylesCache()
        localDb.listDictionaries().mapNotNull {
            if (it.isJsonObject) DictionaryInfo.fromJson(it.asJsonObject) else null
        }
    }

    private fun purgeLegacyBuiltinDictionariesInternal(): Boolean {
        val ids = runCatching { localDb.listLegacyBuiltinDictionaryIds() }.getOrDefault(emptyList())
        var removedAny = false
        for (id in ids) {
            runCatching {
                dictService.dictPool.closeDict(id)
                localDb.deleteLegacyDictRows(id)
                localDb.deleteDictionary(id)
                blobReader.cleanupFushiDictFiles(id)
                dictService.dictPool.dictDir(id).deleteRecursively()
                removedAny = true
            }
        }
        val legacyDir = runCatching { dictService.dictPool.dictDir(LocalDb.LEGACY_BUILTIN_DICT_ID) }.getOrNull()
        if (legacyDir != null && legacyDir.exists()) {
            runCatching {
                dictService.dictPool.closeDict(LocalDb.LEGACY_BUILTIN_DICT_ID)
                legacyDir.deleteRecursively()
                removedAny = true
            }
        }
        if (removedAny) {
            dictService.invalidateDictCaches()
            invalidateDictStylesCache()
        }
        return removedAny
    }

    suspend fun runDictStorageMigrationIfNeeded(
        onProgress: (MigrationProgress) -> Unit = {}
    ): Boolean = withContext(Dispatchers.IO) {
        purgeLegacyBuiltinDictionariesInternal()
        val migrated = DictStorageMigrator.migrateIfNeeded(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            onProgress = onProgress
        )
        if (migrated) {
            dictService.invalidateDictCaches()
            invalidateDictStylesCache()
        }
        migrated
    }

    suspend fun exportDictPackage(dictId: String, destFile: File): ExportedDictPackage =
        withContext(Dispatchers.IO) {
            DictPackageCodec.exportDictPackage(
                localDb = localDb,
                dictPool = dictService.dictPool,
                blobReader = blobReader,
                dictId = dictId,
                outputZip = destFile
            )
        }

    suspend fun importDictPackage(
        zipFile: File,
        expectedMd5: String? = null,
        replaceDictId: String? = null,
        sourceIdOverride: String? = null
    ): ImportedDictResult = withContext(Dispatchers.IO) {
        val res = DictPackageCodec.importDictPackage(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            zipFile = zipFile,
            expectedMd5 = expectedMd5,
            replaceDictId = replaceDictId,
            sourceIdOverride = sourceIdOverride
        )
        dictService.invalidateDictCaches()
        invalidateDictStylesCache()
        res
    }

    suspend fun downloadRecommendedPack(packId: String): DictJobStatus = withContext(Dispatchers.IO) {
        val mirror = getSettingsInternal().githubMirror
        val jobObj = dictService.startRecommendedPackDownload(packId, mirror)
        invalidateDictStylesCache()
        DictJobStatus.fromJson(jobObj)
    }

    suspend fun importLocalDictFiles(files: List<PickedFileData>): List<DictJobStatus> = withContext(Dispatchers.IO) {
        invalidateDictStylesCache()
        files.map { f ->
            val tmp = File(localDb.tmpDir, "${UUID.randomUUID()}.zip")
            FileOutputStream(tmp).use { it.write(f.bytes) }
            DictJobStatus.fromJson(dictService.startLocalZipImport(tmp, f.name, deleteAfter = true))
        }
    }

    suspend fun importLocalDictDir(dirPath: String): List<DictJobStatus> = withContext(Dispatchers.IO) {
        invalidateDictStylesCache()
        dictService.startLocalDirectoryImport(dirPath).map { DictJobStatus.fromJson(it) }
    }

    // ==================== Backup & Restore Points ====================

    suspend fun exportBackup(
        outputZip: File,
        options: BackupExportOptions = BackupExportOptions(),
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupExportResult = withContext(Dispatchers.IO) {
        BackupExportService.exportBackup(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            outputZip = outputZip,
            options = options,
            onProgress = onProgress
        )
    }

    suspend fun inspectBackup(zipFile: File): BackupInspectResult = withContext(Dispatchers.IO) {
        BackupRestoreService.inspectBackup(zipFile)
    }

    suspend fun restoreBackupOverwrite(
        zipFile: File,
        onProgress: (BackupProgress) -> Unit = {}
    ): RestoreResult = withContext(Dispatchers.IO) {
        val res = BackupRestoreService.restoreOverwrite(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            zipFile = zipFile,
            onProgress = onProgress
        )
        dictService.invalidateDictCaches()
        invalidateDictStylesCache()
        res
    }

    suspend fun restoreBackupMerge(
        zipFile: File,
        categories: Set<BackupCategory>? = null,
        conflictPolicy: MergeConflictPolicy = MergeConflictPolicy.KEEP_NEWER,
        onProgress: (BackupProgress) -> Unit = {}
    ): RestoreResult = withContext(Dispatchers.IO) {
        val res = BackupRestoreService.restoreMerge(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            zipFile = zipFile,
            categories = categories,
            conflictPolicy = conflictPolicy,
            onProgress = onProgress
        )
        dictService.invalidateDictCaches()
        invalidateDictStylesCache()
        res
    }

    suspend fun recoverPendingRestoreIfNeeded(): Boolean = withContext(Dispatchers.IO) {
        BackupRestoreService.recoverPendingRestore(localDb)
    }

    suspend fun createRestorePoint(kind: String, note: String = ""): RestorePointInfo =
        withContext(Dispatchers.IO) {
            RestorePointManager.createRestorePoint(localDb, kind, note)
        }

    suspend fun listRestorePoints(): List<RestorePointInfo> = withContext(Dispatchers.IO) {
        RestorePointManager.listRestorePoints(localDb)
    }

    suspend fun deleteRestorePoint(pointId: String): Boolean = withContext(Dispatchers.IO) {
        RestorePointManager.deleteRestorePoint(localDb, pointId)
    }

    suspend fun rollbackToRestorePoint(pointId: String): RestorePointInfo = withContext(Dispatchers.IO) {
        val info = RestorePointManager.rollbackToRestorePoint(localDb, pointId)
        dictService.invalidateDictCaches()
        invalidateDictStylesCache()
        info
    }

    suspend fun maybeCreateScheduledRestorePoint(): RestorePointInfo? = withContext(Dispatchers.IO) {
        RestorePointManager.maybeCreateScheduledRestorePoint(localDb)
    }

    // ==================== Multi-Backend Sync & LAN Host ====================

    private val lanHostServer: LanSyncHostServer by lazy {
        LanSyncHostServer(localDb, dictService.dictPool, blobReader)
    }

    suspend fun getSyncConfig(): SyncConfig = withContext(Dispatchers.IO) {
        SyncConfigStore.load(localDb)
    }

    suspend fun saveSyncConfig(config: SyncConfig): SyncConfig = withContext(Dispatchers.IO) {
        SyncConfigStore.save(localDb, config)
        config
    }

    suspend fun testSyncConnection(config: SyncConfig): String = withContext(Dispatchers.IO) {
        val store = SyncOrchestrator.createAssetStore(config)
            ?: error("请先选择同步后端并填写完整连接信息")
        store.testConnection()
    }

    suspend fun pairLanHost(hostUrl: String, pin: String): PairedPeerInfo = withContext(Dispatchers.IO) {
        val cfg = SyncConfigStore.load(localDb)
        LanInterconnectStore.pairWithHost(
            rawHostUrl = hostUrl,
            pin = pin,
            localDeviceId = cfg.deviceId,
            localDeviceName = cfg.deviceName
        )
    }

    suspend fun runSync(
        overrides: Map<String, SyncCompareAction> = emptyMap(),
        onProgress: (SyncProgress) -> Unit = {}
    ): SyncRunReport = withContext(Dispatchers.IO) {
        val cfg = SyncConfigStore.load(localDb)
        val store = SyncOrchestrator.createAssetStore(cfg)
            ?: error("尚未配置有效的同步后端")
        val report = SyncOrchestrator.runSync(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            store = store,
            config = cfg,
            overrides = overrides,
            onProgress = onProgress
        )
        if (report.dictsPulled > 0) {
            dictService.invalidateDictCaches()
            invalidateDictStylesCache()
        }
        report
    }

    suspend fun computeSyncDiff(): SyncDiffPreview = withContext(Dispatchers.IO) {
        val cfg = SyncConfigStore.load(localDb)
        val store = SyncOrchestrator.createAssetStore(cfg)
            ?: error("尚未配置有效的同步后端")
        SyncOrchestrator.computeSyncDiff(localDb, dictService.dictPool, store, cfg)
    }

    suspend fun pushSingleDictionary(dictId: String, onProgress: ((Long, Long) -> Unit)? = null) =
        withContext(Dispatchers.IO) {
            val cfg = SyncConfigStore.load(localDb)
            val store = SyncOrchestrator.createAssetStore(cfg)
                ?: error("尚未配置有效的同步后端")
            SyncOrchestrator.pushSingleDictionary(localDb, dictService.dictPool, blobReader, store, dictId, onProgress)
        }

    suspend fun pullSingleDictionary(dictId: String, onProgress: ((Long, Long) -> Unit)? = null) =
        withContext(Dispatchers.IO) {
            val cfg = SyncConfigStore.load(localDb)
            val store = SyncOrchestrator.createAssetStore(cfg)
                ?: error("尚未配置有效的同步后端")
            SyncOrchestrator.pullSingleDictionary(localDb, dictService.dictPool, blobReader, store, dictId, onProgress)
            dictService.invalidateDictCaches()
            invalidateDictStylesCache()
        }

    fun startLanHostServer(port: Int): Int = lanHostServer.start(port)

    fun stopLanHostServer() {
        lanHostServer.stop()
    }

    fun isLanHostRunning(): Boolean = lanHostServer.isRunning

    fun lanHostBoundPort(): Int = lanHostServer.boundPort

    fun generateLanPairingPin(): String = lanHostServer.generatePairingPin()

    fun currentLanPairingPin(): String? = lanHostServer.currentPinIfValid()

    // ==================== Recommended Packs & Author Builder ====================

    suspend fun getPackSourceConfig(): PackSourceConfig = withContext(Dispatchers.IO) {
        PackSourceStore.load(localDb)
    }

    suspend fun savePackSourceConfig(config: PackSourceConfig): PackSourceConfig = withContext(Dispatchers.IO) {
        PackSourceStore.save(localDb, config)
    }

    suspend fun unlockPackAuthorMode(): PackSourceConfig = withContext(Dispatchers.IO) {
        PackSourceStore.unlockAuthorMode(localDb)
    }

    suspend fun loadPackCatalog(): PackCatalog = withContext(Dispatchers.IO) {
        val syncCfg = SyncConfigStore.load(localDb)
        val activeStore = SyncOrchestrator.createAssetStore(syncCfg)
        val mirror = getSettingsInternal().githubMirror
        PackCatalogService.loadMergedCatalog(
            localDb = localDb,
            dictPool = dictService.dictPool,
            dictService = dictService,
            activeStore = activeStore,
            githubMirror = mirror
        )
    }

    suspend fun installPackItem(
        item: PackCatalogItem,
        isCancelled: () -> Boolean = { false },
        onProgress: (PackInstallProgress) -> Unit = {}
    ): PackInstallResult = withContext(Dispatchers.IO) {
        val syncCfg = SyncConfigStore.load(localDb)
        val activeStore = SyncOrchestrator.createAssetStore(syncCfg)
        val mirror = getSettingsInternal().githubMirror
        val res = PackInstallerService.installCatalogItem(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            dictService = dictService,
            item = item,
            activeStore = activeStore,
            githubMirror = mirror,
            isCancelled = isCancelled,
            onProgress = onProgress
        )
        dictService.invalidateDictCaches()
        invalidateDictStylesCache()
        res
    }

    suspend fun installOfflinePackFile(
        zipFile: File,
        displayName: String = zipFile.name
    ): PackInstallResult = withContext(Dispatchers.IO) {
        val res = PackInstallerService.installOfflineFile(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            dictService = dictService,
            zipFile = zipFile,
            displayName = displayName
        )
        dictService.invalidateDictCaches()
        invalidateDictStylesCache()
        res
    }

    suspend fun buildLocalPackDirectory(
        outputDir: File,
        options: PackBuildOptions,
        onProgress: (PackInstallProgress) -> Unit = {}
    ): PackBuildResult = withContext(Dispatchers.IO) {
        PackBuilderService.buildLocalPackDirectory(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            outputDir = outputDir,
            options = options,
            onProgress = onProgress
        )
    }

    suspend fun publishPackToSyncBackend(
        options: PackBuildOptions,
        onProgress: (PackInstallProgress) -> Unit = {}
    ): PackBuildResult = withContext(Dispatchers.IO) {
        val syncCfg = SyncConfigStore.load(localDb)
        val activeStore = SyncOrchestrator.createAssetStore(syncCfg)
            ?: error("请先在「同步与备份」中配置有效的 WebDAV 或 S3 / R2 同步源")
        PackBuilderService.publishToSyncBackend(
            localDb = localDb,
            dictPool = dictService.dictPool,
            blobReader = blobReader,
            store = activeStore,
            options = options,
            onProgress = onProgress
        )
    }

    // ==================== AI & DeepL ====================

    suspend fun fetchAiModels(config: AiProviderConfig): List<String> = withContext(Dispatchers.IO) {
        val httpProxy = try {
            localDb.getSettings().get("httpProxy")?.asString?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        ai.fetchProviderModels(config.toJson(), httpProxy)
    }

    suspend fun testAiProvider(
        providerKey: String,
        settings: AppSettings,
        providerConfig: AiProviderConfig? = null
    ): String = withContext(Dispatchers.IO) {
        val settingsObj = settings.toJson()
        if (providerKey == "deepl") {
            val res = ai.translateWithDeepL("1000年生きてる", settingsObj, "ZH", "JA")
            return@withContext res.get("text")?.asString ?: "OK"
        }
        val sb = StringBuilder()
        val msgs = JsonArray().apply {
            add(JsonObject().apply {
                addProperty("role", "user")
                addProperty("content", "请用一句话回答：你已准备就绪。")
            })
        }
        ai.streamAiChat(
            providerId = providerConfig?.id ?: providerKey,
            modelOverride = null,
            overrideConfig = providerConfig?.toJson(),
            messages = msgs,
            settings = settingsObj
        ) { delta -> sb.append(delta) }
        sb.toString().trim().take(160).ifBlank { "OK" }
    }

    suspend fun streamAiChat(
        providerId: String?,
        modelOverride: String?,
        messages: List<AiChatMessage>,
        settings: AppSettings,
        onDelta: (String) -> Unit
    ): String {
        val callRef = AtomicReference<Call?>(null)
        val job = coroutineContext.job
        val handle = job.invokeOnCompletion { cause ->
            if (cause != null) {
                try {
                    callRef.get()?.cancel()
                } catch (_: Throwable) {
                }
            }
        }
        return try {
            withContext(Dispatchers.IO) {
                val arr = JsonArray().apply {
                    for (m in messages) {
                        add(JsonObject().apply {
                            addProperty("role", m.role)
                            addProperty("content", m.content)
                        })
                    }
                }
                ai.streamAiChat(
                    providerId = providerId,
                    modelOverride = modelOverride,
                    overrideConfig = null,
                    messages = arr,
                    settings = settings.toJson(),
                    isCancelled = { !isActive },
                    onCallCreated = { call ->
                        callRef.set(call)
                        if (!isActive) call.cancel()
                    },
                    onChunk = { delta ->
                        if (isActive) onDelta(delta)
                    }
                )
            }
        } finally {
            handle.dispose()
        }
    }
}

private val COVER_QUERY_BRACKET_RE = Regex("""\s*(?:\([^)]*\)|（[^）]*）|\[[^]]*]|【[^】]*】)""")
private val COVER_QUERY_SUFFIX_RE = Regex("""\s+(?:feat\.?|ft\.?|ver\.?|version|cover|covered\s+by)\b.*$""", RegexOption.IGNORE_CASE)

private fun cleanCoverSearchTitle(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    var cleaned = COVER_QUERY_BRACKET_RE.replace(trimmed, " ")
    cleaned = COVER_QUERY_SUFFIX_RE.replace(cleaned, " ")
    return cleaned.replace(Regex("""\s+"""), " ").trim()
}

internal fun buildCoverSearchQueries(
    title: String,
    artist: String,
    translatedTitle: String
): List<String> {
    val t = title.trim()
    val a = artist.trim()
    val tr = translatedTitle.trim()
    val out = ArrayList<String>(6)

    if (t.isNotEmpty() && a.isNotEmpty()) {
        out.add("$t $a")
        out.add(t)
    } else if (t.isNotEmpty()) {
        out.add(t)
    } else if (a.isNotEmpty()) {
        out.add(a)
    }

    val cleanedTitle = cleanCoverSearchTitle(t)
    if (cleanedTitle.isNotEmpty() && cleanedTitle != t) {
        if (a.isNotEmpty()) out.add("$cleanedTitle $a")
        out.add(cleanedTitle)
    }

    if (tr.isNotEmpty()) {
        out.add(tr)
        val cleanedTr = cleanCoverSearchTitle(tr)
        if (cleanedTr.isNotEmpty() && cleanedTr != tr) {
            out.add(cleanedTr)
        }
    }

    return out.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}
