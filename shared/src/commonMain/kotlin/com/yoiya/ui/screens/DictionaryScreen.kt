package com.yoiya.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.app.model.DictTokenInfo
import com.yoiya.app.model.SavedVocabItem
import com.yoiya.ui.components.ExpressiveCard
import com.yoiya.ui.components.ExpressiveEmptyState
import com.yoiya.ui.components.ExpressivePageTitle
import com.yoiya.ui.components.ExpressivePaneContainer
import com.yoiya.ui.components.ExpressiveSearchBar
import com.yoiya.ui.components.ExpressiveStickyHeader
import com.yoiya.ui.components.ExpressiveSubCard
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.components.dict.DictHtmlWebView
import com.yoiya.ui.components.editor.DeepLDialog
import com.yoiya.ui.components.editor.DeepLTargetData
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.platform.rememberExternalUrlOpener
import com.yoiya.ui.platform.rememberJapaneseSpeaker
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.NavTab
import com.yoiya.ui.state.SettingsSection
import com.yoiya.ui.theme.LocalMobileDockMetrics
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaElevation.yoiyaCardShadow
import com.yoiya.ui.theme.YoiyaLineStyles
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DictionaryScreen(
    store: AppStore,
    isCompact: Boolean
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val speaker = rememberJapaneseSpeaker()
    val openUrl = rememberExternalUrlOpener()
    val searchFocus = remember { FocusRequester() }

    val query = store.dictQuery
    val activeOffset = store.dictActiveOffset
    val lookupPayload = store.dictLookupPayload
    var lookupLoading by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    var deepLTarget by remember { mutableStateOf<DeepLTargetData?>(null) }

    val isTabActive = store.tab == NavTab.Dictionary && store.editorTarget == null && !store.newSongOpen

    LaunchedEffect(Unit) {
        store.ensureDictStylesLoaded()
        store.loadDictUserData()
        store.refreshEnabledDictCount()
    }

    LaunchedEffect(store.focusSearchTick) {
        if (store.focusSearchTick > 0 && store.tab == NavTab.Dictionary && !store.isEditorVisible && !store.newSongOpen) {
            try {
                searchFocus.requestFocus()
            } catch (_: Throwable) {
            }
        }
    }

    fun runLookup(target: String, offset: Int = 0, recordHistory: Boolean = true) {
        val clean = target.trim()
        if (clean.isEmpty()) return
        lookupLoading = true
        store.dictActiveOffset = offset
        scope.launch {
            try {
                val res = store.repository.lookupDictionaryFull(
                    query = clean,
                    offset = offset,
                    standaloneQuery = (offset == 0)
                )
                // Guard against stale async lookup overwriting newer query
                if (store.dictQuery.trim() == clean || target == res.query || recordHistory) {
                    store.dictLookupPayload = res
                    store.dictLastLookedUpTerm = clean
                }
                if (recordHistory) store.pushDictHistory(clean)
            } catch (err: Throwable) {
                store.notify("查词失败：${err.message ?: err}")
            } finally {
                lookupLoading = false
            }
        }
    }

    // Auto-lookup on typing with 260ms debounce; records history only after settling 1.2s with hits
    LaunchedEffect(store.dictQuery, store.settings.dictAutoLookup) {
        if (!store.settings.dictAutoLookup) return@LaunchedEffect
        val clean = store.dictQuery.trim()
        if (clean.isEmpty()) {
            store.dictLookupPayload = null
            store.dictActiveOffset = 0
            store.dictLastLookedUpTerm = ""
            return@LaunchedEffect
        }
        if (clean == store.dictLastLookedUpTerm && store.dictLookupPayload != null) return@LaunchedEffect
        delay(260L)
        if (store.dictQuery.trim() != clean) return@LaunchedEffect
        lookupLoading = true
        store.dictActiveOffset = 0
        try {
            val res = store.repository.lookupDictionaryFull(
                query = clean,
                offset = 0,
                standaloneQuery = true
            )
            if (store.dictQuery.trim() != clean) return@LaunchedEffect
            store.dictLookupPayload = res
            store.dictLastLookedUpTerm = clean
            lookupLoading = false
            if (res.entries.isNotEmpty() || res.kanji.isNotEmpty()) {
                delay(1200L)
                if (store.dictQuery.trim() == clean) {
                    store.pushDictHistory(clean)
                }
            }
        } catch (_: Throwable) {
            lookupLoading = false
        }
    }

    fun pasteAndLookup() {
        val pasted = clipboard.getText()?.text?.trim().orEmpty()
        if (pasted.isEmpty()) {
            store.notify("剪贴板为空")
        } else {
            store.dictQuery = pasted
            runLookup(pasted, 0, true)
        }
    }

    // Directly reuse the warm persistent "main" OSR session across split/single branches
    @Composable
    fun DictResultWebView(
        payloadArg: DictLookupPayload,
        containerBg: Color?,
        bottomPadDp: Int,
        horizontalPadDp: Int = 8
    ) {
        DictHtmlWebView(
            payload = payloadArg,
            dictStyles = store.dictStyles,
            savedKeys = store.savedVocabKeys,
            compact = false,
            compactMeta = store.settings.dictCompactMeta,
            expandMode = store.settings.dictExpandMode,
            fontScale = 1.0f,
            showAskAi = false,
            showDeepL = true,
            containerColor = containerBg,
            bottomContentPaddingDp = bottomPadDp,
            horizontalContentPaddingDp = horizontalPadDp,
            slotKey = "main",
            dictsDir = store.repository.localDb.dictsDir,
            legacyFushiDictsDir = store.repository.localDb.fushiDictsDir,
            modifier = Modifier.fillMaxSize(),
            onLookupTerm = { term ->
                store.dictQuery = term
                runLookup(term, 0, true)
            },
            onToggleSave = { expr, reading, summary ->
                store.toggleSavedVocab(expr, reading, summary)
            },
            onSpeak = speaker,
            onCopy = { text ->
                clipboard.setText(AnnotatedString(text))
                store.notify("已复制「$text」")
            },
            onDeepL = { word ->
                deepLTarget = DeepLTargetData(text = word, label = "词汇")
            },
            onOpenExternalUrl = openUrl
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Hysteresis prevents rapid wide/narrow thrashing when dragging near 820dp
        var useFushiSplit by remember { mutableStateOf(maxWidth >= 820.dp) }
        LaunchedEffect(maxWidth) {
            if (!useFushiSplit && maxWidth >= 820.dp) {
                useFushiSplit = true
            } else if (useFushiSplit && maxWidth < 760.dp) {
                useFushiSplit = false
            }
        }
        val showEnabledChip = maxWidth >= 340.dp
        val res = lookupPayload
        val sidebarTargetW = if (maxWidth >= 1120.dp) 340.dp else 300.dp
        val sidebarWidth by animateDpAsState(
            targetValue = sidebarTargetW,
            animationSpec = tween(180),
            label = "dictSidebarWidth"
        )

        AnimatedContent(
            targetState = useFushiSplit,
            transitionSpec = {
                fadeIn(tween(180)) togetherWith fadeOut(tween(140))
            },
            label = "dictSplitTransition",
            modifier = Modifier.fillMaxSize()
        ) { splitMode ->
        if (splitMode) {
            val rightPaneColor = MaterialTheme.colorScheme.surfaceContainerLow

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = YoiyaSpacing.PageHorizontalDesktop,
                        vertical = YoiyaSpacing.PageTopDesktop
                    ),
                horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.DesktopPaneGap)
            ) {
                // Fushi-style Left Sidebar: title + pill search bar + recent chips + saved list
                Column(
                    modifier = Modifier
                        .width(sidebarWidth)
                        .fillMaxHeight()
                ) {
                    ExpressivePageTitle(text = "词典")

                    Spacer(Modifier.height(YoiyaSpacing.HeaderBottomDesktop))

                    ExpressiveSearchBar(
                        query = query,
                        onQueryChange = { store.dictQuery = it },
                        placeholder = "搜索单词、假名或整句…",
                        focusRequester = searchFocus,
                        onFocusChanged = { searchFocused = it },
                        loading = lookupLoading,
                        onClear = { store.clearDictLookupState() },
                        onPaste = { pasteAndLookup() },
                        onSubmit = { runLookup(query, 0, true) }
                    )

                    Spacer(Modifier.height(YoiyaSpacing.Lg))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(end = 4.dp, bottom = YoiyaSpacing.Md),
                        verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.SectionGap)
                    ) {
                        DictHistoryAndSavedSections(
                            dictHistory = store.dictHistory,
                            savedVocab = store.savedVocab,
                            savedColumns = 1,
                            onSelectHistory = { term ->
                                store.dictQuery = term
                                runLookup(term, 0, false)
                            },
                            onClearHistory = { store.clearDictHistory() },
                            onOpenSaved = { item ->
                                store.dictQuery = item.expression
                                runLookup(item.expression, 0, false)
                            },
                            onRemoveSaved = { item ->
                                store.toggleSavedVocab(
                                    item.expression,
                                    item.reading,
                                    item.summary
                                )
                            }
                        )
                    }
                }

                // Fushi-style Right Result Pane
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.HeaderBottomDesktop)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(YoiyaControlSize.HeaderRow),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.ControlGap),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            store.enabledDictCount?.let { count ->
                                DictPillChip(
                                    text = "$count 本启用",
                                    tone = "primary",
                                    height = YoiyaControlSize.Pill,
                                    horizontalPadding = 13.dp,
                                    fontSizeSp = 12.5f
                                )
                            }
                            ExpressiveTonalButton(
                                text = "词典管理",
                                icon = LucideIcons.Settings2,
                                height = YoiyaControlSize.Pill,
                                onClick = { store.openSettingsSection(SettingsSection.Dictionaries) }
                            )
                        }
                    }

                    ExpressivePaneContainer(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        containerColor = rightPaneColor
                    ) {
                        if (res != null) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                if (res.tokens.size > 1) {
                                    DictTokenStrip(
                                        tokens = res.tokens,
                                        activeOffset = activeOffset,
                                        onSelectToken = { tok -> runLookup(res.query, tok.start, false) },
                                        modifier = Modifier.padding(
                                            start = 14.dp,
                                            end = 14.dp,
                                            top = 12.dp,
                                            bottom = 8.dp
                                        )
                                    )
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(bottomStart = YoiyaRadius.Pane, bottomEnd = YoiyaRadius.Pane))
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                ) {
                                    DictResultWebView(res, rightPaneColor, 18)
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                ExpressiveEmptyState(
                                    icon = LucideIcons.BookA,
                                    title = "输入日语词汇开始查词",
                                    subtitle = "支持变形还原、整句分词、音调图与多词典 CSS 释义",
                                    action = {
                                        ExpressiveTonalButton(
                                            text = "粘贴剪贴板查词",
                                            icon = LucideIcons.ClipboardPaste,
                                            height = YoiyaControlSize.Pill,
                                            onClick = { pasteAndLookup() }
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Single-column layout for narrow / half-screen Desktop & phones
            val hPad = if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop
            val isMobileDockOverlay = isCompact && !PlatformInfo.isDesktop
            val dockMetrics = LocalMobileDockMetrics.current
            val bottomScrollPad = if (isMobileDockOverlay) dockMetrics.listBottomClearance.value.toInt() else 18

            Column(modifier = Modifier.fillMaxSize()) {
                ExpressiveStickyHeader(
                    title = "词典",
                    isCompact = isCompact,
                    trailing = {
                        val count = store.enabledDictCount
                        if (showEnabledChip && count != null) {
                            DictPillChip(
                                text = "$count 本启用",
                                tone = "primary",
                                height = YoiyaControlSize.Pill,
                                horizontalPadding = if (isCompact) 10.dp else 13.dp,
                                fontSizeSp = if (isCompact) 12f else 12.5f
                            )
                        }
                        ExpressiveTonalButton(
                            text = "词典管理",
                            icon = LucideIcons.Settings2,
                            height = YoiyaControlSize.Pill,
                            onClick = { store.openSettingsSection(SettingsSection.Dictionaries) }
                        )
                    }
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 960.dp)
                        .align(Alignment.CenterHorizontally)
                        .padding(horizontal = hPad)
                ) {
                    Spacer(Modifier.height(YoiyaSpacing.Xs))

                    ExpressiveSearchBar(
                        query = query,
                        onQueryChange = { store.dictQuery = it },
                        placeholder = "输入单词、变形、假名或整句歌词…",
                        focusRequester = searchFocus,
                        onFocusChanged = { searchFocused = it },
                        loading = lookupLoading,
                        onClear = { store.clearDictLookupState() },
                        onPaste = { pasteAndLookup() },
                        onSubmit = { runLookup(query, 0, true) }
                    )

                    if (res != null && res.tokens.size > 1) {
                        DictTokenStrip(
                            tokens = res.tokens,
                            activeOffset = activeOffset,
                            onSelectToken = { tok -> runLookup(res.query, tok.start, false) },
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }

                    Spacer(Modifier.height(YoiyaSpacing.Md))

                    if (res != null) {
                        if (PlatformInfo.isDesktop) {
                            val narrowPaneColor = MaterialTheme.colorScheme.surfaceContainerLow
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                shape = RoundedCornerShape(20.dp),
                                color = narrowPaneColor,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(20.dp))
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                ) {
                                    DictResultWebView(res, narrowPaneColor, 18)
                                }
                            }
                        } else {
                            // Android Mobile: let dictionary content scroll seamlessly behind floating dock
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                DictResultWebView(res, null, bottomScrollPad, horizontalPadDp = 0)
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = if (isMobileDockOverlay) dockMetrics.searchTabDockClearance else 16.dp)
                                .navigationBarsPadding(),
                            verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.SectionGap)
                        ) {
                            DictHistoryAndSavedSections(
                                dictHistory = store.dictHistory,
                                savedVocab = store.savedVocab,
                                savedColumns = if (isCompact) 1 else 2,
                                onSelectHistory = { term ->
                                    store.dictQuery = term
                                    runLookup(term, 0, false)
                                },
                                onClearHistory = { store.clearDictHistory() },
                                onOpenSaved = { item ->
                                    store.dictQuery = item.expression
                                    runLookup(item.expression, 0, false)
                                },
                                onRemoveSaved = { item ->
                                    store.toggleSavedVocab(
                                        item.expression,
                                        item.reading,
                                        item.summary
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
        }

        deepLTarget?.let { dt ->
            DeepLDialog(
                target = dt,
                translateFn = { text, targetLang, sourceLang ->
                    store.repository.translateWithDeepL(text, targetLang, sourceLang, store.settings)
                },
                onNotify = { store.notify(it) },
                onDismiss = { deepLTarget = null }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictHistoryAndSavedSections(
    dictHistory: List<String>,
    savedVocab: List<SavedVocabItem>,
    savedColumns: Int,
    onSelectHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onOpenSaved: (SavedVocabItem) -> Unit,
    onRemoveSaved: (SavedVocabItem) -> Unit
) {
    if (dictHistory.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.Sm)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "最近查词",
                    style = LocalTextStyle.current.copy(
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        platformStyle = platformNoFontPaddingStyle(),
                        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                    )
                )
                Text(
                    text = "清除",
                    style = LocalTextStyle.current.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        platformStyle = platformNoFontPaddingStyle(),
                        lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClearHistory)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .desktopHandCursor()
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                dictHistory.forEach { term ->
                    DictPillChip(
                        text = term,
                        onClick = { onSelectHistory(term) }
                    )
                }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.Sm)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                LucideIcons.Star,
                contentDescription = null,
                tint = Color(0xFFE6A100),
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = "收藏 (${savedVocab.size})",
                style = LocalTextStyle.current.copy(
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    platformStyle = platformNoFontPaddingStyle(),
                    lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                )
            )
        }

        if (savedVocab.isEmpty()) {
            ExpressiveCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                contentPadding = 14.dp
            ) {
                Text(
                    text = if (dictHistory.isEmpty()) {
                        "输入单词或整句开始查词，点击词头星标即可收藏到这里。"
                    } else {
                        "点击词头右上角星标，即可收藏常用词汇与歌词表达。"
                    },
                    style = LocalTextStyle.current.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        platformStyle = platformNoFontPaddingStyle(),
                        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                    )
                )
            }
        } else if (savedColumns <= 1) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                savedVocab.forEach { item ->
                    SavedVocabSidebarCard(
                        item = item,
                        onOpen = { onOpenSaved(item) },
                        onRemove = { onRemoveSaved(item) }
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                savedVocab.chunked(savedColumns).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { item ->
                            SavedVocabSidebarCard(
                                item = item,
                                modifier = Modifier.weight(1f),
                                onOpen = { onOpenSaved(item) },
                                onRemove = { onRemoveSaved(item) }
                            )
                        }
                        if (rowItems.size < savedColumns) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DictPillChip(
    text: String,
    tone: String = "default",
    height: Dp = 28.dp,
    horizontalPadding: Dp = 11.dp,
    fontSizeSp: Float = 12f,
    onClick: (() -> Unit)? = null
) {
    val isPrimary = tone == "primary"
    val (bg, fg) = if (isPrimary) {
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = Modifier
            .height(height)
            .then(
                if (onClick != null) {
                    Modifier.clip(CircleShape).clickable(onClick = onClick).desktopHandCursor()
                } else Modifier
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding)
        ) {
            Text(
                text = text,
                style = LocalTextStyle.current.copy(
                    color = fg,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp * 1.2f).sp,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictTokenStrip(
    tokens: List<DictTokenInfo>,
    activeOffset: Int,
    onSelectToken: (DictTokenInfo) -> Unit,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        tokens.forEach { tok ->
            val isActive = activeOffset >= tok.start && activeOffset < tok.end
            val bg = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }
            val fg = if (isActive) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            val bd = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
            }
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .border(1.dp, bd, RoundedCornerShape(12.dp))
                    .clickable { onSelectToken(tok) }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .desktopHandCursor(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    tok.surface,
                    fontSize = 13.sp,
                    color = fg,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                )
                if (tok.reading.isNotBlank() && tok.reading != tok.surface) {
                    Text(
                        text = tok.reading,
                        fontSize = 10.sp,
                        color = if (isActive) fg.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SavedVocabSidebarCard(
    item: SavedVocabItem,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit,
    onRemove: () -> Unit
) {
    val savedShape = RoundedCornerShape(16.dp)
    Surface(
        onClick = onOpen,
        shape = savedShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = YoiyaBorder.cardBorder(YoiyaBorder.GalleryCardAlpha),
        modifier = modifier.fillMaxWidth().yoiyaCardShadow(savedShape, 4.dp).desktopHandCursor()
    ) {
        Box(modifier = Modifier.padding(horizontal = YoiyaSpacing.SubCardPaddingHorizontal, vertical = YoiyaSpacing.SubCardPaddingVertical)) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(end = 24.dp),
                verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.TitleToSubtitle)
            ) {
                Text(
                    text = item.expression,
                    style = LocalTextStyle.current.copy(
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = if (PlatformInfo.isDesktop) FontWeight.SemiBold else FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        platformStyle = platformNoFontPaddingStyle(),
                        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.reading.isNotBlank() && item.reading != item.expression) {
                    Text(
                        text = item.reading,
                        style = LocalTextStyle.current.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.primary,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.summary.isNotBlank()) {
                    Text(
                        text = item.summary,
                        style = LocalTextStyle.current.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(22.dp)
                    .desktopHandCursor()
            ) {
                Icon(
                    LucideIcons.X,
                    contentDescription = "取消收藏",
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
