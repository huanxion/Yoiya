package com.yoiya.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.app.model.EditorToolbarItemConfig
import com.yoiya.app.model.LyricBlock
import com.yoiya.app.model.LyricLine
import com.yoiya.app.model.LyricStanza
import com.yoiya.app.model.RubySegment
import com.yoiya.app.model.ScrapedSourceSnapshot
import com.yoiya.app.model.SongProject
import com.yoiya.app.model.TextSpan
import com.yoiya.ui.components.CoverImage
import com.yoiya.ui.components.ExpressiveDropdownMenu
import com.yoiya.ui.components.ExpressiveFilledButton
import com.yoiya.ui.components.ExpressiveMenuRow
import com.yoiya.ui.components.ExpressiveOutlinedButton
import com.yoiya.ui.components.ExpressiveSlideEasing
import com.yoiya.ui.components.ExpressiveTonalButton
import com.yoiya.ui.components.RubyText
import com.yoiya.ui.components.ai.AiDrawerTarget
import com.yoiya.ui.components.ai.AiFloatingCardOverlay
import com.yoiya.ui.components.ai.AiSidePanel
import com.yoiya.ui.components.dict.DictionaryPopupOverlay
import com.yoiya.ui.components.editor.DeepLDialog
import com.yoiya.ui.components.editor.DeepLTargetData
import com.yoiya.ui.components.editor.DeleteSectionConfirmDialog
import com.yoiya.ui.components.editor.DeleteStanzaConfirmDialog
import com.yoiya.ui.components.editor.DesktopPairedColumnsLayout
import com.yoiya.ui.components.editor.EditLineTextDialog
import com.yoiya.ui.components.editor.EditorLazyRow
import com.yoiya.ui.components.editor.ExportLyricsDialog
import com.yoiya.ui.components.editor.FullSongDeepLDialog
import com.yoiya.ui.components.editor.GroupIntoSectionDialog
import com.yoiya.ui.components.editor.LongPressMenuDialog
import com.yoiya.ui.components.editor.PasteAlignTranslationDialog
import com.yoiya.ui.components.editor.ReAnnotateConfirmDialog
import com.yoiya.ui.components.editor.RubySegmentEditDialog
import com.yoiya.ui.components.editor.ScrapedSourcesDialog
import com.yoiya.ui.components.editor.SectionCapSlice
import com.yoiya.ui.components.editor.SectionSliceWrapper
import com.yoiya.ui.components.editor.SliceEdge
import com.yoiya.ui.components.editor.StanzaDraftLine
import com.yoiya.ui.components.editor.StanzaSliceFrame
import com.yoiya.ui.components.editor.buildEditorLazyRows
import com.yoiya.ui.components.editor.findRowIndexForBlock
import com.yoiya.ui.components.editor.findRowIndexForLine
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.DesktopVerticalScrollbar
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.platform.rememberLxgwFontFamily
import com.yoiya.ui.state.ActiveEditorTarget
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.EditorActions
import com.yoiya.ui.theme.LocalMobileDockMetrics
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaLineStyles
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.theme.YoiyaRadius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private fun genLocalId(prefix: String): String =
    "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(8)}"

private data class RubyEditorTarget(
    val blockId: String,
    val stanzaId: String,
    val lineId: String,
    val segIndex: Int,
    val text: String,
    val ruby: String
)

private data class EditLineTarget(
    val blockId: String,
    val stanzaId: String,
    val lineId: String,
    val value: String
)

private data class DeleteStanzaTarget(
    val blockId: String,
    val stanzaId: String,
    val title: String
)

private data class ReAnnotateTarget(
    val blockId: String,
    val stanza: LyricStanza
)

private data class PasteAlignTarget(
    val title: String,
    val lines: List<LyricLine>
)

private val AUTO_STANZA_TITLE_REGEX = Regex("^段落\\s*\\d*$")

private fun renumberStanzas(blocks: List<LyricBlock>): List<LyricBlock> {
    var counter = 1
    return blocks.map { b ->
        when (b) {
            is LyricBlock.StanzaBlock -> {
                val t = b.stanza.title.trim()
                if (t.isEmpty() || t == "新段落" || AUTO_STANZA_TITLE_REGEX.matches(t)) {
                    b.copy(stanza = b.stanza.copy(title = "段落 ${counter++}"))
                } else {
                    counter++
                    b
                }
            }
            is LyricBlock.SectionBlock -> b
        }
    }
}

private fun findLine(
    blocks: List<LyricBlock>?,
    blockId: String,
    stanzaId: String,
    lineId: String
): LyricLine? {
    val blk = blocks?.firstOrNull { it.id == blockId } ?: return null
    return when (blk) {
        is LyricBlock.StanzaBlock -> if (blk.stanza.id == stanzaId) blk.stanza.lines.firstOrNull { it.id == lineId } else null
        is LyricBlock.SectionBlock -> blk.stanzas.firstOrNull { it.id == stanzaId }?.lines?.firstOrNull { it.id == lineId }
    }
}

private fun extractLineRubySpans(
    project: SongProject?,
    lineId: String?
): List<com.yoiya.app.dict.RubyReadingSpan> {
    if (lineId == null) return emptyList()
    val foundLine = project?.blocks?.firstNotNullOfOrNull { blk ->
        when (blk) {
            is LyricBlock.StanzaBlock -> blk.stanza.lines.firstOrNull { it.id == lineId }
            is LyricBlock.SectionBlock -> blk.stanzas.firstNotNullOfOrNull { st ->
                st.lines.firstOrNull { it.id == lineId }
            }
        }
    } ?: return emptyList()
    val spans = mutableListOf<com.yoiya.app.dict.RubyReadingSpan>()
    var cursor = 0
    for (seg in foundLine.segments) {
        val segLen = seg.text.length
        val rb = seg.ruby
        if (!rb.isNullOrBlank() && segLen > 0) {
            spans.add(com.yoiya.app.dict.RubyReadingSpan(cursor, cursor + segLen, rb))
        }
        cursor += segLen
    }
    return spans
}

private data class EditorLineLoc(
    val blockId: String,
    val stanzaId: String,
    val blockIdx: Int,
    val line: LyricLine,
    val isCollapsed: Boolean
)

private data class LongPressMenuTarget(
    val label: String,
    val text: String,
    val onAskAi: () -> Unit,
    val onDeepL: () -> Unit,
    val onLookup: () -> Unit,
    val onEditRuby: (() -> Unit)? = null,
    val onCopy: () -> Unit
)

@androidx.compose.runtime.Stable
private class EditorScreenState(initialProject: SongProject?) {
    var project by mutableStateOf(initialProject)
    var loading by mutableStateOf(initialProject == null)
    var saving by mutableStateOf(false)
    var dirty by mutableStateOf(false)
    var enrichingCover by mutableStateOf(false)

    val undoStack = ArrayDeque<List<LyricBlock>>()
    val redoStack = ArrayDeque<List<LyricBlock>>()
    var lastUndoKey by mutableStateOf("")
    var lastUndoTs by mutableStateOf(0L)
    var undoCount by mutableIntStateOf(0)

    var rubyEditMode by mutableStateOf(false)
    var rubyEditorTarget by mutableStateOf<RubyEditorTarget?>(null)
    var editLineTarget by mutableStateOf<EditLineTarget?>(null)
    var editLineSaving by mutableStateOf(false)

    var editingStanzaKey by mutableStateOf<String?>(null)
    var stanzaEditDraft by mutableStateOf<List<StanzaDraftLine>>(emptyList())
    var stanzaSavingEdit by mutableStateOf(false)

    var deleteStanzaTarget by mutableStateOf<DeleteStanzaTarget?>(null)
    var reAnnotateTarget by mutableStateOf<ReAnnotateTarget?>(null)
    var groupSectionAnchorBlockId by mutableStateOf<String?>(null)
    var deleteSectionTarget by mutableStateOf<LyricBlock.SectionBlock?>(null)
    var pasteAlignTarget by mutableStateOf<PasteAlignTarget?>(null)
    var fullDeepLOpen by mutableStateOf(false)
    var exportModalOpen by mutableStateOf(false)
    var sourcesModalOpen by mutableStateOf(false)
    var longPressMenu by mutableStateOf<LongPressMenuTarget?>(null)
    var deepLTarget by mutableStateOf<DeepLTargetData?>(null)

    var dictOpen by mutableStateOf(false)
    var dictLoading by mutableStateOf(false)
    var dictResult by mutableStateOf<DictLookupPayload?>(null)
    var dictAnchorRect by mutableStateOf<Rect?>(null)
    var dictHistoryStack by mutableStateOf<List<DictLookupPayload>>(emptyList())
    var activeLookup by mutableStateOf<Pair<String, TextSpan>?>(null)

    var aiOpen by mutableStateOf(false)
    var aiTarget by mutableStateOf<AiDrawerTarget?>(null)

    var activeRubySelection by mutableStateOf<Pair<String, IntRange>?>(null)

    val zhFocusMap = mutableStateMapOf<String, FocusRequester>()
    fun focusRequesterFor(lineId: String): FocusRequester =
        zhFocusMap.getOrPut(lineId) { FocusRequester() }
    var pendingZhFocusLineId by mutableStateOf<String?>(null)
    var activeTranslationLineId by mutableStateOf<String?>(null)
    var deferredAutoFocusLineId by mutableStateOf<String?>(null)
    var suppressAutoFocusBringIntoView by mutableStateOf(false)
    var lastEditedLineId by mutableStateOf("")
    var lastVisibleBlockIndex by mutableIntStateOf(0)
    var restoredPositionForProject by mutableStateOf(false)
    var initialScrollBlock by mutableIntStateOf(0)
    var initialScrollOffset by mutableIntStateOf(0)
    var initialPositionReady by mutableStateOf(false)
    var activeListState by mutableStateOf<androidx.compose.foundation.lazy.LazyListState?>(null)
    var activeRows by mutableStateOf<List<EditorLazyRow>>(emptyList())
    var jumpHighlightLineId by mutableStateOf<String?>(null)

    val draftFocusMap = mutableStateMapOf<String, FocusRequester>()
    fun draftFocusRequesterFor(lineId: String): FocusRequester =
        draftFocusMap.getOrPut(lineId) { FocusRequester() }
    var pendingDraftFocusId by mutableStateOf<String?>(null)

    var saveJob by mutableStateOf<Job?>(null)
    var collapseSaveJob by mutableStateOf<Job?>(null)
}

private fun resolveInitialScroll(
    proj: SongProject,
    highlightLineId: String?,
    autoRestore: Boolean,
    pos: com.yoiya.app.model.EditorPosition?
): Triple<Int, Int, String> {
    if (!highlightLineId.isNullOrBlank()) {
        val blockIdx = proj.blocks.indexOfFirst { blk ->
            when (blk) {
                is LyricBlock.StanzaBlock -> blk.stanza.lines.any { it.id == highlightLineId }
                is LyricBlock.SectionBlock -> blk.stanzas.any { s -> s.lines.any { it.id == highlightLineId } }
            }
        }
        return Triple(if (blockIdx >= 0) blockIdx else 0, 0, highlightLineId)
    }
    if (!autoRestore || proj.blocks.isEmpty() || pos == null) return Triple(0, 0, "")
    val lineBlockIdx = if (pos.lastLineId.isNotBlank()) {
        proj.blocks.indexOfFirst { blk ->
            when (blk) {
                is LyricBlock.StanzaBlock -> blk.stanza.lines.any { it.id == pos.lastLineId }
                is LyricBlock.SectionBlock -> blk.stanzas.any { s -> s.lines.any { it.id == pos.lastLineId } }
            }
        }
    } else -1
    val targetBlock = if (lineBlockIdx >= 0) lineBlockIdx else pos.blockIndex.coerceIn(0, proj.blocks.lastIndex)
    val targetOffset = if (targetBlock == pos.blockIndex && pos.scrollOffset > 0) pos.scrollOffset else 0
    return Triple(targetBlock, targetOffset, pos.lastLineId)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EditorScreen(
    store: AppStore,
    target: ActiveEditorTarget,
    isCompact: Boolean,
    hideHeaderCover: Boolean = false,
    deferOverlays: Boolean = false,
    deferLyricsBody: Boolean = false,
    editorSettled: Boolean = true,
    dockRevealProvider: () -> Float = { 1f },
    onHeaderCoverBounds: ((Rect) -> Unit)? = null
) {
    val state = remember(target.projectId) {
        val cachedProj = store.getCachedProject(target.projectId)
        val cachedPos = store.getCachedEditorPosition(target.projectId)
        EditorScreenState(cachedProj).apply {
            if (cachedProj != null && (cachedPos != null || !target.highlightLineId.isNullOrBlank() || !store.settings.editorAutoRestorePosition)) {
                val (blk, off, lid) = resolveInitialScroll(
                    proj = cachedProj,
                    highlightLineId = target.highlightLineId,
                    autoRestore = store.settings.editorAutoRestorePosition,
                    pos = cachedPos
                )
                initialScrollBlock = blk
                lastVisibleBlockIndex = blk
                initialScrollOffset = off
                if (lid.isNotBlank() && target.highlightLineId.isNullOrBlank()) {
                    lastEditedLineId = lid
                    if (!isCompact) deferredAutoFocusLineId = lid
                }
                restoredPositionForProject = true
                initialPositionReady = true
            }
        }
    }
    state.EditorScreenContent(
        store = store,
        target = target,
        isCompact = isCompact,
        hideHeaderCover = hideHeaderCover,
        deferOverlays = deferOverlays,
        deferLyricsBody = deferLyricsBody,
        editorSettled = editorSettled,
        dockRevealProvider = dockRevealProvider,
        onHeaderCoverBounds = onHeaderCoverBounds
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorScreenState.EditorScreenContent(
    store: AppStore,
    target: ActiveEditorTarget,
    isCompact: Boolean,
    hideHeaderCover: Boolean = false,
    deferOverlays: Boolean = false,
    deferLyricsBody: Boolean = false,
    editorSettled: Boolean = true,
    dockRevealProvider: () -> Float = { 1f },
    onHeaderCoverBounds: ((Rect) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(jumpHighlightLineId) {
        if (jumpHighlightLineId != null) {
            delay(1600L)
            jumpHighlightLineId = null
        }
    }

    fun navigateToTranslationLine(targetLineId: String) {
        suppressAutoFocusBringIntoView = false
        activeTranslationLineId = targetLineId
        val rowIdx = findRowIndexForLine(activeRows, targetLineId)
        val focusedNow = try {
            focusRequesterFor(targetLineId).requestFocus()
            true
        } catch (_: Throwable) {
            false
        }
        val listState = activeListState
        if (focusedNow) {
            pendingZhFocusLineId = null
            return
        }
        pendingZhFocusLineId = targetLineId
        if (listState != null && rowIdx >= 0) {
            scope.launch {
                listState.animateScrollToItem(rowIdx, 0)
            }
        }
    }
    LaunchedEffect(pendingDraftFocusId, editingStanzaKey) {
        val fid = pendingDraftFocusId ?: return@LaunchedEffect
        if (editingStanzaKey != null) {
            delay(16L)
            try {
                draftFocusMap[fid]?.requestFocus()
            } catch (_: Throwable) {
            }
        }
        pendingDraftFocusId = null
    }

    val latestProject by rememberUpdatedState(project)
    val latestDirty by rememberUpdatedState(dirty)

    // Initial project load (reuse LRU cache without redundant DB overwrite during animation) + pre-resolve scroll position
    LaunchedEffect(target.projectId) {
        try {
            val loadedProj = if (project != null) {
                project!!
            } else {
                loading = true
                val loaded = withContext(Dispatchers.IO) {
                    store.repository.getProject(target.projectId)
                }
                if (loaded == null) {
                    store.invalidateCachedProject(target.projectId)
                    store.notify("未找到该歌曲项目")
                    store.closeEditorImmediate()
                    return@LaunchedEffect
                }
                project = loaded
                store.cacheProject(loaded)
                store.updateActiveProjectSummary(loaded)
                dirty = false
                loaded
            }
            loading = false

            if (!restoredPositionForProject) {
                val hl = target.highlightLineId
                if (!hl.isNullOrBlank()) {
                    val (blk, off, _) = resolveInitialScroll(
                        proj = loadedProj,
                        highlightLineId = hl,
                        autoRestore = store.settings.editorAutoRestorePosition,
                        pos = null
                    )
                    initialScrollBlock = blk
                    initialScrollOffset = off
                } else if (store.settings.editorAutoRestorePosition && loadedProj.blocks.isNotEmpty()) {
                    val pos = store.getCachedEditorPosition(target.projectId)
                        ?: withContext(Dispatchers.IO) {
                            runCatching { store.repository.getEditorPosition(target.projectId) }.getOrNull()
                        }?.also { store.cacheEditorPosition(it) }
                    if (pos != null) {
                        val (blk, off, lid) = resolveInitialScroll(
                            proj = loadedProj,
                            highlightLineId = null,
                            autoRestore = true,
                            pos = pos
                        )
                        initialScrollBlock = blk
                        initialScrollOffset = off
                        if (lid.isNotBlank()) {
                            lastEditedLineId = lid
                            // On mobile, avoid auto-focusing so soft keyboard does not pop up unexpectedly.
                            if (!isCompact) {
                                deferredAutoFocusLineId = lid
                            }
                        }
                    }
                }
                restoredPositionForProject = true
            }
            initialPositionReady = true
        } catch (err: Throwable) {
            store.notify("加载失败：${err.message ?: err}")
            if (project == null) store.closeEditorImmediate()
        } finally {
            loading = false
        }
    }

    // Desktop: restore cursor focus only after card expansion settles, suppressing redundant BringIntoView drift
    LaunchedEffect(editorSettled, deferredAutoFocusLineId, initialPositionReady) {
        val fid = deferredAutoFocusLineId ?: return@LaunchedEffect
        if (!isCompact && editorSettled && initialPositionReady) {
            suppressAutoFocusBringIntoView = true
            activeTranslationLineId = fid
            pendingZhFocusLineId = fid
            deferredAutoFocusLineId = null
            delay(300L)
            suppressAutoFocusBringIntoView = false
        }
    }

    // Handle highlightLineId changes while editor is already mounted
    LaunchedEffect(target.projectId, target.highlightLineId, initialPositionReady, activeRows.size) {
        val hl = target.highlightLineId
        val listState = activeListState ?: return@LaunchedEffect
        if (!initialPositionReady || hl.isNullOrBlank()) return@LaunchedEffect
        val rowIdx = findRowIndexForLine(activeRows, hl)
        if (rowIdx >= 0) {
            listState.animateScrollToItem(rowIdx, 0)
        } else {
            val proj = project ?: return@LaunchedEffect
            val blockIdx = proj.blocks.indexOfFirst { blk ->
                when (blk) {
                    is LyricBlock.StanzaBlock -> blk.stanza.lines.any { it.id == hl }
                    is LyricBlock.SectionBlock -> blk.stanzas.any { s -> s.lines.any { it.id == hl } }
                }
            }
            if (blockIdx >= 0) {
                val fallbackRow = findRowIndexForBlock(activeRows, blockIdx)
                listState.animateScrollToItem(fallbackRow, 0)
            }
        }
    }

    // Flush latest editor position on leaving editor screen
    DisposableEffect(target.projectId) {
        onDispose {
            if (restoredPositionForProject) {
                val ls = activeListState
                val curBlock = lastVisibleBlockIndex.coerceAtLeast(0)
                store.saveEditorPositionAsync(
                    projectId = target.projectId,
                    lastLineId = lastEditedLineId,
                    blockIndex = curBlock,
                    scrollOffset = ls?.firstVisibleItemScrollOffset ?: initialScrollOffset
                )
            }
        }
    }

    suspend fun persistNow(proj: SongProject, silent: Boolean) {
        collapseSaveJob?.cancel()
        collapseSaveJob = null
        saving = true
        try {
            val saved = store.repository.saveProject(proj)
            // Keep newer in-memory edits if user typed while saving
            if (project?.blocks == proj.blocks) {
                project = saved
                dirty = false
            }
            store.updateActiveProjectSummary(saved)
            store.markProjectsRefreshDeferred(notifyBridge = true)
            if (store.editorTarget == null && !store.editorClosingAnimating) {
                store.flushDeferredProjectsRefresh()
            }
            if (!silent) store.notify("已保存")
        } catch (err: Throwable) {
            if (!silent) store.notify("保存失败：${err.message ?: err}")
        } finally {
            saving = false
        }
    }

    fun flushPendingSaveSync() {
        saveJob?.cancel()
        saveJob = null
        val snap = latestProject ?: return
        if (!latestDirty) return
        scope.launch(NonCancellable) {
            persistNow(snap, silent = true)
        }
    }

    fun flushAndClose() {
        saveJob?.cancel()
        saveJob = null
        val snap = latestProject
        val needsSave = snap != null && latestDirty
        // Immediately trigger return animation; Home order stays frozen until close animation finishes
        store.closeEditorImmediate()
        if (needsSave) {
            scope.launch(NonCancellable) {
                persistNow(snap, silent = true)
            }
        }
    }

    fun mutateProject(
        skipUndo: Boolean = false,
        undoGroupKey: String = "",
        clearRedo: Boolean = true,
        updater: (SongProject) -> SongProject
    ) {
        val prev = project ?: return
        if (!skipUndo) {
            val now = System.currentTimeMillis()
            val shouldCoalesce = undoGroupKey.isNotEmpty() &&
                lastUndoKey == undoGroupKey &&
                now - lastUndoTs < 1500L
            if (!shouldCoalesce) {
                undoStack.addLast(prev.blocks)
                while (undoStack.size > 40) undoStack.removeFirst()
                undoCount = undoStack.size
            }
            lastUndoKey = undoGroupKey
            lastUndoTs = now
            if (clearRedo) redoStack.clear()
        }
        val next = updater(prev)
        project = next
        dirty = true
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(900L)
            val current = project
            if (current != null && dirty) {
                persistNow(current, silent = true)
            }
        }
    }

    fun toggleCollapseSilently(updater: (SongProject) -> SongProject) {
        val prev = project ?: return
        val next = updater(prev)
        project = next
        if (dirty) return // Existing dirty edit will persist everything together
        collapseSaveJob?.cancel()
        collapseSaveJob = scope.launch {
            delay(600L)
            val snap = project ?: return@launch
            if (dirty) return@launch
            runCatching {
                val saved = store.repository.saveProject(snap)
                store.cacheProject(saved)
            }
        }
    }

    fun handleUndo() {
        val prevBlocks = undoStack.removeLastOrNull()
        if (prevBlocks == null) {
            store.notify("没有可撤回的操作")
            return
        }
        val current = project ?: return
        redoStack.addLast(current.blocks)
        while (redoStack.size > 40) redoStack.removeFirst()
        lastUndoKey = ""
        lastUndoTs = 0L
        undoCount = undoStack.size
        editingStanzaKey = null
        stanzaEditDraft = emptyList()
        mutateProject(skipUndo = true, clearRedo = false) { it.copy(blocks = prevBlocks) }
        store.notify("已撤回上一步操作")
    }

    fun handleRedo() {
        val nextBlocks = redoStack.removeLastOrNull()
        if (nextBlocks == null) {
            store.notify("没有可重做的操作")
            return
        }
        val current = project ?: return
        undoStack.addLast(current.blocks)
        while (undoStack.size > 40) undoStack.removeFirst()
        lastUndoKey = ""
        lastUndoTs = 0L
        undoCount = undoStack.size
        editingStanzaKey = null
        stanzaEditDraft = emptyList()
        mutateProject(skipUndo = true, clearRedo = false) { it.copy(blocks = nextBlocks) }
        store.notify("已重做")
    }

    fun copyActiveRubySelection(): Boolean {
        val (lineId, range) = activeRubySelection ?: return false
        val proj = project ?: return false
        var text: String? = null
        fun findLine(lines: List<LyricLine>) {
            val l = lines.firstOrNull { it.id == lineId } ?: return
            val full = l.plainText
            val s = range.first.coerceIn(0, full.length)
            val e = (range.last + 1).coerceIn(s, full.length)
            if (e > s) text = full.substring(s, e)
        }
        proj.blocks.forEach { b ->
            when (b) {
                is LyricBlock.StanzaBlock -> findLine(b.stanza.lines)
                is LyricBlock.SectionBlock -> b.stanzas.forEach { findLine(it.lines) }
            }
        }
        val copied = text ?: return false
        clipboard.setText(AnnotatedString(copied))
        store.notify("已复制选中文字")
        return true
    }

    fun handleBack(): Boolean {
        when {
            rubyEditorTarget != null -> rubyEditorTarget = null
            editLineTarget != null -> editLineTarget = null
            deleteStanzaTarget != null -> deleteStanzaTarget = null
            reAnnotateTarget != null -> reAnnotateTarget = null
            groupSectionAnchorBlockId != null -> groupSectionAnchorBlockId = null
            deleteSectionTarget != null -> deleteSectionTarget = null
            pasteAlignTarget != null -> pasteAlignTarget = null
            fullDeepLOpen -> fullDeepLOpen = false
            longPressMenu != null -> longPressMenu = null
            deepLTarget != null -> deepLTarget = null
            exportModalOpen -> exportModalOpen = false
            sourcesModalOpen -> sourcesModalOpen = false
            dictOpen -> {
                dictOpen = false
                activeLookup = null
                dictHistoryStack = emptyList()
            }
            aiOpen -> aiOpen = false
            editingStanzaKey != null -> {
                editingStanzaKey = null
                stanzaEditDraft = emptyList()
            }
            rubyEditMode -> rubyEditMode = false
            else -> flushAndClose()
        }
        return true
    }

    val jumpNextUntranslatedRef = remember(target.projectId) { mutableStateOf<() -> Unit>({}) }

    // Bind EditorActions so MainActivity back press, Desktop shortcuts, and Tab switches can coordinate cleanly
    DisposableEffect(target.projectId) {
        val actions = EditorActions(
            handleBack = { handleBack() },
            flushPendingSave = { flushPendingSaveSync() },
            undo = { handleUndo() },
            redo = { handleRedo() },
            saveNow = {
                val snap = latestProject
                if (snap != null) {
                    saveJob?.cancel()
                    scope.launch { persistNow(snap, silent = false) }
                }
            },
            copyRubySelection = { copyActiveRubySelection() },
            jumpNextUntranslated = { jumpNextUntranslatedRef.value() }
        )
        store.editorActions = actions
        onDispose {
            if (store.editorActions === actions) {
                store.editorActions = null
            }
            flushPendingSaveSync()
        }
    }

    fun openAiAssistant(
        text: String,
        label: String,
        context: String? = null,
        anchorRect: Rect? = null,
        onApplyTranslation: ((String) -> Unit)? = null
    ) {
        val curProj = project
        aiTarget = AiDrawerTarget(
            text = text,
            label = label,
            context = context,
            anchorRect = anchorRect,
            projectId = curProj?.id.orEmpty(),
            projectTitle = curProj?.title.orEmpty(),
            onApplyTranslation = onApplyTranslation
        )
        aiOpen = true
    }

    fun applyTranslationMap(updates: Map<String, String>) {
        if (updates.isEmpty()) return
        mutateProject { prev ->
            prev.copy(
                blocks = prev.blocks.map { b ->
                    when (b) {
                        is LyricBlock.StanzaBlock -> b.copy(
                            stanza = b.stanza.copy(
                                lines = b.stanza.lines.map { l ->
                                    updates[l.id]?.let { l.copy(translation = it) } ?: l
                                }
                            )
                        )
                        is LyricBlock.SectionBlock -> b.copy(
                            stanzas = b.stanzas.map { s ->
                                s.copy(lines = s.lines.map { l ->
                                    updates[l.id]?.let { l.copy(translation = it) } ?: l
                                })
                            }
                        )
                    }
                }
            )
        }
    }

    fun groupStanzasIntoSection(selectedBlockIds: Set<String>, sectionTitle: String) {
        if (selectedBlockIds.isEmpty()) return
        mutateProject { prev ->
            val picked = prev.blocks.filterIsInstance<LyricBlock.StanzaBlock>()
                .filter { it.id in selectedBlockIds }
            if (picked.isEmpty()) return@mutateProject prev
            val firstIdx = prev.blocks.indexOfFirst { it.id == picked.first().id }
            val section = LyricBlock.SectionBlock(
                id = genLocalId("sec"),
                title = sectionTitle.trim().ifBlank { "分区" },
                collapsed = false,
                stanzas = picked.map { it.stanza }
            )
            val next = mutableListOf<LyricBlock>()
            prev.blocks.forEachIndexed { idx, b ->
                if (idx == firstIdx) next.add(section)
                if (b.id !in selectedBlockIds) next.add(b)
            }
            prev.copy(blocks = renumberStanzas(next))
        }
        groupSectionAnchorBlockId = null
        store.notify("已收入分区「$sectionTitle」（可点击撤回恢复）")
    }

    fun moveStanzaIntoAdjacentSection(blockId: String, direction: Int) {
        val proj = project ?: return
        val idx = proj.blocks.indexOfFirst { it.id == blockId }
        val src = proj.blocks.getOrNull(idx) as? LyricBlock.StanzaBlock ?: return
        val adjIdx = idx + direction
        val targetSec = proj.blocks.getOrNull(adjIdx) as? LyricBlock.SectionBlock ?: return
        mutateProject { prev ->
            val updated = prev.blocks.mapNotNull { b ->
                when {
                    b.id == blockId -> null
                    b.id == targetSec.id && b is LyricBlock.SectionBlock -> {
                        val nextStanzas = if (direction < 0) b.stanzas + src.stanza else listOf(src.stanza) + b.stanzas
                        b.copy(stanzas = nextStanzas, collapsed = false)
                    }
                    else -> b
                }
            }
            prev.copy(blocks = renumberStanzas(updated))
        }
        store.notify("已并入分区「${targetSec.title}」")
    }

    fun extractStanzaFromSection(sectionBlockId: String, stanzaId: String) {
        mutateProject { prev ->
            val next = prev.blocks.flatMap { b ->
                if (b is LyricBlock.SectionBlock && b.id == sectionBlockId) {
                    val moved = b.stanzas.firstOrNull { it.id == stanzaId } ?: return@flatMap listOf(b)
                    val remaining = b.stanzas.filter { it.id != stanzaId }
                    val extractedBlock = LyricBlock.StanzaBlock(id = genLocalId("blk"), stanza = moved)
                    if (remaining.isEmpty()) listOf(extractedBlock)
                    else listOf(b.copy(stanzas = remaining), extractedBlock)
                } else listOf(b)
            }
            prev.copy(blocks = renumberStanzas(next))
        }
        store.notify("已将段落移出分区")
    }

    fun dissolveSection(sectionBlockId: String) {
        mutateProject { prev ->
            val next = prev.blocks.flatMap { b ->
                if (b is LyricBlock.SectionBlock && b.id == sectionBlockId) {
                    b.stanzas.map { s -> LyricBlock.StanzaBlock(id = genLocalId("blk"), stanza = s) }
                } else listOf(b)
            }
            prev.copy(blocks = renumberStanzas(next))
        }
        deleteSectionTarget = null
        store.notify("已解散分区，所有段落已保留（支持撤回）")
    }

    fun deleteSectionWithContent(sectionBlockId: String) {
        mutateProject { prev ->
            prev.copy(blocks = renumberStanzas(prev.blocks.filter { it.id != sectionBlockId }))
        }
        deleteSectionTarget = null
        store.notify("已删除分区及歌词（可点击撤回恢复）")
    }

    fun updateLine(
        blockId: String,
        stanzaId: String,
        lineId: String,
        undoGroupKey: String = "",
        fn: (LyricLine) -> LyricLine
    ) {
        mutateProject(
            updater = { prev ->
                prev.copy(
                    blocks = prev.blocks.map { b ->
                        if (b.id != blockId) return@map b
                        when (b) {
                            is LyricBlock.StanzaBlock -> if (b.stanza.id == stanzaId) {
                                b.copy(stanza = b.stanza.copy(lines = b.stanza.lines.map { if (it.id == lineId) fn(it) else it }))
                            } else b
                            is LyricBlock.SectionBlock -> b.copy(
                                stanzas = b.stanzas.map { s ->
                                    if (s.id == stanzaId) s.copy(lines = s.lines.map { if (it.id == lineId) fn(it) else it })
                                    else s
                                }
                            )
                        }
                    }
                )
            },
            undoGroupKey = undoGroupKey
        )
    }

    fun updateStanza(blockId: String, stanzaId: String, fn: (LyricStanza) -> LyricStanza) {
        mutateProject(
            updater = { prev ->
                prev.copy(
                    blocks = prev.blocks.map { b ->
                        if (b.id != blockId) return@map b
                        when (b) {
                            is LyricBlock.StanzaBlock -> if (b.stanza.id == stanzaId) b.copy(stanza = fn(b.stanza)) else b
                            is LyricBlock.SectionBlock -> b.copy(
                                stanzas = b.stanzas.map { if (it.id == stanzaId) fn(it) else it }
                            )
                        }
                    }
                )
            }
        )
    }

    fun removeStanza(blockId: String, stanzaId: String) {
        mutateProject(
            updater = { prev ->
                val filtered = prev.blocks.mapNotNull { b ->
                    if (b.id != blockId) return@mapNotNull b
                    when (b) {
                        is LyricBlock.StanzaBlock -> null
                        is LyricBlock.SectionBlock -> b.copy(stanzas = b.stanzas.filter { it.id != stanzaId })
                    }
                }
                prev.copy(blocks = renumberStanzas(filtered))
            }
        )
    }

    fun addStanza(sectionBlockId: String? = null) {
        val newStz = LyricStanza(
            id = genLocalId("stz"),
            title = "新段落",
            collapsed = false,
            lines = listOf(LyricLine(id = genLocalId("ln"), segments = listOf(RubySegment("")), translation = ""))
        )
        mutateProject { prev ->
            if (sectionBlockId != null) {
                prev.copy(
                    blocks = prev.blocks.map { b ->
                        if (b is LyricBlock.SectionBlock && b.id == sectionBlockId) {
                            b.copy(stanzas = b.stanzas + newStz)
                        } else b
                    }
                )
            } else {
                prev.copy(
                    blocks = renumberStanzas(
                        prev.blocks + LyricBlock.StanzaBlock(id = genLocalId("blk"), stanza = newStz)
                    )
                )
            }
        }
    }

    fun mergeStanzaWithPrevious(blockId: String, stanzaId: String) {
        val proj = project ?: return
        val blkIdx = proj.blocks.indexOfFirst { it.id == blockId }
        if (blkIdx < 0) return
        val blk = proj.blocks[blkIdx]
        var merged = false
        mutateProject { prev ->
            val nextBlocks = when (blk) {
                is LyricBlock.StanzaBlock -> {
                    val prevBlk = prev.blocks.getOrNull(blkIdx - 1)
                    if (prevBlk is LyricBlock.StanzaBlock) {
                        merged = true
                        val mutable = prev.blocks.toMutableList()
                        val cur = mutable[blkIdx] as LyricBlock.StanzaBlock
                        mutable[blkIdx - 1] = prevBlk.copy(
                            stanza = prevBlk.stanza.copy(lines = prevBlk.stanza.lines + cur.stanza.lines, collapsed = false)
                        )
                        mutable.removeAt(blkIdx)
                        renumberStanzas(mutable)
                    } else prev.blocks
                }
                is LyricBlock.SectionBlock -> {
                    val sIdx = blk.stanzas.indexOfFirst { it.id == stanzaId }
                    if (sIdx > 0) {
                        merged = true
                        prev.blocks.map { b ->
                            if (b is LyricBlock.SectionBlock && b.id == blockId) {
                                val stzList = b.stanzas.toMutableList()
                                val prevStz = stzList[sIdx - 1]
                                val curStz = stzList[sIdx]
                                stzList[sIdx - 1] = prevStz.copy(lines = prevStz.lines + curStz.lines, collapsed = false)
                                stzList.removeAt(sIdx)
                                b.copy(stanzas = stzList)
                            } else b
                        }
                    } else prev.blocks
                }
            }
            prev.copy(blocks = nextBlocks)
        }
        if (merged) {
            if (editingStanzaKey == "$blockId::$stanzaId") {
                editingStanzaKey = null
                stanzaEditDraft = emptyList()
            }
            store.notify("已合并到上一段（可点击撤回恢复）")
        }
    }

    fun startEditStanza(blockId: String, stanza: LyricStanza) {
        if (stanza.collapsed) {
            updateStanza(blockId, stanza.id) { it.copy(collapsed = false) }
        }
        stanzaEditDraft = stanza.lines.map { l ->
            val t = l.plainText
            StanzaDraftLine(
                lineId = l.id,
                textFieldValue = TextFieldValue(text = t, selection = TextRange(t.length)),
                translation = l.translation
            )
        }
        editingStanzaKey = "$blockId::${stanza.id}"
    }

    suspend fun buildLinesFromDraft(
        draftSnap: List<StanzaDraftLine>,
        origMap: Map<String, LyricLine>
    ): Pair<List<LyricLine>, Int> {
        val changedIndices = mutableListOf<Int>()
        val changedTexts = mutableListOf<String>()
        draftSnap.forEachIndexed { idx, d ->
            val orig = origMap[d.lineId]
            val txt = d.textFieldValue.text
            if ((orig == null || orig.plainText != txt) && txt.isNotBlank()) {
                changedIndices.add(idx)
                changedTexts.add(txt)
            }
        }
        val annotatedMap = mutableMapOf<Int, List<RubySegment>>()
        if (changedTexts.isNotEmpty()) {
            val annotated = store.repository.annotateLines(changedTexts)
            changedIndices.forEachIndexed { i, draftIdx ->
                annotatedMap[draftIdx] = annotated.getOrNull(i) ?: listOf(RubySegment(draftSnap[draftIdx].textFieldValue.text))
            }
        }
        val nextLines = draftSnap.mapIndexed { idx, d ->
            val orig = origMap[d.lineId]
            val txt = d.textFieldValue.text
            if (orig != null && orig.plainText == txt) {
                orig.copy(translation = d.translation)
            } else {
                LyricLine(
                    id = if (orig != null) d.lineId else genLocalId("ln"),
                    segments = annotatedMap[idx] ?: listOf(RubySegment(txt)),
                    translation = d.translation,
                    note = orig?.note
                )
            }
        }
        return nextLines to changedTexts.size
    }

    fun saveEditStanza(blockId: String, stanza: LyricStanza) {
        if (stanzaEditDraft.isEmpty()) return
        stanzaSavingEdit = true
        val draftSnap = stanzaEditDraft
        scope.launch {
            try {
                val origMap = stanza.lines.associateBy { it.id }
                val (nextLines, changedCount) = buildLinesFromDraft(draftSnap, origMap)
                updateStanza(blockId, stanza.id) { it.copy(lines = nextLines) }
                editingStanzaKey = null
                stanzaEditDraft = emptyList()
                store.notify(if (changedCount > 0) "已更新原歌词并自动注音" else "已保存本段歌词")
            } catch (err: Throwable) {
                store.notify("保存原歌词失败：${err.message ?: err}")
            } finally {
                stanzaSavingEdit = false
            }
        }
    }

    fun saveAndSplitStanzaAt(blockId: String, stanza: LyricStanza, splitIndex: Int) {
        if (splitIndex <= 0 || splitIndex >= stanzaEditDraft.size) return
        stanzaSavingEdit = true
        val draftSnap = stanzaEditDraft
        scope.launch {
            try {
                val origMap = stanza.lines.associateBy { it.id }
                val (allLines, _) = buildLinesFromDraft(draftSnap, origMap)
                val firstLines = allLines.subList(0, splitIndex)
                val secondLines = allLines.subList(splitIndex, allLines.size)
                val newStanza = LyricStanza(
                    id = genLocalId("stz"),
                    title = "新段落",
                    collapsed = false,
                    lines = secondLines
                )
                mutateProject { prev ->
                    val nextBlocks = prev.blocks.flatMap { b ->
                        if (b.id != blockId) return@flatMap listOf(b)
                        when (b) {
                            is LyricBlock.StanzaBlock -> if (b.stanza.id == stanza.id) {
                                listOf(
                                    b.copy(stanza = b.stanza.copy(lines = firstLines)),
                                    LyricBlock.StanzaBlock(id = genLocalId("blk"), stanza = newStanza)
                                )
                            } else listOf(b)
                            is LyricBlock.SectionBlock -> listOf(
                                b.copy(
                                    stanzas = b.stanzas.flatMap { s ->
                                        if (s.id == stanza.id) listOf(s.copy(lines = firstLines), newStanza)
                                        else listOf(s)
                                    }
                                )
                            )
                        }
                    }
                    prev.copy(blocks = renumberStanzas(nextBlocks))
                }
                editingStanzaKey = null
                stanzaEditDraft = emptyList()
                store.notify("已拆分为两个段落（支持撤回）")
            } catch (err: Throwable) {
                store.notify("拆分段落失败：${err.message ?: err}")
            } finally {
                stanzaSavingEdit = false
            }
        }
    }

    fun onTriggerLookup(
        fullLine: String,
        charOffset: Int,
        anchorRect: Rect?,
        lineId: String?,
        pushToHistory: Boolean = false
    ) {
        if (lineId != null) {
            activeLookup = lineId to TextSpan(charOffset, charOffset + 1, "")
        } else if (!pushToHistory) {
            activeLookup = null
        }
        if (pushToHistory) {
            dictResult?.let { prev -> dictHistoryStack = dictHistoryStack + prev }
        } else {
            dictHistoryStack = emptyList()
            dictAnchorRect = anchorRect
        }
        dictOpen = true
        dictLoading = true
        val rubySpans = extractLineRubySpans(project, lineId)
        val isStandalone = pushToHistory || lineId == null
        scope.launch {
            try {
                val res = store.repository.lookupDictionaryFull(
                    query = fullLine,
                    offset = charOffset,
                    standaloneQuery = isStandalone,
                    rubyReadings = rubySpans
                )
                dictResult = res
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

    fun applyStanzaDeepL(blockId: String, stanzaId: String, translated: String) {
        val rows = translated.split(Regex("\\r?\\n"))
        updateStanza(blockId, stanzaId) { s ->
            s.copy(lines = s.lines.mapIndexed { idx, l ->
                val r = rows.getOrNull(idx)
                if (r != null) l.copy(translation = r.trim()) else l
            })
        }
    }

    fun reAnnotateStanza(blockId: String, stanza: LyricStanza) {
        scope.launch {
            try {
                val raw = stanza.lines.map { it.plainText }
                val annotated = store.repository.annotateLines(raw)
                updateStanza(blockId, stanza.id) { s ->
                    s.copy(lines = s.lines.mapIndexed { idx, l ->
                        l.copy(segments = annotated.getOrNull(idx) ?: l.segments)
                    })
                }
                store.notify("已重新自动注音")
            } catch (err: Throwable) {
                store.notify("注音失败：${err.message ?: err}")
            }
        }
    }

    fun enrichCurrentCover() {
        val proj = project ?: return
        if (enrichingCover) return
        enrichingCover = true
        scope.launch {
            try {
                val updated = store.repository.enrichSingleCover(proj.id)
                if (updated != null) {
                    project = updated.copy(blocks = proj.blocks)
                    store.bumpCoverRevision()
                    store.updateActiveProjectSummary(project!!)
                    store.markProjectsRefreshDeferred(notifyBridge = true)
                    if (store.editorTarget == null && !store.editorClosingAnimating) {
                        store.flushDeferredProjectsRefresh()
                    }
                    store.notify("已补全封面与作者信息")
                } else {
                    store.notify("未找到匹配的封面")
                }
            } catch (err: Throwable) {
                store.notify("补全封面失败：${err.message ?: err}")
            } finally {
                enrichingCover = false
            }
        }
    }

    val headerCoverUrl = project?.coverUrl?.takeIf { it.isNotBlank() } ?: target.projectSummary?.coverUrl.orEmpty()
    val headerTitle = project?.title ?: target.projectSummary?.title.orEmpty()
    val headerTranslatedTitle = project?.translatedTitle ?: target.projectSummary?.translatedTitle.orEmpty()
    val headerArtist = project?.artist ?: target.projectSummary?.artist.orEmpty()
    val headerVocalist = project?.vocalist ?: target.projectSummary?.vocalist.orEmpty()
    val headerKind = project?.kind ?: target.projectSummary?.kind ?: "project"
    val currentProject = project
    val settings = store.settings
    val lyricFont = if (settings.useLxgwLyricFont) rememberLxgwFontFamily() else null
    val showLabels = settings.editorToolbarShowLabels
    val useFloatingDockOnMobile = isCompact && !showLabels
    val toolbarItems = settings.editorToolbarItems.ifEmpty { EditorToolbarItemConfig.DEFAULT }

    // Ordered visible line IDs for desktop Enter-to-next-line focus navigation
    val visibleLineOrder = remember(currentProject?.blocks) {
        buildList {
            currentProject?.blocks?.forEach { b ->
                when (b) {
                    is LyricBlock.StanzaBlock -> if (!b.stanza.collapsed) b.stanza.lines.forEach { add(it.id) }
                    is LyricBlock.SectionBlock -> if (!b.collapsed) {
                        b.stanzas.forEach { s -> if (!s.collapsed) s.lines.forEach { add(it.id) } }
                    }
                }
            }
        }
    }

    fun jumpToNextUntranslated() {
        val blocks = latestProject?.blocks ?: return
        val allLines = buildList {
            blocks.forEachIndexed { idx, b ->
                when (b) {
                    is LyricBlock.StanzaBlock -> b.stanza.lines.forEach { l ->
                        if (l.plainText.isNotBlank()) {
                            add(EditorLineLoc(b.id, b.stanza.id, idx, l, b.stanza.collapsed))
                        }
                    }
                    is LyricBlock.SectionBlock -> b.stanzas.forEach { s ->
                        val collapsed = b.collapsed || s.collapsed
                        s.lines.forEach { l ->
                            if (l.plainText.isNotBlank()) {
                                add(EditorLineLoc(b.id, s.id, idx, l, collapsed))
                            }
                        }
                    }
                }
            }
        }
        val missingTotal = allLines.count { it.line.translation.isBlank() }
        if (missingTotal == 0) {
            store.notify("全部歌词已完成翻译 🎉")
            return
        }
        val anchorIdx = allLines.indexOfFirst { it.line.id == lastEditedLineId }
        val startIdx = if (anchorIdx >= 0) (anchorIdx + 1) % allLines.size else 0
        var chosen: EditorLineLoc? = null
        var chosenIdx = -1
        for (step in allLines.indices) {
            val i = (startIdx + step) % allLines.size
            if (allLines[i].line.translation.isBlank()) {
                chosen = allLines[i]
                chosenIdx = i
                break
            }
        }
        val targetEntry = chosen ?: return
        val wrapped = anchorIdx >= 0 && chosenIdx <= anchorIdx
        if (targetEntry.isCollapsed) {
            mutateProject(skipUndo = true) { prev ->
                prev.copy(
                    blocks = prev.blocks.map { b ->
                        when (b) {
                            is LyricBlock.StanzaBlock -> if (b.id == targetEntry.blockId && b.stanza.collapsed) {
                                b.copy(stanza = b.stanza.copy(collapsed = false))
                            } else b
                            is LyricBlock.SectionBlock -> if (b.id == targetEntry.blockId) {
                                b.copy(
                                    collapsed = false,
                                    stanzas = b.stanzas.map { s ->
                                        if (s.id == targetEntry.stanzaId && s.collapsed) s.copy(collapsed = false) else s
                                    }
                                )
                            } else b
                        }
                    }
                )
            }
        }
        lastEditedLineId = targetEntry.line.id
        jumpHighlightLineId = targetEntry.line.id
        if (targetEntry.isCollapsed) {
            scope.launch {
                delay(48L)
                navigateToTranslationLine(targetEntry.line.id)
            }
        } else {
            navigateToTranslationLine(targetEntry.line.id)
        }
        if (wrapped) {
            store.notify("已回到上方未译句（剩余 $missingTotal 句）")
        } else if (isCompact) {
            store.notify("剩余 $missingTotal 句未译")
        }
    }
    jumpNextUntranslatedRef.value = ::jumpToNextUntranslated

    val anyOverlayOpen = aiOpen || dictOpen || exportModalOpen || sourcesModalOpen ||
        longPressMenu != null || deepLTarget != null || deleteStanzaTarget != null ||
        reAnnotateTarget != null || rubyEditorTarget != null || editLineTarget != null ||
        groupSectionAnchorBlockId != null || deleteSectionTarget != null ||
        pasteAlignTarget != null || fullDeepLOpen

    @Composable
    fun renderToolbarButtons(inFloatingDock: Boolean) {
        val dockMetrics = LocalMobileDockMetrics.current
        val showTxt = !inFloatingDock && showLabels
        val iconSz = if (inFloatingDock) dockMetrics.editorFloatingIconSize else 15.dp
        val btnHeight = if (inFloatingDock) dockMetrics.editorFloatingBtnSize else 34.dp

        @Composable
        fun ToolbarBtn(
            icon: ImageVector,
            label: String,
            tooltip: String,
            enabled: Boolean = true,
            style: String = "outlined", // filled | tonal | outlined
            onClick: () -> Unit
        ) {
            val bg = when {
                !enabled -> Color.Transparent
                style == "filled" -> MaterialTheme.colorScheme.primary
                style == "tonal" -> MaterialTheme.colorScheme.secondaryContainer
                else -> Color.Transparent
            }
            val fg = when {
                !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.36f)
                style == "filled" -> MaterialTheme.colorScheme.onPrimary
                style == "tonal" -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.primary
            }
            val border = if (style == "outlined") {
                BorderStroke(
                    1.dp,
                    if (enabled) MaterialTheme.colorScheme.outlineVariant
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                )
            } else null

            DesktopTooltip(tooltip) {
                Surface(
                    onClick = onClick,
                    enabled = enabled,
                    shape = CircleShape,
                    color = bg,
                    contentColor = fg,
                    border = border,
                    modifier = Modifier
                        .height(btnHeight)
                        .then(if (!showTxt) Modifier.width(btnHeight) else Modifier)
                        .then(if (enabled) Modifier.desktopHandCursor() else Modifier)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = if (showTxt) 12.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
                    ) {
                        Icon(icon, contentDescription = label, modifier = Modifier.size(iconSz))
                        if (showTxt) {
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        toolbarItems.filter { it.visible }.forEach { item ->
            when (item.id) {
                "undo" -> ToolbarBtn(
                    icon = LucideIcons.Undo2,
                    label = "撤回",
                    tooltip = if (undoCount > 0) "撤回上一步 (Ctrl+Z，可撤回 $undoCount 步)" else "暂无可撤回操作",
                    enabled = undoCount > 0,
                    onClick = { handleUndo() }
                )
                "rubyEdit" -> ToolbarBtn(
                    icon = LucideIcons.Type,
                    label = if (rubyEditMode) "完成" else "改 Ruby",
                    tooltip = if (rubyEditMode) "完成改注音" else "改 Ruby",
                    style = if (rubyEditMode) "filled" else "tonal",
                    onClick = {
                        val next = !rubyEditMode
                        rubyEditMode = next
                        activeRubySelection = null
                        store.notify(
                            if (next) "已进入 Ruby 改注音模式：点击任意词块即可修改"
                            else "已返回点按查词模式"
                        )
                    }
                )
                "toggleRuby" -> ToolbarBtn(
                    icon = if (settings.showRuby) LucideIcons.Eye else LucideIcons.EyeOff,
                    label = if (settings.showRuby) "隐藏" else "注音",
                    tooltip = if (settings.showRuby) "隐藏假名" else "显示假名",
                    onClick = {
                        val next = !settings.showRuby
                        store.updateSettings(
                            { it.copy(showRuby = next) },
                            com.google.gson.JsonObject().apply { addProperty("showRuby", next) }
                        )
                    }
                )
                "sources" -> if ((currentProject?.scrapedSources?.isNotEmpty()) == true) {
                    ToolbarBtn(
                        icon = LucideIcons.Layers,
                        label = "抓取源",
                        tooltip = "抓取源快照对比",
                        onClick = { sourcesModalOpen = true }
                    )
                }
                "deepl" -> ToolbarBtn(
                    icon = LucideIcons.Languages,
                    label = "DeepL",
                    tooltip = "DeepL 全文翻译",
                    enabled = currentProject != null,
                    style = "tonal",
                    onClick = { if (currentProject != null) fullDeepLOpen = true }
                )
                "ai" -> ToolbarBtn(
                    icon = LucideIcons.Sparkles,
                    label = "AI",
                    tooltip = if (aiOpen) "收起 AI 精翻助手" else "打开 AI 精翻助手",
                    style = if (aiOpen) "filled" else "tonal",
                    onClick = {
                        if (aiOpen) {
                            aiOpen = false
                        } else {
                            val p = currentProject
                            val fullJpLyrics = p?.blocks?.mapNotNull { blk ->
                                when (blk) {
                                    is LyricBlock.StanzaBlock -> {
                                        blk.stanza.lines
                                            .map { it.plainText.trim() }
                                            .filter { it.isNotEmpty() }
                                            .joinToString("\n")
                                            .takeIf { it.isNotEmpty() }
                                    }
                                    is LyricBlock.SectionBlock -> {
                                        val stanzaBody = blk.stanzas.mapNotNull { st ->
                                            st.lines
                                                .map { it.plainText.trim() }
                                                .filter { it.isNotEmpty() }
                                                .joinToString("\n")
                                                .takeIf { it.isNotEmpty() }
                                        }.joinToString("\n\n")
                                        if (stanzaBody.isEmpty()) null
                                        else {
                                            val stTitle = blk.title.trim()
                                            if (stTitle.isNotEmpty() && stTitle != "新段落" && !AUTO_STANZA_TITLE_REGEX.matches(stTitle)) {
                                                "[$stTitle]\n$stanzaBody"
                                            } else stanzaBody
                                        }
                                    }
                                }
                            }?.joinToString("\n\n").orEmpty()
                            val metaContext = p?.let { proj ->
                                buildString {
                                    append("曲名：")
                                    append(proj.title)
                                    if (proj.translatedTitle.isNotBlank()) {
                                        append(" / ")
                                        append(proj.translatedTitle)
                                    }
                                    if (proj.artist.isNotBlank()) {
                                        append(" · P主：")
                                        append(proj.artist)
                                    }
                                    if (proj.vocalist.isNotBlank()) {
                                        append(" · 歌手：")
                                        append(proj.vocalist)
                                    }
                                }
                            }
                            openAiAssistant(
                                text = fullJpLyrics.ifBlank { p?.title.orEmpty() },
                                label = "整曲",
                                context = metaContext
                            )
                        }
                    }
                )
                "export" -> ToolbarBtn(
                    icon = LucideIcons.Download,
                    label = "导出",
                    tooltip = "预览与导出歌词",
                    enabled = currentProject != null,
                    onClick = { if (currentProject != null) exportModalOpen = true }
                )
                "save" -> ToolbarBtn(
                    icon = LucideIcons.Save,
                    label = "保存",
                    tooltip = "立即保存 (Ctrl+S)",
                    enabled = !saving && currentProject != null,
                    style = "filled",
                    onClick = {
                        val snap = currentProject ?: return@ToolbarBtn
                        saveJob?.cancel()
                        scope.launch { persistNow(snap, silent = false) }
                    }
                )
            }
        }
    }

    fun openLineMenu(blockId: String, stanza: LyricStanza, line: LyricLine, fullLine: String, selectedText: String?, rect: Rect?) {
        val targetText = selectedText?.takeIf { it.isNotBlank() } ?: fullLine
        val label = if (!selectedText.isNullOrBlank()) "选中文本操作" else "当前句操作"
        longPressMenu = LongPressMenuTarget(
            label = label,
            text = targetText,
            onAskAi = {
                openAiAssistant(
                    text = targetText,
                    label = if (!selectedText.isNullOrBlank()) "选段" else "单句",
                    context = stanza.lines.joinToString("\n") { it.plainText },
                    anchorRect = rect,
                    onApplyTranslation = { zh -> updateLine(blockId, stanza.id, line.id) { it.copy(translation = zh) } }
                )
            },
            onDeepL = {
                deepLTarget = DeepLTargetData(
                    text = targetText,
                    label = if (!selectedText.isNullOrBlank()) "选段" else "单句",
                    onApply = { zh -> updateLine(blockId, stanza.id, line.id) { it.copy(translation = zh) } }
                )
            },
            onLookup = {
                val off = if (!selectedText.isNullOrBlank()) fullLine.indexOf(selectedText).coerceAtLeast(0) else 0
                onTriggerLookup(fullLine, off, rect, line.id)
            },
            onEditRuby = {
                editLineTarget = EditLineTarget(blockId, stanza.id, line.id, fullLine)
            },
            onCopy = {
                clipboard.setText(AnnotatedString(targetText))
                store.notify(if (!selectedText.isNullOrBlank()) "已复制选中文字" else "已复制日文原句")
            }
        )
    }

    fun handleDraftTextChange(idx: Int, nextTfv: TextFieldValue) {
        val cur = stanzaEditDraft
        if (idx !in cur.indices) return
        if (nextTfv.text.contains('\n') || nextTfv.text.contains('\r')) {
            val parts = nextTfv.text.split(Regex("\\r?\\n"))
            val head = parts.firstOrNull().orEmpty()
            val rest = parts.drop(1)
            val updatedHead = cur[idx].copy(
                textFieldValue = TextFieldValue(head, TextRange(head.length))
            )
            val newRows = rest.map { part ->
                StanzaDraftLine(
                    lineId = genLocalId("draft"),
                    textFieldValue = TextFieldValue(part, TextRange(0)),
                    translation = ""
                )
            }
            stanzaEditDraft = cur.toMutableList().apply {
                set(idx, updatedHead)
                addAll(idx + 1, newRows)
            }
            if (newRows.isNotEmpty()) {
                pendingDraftFocusId = newRows.last().lineId
            }
        } else {
            stanzaEditDraft = cur.mapIndexed { i, item ->
                if (i == idx) item.copy(textFieldValue = nextTfv) else item
            }
        }
    }

    fun handleDraftTranslationChange(idx: Int, nextTranslation: String) {
        stanzaEditDraft = stanzaEditDraft.mapIndexed { i, item ->
            if (i != idx) item else item.copy(translation = nextTranslation)
        }
    }

    fun handleDraftEnterSplit(idx: Int) {
        val cur = stanzaEditDraft
        if (idx !in cur.indices) return
        val item = cur[idx]
        val txt = item.textFieldValue.text
        val s = item.textFieldValue.selection.min.coerceIn(0, txt.length)
        val e = item.textFieldValue.selection.max.coerceIn(s, txt.length)
        val before = txt.substring(0, s)
        val after = txt.substring(e)
        val newLine = StanzaDraftLine(
            lineId = genLocalId("draft"),
            textFieldValue = TextFieldValue(after, TextRange(0)),
            translation = ""
        )
        stanzaEditDraft = cur.toMutableList().apply {
            set(idx, item.copy(textFieldValue = TextFieldValue(before, TextRange(before.length))))
            add(idx + 1, newLine)
        }
        pendingDraftFocusId = newLine.lineId
    }

    fun handleDraftBackspaceMerge(idx: Int) {
        val cur = stanzaEditDraft
        if (idx !in 1 until cur.size) return
        val prev = cur[idx - 1]
        val item = cur[idx]
        val prevText = prev.textFieldValue.text
        val mergedText = prevText + item.textFieldValue.text
        val mergedTrans = when {
            item.translation.isBlank() -> prev.translation
            prev.translation.isBlank() -> item.translation
            else -> "${prev.translation.trimEnd()} ${item.translation.trimStart()}"
        }
        stanzaEditDraft = cur.toMutableList().apply {
            set(
                idx - 1,
                prev.copy(
                    textFieldValue = TextFieldValue(mergedText, TextRange(prevText.length)),
                    translation = mergedTrans
                )
            )
            removeAt(idx)
        }
        pendingDraftFocusId = prev.lineId
    }

    fun handleDraftInsertAfter(idx: Int) {
        val cur = stanzaEditDraft
        if (idx !in cur.indices) return
        val newLine = StanzaDraftLine(
            lineId = genLocalId("draft"),
            textFieldValue = TextFieldValue("", TextRange(0)),
            translation = ""
        )
        stanzaEditDraft = cur.toMutableList().apply { add(idx + 1, newLine) }
        pendingDraftFocusId = newLine.lineId
    }

    fun findStanzaInProject(blockId: String, stanzaId: String): LyricStanza? {
        val blk = project?.blocks?.firstOrNull { it.id == blockId } ?: return null
        return when (blk) {
            is LyricBlock.StanzaBlock -> if (blk.stanza.id == stanzaId) blk.stanza else null
            is LyricBlock.SectionBlock -> blk.stanzas.firstOrNull { it.id == stanzaId }
        }
    }

    fun openStanzaDeepL(blockId: String, stanza: LyricStanza) {
        val stanzaContext = stanza.lines.map { it.plainText }.filter { it.isNotBlank() }.joinToString("\n")
        deepLTarget = DeepLTargetData(
            text = stanzaContext,
            label = stanza.title.ifBlank { "整段" },
            onApply = { zh -> applyStanzaDeepL(blockId, stanza.id, zh) }
        )
    }

    fun openStanzaMenu(blockId: String, stanza: LyricStanza) {
        val stanzaContext = stanza.lines.map { it.plainText }.filter { it.isNotBlank() }.joinToString("\n")
        longPressMenu = LongPressMenuTarget(
            label = "整段操作 · ${stanza.title.ifBlank { "段落" }}",
            text = stanzaContext,
            onAskAi = {
                openAiAssistant(
                    text = stanzaContext,
                    label = stanza.title.ifBlank { "整段" },
                    onApplyTranslation = { zh -> applyStanzaDeepL(blockId, stanza.id, zh) }
                )
            },
            onDeepL = {
                deepLTarget = DeepLTargetData(
                    text = stanzaContext,
                    label = stanza.title.ifBlank { "整段" },
                    onApply = { zh -> applyStanzaDeepL(blockId, stanza.id, zh) }
                )
            },
            onLookup = {
                val first = stanza.lines.firstOrNull()?.plainText.orEmpty()
                if (first.isNotBlank()) onTriggerLookup(first, 0, null, null)
            },
            onEditRuby = null,
            onCopy = {
                clipboard.setText(AnnotatedString(stanzaContext))
                store.notify("已复制整段日文")
            }
        )
    }

    val rowActions = remember(target.projectId, visibleLineOrder, isCompact) {
        EditorRowActions(
            onMutateSectionTitle = { secId, nextTitle ->
                mutateProject(undoGroupKey = "sec:$secId") { prev ->
                    prev.copy(
                        blocks = prev.blocks.map { b ->
                            if (b is LyricBlock.SectionBlock && b.id == secId) b.copy(title = nextTitle) else b
                        }
                    )
                }
            },
            onToggleSectionCollapse = { secId ->
                toggleCollapseSilently { prev ->
                    prev.copy(
                        blocks = prev.blocks.map { b ->
                            if (b is LyricBlock.SectionBlock && b.id == secId) b.copy(collapsed = !b.collapsed) else b
                        }
                    )
                }
            },
            onRequestPasteAlignSection = { sec ->
                pasteAlignTarget = PasteAlignTarget(
                    title = "粘贴译文自动对应 · ${sec.title.ifBlank { "分区" }}（整区）",
                    lines = sec.stanzas.flatMap { it.lines }
                )
            },
            onAddStanza = { secId -> addStanza(secId) },
            onDissolveSection = { secId -> dissolveSection(secId) },
            onRequestDeleteSection = { sec -> deleteSectionTarget = sec },
            onToggleStanzaCollapse = { blockId, stanzaId ->
                toggleCollapseSilently { prev ->
                    prev.copy(
                        blocks = prev.blocks.map { b ->
                            if (b.id != blockId) return@map b
                            when (b) {
                                is LyricBlock.StanzaBlock -> if (b.stanza.id == stanzaId) {
                                    b.copy(stanza = b.stanza.copy(collapsed = !b.stanza.collapsed))
                                } else b
                                is LyricBlock.SectionBlock -> b.copy(
                                    stanzas = b.stanzas.map { s ->
                                        if (s.id == stanzaId) s.copy(collapsed = !s.collapsed) else s
                                    }
                                )
                            }
                        }
                    )
                }
            },
            onStartEditStanza = { blockId, stz -> startEditStanza(blockId, stz) },
            onSaveEditStanza = { blockId, stz -> saveEditStanza(blockId, stz) },
            onCancelEditStanza = {
                editingStanzaKey = null
                stanzaEditDraft = emptyList()
            },
            onOpenDeepLStanza = { blockId, stz -> openStanzaDeepL(blockId, stz) },
            onOpenStanzaMenu = { blockId, stz -> openStanzaMenu(blockId, stz) },
            onRequestPasteAlignStanza = { stz ->
                pasteAlignTarget = PasteAlignTarget(
                    title = "粘贴译文自动对应 · ${stz.title.ifBlank { "段落" }}",
                    lines = stz.lines
                )
            },
            onRequestReAnnotateStanza = { blockId, stz ->
                reAnnotateTarget = ReAnnotateTarget(blockId, stz)
            },
            onRequestGroupIntoSection = { blockId -> groupSectionAnchorBlockId = blockId },
            onMergeIntoSectionUp = { blockId -> moveStanzaIntoAdjacentSection(blockId, -1) },
            onMergeIntoSectionDown = { blockId -> moveStanzaIntoAdjacentSection(blockId, 1) },
            onExtractFromSection = { blockId, stanzaId -> extractStanzaFromSection(blockId, stanzaId) },
            onMergeWithPrevious = { blockId, stanzaId -> mergeStanzaWithPrevious(blockId, stanzaId) },
            onRequestDeleteStanza = { blockId, stz ->
                deleteStanzaTarget = DeleteStanzaTarget(blockId, stz.id, stz.title.ifBlank { "段落" })
            },
            onUpdateTranslation = { blockId, stanzaId, lineId, valNext ->
                updateLine(blockId, stanzaId, lineId, undoGroupKey = "zh:$lineId") {
                    it.copy(translation = valNext)
                }
            },
            onLookupClick = { lineId, fl, off, rect ->
                onTriggerLookup(fl, off, rect, lineId)
            },
            onEditSegment = { blockId, stanzaId, line, segIdx ->
                val seg = line.segments.getOrNull(segIdx) ?: return@EditorRowActions
                rubyEditorTarget = RubyEditorTarget(
                    blockId, stanzaId, line.id, segIdx, seg.text, seg.ruby.orEmpty()
                )
            },
            onLineLongPress = { blockId, stanzaId, line, fl, selText, rect ->
                val stz = findStanzaInProject(blockId, stanzaId) ?: return@EditorRowActions
                openLineMenu(blockId, stz, line, fl, selText, rect)
            },
            onSelectionChange = { lineId, range ->
                activeRubySelection = if (range != null) lineId to range else null
            },
            onNavigateToLine = ::navigateToTranslationLine,
            onLineFocused = { lid -> lastEditedLineId = lid },
            onActivateTranslation = { lid ->
                activeTranslationLineId = lid
                lastEditedLineId = lid
            },
            onDeactivateTranslation = { lid ->
                if (activeTranslationLineId == lid) activeTranslationLineId = null
            },
            onPendingFocusConsumed = { pendingZhFocusLineId = null },
            focusRequesterFor = ::focusRequesterFor,
            draftFocusRequesterFor = ::draftFocusRequesterFor,
            onDraftTextChange = ::handleDraftTextChange,
            onDraftTranslationChange = ::handleDraftTranslationChange,
            onDraftEnterSplit = ::handleDraftEnterSplit,
            onDraftBackspaceMerge = ::handleDraftBackspaceMerge,
            onDraftInsertAfter = ::handleDraftInsertAfter,
            onDraftSplitStanzaAt = { blockId, stanzaId, idx ->
                val realStz = findStanzaInProject(blockId, stanzaId) ?: return@EditorRowActions
                saveAndSplitStanzaAt(blockId, realStz, idx)
            },
            onDraftRemoveLine = { idx ->
                stanzaEditDraft = stanzaEditDraft.filterIndexed { i, _ -> i != idx }
            },
            onDraftAddLine = {
                val newLine = StanzaDraftLine(genLocalId("draft"), TextFieldValue("", TextRange(0)), "")
                stanzaEditDraft = stanzaEditDraft + newLine
                pendingDraftFocusId = newLine.lineId
            }
        )
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky Editor Topbar
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(
                                start = if (isCompact) 6.dp else 14.dp,
                                end = if (isCompact) 12.dp else 20.dp,
                                top = if (isCompact) 8.dp else 12.dp,
                                bottom = if (isCompact) 8.dp else 12.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { flushAndClose() },
                            modifier = Modifier.size(40.dp).desktopHandCursor()
                        ) {
                            Icon(LucideIcons.ArrowLeft, contentDescription = "返回", modifier = Modifier.size(20.dp))
                        }

                        Spacer(Modifier.width(if (isCompact) 4.dp else 6.dp))

                        val headerCoverCorner = target.editorCoverCornerDp?.dp
                            ?: YoiyaRadius.editorCoverCorner(store.settings.projectListLayout, isCompact)
                        val headerCoverMod = Modifier
                            .size(40.dp)
                            .onGloballyPositioned { coords -> onHeaderCoverBounds?.invoke(coords.boundsInRoot()) }
                            .graphicsLayer { alpha = if (hideHeaderCover) 0f else 1f }

                        if (headerCoverUrl.isNotBlank()) {
                            CoverImage(
                                coverUrl = headerCoverUrl,
                                title = headerTitle,
                                coversDir = store.repository.coversDir,
                                modifier = headerCoverMod,
                                cornerRadius = headerCoverCorner
                            )
                        } else {
                            Box(
                                modifier = headerCoverMod
                                    .clip(RoundedCornerShape(headerCoverCorner))
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .desktopHandCursor()
                                    .clickable(enabled = !enrichingCover && currentProject != null) { enrichCurrentCover() },
                                contentAlignment = Alignment.Center
                            ) {
                                if (enrichingCover) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(
                                        LucideIcons.ImageDown,
                                        contentDescription = "补全封面",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.width(9.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .offset(y = (-1.5).dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = buildString {
                                    append(headerTitle)
                                    if (headerTranslatedTitle.isNotBlank()) {
                                        append(" · ")
                                        append(headerTranslatedTitle)
                                    }
                                },
                                style = LocalTextStyle.current.copy(
                                    fontSize = 15.5.sp,
                                    lineHeight = 18.5.sp,
                                    fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                                    platformStyle = platformNoFontPaddingStyle(),
                                    lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append(
                                        headerArtist.ifBlank {
                                            if (headerKind == "reference") "参考翻译库" else "未填写作者"
                                        }
                                    )
                                    if (headerVocalist.isNotBlank()) {
                                        append(" · ")
                                        append(headerVocalist)
                                    }
                                    append(
                                        when {
                                            loading -> " · 加载中…"
                                            saving -> " · 保存中…"
                                            dirty -> " · 未保存"
                                            else -> " · 已保存"
                                        }
                                    )
                                },
                                style = LocalTextStyle.current.copy(
                                    fontSize = 11.5.sp,
                                    lineHeight = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    platformStyle = platformNoFontPaddingStyle(),
                                    lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (!isCompact) {
                            Spacer(Modifier.width(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                renderToolbarButtons(inFloatingDock = false)
                            }
                        }
                    }

                    // Mobile with labels enabled shows scrollable horizontal toolbar strip below header
                    if (isCompact && showLabels) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            renderToolbarButtons(inFloatingDock = false)
                        }
                    }

                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = YoiyaBorder.HairlineAlpha)
                    )
                }
            }

            // Main scrollable lyric blocks (deferred past Frame 0 during hero expansion; virtualized per line!)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (deferLyricsBody) {
                    // Frame 0 keeps only topbar & expanding card shell so 300ms hero animation runs unobstructed
                } else if (loading && currentProject == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    }
                } else if (currentProject != null && initialPositionReady) {
                    EditorLyricsBody(
                        store = store,
                        projectId = target.projectId,
                        currentProject = currentProject,
                        isCompact = isCompact,
                        useFloatingDockOnMobile = useFloatingDockOnMobile,
                        showRuby = settings.showRuby,
                        rubyFontScale = settings.rubyFontScale,
                        rubyEditMode = rubyEditMode,
                        lyricFont = lyricFont,
                        editingStanzaKey = editingStanzaKey,
                        stanzaEditDraft = stanzaEditDraft,
                        stanzaSavingEdit = stanzaSavingEdit,
                        highlightLineId = jumpHighlightLineId ?: target.highlightLineId,
                        activeLookup = activeLookup,
                        activeSelection = activeRubySelection,
                        activeTranslationLineId = activeTranslationLineId,
                        pendingFocusLineId = pendingZhFocusLineId,
                        visibleLineOrder = visibleLineOrder,
                        initialScrollBlock = initialScrollBlock,
                        initialScrollOffset = initialScrollOffset,
                        lastEditedLineId = lastEditedLineId,
                        isBringIntoViewSuppressed = { suppressAutoFocusBringIntoView },
                        onListStateBound = { ls, rows ->
                            activeListState = ls
                            activeRows = rows
                        },
                        onListStateUnbound = { ls -> if (activeListState === ls) activeListState = null },
                        onVisibleBlockChanged = { blkIdx -> lastVisibleBlockIndex = blkIdx },
                        actions = rowActions
                    )
                }
            }
        }

        // Mobile floating bottom pure-icon dock (auto-hides while soft keyboard is visible)
        if (useFloatingDockOnMobile) {
            val dockSlidePx = with(LocalDensity.current) { 88.dp.toPx() }
            val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            androidx.compose.animation.AnimatedVisibility(
                visible = !anyOverlayOpen && !isImeVisible,
                enter = slideInVertically(
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 460f),
                    initialOffsetY = { it + 48 }
                ),
                exit = slideOutVertically(
                    animationSpec = spring(dampingRatio = 0.92f, stiffness = 520f),
                    targetOffsetY = { it + 48 }
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .graphicsLayer {
                        val p = dockRevealProvider()
                        translationY = (1f - p) * dockSlidePx
                        alpha = p.coerceIn(0f, 1f)
                    }
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                val dockMetrics = LocalMobileDockMetrics.current
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(
                                horizontal = dockMetrics.editorFloatingPadH,
                                vertical = dockMetrics.editorFloatingPadV
                            ),
                        horizontalArrangement = Arrangement.spacedBy(dockMetrics.editorFloatingBtnGap),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        renderToolbarButtons(inFloatingDock = true)
                    }
                }
            }
        }

        if (!deferOverlays) {
            // Overlays & Dialogs split into low-arity composables to keep EditorScreen well below ART's 256-register limit
            EditorRubyEditHost(
                store = store,
                currentProject = currentProject,
                rubyEditorTarget = rubyEditorTarget,
                onUpdateRubyEditorTarget = { rubyEditorTarget = it },
                onDismissRubyEditor = { rubyEditorTarget = null },
                onUpdateLine = { bId, sId, lId, updater -> updateLine(bId, sId, lId, fn = updater) }
            )

            EditorLineAndStanzaDialogs(
                reAnnotateTarget = reAnnotateTarget,
                onConfirmReAnnotate = { rt ->
                    reAnnotateTarget = null
                    reAnnotateStanza(rt.blockId, rt.stanza)
                },
                onDismissReAnnotate = { reAnnotateTarget = null },
                editLineTarget = editLineTarget,
                editLineSaving = editLineSaving,
                onSaveEditLine = { et, nextVal ->
                    editLineSaving = true
                    scope.launch {
                        try {
                            val annotated = store.repository.annotateLines(listOf(nextVal)).firstOrNull()
                                ?: listOf(RubySegment(nextVal))
                            updateLine(et.blockId, et.stanzaId, et.lineId) { line ->
                                line.copy(segments = annotated)
                            }
                            editLineTarget = null
                        } catch (err: Throwable) {
                            store.notify("注音失败：${err.message ?: err}")
                        } finally {
                            editLineSaving = false
                        }
                    }
                },
                onDismissEditLine = { editLineTarget = null },
                deleteStanzaTarget = deleteStanzaTarget,
                onConfirmDeleteStanza = { dt ->
                    removeStanza(dt.blockId, dt.stanzaId)
                    deleteStanzaTarget = null
                    store.notify("已删除段落（可点击撤回恢复）")
                },
                onDismissDeleteStanza = { deleteStanzaTarget = null }
            )

            EditorProjectModals(
                store = store,
                currentProject = currentProject,
                exportLayout = settings.exportLayout,
                exportModalOpen = exportModalOpen,
                onEnsureSavedForExport = {
                    val snap = latestProject
                    if (snap != null && latestDirty) {
                        saveJob?.cancel()
                        persistNow(snap, silent = true)
                    }
                },
                onDismissExport = { exportModalOpen = false },
                sourcesModalOpen = sourcesModalOpen,
                onSelectSourceSnapshot = { snap ->
                    val proj = currentProject ?: return@EditorProjectModals
                    scope.launch {
                        try {
                            val nextBlocks = store.repository.rebuildFromSnapshot(snap, proj.scrapedSources)
                            mutateProject { it.copy(blocks = nextBlocks) }
                            sourcesModalOpen = false
                            store.notify("已切换到「${snap.label}」原文")
                        } catch (err: Throwable) {
                            store.notify("切换失败：${err.message ?: err}")
                        }
                    }
                },
                onParseManualLyrics = { pasted ->
                    val proj = currentProject ?: return@EditorProjectModals false
                    try {
                        val (nextBlocks, snapshot) = store.repository.parseManualLyrics(
                            pasted,
                            "手动验证粘贴（自动提取 Ruby）",
                            proj.scrapedSources
                        )
                        if (nextBlocks.isEmpty()) {
                            store.notify("未识别到有效歌词")
                            false
                        } else {
                            mutateProject { prev ->
                                prev.copy(
                                    blocks = nextBlocks,
                                    scrapedSources = listOf(snapshot) + prev.scrapedSources.filter { it.source != "manual" }
                                )
                            }
                            store.notify("已替换并提取 ${snapshot.lineCount} 行歌词")
                            true
                        }
                    } catch (err: Throwable) {
                        store.notify("解析失败：${err.message ?: err}")
                        false
                    }
                },
                onDismissSources = { sourcesModalOpen = false }
            )

            EditorActionModals(
                store = store,
                longPressMenu = longPressMenu,
                onDismissLongPressMenu = { longPressMenu = null },
                deepLTarget = deepLTarget,
                onDismissDeepL = { deepLTarget = null }
            )

            EditorSectionAndBatchModals(
                store = store,
                currentProject = currentProject,
                lyricFont = lyricFont,
                groupSectionAnchorBlockId = groupSectionAnchorBlockId,
                onConfirmGroupSection = { ids, title -> groupStanzasIntoSection(ids, title) },
                onDismissGroupSection = { groupSectionAnchorBlockId = null },
                deleteSectionTarget = deleteSectionTarget,
                onDissolveSection = { secId -> dissolveSection(secId) },
                onDeleteSectionAll = { secId -> deleteSectionWithContent(secId) },
                onDismissDeleteSection = { deleteSectionTarget = null },
                pasteAlignTarget = pasteAlignTarget,
                onApplyPasteAlign = { updates ->
                    applyTranslationMap(updates)
                    pasteAlignTarget = null
                    store.notify("已回填 ${updates.size} 句译文（支持撤回）")
                },
                onDismissPasteAlign = { pasteAlignTarget = null },
                fullDeepLOpen = fullDeepLOpen,
                onApplyFullDeepL = { updates -> applyTranslationMap(updates) },
                onDismissFullDeepL = { fullDeepLOpen = false }
            )

            EditorDictOverlay(
                store = store,
                isCompact = isCompact,
                dictOpen = dictOpen,
                dictAnchorRect = dictAnchorRect,
                dictLoading = dictLoading,
                dictResult = dictResult,
                canDictNavigateBack = dictHistoryStack.isNotEmpty(),
                onDictNavigateBack = {
                    if (dictHistoryStack.isNotEmpty()) {
                        dictResult = dictHistoryStack.last()
                        dictHistoryStack = dictHistoryStack.dropLast(1)
                    }
                },
                onCloseDict = {
                    dictOpen = false
                    activeLookup = null
                    dictHistoryStack = emptyList()
                },
                onDictLookupTerm = { term ->
                    onTriggerLookup(term, 0, dictAnchorRect, null, pushToHistory = true)
                },
                onDictDeepL = { word ->
                    dictOpen = false
                    activeLookup = null
                    dictHistoryStack = emptyList()
                    deepLTarget = DeepLTargetData(text = word, label = "词汇")
                },
                onDictAskAi = { word ->
                    dictOpen = false
                    activeLookup = null
                    dictHistoryStack = emptyList()
                    openAiAssistant(
                        text = word,
                        label = "词汇",
                        anchorRect = dictAnchorRect
                    )
                }
            )

            if (isCompact) {
                AiFloatingCardOverlay(
                    open = aiOpen,
                    store = store,
                    target = aiTarget,
                    onClose = { aiOpen = false }
                )
            }
        }
    }

    if (!isCompact && !deferOverlays) {
        AnimatedVisibility(
            visible = aiOpen,
            enter = androidx.compose.animation.expandHorizontally() + fadeIn(),
            exit = androidx.compose.animation.shrinkHorizontally() + fadeOut()
        ) {
            AiSidePanel(
                store = store,
                target = aiTarget,
                onClose = { aiOpen = false }
            )
        }
    }
    }
}

@androidx.compose.runtime.Stable
private class EditorRowActions(
    val onMutateSectionTitle: (sectionId: String, nextTitle: String) -> Unit,
    val onToggleSectionCollapse: (sectionId: String) -> Unit,
    val onRequestPasteAlignSection: (LyricBlock.SectionBlock) -> Unit,
    val onAddStanza: (sectionBlockId: String?) -> Unit,
    val onDissolveSection: (String) -> Unit,
    val onRequestDeleteSection: (LyricBlock.SectionBlock) -> Unit,
    val onToggleStanzaCollapse: (blockId: String, stanzaId: String) -> Unit,
    val onStartEditStanza: (blockId: String, stanza: LyricStanza) -> Unit,
    val onSaveEditStanza: (blockId: String, stanza: LyricStanza) -> Unit,
    val onCancelEditStanza: () -> Unit,
    val onOpenDeepLStanza: (blockId: String, stanza: LyricStanza) -> Unit,
    val onOpenStanzaMenu: (blockId: String, stanza: LyricStanza) -> Unit,
    val onRequestPasteAlignStanza: (LyricStanza) -> Unit,
    val onRequestReAnnotateStanza: (blockId: String, stanza: LyricStanza) -> Unit,
    val onRequestGroupIntoSection: (blockId: String) -> Unit,
    val onMergeIntoSectionUp: (blockId: String) -> Unit,
    val onMergeIntoSectionDown: (blockId: String) -> Unit,
    val onExtractFromSection: (blockId: String, stanzaId: String) -> Unit,
    val onMergeWithPrevious: (blockId: String, stanzaId: String) -> Unit,
    val onRequestDeleteStanza: (blockId: String, stanza: LyricStanza) -> Unit,
    val onUpdateTranslation: (blockId: String, stanzaId: String, lineId: String, next: String) -> Unit,
    val onLookupClick: (lineId: String, fullLine: String, charOffset: Int, anchorRect: Rect?) -> Unit,
    val onEditSegment: (blockId: String, stanzaId: String, line: LyricLine, segIndex: Int) -> Unit,
    val onLineLongPress: (blockId: String, stanzaId: String, line: LyricLine, fullLine: String, selectedText: String?, anchorRect: Rect?) -> Unit,
    val onSelectionChange: (lineId: String, range: IntRange?) -> Unit,
    val onNavigateToLine: (String) -> Unit,
    val onLineFocused: (String) -> Unit,
    val onActivateTranslation: (String) -> Unit,
    val onDeactivateTranslation: (String) -> Unit,
    val onPendingFocusConsumed: () -> Unit,
    val focusRequesterFor: (String) -> FocusRequester,
    val draftFocusRequesterFor: (String) -> FocusRequester,
    val onDraftTextChange: (idx: Int, next: TextFieldValue) -> Unit,
    val onDraftTranslationChange: (idx: Int, next: String) -> Unit,
    val onDraftEnterSplit: (idx: Int) -> Unit,
    val onDraftBackspaceMerge: (idx: Int) -> Unit,
    val onDraftInsertAfter: (idx: Int) -> Unit,
    val onDraftSplitStanzaAt: (blockId: String, stanzaId: String, idx: Int) -> Unit,
    val onDraftRemoveLine: (idx: Int) -> Unit,
    val onDraftAddLine: () -> Unit
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorLyricsBody(
    store: AppStore,
    projectId: String,
    currentProject: SongProject,
    isCompact: Boolean,
    useFloatingDockOnMobile: Boolean,
    showRuby: Boolean,
    rubyFontScale: Float,
    rubyEditMode: Boolean,
    lyricFont: FontFamily?,
    editingStanzaKey: String?,
    stanzaEditDraft: List<StanzaDraftLine>,
    stanzaSavingEdit: Boolean,
    highlightLineId: String?,
    activeLookup: Pair<String, TextSpan>?,
    activeSelection: Pair<String, IntRange>?,
    activeTranslationLineId: String?,
    pendingFocusLineId: String?,
    visibleLineOrder: List<String>,
    initialScrollBlock: Int,
    initialScrollOffset: Int,
    lastEditedLineId: String,
    isBringIntoViewSuppressed: () -> Boolean,
    onListStateBound: (androidx.compose.foundation.lazy.LazyListState, List<EditorLazyRow>) -> Unit,
    onListStateUnbound: (androidx.compose.foundation.lazy.LazyListState) -> Unit,
    onVisibleBlockChanged: (Int) -> Unit,
    actions: EditorRowActions
) {
    val rows = remember(currentProject.blocks, editingStanzaKey, stanzaEditDraft, isCompact) {
        buildEditorLazyRows(
            blocks = currentProject.blocks,
            editingStanzaKey = editingStanzaKey,
            stanzaEditDraft = stanzaEditDraft,
            isCompact = isCompact
        )
    }
    val initialRowIndex = remember(projectId) {
        if (!highlightLineId.isNullOrBlank()) {
            val lineIdx = findRowIndexForLine(rows, highlightLineId)
            if (lineIdx >= 0) lineIdx else findRowIndexForBlock(rows, initialScrollBlock)
        } else {
            findRowIndexForBlock(rows, initialScrollBlock)
        }
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialRowIndex.coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = if (initialRowIndex == 0 && initialScrollBlock == 0) {
            initialScrollOffset.coerceAtLeast(0)
        } else 0
    )
    val latestLineId by rememberUpdatedState(lastEditedLineId)
    val latestRows by rememberUpdatedState(rows)

    DisposableEffect(listState) {
        onListStateBound(listState, latestRows)
        onDispose { onListStateUnbound(listState) }
    }
    LaunchedEffect(rows) {
        onListStateBound(listState, rows)
    }

    // Observe scroll position via snapshotFlow so scrolling causes zero recompositions in EditorLyricsBody
    LaunchedEffect(projectId, listState) {
        snapshotFlow {
            val firstIdx = listState.firstVisibleItemIndex
            val blkIdx = latestRows.getOrNull(firstIdx)?.blockIndex ?: 0
            Triple(latestLineId, blkIdx, listState.firstVisibleItemScrollOffset)
        }.collectLatest { (lid, blkIdx, off) ->
            onVisibleBlockChanged(blkIdx)
            store.cacheEditorPosition(com.yoiya.app.model.EditorPosition(projectId, lid, blkIdx, off))
            delay(500L)
            runCatching {
                store.repository.saveEditorPosition(
                    projectId = projectId,
                    lastLineId = lid,
                    blockIndex = blkIdx,
                    scrollOffset = off
                )
            }
        }
    }

    val bringDensity = LocalDensity.current
    val bringTopPx = with(bringDensity) { (if (isCompact) 12.dp else 24.dp).toPx() }
    val bringBottomPx = with(bringDensity) { (if (isCompact) 28.dp else 64.dp).toPx() }
    val defaultBringSpec = LocalBringIntoViewSpec.current
    val editorBringIntoViewSpec = remember(bringTopPx, bringBottomPx, isBringIntoViewSuppressed) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(
                offset: Float,
                size: Float,
                containerSize: Float
            ): Float {
                if (isBringIntoViewSuppressed()) return 0f
                if (containerSize <= 0f || !offset.isFinite() || !size.isFinite()) return 0f
                val available = (containerSize - size).coerceAtLeast(0f)
                val topMargin = bringTopPx.coerceAtMost(available * 0.35f)
                val bottomMargin = bringBottomPx.coerceAtMost((available - topMargin).coerceAtLeast(0f))
                val effectiveBottom = (containerSize - bottomMargin).coerceAtLeast(topMargin + size)
                val leadingEdge = offset
                val trailingEdge = offset + size
                val delta = when {
                    leadingEdge >= topMargin && trailingEdge <= effectiveBottom -> 0f
                    leadingEdge < topMargin && trailingEdge > effectiveBottom -> 0f
                    leadingEdge < topMargin -> leadingEdge - topMargin
                    else -> trailingEdge - effectiveBottom
                }
                return if (kotlin.math.abs(delta) < 1.0f) 0f else delta
            }
        }
    }
    val dockBottomPad = if (useFloatingDockOnMobile) LocalMobileDockMetrics.current.editorFloatingDockClearance else 64.dp
    val borderCol = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val cellBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val dividerCol = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val stanzaCorner = if (isCompact) 20.dp else 16.dp

    Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides editorBringIntoViewSpec) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = if (isCompact) 12.dp else 24.dp,
                    end = if (isCompact) 12.dp else 24.dp,
                    top = if (isCompact) 14.dp else 18.dp,
                    bottom = dockBottomPad
                ),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                items(
                    items = rows,
                    key = { it.key },
                    contentType = { it.contentType }
                ) { row ->
                    val animMod = Modifier
                        .widthIn(max = 1380.dp)
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = tween(160),
                            placementSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                            fadeOutSpec = tween(120)
                        )
                    // Restore default BringIntoViewSpec inside items so BasicTextField internal scrollers never inherit outer margins
                    CompositionLocalProvider(LocalBringIntoViewSpec provides defaultBringSpec) {
                        when (row) {
                            is EditorLazyRow.BlockSpacer -> {
                                SectionSliceWrapper(
                                    isInSection = row.isInSection,
                                    isCompact = isCompact,
                                    modifier = animMod
                                ) {
                                    Spacer(Modifier.height(row.heightDp))
                                }
                            }
                            is EditorLazyRow.SectionHeader -> {
                                EditorSectionHeaderSlice(
                                    block = row.block,
                                    hasBodyRows = row.hasBodyRows,
                                    isCompact = isCompact,
                                    borderCol = borderCol,
                                    modifier = animMod,
                                    actions = actions
                                )
                            }
                            is EditorLazyRow.SectionBottomCap -> {
                                SectionCapSlice(isCompact = isCompact, modifier = animMod)
                            }
                            is EditorLazyRow.StanzaHeader -> {
                                SectionSliceWrapper(
                                    isInSection = row.isInSection,
                                    isCompact = isCompact,
                                    modifier = animMod
                                ) {
                                    EditorStanzaHeaderSlice(
                                        row = row,
                                        isCompact = isCompact,
                                        stanzaCorner = stanzaCorner,
                                        cellBg = cellBg,
                                        borderCol = borderCol,
                                        stanzaSavingEdit = stanzaSavingEdit && row.isEditing,
                                        actions = actions
                                    )
                                }
                            }
                            is EditorLazyRow.LyricLineItem -> {
                                SectionSliceWrapper(
                                    isInSection = row.isInSection,
                                    isCompact = isCompact,
                                    modifier = animMod
                                ) {
                                    EditorLyricLineSlice(
                                        row = row,
                                        isCompact = isCompact,
                                        stanzaCorner = stanzaCorner,
                                        cellBg = cellBg,
                                        borderCol = borderCol,
                                        dividerCol = dividerCol,
                                        showRuby = showRuby,
                                        rubyFontScale = rubyFontScale,
                                        rubyEditMode = rubyEditMode,
                                        lyricFont = lyricFont,
                                        isHighlighted = highlightLineId == row.line.id,
                                        lookupSpan = if (activeLookup?.first == row.line.id) activeLookup.second else null,
                                        selectionRange = if (activeSelection?.first == row.line.id) activeSelection.second else null,
                                        isTranslationActive = activeTranslationLineId == row.line.id,
                                        pendingFocusLineId = pendingFocusLineId,
                                        visibleLineOrder = visibleLineOrder,
                                        actions = actions
                                    )
                                }
                            }
                            is EditorLazyRow.StanzaEditHint -> {
                                SectionSliceWrapper(
                                    isInSection = row.isInSection,
                                    isCompact = isCompact,
                                    modifier = animMod
                                ) {
                                    EditorStanzaEditHintSlice(
                                        isCompact = isCompact,
                                        cellBg = cellBg,
                                        borderCol = borderCol,
                                        dividerCol = dividerCol
                                    )
                                }
                            }
                            is EditorLazyRow.StanzaEditDraftItem -> {
                                SectionSliceWrapper(
                                    isInSection = row.isInSection,
                                    isCompact = isCompact,
                                    modifier = animMod
                                ) {
                                    EditorStanzaEditDraftSlice(
                                        row = row,
                                        isCompact = isCompact,
                                        cellBg = cellBg,
                                        borderCol = borderCol,
                                        lyricFont = lyricFont,
                                        stanzaSavingEdit = stanzaSavingEdit,
                                        actions = actions
                                    )
                                }
                            }
                            is EditorLazyRow.StanzaEditFooter -> {
                                SectionSliceWrapper(
                                    isInSection = row.isInSection,
                                    isCompact = isCompact,
                                    modifier = animMod
                                ) {
                                    EditorStanzaEditFooterSlice(
                                        row = row,
                                        isCompact = isCompact,
                                        stanzaCorner = stanzaCorner,
                                        cellBg = cellBg,
                                        borderCol = borderCol,
                                        stanzaSavingEdit = stanzaSavingEdit,
                                        actions = actions
                                    )
                                }
                            }
                            is EditorLazyRow.AddStanzaAction -> {
                                Row(
                                    modifier = animMod.padding(top = 18.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    ExpressiveTonalButton(
                                        text = "添加段落",
                                        icon = LucideIcons.Plus,
                                        onClick = { actions.onAddStanza(null) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!isCompact) {
            DesktopVerticalScrollbar(listState)
        }
    }
}

@Composable
private fun EditorRubyEditHost(
    store: AppStore,
    currentProject: SongProject?,
    rubyEditorTarget: RubyEditorTarget?,
    onUpdateRubyEditorTarget: (RubyEditorTarget) -> Unit,
    onDismissRubyEditor: () -> Unit,
    onUpdateLine: (String, String, String, (LyricLine) -> LyricLine) -> Unit
) {
    rubyEditorTarget?.let { rt ->
        val liveLine = findLine(currentProject?.blocks, rt.blockId, rt.stanzaId, rt.lineId)
        val liveSegs = liveLine?.segments.orEmpty()
        val nextSeg = liveSegs.getOrNull(rt.segIndex + 1)
        RubySegmentEditDialog(
            initialText = rt.text,
            initialRuby = rt.ruby,
            canMergeNext = nextSeg != null,
            nextSegmentPreview = nextSeg?.text,
            onMergeNext = if (nextSeg != null) {
                {
                    val curSeg = liveSegs.getOrNull(rt.segIndex)
                    if (curSeg != null) {
                        val mergedText = curSeg.text + nextSeg.text
                        val mergedRuby = listOfNotNull(
                            curSeg.ruby?.trim()?.takeIf { it.isNotEmpty() },
                            nextSeg.ruby?.trim()?.takeIf { it.isNotEmpty() }
                        ).joinToString("").takeIf { it.isNotEmpty() }
                        val mergedSeg = RubySegment(text = mergedText, ruby = mergedRuby)
                        onUpdateLine(rt.blockId, rt.stanzaId, rt.lineId) { line ->
                            val mutable = line.segments.toMutableList()
                            if (rt.segIndex + 1 < mutable.size) {
                                mutable[rt.segIndex] = mergedSeg
                                mutable.removeAt(rt.segIndex + 1)
                            }
                            line.copy(segments = mutable)
                        }
                        onUpdateRubyEditorTarget(rt.copy(text = mergedText, ruby = mergedRuby.orEmpty()))
                    }
                }
            } else null,
            onSplitByChar = {
                val curText = liveSegs.getOrNull(rt.segIndex)?.text ?: rt.text
                val chars = buildList {
                    var i = 0
                    while (i < curText.length) {
                        val cp = curText.codePointAt(i)
                        val len = Character.charCount(cp)
                        add(curText.substring(i, i + len))
                        i += len
                    }
                }
                if (chars.size > 1) {
                    onUpdateLine(rt.blockId, rt.stanzaId, rt.lineId) { line ->
                        val mutable = line.segments.toMutableList()
                        if (rt.segIndex in mutable.indices) {
                            mutable.removeAt(rt.segIndex)
                            mutable.addAll(rt.segIndex, chars.map { RubySegment(it, null) })
                        }
                        line.copy(segments = mutable)
                    }
                    onDismissRubyEditor()
                    store.notify("已按字拆分词块，可点击任意字继续修改或合并")
                }
            },
            onSave = { newText, newRuby ->
                onUpdateLine(rt.blockId, rt.stanzaId, rt.lineId) { line ->
                    val cleanRuby = newRuby.trim().takeIf { it.isNotEmpty() }
                    line.copy(
                        segments = line.segments.mapIndexed { idx, seg ->
                            if (idx == rt.segIndex) RubySegment(text = newText, ruby = cleanRuby) else seg
                        }
                    )
                }
                onDismissRubyEditor()
            },
            onDismiss = onDismissRubyEditor
        )
    }
}

@Composable
private fun EditorLineAndStanzaDialogs(
    reAnnotateTarget: ReAnnotateTarget?,
    onConfirmReAnnotate: (ReAnnotateTarget) -> Unit,
    onDismissReAnnotate: () -> Unit,
    editLineTarget: EditLineTarget?,
    editLineSaving: Boolean,
    onSaveEditLine: (EditLineTarget, String) -> Unit,
    onDismissEditLine: () -> Unit,
    deleteStanzaTarget: DeleteStanzaTarget?,
    onConfirmDeleteStanza: (DeleteStanzaTarget) -> Unit,
    onDismissDeleteStanza: () -> Unit
) {
    reAnnotateTarget?.let { rt ->
        ReAnnotateConfirmDialog(
            stanzaTitle = rt.stanza.title.ifBlank { "段落" },
            onConfirm = { onConfirmReAnnotate(rt) },
            onDismiss = onDismissReAnnotate
        )
    }

    editLineTarget?.let { et ->
        EditLineTextDialog(
            initialValue = et.value,
            saving = editLineSaving,
            onSave = { nextVal -> onSaveEditLine(et, nextVal) },
            onDismiss = onDismissEditLine
        )
    }

    deleteStanzaTarget?.let { dt ->
        DeleteStanzaConfirmDialog(
            stanzaTitle = dt.title,
            onConfirm = { onConfirmDeleteStanza(dt) },
            onDismiss = onDismissDeleteStanza
        )
    }
}

@Composable
private fun EditorProjectModals(
    store: AppStore,
    currentProject: SongProject?,
    exportLayout: String,
    exportModalOpen: Boolean,
    onEnsureSavedForExport: suspend () -> Unit,
    onDismissExport: () -> Unit,
    sourcesModalOpen: Boolean,
    onSelectSourceSnapshot: (ScrapedSourceSnapshot) -> Unit,
    onParseManualLyrics: suspend (String) -> Boolean,
    onDismissSources: () -> Unit
) {
    if (exportModalOpen && currentProject != null) {
        ExportLyricsDialog(
            project = currentProject,
            initialLayout = exportLayout,
            formatExport = { proj, fmt, lay -> store.repository.formatProjectExport(proj, fmt, lay) },
            onEnsureSaved = onEnsureSavedForExport,
            onNotify = { store.notify(it) },
            onDismiss = onDismissExport
        )
    }

    if (sourcesModalOpen && currentProject != null) {
        ScrapedSourcesDialog(
            snapshots = currentProject.scrapedSources,
            onSelectSnapshot = onSelectSourceSnapshot,
            onParseManualLyrics = onParseManualLyrics,
            onDismiss = onDismissSources
        )
    }
}

@Composable
private fun EditorActionModals(
    store: AppStore,
    longPressMenu: LongPressMenuTarget?,
    onDismissLongPressMenu: () -> Unit,
    deepLTarget: DeepLTargetData?,
    onDismissDeepL: () -> Unit
) {
    longPressMenu?.let { menu ->
        LongPressMenuDialog(
            label = menu.label,
            text = menu.text,
            onAskAi = menu.onAskAi,
            onDeepL = menu.onDeepL,
            onLookup = menu.onLookup,
            onEditRuby = menu.onEditRuby,
            onCopy = menu.onCopy,
            onDismiss = onDismissLongPressMenu
        )
    }

    deepLTarget?.let { dt ->
        DeepLDialog(
            target = dt,
            translateFn = { text, targetLang, sourceLang ->
                store.repository.translateWithDeepL(text, targetLang, sourceLang, store.settings)
            },
            onNotify = { store.notify(it) },
            onDismiss = onDismissDeepL
        )
    }
}

@Composable
private fun EditorSectionAndBatchModals(
    store: AppStore,
    currentProject: SongProject?,
    lyricFont: FontFamily?,
    groupSectionAnchorBlockId: String?,
    onConfirmGroupSection: (Set<String>, String) -> Unit,
    onDismissGroupSection: () -> Unit,
    deleteSectionTarget: LyricBlock.SectionBlock?,
    onDissolveSection: (String) -> Unit,
    onDeleteSectionAll: (String) -> Unit,
    onDismissDeleteSection: () -> Unit,
    pasteAlignTarget: PasteAlignTarget?,
    onApplyPasteAlign: (Map<String, String>) -> Unit,
    onDismissPasteAlign: () -> Unit,
    fullDeepLOpen: Boolean,
    onApplyFullDeepL: (Map<String, String>) -> Unit,
    onDismissFullDeepL: () -> Unit
) {
    val anchorId = groupSectionAnchorBlockId
    if (anchorId != null && currentProject != null) {
        val stanzaBlocks = currentProject.blocks.filterIsInstance<LyricBlock.StanzaBlock>()
        if (stanzaBlocks.isNotEmpty()) {
            GroupIntoSectionDialog(
                stanzaBlocks = stanzaBlocks,
                anchorBlockId = anchorId,
                onConfirm = onConfirmGroupSection,
                onDismiss = onDismissGroupSection
            )
        }
    }

    deleteSectionTarget?.let { sec ->
        DeleteSectionConfirmDialog(
            sectionTitle = sec.title.ifBlank { "分区" },
            stanzaCount = sec.stanzas.size,
            onDissolveOnly = { onDissolveSection(sec.id) },
            onDeleteAll = { onDeleteSectionAll(sec.id) },
            onDismiss = onDismissDeleteSection
        )
    }

    pasteAlignTarget?.let { pt ->
        PasteAlignTranslationDialog(
            title = pt.title,
            targetLines = pt.lines,
            lyricFont = lyricFont,
            onApply = onApplyPasteAlign,
            onDismiss = onDismissPasteAlign
        )
    }

    if (fullDeepLOpen && currentProject != null) {
        FullSongDeepLDialog(
            project = currentProject,
            lyricFont = lyricFont,
            translateBatchFn = { req ->
                store.repository.translateBatchWithDeepL(
                    lines = req.lines,
                    targetLang = req.targetLang,
                    sourceLang = req.sourceLang,
                    settings = store.settings,
                    stanzaIds = req.stanzaIds,
                    contextText = req.contextText,
                    onProgress = req.onProgress,
                    onPartialTranslated = req.onPartialTranslated
                )
            },
            onApplyMap = onApplyFullDeepL,
            onNotify = { store.notify(it) },
            onDismiss = onDismissFullDeepL
        )
    }
}

@Composable
private fun EditorDictOverlay(
    store: AppStore,
    isCompact: Boolean,
    dictOpen: Boolean,
    dictAnchorRect: Rect?,
    dictLoading: Boolean,
    dictResult: DictLookupPayload?,
    canDictNavigateBack: Boolean,
    onDictNavigateBack: () -> Unit,
    onCloseDict: () -> Unit,
    onDictLookupTerm: (String) -> Unit,
    onDictDeepL: (String) -> Unit,
    onDictAskAi: (String) -> Unit
) {
    DictionaryPopupOverlay(
        open = dictOpen,
        store = store,
        isCompact = isCompact,
        anchorRectInRoot = dictAnchorRect,
        loading = dictLoading,
        payload = dictResult,
        canNavigateBack = canDictNavigateBack,
        onNavigateBack = onDictNavigateBack,
        onClose = onCloseDict,
        onLookupTerm = onDictLookupTerm,
        onDeepL = onDictDeepL,
        onAskAi = onDictAskAi
    )
}

@Composable
private fun HeaderActionIcon(
    icon: ImageVector,
    tooltip: String,
    isCompact: Boolean,
    active: Boolean = false,
    enabled: Boolean = true,
    sizeDp: Int = if (isCompact) 28 else 26,
    iconRotationDeg: Float = 0f,
    onClick: () -> Unit
) {
    DesktopTooltip(tooltip) {
        Box(
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(CircleShape)
                .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                .then(if (enabled) Modifier.desktopHandCursor().clickable(onClick = onClick) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tooltip,
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { rotationZ = iconRotationDeg }
            )
        }
    }
}

@Composable
private fun TranslationField(
    lineId: String,
    value: String,
    placeholder: String,
    isCompact: Boolean,
    lyricFont: FontFamily?,
    isActive: Boolean,
    visibleLineOrder: List<String>,
    pendingFocusLineId: String?,
    onPendingFocusConsumed: () -> Unit,
    onActivate: () -> Unit,
    onDeactivate: () -> Unit,
    onNavigateToLine: (String) -> Unit,
    onLineFocused: (String) -> Unit,
    focusRequesterFor: (String) -> FocusRequester,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val textStyle = LocalTextStyle.current.copy(
        fontFamily = lyricFont ?: LocalTextStyle.current.fontFamily,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
        fontSize = if (isCompact) 15.sp else 15.5.sp,
        lineHeight = if (isCompact) 21.sp else 23.sp,
        letterSpacing = 0.3.sp,
        platformStyle = platformNoFontPaddingStyle(),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both
        )
    )
    val hPad = 6.dp
    val vPad = if (isCompact) 6.dp else 5.dp

    // Lightweight read-only Text when inactive: keeps 0–1 BasicTextFields mounted on screen at a time
    if (!isActive) {
        val clickSrc = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .then(if (PlatformInfo.isDesktop) Modifier.desktopHandCursor() else Modifier)
                .clickable(interactionSource = clickSrc, indication = null) { onActivate() }
                .padding(horizontal = hPad, vertical = vPad)
        ) {
            Text(
                text = value.ifEmpty { placeholder },
                style = if (value.isEmpty()) {
                    textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                } else {
                    textStyle
                }
            )
        }
        return
    }

    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    var hasBeenFocused by remember(lineId) { mutableStateOf(false) }
    LaunchedEffect(focused, lineId) {
        if (focused) {
            hasBeenFocused = true
            onLineFocused(lineId)
        } else if (hasBeenFocused) {
            onDeactivate()
        }
    }
    val fr = remember(lineId) { focusRequesterFor(lineId) }
    var tfv by remember(lineId) { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (tfv.text != value) {
        val clampedStart = tfv.selection.start.coerceIn(0, value.length)
        val clampedEnd = tfv.selection.end.coerceIn(0, value.length)
        tfv = TextFieldValue(text = value, selection = TextRange(clampedStart, clampedEnd))
    }
    var textLayout by remember(lineId) { mutableStateOf<TextLayoutResult?>(null) }

    // Auto-focus immediately when this row activates (tap or keyboard nav)
    LaunchedEffect(lineId) {
        delay(16L)
        tfv = tfv.copy(selection = TextRange(tfv.text.length))
        runCatching { fr.requestFocus() }
        if (pendingFocusLineId == lineId) {
            onPendingFocusConsumed()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (focused) primaryColor.copy(alpha = 0.06f) else Color.Transparent)
            .then(
                if (focused) Modifier.drawBehind {
                    val sw = 1.5.dp.toPx()
                    drawLine(
                        primaryColor,
                        Offset(0f, size.height - sw / 2f),
                        Offset(size.width, size.height - sw / 2f),
                        strokeWidth = sw
                    )
                } else Modifier
            )
            .padding(horizontal = hPad, vertical = vPad)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = textStyle.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
            )
        }
        BasicTextField(
            value = tfv,
            onValueChange = { next ->
                tfv = next
                if (next.text != value) {
                    onLineFocused(lineId)
                    onValueChange(next.text)
                }
            },
            onTextLayout = { textLayout = it },
            interactionSource = interactionSource,
            textStyle = textStyle,
            cursorBrush = SolidColor(primaryColor),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(fr)
                .then(
                    if (PlatformInfo.isDesktop || !isCompact) {
                        Modifier.onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            // Never hijack keys while IME composition is active
                            if (tfv.composition != null) return@onPreviewKeyEvent false
                            val noMods = !ev.isShiftPressed && !ev.isCtrlPressed && !ev.isAltPressed
                            when {
                                ev.key == Key.Enter && noMods -> {
                                    val idx = visibleLineOrder.indexOf(lineId)
                                    if (idx >= 0 && idx + 1 < visibleLineOrder.size) {
                                        onNavigateToLine(visibleLineOrder[idx + 1])
                                        true
                                    } else false
                                }
                                ev.key == Key.Tab && !ev.isCtrlPressed && !ev.isAltPressed -> {
                                    val idx = visibleLineOrder.indexOf(lineId)
                                    val nextIdx = if (ev.isShiftPressed) idx - 1 else idx + 1
                                    if (nextIdx in visibleLineOrder.indices) {
                                        onNavigateToLine(visibleLineOrder[nextIdx])
                                        true
                                    } else false
                                }
                                ev.key == Key.DirectionUp && noMods -> {
                                    val idx = visibleLineOrder.indexOf(lineId)
                                    if (idx <= 0) return@onPreviewKeyEvent false
                                    val cursor = tfv.selection.start.coerceIn(0, tfv.text.length)
                                    val onFirstLine = textLayout?.let { lr ->
                                        lr.lineCount <= 1 || lr.getLineForOffset(cursor) == 0
                                    } ?: !tfv.text.substring(0, cursor).contains('\n')
                                    if (onFirstLine) {
                                        onNavigateToLine(visibleLineOrder[idx - 1])
                                        true
                                    } else false
                                }
                                ev.key == Key.DirectionDown && noMods -> {
                                    val idx = visibleLineOrder.indexOf(lineId)
                                    if (idx < 0 || idx + 1 >= visibleLineOrder.size) return@onPreviewKeyEvent false
                                    val cursor = tfv.selection.end.coerceIn(0, tfv.text.length)
                                    val onLastLine = textLayout?.let { lr ->
                                        lr.lineCount <= 1 || lr.getLineForOffset(cursor) >= lr.lineCount - 1
                                    } ?: !tfv.text.substring(cursor).contains('\n')
                                    if (onLastLine) {
                                        onNavigateToLine(visibleLineOrder[idx + 1])
                                        true
                                    } else false
                                }
                                else -> false
                            }
                        }
                    } else {
                        Modifier
                    }
                )
        )
    }
}


@Composable
private fun EditorSectionHeaderSlice(
    block: LyricBlock.SectionBlock,
    hasBodyRows: Boolean,
    isCompact: Boolean,
    borderCol: Color,
    modifier: Modifier = Modifier,
    actions: EditorRowActions
) {
    var secMenuOpen by remember(block.id) { mutableStateOf(false) }
    val padH = if (isCompact) 12.dp else 16.dp
    val padV = if (isCompact) 12.dp else 14.dp
    val edge = if (block.collapsed || !hasBodyRows) SliceEdge.Full else SliceEdge.Top

    StanzaSliceFrame(
        edge = edge,
        cornerRadius = 22.dp,
        backgroundColor = MaterialTheme.colorScheme.surfaceContainerLow,
        borderColor = borderCol,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = padH, end = padH, top = padV, bottom = if (edge == SliceEdge.Full) padV else 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    LucideIcons.Layers,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                BasicTextField(
                    value = block.title,
                    onValueChange = { nextTitle -> actions.onMutateSectionTitle(block.id, nextTitle) },
                    textStyle = LocalTextStyle.current.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.Bold,
                        fontSize = 14.sp
                    ),
                    singleLine = true,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeaderActionIcon(
                    icon = LucideIcons.ChevronUp,
                    iconRotationDeg = if (block.collapsed) 180f else 0f,
                    tooltip = if (block.collapsed) "展开分区" else "折叠分区",
                    isCompact = isCompact,
                    onClick = { actions.onToggleSectionCollapse(block.id) }
                )
                Box {
                    HeaderActionIcon(
                        icon = LucideIcons.MoreVertical,
                        tooltip = "更多分区操作",
                        isCompact = isCompact,
                        onClick = { secMenuOpen = true }
                    )
                    ExpressiveDropdownMenu(
                        expanded = secMenuOpen,
                        onDismissRequest = { secMenuOpen = false },
                        minWidth = 216.dp
                    ) {
                        ExpressiveMenuRow(
                            icon = LucideIcons.ClipboardPaste,
                            label = "粘贴译文自动对应（整区）",
                            onClick = {
                                secMenuOpen = false
                                actions.onRequestPasteAlignSection(block)
                            }
                        )
                        ExpressiveMenuRow(
                            icon = LucideIcons.Plus,
                            label = "添加子段落",
                            onClick = {
                                secMenuOpen = false
                                actions.onAddStanza(block.id)
                            }
                        )
                        ExpressiveMenuRow(
                            icon = LucideIcons.ArrowLeftRight,
                            label = "解散分区（保留段落）",
                            onClick = {
                                secMenuOpen = false
                                actions.onDissolveSection(block.id)
                            }
                        )
                        ExpressiveMenuRow(
                            icon = LucideIcons.Trash2,
                            label = "删除分区与歌词",
                            tint = MaterialTheme.colorScheme.error,
                            onClick = {
                                secMenuOpen = false
                                actions.onRequestDeleteSection(block)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StanzaMoreMenuIcon(
    row: EditorLazyRow.StanzaHeader,
    isCompact: Boolean,
    actions: EditorRowActions
) {
    var moreMenuExpanded by remember(row.blockId, row.stanza.id) { mutableStateOf(false) }
    Box {
        HeaderActionIcon(
            icon = LucideIcons.MoreVertical,
            tooltip = "更多段落操作",
            isCompact = isCompact,
            onClick = { moreMenuExpanded = true }
        )
        ExpressiveDropdownMenu(
            expanded = moreMenuExpanded,
            onDismissRequest = { moreMenuExpanded = false },
            minWidth = 208.dp
        ) {
            ExpressiveMenuRow(
                icon = LucideIcons.ClipboardPaste,
                label = "粘贴译文自动对应",
                onClick = {
                    moreMenuExpanded = false
                    actions.onRequestPasteAlignStanza(row.stanza)
                }
            )
            ExpressiveMenuRow(
                icon = LucideIcons.RefreshCw,
                label = "重新自动注音本段",
                onClick = {
                    moreMenuExpanded = false
                    actions.onRequestReAnnotateStanza(row.blockId, row.stanza)
                }
            )
            if (!row.isInSection) {
                ExpressiveMenuRow(
                    icon = LucideIcons.FolderPlus,
                    label = "收入分区…",
                    onClick = {
                        moreMenuExpanded = false
                        actions.onRequestGroupIntoSection(row.blockId)
                    }
                )
                if (row.canMergeSectionUp) {
                    ExpressiveMenuRow(
                        icon = LucideIcons.ArrowUpToLine,
                        label = "并入上方分区",
                        onClick = {
                            moreMenuExpanded = false
                            actions.onMergeIntoSectionUp(row.blockId)
                        }
                    )
                }
                if (row.canMergeSectionDown) {
                    ExpressiveMenuRow(
                        icon = LucideIcons.ArrowDown,
                        label = "并入下方分区",
                        onClick = {
                            moreMenuExpanded = false
                            actions.onMergeIntoSectionDown(row.blockId)
                        }
                    )
                }
            } else {
                ExpressiveMenuRow(
                    icon = LucideIcons.ArrowLeftRight,
                    label = "移出分区",
                    onClick = {
                        moreMenuExpanded = false
                        actions.onExtractFromSection(row.blockId, row.stanza.id)
                    }
                )
            }
            if (row.canMergeUp) {
                ExpressiveMenuRow(
                    icon = LucideIcons.ArrowUpToLine,
                    label = "合并到上一段",
                    onClick = {
                        moreMenuExpanded = false
                        actions.onMergeWithPrevious(row.blockId, row.stanza.id)
                    }
                )
            }
            ExpressiveMenuRow(
                icon = LucideIcons.Trash2,
                label = "删除段落",
                tint = MaterialTheme.colorScheme.error,
                onClick = {
                    moreMenuExpanded = false
                    actions.onRequestDeleteStanza(row.blockId, row.stanza)
                }
            )
        }
    }
}

@Composable
private fun EditorStanzaHeaderSlice(
    row: EditorLazyRow.StanzaHeader,
    isCompact: Boolean,
    stanzaCorner: androidx.compose.ui.unit.Dp,
    cellBg: Color,
    borderCol: Color,
    stanzaSavingEdit: Boolean,
    actions: EditorRowActions
) {
    val stanza = row.stanza
    val chevronRotation by animateFloatAsState(
        targetValue = if (stanza.collapsed) 180f else 0f,
        animationSpec = tween(220, easing = ExpressiveSlideEasing),
        label = "stanzaChevron"
    )
    val edge = if (stanza.collapsed || !row.hasBodyRows) SliceEdge.Full else SliceEdge.Top

    if (!isCompact) {
        DesktopPairedColumnsLayout(
            edge = edge,
            cornerRadius = stanzaCorner,
            leftBg = cellBg,
            rightBg = cellBg,
            borderColor = borderCol,
            dividerColor = Color.Transparent,
            leftPadTop = 8.dp,
            leftPadBottom = 8.dp,
            leftPadH = 14.dp,
            rightPadTop = 8.dp,
            rightPadBottom = 8.dp,
            rightPadH = 14.dp,
            leftContent = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stanza.title.ifBlank { "段落" },
                        fontSize = 12.sp,
                        fontWeight = if (PlatformInfo.isDesktop) FontWeight.Medium else FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        HeaderActionIcon(
                            icon = if (row.isEditing) LucideIcons.Check else LucideIcons.Pencil,
                            tooltip = if (row.isEditing) "保存原歌词" else "编辑本段原歌词",
                            isCompact = false,
                            active = row.isEditing,
                            enabled = !stanzaSavingEdit,
                            onClick = {
                                if (row.isEditing) actions.onSaveEditStanza(row.blockId, stanza)
                                else actions.onStartEditStanza(row.blockId, stanza)
                            }
                        )
                        HeaderActionIcon(
                            icon = LucideIcons.Languages,
                            tooltip = "DeepL 直译本段",
                            isCompact = false,
                            onClick = { actions.onOpenDeepLStanza(row.blockId, stanza) }
                        )
                        HeaderActionIcon(
                            icon = LucideIcons.Sparkles,
                            tooltip = "整段操作",
                            isCompact = false,
                            onClick = { actions.onOpenStanzaMenu(row.blockId, stanza) }
                        )
                        HeaderActionIcon(
                            icon = LucideIcons.ChevronUp,
                            iconRotationDeg = chevronRotation,
                            tooltip = if (stanza.collapsed) "展开" else "折叠",
                            isCompact = false,
                            onClick = { actions.onToggleStanzaCollapse(row.blockId, stanza.id) }
                        )
                        StanzaMoreMenuIcon(row, isCompact = false, actions = actions)
                    }
                }
            },
            rightContent = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${stanza.title.ifBlank { "段落" }} · 译文",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HeaderActionIcon(
                        icon = LucideIcons.ChevronUp,
                        iconRotationDeg = chevronRotation,
                        tooltip = if (stanza.collapsed) "展开" else "折叠",
                        isCompact = false,
                        onClick = { actions.onToggleStanzaCollapse(row.blockId, stanza.id) }
                    )
                }
            }
        )
    } else {
        StanzaSliceFrame(
            edge = edge,
            cornerRadius = stanzaCorner,
            backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
            borderColor = borderCol,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stanza.title.ifBlank { "段落" },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    HeaderActionIcon(
                        icon = if (row.isEditing) LucideIcons.Check else LucideIcons.Pencil,
                        tooltip = if (row.isEditing) "保存原歌词" else "编辑本段原歌词",
                        isCompact = true,
                        active = row.isEditing,
                        enabled = !stanzaSavingEdit,
                        onClick = {
                            if (row.isEditing) actions.onSaveEditStanza(row.blockId, stanza)
                            else actions.onStartEditStanza(row.blockId, stanza)
                        }
                    )
                    HeaderActionIcon(
                        icon = LucideIcons.Languages,
                        tooltip = "DeepL 直译本段",
                        isCompact = true,
                        onClick = { actions.onOpenDeepLStanza(row.blockId, stanza) }
                    )
                    HeaderActionIcon(
                        icon = LucideIcons.Sparkles,
                        tooltip = "整段操作",
                        isCompact = true,
                        onClick = { actions.onOpenStanzaMenu(row.blockId, stanza) }
                    )
                    HeaderActionIcon(
                        icon = LucideIcons.ChevronUp,
                        iconRotationDeg = chevronRotation,
                        tooltip = if (stanza.collapsed) "展开" else "折叠",
                        isCompact = true,
                        onClick = { actions.onToggleStanzaCollapse(row.blockId, stanza.id) }
                    )
                    StanzaMoreMenuIcon(row, isCompact = true, actions = actions)
                }
            }
        }
    }
}

@Composable
private fun EditorLyricLineSlice(
    row: EditorLazyRow.LyricLineItem,
    isCompact: Boolean,
    stanzaCorner: androidx.compose.ui.unit.Dp,
    cellBg: Color,
    borderCol: Color,
    dividerCol: Color,
    showRuby: Boolean,
    rubyFontScale: Float,
    rubyEditMode: Boolean,
    lyricFont: FontFamily?,
    isHighlighted: Boolean,
    lookupSpan: TextSpan?,
    selectionRange: IntRange?,
    isTranslationActive: Boolean,
    pendingFocusLineId: String?,
    visibleLineOrder: List<String>,
    actions: EditorRowActions
) {
    val line = row.line
    val edge = if (row.isLastInStanza) SliceEdge.Bottom else SliceEdge.Middle

    if (!isCompact) {
        val jpBg = if (isHighlighted) MaterialTheme.colorScheme.primaryContainer else cellBg
        DesktopPairedColumnsLayout(
            edge = edge,
            cornerRadius = stanzaCorner,
            leftBg = jpBg,
            rightBg = cellBg,
            borderColor = borderCol,
            dividerColor = dividerCol,
            leftPadTop = 7.dp,
            leftPadBottom = if (row.isLastInStanza) 14.dp else 7.dp,
            leftPadH = 16.dp,
            rightPadTop = 6.dp,
            rightPadBottom = if (row.isLastInStanza) 12.dp else 6.dp,
            rightPadH = 14.dp,
            leftContent = {
                RubyText(
                    segments = line.segments,
                    showRuby = showRuby,
                    rubyFontScale = rubyFontScale,
                    rubyEditMode = rubyEditMode,
                    highlightSpan = lookupSpan,
                    selectionRange = selectionRange,
                    baseFontSizeSp = 16.0f,
                    fontFamilyOverride = lyricFont,
                    modifier = Modifier.fillMaxWidth(),
                    onLookupClick = { fl, off, rect -> actions.onLookupClick(line.id, fl, off, rect) },
                    onEditSegment = { segIdx, _ -> actions.onEditSegment(row.blockId, row.stanzaId, line, segIdx) },
                    onLongPress = { fl, selText, rect -> actions.onLineLongPress(row.blockId, row.stanzaId, line, fl, selText, rect) },
                    onSelectionChange = { range -> actions.onSelectionChange(line.id, range) }
                )
            },
            rightContent = {
                TranslationField(
                    lineId = line.id,
                    value = line.translation,
                    placeholder = "输入译文…",
                    isCompact = false,
                    lyricFont = lyricFont,
                    isActive = isTranslationActive,
                    visibleLineOrder = visibleLineOrder,
                    pendingFocusLineId = pendingFocusLineId,
                    onPendingFocusConsumed = actions.onPendingFocusConsumed,
                    onActivate = { actions.onActivateTranslation(line.id) },
                    onDeactivate = { actions.onDeactivateTranslation(line.id) },
                    onNavigateToLine = actions.onNavigateToLine,
                    onLineFocused = actions.onLineFocused,
                    focusRequesterFor = actions.focusRequesterFor,
                    onValueChange = { next -> actions.onUpdateTranslation(row.blockId, row.stanzaId, line.id, next) }
                )
            }
        )
    } else {
        val bg = if (isHighlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else cellBg
        val zhBadgeStyle = LocalTextStyle.current.copy(
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            platformStyle = platformNoFontPaddingStyle(),
            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
        )
        StanzaSliceFrame(
            edge = edge,
            cornerRadius = stanzaCorner,
            backgroundColor = bg,
            borderColor = borderCol,
            topDividerColor = borderCol.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = 10.dp,
                        bottom = if (row.isLastInStanza) 10.dp else 4.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                RubyText(
                    segments = line.segments,
                    showRuby = showRuby,
                    rubyFontScale = rubyFontScale,
                    rubyEditMode = rubyEditMode,
                    highlightSpan = lookupSpan,
                    baseFontSizeSp = 15.5f,
                    fontFamilyOverride = lyricFont,
                    modifier = Modifier.fillMaxWidth(),
                    onLookupClick = { fl, off, rect -> actions.onLookupClick(line.id, fl, off, rect) },
                    onEditSegment = { segIdx, _ -> actions.onEditSegment(row.blockId, row.stanzaId, line, segIdx) },
                    onLongPress = { fl, selText, rect -> actions.onLineLongPress(row.blockId, row.stanzaId, line, fl, selText, rect) }
                )
                HorizontalDivider(color = dividerCol)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "译",
                        style = zhBadgeStyle,
                        modifier = Modifier.alignByBaseline()
                    )
                    TranslationField(
                        lineId = line.id,
                        value = line.translation,
                        placeholder = "点击输入译文…",
                        isCompact = true,
                        lyricFont = lyricFont,
                        isActive = isTranslationActive,
                        visibleLineOrder = visibleLineOrder,
                        pendingFocusLineId = pendingFocusLineId,
                        onPendingFocusConsumed = actions.onPendingFocusConsumed,
                        onActivate = { actions.onActivateTranslation(line.id) },
                        onDeactivate = { actions.onDeactivateTranslation(line.id) },
                        onNavigateToLine = actions.onNavigateToLine,
                        onLineFocused = actions.onLineFocused,
                        focusRequesterFor = actions.focusRequesterFor,
                        onValueChange = { next -> actions.onUpdateTranslation(row.blockId, row.stanzaId, line.id, next) },
                        modifier = Modifier.weight(1f).alignByBaseline()
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorStanzaEditHintSlice(
    isCompact: Boolean,
    cellBg: Color,
    borderCol: Color,
    dividerCol: Color
) {
    if (!isCompact) {
        Text(
            text = "Enter 拆行 · 行首退格合并 · 支持粘贴多行",
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp)
        )
    } else {
        StanzaSliceFrame(
            edge = SliceEdge.Middle,
            cornerRadius = 20.dp,
            backgroundColor = cellBg,
            borderColor = borderCol,
            topDividerColor = dividerCol,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Enter 拆行 · 行首退格合并 · 支持粘贴多行",
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun EditorStanzaEditDraftSlice(
    row: EditorLazyRow.StanzaEditDraftItem,
    isCompact: Boolean,
    cellBg: Color,
    borderCol: Color,
    lyricFont: FontFamily?,
    stanzaSavingEdit: Boolean,
    actions: EditorRowActions
) {
    val draft = row.draft
    val idx = row.draftIndex
    val dfr = remember(draft.lineId) { actions.draftFocusRequesterFor(draft.lineId) }

    if (!isCompact) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cellBg)
                        .border(1.dp, borderCol, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    BasicTextField(
                        value = draft.textFieldValue,
                        onValueChange = { v -> actions.onDraftTextChange(idx, v) },
                        textStyle = LocalTextStyle.current.copy(
                            fontFamily = lyricFont ?: LocalTextStyle.current.fontFamily,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(dfr)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    ev.key == Key.Enter && !ev.isShiftPressed -> {
                                        actions.onDraftEnterSplit(idx)
                                        true
                                    }
                                    ev.key == Key.Backspace && idx > 0 &&
                                        draft.textFieldValue.selection.collapsed &&
                                        draft.textFieldValue.selection.start == 0 -> {
                                        actions.onDraftBackspaceMerge(idx)
                                        true
                                    }
                                    else -> false
                                }
                            }
                    )
                }
                HeaderActionIcon(
                    icon = LucideIcons.Plus,
                    tooltip = "在下方插入一行",
                    isCompact = false,
                    onClick = { actions.onDraftInsertAfter(idx) }
                )
                if (idx > 0) {
                    HeaderActionIcon(
                        icon = LucideIcons.SeparatorHorizontal,
                        tooltip = "从此行拆分为新段落",
                        isCompact = false,
                        enabled = !stanzaSavingEdit,
                        onClick = {
                            actions.onDraftSplitStanzaAt(row.blockId, row.stanzaId, idx)
                        }
                    )
                }
                if (row.draftSize > 1) {
                    HeaderActionIcon(
                        icon = LucideIcons.X,
                        tooltip = "删除此行",
                        isCompact = false,
                        onClick = { actions.onDraftRemoveLine(idx) }
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(cellBg)
                    .border(1.dp, borderCol, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                BasicTextField(
                    value = draft.translation,
                    onValueChange = { v -> actions.onDraftTranslationChange(idx, v) },
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = lyricFont ?: LocalTextStyle.current.fontFamily,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        val zhBadgeStyle = LocalTextStyle.current.copy(
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            platformStyle = platformNoFontPaddingStyle(),
            lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
        )
        StanzaSliceFrame(
            edge = SliceEdge.Middle,
            cornerRadius = 20.dp,
            backgroundColor = cellBg,
            borderColor = borderCol,
            topDividerColor = borderCol.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(1.dp, borderCol, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        BasicTextField(
                            value = draft.textFieldValue,
                            onValueChange = { v -> actions.onDraftTextChange(idx, v) },
                            textStyle = LocalTextStyle.current.copy(
                                fontFamily = lyricFont ?: LocalTextStyle.current.fontFamily,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(dfr)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when {
                                        ev.key == Key.Enter && !ev.isShiftPressed -> {
                                            actions.onDraftEnterSplit(idx)
                                            true
                                        }
                                        ev.key == Key.Backspace && idx > 0 &&
                                            draft.textFieldValue.selection.collapsed &&
                                            draft.textFieldValue.selection.start == 0 -> {
                                            actions.onDraftBackspaceMerge(idx)
                                            true
                                        }
                                        else -> false
                                    }
                                }
                        )
                    }
                    HeaderActionIcon(
                        icon = LucideIcons.Plus,
                        tooltip = "在下方插入一行",
                        isCompact = true,
                        sizeDp = 26,
                        onClick = { actions.onDraftInsertAfter(idx) }
                    )
                    if (idx > 0) {
                        HeaderActionIcon(
                            icon = LucideIcons.SeparatorHorizontal,
                            tooltip = "从此行拆分为新段落",
                            isCompact = true,
                            sizeDp = 26,
                            enabled = !stanzaSavingEdit,
                            onClick = {
                                actions.onDraftSplitStanzaAt(row.blockId, row.stanzaId, idx)
                            }
                        )
                    }
                    if (row.draftSize > 1) {
                        HeaderActionIcon(
                            icon = LucideIcons.X,
                            tooltip = "删除此行",
                            isCompact = true,
                            sizeDp = 26,
                            onClick = { actions.onDraftRemoveLine(idx) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("译", style = zhBadgeStyle, modifier = Modifier.alignByBaseline())
                    Box(modifier = Modifier.weight(1f).alignByBaseline()) {
                        BasicTextField(
                            value = draft.translation,
                            onValueChange = { v -> actions.onDraftTranslationChange(idx, v) },
                            textStyle = LocalTextStyle.current.copy(
                                fontFamily = lyricFont ?: LocalTextStyle.current.fontFamily,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                                platformStyle = platformNoFontPaddingStyle()
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorStanzaEditFooterSlice(
    row: EditorLazyRow.StanzaEditFooter,
    isCompact: Boolean,
    stanzaCorner: androidx.compose.ui.unit.Dp,
    cellBg: Color,
    borderCol: Color,
    stanzaSavingEdit: Boolean,
    actions: EditorRowActions
) {
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (isCompact) 12.dp else 4.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ExpressiveOutlinedButton(
                text = "新增一行",
                icon = LucideIcons.Plus,
                height = 32.dp,
                onClick = actions.onDraftAddLine
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ExpressiveOutlinedButton(
                    text = "取消",
                    height = 32.dp,
                    enabled = !stanzaSavingEdit,
                    onClick = actions.onCancelEditStanza
                )
                ExpressiveFilledButton(
                    text = if (stanzaSavingEdit) "保存中…" else "保存原歌词",
                    icon = LucideIcons.Check,
                    height = 32.dp,
                    enabled = !stanzaSavingEdit,
                    onClick = { actions.onSaveEditStanza(row.blockId, row.stanza) }
                )
            }
        }
    }
    if (!isCompact) {
        content()
    } else {
        StanzaSliceFrame(
            edge = SliceEdge.Bottom,
            cornerRadius = stanzaCorner,
            backgroundColor = cellBg,
            borderColor = borderCol,
            topDividerColor = borderCol.copy(alpha = 0.6f),
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}
