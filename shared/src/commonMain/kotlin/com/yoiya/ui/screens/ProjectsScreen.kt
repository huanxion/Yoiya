package com.yoiya.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonObject
import com.yoiya.app.model.SongProjectSummary
import com.yoiya.ui.components.CoverImage
import com.yoiya.ui.components.EditSongInfoDialog
import com.yoiya.ui.components.ExpressiveAlertDialogHost
import com.yoiya.ui.components.ExpressiveBottomSheetHost
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveDropdownMenu
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveMenuRow
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveProgressBar
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveSlideDurationMs
import com.yoiya.ui.components.ExpressiveSlideEasing
import com.yoiya.ui.components.ExpressiveStickyHeader
import com.yoiya.ui.components.ExpressiveTextField
import com.yoiya.ui.components.ExpressiveTextPillButton
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.components.ImportRefDialog
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.navigation.KeepAliveSlideHost
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.NavTab
import com.yoiya.ui.theme.LocalMobileDockMetrics
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaElevation
import com.yoiya.ui.theme.YoiyaElevation.yoiyaCardShadow
import com.yoiya.ui.theme.YoiyaLineStyles
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing
import androidx.compose.material3.LocalTextStyle
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

data class ProjectsScrollStates(
    val projectGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    val refGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    val projectListState: androidx.compose.foundation.lazy.LazyListState,
    val refListState: androidx.compose.foundation.lazy.LazyListState
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectsScreen(
    store: AppStore,
    isCompact: Boolean,
    scrollStates: ProjectsScrollStates? = null,
    hiddenCoverProjectId: String? = null,
    onRegisterItemBounds: ((id: String, cardRect: Rect, coverRect: Rect) -> Unit)? = null,
    onUnregisterItemBounds: ((id: String) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    var importOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var desktopMoreOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var menuTarget by remember { mutableStateOf<SongProjectSummary?>(null) }
    var confirmingDelete by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<SongProjectSummary?>(null) }
    var desktopDeleteTarget by remember { mutableStateOf<SongProjectSummary?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var mobileSearchOpen by remember { mutableStateOf(false) }
    var headerBottomInRoot by remember { mutableStateOf<Float?>(null) }
    val searchFocusRequester = remember { FocusRequester() }
    val mobileSearchFocusRequester = remember { FocusRequester() }
    val localProjectGrid = rememberLazyGridState()
    val localRefGrid = rememberLazyGridState()
    val localProjectList = rememberLazyListState()
    val localRefList = rememberLazyListState()
    val projectGridState = scrollStates?.projectGridState ?: localProjectGrid
    val referenceGridState = scrollStates?.refGridState ?: localRefGrid
    val projectListState = scrollStates?.projectListState ?: localProjectList
    val referenceListState = scrollStates?.refListState ?: localRefList
    val zCounter = remember { floatArrayOf(0f) }

    LaunchedEffect(store.focusSearchTick) {
        if (store.focusSearchTick > 0 && store.tab == NavTab.Projects && !isCompact) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(mobileSearchOpen) {
        if (mobileSearchOpen) {
            kotlinx.coroutines.delay(80L)
            runCatching { mobileSearchFocusRequester.requestFocus() }
        }
    }

    val onEditSong: (SongProjectSummary) -> Unit = remember { { editTarget = it } }
    val onToggleSongKind: (SongProjectSummary) -> Unit = remember(store, scope) {
        { moveItem ->
            val nextKind = if (moveItem.kind == "project") "reference" else "project"
            scope.launch {
                try {
                    store.repository.moveProjectKind(moveItem.id, nextKind)
                    store.refreshProjects(notifyBridge = true)
                    store.notify("已将「${moveItem.title}」移至${if (nextKind == "reference") "参考库" else "翻译"}")
                } catch (err: Throwable) {
                    store.notify("移动失败：${err.message}")
                }
            }
        }
    }
    val onDeleteSongConfirmed: (SongProjectSummary) -> Unit = remember(store, scope) {
        { delItem ->
            scope.launch {
                try {
                    store.repository.deleteProject(delItem.id)
                    store.refreshProjects(notifyBridge = true)
                    store.notify("已删除「${delItem.title}」")
                } catch (err: Throwable) {
                    store.notify("删除失败：${err.message}")
                }
            }
        }
    }

    val enrich = store.enrichStatus
    val useCardLayout = when (store.settings.projectListLayout) {
        "card" -> true
        "list" -> false
        else -> !isCompact
    }

    val sortOptions = remember {
        listOf(
            "updatedAt" to "最近修改",
            "createdAt" to "创建时间",
            "title" to "曲名",
            "artist" to "P主 / 作者",
            "progress" to "翻译进度"
        )
    }
    val currentSortBy = store.settings.projectSortBy.ifBlank { "updatedAt" }
    val currentSortOrder = if (store.settings.projectSortOrder == "asc") "asc" else "desc"
    val isSortAsc = currentSortOrder == "asc"
    val currentSortShortLabel = when (currentSortBy) {
        "createdAt" -> "创建"
        "title" -> "曲名"
        "artist" -> "P主"
        "progress" -> "进度"
        else -> "修改"
    }
    suspend fun resetActiveScrollToTop() {
        withTimeoutOrNull(80L) {
            if (useCardLayout) {
                val st = if (store.projectsKind == "reference") referenceGridState else projectGridState
                if (st.firstVisibleItemIndex > 0 || st.firstVisibleItemScrollOffset > 0) {
                    st.scrollToItem(0, 0)
                }
            } else {
                val st = if (store.projectsKind == "reference") referenceListState else projectListState
                if (st.firstVisibleItemIndex > 0 || st.firstVisibleItemScrollOffset > 0) {
                    st.scrollToItem(0, 0)
                }
            }
        }
    }
    fun selectSort(nextBy: String) {
        val nextOrder = if (nextBy == currentSortBy) {
            if (isSortAsc) "desc" else "asc"
        } else {
            if (nextBy == "title" || nextBy == "artist") "asc" else "desc"
        }
        scope.launch {
            runCatching { resetActiveScrollToTop() }
            store.updateSettings(
                { it.copy(projectSortBy = nextBy, projectSortOrder = nextOrder) },
                JsonObject().apply {
                    addProperty("projectSortBy", nextBy)
                    addProperty("projectSortOrder", nextOrder)
                }
            )
        }
    }
    fun toggleSortOrder() {
        val nextOrder = if (isSortAsc) "desc" else "asc"
        scope.launch {
            runCatching { resetActiveScrollToTop() }
            store.updateSettings(
                { it.copy(projectSortOrder = nextOrder) },
                JsonObject().apply { addProperty("projectSortOrder", nextOrder) }
            )
        }
    }

    val horizontalPad = if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop
    val bottomClearance = if (isCompact) LocalMobileDockMetrics.current.listBottomClearance else 28.dp

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val paneWidth = maxWidth
        val collapseActionsToMore = !isCompact && paneWidth < 790.dp
        val searchWidth by animateDpAsState(
            targetValue = when {
                paneWidth >= 940.dp -> 210.dp
                paneWidth >= 790.dp -> 165.dp
                paneWidth >= 600.dp -> 168.dp
                else -> 124.dp
            },
            animationSpec = tween(220),
            label = "searchWidth"
        )

    Column(modifier = Modifier.fillMaxSize()) {
        // Shared sticky top bar matching `.projects-header-row`
        ExpressiveStickyHeader(
            title = "项目",
            isCompact = isCompact,
            onHeaderBottomInRoot = { headerBottomInRoot = it },
            trailing = {
                if (!isCompact) {
                    ExpressiveTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = if (searchWidth >= 165.dp) "筛选曲名 / P主… (Ctrl+F)" else "筛选…",
                        leadingIcon = LucideIcons.Search,
                        focusRequester = searchFocusRequester,
                        height = 36.dp,
                        modifier = Modifier.width(searchWidth),
                        trailingContent = if (searchQuery.isNotEmpty()) {
                            {
                                DesktopTooltip("清除筛选") {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .desktopHandCursor()
                                            .clickable { searchQuery = "" },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            LucideIcons.X,
                                            contentDescription = "清除筛选",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        } else null
                    )

                    Box {
                        val showSortText = paneWidth >= 700.dp
                        if (showSortText) {
                            DesktopTooltip("排序方式") {
                                ExpressiveOutlinedButton(
                                    text = "$currentSortShortLabel ${if (isSortAsc) "↑" else "↓"}",
                                    icon = LucideIcons.ArrowUpDown,
                                    height = 36.dp,
                                    onClick = { sortMenuOpen = true }
                                )
                            }
                        } else {
                            DesktopTooltip("排序方式") {
                                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                    FilledTonalIconButton(
                                        onClick = { sortMenuOpen = true },
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        modifier = Modifier.size(36.dp).desktopHandCursor()
                                    ) {
                                        Icon(
                                            imageVector = LucideIcons.ArrowUpDown,
                                            contentDescription = "排序方式",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                        ExpressiveDropdownMenu(
                            expanded = sortMenuOpen,
                            onDismissRequest = { sortMenuOpen = false },
                            minWidth = 216.dp
                        ) {
                            sortOptions.forEach { (key, label) ->
                                val selected = key == currentSortBy
                                val suffix = if (selected) (if (isSortAsc) "（↑ 升序）" else "（↓ 降序）") else ""
                                ExpressiveMenuRow(
                                    icon = if (selected) LucideIcons.Check else LucideIcons.ArrowUpDown,
                                    label = label + suffix,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else null,
                                    onClick = {
                                        sortMenuOpen = false
                                        selectSort(key)
                                    }
                                )
                            }
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                            ExpressiveMenuRow(
                                icon = LucideIcons.ArrowUpDown,
                                label = "切换正倒序（当前：${if (isSortAsc) "升序" else "降序"}）",
                                onClick = {
                                    sortMenuOpen = false
                                    toggleSortOrder()
                                }
                            )
                        }
                    }
                }

                ExpressiveSegmentedControl(
                    options = listOf("project" to "翻译", "reference" to "参考库"),
                    selected = store.projectsKind,
                    onSelect = { store.selectProjectsKind(it) },
                    height = YoiyaControlSize.Pill,
                    horizontalPadding = if (isCompact) 12.dp else 16.dp
                )

                if (!isCompact) {
                    AnimatedContent(
                        targetState = collapseActionsToMore,
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                        label = "desktopHeaderActions"
                    ) { collapsed ->
                        if (!collapsed) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ExpressiveOutlinedButton(
                                    text = if (enrich?.running == true) "补全中 ${enrich.done}/${enrich.total}" else "补全封面",
                                    icon = if (enrich?.running == true) null else LucideIcons.ImageDown,
                                    enabled = enrich?.running != true,
                                    onClick = { store.startCoverEnrich() }
                                )
                                ExpressiveTonalButton(
                                    text = "导入",
                                    icon = LucideIcons.Import,
                                    onClick = { importOpen = true }
                                )
                            }
                        } else {
                            Box {
                                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                    FilledTonalIconButton(
                                        onClick = { desktopMoreOpen = true },
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                        ),
                                        modifier = Modifier.size(36.dp).desktopHandCursor()
                                    ) {
                                        if (enrich?.running == true) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = LucideIcons.MoreVertical,
                                                contentDescription = "更多操作",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                                ExpressiveDropdownMenu(
                                    expanded = desktopMoreOpen,
                                    onDismissRequest = { desktopMoreOpen = false },
                                    minWidth = 200.dp
                                ) {
                                    ExpressiveMenuRow(
                                        icon = LucideIcons.Import,
                                        label = "导入歌词",
                                        onClick = {
                                            desktopMoreOpen = false
                                            importOpen = true
                                        }
                                    )
                                    ExpressiveMenuRow(
                                        icon = LucideIcons.ImageDown,
                                        label = if (enrich?.running == true) "补全中 ${enrich.done}/${enrich.total}" else "一键补全封面",
                                        enabled = enrich?.running != true,
                                        onClick = {
                                            desktopMoreOpen = false
                                            store.startCoverEnrich()
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        val searchActive = mobileSearchOpen || searchQuery.isNotEmpty()
                        FilledTonalIconButton(
                            onClick = { mobileSearchOpen = !mobileSearchOpen },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (searchActive) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                contentColor = if (searchActive) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            ),
                            modifier = Modifier.size(YoiyaControlSize.Pill)
                        ) {
                            Icon(
                                imageVector = LucideIcons.Search,
                                contentDescription = "筛选项目",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Box {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                            FilledTonalIconButton(
                                onClick = { moreOpen = true },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.size(YoiyaControlSize.Pill)
                            ) {
                                if (enrich?.running == true) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        imageVector = LucideIcons.MoreVertical,
                                        contentDescription = "更多操作",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                        ExpressiveDropdownMenu(
                            expanded = moreOpen,
                            onDismissRequest = { moreOpen = false },
                            minWidth = 212.dp
                        ) {
                            ExpressiveMenuRow(
                                icon = LucideIcons.Import,
                                label = "导入歌词",
                                onClick = {
                                    moreOpen = false
                                    importOpen = true
                                }
                            )
                            ExpressiveMenuRow(
                                icon = LucideIcons.ImageDown,
                                label = if (enrich?.running == true) "补全中 ${enrich.done}/${enrich.total}" else "一键补全封面",
                                enabled = enrich?.running != true,
                                onClick = {
                                    moreOpen = false
                                    store.startCoverEnrich()
                                }
                            )
                            ExpressiveMenuRow(
                                icon = LucideIcons.PenLine,
                                label = "新建翻译",
                                onClick = {
                                    moreOpen = false
                                    store.setNewSongModalOpen(true)
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                            Text(
                                text = "排序方式（点已选项切换正倒序）",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                            sortOptions.forEach { (key, label) ->
                                val selected = key == currentSortBy
                                val suffix = if (selected) (if (isSortAsc) "（↑）" else "（↓）") else ""
                                ExpressiveMenuRow(
                                    icon = if (selected) LucideIcons.Check else LucideIcons.ArrowUpDown,
                                    label = label + suffix,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else null,
                                    onClick = {
                                        moreOpen = false
                                        selectSort(key)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        )

        AnimatedVisibility(
            visible = isCompact && mobileSearchOpen,
            enter = YoiyaMotion.collapseEnter(),
            exit = YoiyaMotion.collapseExit()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad)
                    .padding(top = 4.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "筛选曲名 / 译名 / P主 / 歌姬…",
                    leadingIcon = LucideIcons.Search,
                    focusRequester = mobileSearchFocusRequester,
                    height = YoiyaControlSize.Field,
                    modifier = Modifier.fillMaxWidth(),
                    trailingContent = {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (searchQuery.isNotEmpty()) {
                                        searchQuery = ""
                                    } else {
                                        mobileSearchOpen = false
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                LucideIcons.X,
                                contentDescription = if (searchQuery.isNotEmpty()) "清除筛选" else "关闭筛选",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                )
            }
        }

        if (enrich?.running == true) {
            ExpressiveCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad)
                    .padding(top = 12.dp),
                contentPadding = 12.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "正在匹配封面：${enrich.currentTitle}",
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${enrich.done}/${enrich.total}（命中 ${enrich.found}）",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Spacer(Modifier.height(6.dp))
                ExpressiveProgressBar(
                    progress = if (enrich.total > 0) enrich.done.toFloat() / enrich.total.toFloat() else 0f
                )
            }
        }

        KeepAliveSlideHost(
            currentKey = store.projectsKind,
            keyOrder = { if (it == "reference") 1 else 0 },
            horizontal = true,
            enterDurationMs = ExpressiveSlideDurationMs,
            exitDurationMs = ExpressiveSlideDurationMs,
            enterEasing = ExpressiveSlideEasing,
            exitEasing = ExpressiveSlideEasing,
            enterOffsetPx = { it },
            exitOffsetPx = { it },
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) { activeKind ->
            val kindItems = store.projectsForKind(activeKind)
            val kindLoading = !store.isKindLoaded(activeKind) && store.projectsLoading
            val kindVisible = remember(kindItems, searchQuery, currentSortBy, currentSortOrder) {
                val q = searchQuery.trim().lowercase()
                val filtered = if (q.isEmpty()) kindItems
                else kindItems.filter { p ->
                    p.title.lowercase().contains(q) ||
                        p.translatedTitle.lowercase().contains(q) ||
                        p.artist.lowercase().contains(q) ||
                        p.vocalist.lowercase().contains(q) ||
                        p.album.lowercase().contains(q)
                }
                val comparator = when (currentSortBy) {
                    "createdAt" -> compareBy<SongProjectSummary>({ it.createdAt }, { it.updatedAt })
                    "title" -> compareBy<SongProjectSummary>(
                        { it.title.ifBlank { it.translatedTitle }.lowercase() },
                        { it.updatedAt }
                    )
                    "artist" -> compareBy<SongProjectSummary>(
                        { it.artist.ifBlank { "\uFFFF" }.lowercase() },
                        { it.title.lowercase() }
                    )
                    "progress" -> compareBy<SongProjectSummary>(
                        { it.progressPct },
                        { it.translatedCount },
                        { it.updatedAt }
                    )
                    else -> compareBy<SongProjectSummary>({ it.updatedAt }, { it.title.lowercase() })
                }
                if (isSortAsc) filtered.sortedWith(comparator)
                else filtered.sortedWith(comparator.reversed())
            }
            val paneGridState = if (activeKind == "reference") referenceGridState else projectGridState
            val paneListState = if (activeKind == "reference") referenceListState else projectListState
            var prevTopId by remember(activeKind) { mutableStateOf<String?>(null) }
            var prevSortKey by remember(activeKind) { mutableStateOf("$currentSortBy:$currentSortOrder:$searchQuery") }
            val currentTopId = kindVisible.firstOrNull()?.id
            val currentSortKey = "$currentSortBy:$currentSortOrder:$searchQuery"
            LaunchedEffect(currentTopId, currentSortBy, currentSortOrder, useCardLayout, searchQuery) {
                val shouldScrollToTop = prevTopId != null &&
                    currentTopId != null &&
                    currentTopId != prevTopId &&
                    currentSortKey == prevSortKey &&
                    currentSortBy == "updatedAt" &&
                    !isSortAsc
                prevTopId = currentTopId
                prevSortKey = currentSortKey
                if (shouldScrollToTop) {
                    if (useCardLayout) {
                        if (paneGridState.firstVisibleItemIndex > 0 || paneGridState.firstVisibleItemScrollOffset > 0) {
                            paneGridState.animateScrollToItem(0, 0)
                        }
                    } else {
                        if (paneListState.firstVisibleItemIndex > 0 || paneListState.firstVisibleItemScrollOffset > 0) {
                            paneListState.animateScrollToItem(0, 0)
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                when {
                kindLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(bottom = bottomClearance),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }

                kindItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = horizontalPad)
                            .padding(bottom = bottomClearance),
                        contentAlignment = Alignment.Center
                    ) {
                        ExpressiveCard(
                            modifier = Modifier.fillMaxWidth(if (isCompact) 1f else 0.65f),
                            contentPadding = 28.dp
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    LucideIcons.Music2,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = if (activeKind == "project") "还没有翻译项目" else "参考库还是空的",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Text(
                                    text = if (activeKind == "project") {
                                        "点击导航栏的「笔形图标」，搜索曲名即可自动抓取封面、歌词原文与标音 Ruby"
                                    } else {
                                        "点击「导入」，支持文件批量导入或直接粘贴纯日文 / 双语歌词"
                                    },
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                ExpressiveFilledButton(
                                    text = if (activeKind == "project") "立即新建翻译" else "导入歌词",
                                    onClick = {
                                        if (activeKind == "project") store.setNewSongModalOpen(true)
                                        else importOpen = true
                                    }
                                )
                                if (activeKind == "reference") {
                                    ExpressiveTonalButton(
                                        text = "打开推荐包中心",
                                        icon = LucideIcons.Sparkles,
                                        onClick = { store.openPackCenter() }
                                    )
                                }
                            }
                        }
                    }
                }

                kindItems.isNotEmpty() && kindVisible.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = horizontalPad)
                            .padding(bottom = bottomClearance),
                        contentAlignment = Alignment.Center
                    ) {
                        ExpressiveCard(
                            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                            contentPadding = 24.dp
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    LucideIcons.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                    modifier = Modifier.size(36.dp)
                                )
                                Text("未找到匹配的曲目", fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                                Text(
                                    "关键词「${searchQuery.trim()}」在当前列表中没有结果",
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                ExpressiveTonalButton(
                                    text = "清除筛选",
                                    onClick = { searchQuery = "" }
                                )
                            }
                        }
                    }
                }

                useCardLayout -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            state = paneGridState,
                            columns = if (isCompact) GridCells.Fixed(2) else GridCells.FixedSize(216.dp),
                            contentPadding = PaddingValues(
                                start = horizontalPad,
                                end = horizontalPad,
                                top = if (isCompact) YoiyaSpacing.Xs else 4.dp,
                                bottom = bottomClearance
                            ),
                            horizontalArrangement = if (isCompact) Arrangement.spacedBy(12.dp) else Arrangement.spacedBy(22.dp, Alignment.Start),
                            verticalArrangement = Arrangement.Top,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item(key = "__top_anchor__", span = { GridItemSpan(maxLineSpan) }) {
                                Spacer(Modifier.height(0.dp))
                            }
                            items(kindVisible, key = { it.id }) { item ->
                                ProjectGridCard(
                                    item = item,
                                    coversDir = store.repository.coversDir,
                                    isCompact = isCompact,
                                    hideCover = item.id == hiddenCoverProjectId,
                                    modifier = Modifier
                                        .animateItem(
                                            fadeInSpec = tween(220),
                                            placementSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                                            fadeOutSpec = tween(180)
                                        )
                                        .padding(bottom = if (isCompact) 12.dp else 22.dp),
                                    onRegisterBounds = onRegisterItemBounds,
                                    onUnregisterBounds = onUnregisterItemBounds,
                                    onClick = { cRect, covRect ->
                                        store.openEditor(
                                            item,
                                            sourceCardRect = cRect,
                                            sourceCoverRect = covRect,
                                            sourceCardCornerDp = if (isCompact) 20f else 22f,
                                            sourceCoverCornerDp = YoiyaRadius.CoverLarge.value,
                                            editorCoverCornerDp = YoiyaRadius.CoverEditorFromCard.value,
                                            listViewportTopInRoot = headerBottomInRoot
                                        )
                                    },
                                    onLongClick = {
                                        confirmingDelete = false
                                        menuTarget = item
                                    },
                                    onEdit = { onEditSong(item) },
                                    onToggleKind = { onToggleSongKind(item) },
                                    onRequestDelete = { desktopDeleteTarget = item }
                                )
                            }
                        }
                        DesktopVerticalScrollbar(paneGridState)
                    }
                }

                else -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = paneListState,
                            contentPadding = PaddingValues(
                                start = horizontalPad,
                                end = horizontalPad,
                                top = if (isCompact) YoiyaSpacing.Xs else 4.dp,
                                bottom = bottomClearance
                            ),
                            verticalArrangement = Arrangement.Top,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            item(key = "__top_anchor__") {
                                Spacer(Modifier.height(0.dp))
                            }
                            items(kindVisible, key = { it.id }) { item ->
                                ProjectListRow(
                                    item = item,
                                    coversDir = store.repository.coversDir,
                                    isCompact = isCompact,
                                    hideCover = item.id == hiddenCoverProjectId,
                                    modifier = Modifier
                                        .animateItem(
                                            fadeInSpec = tween(220),
                                            placementSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                                            fadeOutSpec = tween(180)
                                        )
                                        .padding(bottom = 12.dp),
                                    onRegisterBounds = onRegisterItemBounds,
                                    onUnregisterBounds = onUnregisterItemBounds,
                                    onClick = { cRect, covRect ->
                                        store.openEditor(
                                            item,
                                            sourceCardRect = cRect,
                                            sourceCoverRect = covRect,
                                            sourceCardCornerDp = 18f,
                                            sourceCoverCornerDp = YoiyaRadius.CoverSmall.value,
                                            editorCoverCornerDp = YoiyaRadius.CoverEditorFromList.value,
                                            listViewportTopInRoot = headerBottomInRoot
                                        )
                                    },
                                    onLongClick = {
                                        confirmingDelete = false
                                        menuTarget = item
                                    },
                                    onEdit = { onEditSong(item) },
                                    onToggleKind = { onToggleSongKind(item) },
                                    onRequestDelete = { desktopDeleteTarget = item }
                                )
                            }
                        }
                        DesktopVerticalScrollbar(paneListState)
                    }
                }
            }
            }
        }
    }
    }

    // Mobile long-press Song Action Sheet hosted in root in-window ExpressiveOverlayHost
    ExpressiveBottomSheetHost(
        target = if (isCompact) menuTarget else null,
        onDismissRequest = {
            confirmingDelete = false
            menuTarget = null
        }
    ) { target, requestDismiss ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier.size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CoverImage(
                            coverUrl = target.coverUrl,
                            title = target.title,
                            coversDir = store.repository.coversDir,
                            modifier = Modifier.size(44.dp),
                            cornerRadius = 12.dp,
                            placeholderFontSizeSp = 12
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = target.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = target.artist.ifBlank { if (target.kind == "reference") "参考库" else "翻译" },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                if (confirmingDelete) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "确定删除「${target.title}」吗？删除后无法恢复。",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ExpressiveOutlinedButton(
                                    text = "返回",
                                    onClick = { confirmingDelete = false }
                                )
                                Button(
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError
                                    ),
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 15.dp, vertical = 0.dp),
                                    modifier = Modifier.height(YoiyaControlSize.Pill),
                                    onClick = {
                                        val delItem = target
                                        requestDismiss()
                                        onDeleteSongConfirmed(delItem)
                                    }
                                ) {
                                    Icon(LucideIcons.Trash2, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "确认删除",
                                        style = LocalTextStyle.current.copy(
                                            fontSize = 12.5.sp,
                                            lineHeight = (12.5f * 1.2f).sp,
                                            fontWeight = FontWeight.SemiBold,
                                            platformStyle = platformNoFontPaddingStyle(),
                                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                                        ),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        ActionSheetRow(
                            icon = LucideIcons.Pencil,
                            title = "修改歌曲信息",
                            subtitle = "曲名、译名、作者、歌姬与封面",
                            tone = "primary",
                            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 6.dp, bottomEnd = 6.dp),
                            onClick = {
                                requestDismiss()
                                editTarget = target
                            }
                        )
                        ActionSheetRow(
                            icon = LucideIcons.ArrowLeftRight,
                            title = if (target.kind == "project") "移至参考库" else "移至翻译",
                            subtitle = if (target.kind == "project") "归档为参考翻译对照" else "移回当前翻译列表",
                            tone = "default",
                            shape = RoundedCornerShape(6.dp),
                            onClick = {
                                val moveItem = target
                                requestDismiss()
                                onToggleSongKind(moveItem)
                            }
                        )
                        ActionSheetRow(
                            icon = LucideIcons.Trash2,
                            title = "删除曲目",
                            subtitle = "永久删除此曲目与译文",
                            tone = "danger",
                            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 22.dp, bottomEnd = 22.dp),
                            onClick = { confirmingDelete = true }
                        )
                    }
                }
            }
    }

    // Desktop centered animated delete confirmation dialog
    ExpressiveAlertDialogHost(
        target = desktopDeleteTarget,
        onDismissRequest = { desktopDeleteTarget = null },
        title = { Text("删除曲目", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = { delTarget ->
            Text(
                "确定删除「${delTarget.title}」吗？删除后无法恢复。",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = { delTarget, requestDismiss ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveTextPillButton(
                    text = "取消",
                    onClick = requestDismiss
                )
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 15.dp, vertical = 0.dp),
                    modifier = Modifier.height(YoiyaControlSize.Pill),
                    onClick = {
                        requestDismiss()
                        onDeleteSongConfirmed(delTarget)
                    }
                ) {
                    Icon(LucideIcons.Trash2, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "确认删除",
                        style = LocalTextStyle.current.copy(
                            fontSize = 12.5.sp,
                            lineHeight = (12.5f * 1.2f).sp,
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    )

    EditSongInfoDialog(
        item = editTarget,
        repository = store.repository,
        onDismiss = { editTarget = null },
        onSaved = {
            editTarget?.id?.let { store.invalidateCachedProject(it) }
            store.refreshProjects(notifyBridge = true, bumpCoverRevision = true)
        },
        onNotify = { store.notify(it) }
    )

    ImportRefDialog(
        open = importOpen,
        initialDirHint = store.settings.referenceDirHint,
        repository = store.repository,
        initialTargetKind = store.projectsKind,
        onOpenProject = { id -> store.openEditorById(id) },
        onDismiss = { importOpen = false },
        onImported = { store.refreshProjects(notifyBridge = true) },
        onNotify = { store.notify(it) }
    )
}

private fun rectChangedSignificantly(prev: Rect?, next: Rect): Boolean {
    if (prev == null) return true
    return kotlin.math.abs(prev.left - next.left) > 0.5f ||
        kotlin.math.abs(prev.top - next.top) > 0.5f ||
        kotlin.math.abs(prev.right - next.right) > 0.5f ||
        kotlin.math.abs(prev.bottom - next.bottom) > 0.5f
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectGridCard(
    item: SongProjectSummary,
    coversDir: File,
    isCompact: Boolean,
    hideCover: Boolean = false,
    modifier: Modifier = Modifier,
    onRegisterBounds: ((id: String, cardRect: Rect, coverRect: Rect) -> Unit)? = null,
    onUnregisterBounds: ((id: String) -> Unit)? = null,
    onClick: (cardRect: Rect?, coverRect: Rect?) -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onToggleKind: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val cardRadius = YoiyaRadius.Card
    val innerPad = if (isCompact) 10.dp else 12.dp
    val density = LocalDensity.current
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var contextMenuOpen by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }

    val cardBorder = if (!isCompact && (hovered || contextMenuOpen)) {
        BorderStroke(YoiyaBorder.Width, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f))
    } else {
        YoiyaBorder.cardBorder(lightAlpha = YoiyaBorder.GalleryCardAlpha)
    }
    val cardElevation = if (isCompact) {
        YoiyaElevation.Card
    } else {
        animateDpAsState(
            targetValue = if (hovered || contextMenuOpen) YoiyaElevation.CardHover else YoiyaElevation.Card,
            animationSpec = tween(180),
            label = "gridCardElevation"
        ).value
    }
    val clickSource = remember { MutableInteractionSource() }
    val clickIndication = if (isCompact) LocalIndication.current else null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { boxSize = it }
            .then(
                if (!isCompact) {
                    Modifier
                        .hoverable(hoverSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .pointerInput(item.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                        val change = event.changes.firstOrNull()
                                        if (change != null) {
                                            change.consume()
                                            menuOffset = with(density) {
                                                DpOffset(change.position.x.toDp(), (change.position.y - boxSize.height).toDp())
                                            }
                                            contextMenuOpen = true
                                        }
                                    }
                                }
                            }
                        }
                } else Modifier
            )
    ) {
        val cardBoundsRef = remember { arrayOf<Rect?>(null) }
        val coverBoundsRef = remember { arrayOf<Rect?>(null) }
        DisposableEffect(item.id) {
            onDispose { onUnregisterBounds?.invoke(item.id) }
        }

        val gridCardShape = RoundedCornerShape(cardRadius)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .yoiyaCardShadow(gridCardShape, cardElevation)
                .onGloballyPositioned { coords ->
                    val rect = coords.boundsInRoot()
                    if (rectChangedSignificantly(cardBoundsRef[0], rect)) {
                        cardBoundsRef[0] = rect
                        val cov = coverBoundsRef[0]
                        if (cov != null) onRegisterBounds?.invoke(item.id, rect, cov)
                    }
                },
            shape = gridCardShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shadowElevation = 0.dp,
            border = cardBorder
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        interactionSource = clickSource,
                        indication = clickIndication,
                        onClick = { onClick(cardBoundsRef[0], coverBoundsRef[0]) },
                        onLongClick = {
                            if (isCompact) {
                                onLongClick()
                            } else {
                                menuOffset = with(density) {
                                    DpOffset(20.dp, (-boxSize.height + 40).toDp())
                                }
                                contextMenuOpen = true
                            }
                        }
                    )
            ) {
                val showProgressBar = item.kind != "reference"
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = innerPad,
                            end = innerPad,
                            top = innerPad,
                            bottom = if (showProgressBar) (innerPad - 3.dp).coerceAtLeast(6.dp) else innerPad
                        )
                ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInRoot()
                            val cov = Rect(
                                left = pos.x,
                                top = pos.y,
                                right = pos.x + coords.size.width.toFloat(),
                                bottom = pos.y + coords.size.height.toFloat()
                            )
                            if (rectChangedSignificantly(coverBoundsRef[0], cov)) {
                                coverBoundsRef[0] = cov
                                val card = cardBoundsRef[0]
                                if (card != null) onRegisterBounds?.invoke(item.id, card, cov)
                            }
                        }
                        .then(if (hideCover) Modifier.alpha(0f) else Modifier)
                ) {
                    CoverImage(
                        coverUrl = item.coverUrl,
                        title = item.title,
                        coversDir = coversDir,
                        modifier = Modifier.fillMaxSize(),
                        cornerRadius = 14.dp,
                        placeholderFontSizeSp = if (isCompact) 24 else 32
                    )

                    if (!isCompact) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = hovered || contextMenuOpen,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.TopEnd)
                        ) {
                            Box(
                                modifier = Modifier.padding(
                                    top = 8.dp,
                                    end = 8.dp,
                                    start = 8.dp,
                                    bottom = 10.dp
                                )
                            ) {
                                Surface(
                                    onClick = {
                                        menuOffset = with(density) {
                                            val x = (boxSize.width.toDp() - 220.dp).coerceAtLeast(8.dp)
                                            val y = 48.dp - boxSize.height.toDp()
                                            DpOffset(x, y)
                                        }
                                        contextMenuOpen = true
                                    },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    shadowElevation = 3.dp,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = LucideIcons.MoreVertical,
                                            contentDescription = "更多操作",
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        style = LocalTextStyle.current.copy(
                            fontWeight = if (PlatformInfo.isDesktop) FontWeight.SemiBold else FontWeight.Bold,
                            fontSize = if (isCompact) 14.5.sp else 15.5.sp,
                            lineHeight = if (isCompact) 20.sp else 21.sp,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.translatedTitle.ifBlank {
                            item.artist.ifBlank { "${item.stanzaCount} 段 · ${item.lineCount} 行" }
                        },
                        style = LocalTextStyle.current.copy(
                            fontSize = if (isCompact) 12.sp else 12.5.sp,
                            lineHeight = if (isCompact) 17.sp else 17.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (item.artist.isNotBlank()) {
                            if (item.vocalist.isNotBlank()) "${item.artist} · ${item.vocalist}" else item.artist
                        } else {
                            "${item.translatedCount}/${item.lineCount} 行已译"
                        },
                        style = LocalTextStyle.current.copy(
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                }
                if (showProgressBar) {
                    CardBottomProgressBar(
                        progress = if (item.lineCount > 0) item.progressPct / 100f else 0f
                    )
                }
            }
        }

        if (!isCompact) {
            DesktopSongContextMenu(
                expanded = contextMenuOpen,
                offset = menuOffset,
                item = item,
                coversDir = coversDir,
                onDismiss = { contextMenuOpen = false },
                onEdit = {
                    contextMenuOpen = false
                    onEdit()
                },
                onToggleKind = {
                    contextMenuOpen = false
                    onToggleKind()
                },
                onRequestDelete = {
                    contextMenuOpen = false
                    onRequestDelete()
                }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectListRow(
    item: SongProjectSummary,
    coversDir: File,
    isCompact: Boolean,
    hideCover: Boolean = false,
    modifier: Modifier = Modifier,
    onRegisterBounds: ((id: String, cardRect: Rect, coverRect: Rect) -> Unit)? = null,
    onUnregisterBounds: ((id: String) -> Unit)? = null,
    onClick: (cardRect: Rect?, coverRect: Rect?) -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onToggleKind: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val density = LocalDensity.current
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var contextMenuOpen by remember { mutableStateOf(false) }
    var menuOffset by remember { mutableStateOf(DpOffset.Zero) }

    val cardBorder = if (!isCompact && (hovered || contextMenuOpen)) {
        BorderStroke(YoiyaBorder.Width, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f))
    } else {
        YoiyaBorder.cardBorder(lightAlpha = YoiyaBorder.GalleryCardAlpha)
    }
    val cardElevation = if (isCompact) {
        YoiyaElevation.Card
    } else {
        animateDpAsState(
            targetValue = if (hovered || contextMenuOpen) YoiyaElevation.CardHover else YoiyaElevation.Card,
            animationSpec = tween(180),
            label = "listRowElevation"
        ).value
    }
    val clickSource = remember { MutableInteractionSource() }
    val clickIndication = if (isCompact) LocalIndication.current else null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { boxSize = it }
            .then(
                if (!isCompact) {
                    Modifier
                        .hoverable(hoverSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .pointerInput(item.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                                        val change = event.changes.firstOrNull()
                                        if (change != null) {
                                            change.consume()
                                            menuOffset = with(density) {
                                                DpOffset(change.position.x.toDp(), (change.position.y - boxSize.height).toDp())
                                            }
                                            contextMenuOpen = true
                                        }
                                    }
                                }
                            }
                        }
                } else Modifier
            )
    ) {
        val cardBoundsRef = remember { arrayOf<Rect?>(null) }
        val coverBoundsRef = remember { arrayOf<Rect?>(null) }
        DisposableEffect(item.id) {
            onDispose { onUnregisterBounds?.invoke(item.id) }
        }

        val listRowShape = RoundedCornerShape(YoiyaRadius.Card)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .yoiyaCardShadow(listRowShape, cardElevation)
                .onGloballyPositioned { coords ->
                    val rect = coords.boundsInRoot()
                    if (rectChangedSignificantly(cardBoundsRef[0], rect)) {
                        cardBoundsRef[0] = rect
                        val cov = coverBoundsRef[0]
                        if (cov != null) onRegisterBounds?.invoke(item.id, rect, cov)
                    }
                },
            shape = listRowShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shadowElevation = 0.dp,
            border = cardBorder
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        interactionSource = clickSource,
                        indication = clickIndication,
                        onClick = { onClick(cardBoundsRef[0], coverBoundsRef[0]) },
                        onLongClick = {
                            if (isCompact) {
                                onLongClick()
                            } else {
                                menuOffset = with(density) {
                                    DpOffset(20.dp, (-boxSize.height + 24).toDp())
                                }
                                contextMenuOpen = true
                            }
                        }
                    )
            ) {
                val showProgressBar = item.kind != "reference"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 14.dp,
                            end = 14.dp,
                            top = 14.dp,
                            bottom = if (showProgressBar) 11.dp else 14.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                CoverImage(
                    coverUrl = item.coverUrl,
                    title = item.title,
                    coversDir = coversDir,
                    modifier = Modifier
                        .size(60.dp)
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInRoot()
                            val cov = Rect(
                                left = pos.x,
                                top = pos.y,
                                right = pos.x + coords.size.width.toFloat(),
                                bottom = pos.y + coords.size.height.toFloat()
                            )
                            if (rectChangedSignificantly(coverBoundsRef[0], cov)) {
                                coverBoundsRef[0] = cov
                                val card = cardBoundsRef[0]
                                if (card != null) onRegisterBounds?.invoke(item.id, card, cov)
                            }
                        }
                        .then(if (hideCover) Modifier.alpha(0f) else Modifier),
                    cornerRadius = 10.dp,
                    placeholderFontSizeSp = 18
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = item.title,
                        style = LocalTextStyle.current.copy(
                            fontWeight = if (PlatformInfo.isDesktop) FontWeight.SemiBold else FontWeight.Bold,
                            fontSize = 15.sp,
                            lineHeight = 18.5.sp,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = item.translatedTitle.ifBlank {
                            item.artist.ifBlank { "${item.stanzaCount} 段 · ${item.lineCount} 行" }
                        },
                        style = LocalTextStyle.current.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 15.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = if (item.artist.isNotBlank()) {
                            if (item.vocalist.isNotBlank()) "${item.artist} · ${item.vocalist}" else item.artist
                        } else {
                            "${item.translatedCount}/${item.lineCount} 行已译"
                        },
                        style = LocalTextStyle.current.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (!isCompact) {
                    AnimatedVisibility(
                        visible = hovered || contextMenuOpen,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            onClick = {
                                menuOffset = with(density) {
                                    val x = (boxSize.width.toDp() - 224.dp).coerceAtLeast(8.dp)
                                    val y = -4.dp
                                    DpOffset(x, y)
                                }
                                contextMenuOpen = true
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = LucideIcons.MoreVertical,
                                    contentDescription = "更多操作",
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
                }
                if (showProgressBar) {
                    CardBottomProgressBar(
                        progress = if (item.lineCount > 0) item.progressPct / 100f else 0f
                    )
                }
            }
        }

        if (!isCompact) {
            DesktopSongContextMenu(
                expanded = contextMenuOpen,
                offset = menuOffset,
                item = item,
                coversDir = coversDir,
                onDismiss = { contextMenuOpen = false },
                onEdit = {
                    contextMenuOpen = false
                    onEdit()
                },
                onToggleKind = {
                    contextMenuOpen = false
                    onToggleKind()
                },
                onRequestDelete = {
                    contextMenuOpen = false
                    onRequestDelete()
                }
            )
        }
    }
}

@Composable
private fun CardBottomProgressBar(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun DesktopSongContextMenu(
    expanded: Boolean,
    offset: DpOffset,
    item: SongProjectSummary,
    coversDir: File,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onToggleKind: () -> Unit,
    onRequestDelete: () -> Unit
) {
    ExpressiveDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = offset,
        minWidth = 216.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CoverImage(
                coverUrl = item.coverUrl,
                title = item.title,
                coversDir = coversDir,
                modifier = Modifier.size(28.dp),
                cornerRadius = 7.dp,
                placeholderFontSizeSp = 10
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    fontSize = 13.sp,
                    fontWeight = if (PlatformInfo.isDesktop) FontWeight.SemiBold else FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.artist.isNotBlank()) {
                    Text(
                        text = item.artist,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            modifier = Modifier.padding(vertical = 4.dp)
        )
        ExpressiveMenuRow(
            icon = LucideIcons.Pencil,
            label = "修改歌曲信息",
            onClick = onEdit
        )
        ExpressiveMenuRow(
            icon = LucideIcons.ArrowLeftRight,
            label = if (item.kind == "project") "移至参考库" else "移至翻译",
            onClick = onToggleKind
        )
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            modifier = Modifier.padding(vertical = 4.dp)
        )
        ExpressiveMenuRow(
            icon = LucideIcons.Trash2,
            label = "删除曲目",
            tint = MaterialTheme.colorScheme.error,
            onClick = onRequestDelete
        )
    }
}

@Composable
private fun ActionSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tone: String,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val (iconBg, iconTint, titleColor) = when (tone) {
        "primary" -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            MaterialTheme.colorScheme.onSurface
        )
        "danger" -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            MaterialTheme.colorScheme.error
        )
        else -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHighest,
            MaterialTheme.colorScheme.onSurfaceVariant,
            MaterialTheme.colorScheme.onSurface
        )
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(iconBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(19.dp))
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = titleColor)
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
