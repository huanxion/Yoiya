package com.yoiya.ui.components.search

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yoiya.app.model.AiChatMessage
import com.yoiya.app.model.AiChatSessionSummary
import com.yoiya.app.model.AiProviderConfig
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.app.model.LyricSearchHit
import com.yoiya.app.model.TextSpan
import com.yoiya.ui.components.editor.DeepLTargetData
import com.yoiya.ui.state.AppStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

enum class DesktopToolTab { Search, DeepL }

enum class MobileSearchTab { Search, DeepL, Ai }

@Stable
class SearchScreenState(
    val store: AppStore,
    val scope: CoroutineScope
) {
    val searchFocus = FocusRequester()
    val deeplFocus = FocusRequester()
    val aiFocus = FocusRequester()

    // Layout & tab state
    var desktopToolTab by mutableStateOf(DesktopToolTab.Search)
    var desktopToolPaneOpen by mutableStateOf(true)
    var desktopToolWidthOverrideDp by mutableStateOf<Float?>(null)
    var mobileTab by mutableStateOf(MobileSearchTab.Search)
    var desktopHistoryManualOverride by mutableStateOf<Boolean?>(null)
    var mobileHistoryDrawerOpen by mutableStateOf(false)

    // Corpus search state
    var query by mutableStateOf("")
    var searchScope by mutableStateOf("all")
    var morphologicalMatch by mutableStateOf(true)
    var advancedSyntax by mutableStateOf(false)
    var syntaxHelpOpen by mutableStateOf(false)
    var searching by mutableStateOf(false)
    var searched by mutableStateOf(false)
    var hits by mutableStateOf<List<LyricSearchHit>>(emptyList())
    var searchFocused by mutableStateOf(false)

    // DeepL quick translator state
    var deeplInput by mutableStateOf("")
    var deeplOutput by mutableStateOf("")
    var deeplDir by mutableStateOf("JA2ZH")
    var deeplLoading by mutableStateOf(false)
    var deepLDialogTarget by mutableStateOf<DeepLTargetData?>(null)

    // AI workbench (multi-turn persisted)
    var aiProviderId by mutableStateOf(initialProviderId())
    var aiModel by mutableStateOf(initialModelFor(aiProviderId))
    var aiInput by mutableStateOf("")
    val aiMessages = mutableStateListOf<AiChatMessage>()
    var aiSessionId by mutableStateOf<String?>(null)
    var aiSessionProjectId by mutableStateOf("")
    var aiSessionProjectTitle by mutableStateOf("")
    var aiSessionTitle by mutableStateOf("")
    val aiHistorySessions: List<AiChatSessionSummary>
        get() = store.aiHistorySessions
    var aiHistoryFilter by mutableStateOf("all") // all | bySong | standalone
    var aiHistoryQuery by mutableStateOf("")
    var renamingSession by mutableStateOf<AiChatSessionSummary?>(null)
    var aiStreaming by mutableStateOf(false)
    var aiStreamJob by mutableStateOf<Job?>(null)

    // Floating dictionary card for search hits
    var dictOpen by mutableStateOf(false)
    var dictLoading by mutableStateOf(false)
    var dictAnchorRect by mutableStateOf<Rect?>(null)
    var dictPayload by mutableStateOf<DictLookupPayload?>(null)
    var dictHistoryStack by mutableStateOf<List<DictLookupPayload>>(emptyList())
    var activeLookup by mutableStateOf<Pair<String, TextSpan>?>(null)
    var dictLookupProjectId by mutableStateOf("")
    var dictLookupProjectTitle by mutableStateOf("")

    private fun availableProviders(): List<AiProviderConfig> {
        val enabled = store.settings.aiProviders.filter { it.enabled }
        return if (enabled.isNotEmpty()) enabled else store.settings.aiProviders
    }

    private fun initialProviderId(): String {
        val providers = availableProviders()
        return store.settings.aiProvider.ifBlank { providers.firstOrNull()?.id ?: "deepseek" }
    }

    private fun initialModelFor(provId: String): String {
        val providers = availableProviders()
        val cfg = providers.firstOrNull { it.id == provId } ?: providers.firstOrNull()
        return cfg?.model?.ifBlank { cfg.models.firstOrNull().orEmpty() }.orEmpty()
    }

    fun currentAiProviderConfig(): AiProviderConfig? {
        val providers = availableProviders()
        return providers.firstOrNull { it.id == aiProviderId } ?: providers.firstOrNull()
    }

    fun syncProviderFromSettings() {
        val settingProv = store.settings.aiProvider
        if (settingProv.isNotBlank() && settingProv != aiProviderId) {
            aiProviderId = settingProv
            aiModel = initialModelFor(settingProv)
        } else if (aiModel.isBlank()) {
            aiModel = initialModelFor(aiProviderId)
        }
    }

    fun selectProvider(p: AiProviderConfig) {
        aiProviderId = p.id
        aiModel = p.model.ifBlank { p.models.firstOrNull().orEmpty() }
    }

    fun resolvedDesktopToolWidth(totalWidth: Dp, availableContentWidth: Dp): Dp {
        val minW = 280.dp
        val maxW = (availableContentWidth - 420.dp).coerceAtLeast(minW)
        val defaultW = (if (totalWidth >= 1120.dp) 348.dp else 324.dp).coerceIn(minW, maxW)
        val override = desktopToolWidthOverrideDp?.dp
        return (override ?: defaultW).coerceIn(minW, maxW)
    }

    fun isDesktopHistoryExpanded(aiPaneWidth: Dp): Boolean {
        return desktopHistoryManualOverride ?: (aiPaneWidth >= 800.dp)
    }

    fun toggleDesktopHistory(currentExpanded: Boolean) {
        desktopHistoryManualOverride = !currentExpanded
    }

    fun requestAiFocusDelayed() {
        scope.launch {
            delay(80L)
            runCatching { aiFocus.requestFocus() }
        }
    }

    fun requestSearchFocusDelayed() {
        scope.launch {
            delay(60L)
            runCatching { searchFocus.requestFocus() }
        }
    }

    fun runSearch(
        targetScope: String = searchScope,
        morph: Boolean = morphologicalMatch,
        advanced: Boolean = advancedSyntax
    ) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        searching = true
        searched = true
        scope.launch {
            try {
                hits = store.repository.searchLyrics(
                    query = clean,
                    scope = targetScope,
                    morphologicalMatch = morph,
                    advancedSyntax = advanced
                )
            } catch (err: Throwable) {
                store.notify("检索失败：${err.message ?: err}")
            } finally {
                searching = false
            }
        }
    }

    fun clearSearch() {
        query = ""
        hits = emptyList()
        searched = false
    }

    fun handleLookup(
        lineId: String?,
        fullLine: String,
        offset: Int,
        rect: Rect?,
        pushToHistory: Boolean = false,
        projectId: String = "",
        projectTitle: String = ""
    ) {
        if (lineId != null) {
            activeLookup = lineId to TextSpan(offset, offset + 1, "")
        } else if (!pushToHistory) {
            activeLookup = null
        }
        if (pushToHistory) {
            dictPayload?.let { prev -> dictHistoryStack = dictHistoryStack + prev }
        } else {
            dictHistoryStack = emptyList()
            dictAnchorRect = rect
            dictLookupProjectId = projectId
            dictLookupProjectTitle = projectTitle
        }
        dictOpen = true
        dictLoading = true
        scope.launch {
            try {
                val res = store.repository.lookupDictionaryFull(fullLine, offset)
                dictPayload = res
                if (lineId != null && res.matchedSpan != null) {
                    activeLookup = lineId to res.matchedSpan
                }
            } catch (err: Throwable) {
                store.notify("查词失败：${err.message ?: err}")
            } finally {
                dictLoading = false
            }
        }
    }

    fun runDeepL() {
        val text = deeplInput.trim()
        if (text.isEmpty() || deeplLoading) return
        deeplLoading = true
        scope.launch {
            try {
                deeplOutput = store.repository.translateWithDeepL(
                    text = text,
                    targetLang = if (deeplDir == "JA2ZH") "ZH" else "JA",
                    sourceLang = if (deeplDir == "JA2ZH") "JA" else "ZH",
                    settings = store.settings
                )
            } catch (err: Throwable) {
                store.notify("DeepL 翻译失败：${err.message ?: err}")
            } finally {
                deeplLoading = false
            }
        }
    }

    suspend fun refreshAiHistory() {
        store.refreshAiHistory()
    }

    fun syncActiveSessionWithStore() {
        val sid = aiSessionId ?: return
        if (aiStreaming || store.aiHistoryVersion == 0) return
        val matched = store.aiHistorySessions.firstOrNull { it.id == sid }
        if (matched != null) {
            aiSessionTitle = matched.title
            if (matched.projectId.isNotBlank()) {
                aiSessionProjectId = matched.projectId
                aiSessionProjectTitle = matched.projectTitle
            }
        } else {
            aiSessionId = null
            aiSessionProjectId = ""
            aiSessionProjectTitle = ""
            aiSessionTitle = ""
            aiMessages.clear()
        }
    }

    private suspend fun persistAiSession(snapshot: List<AiChatMessage>) {
        if (snapshot.isEmpty()) return
        val firstUser = snapshot.firstOrNull { it.role == "user" }?.content.orEmpty()
        val title = aiSessionTitle.ifBlank {
            firstUser.replace(Regex("[\\r\\n]+"), " ").trim().take(28).ifBlank { "独立解析" }
        }
        val sid = aiSessionId ?: "ais_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        aiSessionId = sid
        aiSessionTitle = title
        val cfg = currentAiProviderConfig()
        store.saveAiSession(
            sessionId = sid,
            projectId = aiSessionProjectId,
            projectTitle = aiSessionProjectTitle,
            title = title,
            providerId = cfg?.id ?: aiProviderId,
            model = aiModel,
            messages = snapshot
        )
    }

    fun startNewChat() {
        stopAiStreaming()
        aiMessages.clear()
        aiSessionId = null
        aiSessionProjectId = ""
        aiSessionProjectTitle = ""
        aiSessionTitle = ""
        mobileHistoryDrawerOpen = false
        requestAiFocusDelayed()
    }

    fun selectSession(sess: AiChatSessionSummary) {
        scope.launch {
            stopAiStreaming()
            val msgs = runCatching { store.repository.getAiSessionMessages(sess.id) }.getOrDefault(emptyList())
            aiSessionId = sess.id
            aiSessionProjectId = sess.projectId
            aiSessionProjectTitle = sess.projectTitle
            aiSessionTitle = sess.title
            if (sess.providerId.isNotBlank()) {
                val matched = availableProviders().firstOrNull { it.id == sess.providerId }
                if (matched != null) {
                    aiProviderId = matched.id
                    aiModel = sess.model.ifBlank { matched.model.ifBlank { matched.models.firstOrNull().orEmpty() } }
                }
            }
            aiMessages.clear()
            aiMessages.addAll(msgs)
            mobileHistoryDrawerOpen = false
        }
    }

    fun renameSession(sess: AiChatSessionSummary, newTitle: String) {
        val clean = newTitle.trim().take(80)
        if (clean.isEmpty()) return
        scope.launch {
            val ok = store.renameAiSession(sess.id, clean)
            if (ok) {
                if (aiSessionId == sess.id) {
                    aiSessionTitle = clean
                }
                store.notify("已重命名对话")
            } else {
                store.notify("重命名失败")
            }
        }
    }

    fun deleteSession(sess: AiChatSessionSummary) {
        scope.launch {
            store.deleteAiSession(sess.id)
            if (aiSessionId == sess.id) {
                stopAiStreaming()
                aiSessionId = null
                aiSessionProjectId = ""
                aiSessionProjectTitle = ""
                aiSessionTitle = ""
                aiMessages.clear()
            }
        }
    }

    fun stopAiStreaming() {
        aiStreamJob?.cancel()
        aiStreaming = false
        aiStreamJob = null
    }

    private fun launchAiStream(historyForReq: List<AiChatMessage>, assistantId: String) {
        val cfg = currentAiProviderConfig()
        aiStreaming = true
        val job = scope.launch {
            persistAiSession(aiMessages.toList())
            try {
                val acc = StringBuilder()
                store.repository.streamAiChat(
                    providerId = cfg?.id ?: aiProviderId,
                    modelOverride = aiModel.takeIf { it.isNotBlank() },
                    messages = historyForReq,
                    settings = store.settings
                ) { delta ->
                    acc.append(delta)
                    val snap = acc.toString()
                    scope.launch {
                        val idx = aiMessages.indexOfFirst { it.id == assistantId }
                        if (idx >= 0) aiMessages[idx] = aiMessages[idx].copy(content = snap)
                    }
                }
            } catch (err: CancellationException) {
                throw err
            } catch (err: Throwable) {
                val idx = aiMessages.indexOfFirst { it.id == assistantId }
                val errText = "> **AI 调用失败**：${err.message ?: err}"
                if (idx >= 0) {
                    val cur = aiMessages[idx].content
                    aiMessages[idx] = aiMessages[idx].copy(
                        content = if (cur.isBlank()) errText else "$cur\n\n$errText"
                    )
                }
            } finally {
                aiStreaming = false
                aiStreamJob = null
                persistAiSession(aiMessages.toList())
            }
        }
        aiStreamJob = job
    }

    fun sendAiMessage() {
        val content = aiInput.trim()
        if (content.isEmpty() || aiStreaming) return
        val userMsg = AiChatMessage(UUID.randomUUID().toString(), "user", content)
        val assistantId = UUID.randomUUID().toString()
        val historyForReq = aiMessages.toList() + userMsg
        aiMessages.add(userMsg)
        aiMessages.add(AiChatMessage(assistantId, "assistant", ""))
        aiInput = ""
        launchAiStream(historyForReq, assistantId)
    }

    fun regenerateFromMessage(assistantMsgId: String) {
        val targetIdx = aiMessages.indexOfFirst { it.id == assistantMsgId }
        if (targetIdx < 0) return
        var userIdx = -1
        for (i in targetIdx - 1 downTo 0) {
            if (aiMessages[i].role == "user") {
                userIdx = i
                break
            }
        }
        if (userIdx < 0) return
        stopAiStreaming()
        val kept = aiMessages.take(userIdx + 1)
        val assistantId = UUID.randomUUID().toString()
        aiMessages.clear()
        aiMessages.addAll(kept)
        aiMessages.add(AiChatMessage(assistantId, "assistant", ""))
        launchAiStream(kept, assistantId)
    }

    // Cross-tool handoffs
    internal fun bindProjectForAiHandoff(projectId: String, projectTitle: String) {
        val pid = projectId.trim()
        if (pid.isEmpty()) return
        val pTitle = projectTitle.trim()
        when {
            aiMessages.isEmpty() -> {
                aiSessionId = null
                aiSessionTitle = ""
                aiSessionProjectId = pid
                aiSessionProjectTitle = pTitle
            }
            aiSessionProjectId == pid -> {
                if (aiSessionProjectTitle.isBlank() && pTitle.isNotEmpty()) {
                    aiSessionProjectTitle = pTitle
                }
            }
            else -> {
                stopAiStreaming()
                aiMessages.clear()
                aiSessionId = null
                aiSessionTitle = ""
                aiSessionProjectId = pid
                aiSessionProjectTitle = pTitle
            }
        }
    }

    fun handoffHitToAi(hit: LyricSearchHit, isSinglePane: Boolean) {
        val jp = hit.jpText.ifBlank { hit.segments.joinToString("") { it.text } }.trim()
        if (jp.isEmpty()) return
        bindProjectForAiHandoff(hit.projectId, hit.title)
        val songLabel = buildString {
            if (hit.title.isNotBlank()) append(hit.title)
            if (hit.translatedTitle.isNotBlank()) {
                if (isNotEmpty()) append(" / ")
                append(hit.translatedTitle)
            }
            if (hit.artist.isNotBlank()) {
                if (isNotEmpty()) append(" — ")
                append(hit.artist)
            }
        }
        aiInput = buildString {
            append("请解析并精翻这句歌词")
            if (songLabel.isNotBlank()) append("（出自《$songLabel》）")
            append("：\n原文：$jp")
            if (hit.translation.isNotBlank()) {
                append("\n现有译文：${hit.translation}")
            }
        }
        if (isSinglePane) {
            mobileTab = MobileSearchTab.Ai
            mobileHistoryDrawerOpen = false
        }
        requestAiFocusDelayed()
    }

    fun handoffHitToDeepL(hit: LyricSearchHit, isSinglePane: Boolean) {
        val jp = hit.jpText.ifBlank { hit.segments.joinToString("") { it.text } }.trim()
        if (jp.isEmpty()) return
        deeplInput = jp
        deeplDir = "JA2ZH"
        if (isSinglePane) {
            mobileTab = MobileSearchTab.DeepL
        } else {
            desktopToolPaneOpen = true
            desktopToolTab = DesktopToolTab.DeepL
        }
        runDeepL()
    }

    fun handoffDeepLToAi(isSinglePane: Boolean) {
        val src = deeplInput.trim()
        val dst = deeplOutput.trim()
        if (src.isEmpty() && dst.isEmpty()) return
        aiInput = buildString {
            append("请分析以下歌词的意象、语气与双关，并将机翻初稿润色为更贴合歌词语境的自然中文（可给出 2~3 个不同风格版本）：")
            if (src.isNotEmpty()) append("\n\n原文：\n$src")
            if (dst.isNotEmpty()) append("\n\nDeepL 初稿：\n$dst")
        }
        if (isSinglePane) {
            mobileTab = MobileSearchTab.Ai
            mobileHistoryDrawerOpen = false
        }
        requestAiFocusDelayed()
    }

    fun handoffWordToAi(word: String, isSinglePane: Boolean) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        val pid = dictLookupProjectId
        val pTitle = dictLookupProjectTitle
        dictLookupProjectId = ""
        dictLookupProjectTitle = ""
        dictOpen = false
        activeLookup = null
        dictHistoryStack = emptyList()
        if (pid.isNotBlank()) {
            bindProjectForAiHandoff(pid, pTitle)
        }
        aiInput = if (pTitle.isNotBlank()) {
            "请解析「$clean」在《$pTitle》歌词语境中的词义、语感与常见译法"
        } else {
            "请解析「$clean」在歌词语境中的词义、语感与常见译法"
        }
        if (isSinglePane) {
            mobileTab = MobileSearchTab.Ai
            mobileHistoryDrawerOpen = false
        }
        requestAiFocusDelayed()
    }

    fun dispose() {
        aiStreamJob?.cancel()
    }
}
