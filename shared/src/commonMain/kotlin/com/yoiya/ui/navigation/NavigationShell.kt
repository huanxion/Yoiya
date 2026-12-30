package com.yoiya.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yoiya.ui.components.DesktopWindowControlButtons
import com.yoiya.ui.components.ExpressiveSlideDurationMs
import com.yoiya.ui.components.ExpressiveSlideEasing
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.LocalDesktopWindowChrome
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.rememberLocalizedAppName
import com.yoiya.ui.state.NavTab
import com.yoiya.ui.theme.LocalMobileDockMetrics
import com.yoiya.ui.theme.YoiyaMotion
import kotlinx.coroutines.launch
import kotlin.math.abs

private val L1_TAB_ORDER = listOf(NavTab.Projects, NavTab.Dictionary, NavTab.Search, NavTab.Settings)

@Composable
fun NavigationShell(
    tab: NavTab,
    onSelectTab: (NavTab) -> Unit,
    onNewSongClick: () -> Unit,
    hideMobileDock: Boolean,
    content: @Composable (isCompact: Boolean) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val chrome = LocalDesktopWindowChrome.current
        val isWide = maxWidth >= 840.dp
        val isInnerCompact = maxWidth < 720.dp
        val density = LocalDensity.current
        val edgeGuardPx = with(density) { 28.dp.toPx() }
        val minSwipePx = with(density) { 58.dp.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }

        if (chrome != null || isWide) {
            if (chrome != null) {
                // Scheme B (Fluent 2 / Arc): L-shaped neutral-gray outer frame + flush Win11 controls + rounded white canvas
                val canvasShape = RoundedCornerShape(topStart = 16.dp)
                val canvasBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    chrome.draggableArea(
                        Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = LucideIcons.YoiyaBrandMark,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = rememberLocalizedAppName(),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            DesktopWindowControlButtons(chrome)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        ExpressiveNavRail(
                            tab = tab,
                            onSelectTab = onSelectTab,
                            onNewSongClick = onNewSongClick,
                            topPadding = 6.dp
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(canvasShape)
                                .background(MaterialTheme.colorScheme.background)
                                .drawWithContent {
                                    drawContent()
                                    val strokePx = 1.dp.toPx()
                                    val half = strokePx / 2f
                                    val r = 16.dp.toPx()
                                    val path = Path().apply {
                                        moveTo(half, size.height)
                                        lineTo(half, r)
                                        arcTo(
                                            rect = Rect(half, half, r * 2f - half, r * 2f - half),
                                            startAngleDegrees = 180f,
                                            sweepAngleDegrees = 90f,
                                            forceMoveTo = false
                                        )
                                        lineTo(size.width, half)
                                    }
                                    drawPath(
                                        path = path,
                                        color = canvasBorderColor,
                                        style = Stroke(width = strokePx)
                                    )
                                }
                        ) {
                            content(isInnerCompact)
                        }
                    }
                }
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    ExpressiveNavRail(
                        tab = tab,
                        onSelectTab = onSelectTab,
                        onNewSongClick = onNewSongClick
                    )
                    VerticalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        content(false)
                    }
                }
            }
        } else {
            val swipeModifier = if (!hideMobileDock) {
                Modifier.pointerInput(tab, widthPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial
                        )
                        if (down.position.x < edgeGuardPx || down.position.x > widthPx - edgeGuardPx) {
                            return@awaitEachGesture
                        }
                        val startPos = down.position
                        val startTime = System.currentTimeMillis()
                        var lastPos = startPos
                        var multiTouch = false
                        while (true) {
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            if (event.changes.size > 1) {
                                multiTouch = true
                            }
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            lastPos = change.position
                            if (change.changedToUpIgnoreConsumed()) break
                        }
                        if (multiTouch) return@awaitEachGesture
                        val dt = System.currentTimeMillis() - startTime
                        val dx = lastPos.x - startPos.x
                        val dy = lastPos.y - startPos.y
                        if (dt < 650 && abs(dx) >= minSwipePx && abs(dx) > abs(dy) * 1.4f) {
                            val idx = L1_TAB_ORDER.indexOf(tab)
                            if (idx >= 0) {
                                if (dx < 0 && idx < L1_TAB_ORDER.lastIndex) {
                                    onSelectTab(L1_TAB_ORDER[idx + 1])
                                } else if (dx > 0 && idx > 0) {
                                    onSelectTab(L1_TAB_ORDER[idx - 1])
                                }
                            }
                        }
                    }
                }
            } else {
                Modifier
            }

            Box(modifier = Modifier.fillMaxSize().then(swipeModifier)) {
                content(true)

                AnimatedVisibility(
                    visible = !hideMobileDock,
                    enter = slideInVertically(
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                        initialOffsetY = { it + 64 }
                    ) + fadeIn(tween(190)),
                    exit = slideOutVertically(
                        animationSpec = tween(200),
                        targetOffsetY = { it + 64 }
                    ) + fadeOut(tween(160)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 2.dp)
                ) {
                    // Extra outer padding ensures radial glow & pill shadows are never clipped
                    val dockMetrics = LocalMobileDockMetrics.current
                    MobileExpressiveDock(
                        tab = tab,
                        onSelectTab = onSelectTab,
                        onNewSongClick = onNewSongClick,
                        modifier = Modifier.padding(
                            horizontal = dockMetrics.outerPadHorizontal,
                            vertical = dockMetrics.outerPadVertical
                        )
                    )
                }
            }
        }
    }
}

private fun iconForTab(tab: NavTab): ImageVector = when (tab) {
    NavTab.Projects -> LucideIcons.Folder
    NavTab.Dictionary -> LucideIcons.BookA
    NavTab.Search -> LucideIcons.Search
    NavTab.Settings -> LucideIcons.Settings
}

@Composable
private fun ExpressiveNavRail(
    tab: NavTab,
    onSelectTab: (NavTab) -> Unit,
    onNewSongClick: () -> Unit,
    topPadding: androidx.compose.ui.unit.Dp = 14.dp
) {
    var expanded by remember { mutableStateOf(false) }
    val railWidth by animateDpAsState(
        targetValue = if (expanded) 224.dp else 76.dp,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f),
        label = "railWidth"
    )
    val expandFraction = ((railWidth - 76.dp) / (224.dp - 76.dp)).coerceIn(0f, 1f)
    val labelAlpha = ((expandFraction - 0.25f) / 0.55f).coerceIn(0f, 1f)

    Surface(
        modifier = Modifier.width(railWidth).fillMaxHeight(),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 10.dp, top = topPadding, bottom = 14.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DesktopTooltip(if (expanded) "收起导航" else "展开导航") {
                Box(
                    modifier = Modifier
                        .width(54.dp)
                        .height(44.dp)
                        .clip(CircleShape)
                        .desktopHandCursor()
                        .clickable { expanded = !expanded },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LucideIcons.Menu,
                        contentDescription = if (expanded) "收起导航" else "展开导航",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }

            DesktopTooltip("新建翻译 (Ctrl+N)") {
                Surface(
                    onClick = onNewSongClick,
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shadowElevation = 0.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .padding(vertical = 2.dp)
                        .fillMaxWidth()
                        .height(52.dp)
                        .desktopHandCursor()
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.width(54.dp).fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LucideIcons.PenLine,
                                contentDescription = "新建翻译",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (labelAlpha > 0.01f) {
                            Text(
                                text = "新建翻译",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .alpha(labelAlpha)
                                    .padding(end = 14.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.Start
            ) {
                listOf(
                    NavTab.Projects to "项目 (Ctrl+1)",
                    NavTab.Dictionary to "词典 (Ctrl+2)",
                    NavTab.Search to "检索 (Ctrl+3)"
                ).forEach { (item, hint) ->
                    RailNavItem(
                        tab = item,
                        tooltip = hint,
                        selected = tab == item,
                        labelAlpha = labelAlpha,
                        onClick = { onSelectTab(item) }
                    )
                }
            }

            RailNavItem(
                tab = NavTab.Settings,
                tooltip = "设置 (Ctrl+4 / Ctrl+,)",
                selected = tab == NavTab.Settings,
                labelAlpha = labelAlpha,
                onClick = { onSelectTab(NavTab.Settings) }
            )
        }
    }
}

@Composable
private fun RailNavItem(
    tab: NavTab,
    tooltip: String,
    selected: Boolean,
    labelAlpha: Float,
    onClick: () -> Unit
) {
    val pillColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        animationSpec = tween(180, easing = ExpressiveSlideEasing),
        label = "railPillColor"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(180, easing = ExpressiveSlideEasing),
        label = "railContentColor"
    )

    DesktopTooltip(tooltip) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(CircleShape)
                .background(pillColor)
                .desktopHandCursor()
                .clickable(onClick = onClick)
                .semantics { contentDescription = tab.label },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.width(54.dp).fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = iconForTab(tab),
                    contentDescription = tab.label,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (labelAlpha > 0.01f) {
                Text(
                    text = tab.label,
                    color = contentColor,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .alpha(labelAlpha)
                        .padding(end = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun MobileExpressiveDock(
    tab: NavTab,
    onSelectTab: (NavTab) -> Unit,
    onNewSongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metrics = LocalMobileDockMetrics.current
    val leftActive = tab == NavTab.Projects || tab == NavTab.Dictionary
    val rightActive = tab == NavTab.Search || tab == NavTab.Settings

    val fabInteraction = remember { MutableInteractionSource() }
    val fabPressed by fabInteraction.collectIsPressedAsState()
    val fabScale by animateFloatAsState(
        targetValue = if (fabPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "fabScale"
    )
    val fabCorner by animateDpAsState(
        targetValue = if (fabPressed) metrics.fabCornerPressed else metrics.fabCornerIdle,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "fabCornerDock"
    )
    val primaryColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(metrics.groupGap),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DockPillPair(
            first = NavTab.Projects,
            second = NavTab.Dictionary,
            activeTab = if (leftActive) tab else null,
            innerEdgeDirection = +1,
            onSelectTab = onSelectTab
        )

        // Center circular FAB with soft green radial halo matching CSS box-shadow: 0 8px 24px primary@40%
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(metrics.fabSize)
                .drawBehind {
                    val glowCenter = Offset(size.width / 2f, size.height / 2f + metrics.glowOffsetY.toPx())
                    val glowRadius = metrics.glowRadius.toPx()
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to primaryColor.copy(alpha = 0.44f),
                                0.55f to primaryColor.copy(alpha = 0.24f),
                                1.0f to Color.Transparent
                            ),
                            center = glowCenter,
                            radius = glowRadius
                        ),
                        radius = glowRadius,
                        center = glowCenter
                    )
                }
        ) {
            Surface(
                onClick = onNewSongClick,
                interactionSource = fabInteraction,
                shape = RoundedCornerShape(fabCorner),
                color = primaryColor,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .scale(fabScale)
                    .size(metrics.fabSize)
                    .semantics { contentDescription = "新建翻译" }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = LucideIcons.PenLine,
                        contentDescription = null,
                        modifier = Modifier.size(metrics.fabIconSize)
                    )
                }
            }
        }

        DockPillPair(
            first = NavTab.Search,
            second = NavTab.Settings,
            activeTab = if (rightActive) tab else null,
            innerEdgeDirection = -1,
            onSelectTab = onSelectTab
        )
    }
}

@Composable
private fun DockPillPair(
    first: NavTab,
    second: NavTab,
    activeTab: NavTab?,
    innerEdgeDirection: Int,
    onSelectTab: (NavTab) -> Unit
) {
    val metrics = LocalMobileDockMetrics.current
    val slotProgress = remember { Animatable(if (activeTab == second) 1f else 0f) }
    var prevActive by remember { mutableStateOf(activeTab != null) }
    val indicatorAlpha = remember { Animatable(if (activeTab != null) 1f else 0f) }
    val indicatorScale = remember { Animatable(if (activeTab != null) 1f else 0.62f) }

    LaunchedEffect(activeTab) {
        when {
            !prevActive && activeTab != null -> {
                val targetProgress = if (activeTab == first) 0f else 1f
                slotProgress.snapTo(targetProgress + innerEdgeDirection * 0.44f)
                prevActive = true
                kotlinx.coroutines.coroutineScope {
                    launch {
                        slotProgress.animateTo(
                            targetValue = targetProgress,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
                        )
                    }
                    launch { indicatorAlpha.animateTo(1f, tween(180)) }
                    launch {
                        indicatorScale.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
                        )
                    }
                }
            }
            prevActive && activeTab != null -> {
                val targetProgress = if (activeTab == first) 0f else 1f
                kotlinx.coroutines.coroutineScope {
                    launch {
                        slotProgress.animateTo(
                            targetValue = targetProgress,
                            animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)
                        )
                    }
                    if (indicatorAlpha.value < 0.99f) {
                        launch { indicatorAlpha.animateTo(1f, tween(140)) }
                    }
                    if (indicatorScale.value < 0.99f) {
                        launch {
                            indicatorScale.animateTo(
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
                            )
                        }
                    }
                }
            }
            prevActive && activeTab == null -> {
                prevActive = false
                val exitTarget = slotProgress.value + innerEdgeDirection * 0.18f
                kotlinx.coroutines.coroutineScope {
                    launch { indicatorAlpha.animateTo(0f, tween(160)) }
                    launch {
                        indicatorScale.animateTo(
                            targetValue = 0.62f,
                            animationSpec = spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)
                        )
                    }
                    launch { slotProgress.animateTo(exitTarget, tween(160)) }
                }
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(metrics.pillCorner),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        shadowElevation = 7.dp,
        modifier = Modifier.height(metrics.pillHeight)
    ) {
        Box(
            modifier = Modifier
                .padding(metrics.pillInnerPadding)
                .clip(RoundedCornerShape(metrics.pillInnerCorner))
        ) {
            Box(
                modifier = Modifier
                    .size(width = metrics.slotWidth, height = metrics.slotHeight)
                    .graphicsLayer {
                        val stepPx = (metrics.slotWidth + metrics.slotGap).toPx()
                        translationX = slotProgress.value * stepPx
                        scaleX = indicatorScale.value
                        scaleY = indicatorScale.value
                        alpha = indicatorAlpha.value
                    }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(metrics.slotGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(first, second).forEach { item ->
                    val isSelected = activeTab == item
                    val tint by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180),
                        label = "dockIconTint"
                    )
                    val itemInteraction = remember { MutableInteractionSource() }
                    val itemPressed by itemInteraction.collectIsPressedAsState()
                    val itemScale by animateFloatAsState(
                        targetValue = if (itemPressed) 0.86f else 1f,
                        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
                        label = "dockIconScale"
                    )
                    Box(
                        modifier = Modifier
                            .size(width = metrics.slotWidth, height = metrics.slotHeight)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = itemInteraction,
                                indication = null
                            ) { onSelectTab(item) }
                            .semantics { contentDescription = item.label },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = iconForTab(item),
                            contentDescription = item.label,
                            tint = tint,
                            modifier = Modifier.size(metrics.iconSize).scale(itemScale)
                        )
                    }
                }
            }
        }
    }
}

val LocalPageActive = compositionLocalOf { true }

@Composable
fun <T> KeepAliveSlideHost(
    currentKey: T,
    keyOrder: (T) -> Int,
    horizontal: Boolean,
    enterDurationMs: Int,
    exitDurationMs: Int,
    enterEasing: Easing,
    exitEasing: Easing,
    enterFadeDurationMs: Int = 0,
    exitFadeDurationMs: Int = 0,
    enterFadeEasing: Easing = LinearEasing,
    exitFadeEasing: Easing = LinearEasing,
    enterOffsetPx: (Int) -> Int,
    exitOffsetPx: (Int) -> Int,
    hostActive: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    val visited = remember { mutableStateListOf(currentKey) }
    val renderKeys = if (currentKey in visited) visited else visited + currentKey

    var shownKey by remember { mutableStateOf(currentKey) }
    var exitingKey by remember { mutableStateOf<T?>(null) }
    var forward by remember { mutableStateOf(true) }
    val enterProgress = remember { Animatable(1f) }
    val exitProgress = remember { Animatable(1f) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(hostActive) {
        if (!hostActive) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(currentKey) {
        if (currentKey !in visited) visited.add(currentKey)
        if (currentKey != shownKey) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            forward = keyOrder(currentKey) >= keyOrder(shownKey)
            exitingKey = shownKey
            shownKey = currentKey
            enterProgress.snapTo(0f)
            exitProgress.snapTo(0f)
            kotlinx.coroutines.coroutineScope {
                val enterJob = launch {
                    enterProgress.animateTo(1f, tween(enterDurationMs, easing = LinearEasing))
                }
                val exitJob = launch {
                    exitProgress.animateTo(1f, tween(exitDurationMs, easing = LinearEasing))
                }
                enterJob.join()
                exitJob.join()
            }
            exitingKey = null
        }
    }

    val pendingTransition = currentKey != shownKey
    val effExitingKey = if (pendingTransition) shownKey else exitingKey
    val effForward = if (pendingTransition) keyOrder(currentKey) >= keyOrder(shownKey) else forward

    Box(modifier = modifier.clipToBounds()) {
        renderKeys.forEach { itemKey ->
            key(itemKey) {
                val isCurrent = itemKey == currentKey
                val isExiting = itemKey == effExitingKey && !isCurrent
                val isActiveSlot = hostActive && (isCurrent || isExiting)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                if (isActiveSlot) {
                                    placeable.placeWithLayer(
                                        x = 0,
                                        y = 0,
                                        zIndex = if (isCurrent) 1f else 0f
                                    ) {
                                        val containerSpan = if (horizontal) size.width.toInt() else size.height.toInt()
                                        if (isCurrent) {
                                            val t = if (pendingTransition) 0f else enterProgress.value
                                            val slideT = enterEasing.transform(t)
                                            val maxOff = enterOffsetPx(containerSpan).toFloat()
                                            val off = (1f - slideT) * (if (effForward) maxOff else -maxOff)
                                            if (horizontal) translationX = off else translationY = off
                                            alpha = if (enterFadeDurationMs > 0) {
                                                val rawFade = (t * enterDurationMs / enterFadeDurationMs.toFloat()).coerceIn(0f, 1f)
                                                enterFadeEasing.transform(rawFade)
                                            } else 1f
                                        } else {
                                            val t = if (pendingTransition) 0f else exitProgress.value
                                            val slideT = exitEasing.transform(t)
                                            val maxOff = exitOffsetPx(containerSpan).toFloat()
                                            val off = slideT * (if (effForward) -maxOff else maxOff)
                                            if (horizontal) translationX = off else translationY = off
                                            alpha = if (exitFadeDurationMs > 0) {
                                                val rawFade = (t * exitDurationMs / exitFadeDurationMs.toFloat()).coerceIn(0f, 1f)
                                                1f - exitFadeEasing.transform(rawFade)
                                            } else 1f
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    CompositionLocalProvider(LocalPageActive provides isActiveSlot) {
                        content(itemKey)
                    }
                }
            }
        }
    }
}

private val FushiExitSlide = CubicBezierEasing(0.2f, 0f, 0.4f, 1f)

@Composable
fun ExpressivePageTransition(
    targetTab: NavTab,
    isCompact: Boolean = true,
    hostActive: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable (NavTab) -> Unit
) {
    val density = LocalDensity.current
    val enterPx = with(density) { (if (isCompact) 28.dp else 24.dp).roundToPx() }
    val exitPx = with(density) { (if (isCompact) 22.dp else 18.dp).roundToPx() }
    KeepAliveSlideHost(
        currentKey = targetTab,
        keyOrder = { it.ordinal },
        horizontal = isCompact,
        enterDurationMs = 325,
        exitDurationMs = YoiyaMotion.DurationFastMs,
        enterEasing = YoiyaMotion.PopupEnterEasing,
        exitEasing = FushiExitSlide,
        enterFadeDurationMs = 220,
        exitFadeDurationMs = 120,
        enterFadeEasing = YoiyaMotion.EmphasizedDecelerate,
        exitFadeEasing = YoiyaMotion.PopupExitEasing,
        enterOffsetPx = { enterPx },
        exitOffsetPx = { exitPx },
        hostActive = hostActive,
        modifier = modifier
    ) { pageTab ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            content(pageTab)
        }
    }
}
