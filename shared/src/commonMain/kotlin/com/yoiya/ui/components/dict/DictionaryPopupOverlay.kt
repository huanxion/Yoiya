package com.yoiya.ui.components.dict

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonObject
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.app.model.buildDictWebSearchUrl
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.rememberExternalUrlOpener
import com.yoiya.ui.platform.rememberJapaneseSpeaker
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.theme.YoiyaRadius
import kotlin.math.roundToInt

/**
 * Fushi-style anchored dictionary floating card rendered inside the host Box
 * with springy open/close motion aligned to the app's MD3 Expressive curves.
 * Desktop uses pure-Compose Skia OSR so scale/alpha transitions and 22dp corners
 * render pixel-accurately with zero SwingPanel artifacts.
 */
@Composable
fun DictionaryPopupOverlay(
    open: Boolean,
    store: AppStore,
    isCompact: Boolean,
    anchorRectInRoot: Rect?,
    loading: Boolean,
    payload: DictLookupPayload?,
    canNavigateBack: Boolean = false,
    onNavigateBack: (() -> Unit)? = null,
    onClose: () -> Unit,
    onLookupTerm: (String) -> Unit,
    onDeepL: ((String) -> Unit)? = null,
    onAskAi: ((String) -> Unit)? = null
) {
    var mounted by remember { mutableStateOf(open) }
    var lastAnchorRect by remember { mutableStateOf(anchorRectInRoot) }
    var lastPayload by remember { mutableStateOf(payload) }
    val animProgress = remember { Animatable(if (open) 1f else 0f) }

    if (open) {
        lastAnchorRect = anchorRectInRoot
        if (payload != null) lastPayload = payload
    }

    LaunchedEffect(open) {
        if (open) {
            mounted = true
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = YoiyaMotion.PopupEnterEasing)
            )
        } else if (mounted) {
            animProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 140, easing = YoiyaMotion.PopupExitEasing)
            )
            mounted = false
        }
    }

    if (!mounted && !open) return

    val activeAnchor = if (open) anchorRectInRoot else lastAnchorRect
    val activePayload = if (open) payload else lastPayload
    val activeLookupWord = remember(activePayload) {
        activePayload?.entries?.firstOrNull()?.expression?.trim()?.takeIf { it.isNotEmpty() }
            ?: activePayload?.matchedSpan?.text?.trim()?.takeIf { it.isNotEmpty() }
            ?: activePayload?.query?.trim()?.takeIf { it.isNotEmpty() }
            ?: ""
    }

    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    val speaker = rememberJapaneseSpeaker()
    val openUrl = rememberExternalUrlOpener()

    var hostOrigin by remember { mutableStateOf(Offset.Zero) }
    var manualFlip by remember { mutableStateOf(false) }

    LaunchedEffect(anchorRectInRoot) {
        manualFlip = false
    }
    LaunchedEffect(open) {
        if (open) {
            store.ensureDictStylesLoaded()
            store.loadDictUserData()
        }
    }

    val fontScale = store.settings.dictPopupFontScale.coerceIn(0.84f, 1.24f)
    fun adjustScale(delta: Float) {
        val next = (((fontScale + delta) * 100f).roundToInt() / 100f).coerceIn(0.84f, 1.24f)
        val patch = JsonObject().apply { addProperty("dictPopupFontScale", next) }
        store.updateSettings({ it.copy(dictPopupFontScale = next) }, patch)
    }

    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { hostOrigin = it.positionInRoot() }
    ) {
        val containerWPx = with(density) { maxWidth.toPx() }
        val containerHPx = with(density) { maxHeight.toPx() }
        val safeTopPx = with(density) { (statusTopDp + 10.dp).toPx() }
        val safeBottomPx = containerHPx - with(density) { (navBottomDp + 10.dp).toPx() }
        val gapPx = with(density) { 10.dp.toPx() }

        val popupWidthPx = if (isCompact) {
            (containerWPx - with(density) { 20.dp.toPx() }).coerceAtLeast(with(density) { 280.dp.toPx() })
        } else {
            minOf(with(density) { 460.dp.toPx() }, containerWPx - with(density) { 24.dp.toPx() })
        }
        val maxCapPx = (containerHPx * 0.52f).coerceAtLeast(with(density) { 220.dp.toPx() })

        val localAnchor = activeAnchor?.translate(-hostOrigin.x, -hostOrigin.y)
        val leftPx: Float
        val topPx: Float
        val heightPx: Float
        val placeBelowFlag: Boolean

        if (localAnchor != null && localAnchor.width > 0f && localAnchor.height > 0f) {
            leftPx = if (isCompact) {
                with(density) { 10.dp.toPx() }
            } else {
                localAnchor.left.coerceIn(
                    with(density) { 12.dp.toPx() },
                    (containerWPx - popupWidthPx - with(density) { 12.dp.toPx() }).coerceAtLeast(12f)
                )
            }
            val spaceBelow = safeBottomPx - (localAnchor.bottom + gapPx)
            val spaceAbove = (localAnchor.top - gapPx) - safeTopPx
            val minThreshold = with(density) { 240.dp.toPx() }
            val defaultBelow = spaceBelow >= minThreshold || spaceBelow >= spaceAbove
            placeBelowFlag = if (manualFlip) !defaultBelow else defaultBelow

            if (placeBelowFlag) {
                heightPx = minOf(maxCapPx, spaceBelow).coerceAtLeast(with(density) { 160.dp.toPx() })
                topPx = (localAnchor.bottom + gapPx).coerceIn(safeTopPx, (safeBottomPx - heightPx).coerceAtLeast(safeTopPx))
            } else {
                heightPx = minOf(maxCapPx, spaceAbove).coerceAtLeast(with(density) { 160.dp.toPx() })
                topPx = (localAnchor.top - gapPx - heightPx).coerceIn(safeTopPx, (safeBottomPx - heightPx).coerceAtLeast(safeTopPx))
            }
        } else {
            placeBelowFlag = true
            leftPx = if (isCompact) {
                with(density) { 10.dp.toPx() }
            } else {
                ((containerWPx - popupWidthPx) / 2f).coerceAtLeast(12f)
            }
            heightPx = minOf(maxCapPx, safeBottomPx - safeTopPx - with(density) { 48.dp.toPx() })
                .coerceAtLeast(with(density) { 220.dp.toPx() })
            topPx = safeTopPx + with(density) { 36.dp.toPx() }
        }

        val widthDp = with(density) { popupWidthPx.toDp() }
        val heightDp = with(density) { heightPx.toDp() }
        val p = animProgress.value
        val clampedAlpha = p.coerceIn(0f, 1f)
        val scale = if (open) 0.93f + 0.07f * p else 0.95f + 0.05f * p
        val maxShiftPx = with(density) { (if (open) 14.dp else 8.dp).toPx() }
        val slideYPx = (if (placeBelowFlag) -1f else 1f) * maxShiftPx * (1f - clampedAlpha)

        // Transparent tap-outside dismiss layer so lyrics stay completely crisp
        if (open) {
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
        }

        val popupShape = RoundedCornerShape(YoiyaRadius.Pane)
        val popupBg = MaterialTheme.colorScheme.surfaceContainerLowest
        Surface(
            modifier = Modifier
                .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                .width(widthDp)
                .height(heightDp)
                .graphicsLayer {
                    alpha = clampedAlpha
                    scaleX = scale
                    scaleY = scale
                    translationY = slideYPx
                    transformOrigin = TransformOrigin(0.5f, if (placeBelowFlag) 0f else 1f)
                    shape = popupShape
                    shadowElevation = (14.dp * clampedAlpha).toPx()
                    clip = true
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = popupShape,
            color = popupBg,
            border = YoiyaBorder.cardBorder(lightAlpha = 0.42f, darkAlpha = 0.55f),
            shadowElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Fushi-style slim top bar: [ ← | A- | A+ | ⇅ | 🌐 | 🔍 ] ... [ × ]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (canNavigateBack && onNavigateBack != null) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onNavigateBack)
                                    .desktopHandCursor(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    LucideIcons.ArrowLeft,
                                    contentDescription = "返回上一词",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { adjustScale(-0.08f) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .desktopHandCursor(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("A−", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { adjustScale(0.08f) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .desktopHandCursor(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("A+", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (activeAnchor != null) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { manualFlip = !manualFlip }
                                    .desktopHandCursor(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    LucideIcons.ArrowUpDown,
                                    contentDescription = "上下翻转",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (activeLookupWord.isNotEmpty()) {
                            DesktopTooltip("在浏览器中搜索") {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val url = buildDictWebSearchUrl(
                                                word = activeLookupWord,
                                                engine = store.settings.dictWebSearchEngine,
                                                customUrl = store.settings.dictWebSearchCustomUrl,
                                                appendImi = store.settings.dictWebSearchAppendImi
                                            )
                                            openUrl(url)
                                        }
                                        .desktopHandCursor(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        LucideIcons.Globe,
                                        contentDescription = "在浏览器中搜索",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            DesktopTooltip("在语料检索中查找") {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            onClose()
                                            store.openCorpusSearchPrefill(activeLookupWord)
                                        }
                                        .desktopHandCursor(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        LucideIcons.Search,
                                        contentDescription = "在语料检索中查找",
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable(onClick = onClose)
                            .desktopHandCursor(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            LucideIcons.X,
                            contentDescription = "关闭",
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(bottomStart = YoiyaRadius.Pane, bottomEnd = YoiyaRadius.Pane))
                ) {
                    when {
                        activePayload != null -> Column(modifier = Modifier.fillMaxSize()) {
                            if (loading) {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().height(2.dp)
                                )
                            }
                            DictHtmlWebView(
                                payload = activePayload,
                                dictStyles = store.dictStyles,
                                savedKeys = store.savedVocabKeys,
                                compact = true,
                                compactMeta = store.settings.dictCompactMeta,
                                expandMode = store.settings.dictExpandMode,
                                fontScale = fontScale,
                                showAskAi = onAskAi != null,
                                showDeepL = onDeepL != null,
                                containerColor = popupBg,
                                bottomContentPaddingDp = 12,
                                horizontalContentPaddingDp = 12,
                                slotKey = "popup",
                                dictsDir = store.repository.localDb.dictsDir,
                                legacyFushiDictsDir = store.repository.localDb.fushiDictsDir,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                onLookupTerm = onLookupTerm,
                                onToggleSave = { expr, reading, summary ->
                                    store.toggleSavedVocab(expr, reading, summary)
                                },
                                onSpeak = speaker,
                                onCopy = { text ->
                                    clipboard.setText(AnnotatedString(text))
                                    store.notify("已复制「$text」")
                                },
                                onAskAi = onAskAi?.let { cb ->
                                    { word ->
                                        cb(word)
                                        onClose()
                                    }
                                },
                                onDeepL = onDeepL?.let { cb ->
                                    { word ->
                                        cb(word)
                                        onClose()
                                    }
                                },
                                onOpenExternalUrl = openUrl
                            )
                        }
                        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        }
                        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "本地词典暂无结果",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
