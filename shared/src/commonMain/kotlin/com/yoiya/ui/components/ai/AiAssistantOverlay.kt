package com.yoiya.ui.components.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.gson.JsonObject
import com.yoiya.app.model.AiChatMessage
import com.yoiya.app.model.AiChatSessionSummary
import com.yoiya.app.model.AiProviderConfig
import com.yoiya.ui.components.ExpressiveChip
import com.yoiya.ui.components.ExpressiveDialogHost
import com.yoiya.ui.components.ExpressiveDropdownMenu
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveMenuRow
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.components.markdown.ComposeMarkdown
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.state.AppStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.roundToInt

data class AiDrawerTarget(
    val text: String,
    val label: String,
    val context: String? = null,
    val anchorRect: Rect? = null,
    val projectId: String = "",
    val projectTitle: String = "",
    val onApplyTranslation: ((String) -> Unit)? = null
)

private fun deriveAiSessionTitle(raw: String, fallbackLabel: String = ""): String {
    val cleaned = raw
        .replace(Regex("^请解析并精翻以下[^：:]*[:：]\\s*"), "")
        .replace(Regex("[\\r\\n]+"), " ")
        .trim()
        .trim('「', '」')
    return cleaned.take(28).ifBlank { fallbackLabel.ifBlank { "新对话" } }
}

/**
 * Reusable provider + model selector pair built strictly with ExpressiveDropdownMenu & ExpressiveMenuRow.
 */
@Composable
fun AiProviderModelSelectors(
    store: AppStore,
    providerId: String,
    selectedModel: String,
    onProviderSelected: (AiProviderConfig) -> Unit,
    onModelSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val enabledProviders = store.settings.aiProviders.filter { it.enabled }
    val allProviders = if (enabledProviders.isNotEmpty()) enabledProviders else store.settings.aiProviders
    val currentProvider = allProviders.firstOrNull { it.id == providerId } ?: allProviders.firstOrNull()
    val modelOptions = remember(currentProvider?.id, currentProvider?.model, currentProvider?.models) {
        if (currentProvider == null) emptyList()
        else (listOf(currentProvider.model) + currentProvider.models).filter { it.isNotBlank() }.distinct()
    }

    var provMenuOpen by remember { mutableStateOf(false) }
    var modelMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.weight(1f)) {
            Surface(
                onClick = { provMenuOpen = true },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().height(34.dp).desktopHandCursor()
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val hasKey = currentProvider != null && (currentProvider.apiKey.isNotBlank() || currentProvider.id == "ollama")
                    Text(
                        text = (if (hasKey) "● " else "○ ") + (currentProvider?.name ?: providerId),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(LucideIcons.ChevronDown, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ExpressiveDropdownMenu(
                expanded = provMenuOpen,
                onDismissRequest = { provMenuOpen = false },
                minWidth = 220.dp
            ) {
                allProviders.forEach { p ->
                    val ready = p.apiKey.isNotBlank() || p.id == "ollama"
                    val isSelected = p.id == currentProvider?.id
                    ExpressiveMenuRow(
                        icon = if (isSelected) LucideIcons.Check else LucideIcons.Sparkles,
                        label = "${if (ready) "●" else "○"} ${p.name}",
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else null,
                        onClick = {
                            provMenuOpen = false
                            onProviderSelected(p)
                            val patch = JsonObject().apply { addProperty("aiProvider", p.id) }
                            store.updateSettings({ it.copy(aiProvider = p.id) }, patch)
                        }
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            Surface(
                onClick = { modelMenuOpen = true },
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth().height(34.dp).desktopHandCursor()
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = selectedModel.ifBlank { currentProvider?.model.orEmpty().ifBlank { "选择模型" } },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(LucideIcons.ChevronDown, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ExpressiveDropdownMenu(
                expanded = modelMenuOpen,
                onDismissRequest = { modelMenuOpen = false },
                minWidth = 240.dp
            ) {
                if (modelOptions.isEmpty()) {
                    ExpressiveMenuRow(
                        icon = LucideIcons.Sparkles,
                        label = "暂无可选模型",
                        enabled = false,
                        onClick = { modelMenuOpen = false }
                    )
                } else {
                    modelOptions.forEach { m ->
                        val isSelected = m == selectedModel
                        ExpressiveMenuRow(
                            icon = if (isSelected) LucideIcons.Check else LucideIcons.Layers,
                            label = m,
                            tint = if (isSelected) MaterialTheme.colorScheme.primary else null,
                            onClick = {
                                modelMenuOpen = false
                                onModelSelected(m)
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun extractCandidateTranslations(markdown: String): List<String> {
    val lines = markdown
        .replace("\r\n", "\n")
        .split("\n")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val candidates = linkedSetOf<String>()
    for (raw in lines) {
        if (raw.startsWith("```") || raw.startsWith(">") || raw.startsWith("#") || raw == "---") continue
        if (raw.startsWith("|")) continue
        val cleaned = raw
            .replace(Regex("^[-*+]\\s+"), "")
            .replace(Regex("^\\d+[.)]\\s+"), "")
            .replace(Regex("^\\*\\*[^*]{1,12}\\*\\*\\s*[:：]\\s*"), "")
            .replace(Regex("^[^：:]{1,10}[:：]\\s*"), "")
            .replace("**", "")
            .replace("`", "")
            .trim()
            .trim('「', '」', '"', '“', '”')
        if (cleaned.length in 2..160 && !cleaned.contains("思考过程") && !cleaned.startsWith("http")) {
            candidates.add(cleaned)
        }
        if (candidates.size >= 12) break
    }
    return candidates.toList()
}

@Composable
private fun AiAssistantPanelBody(
    store: AppStore,
    target: AiDrawerTarget?,
    isCompact: Boolean,
    showFlip: Boolean,
    placeBelow: Boolean,
    onFlip: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    val enabledProviders = store.settings.aiProviders.filter { it.enabled }
    val allProviders = if (enabledProviders.isNotEmpty()) enabledProviders else store.settings.aiProviders
    var providerId by remember { mutableStateOf(store.settings.aiProvider.ifBlank { allProviders.firstOrNull()?.id ?: "deepseek" }) }
    val currentProvider = allProviders.firstOrNull { it.id == providerId } ?: allProviders.firstOrNull()
    var selectedModel by remember(currentProvider?.id) {
        mutableStateOf(currentProvider?.model?.ifBlank { currentProvider.models.firstOrNull().orEmpty() }.orEmpty())
    }

    val messages = remember { mutableStateListOf<AiChatMessage>() }
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    var activeSessionTitle by remember { mutableStateOf("") }
    var historyOpen by remember { mutableStateOf(false) }
    var loadedProjectId by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var streaming by remember { mutableStateOf(false) }
    var streamJob by remember { mutableStateOf<Job?>(null) }
    var applyDialogText by remember { mutableStateOf<String?>(null) }

    val targetProjectId = target?.projectId.orEmpty()
    val targetProjectTitle = target?.projectTitle.orEmpty()

    val sessions = remember(store.aiHistorySessions, targetProjectId) {
        if (targetProjectId.isNotBlank()) {
            store.aiHistorySessions.filter { it.projectId == targetProjectId }
        } else {
            store.aiHistorySessions
        }
    }

    suspend fun refreshSessions() {
        store.refreshAiHistory()
    }

    suspend fun persistCurrentSession(snapshot: List<AiChatMessage>) {
        if (snapshot.isEmpty()) return
        val firstUser = snapshot.firstOrNull { it.role == "user" }?.content.orEmpty()
        val title = activeSessionTitle.ifBlank {
            deriveAiSessionTitle(firstUser, target?.label.orEmpty())
        }
        val sid = activeSessionId ?: "ais_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        activeSessionId = sid
        activeSessionTitle = title
        store.saveAiSession(
            sessionId = sid,
            projectId = targetProjectId,
            projectTitle = targetProjectTitle,
            title = title,
            providerId = currentProvider?.id ?: providerId,
            model = selectedModel,
            messages = snapshot
        )
    }

    LaunchedEffect(store.settings.aiProvider) {
        if (store.settings.aiProvider.isNotBlank()) {
            providerId = store.settings.aiProvider
        }
    }

    LaunchedEffect(targetProjectId) {
        if (loadedProjectId != targetProjectId) {
            loadedProjectId = targetProjectId
            if (store.aiHistoryVersion == 0) {
                store.refreshAiHistory()
            }
            val loaded = if (targetProjectId.isNotBlank()) {
                store.aiHistorySessions.filter { it.projectId == targetProjectId }
            } else {
                store.aiHistorySessions
            }
            val latest = loaded.firstOrNull()
            if (latest != null && messages.isEmpty()) {
                val msgs = runCatching { store.repository.getAiSessionMessages(latest.id) }.getOrDefault(emptyList())
                if (msgs.isNotEmpty()) {
                    activeSessionId = latest.id
                    activeSessionTitle = latest.title
                    messages.clear()
                    messages.addAll(msgs)
                }
            }
        }
    }

    LaunchedEffect(store.aiHistoryVersion) {
        val sid = activeSessionId
        if (sid != null && !streaming && store.aiHistoryVersion > 0) {
            val matched = store.aiHistorySessions.firstOrNull { it.id == sid }
            if (matched != null) {
                activeSessionTitle = matched.title
            } else {
                activeSessionId = null
                activeSessionTitle = ""
                messages.clear()
            }
        }
    }

    LaunchedEffect(target?.text, target?.label, target?.context) {
        if (target != null && target.text.isNotBlank()) {
            input = if (target.label == "整曲") {
                buildString {
                    append("请解析并精翻以下整曲歌词：\n")
                    if (!target.context.isNullOrBlank()) {
                        append(target.context)
                        append("\n\n")
                    }
                    append(target.text)
                }
            } else {
                buildString {
                    append("请解析并精翻以下${target.label}：\n「${target.text}」")
                    if (!target.context.isNullOrBlank()) {
                        append("\n\n上下文参考：\n${target.context}")
                    }
                }
            }
        }
    }

    LaunchedEffect(messages.size, messages.lastOrNull()?.content?.length) {
        if (messages.isNotEmpty()) {
            try {
                listState.animateScrollToItem(messages.lastIndex)
            } catch (_: Throwable) {
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { streamJob?.cancel() }
    }

    fun sendMessage() {
        val content = input.trim()
        if (content.isEmpty() || streaming) return
        val historyForReq = messages.toList() + AiChatMessage(
            id = UUID.randomUUID().toString(),
            role = "user",
            content = content
        )
        val assistantId = UUID.randomUUID().toString()
        messages.add(historyForReq.last())
        messages.add(AiChatMessage(id = assistantId, role = "assistant", content = ""))
        input = ""
        streaming = true

        val job = scope.launch {
            persistCurrentSession(messages.toList())
            try {
                val acc = StringBuilder()
                store.repository.streamAiChat(
                    providerId = currentProvider?.id ?: providerId,
                    modelOverride = selectedModel.takeIf { it.isNotBlank() },
                    messages = historyForReq,
                    settings = store.settings
                ) { delta ->
                    acc.append(delta)
                    val snapshot = acc.toString()
                    scope.launch {
                        val idx = messages.indexOfFirst { it.id == assistantId }
                        if (idx >= 0) {
                            messages[idx] = messages[idx].copy(content = snapshot)
                        }
                    }
                }
            } catch (err: kotlinx.coroutines.CancellationException) {
                throw err
            } catch (err: Throwable) {
                val idx = messages.indexOfFirst { it.id == assistantId }
                val errText = "> **请求出错**：${err.message ?: err}"
                if (idx >= 0) {
                    val cur = messages[idx].content
                    messages[idx] = messages[idx].copy(
                        content = if (cur.isBlank()) errText else "$cur\n\n$errText"
                    )
                }
            } finally {
                streaming = false
                streamJob = null
                persistCurrentSession(messages.toList())
            }
        }
        streamJob = job
    }

    Column(modifier = modifier) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    LucideIcons.Sparkles,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = if (targetProjectTitle.isNotBlank()) "AI · $targetProjectTitle" else "AI 精翻助手",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(
                    onClick = {
                        streamJob?.cancel()
                        streaming = false
                        activeSessionId = null
                        activeSessionTitle = ""
                        messages.clear()
                        historyOpen = false
                    },
                    modifier = Modifier.size(30.dp).desktopHandCursor()
                ) {
                    Icon(LucideIcons.Plus, contentDescription = "新对话", modifier = Modifier.size(15.dp))
                }
                IconButton(
                    onClick = {
                        historyOpen = !historyOpen
                        if (historyOpen) scope.launch { refreshSessions() }
                    },
                    modifier = Modifier.size(30.dp).desktopHandCursor()
                ) {
                    Icon(
                        LucideIcons.Clock,
                        contentDescription = "本曲历史会话",
                        tint = if (historyOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                }
                if (showFlip) {
                    IconButton(onClick = onFlip, modifier = Modifier.size(30.dp).desktopHandCursor()) {
                        Icon(
                            LucideIcons.ArrowUpDown,
                            contentDescription = if (placeBelow) "切换到上方" else "切换到下方",
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        val sid = activeSessionId
                        streamJob?.cancel()
                        streaming = false
                        messages.clear()
                        activeSessionId = null
                        activeSessionTitle = ""
                        if (sid != null) {
                            scope.launch {
                                store.deleteAiSession(sid)
                            }
                        }
                    },
                    modifier = Modifier.size(30.dp).desktopHandCursor()
                ) {
                    Icon(LucideIcons.Trash2, contentDescription = "删除当前对话", modifier = Modifier.size(15.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp).desktopHandCursor()) {
                    Icon(LucideIcons.X, contentDescription = "关闭", modifier = Modifier.size(17.dp))
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

        // Provider & Model selector bar
        AiProviderModelSelectors(
            store = store,
            providerId = currentProvider?.id ?: providerId,
            selectedModel = selectedModel,
            onProviderSelected = { p ->
                providerId = p.id
                selectedModel = p.model.ifBlank { p.models.firstOrNull().orEmpty() }
            },
            onModelSelected = { selectedModel = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

        // Inline song-scoped history switcher OR messages area
        if (historyOpen) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (targetProjectId.isNotBlank()) "本曲历史会话 (${sessions.size})" else "历史会话 (${sessions.size})",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        ExpressiveOutlinedButton(
                            text = "返回对话",
                            height = 36.dp,
                            onClick = { historyOpen = false }
                        )
                    }
                }
                if (sessions.isEmpty()) {
                    item {
                        Text(
                            text = "暂无已保存的对话记录",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                }
                items(sessions, key = { it.id }) { sess ->
                    val isCurrent = sess.id == activeSessionId
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        else MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .desktopHandCursor()
                            .clickable {
                                scope.launch {
                                    streamJob?.cancel()
                                    streaming = false
                                    val msgs = runCatching { store.repository.getAiSessionMessages(sess.id) }.getOrDefault(emptyList())
                                    activeSessionId = sess.id
                                    activeSessionTitle = sess.title
                                    messages.clear()
                                    messages.addAll(msgs)
                                    historyOpen = false
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = sess.title.ifBlank { "未命名对话" },
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isCurrent) ExpressiveChip("当前", tone = "primary")
                                }
                                Text(
                                    text = "${sess.messageCount} 条 · ${sess.updatedAt.take(16).replace('T', ' ')}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        store.deleteAiSession(sess.id)
                                        if (activeSessionId == sess.id) {
                                            activeSessionId = null
                                            activeSessionTitle = ""
                                            messages.clear()
                                        }
                                    }
                                },
                                modifier = Modifier.size(28.dp).desktopHandCursor()
                            ) {
                                Icon(LucideIcons.Trash2, contentDescription = "删除", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        } else {
        // Messages area
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp, horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            LucideIcons.Sparkles,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            modifier = Modifier.size(26.dp)
                        )
                        Text(
                            text = if (isCompact) "悬浮卡片模式：可点击 ⇅ 在句/段上下切换" else "分屏工作模式：翻译区已自动让位，不会遮挡译文",
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "当前：${currentProvider?.name ?: providerId} · ${selectedModel.ifBlank { "未选模型" }}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { m ->
                val isUser = m.role == "user"
                val isLastMsg = m.id == messages.lastOrNull()?.id
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
                ) {
                    Surface(
                        shape = RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isUser) 16.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 16.dp
                        ),
                        color = if (isUser) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLowest
                        },
                        border = if (isUser) null else BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = if (isUser) Modifier.widthIn(max = 310.dp) else Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isUser) {
                                Text(
                                    text = m.content,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else if (m.content.isBlank() && streaming && isLastMsg) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Text("思考中…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                ComposeMarkdown(
                                    content = m.content,
                                    fontSize = 13.sp,
                                    lineHeight = 20.sp,
                                    streaming = streaming && isLastMsg
                                )
                                if (m.content.isNotBlank() && !(streaming && isLastMsg)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ExpressiveOutlinedButton(
                                            text = "复制",
                                            icon = LucideIcons.Copy,
                                            height = 36.dp,
                                            onClick = {
                                                clipboard.setText(AnnotatedString(m.content))
                                                store.notify("已复制 AI 回复")
                                            }
                                        )
                                        if (target?.onApplyTranslation != null) {
                                            ExpressiveTonalButton(
                                                text = "回填译文",
                                                icon = LucideIcons.Check,
                                                height = 36.dp,
                                                onClick = { applyDialogText = m.content }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

        // Input bar
        val inputFocus = remember { FocusRequester() }
        val inputScrollState = rememberScrollState()
        val inputTextStyle = LocalTextStyle.current.copy(
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurface,
            platformStyle = platformNoFontPaddingStyle(),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.Both
            )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp, max = if (isCompact) 96.dp else 132.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        RoundedCornerShape(14.dp)
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        runCatching { inputFocus.requestFocus() }
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                if (input.isEmpty()) {
                    Text(
                        text = "输入问题或要解析的歌词…",
                        style = inputTextStyle.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = input,
                    onValueChange = { input = it },
                    textStyle = inputTextStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(inputScrollState)
                        .focusRequester(inputFocus)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && ev.key == Key.Enter && !ev.isShiftPressed && !isCompact) {
                                sendMessage()
                                true
                            } else false
                        }
                )
            }

            Surface(
                onClick = {
                    if (streaming) {
                        streamJob?.cancel()
                        streaming = false
                        streamJob = null
                    } else {
                        sendMessage()
                    }
                },
                enabled = streaming || input.isNotBlank(),
                shape = CircleShape,
                color = if (streaming) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                contentColor = if (streaming) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(40.dp).desktopHandCursor()
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (streaming) LucideIcons.Square else LucideIcons.Send,
                        contentDescription = if (streaming) "停止生成" else "发送",
                        modifier = Modifier.size(if (streaming) 14.dp else 17.dp)
                    )
                }
            }
        }
    }

    // Quick-apply candidate picker dialog for accurate backfill
    ExpressiveDialogHost(
        target = if (target?.onApplyTranslation != null) applyDialogText else null,
        onDismissRequest = { applyDialogText = null }
    ) { applySource, requestDismiss ->
        val candidates = remember(applySource) { extractCandidateTranslations(applySource) }
        var customValue by remember(applySource) {
            mutableStateOf(candidates.firstOrNull().orEmpty())
        }
        Surface(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("选择或编辑回填译文", fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                    IconButton(onClick = requestDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(LucideIcons.X, null, modifier = Modifier.size(16.dp))
                    }
                }

                val clipText = clipboard.getText()?.text?.trim().orEmpty()
                if (clipText.isNotEmpty()) {
                    ExpressiveTonalButton(
                        text = "使用剪贴板内容回填",
                        icon = LucideIcons.ClipboardPaste,
                        height = 36.dp,
                        onClick = {
                            target?.onApplyTranslation?.invoke(clipText)
                            store.notify("已将剪贴板内容回填")
                            requestDismiss()
                        }
                    )
                }

                    if (candidates.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            candidates.forEach { cand ->
                                val selected = cand == customValue
                                Surface(
                                    onClick = { customValue = cand },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth().desktopHandCursor()
                                ) {
                                    Text(
                                        text = cand,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }

                    val customFocus = remember(applySource) { FocusRequester() }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp, max = 120.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                runCatching { customFocus.requestFocus() }
                            }
                            .padding(10.dp)
                    ) {
                        BasicTextField(
                            value = customValue,
                            onValueChange = { customValue = it },
                            textStyle = LocalTextStyle.current.copy(
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 32.dp)
                                .focusRequester(customFocus)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExpressiveOutlinedButton(text = "取消", height = 36.dp, onClick = requestDismiss)
                        ExpressiveFilledButton(
                            text = "确认回填",
                            icon = LucideIcons.Check,
                            height = 36.dp,
                            enabled = customValue.isNotBlank(),
                            onClick = {
                                target?.onApplyTranslation?.invoke(customValue.trim())
                                store.notify("已回填译文")
                                requestDismiss()
                            }
                        )
                    }
                }
            }
        }
    }

/**
 * Desktop docked right-side split-pane panel (translation area yields width smoothly).
 */
@Composable
fun AiSidePanel(
    store: AppStore,
    target: AiDrawerTarget?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.fillMaxHeight().width(390.dp)) {
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
        )
        AiAssistantPanelBody(
            store = store,
            target = target,
            isCompact = false,
            showFlip = false,
            placeBelow = true,
            onFlip = {},
            onClose = onClose,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
        )
    }
}

/**
 * Mobile Fushi-style floating AI card anchored above/below the tapped line or stanza.
 */
@Composable
fun AiFloatingCardOverlay(
    open: Boolean,
    store: AppStore,
    target: AiDrawerTarget?,
    onClose: () -> Unit
) {
    if (!open) return

    val density = LocalDensity.current
    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    var manualFlip by remember { mutableStateOf(false) }

    LaunchedEffect(target?.anchorRect, target?.text) {
        manualFlip = false
    }

    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .onGloballyPositioned { hostOrigin = it.positionInRoot() }
    ) {
        val containerWPx = with(density) { maxWidth.toPx() }
        val containerHPx = with(density) { maxHeight.toPx() }
        val safeTopPx = with(density) { (statusTopDp + 10.dp).toPx() }
        val safeBottomPx = containerHPx - with(density) { (navBottomDp + 10.dp).toPx() }
        val gapPx = with(density) { 10.dp.toPx() }

        val popupWidthPx = (containerWPx - with(density) { 20.dp.toPx() }).coerceAtLeast(with(density) { 280.dp.toPx() })
        val maxCapPx = (containerHPx * 0.58f).coerceAtLeast(with(density) { 240.dp.toPx() })

        val localAnchor = target?.anchorRect?.translate(-hostOrigin.x, -hostOrigin.y)
        val placeBelow: Boolean
        val heightPx: Float
        val topPx: Float

        if (localAnchor != null && localAnchor.height > 0f) {
            val spaceBelow = safeBottomPx - (localAnchor.bottom + gapPx)
            val spaceAbove = (localAnchor.top - gapPx) - safeTopPx
            val defaultBelow = spaceBelow >= with(density) { 260.dp.toPx() } || spaceBelow >= spaceAbove
            placeBelow = if (manualFlip) !defaultBelow else defaultBelow
            if (placeBelow) {
                heightPx = minOf(maxCapPx, spaceBelow).coerceAtLeast(with(density) { 210.dp.toPx() })
                topPx = (localAnchor.bottom + gapPx).coerceIn(safeTopPx, (safeBottomPx - heightPx).coerceAtLeast(safeTopPx))
            } else {
                heightPx = minOf(maxCapPx, spaceAbove).coerceAtLeast(with(density) { 210.dp.toPx() })
                topPx = (localAnchor.top - gapPx - heightPx).coerceIn(safeTopPx, (safeBottomPx - heightPx).coerceAtLeast(safeTopPx))
            }
        } else {
            placeBelow = true
            heightPx = minOf((containerHPx * 0.64f), safeBottomPx - safeTopPx - with(density) { 24.dp.toPx() })
                .coerceAtLeast(with(density) { 240.dp.toPx() })
            topPx = (safeBottomPx - heightPx).coerceAtLeast(safeTopPx)
        }

        // Transparent backdrop to keep lyrics crisp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose
                )
        )

        Surface(
            modifier = Modifier
                .offset { IntOffset(with(density) { 10.dp.toPx() }.roundToInt(), topPx.roundToInt()) }
                .width(with(density) { popupWidthPx.toDp() })
                .height(with(density) { heightPx.toDp() })
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
            shadowElevation = 16.dp
        ) {
            AiAssistantPanelBody(
                store = store,
                target = target,
                isCompact = true,
                showFlip = localAnchor != null,
                placeBelow = placeBelow,
                onFlip = { manualFlip = !manualFlip },
                onClose = onClose,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
