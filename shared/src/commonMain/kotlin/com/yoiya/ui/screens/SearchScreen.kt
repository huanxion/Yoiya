package com.yoiya.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressivePageTitle
import com.yoiya.ui.components.ExpressiveSegmentedControl
import com.yoiya.ui.components.ExpressiveStickyHeader
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.components.dict.DictionaryPopupOverlay
import com.yoiya.ui.components.editor.DeepLDialog
import com.yoiya.ui.components.search.AdvancedSearchHelpDialog
import com.yoiya.ui.components.search.AiChatWorkspace
import com.yoiya.ui.components.search.DesktopToolTab
import com.yoiya.ui.components.search.MobileSearchTab
import com.yoiya.ui.components.search.QuickDeepLPane
import com.yoiya.ui.components.search.RenameAiSessionDialog
import com.yoiya.ui.components.search.SearchCorpusPane
import com.yoiya.ui.components.search.SearchScreenState
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.navigation.KeepAliveSlideHost
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.desktopHorizontalResizeCursor
import com.yoiya.ui.platform.rememberLxgwFontFamily
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.NavTab
import com.yoiya.ui.theme.LocalMobileDockMetrics
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.theme.YoiyaSpacing

@Composable
fun SearchScreen(
    store: AppStore,
    isCompact: Boolean
) {
    val scope = rememberCoroutineScope()
    val state = remember(store) { SearchScreenState(store, scope) }
    val hitListState = rememberLazyListState()
    val lyricFont = if (store.settings.useLxgwLyricFont) rememberLxgwFontFamily() else null
    val density = LocalDensity.current
    val isMobileImeVisible = !PlatformInfo.isDesktop && WindowInsets.ime.getBottom(density) > 0

    LaunchedEffect(store.settings.aiProvider) {
        state.syncProviderFromSettings()
    }

    // Refresh AI history when returning to Search or when the editor is not covering Search
    LaunchedEffect(store.tab, !store.isEditorVisible) {
        if (store.tab == NavTab.Search && !store.isEditorVisible) {
            store.refreshAiHistory()
        }
    }

    LaunchedEffect(store.aiHistoryVersion) {
        state.syncActiveSessionWithStore()
    }

    LaunchedEffect(store.focusSearchTick) {
        if (store.focusSearchTick > 0 && store.tab == NavTab.Search && !store.isEditorVisible && !store.newSongOpen) {
            state.desktopToolPaneOpen = true
            state.desktopToolTab = DesktopToolTab.Search
            state.mobileTab = MobileSearchTab.Search
            state.requestSearchFocusDelayed()
        }
    }

    LaunchedEffect(store.searchPrefillTick) {
        if (store.searchPrefillTick > 0) {
            val prefill = store.pendingSearchPrefill
            if (!prefill.isNullOrBlank()) {
                state.query = prefill
                store.pendingSearchPrefill = null
                state.desktopToolPaneOpen = true
                state.desktopToolTab = DesktopToolTab.Search
                state.mobileTab = MobileSearchTab.Search
                state.runSearch()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { state.dispose() }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val totalWidth = maxWidth
        var useTwoPane by remember { mutableStateOf(!isCompact && totalWidth >= 840.dp) }
        LaunchedEffect(isCompact, totalWidth) {
            if (isCompact) {
                useTwoPane = false
            } else if (!useTwoPane && totalWidth >= 840.dp) {
                useTwoPane = true
            } else if (useTwoPane && totalWidth < 780.dp) {
                useTwoPane = false
            }
        }

        Column(modifier = Modifier.fillMaxSize()) {
            if (!useTwoPane) {
                ExpressiveStickyHeader(
                    title = "检译",
                    isCompact = isCompact,
                    trailing = {
                        ExpressiveSegmentedControl(
                            options = listOf(
                                MobileSearchTab.Search to "检索",
                                MobileSearchTab.DeepL to "机翻",
                                MobileSearchTab.Ai to "AI"
                            ),
                            selected = state.mobileTab,
                            onSelect = { state.mobileTab = it },
                            height = YoiyaControlSize.Pill,
                            horizontalPadding = if (isCompact) 12.dp else 14.dp
                        )
                    }
                )
            }

            if (useTwoPane) {
                val splitterWidth = 20.dp
                val availableWidth = (totalWidth - 48.dp).coerceAtLeast(600.dp)
                val maxToolWidth = (availableWidth - splitterWidth - 420.dp).coerceAtLeast(280.dp)
                val toolPaneWidth = state.resolvedDesktopToolWidth(totalWidth, availableWidth - splitterWidth)
                val aiPaneWidth = if (state.desktopToolPaneOpen) {
                    (availableWidth - toolPaneWidth - splitterWidth).coerceAtLeast(360.dp)
                } else {
                    availableWidth
                }
                val desktopHistoryExpanded = state.isDesktopHistoryExpanded(aiPaneWidth)
                val desktopHistoryAsOverlay = aiPaneWidth < 680.dp
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(
                            horizontal = YoiyaSpacing.PageHorizontalDesktop,
                            vertical = YoiyaSpacing.PageTopDesktop
                        )
                ) {
                    AnimatedVisibility(
                        visible = state.desktopToolPaneOpen,
                        enter = YoiyaMotion.sidebarEnter(Alignment.Start),
                        exit = YoiyaMotion.sidebarExit(Alignment.Start)
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            // Frameless Fushi-style left sidebar aligned with DictionaryScreen
                            Column(
                                modifier = Modifier
                                    .width(toolPaneWidth)
                                    .fillMaxHeight()
                            ) {
                                ExpressivePageTitle(text = "检译")
                                Spacer(Modifier.height(YoiyaSpacing.HeaderBottomDesktop))
                                ExpressiveSegmentedControl(
                                    options = listOf(
                                        DesktopToolTab.Search to "语料检索",
                                        DesktopToolTab.DeepL to "快捷翻译"
                                    ),
                                    selected = state.desktopToolTab,
                                    onSelect = { state.desktopToolTab = it },
                                    fullWidth = true,
                                    height = YoiyaControlSize.Pill,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(YoiyaSpacing.Md))
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    AnimatedContent(
                                        targetState = state.desktopToolTab,
                                        transitionSpec = {
                                            val forward = targetState.ordinal >= initialState.ordinal
                                            val enterSlide = slideInHorizontally(
                                                animationSpec = tween(YoiyaMotion.DurationDefaultMs, easing = YoiyaMotion.StandardEasing)
                                            ) { w -> if (forward) w / 4 else -w / 4 } + fadeIn(
                                                tween(160, easing = YoiyaMotion.EmphasizedDecelerate)
                                            )
                                            val exitSlide = slideOutHorizontally(
                                                animationSpec = tween(160, easing = YoiyaMotion.StandardEasing)
                                            ) { w -> if (forward) -w / 5 else w / 5 } + fadeOut(
                                                tween(120, easing = YoiyaMotion.PopupExitEasing)
                                            )
                                            enterSlide togetherWith exitSlide
                                        },
                                        label = "desktopToolTabTransition"
                                    ) { toolTab ->
                                        when (toolTab) {
                                            DesktopToolTab.Search -> SearchCorpusPane(
                                                state = state,
                                                isCompact = false,
                                                isSinglePane = false,
                                                hitListState = hitListState,
                                                lyricFont = lyricFont,
                                                bottomContentPadding = 12.dp
                                            )
                                            DesktopToolTab.DeepL -> QuickDeepLPane(
                                                state = state,
                                                isSinglePane = false,
                                                bottomContentPadding = 0.dp
                                            )
                                        }
                                    }
                                }
                            }
                            DesktopPaneDragHandle(
                                width = splitterWidth,
                                currentLeftWidth = toolPaneWidth,
                                minLeftWidth = 280.dp,
                                maxLeftWidth = maxToolWidth,
                                onResize = { nextDp -> state.desktopToolWidthOverrideDp = nextDp },
                                onReset = { state.desktopToolWidthOverrideDp = null }
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.HeaderBottomDesktop)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(YoiyaControlSize.HeaderRow),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!state.desktopToolPaneOpen) {
                                ExpressivePageTitle(text = "检译")
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                            if (state.desktopToolPaneOpen) {
                                ExpressiveOutlinedButton(
                                    text = "收起工具栏",
                                    icon = LucideIcons.SlidersHorizontal,
                                    height = YoiyaControlSize.Pill,
                                    onClick = { state.desktopToolPaneOpen = false }
                                )
                            } else {
                                ExpressiveTonalButton(
                                    text = "展开工具栏",
                                    icon = LucideIcons.SlidersHorizontal,
                                    height = YoiyaControlSize.Pill,
                                    onClick = { state.desktopToolPaneOpen = true }
                                )
                            }
                        }

                        AiChatWorkspace(
                            state = state,
                            isCompact = false,
                            isSinglePane = false,
                            desktopHistoryExpanded = desktopHistoryExpanded,
                            desktopHistoryAsOverlay = desktopHistoryAsOverlay,
                            onToggleDesktopHistory = { state.toggleDesktopHistory(desktopHistoryExpanded) },
                            isMobileImeVisible = false,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            } else {
                val mobileDockClearance = if (!PlatformInfo.isDesktop && !isMobileImeVisible) {
                    LocalMobileDockMetrics.current.searchTabDockClearance
                } else 16.dp
                KeepAliveSlideHost(
                    currentKey = state.mobileTab,
                    keyOrder = { it.ordinal },
                    horizontal = true,
                    enterDurationMs = YoiyaMotion.DurationSlideMs,
                    exitDurationMs = YoiyaMotion.DurationSlideMs,
                    enterEasing = YoiyaMotion.StandardEasing,
                    exitEasing = YoiyaMotion.StandardEasing,
                    enterOffsetPx = { it },
                    exitOffsetPx = { it },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { activeTab ->
                    when (activeTab) {
                        MobileSearchTab.Search -> SearchCorpusPane(
                            state = state,
                            isCompact = isCompact,
                            isSinglePane = true,
                            hitListState = hitListState,
                            lyricFont = lyricFont,
                            bottomContentPadding = mobileDockClearance,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop,
                                    end = if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop,
                                    top = YoiyaSpacing.Xs,
                                    bottom = 0.dp
                                )
                        )
                        MobileSearchTab.Ai -> AiChatWorkspace(
                            state = state,
                            isCompact = isCompact,
                            isSinglePane = true,
                            desktopHistoryExpanded = false,
                            onToggleDesktopHistory = {},
                            isMobileImeVisible = isMobileImeVisible,
                            modifier = Modifier.fillMaxSize()
                        )
                        MobileSearchTab.DeepL -> QuickDeepLPane(
                            state = state,
                            isSinglePane = true,
                            bottomContentPadding = mobileDockClearance,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop,
                                    end = if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop,
                                    top = YoiyaSpacing.Xs,
                                    bottom = 0.dp
                                )
                        )
                    }
                }
            }
        }

        SearchOverlaysHost(state = state, isCompact = isCompact, isSinglePane = !useTwoPane)
    }
}

@Composable
private fun DesktopPaneDragHandle(
    width: Dp,
    currentLeftWidth: Dp,
    minLeftWidth: Dp,
    maxLeftWidth: Dp,
    onResize: (Float) -> Unit,
    onReset: () -> Unit
) {
    val density = LocalDensity.current
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    val latestWidth by rememberUpdatedState(currentLeftWidth)
    val latestMax by rememberUpdatedState(maxLeftWidth)
    val latestMin by rememberUpdatedState(minLeftWidth)
    val latestOnResize by rememberUpdatedState(onResize)
    val latestOnReset by rememberUpdatedState(onReset)

    DesktopTooltip("拖动调节宽度 · 双击还原默认") {
        Box(
            modifier = Modifier
                .width(width)
                .fillMaxHeight()
                .hoverable(hoverSource)
                .desktopHorizontalResizeCursor()
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { latestOnReset() })
                }
                .pointerInput(density) {
                    var dragStartWidthDp = 0f
                    var totalDragPx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = {
                            dragging = true
                            dragStartWidthDp = latestWidth.value
                            totalDragPx = 0f
                        },
                        onDragEnd = { dragging = false },
                        onDragCancel = { dragging = false },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            totalDragPx += dragAmount
                            val deltaDp = with(density) { totalDragPx.toDp().value }
                            val next = (dragStartWidthDp + deltaDp)
                                .coerceIn(latestMin.value, latestMax.value)
                            latestOnResize(next)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(if (hovered || dragging) 56.dp else 36.dp)
                    .clip(CircleShape)
                    .background(
                        if (hovered || dragging) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        }
                    )
            )
        }
    }
}

@Composable
private fun SearchOverlaysHost(
    state: SearchScreenState,
    isCompact: Boolean,
    isSinglePane: Boolean
) {
    DictionaryPopupOverlay(
        open = state.dictOpen,
        store = state.store,
        isCompact = isCompact,
        anchorRectInRoot = state.dictAnchorRect,
        loading = state.dictLoading,
        payload = state.dictPayload,
        canNavigateBack = state.dictHistoryStack.isNotEmpty(),
        onNavigateBack = {
            if (state.dictHistoryStack.isNotEmpty()) {
                state.dictPayload = state.dictHistoryStack.last()
                state.dictHistoryStack = state.dictHistoryStack.dropLast(1)
            }
        },
        onClose = {
            state.dictOpen = false
            state.activeLookup = null
            state.dictHistoryStack = emptyList()
            state.dictLookupProjectId = ""
            state.dictLookupProjectTitle = ""
        },
        onLookupTerm = { term ->
            state.handleLookup(null, term, 0, state.dictAnchorRect, pushToHistory = true)
        },
        onDeepL = { word ->
            state.deepLDialogTarget = com.yoiya.ui.components.editor.DeepLTargetData(text = word, label = "词汇")
        },
        onAskAi = { word ->
            state.handoffWordToAi(word, isSinglePane = isSinglePane)
        }
    )

    state.deepLDialogTarget?.let { dt ->
        DeepLDialog(
            target = dt,
            translateFn = { text, targetLang, sourceLang ->
                state.store.repository.translateWithDeepL(text, targetLang, sourceLang, state.store.settings)
            },
            onNotify = { state.store.notify(it) },
            onDismiss = { state.deepLDialogTarget = null }
        )
    }

    if (state.syntaxHelpOpen) {
        AdvancedSearchHelpDialog(
            onPickExample = { ex ->
                state.query = ex
                state.advancedSyntax = true
                state.syntaxHelpOpen = false
                state.runSearch(advanced = true)
            },
            onDismiss = { state.syntaxHelpOpen = false }
        )
    }

    state.renamingSession?.let { target ->
        RenameAiSessionDialog(
            initialTitle = target.title,
            onConfirm = { newTitle ->
                state.renamingSession = null
                state.renameSession(target, newTitle)
            },
            onDismiss = { state.renamingSession = null }
        )
    }
}
