package com.yoiya.ui.state

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.google.gson.JsonObject
import com.yoiya.app.dict.MigrationProgress
import com.yoiya.app.model.AiChatMessage
import com.yoiya.app.model.AiChatSessionSummary
import com.yoiya.app.model.AppSettings
import com.yoiya.app.model.CoverEnrichJobStatus
import com.yoiya.app.model.DictJobStatus
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.app.model.DictionaryInfo
import com.yoiya.app.model.EditorPosition
import com.yoiya.app.model.LastCoverColorState
import com.yoiya.app.model.RecommendedPack
import com.yoiya.app.model.SavedVocabItem
import com.yoiya.app.model.SongProject
import com.yoiya.app.model.SongProjectSummary
import com.yoiya.app.repo.YoiyaRepository
import com.yoiya.ui.platform.PlatformInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class NavTab(val key: String, val label: String) {
    Projects("projects", "项目"),
    Dictionary("dictionary", "词典"),
    Search("search", "检索"),
    Settings("settings", "设置");

    companion object {
        fun fromKey(k: String): NavTab = entries.firstOrNull { it.key == k } ?: Projects
    }
}

enum class SettingsSection(val key: String, val label: String) {
    Appearance("appearance", "外观"),
    Sources("sources", "歌词源"),
    Dictionaries("dictionaries", "词典"),
    Ai("ai", "AI"),
    Network("network", "同步与备份");

    companion object {
        fun fromKey(k: String): SettingsSection = entries.firstOrNull { it.key == k } ?: Appearance
    }
}

data class ActiveEditorTarget(
    val projectId: String,
    val highlightLineId: String? = null,
    val projectSummary: SongProjectSummary? = null,
    val sourceCardRect: Rect? = null,
    val sourceCoverRect: Rect? = null,
    val sourceCardCornerDp: Float = 18f,
    val sourceCoverCornerDp: Float = 10f,
    val editorCoverCornerDp: Float? = null,
    val listViewportTopInRoot: Float? = null,
    val originTab: NavTab = NavTab.Projects
)

class EditorActions(
    val handleBack: () -> Boolean,
    val flushPendingSave: () -> Unit,
    val undo: () -> Unit,
    val redo: () -> Unit,
    val saveNow: () -> Unit,
    val copyRubySelection: () -> Boolean,
    val jumpNextUntranslated: () -> Unit = {}
)

@Stable
class AppStore(
    val repository: YoiyaRepository,
    private val scope: CoroutineScope,
    private val onSettingsSyncedToBridge: (() -> Unit)? = null,
    private val onProjectsSyncedToBridge: (() -> Unit)? = null
) {
    var tab by mutableStateOf(NavTab.Projects)
        private set

    var settingsSection by mutableStateOf(SettingsSection.Appearance)
        private set

    var editorTarget by mutableStateOf<ActiveEditorTarget?>(null)
        private set

    var activeEditorCoverUrl by mutableStateOf<String?>(null)
        private set

    var activeEditorTitle by mutableStateOf<String?>(null)
        private set

    var coverRevision by mutableIntStateOf(0)
        private set

    fun bumpCoverRevision() {
        coverRevision++
    }

    val isEditorVisible: Boolean
        get() = editorTarget != null && !newSongOpen && (!PlatformInfo.isDesktop || tab == editorTarget!!.originTab)

    var editorClosingAnimating by mutableStateOf(false)

    private var deferredProjectsRefreshPending = false
    private var deferredNotifyBridge = false

    fun markProjectsRefreshDeferred(notifyBridge: Boolean = true) {
        deferredProjectsRefreshPending = true
        if (notifyBridge) deferredNotifyBridge = true
    }

    fun flushDeferredProjectsRefresh() {
        if (!deferredProjectsRefreshPending) return
        val nb = deferredNotifyBridge
        deferredProjectsRefreshPending = false
        deferredNotifyBridge = false
        refreshProjects(notifyBridge = nb)
    }

    var editorActions: EditorActions? = null

    var overlayBackHandler: (() -> Boolean)? = null

    var newSongBackHandler: (() -> Boolean)? = null

    var newSongOpen by mutableStateOf(false)
        private set

    var packCenterOpen by mutableStateOf(false)
        private set

    fun openPackCenter() {
        packCenterOpen = true
    }

    fun closePackCenter() {
        packCenterOpen = false
    }

    var settings by mutableStateOf(AppSettings())
        private set

    var settingsLoaded by mutableStateOf(false)
        private set

    var lastCoverColorState by mutableStateOf<LastCoverColorState?>(null)
        private set

    fun recordOpenedCoverSong(projectId: String, title: String, coverUrl: String) {
        val cleanUrl = coverUrl.trim()
        if (cleanUrl.isEmpty()) return
        val cur = lastCoverColorState
        if (cur != null && cur.projectId == projectId && cur.coverUrl == cleanUrl && cur.title == title) {
            return
        }
        val coverChanged = cur == null || cur.coverUrl != cleanUrl
        val next = LastCoverColorState(
            projectId = projectId,
            title = title,
            coverUrl = cleanUrl,
            seedHex = if (coverChanged) cur?.seedHex.orEmpty() else cur.seedHex,
            isAchromatic = if (coverChanged) cur?.isAchromatic ?: false else cur.isAchromatic
        )
        lastCoverColorState = next
        scope.launch {
            repository.saveLastCoverColorState(next)
        }
    }

    fun applyExtractedCoverColor(
        projectId: String,
        coverUrl: String,
        title: String,
        seedHex: String,
        isAchromatic: Boolean
    ) {
        val cleanUrl = coverUrl.trim()
        val cur = lastCoverColorState
        // Guard against stale async extraction overriding a newer song/cover
        if (cur != null && (cur.projectId != projectId || cur.coverUrl != cleanUrl)) return
        if (cur != null && cur.seedHex == seedHex && cur.isAchromatic == isAchromatic && cur.title == title) return
        val next = LastCoverColorState(
            projectId = projectId,
            title = title,
            coverUrl = cleanUrl,
            seedHex = seedHex,
            isAchromatic = isAchromatic
        )
        lastCoverColorState = next
        scope.launch {
            repository.saveLastCoverColorState(next)
        }
    }

    private fun syncLastCoverFromList(list: List<SongProjectSummary>) {
        val cur = lastCoverColorState ?: return
        if (cur.projectId.isBlank()) return
        val match = list.firstOrNull { it.id == cur.projectId } ?: return
        val newCover = match.coverUrl.trim()
        if (newCover.isEmpty()) return // Keep previous cover color when cover is removed
        if (match.title == cur.title && newCover == cur.coverUrl) return
        recordOpenedCoverSong(match.id, match.title, newCover)
    }

    var projectsKind by mutableStateOf("project")
        private set

    var projectItems by mutableStateOf<List<SongProjectSummary>>(emptyList())
        private set

    var referenceItems by mutableStateOf<List<SongProjectSummary>>(emptyList())
        private set

    private var loadedKinds by mutableStateOf<Set<String>>(emptySet())

    val projects: List<SongProjectSummary>
        get() = if (projectsKind == "reference") referenceItems else projectItems

    fun projectsForKind(kind: String): List<SongProjectSummary> =
        if (kind == "reference") referenceItems else projectItems

    fun isKindLoaded(kind: String): Boolean = kind in loadedKinds

    var projectsLoading by mutableStateOf(true)
        private set

    var projectsVersion by mutableIntStateOf(0)
        private set

    var enrichStatus by mutableStateOf<CoverEnrichJobStatus?>(null)
        private set

    var dictHistory by mutableStateOf<List<String>>(emptyList())
        private set

    var dictQuery by mutableStateOf("")

    var dictActiveOffset by mutableIntStateOf(0)

    var dictLookupPayload by mutableStateOf<DictLookupPayload?>(null)

    var dictLastLookedUpTerm by mutableStateOf("")

    fun clearDictLookupState() {
        dictQuery = ""
        dictActiveOffset = 0
        dictLookupPayload = null
        dictLastLookedUpTerm = ""
    }

    var savedVocab by mutableStateOf<List<SavedVocabItem>>(emptyList())
        private set

    var aiHistorySessions by mutableStateOf<List<AiChatSessionSummary>>(emptyList())
        private set

    var aiHistoryVersion by mutableIntStateOf(0)
        private set

    suspend fun refreshAiHistory() {
        runCatching {
            aiHistorySessions = repository.listAiSessions()
            aiHistoryVersion++
        }
    }

    fun refreshAiHistoryAsync() {
        scope.launch { refreshAiHistory() }
    }

    suspend fun saveAiSession(
        sessionId: String,
        projectId: String,
        projectTitle: String,
        title: String,
        providerId: String,
        model: String,
        messages: List<AiChatMessage>
    ): AiChatSessionSummary? {
        val saved = runCatching {
            repository.saveAiSession(
                sessionId = sessionId,
                projectId = projectId,
                projectTitle = projectTitle,
                title = title,
                providerId = providerId,
                model = model,
                messages = messages
            )
        }.getOrNull()
        refreshAiHistory()
        return saved
    }

    suspend fun renameAiSession(sessionId: String, newTitle: String): Boolean {
        val ok = runCatching { repository.renameAiSession(sessionId, newTitle) }.getOrDefault(false)
        if (ok) refreshAiHistory()
        return ok
    }

    suspend fun deleteAiSession(sessionId: String): Boolean {
        val ok = runCatching { repository.deleteAiSession(sessionId) }.getOrDefault(false)
        refreshAiHistory()
        return ok
    }

    var dictStyles by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    var enabledDictCount by mutableStateOf<Int?>(null)
        private set

    var installedDicts by mutableStateOf<List<DictionaryInfo>>(emptyList())
        private set

    var recommendedPacks by mutableStateOf<List<RecommendedPack>>(emptyList())
        private set

    var dictJobs by mutableStateOf<List<DictJobStatus>>(emptyList())
        private set

    var dictSettingsLoaded by mutableStateOf(false)
        private set

    var dictMigrationProgress by mutableStateOf<MigrationProgress?>(null)
        private set

    suspend fun loadDictSettingsData(forceRefresh: Boolean = false) {
        if (dictSettingsLoaded && !forceRefresh) return
        try {
            val loadedDicts = kotlinx.coroutines.withContext(Dispatchers.IO) {
                repository.listDictionaries()
            }
            installedDicts = loadedDicts
            enabledDictCount = loadedDicts.count { it.enabled }
        } catch (_: Throwable) {
        }
        try {
            recommendedPacks = kotlinx.coroutines.withContext(Dispatchers.IO) {
                repository.getRecommendedPacks()
            }
        } catch (_: Throwable) {
        }
        try {
            dictJobs = kotlinx.coroutines.withContext(Dispatchers.IO) {
                repository.getDictJobs()
            }
        } catch (_: Throwable) {
        }
        dictSettingsLoaded = true
    }

    fun updateInstalledDicts(list: List<DictionaryInfo>) {
        installedDicts = list
        enabledDictCount = list.count { it.enabled }
    }

    fun updateRecommendedPacks(list: List<RecommendedPack>) {
        recommendedPacks = list
    }

    fun updateDictJobs(list: List<DictJobStatus>) {
        dictJobs = list
    }

    fun refreshDictSettingsAsync(forceRefresh: Boolean = true) {
        scope.launch { loadDictSettingsData(forceRefresh = forceRefresh) }
    }

    val savedVocabKeys: Set<String>
        get() = savedVocab.mapTo(hashSetOf()) { it.key }

    var dictUserDataLoaded by mutableStateOf(false)
        private set

    fun loadDictUserData(forceRefresh: Boolean = false) {
        if (dictUserDataLoaded && !forceRefresh) return
        dictUserDataLoaded = true
        scope.launch {
            try {
                dictHistory = repository.listDictHistory()
            } catch (_: Throwable) {
            }
            try {
                savedVocab = repository.listSavedVocab()
            } catch (_: Throwable) {
            }
            try {
                enabledDictCount = repository.listDictionaries().count { it.enabled }
            } catch (_: Throwable) {
            }
            try {
                dictStyles = repository.getAllDictionaryStyles(forceRefresh)
            } catch (_: Throwable) {
            }
        }
    }

    fun ensureDictStylesLoaded(forceRefresh: Boolean = false) {
        if (dictStyles.isNotEmpty() && !forceRefresh) return
        scope.launch {
            try {
                dictStyles = repository.getAllDictionaryStyles(forceRefresh)
            } catch (_: Throwable) {
            }
        }
    }

    fun refreshEnabledDictCount() {
        scope.launch {
            try {
                enabledDictCount = repository.listDictionaries().count { it.enabled }
                dictStyles = repository.getAllDictionaryStyles(forceRefresh = true)
            } catch (_: Throwable) {
            }
        }
    }

    fun pushDictHistory(term: String) {
        val clean = term.trim()
        if (clean.isEmpty()) return
        dictHistory = (listOf(clean) + dictHistory.filter { it != clean }).take(10)
        scope.launch {
            try {
                dictHistory = repository.pushDictHistory(clean)
            } catch (_: Throwable) {
            }
        }
    }

    fun clearDictHistory() {
        dictHistory = emptyList()
        scope.launch {
            try {
                repository.clearDictHistory()
            } catch (_: Throwable) {
            }
        }
    }

    fun toggleSavedVocab(expression: String, reading: String, summary: String) {
        val key = "$expression|$reading"
        val existed = savedVocab.any { it.key == key }
        savedVocab = if (existed) {
            savedVocab.filterNot { it.key == key }
        } else {
            listOf(SavedVocabItem(expression = expression, reading = reading, summary = summary)) + savedVocab
        }
        scope.launch {
            try {
                val (nowSaved, list) = repository.toggleSavedVocab(expression, reading, summary)
                savedVocab = list
                notify(if (nowSaved) "已收藏「$expression」" else "已取消收藏「$expression」")
            } catch (err: Throwable) {
                notify("收藏操作失败：${err.message}")
            }
        }
    }

    var snackbarMessage by mutableStateOf<String?>(null)
        private set

    var focusSearchTick by mutableIntStateOf(0)
        private set

    fun requestFocusSearch() {
        focusSearchTick++
    }

    var pendingSearchPrefill by mutableStateOf<String?>(null)

    var searchPrefillTick by mutableIntStateOf(0)
        private set

    fun openCorpusSearchPrefill(term: String) {
        val clean = term.trim()
        if (clean.isEmpty()) return
        pendingSearchPrefill = clean
        searchPrefillTick++
        selectTab(NavTab.Search)
    }

    private var snackbarSeq = 0

    var snackbarId by mutableIntStateOf(0)
        private set

    fun notify(message: String) {
        snackbarSeq++
        snackbarMessage = message
        snackbarId = snackbarSeq
    }

    fun clearSnackbar() {
        snackbarMessage = null
    }

    private var initialLoadStarted = false

    fun loadInitial() {
        if (initialLoadStarted) return
        initialLoadStarted = true
        val initialKind = projectsKind
        val otherKind = if (initialKind == "reference") "project" else "reference"
        scope.launch {
            try {
                try {
                    repository.recoverPendingRestoreIfNeeded()
                } catch (_: Throwable) {
                }
                val snapshot = repository.loadInitialSnapshot(initialKind)
                settings = snapshot.settings
                lastCoverColorState = snapshot.lastCoverColor
                settingsLoaded = true
                if (initialKind == "reference") referenceItems = snapshot.projects else projectItems = snapshot.projects
                loadedKinds = loadedKinds + initialKind
                projectsVersion++
            } catch (err: Throwable) {
                notify("加载数据失败：${err.message}")
            } finally {
                projectsLoading = false
            }
            // Auto-start LAN sync host server and optional startup sync
            scope.launch(Dispatchers.IO) {
                try {
                    val syncCfg = repository.getSyncConfig()
                    if (syncCfg.lanServerEnabled) {
                        runCatching { repository.startLanHostServer(syncCfg.lanServerPort) }
                    }
                    if (syncCfg.autoSyncEnabled && syncCfg.backendType != com.yoiya.app.sync.SyncBackendType.NONE) {
                        val report = repository.runSync()
                        if (report.hasChanges || report.coversTransferred > 0) {
                            scope.launch {
                                coverRevision++
                                refreshProjects()
                                refreshAiHistoryAsync()
                                if (report.dictsPulled > 0) {
                                    refreshDictSettingsAsync(forceRefresh = true)
                                    ensureDictStylesLoaded(forceRefresh = true)
                                }
                                notify("自动同步：${report.summaryLine()}")
                            }
                        }
                    }
                    // Silently localize any lingering remote/inline covers (e.g. mzstatic) without search requests
                    val healedAfterSync = runCatching { repository.healRemoteCoversSilently() }.getOrDefault(0)
                    if (healedAfterSync > 0) {
                        scope.launch {
                            coverRevision++
                            refreshProjects(notifyBridge = true)
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            // Scheduled lightweight automatic restore point (~2 MB main DB snapshot only)
            scope.launch(Dispatchers.IO) {
                try {
                    repository.maybeCreateScheduledRestorePoint()
                } catch (_: Throwable) {
                }
            }
            // Background one-time migration from embedded dict tables to per-dictionary dict.db files
            scope.launch(Dispatchers.IO) {
                try {
                    val migrated = repository.runDictStorageMigrationIfNeeded { prog ->
                        scope.launch {
                            dictMigrationProgress = prog
                            if (prog.running && prog.doneDicts == 0 && prog.phase == "preparing" && prog.totalDicts > 0) {
                                notify("正在将 ${prog.totalDicts} 本词典升级为独立分库格式，期间可继续浏览项目…")
                            }
                        }
                    }
                    if (migrated) {
                        scope.launch {
                            dictMigrationProgress = null
                            refreshDictSettingsAsync(forceRefresh = true)
                            ensureDictStylesLoaded(forceRefresh = true)
                            notify("词典独立分库迁移完成，主库已瘦身")
                        }
                    }
                } catch (err: Throwable) {
                    scope.launch {
                        dictMigrationProgress = null
                        notify("词典分库迁移失败（旧库未改动）：${err.message}")
                    }
                }
            }
            // Silently pre-warm top 6 visible songs & all saved editor positions so frame 0 opens directly at last spot
            val prewarmIds = (if (initialKind == "reference") referenceItems else projectItems)
                .take(6)
                .map { it.id }
            scope.launch(Dispatchers.IO) {
                try {
                    val allPos = repository.listAllEditorPositions()
                    if (allPos.isNotEmpty()) {
                        scope.launch {
                            for ((_, pos) in allPos) {
                                if (getCachedEditorPosition(pos.projectId) == null) {
                                    cacheEditorPosition(pos)
                                }
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
                for (id in prewarmIds) {
                    if (getCachedProject(id) != null) continue
                    try {
                        repository.getProject(id)?.let { loaded ->
                            scope.launch { if (getCachedProject(id) == null) cacheProject(loaded) }
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
            // Silently pre-warm the alternate tab so first switch to 参考库 slides instantly with zero spinner
            try {
                val otherList = repository.listProjects(otherKind)
                if (otherKind == "reference") referenceItems = otherList else projectItems = otherList
                loadedKinds = loadedKinds + otherKind
            } catch (_: Throwable) {
            }
            loadDictUserData()
            refreshAiHistoryAsync()
            scope.launch(Dispatchers.IO) {
                loadDictSettingsData()
            }
        }
    }

    fun startCoverEnrich() {
        if (enrichStatus?.running == true) return
        val kind = projectsKind
        scope.launch {
            notify("正在扫描缺失封面的曲目…")
            try {
                val res = repository.enrichMissingCovers(kind) { st ->
                    enrichStatus = st
                }
                if (res.total == 0) {
                    notify("当前列表都已经有封面啦")
                } else {
                    refreshProjects(notifyBridge = true, bumpCoverRevision = true)
                    notify("封面补全完成：成功 ${res.found} / ${res.total}")
                }
            } catch (err: Throwable) {
                enrichStatus = null
                notify("封面补全失败：${err.message}")
            }
        }
    }

    fun refreshProjects(notifyBridge: Boolean = false, bumpCoverRevision: Boolean = false) {
        val currentKind = projectsKind
        val otherKind = if (currentKind == "reference") "project" else "reference"
        scope.launch {
            projectsLoading = !isKindLoaded(currentKind)
            try {
                val primaryList = repository.listProjects(currentKind)
                if (currentKind == "reference") referenceItems = primaryList else projectItems = primaryList
                loadedKinds = loadedKinds + currentKind
                syncLastCoverFromList(primaryList)
                if (bumpCoverRevision) coverRevision++
                projectsVersion++
                if (notifyBridge) onProjectsSyncedToBridge?.invoke()
            } catch (err: Throwable) {
                notify("加载项目失败：${err.message}")
            } finally {
                projectsLoading = false
            }
            // Keep alternate tab cache in sync after delete/move/import
            try {
                val altList = repository.listProjects(otherKind)
                if (otherKind == "reference") referenceItems = altList else projectItems = altList
                loadedKinds = loadedKinds + otherKind
                syncLastCoverFromList(altList)
            } catch (_: Throwable) {
            }
        }
    }

    fun selectProjectsKind(kind: String) {
        if (kind == projectsKind) return
        projectsKind = kind
        if (!isKindLoaded(kind)) {
            projectsLoading = true
            refreshProjects()
        } else {
            projectsLoading = false
            // Refresh silently after the slide finishes, and only bump version if data changed
            scope.launch {
                try {
                    delay(280)
                    val fresh = repository.listProjects(kind)
                    val existing = if (kind == "reference") referenceItems else projectItems
                    if (fresh != existing) {
                        if (kind == "reference") referenceItems = fresh else projectItems = fresh
                        projectsVersion++
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun selectTab(next: NavTab) {
        if (next == tab) {
            if (editorTarget != null && (!PlatformInfo.isDesktop || editorTarget!!.originTab == tab)) {
                closeEditor()
            }
            return
        }
        if (editorTarget != null) {
            editorActions?.flushPendingSave()
        }
        if (!PlatformInfo.isDesktop) {
            editorTarget = null
            activeEditorCoverUrl = null
            activeEditorTitle = null
        }
        newSongOpen = false
        tab = next
    }

    fun selectSettingsSection(sec: SettingsSection) {
        settingsSection = sec
    }

    fun openSettingsSection(sec: SettingsSection) {
        settingsSection = sec
        if (editorTarget != null) {
            editorActions?.flushPendingSave()
        }
        if (!PlatformInfo.isDesktop) {
            editorTarget = null
            activeEditorCoverUrl = null
            activeEditorTitle = null
        }
        newSongOpen = false
        tab = NavTab.Settings
    }

    fun openEditor(
        item: SongProjectSummary,
        sourceCardRect: Rect? = null,
        sourceCoverRect: Rect? = null,
        sourceCardCornerDp: Float = 18f,
        sourceCoverCornerDp: Float = 10f,
        editorCoverCornerDp: Float? = null,
        listViewportTopInRoot: Float? = null
    ) {
        editorTarget = ActiveEditorTarget(
            projectId = item.id,
            projectSummary = item,
            sourceCardRect = sourceCardRect,
            sourceCoverRect = sourceCoverRect,
            sourceCardCornerDp = sourceCardCornerDp,
            sourceCoverCornerDp = sourceCoverCornerDp,
            editorCoverCornerDp = editorCoverCornerDp,
            listViewportTopInRoot = listViewportTopInRoot,
            originTab = tab
        )
        activeEditorCoverUrl = item.coverUrl
        activeEditorTitle = item.title
        newSongOpen = false
    }

    fun openEditorById(projectId: String, highlightLineId: String? = null) {
        val summary = projectItems.firstOrNull { it.id == projectId }
            ?: referenceItems.firstOrNull { it.id == projectId }
        editorTarget = ActiveEditorTarget(
            projectId = projectId,
            highlightLineId = highlightLineId,
            projectSummary = summary,
            originTab = tab
        )
        activeEditorCoverUrl = summary?.coverUrl
        activeEditorTitle = summary?.title
        newSongOpen = false
    }

    private val recentProjects = LinkedHashMap<String, SongProject>(8, 0.75f, true)

    fun getCachedProject(id: String): SongProject? = recentProjects[id]

    fun cacheProject(project: SongProject) {
        recentProjects[project.id] = project
        while (recentProjects.size > 6) {
            val firstKey = recentProjects.keys.firstOrNull() ?: break
            recentProjects.remove(firstKey)
        }
    }

    fun invalidateCachedProject(id: String) {
        recentProjects.remove(id)
    }

    fun updateActiveProjectSummary(proj: SongProject) {
        cacheProject(proj)
        val cur = editorTarget ?: return
        if (cur.projectId != proj.id) return
        // Update cover URL separately without replacing editorTarget instance,
        // so EditorScreen is never destroyed/reset during auto-save.
        activeEditorCoverUrl = proj.coverUrl
        activeEditorTitle = proj.title
        if (proj.coverUrl.isNotBlank()) {
            recordOpenedCoverSong(proj.id, proj.title, proj.coverUrl)
        }
    }

    fun closeEditor() {
        if (editorTarget != null) {
            editorActions?.flushPendingSave()
            if (!newSongOpen) editorClosingAnimating = true
        }
        editorTarget = null
        activeEditorCoverUrl = null
        activeEditorTitle = null
    }

    fun closeEditorImmediate() {
        if (editorTarget != null && !newSongOpen) {
            editorClosingAnimating = true
        }
        editorTarget = null
        activeEditorCoverUrl = null
        activeEditorTitle = null
    }

    private val editorPositions = LinkedHashMap<String, EditorPosition>()

    fun getCachedEditorPosition(projectId: String): EditorPosition? = editorPositions[projectId]

    fun cacheEditorPosition(pos: EditorPosition) {
        if (pos.projectId.isNotBlank()) editorPositions[pos.projectId] = pos
    }

    fun saveEditorPositionAsync(
        projectId: String,
        lastLineId: String,
        blockIndex: Int,
        scrollOffset: Int
    ) {
        if (projectId.isBlank()) return
        val safeBlock = blockIndex.coerceAtLeast(0)
        val safeOffset = scrollOffset.coerceAtLeast(0)
        cacheEditorPosition(EditorPosition(projectId, lastLineId, safeBlock, safeOffset))
        scope.launch {
            runCatching {
                repository.saveEditorPosition(projectId, lastLineId, safeBlock, safeOffset)
            }
        }
    }

    fun setNewSongModalOpen(open: Boolean) {
        newSongOpen = open
    }

    fun updateSettings(
        optimisticTransform: (AppSettings) -> AppSettings,
        patch: JsonObject
    ) {
        settings = optimisticTransform(settings)
        scope.launch {
            try {
                settings = repository.updateSettings(patch)
                onSettingsSyncedToBridge?.invoke()
            } catch (err: Throwable) {
                notify("保存设置失败：${err.message}")
            }
        }
    }

    fun updateSettingsPatch(patch: JsonObject) {
        scope.launch {
            try {
                settings = repository.updateSettings(patch)
                onSettingsSyncedToBridge?.invoke()
            } catch (err: Throwable) {
                notify("保存设置失败：${err.message}")
            }
        }
    }
}
