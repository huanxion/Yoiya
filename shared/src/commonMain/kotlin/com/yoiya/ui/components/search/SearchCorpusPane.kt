package com.yoiya.ui.components.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.app.model.LyricSearchHit
import com.yoiya.ui.components.ExpressiveChip
import com.yoiya.ui.components.ExpressiveDropdownMenu
import com.yoiya.ui.components.ExpressiveEmptyState
import com.yoiya.ui.components.ExpressiveMenuRow
import com.yoiya.ui.components.ExpressiveSearchBar
import com.yoiya.ui.components.ExpressiveTogglePill
import com.yoiya.ui.components.RubyText
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.theme.LocalMobileDockMetrics
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaElevation.yoiyaCardShadow
import com.yoiya.ui.theme.YoiyaLineStyles
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchCorpusPane(
    state: SearchScreenState,
    isCompact: Boolean,
    isSinglePane: Boolean,
    hitListState: LazyListState,
    lyricFont: FontFamily?,
    bottomContentPadding: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    val pillBorder = if (state.searchFocused) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0f)
    }
    val pillBg = if (state.searchFocused) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    var filtersVisible by remember { mutableStateOf(true) }
    var scopeMenuOpen by remember { mutableStateOf(false) }

    val latestHasHits by rememberUpdatedState(state.hits.isNotEmpty())
    val latestFiltersVisible by rememberUpdatedState(filtersVisible)
    val latestScopeMenuOpen by rememberUpdatedState(scopeMenuOpen)

    LaunchedEffect(state.searched, state.hits.size) {
        if (!state.searched || state.hits.isEmpty()) {
            filtersVisible = true
        }
    }
    LaunchedEffect(hitListState) {
        snapshotFlow {
            hitListState.firstVisibleItemIndex == 0 && hitListState.firstVisibleItemScrollOffset < 8
        }.collect { atTop ->
            if (atTop) filtersVisible = true
        }
    }

    val collapseThresholdPx = with(LocalDensity.current) { 18.dp.toPx() }
    val filterCollapseConnection = remember(hitListState, collapseThresholdPx) {
        var accumDy = 0f
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy == 0f) return Offset.Zero
                if ((dy < 0f && accumDy > 0f) || (dy > 0f && accumDy < 0f)) {
                    accumDy = 0f
                }
                accumDy += dy
                if (accumDy <= -collapseThresholdPx &&
                    latestHasHits &&
                    (hitListState.canScrollForward || hitListState.firstVisibleItemIndex > 0)
                ) {
                    if (latestFiltersVisible && !latestScopeMenuOpen) {
                        filtersVisible = false
                    }
                    accumDy = 0f
                } else if (accumDy >= collapseThresholdPx) {
                    if (!latestFiltersVisible) {
                        filtersVisible = true
                    }
                    accumDy = 0f
                }
                return Offset.Zero
            }
        }
    }

    val scopeOptions = remember {
        listOf(
            "all" to "全部",
            "project" to "我的项目",
            "reference" to "参考库"
        )
    }
    val currentScopeLabel = scopeOptions.firstOrNull { it.first == state.searchScope }?.second ?: "全部"
    val scopeActive = state.searchScope != "all"

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: Shared 48dp ExpressiveSearchBar (matches DictionaryScreen pixel-for-pixel)
        ExpressiveSearchBar(
            query = state.query,
            onQueryChange = { state.query = it },
            placeholder = if (isSinglePane) "检索日文原句、假名读音或中文译法…" else "检索原句、假名或译文…",
            focusRequester = state.searchFocus,
            onFocusChanged = { state.searchFocused = it },
            loading = state.searching,
            onClear = { state.clearSearch() },
            onSubmit = { state.runSearch() }
        )

        // Row 2: Compact collapsible single-row filter strip (auto-hides on scroll down)
        AnimatedVisibility(
            visible = filtersVisible,
            enter = YoiyaMotion.collapseEnter(),
            exit = YoiyaMotion.collapseExit()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(if (!isSinglePane) 6.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Scope dropdown pill
                Box {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Surface(
                            onClick = { scopeMenuOpen = true },
                            shape = CircleShape,
                            color = if (scopeActive) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (scopeActive) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (scopeActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)
                            ),
                            modifier = Modifier.height(36.dp).desktopHandCursor()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(start = 13.dp, end = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = currentScopeLabel,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Icon(
                                    imageVector = LucideIcons.ChevronDown,
                                    contentDescription = "选择检索范围",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    ExpressiveDropdownMenu(
                        expanded = scopeMenuOpen,
                        onDismissRequest = { scopeMenuOpen = false },
                        minWidth = 156.dp
                    ) {
                        scopeOptions.forEach { (key, label) ->
                            val selected = state.searchScope == key
                            ExpressiveMenuRow(
                                icon = if (selected) LucideIcons.Check else LucideIcons.Layers,
                                label = label,
                                tint = if (selected) MaterialTheme.colorScheme.primary else null,
                                onClick = {
                                    scopeMenuOpen = false
                                    state.searchScope = key
                                    if (state.query.isNotBlank() && state.searched) {
                                        state.runSearch(targetScope = key)
                                    }
                                }
                            )
                        }
                    }
                }

                ExpressiveTogglePill(
                    text = "词形匹配",
                    selected = state.morphologicalMatch,
                    height = 36.dp,
                    onClick = {
                        val next = !state.morphologicalMatch
                        state.morphologicalMatch = next
                        if (state.query.isNotBlank() && state.searched) state.runSearch(morph = next)
                    }
                )
                ExpressiveTogglePill(
                    text = "高级语法",
                    selected = state.advancedSyntax,
                    height = 36.dp,
                    onClick = {
                        val next = !state.advancedSyntax
                        state.advancedSyntax = next
                        if (state.query.isNotBlank() && state.searched) state.runSearch(advanced = next)
                    }
                )
                DesktopTooltip("查看高级检索语法与示例") {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                        Surface(
                            onClick = { state.syntaxHelpOpen = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)),
                            modifier = Modifier.size(36.dp).desktopHandCursor()
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(LucideIcons.HelpCircle, contentDescription = "语法说明", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Full-height results area (desktop flushes to outer 2-pane bottom edge; mobile clears dock & IME)
        val emptyCardShape = RoundedCornerShape(YoiyaRadius.Card)
        val isMobileSinglePane = isSinglePane && !PlatformInfo.isDesktop
        val density = LocalDensity.current
        val navBarBottomPx = if (isMobileSinglePane) WindowInsets.navigationBars.getBottom(density) else 0
        val imeBottomPx = if (isMobileSinglePane) WindowInsets.ime.getBottom(density) else 0
        val emptyCardBottomDp = LocalMobileDockMetrics.current.emptyCardBottomClearance
        val mobileEmptyBottomDp = if (isMobileSinglePane) {
            with(density) {
                maxOf(navBarBottomPx + emptyCardBottomDp.toPx(), imeBottomPx + 12.dp.toPx()).toDp()
            }
        } else 0.dp
        val desktopSinglePaneBottomDp = if (isSinglePane && PlatformInfo.isDesktop) {
            if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop
        } else 0.dp
        val emptyBottomPad = if (isMobileSinglePane) mobileEmptyBottomDp else desktopSinglePaneBottomDp
        val emptyAlign = BiasAlignment(0f, if (imeBottomPx > 0) 0f else -0.06f)
        val emptySurfaceMod = Modifier
            .fillMaxSize()
            .then(if (emptyBottomPad > 0.dp) Modifier.padding(bottom = emptyBottomPad) else Modifier)
            .yoiyaCardShadow(emptyCardShape)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .nestedScroll(filterCollapseConnection)
        ) {
            when {
                !state.searched -> Surface(
                    modifier = emptySurfaceMod,
                    shape = emptyCardShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = YoiyaBorder.cardBorder()
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        if (maxHeight < 180.dp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                ExpressiveEmptyState(
                                    icon = LucideIcons.Search,
                                    title = "输入关键词检索全库歌词",
                                    subtitle = if (state.store.settings.searchTapLookup) {
                                        "点击命中句可查词、跳转编辑，或一键发给 AI 解析"
                                    } else {
                                        "点击命中句可直达编辑，或一键发给 AI 解析"
                                    }
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = emptyAlign
                            ) {
                                ExpressiveEmptyState(
                                    icon = LucideIcons.Search,
                                    title = "输入关键词检索全库歌词",
                                    subtitle = if (state.store.settings.searchTapLookup) {
                                        "点击命中句可查词、跳转编辑，或一键发给 AI 解析"
                                    } else {
                                        "点击命中句可直达编辑，或一键发给 AI 解析"
                                    }
                                )
                            }
                        }
                    }
                }

                state.hits.isEmpty() -> Surface(
                    modifier = emptySurfaceMod,
                    shape = emptyCardShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = YoiyaBorder.cardBorder()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = emptyAlign
                    ) {
                        Text(
                            text = if (state.searching) "正在检索…" else "未找到匹配歌词",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> {
                    val listBottomPad = if (isMobileSinglePane) {
                        maxOf(bottomContentPadding, with(density) { (imeBottomPx + 12.dp.toPx()).toDp() })
                    } else {
                        bottomContentPadding
                    }
                    LazyColumn(
                        state = hitListState,
                        contentPadding = PaddingValues(
                            top = 4.dp,
                            bottom = listBottomPad,
                            end = if (PlatformInfo.isDesktop) YoiyaSpacing.DesktopScrollbarGutter else 0.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.SubCardGap),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(key = "hit_count") {
                            Text(
                                text = "找到 ${state.hits.size} 条匹配歌词",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
                            )
                        }
                        items(state.hits, key = { "${it.projectId}:${it.lineId}" }) { hit ->
                            SearchHitCard(
                                hit = hit,
                                state = state,
                                isCompact = isCompact,
                                isSinglePane = isSinglePane,
                                lyricFont = lyricFont
                            )
                        }
                    }
                    DesktopVerticalScrollbar(hitListState)
                }
            }
        }
    }
}

@Composable
private fun SearchHitCard(
    hit: LyricSearchHit,
    state: SearchScreenState,
    isCompact: Boolean,
    isSinglePane: Boolean,
    lyricFont: FontFamily?
) {
    val clipboard = LocalClipboardManager.current
    var menuOpen by remember { mutableStateOf(false) }
    val primaryHl = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    val lookupSpan = state.activeLookup?.takeIf { it.first == hit.lineId }?.second
    val jpHighlight = lookupSpan ?: hit.matchedJpSpan
    val zhAnnotated = remember(hit.translation, hit.matchedZhSpan, primaryHl) {
        val sp = hit.matchedZhSpan
        if (sp == null || sp.start < 0 || sp.end <= sp.start || sp.start >= hit.translation.length) {
            AnnotatedString(hit.translation)
        } else {
            buildAnnotatedString {
                append(hit.translation)
                addStyle(
                    SpanStyle(background = primaryHl),
                    start = sp.start.coerceIn(0, hit.translation.length),
                    end = sp.end.coerceIn(sp.start, hit.translation.length)
                )
            }
        }
    }

    val hitShape = RoundedCornerShape(YoiyaRadius.SubCard)
    Surface(
        onClick = { state.store.openEditorById(hit.projectId, hit.lineId) },
        shape = hitShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = YoiyaBorder.cardBorder(),
        modifier = Modifier.fillMaxWidth().yoiyaCardShadow(hitShape, 3.dp).desktopHandCursor()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExpressiveChip(
                        text = if (hit.kind == "reference") "参考库" else "项目",
                        tone = if (hit.kind == "reference") "tertiary" else "primary"
                    )
                    Text(
                        text = buildString {
                            append(hit.title)
                            if (hit.translatedTitle.isNotBlank()) {
                                append(" / ")
                                append(hit.translatedTitle)
                            }
                            if (hit.artist.isNotBlank()) {
                                append(" · ")
                                append(hit.artist)
                            }
                        },
                        style = LocalTextStyle.current.copy(
                            fontWeight = if (PlatformInfo.isDesktop) FontWeight.SemiBold else FontWeight.Bold,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                // Compact quick actions: direct AI handoff + Expressive overflow menu
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    DesktopTooltip("发给 AI 解析") {
                        IconButton(
                            onClick = { state.handoffHitToAi(hit, isSinglePane) },
                            modifier = Modifier.size(28.dp).desktopHandCursor()
                        ) {
                            Icon(
                                imageVector = LucideIcons.Sparkles,
                                contentDescription = "发给 AI 解析",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { menuOpen = true },
                            modifier = Modifier.size(28.dp).desktopHandCursor()
                        ) {
                            Icon(
                                imageVector = LucideIcons.MoreVertical,
                                contentDescription = "更多操作",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        ExpressiveDropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            minWidth = 180.dp
                        ) {
                            ExpressiveMenuRow(
                                icon = LucideIcons.Sparkles,
                                label = "发给 AI 解析",
                                tint = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    menuOpen = false
                                    state.handoffHitToAi(hit, isSinglePane)
                                }
                            )
                            ExpressiveMenuRow(
                                icon = LucideIcons.Languages,
                                label = "DeepL 快捷翻译",
                                onClick = {
                                    menuOpen = false
                                    state.handoffHitToDeepL(hit, isSinglePane)
                                }
                            )
                            ExpressiveMenuRow(
                                icon = LucideIcons.Copy,
                                label = "复制日文原句",
                                onClick = {
                                    menuOpen = false
                                    val jp = hit.jpText.ifBlank { hit.segments.joinToString("") { it.text } }
                                    clipboard.setText(AnnotatedString(jp))
                                    state.store.notify("已复制日文原句")
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                            )
                            ExpressiveMenuRow(
                                icon = LucideIcons.ExternalLink,
                                label = "在编辑器中打开",
                                onClick = {
                                    menuOpen = false
                                    state.store.openEditorById(hit.projectId, hit.lineId)
                                }
                            )
                        }
                    }
                }
            }

            RubyText(
                segments = hit.segments,
                showRuby = state.store.settings.showRuby,
                rubyFontScale = state.store.settings.rubyFontScale,
                highlightSpan = jpHighlight,
                baseFontSizeSp = if (isSinglePane) 16.0f else 15.0f,
                fontFamilyOverride = lyricFont,
                onLookupClick = if (state.store.settings.searchTapLookup) {
                    { fullLine, offset, rect ->
                        state.handleLookup(
                            lineId = hit.lineId,
                            fullLine = fullLine,
                            offset = offset,
                            rect = rect,
                            pushToHistory = false,
                            projectId = hit.projectId,
                            projectTitle = hit.title
                        )
                    }
                } else null
            )
            if (hit.translation.isNotBlank()) {
                Text(
                    text = zhAnnotated,
                    fontFamily = lyricFont,
                    fontSize = if (isCompact) 14.5.sp else 14.sp,
                    lineHeight = if (isCompact) 21.sp else 20.sp,
                    letterSpacing = 0.25.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f)
                )
            }
        }
    }
}
