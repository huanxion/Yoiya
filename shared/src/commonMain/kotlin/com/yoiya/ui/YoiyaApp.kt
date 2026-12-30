package com.yoiya.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.yoiya.ui.components.CoverImage
import com.yoiya.ui.components.ExpressiveOverlayController
import com.yoiya.ui.components.ExpressiveOverlayHost
import com.yoiya.ui.components.LocalCoverRevision
import com.yoiya.ui.components.LocalExpressiveOverlayController
import com.yoiya.ui.components.NewSongOverlay
import com.yoiya.ui.navigation.ExpressivePageTransition
import com.yoiya.ui.navigation.LocalPageActive
import com.yoiya.ui.navigation.NavigationShell
import com.yoiya.app.model.AppSettings
import com.yoiya.app.model.ResolvedThemeSeedInfo
import com.yoiya.app.model.SystemAccentInfo
import com.yoiya.ui.platform.PlatformInfo
import com.yoiya.ui.platform.extractCoverColor
import com.yoiya.ui.platform.rememberSystemAccent
import com.yoiya.ui.screens.DictionaryScreen
import com.yoiya.ui.screens.EditorScreen
import com.yoiya.ui.screens.ProjectsScreen
import com.yoiya.ui.screens.ProjectsScrollStates
import com.yoiya.ui.screens.SearchScreen
import com.yoiya.ui.screens.SettingsScreen
import com.yoiya.ui.screens.packs.RecommendedPackCenterDialog
import com.yoiya.ui.state.ActiveEditorTarget
import com.yoiya.ui.state.AppStore
import com.yoiya.ui.state.NavTab
import com.yoiya.ui.theme.LocalMobileDockMetrics
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaThemeParams
import com.yoiya.ui.theme.YoiyaThemeTransitionHost
import com.yoiya.ui.theme.computeMobileDockMetrics

@Composable
fun YoiyaApp(
    store: AppStore,
    onSystemBarStyleChanged: ((surfaceColor: Color, isDark: Boolean) -> Unit)? = null
) {
    val systemAccent = rememberSystemAccent()
    val s = store.settings
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        store.loadInitial()
    }

    // Extract cover seed color from the most recently opened song with a cover
    val lastCover = store.lastCoverColorState
    LaunchedEffect(
        s.colorSource,
        lastCover?.projectId,
        lastCover?.coverUrl,
        lastCover?.title,
        store.coverRevision
    ) {
        if (s.colorSource == "cover" && lastCover != null && lastCover.coverUrl.isNotBlank()) {
            val extracted = extractCoverColor(
                coverUrl = lastCover.coverUrl,
                coversDir = store.repository.coversDir,
                coverRevision = store.coverRevision
            )
            if (extracted != null) {
                store.applyExtractedCoverColor(
                    projectId = lastCover.projectId,
                    coverUrl = lastCover.coverUrl,
                    title = lastCover.title,
                    seedHex = extracted.hex,
                    isAchromatic = extracted.isAchromatic
                )
            }
        }
    }

    val isDark = when (s.themeMode) {
        "dark" -> true
        "light" -> false
        else -> systemAccent.isDark
    }

    val resolvedThemeInfo = resolveThemeSeedInfo(
        settings = s,
        systemAccent = systemAccent,
        lastCover = lastCover
    )

    val snackbarMsg = store.snackbarMessage
    LaunchedEffect(store.snackbarId, snackbarMsg) {
        if (!snackbarMsg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(snackbarMsg)
            store.clearSnackbar()
        }
    }

    val appDensity = LocalDensity.current
    val isMobileImeVisible = !PlatformInfo.isDesktop && WindowInsets.ime.getBottom(appDensity) > 0
    val hideMobileDock = store.editorTarget != null ||
        store.newSongOpen ||
        (store.tab == NavTab.Search && isMobileImeVisible)
    val hasEditorFloatingDock = !PlatformInfo.isDesktop &&
        store.editorTarget != null &&
        !store.newSongOpen &&
        !s.editorToolbarShowLabels

    val overlayController = remember { ExpressiveOverlayController() }
    DisposableEffect(store, overlayController) {
        val handler: () -> Boolean = { overlayController.dismissTop() }
        store.overlayBackHandler = handler
        onDispose {
            if (store.overlayBackHandler === handler) {
                store.overlayBackHandler = null
            }
        }
    }

    val themeParams = remember(
        resolvedThemeInfo.hex,
        isDark,
        s.colorVariant,
        resolvedThemeInfo.isAchromatic,
        resolvedThemeInfo.useNativeAndroidDynamic,
        systemAccent.revision
    ) {
        YoiyaThemeParams(
            seedHex = resolvedThemeInfo.hex,
            isDark = isDark,
            variant = s.colorVariant,
            isAchromaticSeed = resolvedThemeInfo.isAchromatic,
            useNativeDynamicScheme = resolvedThemeInfo.useNativeAndroidDynamic,
            nativeRefreshKey = systemAccent.revision
        )
    }

    YoiyaThemeTransitionHost(
        targetParams = themeParams,
        animateEnabled = store.settingsLoaded,
        onSystemBarStyleChanged = onSystemBarStyleChanged
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val dockMetrics = remember(maxWidth) { computeMobileDockMetrics(maxWidth) }
        val snackbarBottomPadding = when {
            PlatformInfo.isDesktop -> 12.dp
            !hideMobileDock -> dockMetrics.snackbarBottomClearance
            hasEditorFloatingDock -> dockMetrics.editorFloatingBtnSize + 38.dp
            else -> 12.dp
        }
        CompositionLocalProvider(
            LocalCoverRevision provides store.coverRevision,
            LocalMobileDockMetrics provides dockMetrics,
            LocalExpressiveOverlayController provides overlayController
        ) {
        Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = snackbarBottomPadding)
                )
            }
        ) { _ ->
            NavigationShell(
                tab = store.tab,
                onSelectTab = { store.selectTab(it) },
                onNewSongClick = { store.setNewSongModalOpen(true) },
                hideMobileDock = hideMobileDock
            ) { isCompact ->
                val projectGridState = rememberLazyGridState()
                val refGridState = rememberLazyGridState()
                val projectListState = rememberLazyListState()
                val refListState = rememberLazyListState()
                val projectsScrollStates = remember(projectGridState, refGridState, projectListState, refListState) {
                    ProjectsScrollStates(
                        projectGridState = projectGridState,
                        refGridState = refGridState,
                        projectListState = projectListState,
                        refListState = refListState
                    )
                }

                var hostOrigin by remember { mutableStateOf(Offset.Zero) }
                val hostOriginRef = remember { arrayOf(Offset.Zero) }
                var hostSize by remember { mutableStateOf(IntSize.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInRoot()
                            hostOrigin = pos
                            hostOriginRef[0] = pos
                            hostSize = coords.size
                        }
                ) {
                    val activeTarget = store.editorTarget
                    val editorVisibleNow = store.isEditorVisible
                    val focusManager = LocalFocusManager.current
                    var prevEditorVisible by remember { mutableStateOf(editorVisibleNow) }
                    LaunchedEffect(editorVisibleNow) {
                        if (prevEditorVisible && !editorVisibleNow) {
                            focusManager.clearFocus(force = true)
                        }
                        prevEditorVisible = editorVisibleNow
                    }
                    LaunchedEffect(store.newSongOpen) {
                        if (store.newSongOpen) {
                            focusManager.clearFocus(force = true)
                        }
                    }
                    var mountedTarget by remember { mutableStateOf<ActiveEditorTarget?>(null) }
                    val animProgress = remember { Animatable(0f) }
                    var isAnimating by remember { mutableStateOf(false) }
                    var isClosing by remember { mutableStateOf(false) }
                    var exitAsCrossTab by remember { mutableStateOf(false) }
                    var headerCoverBoundsInHost by remember { mutableStateOf<Rect?>(null) }
                    val liveCardRectsInHost = remember { mutableMapOf<String, Rect>() }
                    val liveCoverRectsInHost = remember { mutableMapOf<String, Rect>() }
                    val enterCurve = remember(isCompact) {
                        if (isCompact) CubicBezierEasing(0.26f, 0.0f, 0.14f, 1.0f)
                        else CubicBezierEasing(0.34f, 0.0f, 0.14f, 1.0f)
                    }
                    val exitCurve = remember(isCompact) {
                        if (isCompact) CubicBezierEasing(0.26f, 0.0f, 0.12f, 1.0f)
                        else CubicBezierEasing(0.30f, 0.0f, 0.12f, 1.0f)
                    }
                    val dockCurve = remember { CubicBezierEasing(0.24f, 0.0f, 0.14f, 1.0f) }
                    val enterFadeCurve = remember { CubicBezierEasing(0.25f, 0.0f, 0.20f, 1.0f) }
                    val exitFadeCurve = remember { CubicBezierEasing(0.25f, 0.0f, 0.20f, 1.0f) }
                    val onRegisterItemBounds = remember {
                        { id: String, cardR: Rect, covR: Rect ->
                            liveCardRectsInHost[id] = cardR
                            liveCoverRectsInHost[id] = covR
                        }
                    }
                    val onUnregisterItemBounds: (String) -> Unit = remember {
                        { id: String ->
                            liveCardRectsInHost.remove(id)
                            liveCoverRectsInHost.remove(id)
                            Unit
                        }
                    }
                    val onHeaderCoverBounds = remember {
                        { rect: Rect ->
                            headerCoverBoundsInHost = rect
                        }
                    }
                    val onExternalHeaderCoverBounds = remember {
                        { rect: Rect ->
                            val origin = hostOriginRef[0]
                            headerCoverBoundsInHost = rect.translate(-origin.x, -origin.y)
                        }
                    }

                    // 1x1 invisible shader warm-up so Skia compiles RoundRect + clipPath shader before first tap
                    Canvas(modifier = Modifier.size(1.dp)) {
                        val rr = RoundRect(0f, 0f, 1f, 1f, CornerRadius(0.5f, 0.5f))
                        val p = Path().apply { addRoundRect(rr) }
                        clipPath(p) { drawPath(p, Color.Transparent) }
                    }

                    LaunchedEffect(activeTarget?.projectId, activeTarget?.originTab, activeTarget?.highlightLineId) {
                        if (activeTarget != null) {
                            val sameSlot = mountedTarget?.projectId == activeTarget.projectId &&
                                mountedTarget?.originTab == activeTarget.originTab
                            mountedTarget = activeTarget
                            isClosing = false
                            exitAsCrossTab = false
                            store.editorClosingAnimating = false
                            if (!sameSlot) {
                                isAnimating = true
                                animProgress.snapTo(0f)
                                // Let Frame 0 compose, measure, and lay out EditorScreen + Single-Node RubyText
                                // BEFORE starting the 300ms animation clock, so zero frames of expand are lost!
                                withFrameNanos { }
                                animProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = 300,
                                        easing = LinearEasing
                                    )
                                )
                                isAnimating = false
                            } else if (animProgress.value < 0.999f) {
                                isAnimating = true
                                animProgress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(
                                        durationMillis = 200,
                                        easing = LinearEasing
                                    )
                                )
                                isAnimating = false
                            } else {
                                isAnimating = false
                            }
                        } else if (mountedTarget != null) {
                            val returningToOrigin = store.tab == mountedTarget!!.originTab
                            exitAsCrossTab = !returningToOrigin
                            isClosing = true
                            isAnimating = true
                            store.editorClosingAnimating = true
                            animProgress.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(
                                    durationMillis = if (exitAsCrossTab) 150 else 240,
                                    easing = LinearEasing
                                )
                            )
                            isAnimating = false
                            isClosing = false
                            exitAsCrossTab = false
                            store.editorClosingAnimating = false
                            mountedTarget = null
                            headerCoverBoundsInHost = null
                            store.flushDeferredProjectsRefresh()
                        }
                    }

                    val pendingOpen = activeTarget != null && (
                        mountedTarget?.projectId != activeTarget.projectId ||
                            mountedTarget?.originTab != activeTarget.originTab
                    )
                    val pendingClose = activeTarget == null && mountedTarget != null && !isClosing
                    val effMountedTarget = if (pendingOpen) activeTarget else mountedTarget
                    val effIsAnimating = pendingOpen || pendingClose || isAnimating
                    val effIsClosing = if (pendingOpen) false else (pendingClose || isClosing)
                    val effExitAsCrossTab = if (pendingClose && effMountedTarget != null) {
                        store.tab != effMountedTarget.originTab
                    } else exitAsCrossTab
                    var heroCoverReady by remember(effMountedTarget?.projectId) { mutableStateOf(false) }

                    // All 4 primary tabs are 100% native Compose Multiplatform and kept alive across switches
                    ExpressivePageTransition(
                        targetTab = store.tab,
                        isCompact = isCompact,
                        hostActive = true,
                        modifier = Modifier.fillMaxSize()
                    ) { activeTab ->
                        val tabOriginRef = remember { arrayOf(Offset.Zero) }
                        val onTabRegisterItemBounds = remember {
                            { id: String, cardR: Rect, covR: Rect ->
                                val origin = tabOriginRef[0]
                                onRegisterItemBounds(
                                    id,
                                    cardR.translate(-origin.x, -origin.y),
                                    covR.translate(-origin.x, -origin.y)
                                )
                            }
                        }
                        val onTabHeaderCoverBounds = remember {
                            { rect: Rect ->
                                val origin = tabOriginRef[0]
                                onHeaderCoverBounds(rect.translate(-origin.x, -origin.y))
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { coords ->
                                    tabOriginRef[0] = coords.positionInRoot()
                                }
                        ) {
                            when (activeTab) {
                                NavTab.Projects -> ProjectsScreen(
                                    store = store,
                                    isCompact = isCompact,
                                    scrollStates = projectsScrollStates,
                                    hiddenCoverProjectId = if (effIsAnimating && heroCoverReady) effMountedTarget?.projectId else null,
                                    onRegisterItemBounds = onTabRegisterItemBounds,
                                    onUnregisterItemBounds = onUnregisterItemBounds
                                )
                                NavTab.Dictionary -> DictionaryScreen(store, isCompact)
                                NavTab.Search -> SearchScreen(store, isCompact)
                                NavTab.Settings -> SettingsScreen(store, isCompact, resolvedThemeInfo)
                            }

                            if (PlatformInfo.isDesktop && effMountedTarget != null && effMountedTarget.originTab == activeTab) {
                                EditorContainerTransformOverlay(
                                    store = store,
                                    mt = effMountedTarget,
                                    isCompact = isCompact,
                                    hostOrigin = hostOrigin,
                                    hostSize = hostSize,
                                    animProgress = animProgress,
                                    pendingOpen = pendingOpen,
                                    isAnimating = effIsAnimating,
                                    isClosing = effIsClosing,
                                    exitAsCrossTab = effExitAsCrossTab,
                                    enterCurve = enterCurve,
                                    exitCurve = exitCurve,
                                    dockCurve = dockCurve,
                                    enterFadeCurve = enterFadeCurve,
                                    exitFadeCurve = exitFadeCurve,
                                    liveCardRectsInHost = liveCardRectsInHost,
                                    liveCoverRectsInHost = liveCoverRectsInHost,
                                    headerCoverBoundsInHost = headerCoverBoundsInHost,
                                    onHeaderCoverBounds = onTabHeaderCoverBounds,
                                    onHeroCoverReady = { heroCoverReady = true }
                                )
                            }
                        }
                    }

                    if (!PlatformInfo.isDesktop && effMountedTarget != null) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            CompositionLocalProvider(LocalPageActive provides true) {
                                EditorContainerTransformOverlay(
                                    store = store,
                                    mt = effMountedTarget,
                                    isCompact = isCompact,
                                    hostOrigin = hostOrigin,
                                    hostSize = hostSize,
                                    animProgress = animProgress,
                                    pendingOpen = pendingOpen,
                                    isAnimating = effIsAnimating,
                                    isClosing = effIsClosing,
                                    exitAsCrossTab = effExitAsCrossTab,
                                    enterCurve = enterCurve,
                                    exitCurve = exitCurve,
                                    dockCurve = dockCurve,
                                    enterFadeCurve = enterFadeCurve,
                                    exitFadeCurve = exitFadeCurve,
                                    liveCardRectsInHost = liveCardRectsInHost,
                                    liveCoverRectsInHost = liveCoverRectsInHost,
                                    headerCoverBoundsInHost = headerCoverBoundsInHost,
                                    onHeaderCoverBounds = onExternalHeaderCoverBounds,
                                    onHeroCoverReady = { heroCoverReady = true }
                                )
                            }
                        }
                    }

                    NewSongOverlay(store = store, isCompact = isCompact)

                    RecommendedPackCenterDialog(
                        visible = store.packCenterOpen,
                        store = store,
                        onDismiss = { store.closePackCenter() }
                    )
                }
            }
        }
        ExpressiveOverlayHost(controller = overlayController)
        }
        }
        }
    }
}

private fun resolveThemeSeedInfo(
    settings: AppSettings,
    systemAccent: SystemAccentInfo,
    lastCover: com.yoiya.app.model.LastCoverColorState?
): ResolvedThemeSeedInfo {
    val isAndroidMonet = systemAccent.source == "android-monet"
    val systemLabel = when (systemAccent.source) {
        "android-monet" -> if (settings.colorVariant == "fidelity") "Android 原生 Monet" else "Android Monet（已套用风格）"
        "windows-dwm" -> "Windows 系统强调色"
        else -> "默认主题色"
    }
    return when (settings.colorSource) {
        "custom" -> ResolvedThemeSeedInfo(
            hex = settings.customSeedColor.ifBlank { "#6750A4" }.uppercase(),
            sourceLabel = "自定义"
        )
        "cover" -> {
            if (lastCover != null && lastCover.seedHex.isNotBlank()) {
                val songName = lastCover.title.ifBlank { "最近打开的曲目" }
                val label = if (lastCover.isAchromatic) {
                    "来自《$songName》封面（黑白中性）"
                } else {
                    "来自《$songName》封面"
                }
                ResolvedThemeSeedInfo(
                    hex = lastCover.seedHex.uppercase(),
                    sourceLabel = label,
                    isAchromatic = lastCover.isAchromatic
                )
            } else {
                ResolvedThemeSeedInfo(
                    hex = systemAccent.hex.uppercase(),
                    sourceLabel = "尚未打开有封面曲目 · 暂用系统色",
                    useNativeAndroidDynamic = isAndroidMonet && settings.colorVariant == "fidelity"
                )
            }
        }
        else -> ResolvedThemeSeedInfo(
            hex = systemAccent.hex.uppercase(),
            sourceLabel = systemLabel,
            useNativeAndroidDynamic = isAndroidMonet && settings.colorVariant == "fidelity"
        )
    }
}

@Composable
private fun EditorContainerTransformOverlay(
    store: AppStore,
    mt: ActiveEditorTarget,
    isCompact: Boolean,
    hostOrigin: Offset,
    hostSize: IntSize,
    animProgress: Animatable<Float, AnimationVector1D>,
    pendingOpen: Boolean,
    isAnimating: Boolean,
    isClosing: Boolean,
    exitAsCrossTab: Boolean,
    enterCurve: CubicBezierEasing,
    exitCurve: CubicBezierEasing,
    dockCurve: CubicBezierEasing,
    enterFadeCurve: CubicBezierEasing,
    exitFadeCurve: CubicBezierEasing,
    liveCardRectsInHost: Map<String, Rect>,
    liveCoverRectsInHost: Map<String, Rect>,
    headerCoverBoundsInHost: Rect?,
    onHeaderCoverBounds: (Rect) -> Unit,
    onHeroCoverReady: () -> Unit = {}
) {
    val density = LocalDensity.current
    val settled = !isAnimating && !isClosing
    val viewportTopInHost = mt.listViewportTopInRoot?.let { (it - hostOrigin.y).coerceAtLeast(0f) } ?: 0f
    // Dynamic exit landing: when closing, track song's LIVE post-save card/cover position (already host-local)
    val rawSrcCard = if (isClosing) {
        liveCardRectsInHost[mt.projectId]
    } else {
        mt.sourceCardRect?.translate(-hostOrigin.x, -hostOrigin.y)
    }
    val srcCard = rawSrcCard?.let { r ->
        val clampedTop = r.top.coerceAtLeast(viewportTopInHost)
        if (r.bottom - clampedTop > 10f) r.copy(top = clampedTop) else r
    }
    val srcCover = if (isClosing) {
        liveCoverRectsInHost[mt.projectId]
    } else {
        mt.sourceCoverRect?.translate(-hostOrigin.x, -hostOrigin.y)
    }
    val useContainerTransform = !settled &&
        !(isClosing && exitAsCrossTab) &&
        srcCard != null && srcCard.width > 10f && srcCard.height > 10f &&
        hostSize.width > 0 && hostSize.height > 0
    val coverUrl = store.activeEditorCoverUrl?.takeIf { it.isNotBlank() }
        ?: mt.projectSummary?.coverUrl.orEmpty()
    LaunchedEffect(settled, mt.projectId, coverUrl) {
        if (settled && coverUrl.isNotBlank()) {
            store.recordOpenedCoverSong(
                projectId = mt.projectId,
                title = store.activeEditorTitle ?: mt.projectSummary?.title.orEmpty(),
                coverUrl = coverUrl
            )
        }
    }
    val hasHeroCover = useContainerTransform &&
        srcCover != null && srcCover.width > 4f && srcCover.height > 4f &&
        coverUrl.isNotBlank()

    val startFill = MaterialTheme.colorScheme.surfaceContainerLowest
    val endFill = MaterialTheme.colorScheme.background
    val borderCol = MaterialTheme.colorScheme.outlineVariant
    val strokePx = with(density) { 1.dp.toPx() }
    val startCornerPx = with(density) { mt.sourceCardCornerDp.dp.toPx() }
    val hostW = hostSize.width.toFloat()
    val hostH = hostSize.height.toFloat()

    val shellPath = remember { Path() }
    val clipPath = remember { Path() }

    val readLinearT: () -> Float = remember(animProgress, pendingOpen) {
        { if (pendingOpen) 0f else animProgress.value }
    }
    val readGeomT: (Float) -> Float = remember(isClosing, enterCurve, exitCurve) {
        { linearT ->
            if (!isClosing) enterCurve.transform(linearT)
            else 1f - exitCurve.transform(1f - linearT)
        }
    }

    if (useContainerTransform) {
        // Subtle dimming scrim behind expanding card (pure GPU alpha)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val geomT = readGeomT(readLinearT())
                    alpha = (0.10f * geomT).coerceIn(0f, 1f)
                }
                .background(Color.Black)
        )

        // Visible expanding card container shell with border morph (reuses Path, 0 recompositions)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val linearT = readLinearT()
            val geomT = readGeomT(linearT)
            val curLeft = lerp(srcCard.left, 0f, geomT)
            val curTop = lerp(srcCard.top, 0f, geomT)
            val curRight = lerp(srcCard.right, hostW, geomT)
            val curBottom = lerp(srcCard.bottom, hostH, geomT)
            val curRadiusPx = lerp(startCornerPx, 0f, geomT)
            val rawShell = (linearT / 0.28f).coerceIn(0f, 1f)
            val shellAlpha = if (!isClosing) enterFadeCurve.transform(rawShell) else exitFadeCurve.transform(rawShell)

            shellPath.reset()
            shellPath.addRoundRect(
                RoundRect(
                    left = curLeft,
                    top = curTop,
                    right = curRight,
                    bottom = curBottom,
                    cornerRadius = CornerRadius(curRadiusPx, curRadiusPx)
                )
            )
            drawPath(
                path = shellPath,
                color = lerpColor(startFill, endFill, geomT).copy(alpha = shellAlpha)
            )
            val bAlpha = (0.65f * shellAlpha * (1f - geomT * 0.7f)).coerceIn(0f, 1f)
            if (bAlpha > 0.01f) {
                drawPath(
                    path = shellPath,
                    color = borderCol.copy(alpha = bAlpha),
                    style = Stroke(width = strokePx)
                )
            }
        }
    }

    val dockRevealProvider: () -> Float = remember(
        settled,
        isClosing,
        readLinearT,
        dockCurve,
        exitFadeCurve
    ) {
        {
            if (settled) 1f
            else {
                val linearT = readLinearT()
                if (!isClosing) dockCurve.transform(((linearT - 0.22f) / 0.56f).coerceIn(0f, 1f))
                else exitFadeCurve.transform(((linearT - 0.36f) / 0.50f).coerceIn(0f, 1f))
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (useContainerTransform) {
                    Modifier.drawWithContent {
                        val geomT = readGeomT(readLinearT())
                        val curLeft = lerp(srcCard.left, 0f, geomT)
                        val curTop = lerp(srcCard.top, 0f, geomT)
                        val curRight = lerp(srcCard.right, hostW, geomT)
                        val curBottom = lerp(srcCard.bottom, hostH, geomT)
                        val curRadiusPx = lerp(startCornerPx, 0f, geomT)
                        clipPath.reset()
                        clipPath.addRoundRect(
                            RoundRect(
                                left = curLeft,
                                top = curTop,
                                right = curRight,
                                bottom = curBottom,
                                cornerRadius = CornerRadius(curRadiusPx, curRadiusPx)
                            )
                        )
                        clipPath(clipPath) {
                            this@drawWithContent.drawContent()
                        }
                    }
                } else Modifier
            )
            .graphicsLayer {
                if (settled) {
                    alpha = 1f
                    scaleX = 1f
                    scaleY = 1f
                } else {
                    val linearT = readLinearT()
                    val geomT = readGeomT(linearT)
                    alpha = when {
                        useContainerTransform -> if (!isClosing) {
                            enterFadeCurve.transform(((linearT - 0.16f) / 0.56f).coerceIn(0f, 1f))
                        } else {
                            exitFadeCurve.transform(((linearT - 0.22f) / 0.56f).coerceIn(0f, 1f))
                        }
                        else -> if (!isClosing) enterFadeCurve.transform(linearT) else exitFadeCurve.transform(linearT)
                    }
                    if (!useContainerTransform) {
                        val sc = if (isClosing && exitAsCrossTab) {
                            0.97f + 0.03f * geomT
                        } else {
                            0.94f + 0.06f * geomT
                        }
                        scaleX = sc
                        scaleY = sc
                    } else {
                        scaleX = 1f
                        scaleY = 1f
                    }
                }
            }
    ) {
        EditorScreen(
            store = store,
            target = mt,
            isCompact = isCompact,
            hideHeaderCover = hasHeroCover,
            deferOverlays = isAnimating && !isClosing,
            deferLyricsBody = false,
            editorSettled = settled,
            dockRevealProvider = dockRevealProvider,
            onHeaderCoverBounds = onHeaderCoverBounds
        )
    }

    // Pure GPU flying Hero Cover (0 recompositions per frame)
    if (hasHeroCover) {
        val fallbackDst = with(density) {
            val topOff = if (isCompact && !PlatformInfo.isDesktop) 44.dp.toPx() else 12.dp.toPx()
            val leftOff = if (isCompact) 58.dp.toPx() else 68.dp.toPx()
            val sz = 40.dp.toPx()
            Rect(leftOff, topOff, leftOff + sz, topOff + sz)
        }
        val dstCover = headerCoverBoundsInHost ?: fallbackDst
        val needsTopClip = viewportTopInHost > 0f && srcCover.top < viewportTopInHost

        val startCoverCornerDp = mt.sourceCoverCornerDp
        val endCoverCornerDp = mt.editorCoverCornerDp
            ?: YoiyaRadius.editorCoverCorner(store.settings.projectListLayout, isCompact).value
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (needsTopClip) {
                        Modifier.drawWithContent {
                            val geomT = readGeomT(readLinearT())
                            val heroClipTop = lerp(viewportTopInHost, 0f, (geomT / 0.35f).coerceIn(0f, 1f))
                            if (heroClipTop > 0.5f) {
                                clipRect(top = heroClipTop) {
                                    this@drawWithContent.drawContent()
                                }
                            } else {
                                this@drawWithContent.drawContent()
                            }
                        }
                    } else Modifier
                )
        ) {
            CoverImage(
                coverUrl = coverUrl,
                title = mt.projectSummary?.title.orEmpty(),
                coversDir = store.repository.coversDir,
                cornerRadius = 0.dp,
                transparentWhileLoading = true,
                onImageReady = onHeroCoverReady,
                modifier = with(density) {
                    Modifier
                        .size(srcCover.width.toDp(), srcCover.height.toDp())
                        .graphicsLayer {
                            val geomT = readGeomT(readLinearT())
                            val curCovLeft = lerp(srcCover.left, dstCover.left, geomT)
                            val curCovTop = lerp(srcCover.top, dstCover.top, geomT)
                            val curCovW = lerp(srcCover.width, dstCover.width, geomT)
                            val curCovH = lerp(srcCover.height, dstCover.height, geomT)
                            val sx = (curCovW / srcCover.width).coerceAtLeast(0.05f)
                            val sy = (curCovH / srcCover.height).coerceAtLeast(0.05f)
                            val cornerDp = lerp(startCoverCornerDp, endCoverCornerDp, geomT) / minOf(sx, sy)
                            transformOrigin = TransformOrigin(0f, 0f)
                            translationX = curCovLeft
                            translationY = curCovTop
                            scaleX = sx
                            scaleY = sy
                            shape = RoundedCornerShape(cornerDp.dp)
                            clip = true
                        }
                }
            )
        }
    }
}
