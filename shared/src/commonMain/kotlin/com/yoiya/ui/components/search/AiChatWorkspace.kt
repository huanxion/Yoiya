package com.yoiya.ui.components.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.app.model.AiChatMessage
import com.yoiya.app.model.AiChatSessionSummary
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveChip
import com.yoiya.ui.components.ExpressiveDropdownMenu
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveMenuRow
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveSheetDragHandle
import com.yoiya.ui.components.ExpressiveTextField
import com.yoiya.ui.components.ai.AiProviderModelSelectors
import com.yoiya.ui.components.markdown.ComposeMarkdown
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private data class AiPromptPreset(val label: String, val desc: String, val promptPrefix: String)

private val AI_EMPTY_PRESETS = listOf(
    AiPromptPreset(
        label = "逐句意象与双关解析",
        desc = "拆解隐喻、语气与结构",
        promptPrefix = "请逐句解析以下歌词的意象、双关与语感：\n"
    ),
    AiPromptPreset(
        label = "直译 / 意译 / 韵律三版",
        desc = "对比不同中文表达层次",
        promptPrefix = "请为以下歌词给出直译、自然意译与贴合韵律的三个中文版本：\n"
    ),
    AiPromptPreset(
        label = "检查人称与语境语气",
        desc = "确认口吻与情感转折",
        promptPrefix = "请分析以下句段中隐含的人称视角、口吻与情感转折：\n"
    ),
    AiPromptPreset(
        label = "当て字与典故拆解",
        desc = "考据特殊读音与引用",
        promptPrefix = "请拆解以下歌词中的当て字、特殊读音或文化典故：\n"
    )
)

private fun timeBucketFor(iso: String): String {
    return runCatching {
        val date = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate()
        val today = LocalDate.now()
        when {
            !date.isBefore(today) -> "今天"
            !date.isBefore(today.minusDays(6)) -> "近 7 天"
            else -> "更早"
        }
    }.getOrElse {
        runCatching {
            val date = LocalDate.parse(iso.take(10))
            val today = LocalDate.now()
            when {
                !date.isBefore(today) -> "今天"
                !date.isBefore(today.minusDays(6)) -> "近 7 天"
                else -> "更早"
            }
        }.getOrDefault("更早")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatWorkspace(
    state: SearchScreenState,
    isCompact: Boolean,
    isSinglePane: Boolean,
    desktopHistoryExpanded: Boolean,
    desktopHistoryAsOverlay: Boolean = false,
    onToggleDesktopHistory: () -> Unit,
    isMobileImeVisible: Boolean,
    modifier: Modifier = Modifier
) {
    if (!isSinglePane) {
        ExpressiveCard(
            modifier = modifier,
            contentPadding = 0.dp,
            cornerRadius = YoiyaRadius.Pane,
            borderAlpha = YoiyaBorder.HairlineAlpha
        ) {
            if (!desktopHistoryAsOverlay) {
                Row(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(
                        visible = desktopHistoryExpanded,
                        enter = YoiyaMotion.sidebarEnter(Alignment.Start),
                        exit = YoiyaMotion.sidebarExit(Alignment.Start)
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            AiHistorySidebarContent(
                                state = state,
                                showCloseButton = false,
                                onClose = {},
                                modifier = Modifier
                                    .width(236.dp)
                                    .fillMaxHeight()
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            )
                            VerticalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        }
                    }
                    AiChatMainColumn(
                        state = state,
                        isCompact = isCompact,
                        isSinglePane = false,
                        historyExpanded = desktopHistoryExpanded,
                        onToggleHistory = onToggleDesktopHistory,
                        isMobileImeVisible = false,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            } else {
                // Scoped overlay drawer inside AI card when remaining width < 680dp
                Box(modifier = Modifier.fillMaxSize()) {
                    AiChatMainColumn(
                        state = state,
                        isCompact = isCompact,
                        isSinglePane = false,
                        historyExpanded = desktopHistoryExpanded,
                        onToggleHistory = onToggleDesktopHistory,
                        isMobileImeVisible = false,
                        modifier = Modifier.fillMaxSize()
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = desktopHistoryExpanded,
                        enter = YoiyaMotion.overlayScrimEnter(),
                        exit = YoiyaMotion.overlayScrimExit()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.24f))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onToggleDesktopHistory() }
                        )
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = desktopHistoryExpanded,
                        enter = YoiyaMotion.drawerSlideIn { -it },
                        exit = YoiyaMotion.drawerSlideOut { -it }
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(248.dp)
                                .fillMaxHeight(),
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            shadowElevation = 10.dp,
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                        ) {
                            AiHistorySidebarContent(
                                state = state,
                                showCloseButton = true,
                                onClose = onToggleDesktopHistory,
                                onAfterAction = onToggleDesktopHistory,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            AiChatMainColumn(
                state = state,
                isCompact = isCompact,
                isSinglePane = true,
                historyExpanded = state.mobileHistoryDrawerOpen,
                onToggleHistory = {
                    state.mobileHistoryDrawerOpen = !state.mobileHistoryDrawerOpen
                },
                isMobileImeVisible = isMobileImeVisible,
                modifier = Modifier.fillMaxSize()
            )
        }

        if (state.mobileHistoryDrawerOpen) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { state.mobileHistoryDrawerOpen = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                dragHandle = { ExpressiveSheetDragHandle() }
            ) {
                MobileAiHistorySheetContent(
                    state = state,
                    onDismiss = { state.mobileHistoryDrawerOpen = false }
                )
            }
        }
    }
}

@Composable
private fun MobileAiHistorySheetContent(
    state: SearchScreenState,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.80f)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = LucideIcons.Clock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "AI 对话历史",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            ExpressiveFilledButton(
                text = "新对话",
                icon = LucideIcons.Plus,
                height = 36.dp,
                onClick = {
                    state.startNewChat()
                    onDismiss()
                }
            )
        }

        ExpressiveTextField(
            value = state.aiHistoryQuery,
            onValueChange = { state.aiHistoryQuery = it },
            placeholder = "搜索历史对话…",
            leadingIcon = LucideIcons.Search,
            height = YoiyaControlSize.Pill,
            modifier = Modifier.fillMaxWidth(),
            trailingContent = if (state.aiHistoryQuery.isNotEmpty()) {
                {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .desktopHandCursor()
                            .clickable { state.aiHistoryQuery = "" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            LucideIcons.X,
                            contentDescription = "清除搜索",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            } else null
        )

        ExpressiveSegmentedControl(
            options = listOf(
                "all" to "全部",
                "bySong" to "按歌曲",
                "standalone" to "独立"
            ),
            selected = state.aiHistoryFilter,
            onSelect = { state.aiHistoryFilter = it },
            fullWidth = true,
            height = 36.dp,
            fontSizeSp = 12.5f,
            modifier = Modifier.fillMaxWidth()
        )

        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = YoiyaBorder.cardBorder()
        ) {
            AiHistorySessionListBody(
                state = state,
                onAfterAction = onDismiss,
                modifier = Modifier.fillMaxSize().padding(8.dp)
            )
        }
    }
}

@Composable
private fun AiHistorySidebarContent(
    state: SearchScreenState,
    showCloseButton: Boolean,
    onClose: () -> Unit,
    onAfterAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ExpressiveFilledButton(
                text = "新对话",
                icon = LucideIcons.Plus,
                height = 36.dp,
                modifier = Modifier.weight(1f),
                onClick = {
                    state.startNewChat()
                    onAfterAction?.invoke()
                }
            )
            if (showCloseButton) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(34.dp).desktopHandCursor()
                ) {
                    Icon(LucideIcons.X, contentDescription = "关闭历史栏", modifier = Modifier.size(18.dp))
                }
            }
        }

        ExpressiveTextField(
            value = state.aiHistoryQuery,
            onValueChange = { state.aiHistoryQuery = it },
            placeholder = "搜索历史对话…",
            leadingIcon = LucideIcons.Search,
            height = 36.dp,
            modifier = Modifier.fillMaxWidth(),
            trailingContent = if (state.aiHistoryQuery.isNotEmpty()) {
                {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .desktopHandCursor()
                            .clickable { state.aiHistoryQuery = "" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            LucideIcons.X,
                            contentDescription = "清除搜索",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            } else null
        )

        ExpressiveSegmentedControl(
            options = listOf(
                "all" to "全部",
                "bySong" to "按歌曲",
                "standalone" to "独立"
            ),
            selected = state.aiHistoryFilter,
            onSelect = { state.aiHistoryFilter = it },
            fullWidth = true,
            height = 36.dp,
            fontSizeSp = 12f,
            modifier = Modifier.fillMaxWidth()
        )

        AiHistorySessionListBody(
            state = state,
            onAfterAction = onAfterAction,
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}

@Composable
private fun AiHistorySessionListBody(
    state: SearchScreenState,
    onAfterAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var expandedSongIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val filtered = remember(state.aiHistorySessions, state.aiHistoryFilter, state.aiHistoryQuery) {
        val byMode = when (state.aiHistoryFilter) {
            "standalone" -> state.aiHistorySessions.filter { it.projectId.isBlank() }
            "bySong" -> state.aiHistorySessions.filter { it.projectId.isNotBlank() }
            else -> state.aiHistorySessions
        }
        val kw = state.aiHistoryQuery.trim()
        if (kw.isEmpty()) byMode
        else byMode.filter { s ->
            s.title.contains(kw, ignoreCase = true) ||
                s.projectTitle.contains(kw, ignoreCase = true) ||
                s.preview.contains(kw, ignoreCase = true)
        }
    }

    val groupedBySong = remember(filtered, state.aiHistoryFilter) {
        if (state.aiHistoryFilter != "bySong") emptyList()
        else filtered
            .groupBy { it.projectId to it.projectTitle.ifBlank { "未命名歌曲" } }
            .entries
            .sortedByDescending { (_, list) -> list.maxOfOrNull { it.updatedAt }.orEmpty() }
    }

    val groupedByTime = remember(filtered, state.aiHistoryFilter) {
        if (state.aiHistoryFilter == "bySong") emptyList()
        else {
            val order = listOf("今天", "近 7 天", "更早")
            val map = filtered.groupBy { timeBucketFor(it.updatedAt) }
            order.mapNotNull { label -> map[label]?.takeIf { it.isNotEmpty() }?.let { label to it } }
        }
    }

    Box(modifier = modifier) {
        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (state.aiHistoryQuery.isNotBlank()) "未找到匹配的对话" else "暂无历史对话",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else if (state.aiHistoryFilter == "bySong") {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(groupedBySong, key = { it.key.first }) { (songKey, list) ->
                    val (pid, pTitle) = songKey
                    val expanded = pid in expandedSongIds || groupedBySong.size <= 3
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .desktopHandCursor()
                                .clickable {
                                    expandedSongIds = if (pid in expandedSongIds) expandedSongIds - pid else expandedSongIds + pid
                                }
                                .padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                LucideIcons.Music2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = pTitle,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            ExpressiveChip("${list.size}", tone = "primary")
                            Icon(
                                if (expanded) LucideIcons.ChevronUp else LucideIcons.ChevronDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (expanded) {
                            list.forEach { sess ->
                                AiHistorySidebarRow(
                                    sess = sess,
                                    active = sess.id == state.aiSessionId,
                                    showSongBadge = false,
                                    onClick = {
                                        state.selectSession(sess)
                                        onAfterAction?.invoke()
                                    },
                                    onRename = { state.renamingSession = sess },
                                    onDelete = { state.deleteSession(sess) }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    bottom = 8.dp,
                    end = if (PlatformInfo.isDesktop) YoiyaSpacing.DesktopScrollbarGutter else 0.dp
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                groupedByTime.forEach { (bucketLabel, list) ->
                    item(key = "bucket_$bucketLabel") {
                        Text(
                            text = bucketLabel,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                            modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 3.dp)
                        )
                    }
                    items(list, key = { it.id }) { sess ->
                        AiHistorySidebarRow(
                            sess = sess,
                            active = sess.id == state.aiSessionId,
                            showSongBadge = state.aiHistoryFilter == "all" && sess.projectId.isNotBlank(),
                            onClick = {
                                state.selectSession(sess)
                                onAfterAction?.invoke()
                            },
                            onRename = { state.renamingSession = sess },
                            onDelete = { state.deleteSession(sess) }
                        )
                    }
                }
            }
        }
        DesktopVerticalScrollbar(listState)
    }
}

@Composable
private fun AiHistorySidebarRow(
    sess: AiChatSessionSummary,
    active: Boolean,
    showSongBadge: Boolean,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val bgColor = if (active) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    } else {
        Color.Transparent
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        modifier = Modifier
            .fillMaxWidth()
            .desktopHandCursor()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 9.dp, end = 3.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = sess.title.ifBlank { sess.preview.ifBlank { "未命名对话" } },
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (showSongBadge) {
                        ExpressiveChip(
                            text = sess.projectTitle.ifBlank { "歌曲" },
                            tone = "primary"
                        )
                    }
                    Text(
                        text = "${sess.messageCount} 条",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        maxLines = 1
                    )
                }
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(26.dp).desktopHandCursor()
                ) {
                    Icon(
                        LucideIcons.MoreVertical,
                        contentDescription = "会话操作",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                        modifier = Modifier.size(14.dp)
                    )
                }
                ExpressiveDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    minWidth = 144.dp
                ) {
                    ExpressiveMenuRow(
                        icon = LucideIcons.Pencil,
                        label = "重命名",
                        onClick = {
                            menuOpen = false
                            onRename()
                        }
                    )
                    ExpressiveMenuRow(
                        icon = LucideIcons.Trash2,
                        label = "删除",
                        tint = MaterialTheme.colorScheme.error,
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AiChatMainColumn(
    state: SearchScreenState,
    isCompact: Boolean,
    isSinglePane: Boolean,
    historyExpanded: Boolean,
    onToggleHistory: () -> Unit,
    isMobileImeVisible: Boolean,
    modifier: Modifier = Modifier
) {
    val msgListState = rememberLazyListState()
    val currentCfg = state.currentAiProviderConfig()

    LaunchedEffect(state.aiMessages.size, state.aiMessages.lastOrNull()?.content?.length) {
        if (state.aiMessages.isNotEmpty()) {
            runCatching {
                msgListState.animateScrollToItem(state.aiMessages.lastIndex)
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Compact top bar inside AI workspace
        if (isSinglePane) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onToggleHistory,
                    modifier = Modifier.size(34.dp).desktopHandCursor()
                ) {
                    Icon(
                        imageVector = LucideIcons.Clock,
                        contentDescription = "历史对话",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                AiProviderModelSelectors(
                    store = state.store,
                    providerId = currentCfg?.id ?: state.aiProviderId,
                    selectedModel = state.aiModel,
                    onProviderSelected = { state.selectProvider(it) },
                    onModelSelected = { state.aiModel = it },
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { state.startNewChat() },
                    modifier = Modifier.size(34.dp).desktopHandCursor()
                ) {
                    Icon(
                        imageVector = LucideIcons.Plus,
                        contentDescription = "新对话",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    DesktopTooltip(if (historyExpanded) "收起历史记录" else "展开历史记录") {
                        IconButton(
                            onClick = onToggleHistory,
                            modifier = Modifier.size(34.dp).desktopHandCursor()
                        ) {
                            Icon(
                                imageVector = LucideIcons.Menu,
                                contentDescription = "历史记录",
                                tint = if (historyExpanded) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    if (!historyExpanded) {
                        DesktopTooltip("新对话") {
                            IconButton(
                                onClick = { state.startNewChat() },
                                modifier = Modifier.size(34.dp).desktopHandCursor()
                            ) {
                                Icon(
                                    imageVector = LucideIcons.Plus,
                                    contentDescription = "新对话",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    if (state.aiSessionProjectTitle.isNotBlank()) {
                        ExpressiveChip(text = state.aiSessionProjectTitle, tone = "primary")
                    }
                    Text(
                        text = state.aiSessionTitle.ifBlank { "新对话" },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                AiProviderModelSelectors(
                    store = state.store,
                    providerId = currentCfg?.id ?: state.aiProviderId,
                    selectedModel = state.aiModel,
                    onProviderSelected = { state.selectProvider(it) },
                    onModelSelected = { state.aiModel = it },
                    modifier = Modifier.widthIn(min = 210.dp, max = 310.dp)
                )
            }
        }

        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        )

        // Centered ChatGPT message stream
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (state.aiMessages.isEmpty()) {
                AiEmptyWelcomeState(
                    isCompact = isCompact,
                    onPickPreset = { prefix ->
                        state.aiInput = prefix
                        state.requestAiFocusDelayed()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    state = msgListState,
                    contentPadding = PaddingValues(
                        start = if (isCompact) 14.dp else 24.dp,
                        end = if (isCompact) 14.dp else 24.dp + YoiyaSpacing.DesktopScrollbarGutter,
                        top = 18.dp,
                        bottom = 18.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.aiMessages, key = { it.id }) { msg ->
                        val isLast = msg.id == state.aiMessages.lastOrNull()?.id
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Box(modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                                if (msg.role == "user") {
                                    AiUserBubble(msg)
                                } else {
                                    AiAssistantProse(
                                        msg = msg,
                                        isStreaming = state.aiStreaming && isLast,
                                        state = state
                                    )
                                }
                            }
                        }
                    }
                }
                DesktopVerticalScrollbar(msgListState)
            }
        }

        // Bottom floating capsule composer
        val composerBottomPad = when {
            PlatformInfo.isDesktop -> 14.dp
            isMobileImeVisible -> 8.dp
            else -> 88.dp
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (!PlatformInfo.isDesktop) Modifier.imePadding() else Modifier)
                .then(if (!PlatformInfo.isDesktop && !isMobileImeVisible) Modifier.navigationBarsPadding() else Modifier)
                .padding(
                    start = if (isCompact) 12.dp else 24.dp,
                    end = if (isCompact) 12.dp else 24.dp,
                    top = 6.dp,
                    bottom = composerBottomPad
                ),
            contentAlignment = Alignment.Center
        ) {
            AiFloatingComposer(
                state = state,
                isCompact = isCompact,
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiEmptyWelcomeState(
    isCompact: Boolean,
    onPickPreset: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = if (isCompact) 18.dp else 24.dp,
                vertical = if (isCompact) 18.dp else 28.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 14.dp else 18.dp, Alignment.CenterVertically)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (isCompact) 44.dp else 50.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LucideIcons.Sparkles,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(if (isCompact) 21.dp else 24.dp)
                )
            }
            Text(
                text = "歌词精翻与解析助手",
                fontSize = if (isCompact) 18.sp else 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "粘贴日文歌词、意象或句段，支持多轮追问与自动保存历史记录",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        FlowRow(
            modifier = Modifier.widthIn(max = 600.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(if (isCompact) 8.dp else 10.dp)
        ) {
            AI_EMPTY_PRESETS.forEach { preset ->
                Surface(
                    onClick = { onPickPreset(preset.promptPrefix) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier
                        .then(
                            if (isCompact) Modifier.fillMaxWidth()
                            else Modifier.widthIn(min = 210.dp, max = 280.dp)
                        )
                        .desktopHandCursor()
                ) {
                    Column(
                        modifier = Modifier.padding(
                            horizontal = if (isCompact) 13.dp else 14.dp,
                            vertical = if (isCompact) 10.dp else 12.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = preset.label,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = preset.desc,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiUserBubble(msg: AiChatMessage) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterEnd
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = 6.dp
            ),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.widthIn(max = 560.dp)
        ) {
            SelectionContainer {
                Text(
                    text = msg.content,
                    fontSize = 14.5.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                )
            }
        }
    }
}

@Composable
private fun AiAssistantProse(
    msg: AiChatMessage,
    isStreaming: Boolean,
    state: SearchScreenState
) {
    val clipboard = LocalClipboardManager.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(26.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = LucideIcons.Sparkles,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(14.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (msg.content.isBlank() && isStreaming) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 3.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(
                        text = "正在思考…",
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                ComposeMarkdown(
                    content = msg.content,
                    fontSize = 14.5.sp,
                    lineHeight = 23.sp,
                    streaming = isStreaming
                )
                if (msg.content.isNotBlank() && !isStreaming) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GhostActionButton(
                            icon = LucideIcons.Copy,
                            label = "复制",
                            onClick = {
                                clipboard.setText(AnnotatedString(msg.content))
                                state.store.notify("已复制 AI 回复")
                            }
                        )
                        GhostActionButton(
                            icon = LucideIcons.RotateCcw,
                            label = "重新生成",
                            onClick = { state.regenerateFromMessage(msg.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GhostActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .desktopHandCursor()
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.5.dp)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AiFloatingComposer(
    state: SearchScreenState,
    isCompact: Boolean,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val inputScroll = rememberScrollState()
    val inputStyle = LocalTextStyle.current.copy(
        fontSize = 14.5.sp,
        lineHeight = 21.sp,
        color = MaterialTheme.colorScheme.onSurface,
        platformStyle = platformNoFontPaddingStyle(),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both
        )
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = if (focused) 1.5.dp else 1.dp,
            color = if (focused) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
        ),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { runCatching { state.aiFocus.requestFocus() } }
                .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 38.dp, max = 160.dp)
            ) {
                if (state.aiInput.isEmpty()) {
                    Text(
                        text = "粘贴歌词句或段落，让 AI 解析意象、双关与多种译法…",
                        style = inputStyle.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        ),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = state.aiInput,
                    onValueChange = { state.aiInput = it },
                    textStyle = inputStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    interactionSource = interactionSource,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 24.dp)
                        .verticalScroll(inputScroll)
                        .focusRequester(state.aiFocus)
                        .onPreviewKeyEvent { ev ->
                            if (PlatformInfo.isDesktop && !isCompact &&
                                ev.type == KeyEventType.KeyDown &&
                                ev.key == Key.Enter &&
                                !ev.isShiftPressed
                            ) {
                                state.sendAiMessage()
                                true
                            } else false
                        }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (PlatformInfo.isDesktop && !isCompact) "Enter 发送 · Shift+Enter 换行" else "",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
                Spacer(Modifier.weight(1f))
                Surface(
                    onClick = {
                        if (state.aiStreaming) state.stopAiStreaming()
                        else state.sendAiMessage()
                    },
                    enabled = state.aiStreaming || state.aiInput.isNotBlank(),
                    shape = CircleShape,
                    color = if (state.aiStreaming) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    contentColor = if (state.aiStreaming) MaterialTheme.colorScheme.onError
                    else MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp).desktopHandCursor()
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (state.aiStreaming) LucideIcons.Square else LucideIcons.Send,
                            contentDescription = if (state.aiStreaming) "停止生成" else "发送",
                            modifier = Modifier.size(if (state.aiStreaming) 14.dp else 17.dp)
                        )
                    }
                }
            }
        }
    }
}
