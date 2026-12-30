package com.yoiya.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yoiya.app.model.LyricBlock
import com.yoiya.app.model.LyricLine
import com.yoiya.app.model.LyricStanza
import com.yoiya.app.model.ManualSearchLink
import com.yoiya.app.model.RubySegment
import com.yoiya.app.model.ScrapeResultPayload
import com.yoiya.app.model.ScrapedSourceSnapshot
import com.yoiya.app.model.SongSearchCandidate
import com.yoiya.app.model.SongSearchSourceStatus
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.platform.rememberCompressedImagePicker
import com.yoiya.ui.platform.rememberExternalUrlOpener
import com.yoiya.ui.state.AppStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

private val SOURCE_SHORT_LABELS = mapOf(
    "vocadb" to "VocaDB",
    "itunes" to "iTunes",
    "netease" to "网易云",
    "qq" to "QQ音乐"
)

private val HTML_TAG_REGEX = Regex("<\\s*(ruby|span|br|p|div)\\b", RegexOption.IGNORE_CASE)
private val INLINE_RUBY_REGEX = Regex(
    "[\\u4E00-\\u9FFF\\u3400-\\u4DBF々]+(?:《[^》]+》|[（(][\\u3040-\\u309F\\u30A0-\\u30FFー\\s]+[)）])"
)

private enum class NewSongStage { Search, Fetching, ScrapeResult, Manual }

@Composable
private fun crispTextStyle(
    fontSizeSp: Float,
    lineHeightSp: Float = fontSizeSp * 1.32f,
    fontWeight: FontWeight = FontWeight.Normal,
    color: Color = MaterialTheme.colorScheme.onSurface,
    letterSpacingSp: Float = 0f
): TextStyle = LocalTextStyle.current.copy(
    fontSize = fontSizeSp.sp,
    lineHeight = lineHeightSp.sp,
    fontWeight = fontWeight,
    color = color,
    letterSpacing = letterSpacingSp.sp,
    platformStyle = platformNoFontPaddingStyle(),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )
)

@Stable
class NewSongState(
    val store: AppStore,
    private val scope: CoroutineScope
) {
    var manualMode by mutableStateOf(false)

    // Search state
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    var hasSearched by mutableStateOf(false)
    var searchFocused by mutableStateOf(false)
    var candidates by mutableStateOf<List<SongSearchCandidate>>(emptyList())
    var sourceSummary by mutableStateOf<List<SongSearchSourceStatus>>(emptyList())
    var manualSearchLinks by mutableStateOf<List<ManualSearchLink>>(emptyList())

    // Scrape / preview state
    var fetching by mutableStateOf(false)
    var fetchingSong by mutableStateOf<SongSearchCandidate?>(null)
    var scrapeResult by mutableStateOf<ScrapeResultPayload?>(null)
    var switchingSourceId by mutableStateOf<String?>(null)
    var previewExpanded by mutableStateOf(false)

    // Manual verification paste inside scrape result
    var manualPasteOpen by mutableStateOf(false)
    var manualPasteText by mutableStateOf("")
    var manualParsing by mutableStateOf(false)

    // Manual creation form
    var manualTitle by mutableStateOf("")
    var manualArtist by mutableStateOf("")
    var manualMoreExpanded by mutableStateOf(false)
    var manualTranslatedTitle by mutableStateOf("")
    var manualVocalist by mutableStateOf("")
    var manualAlbum by mutableStateOf("")
    var manualCoverUrl by mutableStateOf("")
    var manualLyrics by mutableStateOf("")

    var creating by mutableStateOf(false)

    private var searchJob: Job? = null
    private var scrapeJob: Job? = null

    val canStepBack: Boolean
        get() = (!manualMode && (manualPasteOpen || fetching || scrapeResult != null))

    fun handleStepBack(): Boolean {
        if (!manualMode && manualPasteOpen) {
            manualPasteOpen = false
            return true
        }
        if (!manualMode && fetching) {
            cancelScrape()
            return true
        }
        if (!manualMode && scrapeResult != null) {
            resetScrapeResult()
            return true
        }
        return false
    }

    fun cancelScrape() {
        scrapeJob?.cancel()
        scrapeJob = null
        fetching = false
        fetchingSong = null
    }

    fun resetScrapeResult() {
        scrapeResult = null
        fetchingSong = null
        previewExpanded = false
        manualPasteOpen = false
        manualPasteText = ""
        switchingSourceId = null
    }

    fun cancelPendingJobs() {
        searchJob?.cancel()
        searchJob = null
        scrapeJob?.cancel()
        scrapeJob = null
        searching = false
        fetching = false
        switchingSourceId = null
        manualParsing = false
        creating = false
    }

    fun resetAll() {
        cancelPendingJobs()
        manualMode = false
        scrapeResult = null
        fetchingSong = null
        previewExpanded = false
        manualPasteOpen = false
        manualPasteText = ""
        manualTitle = ""
        manualArtist = ""
        manualMoreExpanded = false
        manualTranslatedTitle = ""
        manualVocalist = ""
        manualAlbum = ""
        manualCoverUrl = ""
        manualLyrics = ""
    }

    fun closeOverlay() {
        cancelPendingJobs()
        scrapeResult = null
        fetchingSong = null
        previewExpanded = false
        manualPasteOpen = false
        manualMode = false
        store.setNewSongModalOpen(false)
    }

    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        scrapeJob?.cancel()
        fetching = false
        fetchingSong = null
        scrapeResult = null
        previewExpanded = false
        manualPasteOpen = false
        searching = true
        searchJob = scope.launch {
            try {
                val res = store.repository.searchSongsDetailed(q)
                candidates = res.candidates
                sourceSummary = res.sources
                manualSearchLinks = res.manualSearchLinks
                hasSearched = true
            } catch (err: CancellationException) {
                throw err
            } catch (err: Throwable) {
                store.notify(err.message ?: "搜索失败")
            } finally {
                searching = false
            }
        }
    }

    fun pickCandidate(candidate: SongSearchCandidate) {
        scrapeJob?.cancel()
        fetching = true
        fetchingSong = candidate
        scrapeResult = null
        previewExpanded = false
        manualPasteOpen = false
        manualPasteText = ""
        scrapeJob = scope.launch {
            try {
                val res = store.repository.fetchSongFull(candidate)
                scrapeResult = res
            } catch (err: CancellationException) {
                throw err
            } catch (err: Throwable) {
                store.notify(err.message ?: "抓取歌词失败")
            } finally {
                fetching = false
            }
        }
    }

    fun switchPrimarySource(src: ScrapedSourceSnapshot) {
        val cur = scrapeResult ?: return
        if (switchingSourceId != null || src.source == cur.selectedSource) return
        switchingSourceId = src.source
        scope.launch {
            try {
                val blocks = store.repository.rebuildFromSnapshot(src, cur.scrapedSources)
                scrapeResult = cur.copy(
                    selectedSource = src.source,
                    blocks = blocks
                )
                store.notify("已切换为主源：${src.label}")
            } catch (err: Throwable) {
                store.notify(err.message ?: "切换主源失败")
            } finally {
                switchingSourceId = null
            }
        }
    }

    fun applyManualPaste(overrideText: String? = null) {
        val cur = scrapeResult ?: return
        val text = (overrideText ?: manualPasteText).trim()
        if (text.isEmpty() || manualParsing) return
        manualParsing = true
        scope.launch {
            try {
                val (blocks, snapshot) = store.repository.parseManualLyrics(
                    content = text,
                    label = "手动验证粘贴（自动提取 Ruby）",
                    existing = cur.scrapedSources
                )
                if (blocks.isEmpty()) {
                    store.notify("未识别到有效歌词内容")
                    return@launch
                }
                val mergedSources = listOf(snapshot) + cur.scrapedSources.filterNot { it.source == "manual" }
                scrapeResult = cur.copy(
                    selectedSource = "manual",
                    blocks = blocks,
                    scrapedSources = mergedSources
                )
                manualPasteOpen = false
                manualPasteText = ""
                store.notify(
                    "已解析 ${snapshot.lineCount} 行歌词" +
                        if (snapshot.hasRuby) "（已保留 Ruby 标音）" else "（已自动生成本地 Ruby）"
                )
            } catch (err: Throwable) {
                store.notify(err.message ?: "解析失败")
            } finally {
                manualParsing = false
            }
        }
    }

    fun confirmCreateFromScrape() {
        val cur = scrapeResult ?: return
        if (creating) return
        creating = true
        scope.launch {
            try {
                val c = cur.candidate
                val yt = cur.sourceUrlsJson.get("youtube")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
                    ?: c.youtubeUrl
                val project = store.repository.createProject(
                    kind = "project",
                    title = c.title.ifBlank { "未命名曲目" },
                    translatedTitle = c.translatedTitle,
                    artist = c.artist,
                    vocalist = c.vocalist,
                    album = c.album,
                    coverUrl = cur.localCoverUrl.ifBlank { c.coverUrl },
                    youtubeUrl = yt,
                    sourceUrlsJson = cur.sourceUrlsJson,
                    blocks = cur.blocks,
                    scrapedSources = cur.scrapedSources
                )
                store.cacheProject(project)
                store.refreshProjects(notifyBridge = true)
                store.notify("已创建「${project.title}」")
                resetAll()
                store.setNewSongModalOpen(false)
                store.openEditor(project.toSummary())
            } catch (err: Throwable) {
                store.notify(err.message ?: "创建项目失败")
            } finally {
                creating = false
            }
        }
    }

    fun createManualProject() {
        val title = manualTitle.trim()
        if (title.isEmpty()) {
            store.notify("请先填写歌名")
            return
        }
        if (creating) return
        creating = true
        scope.launch {
            try {
                val rawLyrics = manualLyrics.trim()
                val (blocks, snaps) = if (rawLyrics.isEmpty()) {
                    emptyList<LyricBlock>() to emptyList()
                } else if (HTML_TAG_REGEX.containsMatchIn(rawLyrics) || INLINE_RUBY_REGEX.containsMatchIn(rawLyrics)) {
                    val (parsedBlocks, snap) = store.repository.parseManualLyrics(
                        content = rawLyrics,
                        label = "手动粘贴（自动提取 Ruby）",
                        existing = emptyList()
                    )
                    parsedBlocks to listOf(snap)
                } else {
                    val rawStanzas = rawLyrics
                        .replace("\r\n", "\n")
                        .replace("\r", "\n")
                        .split(Regex("\\n\\s*\\n+"))
                        .map { chunk -> chunk.split("\n").map { it.trim() }.filter { it.isNotEmpty() } }
                        .filter { it.isNotEmpty() }
                    val flatLines = rawStanzas.flatten()
                    val annotated = if (flatLines.isNotEmpty()) {
                        store.repository.annotateLines(flatLines)
                    } else emptyList()
                    var cursor = 0
                    val blks = rawStanzas.mapIndexed { sIdx, stzLines ->
                        val lines = stzLines.map { rawLine ->
                            val segs = annotated.getOrNull(cursor++) ?: listOf(RubySegment(rawLine))
                            LyricLine(
                                id = "ln_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                                segments = segs,
                                translation = ""
                            )
                        }
                        LyricBlock.StanzaBlock(
                            id = "blk_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                            stanza = LyricStanza(
                                id = "stz_${UUID.randomUUID().toString().replace("-", "").take(10)}",
                                title = "段落 ${sIdx + 1}",
                                collapsed = false,
                                lines = lines
                            )
                        )
                    }
                    blks to emptyList()
                }

                val project = store.repository.createProject(
                    kind = "project",
                    title = title,
                    translatedTitle = manualTranslatedTitle.trim(),
                    artist = manualArtist.trim(),
                    vocalist = manualVocalist.trim(),
                    album = manualAlbum.trim(),
                    coverUrl = manualCoverUrl.trim(),
                    blocks = blocks,
                    scrapedSources = snaps
                )
                store.cacheProject(project)
                store.refreshProjects(notifyBridge = true)
                store.notify("已创建「${project.title}」")
                resetAll()
                store.setNewSongModalOpen(false)
                store.openEditor(project.toSummary())
            } catch (err: Throwable) {
                store.notify(err.message ?: "创建失败")
            } finally {
                creating = false
            }
        }
    }
}

@Composable
fun NewSongOverlay(
    store: AppStore,
    isCompact: Boolean
) {
    val scope = rememberCoroutineScope()
    val state = remember(store) { NewSongState(store, scope) }

    DisposableEffect(store.newSongOpen) {
        if (store.newSongOpen) {
            store.newSongBackHandler = { state.handleStepBack() }
        }
        onDispose {
            if (store.newSongBackHandler != null) {
                store.newSongBackHandler = null
            }
            state.cancelPendingJobs()
        }
    }

    if (isCompact) {
        MobileNewSongBottomSheet(state = state, onClose = { state.closeOverlay() })
    } else {
        DesktopNewSongDialog(
            visible = store.newSongOpen,
            state = state,
            onClose = { state.closeOverlay() }
        )
    }
}

@Composable
private fun DesktopNewSongDialog(
    visible: Boolean,
    state: NewSongState,
    onClose: () -> Unit
) {
    val searchFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()

    LaunchedEffect(visible, state.manualMode, state.scrapeResult == null) {
        if (visible && !state.manualMode && state.scrapeResult == null && !state.fetching) {
            delay(80L)
            runCatching { searchFocus.requestFocus() }
        }
    }

    ExpressiveDialog(
        visible = visible,
        onDismissRequest = onClose
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .heightIn(max = 760.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = YoiyaBorder.cardBorder(),
            shadowElevation = 14.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(
                        animationSpec = tween(durationMillis = 260, easing = ExpressiveSlideEasing)
                    )
            ) {
                NewSongHeader(
                    state = state,
                    isCompact = false,
                    onBackOrClose = requestDismiss,
                    onClose = requestDismiss
                )

                Box(modifier = Modifier.weight(1f, fill = false).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NewSongModeSwitcher(state)
                        NewSongBody(state = state, isCompact = false, searchFocus = searchFocus)
                    }
                    DesktopVerticalScrollbar(scrollState)
                }

                NewSongStickyFooter(state = state, isCompact = false, onCancel = requestDismiss)
            }
        }
    }
}

private fun Modifier.animateHeightIgnoringConstraintChanges(
    durationMs: Int = 240
): Modifier = composed {
    val scope = rememberCoroutineScope()
    val animHeight = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }
    var lastMaxHeight by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var lastTargetHeight by remember { mutableIntStateOf(0) }
    var animJob by remember { mutableStateOf<Job?>(null) }

    this.clipToBounds().layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val targetH = placeable.height
        val maxH = constraints.maxHeight
        val maxHeightChanged = initialized && maxH != lastMaxHeight
        lastMaxHeight = maxH

        if (!initialized || maxHeightChanged) {
            // First frame or IME / window constraint changed -> track 1:1 instantaneously, ZERO nodding!
            initialized = true
            lastTargetHeight = targetH
            animJob?.cancel()
            animJob = null
            if (animHeight.value != targetH.toFloat()) {
                scope.launch { animHeight.snapTo(targetH.toFloat()) }
            }
            layout(placeable.width, targetH) {
                placeable.placeRelative(0, 0)
            }
        } else {
            if (targetH != lastTargetHeight) {
                val startFrom = if (animJob?.isActive == true) animHeight.value else lastTargetHeight.toFloat()
                lastTargetHeight = targetH
                animJob?.cancel()
                animJob = scope.launch {
                    animHeight.snapTo(startFrom)
                    animHeight.animateTo(
                        targetValue = targetH.toFloat(),
                        animationSpec = tween(durationMillis = durationMs, easing = ExpressiveSlideEasing)
                    )
                }
            }
            val currentH = if (animJob?.isActive == true) {
                animHeight.value.roundToInt().coerceIn(0, maxH)
            } else {
                targetH
            }
            layout(placeable.width, currentH) {
                placeable.placeRelative(0, 0)
            }
        }
    }
}

@Composable
private fun MobileNewSongBottomSheet(
    state: NewSongState,
    onClose: () -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var headerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dismissedByDrag by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current

    LaunchedEffect(state.store.newSongOpen) {
        if (state.store.newSongOpen) {
            dismissedByDrag = false
            dragOffsetY.snapTo(0f)
        } else {
            focusManager.clearFocus(force = true)
        }
    }

    AnimatedVisibility(
        visible = state.store.newSongOpen,
        enter = fadeIn(tween(180)),
        exit = if (dismissedByDrag) ExitTransition.None else fadeOut(tween(160))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Dimmed backdrop over live L1 page; alpha follows sheet drag 1:1
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val h = sheetHeightPx
                        alpha = if (h > 1f) (1f - dragOffsetY.value / h).coerceIn(0f, 1f) else 1f
                    }
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose
                    )
            )

            // Bottom-anchored rounded card sheet (A1 surfaceContainer gray shell + pure white inner cards)
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .animateEnterExit(
                        enter = slideInVertically(
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
                            initialOffsetY = { it }
                        ),
                        exit = if (dismissedByDrag) ExitTransition.None else slideOutVertically(
                            animationSpec = tween(200),
                            targetOffsetY = { it }
                        )
                    )
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 24.dp)
                    .imePadding()
                    .onSizeChanged { if (it.height > 0) sheetHeightPx = it.height.toFloat() }
                    .graphicsLayer {
                        translationY = dragOffsetY.value.coerceAtLeast(0f)
                    },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                shadowElevation = 16.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateHeightIgnoringConstraintChanges(durationMs = 240)
                ) {
                    // Drag-to-dismiss ONLY on grab handle + header using root coordinates (zero self-feedback jitter)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { headerCoords = it }
                            .pointerInput(Unit) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val startRootY = headerCoords?.localToRoot(down.position)?.y ?: down.position.y
                                    val startOffset = dragOffsetY.value
                                    val tracker = VelocityTracker()
                                    var dragging = false
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break
                                        val curRootY = headerCoords?.localToRoot(change.position)?.y ?: change.position.y
                                        val totalDy = curRootY - startRootY
                                        if (!dragging && totalDy > touchSlop) {
                                            dragging = true
                                        }
                                        if (dragging) {
                                            change.consume()
                                            tracker.addPosition(change.uptimeMillis, Offset(0f, curRootY))
                                            val next = (startOffset + totalDy).coerceAtLeast(0f)
                                            scope.launch { dragOffsetY.snapTo(next) }
                                        }
                                    }
                                    if (dragging) {
                                        val velocityY = tracker.calculateVelocity().y
                                        val fullH = sheetHeightPx.coerceAtLeast(dismissThresholdPx * 6f)
                                        if (dragOffsetY.value > dismissThresholdPx || velocityY > 900f) {
                                            dismissedByDrag = true
                                            val remaining = (fullH - dragOffsetY.value).coerceAtLeast(0f)
                                            val durMs = ((remaining / fullH) * 180f).toInt().coerceIn(50, 170)
                                            scope.launch {
                                                dragOffsetY.animateTo(
                                                    targetValue = fullH,
                                                    animationSpec = tween(durationMillis = durMs, easing = LinearEasing)
                                                )
                                                onClose()
                                            }
                                        } else {
                                            scope.launch {
                                                dragOffsetY.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = spring(
                                                        dampingRatio = 0.84f,
                                                        stiffness = Spring.StiffnessMedium
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                    ) {
                        ExpressiveSheetDragHandle()
                        NewSongHeader(
                            state = state,
                            isCompact = true,
                            onBackOrClose = {
                                if (!state.handleStepBack()) onClose()
                            },
                            onClose = onClose
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NewSongModeSwitcher(state)
                        NewSongBody(state = state, isCompact = true, searchFocus = searchFocus)
                        if (!state.manualMode && state.scrapeResult == null) {
                            Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime)))
                        }
                    }

                    NewSongStickyFooter(state = state, isCompact = true, onCancel = onClose)
                }
            }
        }
    }
}

@Composable
private fun NewSongHeader(
    state: NewSongState,
    isCompact: Boolean,
    onBackOrClose: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (isCompact) 22.dp else 24.dp,
                end = if (isCompact) 18.dp else 22.dp,
                top = if (isCompact) 0.dp else 18.dp,
                bottom = if (isCompact) 6.dp else 8.dp
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isCompact && state.canStepBack) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(onClick = onBackOrClose),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LucideIcons.ArrowLeft,
                    contentDescription = "返回上一步",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(19.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LucideIcons.PenLine,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "你想翻译什么？",
                style = crispTextStyle(
                    fontSizeSp = if (isCompact) 18f else 19f,
                    lineHeightSp = if (isCompact) 22f else 24f,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    letterSpacingSp = -0.3f
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "多源抓取封面、歌词与 Ruby 标音",
                style = crispTextStyle(
                    fontSizeSp = 12.5f,
                    lineHeightSp = 16f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Compact right-keyline-aligned close trigger (no 48dp IconButton overhang)
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .desktopHandCursor()
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = LucideIcons.X,
                contentDescription = "关闭",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun NewSongModeSwitcher(state: NewSongState) {
    ExpressiveSegmentedControl(
        options = listOf(false to "搜歌自动抓取", true to "手动粘贴新建"),
        selected = state.manualMode,
        onSelect = { state.manualMode = it },
        fullWidth = true,
        height = 36.dp
    )
}

@Composable
private fun NewSongBody(
    state: NewSongState,
    isCompact: Boolean,
    searchFocus: FocusRequester
) {
    val stage = when {
        state.manualMode -> NewSongStage.Manual
        state.scrapeResult != null -> NewSongStage.ScrapeResult
        state.fetching && state.fetchingSong != null -> NewSongStage.Fetching
        else -> NewSongStage.Search
    }
    val density = LocalDensity.current
    val slideDistPx = with(density) { 16.dp.roundToPx() }

    AnimatedContent(
        targetState = stage,
        transitionSpec = {
            val switchingTab = (initialState == NewSongStage.Manual) != (targetState == NewSongStage.Manual)
            val transform = if (switchingTab) {
                val forward = targetState == NewSongStage.Manual
                val enterSlide = fadeIn(
                    animationSpec = tween(durationMillis = 150, delayMillis = 70, easing = ExpressiveSlideEasing)
                ) + slideInHorizontally(
                    animationSpec = tween(durationMillis = 180, delayMillis = 50, easing = ExpressiveSlideEasing),
                    initialOffsetX = { if (forward) slideDistPx else -slideDistPx }
                )
                val exitSlide = fadeOut(animationSpec = tween(durationMillis = 65))
                enterSlide togetherWith exitSlide
            } else {
                val enterFade = fadeIn(
                    animationSpec = tween(durationMillis = 150, delayMillis = 60, easing = ExpressiveSlideEasing)
                )
                val exitFade = fadeOut(animationSpec = tween(durationMillis = 65))
                enterFade togetherWith exitFade
            }
            ContentTransform(
                targetContentEnter = transform.targetContentEnter,
                initialContentExit = transform.initialContentExit,
                sizeTransform = null
            )
        },
        label = "newSongStage"
    ) { activeStage ->
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (activeStage) {
                NewSongStage.Manual -> NewSongManualCreatePane(state = state, isCompact = isCompact)
                NewSongStage.ScrapeResult -> NewSongScrapeResultPane(state = state, isCompact = isCompact)
                NewSongStage.Fetching -> NewSongFetchingPane(state = state)
                NewSongStage.Search -> NewSongSearchPane(state = state, isCompact = isCompact, searchFocus = searchFocus)
            }
        }
    }
}

@Composable
private fun NewSongStickyFooter(
    state: NewSongState,
    isCompact: Boolean,
    onCancel: () -> Unit
) {
    val showScrapeActions = !state.manualMode && state.scrapeResult != null
    val showManualActions = state.manualMode
    if (!showScrapeActions && !showManualActions) return

    // Single outer animateContentSize owns the height change with zero double-step stutter
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .then(
                    if (isCompact) {
                        Modifier.windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
                    } else Modifier
                )
                .padding(
                    horizontal = if (isCompact) 16.dp else 24.dp,
                    vertical = 12.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showScrapeActions) {
                ExpressiveOutlinedButton(
                    text = "重新选择",
                    height = 40.dp,
                    enabled = !state.creating,
                    onClick = { state.resetScrapeResult() }
                )
                ExpressiveFilledButton(
                    text = if (state.creating) "创建中…" else "创建并开始翻译",
                    icon = if (state.creating) null else LucideIcons.Sparkles,
                    height = 40.dp,
                    enabled = !state.creating,
                    onClick = { state.confirmCreateFromScrape() }
                )
            } else {
                ExpressiveOutlinedButton(
                    text = "取消",
                    height = 40.dp,
                    enabled = !state.creating,
                    onClick = onCancel
                )
                ExpressiveFilledButton(
                    text = if (state.creating) "创建中…" else "创建并自动注音",
                    icon = if (state.creating) null else LucideIcons.Sparkles,
                    height = 40.dp,
                    enabled = !state.creating && state.manualTitle.isNotBlank(),
                    onClick = { state.createManualProject() }
                )
            }
        }
    }
}

@Composable
private fun NewSongPillTag(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    border: BorderStroke? = null,
    onClick: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier
            .height(28.dp)
            .then(
                if (onClick != null) {
                    Modifier.clip(CircleShape).desktopHandCursor().clickable(onClick = onClick)
                } else Modifier
            ),
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        border = border
    ) {
        Row(
            modifier = Modifier.padding(
                start = if (leadingIcon != null) 8.dp else 10.dp,
                end = 10.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = text,
                style = crispTextStyle(
                    fontSizeSp = 11.5f,
                    lineHeightSp = 14f,
                    fontWeight = FontWeight.Medium,
                    color = contentColor
                ),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun NewSongMicroBadge(
    text: String,
    tone: String = "default",
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (tone) {
        "primary" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "tertiary" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier.height(20.dp),
        shape = CircleShape,
        color = bg
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = crispTextStyle(
                    fontSizeSp = 10.5f,
                    lineHeightSp = 13f,
                    fontWeight = FontWeight.SemiBold,
                    color = fg
                ),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun NewSongFetchingPane(state: NewSongState) {
    val target = state.fetchingSong ?: return
    ExpressiveCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        cornerRadius = 20.dp,
        elevation = 0.dp,
        contentPadding = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.5.dp,
                color = MaterialTheme.colorScheme.primary
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "正在并行抓取「${target.title}」…",
                    style = crispTextStyle(fontSizeSp = 14f, lineHeightSp = 19f, fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "同时检索 VocaWiki、初音ミク Wiki、Vocaloid Wiki、UtaTen、QQ 音乐、网易云与高清封面",
                    style = crispTextStyle(
                        fontSizeSp = 12.5f,
                        lineHeightSp = 17f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
            ExpressiveOutlinedButton(
                text = "取消",
                height = 36.dp,
                onClick = { state.cancelScrape() }
            )
        }
    }
}

@Composable
private fun NewSongSearchPane(
    state: NewSongState,
    isCompact: Boolean,
    searchFocus: FocusRequester
) {
    val openUrl = rememberExternalUrlOpener()
    val pillBorder = if (state.searchFocused) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        YoiyaBorder.cardBorder()
    }

    // Crisp pill search bar matching ExpressiveSearchBar
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(
                if (state.searchFocused) MaterialTheme.colorScheme.surfaceContainerLowest
                else MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .border(pillBorder, CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { runCatching { searchFocus.requestFocus() } }
            .padding(start = 18.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (state.query.isEmpty()) {
                Text(
                    text = "输入歌名、P主或关键词…",
                    style = crispTextStyle(
                        fontSizeSp = 14f,
                        lineHeightSp = 18f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = state.query,
                onValueChange = { state.query = it },
                singleLine = true,
                textStyle = crispTextStyle(
                    fontSizeSp = 14f,
                    lineHeightSp = 18f,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { state.runSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchFocus)
                    .onFocusChanged { state.searchFocused = it.isFocused }
            )
        }
        if (state.query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .desktopHandCursor()
                    .clickable {
                        state.query = ""
                        state.candidates = emptyList()
                        state.sourceSummary = emptyList()
                        state.manualSearchLinks = emptyList()
                        state.hasSearched = false
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    LucideIcons.X,
                    contentDescription = "清空",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        Surface(
            onClick = { state.runSearch() },
            enabled = !state.searching && state.query.isNotBlank(),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(38.dp).desktopHandCursor()
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (state.searching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(LucideIcons.Search, contentDescription = "搜索", modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    // Two-row uniform 28dp pill layout: Row 1 source hit counts, Row 2 scrollable external links
    if (state.sourceSummary.isNotEmpty() || state.manualSearchLinks.isNotEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (state.sourceSummary.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.sourceSummary.forEach { s ->
                        val label = SOURCE_SHORT_LABELS[s.source] ?: s.source
                        val ok = s.status == "ok"
                        NewSongPillTag(
                            text = if (ok) "$label: ${s.count} 条" else "$label: 不可用",
                            containerColor = if (ok) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHighest,
                            contentColor = if (ok) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (state.manualSearchLinks.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.manualSearchLinks.forEach { lnk ->
                        NewSongPillTag(
                            text = "打开 ${lnk.label}",
                            leadingIcon = LucideIcons.ExternalLink,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = MaterialTheme.colorScheme.primary,
                            border = YoiyaBorder.cardBorder(),
                            onClick = { openUrl(lnk.url) }
                        )
                    }
                }
            }
        }
    }

    if (state.candidates.isNotEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            state.candidates.forEach { c ->
                NewSongCandidateRow(
                    candidate = c,
                    coversDir = state.store.repository.coversDir,
                    onClick = { state.pickCandidate(c) }
                )
            }
        }
    } else if (!state.searching) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = if (isCompact) 22.dp else 30.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                LucideIcons.Music2,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f),
                modifier = Modifier.size(34.dp)
            )
            Text(
                text = if (state.hasSearched) {
                    "未找到匹配曲目，可更换关键词或切换到「手动粘贴新建」"
                } else {
                    "搜索曲名，从 iTunes · VocaDB · 网易云 · QQ音乐\n一键抓取封面与歌词"
                },
                style = crispTextStyle(
                    fontSizeSp = 12.5f,
                    lineHeightSp = 18.5f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                textAlign = TextAlign.Center
            )
            if (state.hasSearched) {
                Spacer(Modifier.height(2.dp))
                ExpressiveTonalButton(
                    text = "切换到手动粘贴新建",
                    height = 36.dp,
                    onClick = {
                        state.manualTitle = state.query.trim()
                        state.manualMode = true
                    }
                )
            }
        }
    }
}

@Composable
private fun NewSongCandidateRow(
    candidate: SongSearchCandidate,
    coversDir: File,
    onClick: () -> Unit
) {
    val subMeta = remember(candidate) {
        listOf(candidate.artist, candidate.vocalist, candidate.album)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = YoiyaBorder.cardBorder(),
        modifier = Modifier.fillMaxWidth().desktopHandCursor()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverImage(
                coverUrl = candidate.coverUrl,
                title = candidate.title,
                coversDir = coversDir,
                modifier = Modifier.size(52.dp),
                cornerRadius = 12.dp,
                placeholderFontSizeSp = 12,
                decodeSizePx = 160
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = buildString {
                        append(candidate.title)
                        if (candidate.translatedTitle.isNotBlank()) {
                            append(" / ")
                            append(candidate.translatedTitle)
                        }
                    },
                    style = crispTextStyle(fontSizeSp = 14f, lineHeightSp = 18.5f, fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (subMeta.isNotBlank()) {
                    Text(
                        text = subMeta,
                        style = crispTextStyle(
                            fontSizeSp = 12.5f,
                            lineHeightSp = 16.5f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                NewSongMicroBadge(text = SOURCE_SHORT_LABELS[candidate.source] ?: candidate.source)
                if (candidate.releaseDate.isNotBlank()) {
                    Text(
                        text = candidate.releaseDate,
                        style = crispTextStyle(
                            fontSizeSp = 10.5f,
                            lineHeightSp = 13f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun NewSongScrapeResultPane(
    state: NewSongState,
    isCompact: Boolean
) {
    val res = state.scrapeResult ?: return
    val c = res.candidate
    val openUrl = rememberExternalUrlOpener()
    val (stanzaCount, lineCount) = remember(res.blocks) { countBlocksStats(res.blocks) }

    // Song header card (pure white on gray sheet)
    ExpressiveCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        cornerRadius = 20.dp,
        elevation = 0.dp,
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CoverImage(
                coverUrl = res.localCoverUrl.ifBlank { c.coverUrl },
                title = c.title,
                coversDir = state.store.repository.coversDir,
                modifier = Modifier.size(if (isCompact) 66.dp else 72.dp),
                cornerRadius = 16.dp,
                placeholderFontSizeSp = 14,
                decodeSizePx = 240
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = c.title,
                    style = crispTextStyle(
                        fontSizeSp = if (isCompact) 16f else 17f,
                        lineHeightSp = if (isCompact) 21f else 22f,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (c.translatedTitle.isNotBlank()) {
                    Text(
                        text = c.translatedTitle,
                        style = crispTextStyle(
                            fontSizeSp = 12.5f,
                            lineHeightSp = 16.5f,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = buildString {
                        append(c.artist.ifBlank { "未知作者" })
                        if (c.vocalist.isNotBlank()) {
                            append(" · ")
                            append(c.vocalist)
                        }
                    },
                    style = crispTextStyle(
                        fontSizeSp = 12.5f,
                        lineHeightSp = 16.5f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (lineCount > 0) {
                    Spacer(Modifier.height(1.dp))
                    NewSongMicroBadge(
                        text = "已提取 $stanzaCount 段 · $lineCount 行",
                        tone = "primary"
                    )
                }
            }
        }
    }

    // Expandable Ruby lyrics preview
    NewSongRubyPreviewCard(
        blocks = res.blocks,
        stanzaCount = stanzaCount,
        lineCount = lineCount,
        expanded = state.previewExpanded,
        onToggle = { state.previewExpanded = !state.previewExpanded },
        showRuby = state.store.settings.showRuby,
        rubyFontScale = state.store.settings.rubyFontScale
    )

    // Grouped A1 source cards (20dp outer corners, 6dp inner corners, 3dp spacing)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "歌词源抓取结果",
            style = crispTextStyle(
                fontSizeSp = 12.5f,
                lineHeightSp = 16f,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.padding(start = 2.dp)
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            val total = res.scrapedSources.size
            res.scrapedSources.forEachIndexed { idx, src ->
                val shape = when {
                    total == 1 -> RoundedCornerShape(20.dp)
                    idx == 0 -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)
                    idx == total - 1 -> RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
                    else -> RoundedCornerShape(6.dp)
                }
                NewSongSourceCard(
                    snapshot = src,
                    shape = shape,
                    isSelected = src.source == res.selectedSource,
                    switching = state.switchingSourceId == src.source,
                    switchBusy = state.switchingSourceId != null,
                    onSwitchPrimary = { state.switchPrimarySource(src) },
                    onManualOpen = { url ->
                        openUrl(url)
                        if (src.status != "ok") state.manualPasteOpen = true
                    }
                )
            }
        }
    }

    // Manual paste verification helper
    NewSongManualPasteSection(state = state)
}

private fun countBlocksStats(blocks: List<LyricBlock>): Pair<Int, Int> {
    var stanzas = 0
    var lines = 0
    blocks.forEach { b ->
        when (b) {
            is LyricBlock.StanzaBlock -> {
                stanzas++
                lines += b.stanza.lines.size
            }
            is LyricBlock.SectionBlock -> b.stanzas.forEach {
                stanzas++
                lines += it.lines.size
            }
        }
    }
    return stanzas to lines
}

private fun flattenPreviewLines(blocks: List<LyricBlock>): List<LyricLine?> {
    val out = mutableListOf<LyricLine?>()
    fun pushStanza(s: LyricStanza) {
        if (s.lines.isEmpty()) return
        if (out.isNotEmpty() && out.last() != null) out.add(null)
        out.addAll(s.lines)
    }
    blocks.forEach { b ->
        when (b) {
            is LyricBlock.StanzaBlock -> pushStanza(b.stanza)
            is LyricBlock.SectionBlock -> b.stanzas.forEach(::pushStanza)
        }
    }
    return out
}

@Composable
private fun NewSongRubyPreviewCard(
    blocks: List<LyricBlock>,
    stanzaCount: Int,
    lineCount: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    showRuby: Boolean,
    rubyFontScale: Float
) {
    val allLines = remember(blocks) { flattenPreviewLines(blocks) }
    val nonNullLines = remember(allLines) { allLines.filterNotNull() }

    if (lineCount == 0) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.28f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        LucideIcons.AlertCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Text(
                    text = "自动源暂未抓到歌词，可点击下方「手动打开」复制并粘贴提取，或直接创建空白项目。",
                    style = crispTextStyle(
                        fontSizeSp = 12.5f,
                        lineHeightSp = 17.5f,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                )
            }
        }
        return
    }

    ExpressiveCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        cornerRadius = 20.dp,
        elevation = 0.dp,
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .desktopHandCursor()
                .clickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    LucideIcons.FileText,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "歌词预览（$stanzaCount 段 · $lineCount 行）",
                    style = crispTextStyle(fontSizeSp = 14f, lineHeightSp = 18f, fontWeight = FontWeight.SemiBold)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = if (expanded) "收起" else "展开全文",
                    style = crispTextStyle(
                        fontSizeSp = 12.5f,
                        lineHeightSp = 16f,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                )
                Icon(
                    imageVector = if (expanded) LucideIcons.ChevronUp else LucideIcons.ChevronDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                allLines.forEach { line ->
                    if (line == null) {
                        Spacer(Modifier.height(6.dp))
                    } else {
                        RubyText(
                            segments = line.segments,
                            showRuby = showRuby,
                            rubyFontScale = rubyFontScale,
                            baseFontSizeSp = 14.5f
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                nonNullLines.take(4).forEach { line ->
                    RubyText(
                        segments = line.segments,
                        showRuby = showRuby,
                        rubyFontScale = rubyFontScale,
                        baseFontSizeSp = 14.5f
                    )
                }
                if (nonNullLines.size > 4) {
                    Text(
                        text = "…还有 ${nonNullLines.size - 4} 行，点击上方「展开全文」查看",
                        style = crispTextStyle(
                            fontSizeSp = 11.5f,
                            lineHeightSp = 15f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewSongSourceCard(
    snapshot: ScrapedSourceSnapshot,
    shape: RoundedCornerShape,
    isSelected: Boolean,
    switching: Boolean,
    switchBusy: Boolean,
    onSwitchPrimary: () -> Unit,
    onManualOpen: (String) -> Unit
) {
    val isOk = snapshot.status == "ok" && snapshot.lineCount > 0
    val isManual = snapshot.status == "needs_manual"
    val linkUrl = snapshot.manualUrl ?: snapshot.url
    val showLink = !linkUrl.isNullOrBlank()
    val showSwitch = isOk && !isSelected
    val hasActions = showLink || showSwitch
    val hasBadges = isSelected || snapshot.hasRuby || isManual
    val topPad = if (hasActions) 9.dp else 13.dp
    val bottomPad = if (hasBadges) 12.dp else 13.dp

    val bg = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val border = if (isSelected) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
    } else null
    val iconColor = when {
        isOk -> Color(0xFF2E7D32)
        isManual -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = bg,
        border = border
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = topPad, bottom = bottomPad),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Fixed 20dp leading slot pinned to Line 1 so icon never floats between wrapped lines
            Box(
                modifier = Modifier
                    .padding(top = if (hasActions) 4.dp else 0.dp)
                    .size(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isOk) LucideIcons.CheckCircle2 else LucideIcons.AlertCircle,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(17.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                // Line 1: title + ALL action buttons right-aligned along one uniform edge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = snapshot.label,
                        style = crispTextStyle(
                            fontSizeSp = 14f,
                            lineHeightSp = 19f,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (showSwitch && showLink) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DesktopTooltip("打开原网页") {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = YoiyaBorder.cardBorder(),
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .desktopHandCursor()
                                        .clickable { onManualOpen(linkUrl!!) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = LucideIcons.ExternalLink,
                                            contentDescription = "打开原网页",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                            NewSongPillTag(
                                text = if (switching) "切换中…" else "设为主源",
                                containerColor = if (switchBusy) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                else MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = if (switchBusy) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                else MaterialTheme.colorScheme.onSecondaryContainer,
                                onClick = if (!switchBusy) onSwitchPrimary else null
                            )
                        }
                    } else if (showSwitch) {
                        NewSongPillTag(
                            text = if (switching) "切换中…" else "设为主源",
                            containerColor = if (switchBusy) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (switchBusy) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            else MaterialTheme.colorScheme.onSecondaryContainer,
                            onClick = if (!switchBusy) onSwitchPrimary else null
                        )
                    } else if (showLink) {
                        if (isOk) {
                            NewSongPillTag(
                                text = "原网页",
                                leadingIcon = LucideIcons.ExternalLink,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                contentColor = MaterialTheme.colorScheme.primary,
                                border = YoiyaBorder.cardBorder(),
                                onClick = { onManualOpen(linkUrl!!) }
                            )
                        } else {
                            NewSongPillTag(
                                text = "手动打开",
                                leadingIcon = LucideIcons.ExternalLink,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                onClick = { onManualOpen(linkUrl!!) }
                            )
                        }
                    }
                }

                // Exact calibrated gap compensating for 28dp pill slack (4.5dp + 3dp = 7.5dp)
                Spacer(Modifier.height(if (hasActions) 3.dp else 7.dp))

                // Line 2: compact inline status text + badges centered on the same line (wraps gracefully on long errors)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = if (isOk) "抓取成功 · ${snapshot.lineCount} 行" else (snapshot.message ?: "无结果"),
                        style = crispTextStyle(
                            fontSizeSp = 12.5f,
                            lineHeightSp = 17f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (isSelected) NewSongMicroBadge("已选为主源", tone = "primary", modifier = Modifier.align(Alignment.CenterVertically))
                    if (snapshot.hasRuby) NewSongMicroBadge("含 Ruby 标音", tone = "tertiary", modifier = Modifier.align(Alignment.CenterVertically))
                    if (isManual) NewSongMicroBadge("需手动验证", tone = "tertiary", modifier = Modifier.align(Alignment.CenterVertically))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewSongManualPasteSection(state: NewSongState) {
    val clipboard = LocalClipboardManager.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ExpressiveOutlinedButton(
            text = if (state.manualPasteOpen) "收起手动粘贴面板" else "手动验证后粘贴歌词 / Ruby HTML",
            icon = LucideIcons.ClipboardPaste,
            height = 36.dp,
            onClick = { state.manualPasteOpen = !state.manualPasteOpen }
        )

        AnimatedVisibility(
            visible = state.manualPasteOpen,
            enter = YoiyaMotion.collapseEnter(),
            exit = YoiyaMotion.collapseExit()
        ) {
            ExpressiveCard(
                modifier = Modifier.fillMaxWidth(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                cornerRadius = 18.dp,
                elevation = 0.dp,
                contentPadding = 14.dp
            ) {
                Text(
                    text = "在浏览器完成验证后，复制歌词正文或含 <ruby> / UtaTen .ruby 的 HTML，亦支持 漢字(かんじ) / 漢字《かんじ》，粘贴后自动提取标音并补全本地 Ruby。",
                    style = crispTextStyle(
                        fontSizeSp = 12.5f,
                        lineHeightSp = 17.5f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                Spacer(Modifier.height(10.dp))
                MultilineLyricsField(
                    value = state.manualPasteText,
                    onValueChange = { state.manualPasteText = it },
                    placeholder = "在此粘贴验证后的歌词或 HTML…",
                    minHeightDp = 110,
                    maxHeightDp = 220,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExpressiveTonalButton(
                        text = "读剪贴板并提取",
                        icon = LucideIcons.ClipboardPaste,
                        height = 36.dp,
                        enabled = !state.manualParsing,
                        onClick = {
                            val clip = clipboard.getText()?.text.orEmpty()
                            if (clip.isBlank()) {
                                state.store.notify("剪贴板为空")
                            } else {
                                state.manualPasteText = clip
                                state.applyManualPaste(clip)
                            }
                        }
                    )
                    ExpressiveFilledButton(
                        text = if (state.manualParsing) "提取中…" else "提取并设为主源",
                        icon = if (state.manualParsing) null else LucideIcons.Sparkles,
                        height = 36.dp,
                        enabled = !state.manualParsing && state.manualPasteText.isNotBlank(),
                        onClick = { state.applyManualPaste() }
                    )
                }
            }
        }
    }
}

@Composable
private fun NewSongInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    val fieldFocus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (focused) MaterialTheme.colorScheme.surfaceContainerLowest else containerColor
            )
            .border(
                border = if (focused) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                else YoiyaBorder.cardBorder(),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { runCatching { fieldFocus.requestFocus() } }
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = crispTextStyle(
                        fontSizeSp = 14f,
                        lineHeightSp = 18f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = crispTextStyle(
                    fontSizeSp = 14f,
                    lineHeightSp = 18f,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fieldFocus)
                    .onFocusChanged { focused = it.isFocused }
            )
        }
        if (value.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .desktopHandCursor()
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LucideIcons.X,
                    contentDescription = "清空",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun NewSongManualCreatePane(
    state: NewSongState,
    isCompact: Boolean
) {
    val clipboard = LocalClipboardManager.current
    val pickImage = rememberCompressedImagePicker(maxSizePx = 600, jpegQuality = 85) { dataUrl ->
        if (dataUrl != null) {
            state.manualCoverUrl = dataUrl
            state.store.notify("已载入本地封面图片")
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        NewSongInputField(
            value = state.manualTitle,
            onValueChange = { state.manualTitle = it },
            placeholder = "歌名（必填）",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
        NewSongInputField(
            value = state.manualArtist,
            onValueChange = { state.manualArtist = it },
            placeholder = "作者 / P主（可选）",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )

        // Collapsible optional metadata card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = YoiyaBorder.cardBorder()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .desktopHandCursor()
                        .clickable { state.manualMoreExpanded = !state.manualMoreExpanded }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "更多信息（译名 / 歌姬 / 专辑 / 封面）",
                        style = crispTextStyle(
                            fontSizeSp = 12.5f,
                            lineHeightSp = 16.5f,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    Icon(
                        imageVector = if (state.manualMoreExpanded) LucideIcons.ChevronUp else LucideIcons.ChevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(
                    visible = state.manualMoreExpanded,
                    enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                    exit = shrinkVertically(tween(150)) + fadeOut(tween(120))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val fieldBg = MaterialTheme.colorScheme.surfaceContainerHigh
                        if (!isCompact) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                NewSongInputField(
                                    value = state.manualTranslatedTitle,
                                    onValueChange = { state.manualTranslatedTitle = it },
                                    placeholder = "中文译名",
                                    containerColor = fieldBg,
                                    modifier = Modifier.weight(1f)
                                )
                                NewSongInputField(
                                    value = state.manualVocalist,
                                    onValueChange = { state.manualVocalist = it },
                                    placeholder = "演唱 / 歌姬",
                                    containerColor = fieldBg,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            NewSongInputField(
                                value = state.manualTranslatedTitle,
                                onValueChange = { state.manualTranslatedTitle = it },
                                placeholder = "中文译名",
                                containerColor = fieldBg
                            )
                            NewSongInputField(
                                value = state.manualVocalist,
                                onValueChange = { state.manualVocalist = it },
                                placeholder = "演唱 / 歌姬",
                                containerColor = fieldBg
                            )
                        }
                        NewSongInputField(
                            value = state.manualAlbum,
                            onValueChange = { state.manualAlbum = it },
                            placeholder = "专辑",
                            containerColor = fieldBg
                        )

                        // Balanced cover row: 68dp preview + title/buttons, full-width URL field below
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                CoverImage(
                                    coverUrl = state.manualCoverUrl,
                                    title = state.manualTitle.ifBlank { "♪" },
                                    coversDir = state.store.repository.coversDir,
                                    modifier = Modifier.size(68.dp),
                                    cornerRadius = 16.dp,
                                    placeholderFontSizeSp = 14,
                                    decodeSizePx = 180
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "封面图片",
                                        style = crispTextStyle(
                                            fontSizeSp = 12.5f,
                                            lineHeightSp = 16f,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        ExpressiveTonalButton(
                                            text = "选择本地图片",
                                            icon = LucideIcons.ImagePlus,
                                            height = 36.dp,
                                            onClick = pickImage
                                        )
                                        if (state.manualCoverUrl.isNotBlank()) {
                                            ExpressiveOutlinedButton(
                                                text = "清空",
                                                height = 36.dp,
                                                onClick = { state.manualCoverUrl = "" }
                                            )
                                        }
                                    }
                                }
                            }
                            NewSongInputField(
                                value = state.manualCoverUrl,
                                onValueChange = { state.manualCoverUrl = it },
                                placeholder = "或填入封面链接 (URL)",
                                containerColor = fieldBg
                            )
                        }
                    }
                }
            }
        }

        // Lyrics input area
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "歌词正文（可留空稍后编辑）",
                style = crispTextStyle(
                    fontSizeSp = 12.5f,
                    lineHeightSp = 16f,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.padding(start = 2.dp)
            )
            NewSongPillTag(
                text = "粘贴剪贴板",
                leadingIcon = LucideIcons.ClipboardPaste,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = {
                    val clip = clipboard.getText()?.text.orEmpty()
                    if (clip.isBlank()) {
                        state.store.notify("剪贴板为空")
                    } else {
                        state.manualLyrics = clip
                    }
                }
            )
        }
        MultilineLyricsField(
            value = state.manualLyrics,
            onValueChange = { state.manualLyrics = it },
            placeholder = "粘贴日文歌词（空行自动分段；纯文本自动注音，亦支持 <ruby> / UtaTen .ruby / 漢字(かんじ) / 漢字《かんじ》）",
            minHeightDp = if (isCompact) 140 else 180,
            maxHeightDp = if (isCompact) 260 else 320,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        )
    }
}

@Composable
private fun MultilineLyricsField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    minHeightDp: Int,
    maxHeightDp: Int,
    containerColor: Color
) {
    val fieldFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    var focused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = minHeightDp.dp, max = maxHeightDp.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (focused) MaterialTheme.colorScheme.surfaceContainerLowest else containerColor
            )
            .border(
                border = if (focused) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                else YoiyaBorder.cardBorder(),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { runCatching { fieldFocus.requestFocus() } }
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = crispTextStyle(
                    fontSizeSp = 13.5f,
                    lineHeightSp = 20f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
                )
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = crispTextStyle(
                fontSizeSp = 14f,
                lineHeightSp = 21f,
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = (minHeightDp - 24).dp)
                .verticalScroll(scroll)
                .focusRequester(fieldFocus)
                .onFocusChanged { focused = it.isFocused }
        )
    }
}
