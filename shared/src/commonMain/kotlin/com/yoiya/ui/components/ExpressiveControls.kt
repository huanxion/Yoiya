package com.yoiya.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.yoiya.ui.icons.LucideIcons
import com.yoiya.ui.platform.DesktopTooltip
import com.yoiya.ui.platform.DesktopWindowChrome
import com.yoiya.ui.platform.LocalDesktopWindowChrome
import com.yoiya.ui.platform.DisablePlatformDialogDim
import com.yoiya.ui.platform.desktopHandCursor
import com.yoiya.ui.platform.platformAnimatedDialogProperties
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.platform.resolveCoverModel
import com.yoiya.ui.theme.YoiyaBorder
import com.yoiya.ui.theme.YoiyaControlSize
import com.yoiya.ui.theme.YoiyaElevation
import com.yoiya.ui.theme.YoiyaElevation.yoiyaCardShadow
import com.yoiya.ui.theme.YoiyaLineStyles
import com.yoiya.ui.theme.YoiyaMotion
import com.yoiya.ui.theme.YoiyaRadius
import com.yoiya.ui.theme.YoiyaSpacing
import java.io.File

@Composable
private fun expressivePageTitleStyle(): TextStyle = LocalTextStyle.current.copy(
    fontSize = 25.sp,
    lineHeight = 30.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = (-0.5).sp,
    color = MaterialTheme.colorScheme.onSurface,
    platformStyle = platformNoFontPaddingStyle(),
    lineHeightStyle = YoiyaLineStyles.TrimmedCenter
)

/**
 * Pixel-aligned page title for split-pane desktop views (`词典` / `检译`)
 * so all four L1 tabs share identical title metrics and 40dp header row height.
 */
@Composable
fun ExpressivePageTitle(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.height(YoiyaControlSize.HeaderRow),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            style = expressivePageTitleStyle(),
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Shared full-bleed dividerless sticky top header bar so all four L1 tabs
 * sit at identical coordinates across mobile (16dp) and desktop (24dp).
 */
@Composable
fun ExpressiveStickyHeader(
    title: String,
    isCompact: Boolean,
    onHeaderBottomInRoot: ((Float) -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    val titleStyle = expressivePageTitleStyle()
    Surface(
        color = if (isCompact) MaterialTheme.colorScheme.background
        else MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                onHeaderBottomInRoot?.invoke(coords.positionInRoot().y + coords.size.height)
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(
                    start = if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop,
                    end = if (isCompact) YoiyaSpacing.PageHorizontalCompact else YoiyaSpacing.PageHorizontalDesktop,
                    top = if (isCompact) YoiyaSpacing.PageTopCompact else YoiyaSpacing.PageTopDesktop,
                    bottom = if (isCompact) YoiyaSpacing.HeaderBottomCompact else YoiyaSpacing.HeaderBottomDesktop
                )
                .height(YoiyaControlSize.HeaderRow),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = titleStyle,
                maxLines = 1,
                softWrap = false
            )
            if (trailing != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.ControlGap),
                    content = trailing
                )
            }
        }
    }
}

@Composable
internal fun DesktopWindowControlButtons(chrome: DesktopWindowChrome) {
    val iconColor = MaterialTheme.colorScheme.onSurface
    val hoverBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)

    Row(
        modifier = Modifier.fillMaxHeight(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // Minimize (Segoe Fluent Icons E921)
        DesktopCaptionButton(
            tooltip = "最小化",
            hoverColor = hoverBg,
            onClick = chrome.onMinimize,
            modifier = Modifier.onGloballyPositioned { coords ->
                chrome.onMinButtonBoundsChanged?.invoke(coords.boundsInWindow())
            }
        ) { _ ->
            Canvas(modifier = Modifier.size(10.dp)) {
                val y = size.height / 2f
                drawLine(
                    color = iconColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // Maximize (E922) / Restore (E923) with native Windows 11 Snap Layouts & rounded corners
        DesktopCaptionButton(
            tooltip = if (chrome.nativeSnapLayoutsSupported) null else (if (chrome.isMaximized) "还原" else "最大化"),
            hoverColor = hoverBg,
            externalHovered = chrome.isMaximizeHovered,
            onClick = chrome.onToggleMaximize,
            modifier = Modifier.onGloballyPositioned { coords ->
                chrome.onMaxButtonBoundsChanged?.invoke(coords.boundsInWindow())
            }
        ) { _ ->
            Canvas(modifier = Modifier.size(10.dp)) {
                val sw = 1.dp.toPx()
                val half = sw / 2f
                val stroke = Stroke(width = sw)
                if (chrome.isMaximized) {
                    val frontSize = 8.dp.toPx() - sw
                    val backR = 1.6.dp.toPx()
                    val step = 2.dp.toPx()
                    // Back peeking rounded top-right L-frame (no interior overlap)
                    val backPath = Path().apply {
                        moveTo(step + half, step)
                        lineTo(step + half, half + backR)
                        arcTo(
                            rect = Rect(step + half, half, step + half + backR * 2f, half + backR * 2f),
                            startAngleDegrees = 180f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(size.width - half - backR, half)
                        arcTo(
                            rect = Rect(size.width - half - backR * 2f, half, size.width - half, half + backR * 2f),
                            startAngleDegrees = 270f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(size.width - half, size.height - step - half - backR)
                        arcTo(
                            rect = Rect(size.width - half - backR * 2f, size.height - step - half - backR * 2f, size.width - half, size.height - step - half),
                            startAngleDegrees = 0f,
                            sweepAngleDegrees = 90f,
                            forceMoveTo = false
                        )
                        lineTo(size.width - step, size.height - step - half)
                    }
                    drawPath(path = backPath, color = iconColor, style = stroke)
                    // Front rounded square
                    drawRoundRect(
                        color = iconColor,
                        topLeft = Offset(half, step + half),
                        size = Size(frontSize, frontSize),
                        cornerRadius = CornerRadius(1.5.dp.toPx()),
                        style = stroke
                    )
                } else {
                    drawRoundRect(
                        color = iconColor,
                        topLeft = Offset(half, half),
                        size = Size(size.width - sw, size.height - sw),
                        cornerRadius = CornerRadius(1.8.dp.toPx()),
                        style = stroke
                    )
                }
            }
        }

        // Close (E8BB) with Windows 11 Fluent red (#C42B1C)
        DesktopCaptionButton(
            tooltip = if (chrome.nativeSnapLayoutsSupported) null else "关闭",
            hoverColor = Color(0xFFC42B1C),
            externalHovered = chrome.isCloseHovered,
            onClick = chrome.onClose,
            modifier = Modifier.onGloballyPositioned { coords ->
                chrome.onCloseButtonBoundsChanged?.invoke(coords.boundsInWindow())
            }
        ) { hovered ->
            val xColor = if (hovered) Color.White else iconColor
            Canvas(modifier = Modifier.size(9.5.dp)) {
                val sw = 1.05.dp.toPx()
                drawLine(xColor, Offset(0f, 0f), Offset(size.width, size.height), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(xColor, Offset(size.width, 0f), Offset(0f, size.height), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun DesktopCaptionButton(
    tooltip: String?,
    hoverColor: Color,
    externalHovered: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconContent: @Composable (hovered: Boolean) -> Unit
) {
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    val effectiveHovered = hovered || externalHovered
    val btnContent: @Composable () -> Unit = {
        Box(
            modifier = modifier
                .width(46.dp)
                .fillMaxHeight()
                .background(if (effectiveHovered) hoverColor else Color.Transparent)
                .hoverable(hoverSource)
                .desktopHandCursor()
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            iconContent(effectiveHovered)
        }
    }
    if (!tooltip.isNullOrBlank()) {
        DesktopTooltip(text = tooltip, content = btnContent)
    } else {
        btnContent()
    }
}

@Composable
fun ExpressiveDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    offset: DpOffset = DpOffset.Zero,
    minWidth: Dp = 196.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        offset = offset,
        shape = RoundedCornerShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.widthIn(min = minWidth),
        content = content
    )
}

@Composable
fun ExpressiveMenuRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color? = null,
    onClick: () -> Unit
) {
    val baseColor = tint ?: MaterialTheme.colorScheme.onSurface
    val contentColor = if (enabled) baseColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (enabled) Modifier.desktopHandCursor() else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            color = contentColor,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun ExpressiveCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    cornerRadius: Dp = YoiyaRadius.Card,
    borderAlpha: Float = YoiyaBorder.HairlineAlpha,
    elevation: Dp = YoiyaElevation.Card,
    contentPadding: Dp = YoiyaSpacing.CardPadding,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier.yoiyaCardShadow(shape, elevation),
        shape = shape,
        color = containerColor,
        border = if (borderAlpha > 0f) YoiyaBorder.cardBorder(lightAlpha = borderAlpha) else null
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * Nested borderless tonal card inside [ExpressiveCard] or [ExpressivePaneContainer].
 * Uses 14dp concentric corner radius and `surfaceContainer` tonal separation.
 */
@Composable
fun ExpressiveSubCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    cornerRadius: Dp = YoiyaRadius.SubCard,
    contentPadding: PaddingValues = PaddingValues(
        horizontal = YoiyaSpacing.SubCardPaddingHorizontal,
        vertical = YoiyaSpacing.SubCardPaddingVertical
    ),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.desktopHandCursor(),
            shape = shape,
            color = containerColor
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content
            )
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor
        ) {
            Column(
                modifier = Modifier.padding(contentPadding),
                content = content
            )
        }
    }
}

/**
 * Desktop 2-pane right surface container (24dp corner radius, `surfaceContainerLow`,
 * subtle 1dp hairline border).
 */
@Composable
fun ExpressivePaneContainer(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    cornerRadius: Dp = YoiyaRadius.Pane,
    borderAlpha: Float = YoiyaBorder.HairlineAlpha,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        border = if (borderAlpha > 0f) YoiyaBorder.cardBorder(
            lightAlpha = borderAlpha.coerceAtLeast(0.34f),
            darkAlpha = YoiyaBorder.DarkPaneRimAlpha
        ) else null,
        content = content
    )
}

/**
 * Unified compact drag handle for all BottomSheets (Projects action sheet,
 * NewSong sheet, AI history sheet).
 * - Light: soft `outlineVariant @ 0.72f` capsule (`36dp × 4dp`)
 * - Dark: subtle translucent white specular capsule (`White @ 0.22f`)
 */
@Composable
fun ExpressiveSheetDragHandle(modifier: Modifier = Modifier) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(36.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(
                    if (isDark) Color.White.copy(alpha = 0.22f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
                )
        )
    }
}

val ExpressiveSlideEasing = YoiyaMotion.StandardEasing
const val ExpressiveSlideDurationMs = YoiyaMotion.DurationSlideMs

/**
 * Matches `.m3-segmented` in styles.css:
 * - Track: surfaceContainerHigh, CircleShape, 4dp padding
 * - Active pill: primary background + onPrimary text + subtle shadow
 */
@Composable
fun <T> ExpressiveSegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    fullWidth: Boolean = false,
    scrollable: Boolean = false,
    height: Dp = YoiyaControlSize.Pill,
    horizontalPadding: Dp = 14.dp,
    verticalPadding: Dp = 0.dp,
    fontSizeSp: Float = 12.5f
) {
    val itemBounds = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val targetBounds = itemBounds[selectedIndex]
    val useEqualWeights = fullWidth && !scrollable

    Surface(
        modifier = modifier
            .height(height)
            .then(if (useEqualWeights || (fullWidth && scrollable)) Modifier.fillMaxWidth() else Modifier),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        val trackScrollMod = Modifier
            .fillMaxHeight()
            .then(if (useEqualWeights) Modifier.fillMaxWidth() else Modifier)
            .then(if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .padding(3.dp)

        Box(modifier = trackScrollMod) {
            if (targetBounds != null) {
                val animatedOffsetState = animateFloatAsState(
                    targetValue = targetBounds.first,
                    animationSpec = tween(ExpressiveSlideDurationMs, easing = ExpressiveSlideEasing),
                    label = "segOffset"
                )
                val animatedWidthState = animateFloatAsState(
                    targetValue = targetBounds.second,
                    animationSpec = tween(ExpressiveSlideDurationMs, easing = ExpressiveSlideEasing),
                    label = "segWidth"
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .layout { measurable, constraints ->
                            val w = animatedWidthState.value.roundToInt().coerceAtLeast(0)
                            if (w <= 0) {
                                layout(0, 0) {}
                            } else {
                                val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                                layout(w, placeable.height) {
                                    placeable.placeRelative(animatedOffsetState.value.roundToInt(), 0)
                                }
                            }
                        }
                        .shadow(
                            elevation = 2.dp,
                            shape = CircleShape,
                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                        )
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .then(if (useEqualWeights) Modifier.fillMaxWidth() else Modifier),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { idx, (value, label) ->
                    val isSelected = value == selected
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(180, easing = ExpressiveSlideEasing),
                        label = "segFg"
                    )
                    val itemInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .then(if (useEqualWeights) Modifier.weight(1f) else Modifier)
                            .onPlaced { coords ->
                                val x = coords.positionInParent().x
                                val w = coords.size.width.toFloat()
                                val prev = itemBounds[idx]
                                if (prev == null || prev.first != x || prev.second != w) {
                                    itemBounds[idx] = x to w
                                }
                            }
                            .clip(CircleShape)
                            .desktopHandCursor()
                            .clickable(
                                interactionSource = itemInteraction,
                                indication = null
                            ) { onSelect(value) }
                            .padding(
                                horizontal = if (useEqualWeights) 8.dp else horizontalPadding,
                                vertical = verticalPadding
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = fg,
                            style = LocalTextStyle.current.copy(
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp * 1.2f).sp,
                                fontWeight = FontWeight.SemiBold,
                                platformStyle = platformNoFontPaddingStyle(),
                                lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpressivePillButton(
    text: String,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    border: BorderStroke? = null,
    enabled: Boolean = true,
    height: Dp = 36.dp,
    horizontalPadding: Dp = 14.dp,
    fontSizeSp: Float = 12.5f,
    iconSize: Dp = 15.dp
) {
    val bg = if (enabled) containerColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val fg = if (enabled) contentColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val effectiveBorder = if (enabled) border else border?.let {
        BorderStroke(it.width, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) YoiyaMotion.PressScale else 1f,
        animationSpec = YoiyaMotion.spatialFast(),
        label = "pillPressScale"
    )

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = CircleShape,
            color = bg,
            contentColor = fg,
            border = effectiveBorder,
            modifier = modifier
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .height(height)
                .then(if (enabled) Modifier.desktopHandCursor() else Modifier)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = horizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(iconSize)
                    )
                }
                Text(
                    text = text,
                    style = LocalTextStyle.current.copy(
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
}

@Composable
fun ExpressiveOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 36.dp
) {
    ExpressivePillButton(
        text = text,
        onClick = onClick,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.primary,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
        icon = icon,
        enabled = enabled,
        height = height,
        horizontalPadding = 13.dp,
        fontSizeSp = 12.5f,
        iconSize = 14.dp
    )
}

@Composable
fun ExpressiveTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 36.dp
) {
    ExpressivePillButton(
        text = text,
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier,
        icon = icon,
        enabled = enabled,
        height = height,
        horizontalPadding = 14.dp,
        fontSizeSp = 12.5f,
        iconSize = 14.dp
    )
}

@Composable
fun ExpressiveFilledButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 36.dp
) {
    ExpressivePillButton(
        text = text,
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = modifier,
        icon = icon,
        enabled = enabled,
        height = height,
        horizontalPadding = 15.dp,
        fontSizeSp = 12.5f,
        iconSize = 15.dp
    )
}

/**
 * Text-only pill button aligned to the exact same 36dp height and typography
 * as [ExpressiveOutlinedButton] / [ExpressiveFilledButton] for dialog footers.
 */
@Composable
fun ExpressiveTextPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 36.dp
) {
    ExpressivePillButton(
        text = text,
        onClick = onClick,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.primary,
        modifier = modifier,
        enabled = enabled,
        height = height,
        horizontalPadding = 12.dp,
        fontSizeSp = 12.5f
    )
}

/**
 * Multi-select interactive capsule matching [ExpressivePillButton]'s exact 36dp height,
 * 12.5sp SemiBold typography, and horizontal rhythm. Never use [ExpressiveChip] for
 * interactive toggle capsules.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveTogglePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 36.dp
) {
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        selected -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = when {
        !enabled -> BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
        selected -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    }
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) YoiyaMotion.PressScale else 1f,
        animationSpec = YoiyaMotion.spatialFast(),
        label = "togglePillPressScale"
    )

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            interactionSource = interactionSource,
            shape = CircleShape,
            color = bg,
            contentColor = fg,
            border = border,
            modifier = modifier
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .height(height)
                .then(if (enabled) Modifier.desktopHandCursor() else Modifier)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
            ) {
                if (selected) {
                    Icon(
                        imageVector = LucideIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Text(
                    text = text,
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

/**
 * Responsive settings row:
 * - On desktop (!isCompact): title/subtitle on left, compact control on right.
 * - On mobile (isCompact): stacked title/subtitle above full-width control.
 */
@Composable
fun AdaptiveSettingRow(
    title: String,
    isCompact: Boolean,
    subtitle: String? = null,
    subtitleContent: (@Composable () -> Unit)? = null,
    control: @Composable () -> Unit
) {
    val titleStyle = LocalTextStyle.current.copy(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = MaterialTheme.colorScheme.onSurface,
        platformStyle = platformNoFontPaddingStyle(),
        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
    )
    val subtitleStyle = LocalTextStyle.current.copy(
        fontSize = 12.sp,
        lineHeight = 17.5.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        platformStyle = platformNoFontPaddingStyle(),
        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
    )
    if (!isCompact) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.Xl)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.TitleToSubtitle)
            ) {
                Text(text = title, style = titleStyle)
                if (subtitleContent != null) {
                    subtitleContent()
                } else if (!subtitle.isNullOrBlank()) {
                    Text(text = subtitle, style = subtitleStyle)
                }
            }
            Box(contentAlignment = Alignment.CenterEnd) {
                control()
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.Sm)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.TitleToSubtitle)) {
                Text(text = title, style = titleStyle)
                if (subtitleContent != null) {
                    subtitleContent()
                } else if (!subtitle.isNullOrBlank()) {
                    Text(text = subtitle, style = subtitleStyle)
                }
            }
            control()
        }
    }
}

@Composable
fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .desktopHandCursor()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = YoiyaSpacing.Xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.Md)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.TitleToSubtitle)
        ) {
            Text(
                text = title,
                style = LocalTextStyle.current.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    platformStyle = platformNoFontPaddingStyle(),
                    lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                )
            )
            Text(
                text = subtitle,
                style = LocalTextStyle.current.copy(
                    fontSize = 12.sp,
                    lineHeight = 17.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    platformStyle = platformNoFontPaddingStyle(),
                    lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                )
            )
        }
        ExpressiveSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
fun ExpressiveChip(
    text: String,
    modifier: Modifier = Modifier,
    tone: String = "default",
    onClick: (() -> Unit)? = null
) {
    val (bg, fg) = when (tone) {
        "primary" -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        "tertiary" -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        "secondary" -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        modifier = modifier.then(
            if (onClick != null) Modifier.clip(CircleShape).desktopHandCursor().clickable(onClick = onClick) else Modifier
        ),
        shape = CircleShape,
        color = bg
    ) {
        Box(
            modifier = Modifier
                .height(YoiyaControlSize.Chip)
                .padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = LocalTextStyle.current.copy(
                    color = fg,
                    fontSize = 10.5.sp,
                    lineHeight = 13.sp,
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

/**
 * Clean flat rounded progress bar matching `.project-progress` in styles.css (no trailing dot).
 */
@Composable
fun ExpressiveProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    fillColor: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(trackColor)
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(fillColor)
            )
        }
    }
}

@Composable
fun expressiveSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
    checkedTrackColor = MaterialTheme.colorScheme.primary,
    checkedBorderColor = MaterialTheme.colorScheme.primary,
    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    uncheckedBorderColor = MaterialTheme.colorScheme.outline
)

/**
 * Compact 32dp-tall M3 Switch without the invisible 48dp touch-target padding
 * that inflates card rows vertically.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = expressiveSwitchColors(),
            modifier = modifier.desktopHandCursor()
        )
    }
}

/**
 * Compact 20dp Checkbox without the invisible 48dp touch-target padding.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveCheckbox(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier.size(20.dp).desktopHandCursor()
        )
    }
}

/**
 * Unified 48dp pill search bar shared across DictionaryScreen & SearchScreen.
 * Deliberately omits a redundant leading magnifying glass icon; submit action
 * lives in the single 38dp circular button on the right.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    onClear: (() -> Unit)? = null,
    onPaste: (() -> Unit)? = null,
    loading: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null
) {
    var focused by remember { mutableStateOf(false) }
    val bgColor = if (focused) {
        MaterialTheme.colorScheme.surfaceContainerLowest
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val borderColor = if (focused) {
        MaterialTheme.colorScheme.primary
    } else {
        Color.Transparent
    }
    val borderWidth = if (focused) YoiyaBorder.FocusWidth else 0.dp

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(YoiyaControlSize.SearchBar)
            .clip(CircleShape)
            .background(bgColor)
            .border(borderWidth, borderColor, CircleShape)
            .then(
                if (focusRequester != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { runCatching { focusRequester.requestFocus() } }
                } else Modifier
            )
            .padding(start = 18.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.Xs)
    ) {
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = LocalTextStyle.current.copy(
                        fontSize = 14.5.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        platformStyle = platformNoFontPaddingStyle(),
                        lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(
                    fontSize = 14.5.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    platformStyle = platformNoFontPaddingStyle(),
                    lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged {
                        focused = it.isFocused
                        onFocusChanged?.invoke(it.isFocused)
                    }
            )
        }

        if (query.isNotEmpty() && onClear != null) {
            IconButton(
                onClick = onClear,
                modifier = Modifier.size(32.dp).desktopHandCursor()
            ) {
                Icon(
                    imageVector = LucideIcons.X,
                    contentDescription = "清空",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        if (onPaste != null) {
            IconButton(
                onClick = onPaste,
                modifier = Modifier.size(34.dp).desktopHandCursor()
            ) {
                Icon(
                    imageVector = LucideIcons.ClipboardPaste,
                    contentDescription = "粘贴并查词",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Surface(
                onClick = onSubmit,
                enabled = !loading,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(YoiyaControlSize.SearchSubmit).desktopHandCursor()
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Icon(
                            imageVector = LucideIcons.Search,
                            contentDescription = "搜索",
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Standard filled form input replacing raw Material 3 `OutlinedTextField`
 * (external label above + 14dp rounded tonal box, 44dp single-line height,
 * switching to `surfaceContainerLowest` + 1.5dp primary border on focus).
 */
@Composable
fun ExpressiveFormField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    inputModifier: Modifier = Modifier,
    label: String? = null,
    labelTrailing: (@Composable () -> Unit)? = null,
    placeholder: String = "",
    supportingText: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bgColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
        focused -> MaterialTheme.colorScheme.surfaceContainerLowest
        else -> containerColor
    }
    val borderColor = when {
        focused && enabled -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
    }
    val borderWidth = if (focused && enabled) YoiyaBorder.FocusWidth else YoiyaBorder.Width
    val fieldShape = RoundedCornerShape(YoiyaRadius.Field)

    val textStyle = LocalTextStyle.current.copy(
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        platformStyle = platformNoFontPaddingStyle(),
        lineHeightStyle = if (singleLine) YoiyaLineStyles.UntrimmedCenter else YoiyaLineStyles.TrimmedCenter
    )

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(YoiyaSpacing.FieldLabelGap)
    ) {
        if (!label.isNullOrBlank() || labelTrailing != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (!label.isNullOrBlank()) {
                    Text(
                        text = label,
                        style = LocalTextStyle.current.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            platformStyle = platformNoFontPaddingStyle(),
                            lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (labelTrailing != null) {
                    labelTrailing()
                }
            }
        }

        val boxModifier = inputModifier
            .fillMaxWidth()
            .then(
                if (singleLine) Modifier.height(YoiyaControlSize.Field)
                else Modifier.heightIn(min = (minLines * 22 + 24).dp)
            )
            .clip(fieldShape)
            .background(bgColor)
            .border(borderWidth, borderColor, fieldShape)
            .padding(
                start = 14.dp,
                end = if (trailingContent != null) 8.dp else 14.dp,
                top = if (singleLine) 0.dp else 12.dp,
                bottom = if (singleLine) 0.dp else 12.dp
            )

        Row(
            modifier = boxModifier,
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.Sm)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (focused && enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
            ) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        ),
                        maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    readOnly = readOnly,
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else minLines,
                    maxLines = if (singleLine) 1 else maxLines,
                    interactionSource = interactionSource,
                    visualTransformation = visualTransformation,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                )
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }

        if (!supportingText.isNullOrBlank()) {
            Text(
                text = supportingText,
                style = LocalTextStyle.current.copy(
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    platformStyle = platformNoFontPaddingStyle(),
                    lineHeightStyle = YoiyaLineStyles.TrimmedCenter
                )
            )
        }
    }
}

/**
 * Compact 28dp-tall Expressive slider without Material 3's invisible 48dp
 * minimum touch-target padding that inflates spacing below the track.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            modifier = modifier.height(YoiyaControlSize.Slider),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            },
            track = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        )
    }
}

/**
 * Standardized empty state with balanced optical rhythm:
 * 48dp icon container -> 14dp -> title -> 6dp -> subtitle (-> 14dp -> optional action).
 */
@Composable
fun ExpressiveEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier.padding(YoiyaSpacing.Xxl),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(YoiyaRadius.EmptyIcon))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = LocalTextStyle.current.copy(
                fontSize = 15.sp,
                lineHeight = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                platformStyle = platformNoFontPaddingStyle(),
                lineHeightStyle = YoiyaLineStyles.TrimmedCenter,
                textAlign = TextAlign.Center
            )
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = LocalTextStyle.current.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    platformStyle = platformNoFontPaddingStyle(),
                    lineHeightStyle = YoiyaLineStyles.TrimmedCenter,
                    textAlign = TextAlign.Center
                )
            )
        }
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            action()
        }
    }
}

/**
 * Sleek filled input matching `.m3-input` in styles.css (compact 40dp height, rounded 14dp,
 * subtle primary focus border).
 */
@Composable
fun ExpressiveTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    singleLine: Boolean = true,
    height: Dp = 40.dp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val bgColor = if (focused) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.surfaceContainerHigh
    val borderColor = if (focused) MaterialTheme.colorScheme.primary else Color.Transparent
    val borderWidth = if (focused) 1.5.dp else 0.dp

    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = if (trailingContent != null) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                interactionSource = interactionSource,
                textStyle = LocalTextStyle.current.copy(
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            )
        }
        if (trailingContent != null) {
            trailingContent()
        }
    }
}

/**
 * Monotonic cover revision token provided at app root (`YoiyaApp`).
 * Bumping this forces every `CoverImage` to re-resolve local files and bypass
 * stale Coil 3 memory cache entries when a cover is downloaded, healed, or synced.
 */
val LocalCoverRevision = compositionLocalOf { 0 }

/**
 * In-window overlay entry managed by [ExpressiveOverlayController].
 * Using mutable state fields allows live dialog/sheet updates without removing/re-adding the entry.
 */
internal class ExpressiveOverlayEntry(
    val id: String,
    dismissOnBackPress: Boolean,
    onBackRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    var dismissOnBackPress by mutableStateOf(dismissOnBackPress)
    var onBackRequest by mutableStateOf(onBackRequest)
    var content by mutableStateOf(content)
}

/**
 * Root-level in-window portal controller shared by [ExpressiveDialog] and [ExpressiveBottomSheet].
 * Rendering modals directly inside the Activity's edge-to-edge root window guarantees seamless
 * full-screen scrim coverage behind status bars, cutouts, and gesture navigation bars on all
 * Android OEMs (e.g. ColorOS 14 / HyperOS) and eliminates creating extra OS Dialog windows.
 */
@Stable
class ExpressiveOverlayController {
    internal val entries = mutableStateListOf<ExpressiveOverlayEntry>()

    internal fun upsert(
        id: String,
        dismissOnBackPress: Boolean,
        onBackRequest: () -> Unit,
        content: @Composable () -> Unit
    ) {
        val existing = entries.firstOrNull { it.id == id }
        if (existing != null) {
            existing.dismissOnBackPress = dismissOnBackPress
            existing.onBackRequest = onBackRequest
            existing.content = content
        } else {
            entries.add(
                ExpressiveOverlayEntry(
                    id = id,
                    dismissOnBackPress = dismissOnBackPress,
                    onBackRequest = onBackRequest,
                    content = content
                )
            )
        }
    }

    internal fun remove(id: String) {
        val idx = entries.indexOfFirst { it.id == id }
        if (idx >= 0) entries.removeAt(idx)
    }

    fun dismissTop(): Boolean {
        val top = entries.lastOrNull() ?: return false
        if (top.dismissOnBackPress) {
            top.onBackRequest()
        }
        return true
    }
}

val LocalExpressiveOverlayController = staticCompositionLocalOf<ExpressiveOverlayController?> { null }

@Composable
fun ExpressiveOverlayHost(
    controller: ExpressiveOverlayController,
    modifier: Modifier = Modifier
) {
    if (controller.entries.isEmpty()) return
    Box(modifier = modifier.fillMaxSize()) {
        controller.entries.forEach { entry ->
            key(entry.id) {
                entry.content.invoke()
            }
        }
    }
}

/**
 * Unified cross-platform animated dialog host.
 *
 * - Renders in [ExpressiveOverlayHost] when available (zero-clip edge-to-edge scrim behind system
 *   bars & gesture pill, zero OS Dialog window creation overhead), falling back to [Dialog] otherwise.
 * - Enter: scrim fades in (`180ms`), panel scales `0.94 -> 1.0`, slides up `10dp -> 0dp`
 *   with [YoiyaMotion.spatialDefault] and fades in.
 * - Exit: scrim fades out & panel scales `1.0 -> 0.96` + fades out crisply (`150ms`, no bounce).
 * - Animation reads occur strictly inside `drawBehind` / `graphicsLayer` (zero per-frame recompositions).
 */
@Composable
fun ExpressiveDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    content: @Composable (requestDismiss: () -> Unit) -> Unit
) {
    var mounted by remember { mutableStateOf(visible) }
    var animatingOut by remember { mutableStateOf(false) }
    val spatialProgress = remember { Animatable(0f) }
    val contentAlpha = remember { Animatable(0f) }
    val scrimAlpha = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val enterOffsetPx = with(density) { 10.dp.toPx() }
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    val latestContentState = rememberUpdatedState(content)
    val overlayHost = LocalExpressiveOverlayController.current
    val overlayId = remember { "dlg_${java.util.UUID.randomUUID()}" }

    fun runExitAndNotify(notifyCaller: Boolean) {
        if (animatingOut) return
        animatingOut = true
        scope.launch {
            coroutineScope {
                launch {
                    spatialProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(YoiyaMotion.DialogExitMs, easing = YoiyaMotion.PopupExitEasing)
                    )
                }
                launch {
                    contentAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(YoiyaMotion.DialogExitMs, easing = YoiyaMotion.PopupExitEasing)
                    )
                }
                launch {
                    scrimAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(YoiyaMotion.DialogExitMs, easing = YoiyaMotion.PopupExitEasing)
                    )
                }
            }
            mounted = false
            animatingOut = false
            if (notifyCaller) latestOnDismiss()
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            animatingOut = false
            if (!mounted) {
                spatialProgress.snapTo(0f)
                contentAlpha.snapTo(0f)
                scrimAlpha.snapTo(0f)
                mounted = true
            }
            coroutineScope {
                launch {
                    spatialProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = YoiyaMotion.spatialDefault()
                    )
                }
                launch {
                    contentAlpha.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(160, easing = YoiyaMotion.EmphasizedDecelerate)
                    )
                }
                launch {
                    scrimAlpha.animateTo(
                        targetValue = YoiyaMotion.DialogScrimMaxAlpha,
                        animationSpec = tween(YoiyaMotion.DialogScrimEnterMs, easing = YoiyaMotion.EmphasizedDecelerate)
                    )
                }
            }
        } else if (mounted && !animatingOut) {
            animatingOut = true
            coroutineScope {
                launch {
                    spatialProgress.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(YoiyaMotion.DialogExitMs, easing = YoiyaMotion.PopupExitEasing)
                    )
                }
                launch {
                    contentAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(YoiyaMotion.DialogExitMs, easing = YoiyaMotion.PopupExitEasing)
                    )
                }
                launch {
                    scrimAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(YoiyaMotion.DialogExitMs, easing = YoiyaMotion.PopupExitEasing)
                    )
                }
            }
            mounted = false
            animatingOut = false
        }
    }

    val requestDismiss: () -> Unit = remember {
        { runExitAndNotify(notifyCaller = true) }
    }

    val dialogBody: @Composable () -> Unit = remember(dismissOnClickOutside, enterOffsetPx) {
        {
            val scrimInteraction = remember { MutableInteractionSource() }
            val cardInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(Color.Black.copy(alpha = scrimAlpha.value.coerceIn(0f, 1f)))
                    }
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null
                    ) {
                        if (dismissOnClickOutside) requestDismiss()
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                val sp = spatialProgress.value
                                val scaleBase = if (animatingOut) 0.96f else 0.94f
                                val curScale = scaleBase + (1f - scaleBase) * sp
                                scaleX = curScale
                                scaleY = curScale
                                translationY = if (animatingOut) 0f else enterOffsetPx * (1f - sp)
                                alpha = contentAlpha.value.coerceIn(0f, 1f)
                            }
                            .clickable(
                                interactionSource = cardInteraction,
                                indication = null
                            ) {}
                    ) {
                        latestContentState.value(requestDismiss)
                    }
                }
            }
        }
    }

    if (overlayHost != null) {
        if (mounted) {
            DisposableEffect(overlayHost, overlayId) {
                overlayHost.upsert(
                    id = overlayId,
                    dismissOnBackPress = dismissOnBackPress,
                    onBackRequest = requestDismiss,
                    content = dialogBody
                )
                onDispose {
                    overlayHost.remove(overlayId)
                }
            }
            SideEffect {
                overlayHost.upsert(
                    id = overlayId,
                    dismissOnBackPress = dismissOnBackPress,
                    onBackRequest = requestDismiss,
                    content = dialogBody
                )
            }
        }
        return
    }

    if (!mounted) return

    Dialog(
        onDismissRequest = {
            if (dismissOnBackPress) requestDismiss()
        },
        properties = platformAnimatedDialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false
        )
    ) {
        DisablePlatformDialogDim()
        dialogBody()
    }
}

/**
 * Root-hosted in-window bottom sheet matching Yoiya's Craft/MD3 Expressive aesthetic.
 * Shares [ExpressiveOverlayHost] with [ExpressiveDialog] so its full-bleed dark scrim cleanly
 * covers status bars, cutouts, and gesture navigation bars on ColorOS 14 / Android 14+.
 * Supports smooth spring entrance, crisp exit, drag-to-dismiss on the drag handle, and
 * zero per-frame recompositions during drag or fade.
 */
@Composable
fun ExpressiveBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    content: @Composable ColumnScope.(requestDismiss: () -> Unit) -> Unit
) {
    var mounted by remember { mutableStateOf(visible) }
    var animatingOut by remember { mutableStateOf(false) }
    val enterProgress = remember { Animatable(0f) }
    val scrimAlpha = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val fallbackSlidePx = with(density) { 420.dp.toPx() }
    val latestOnDismiss by rememberUpdatedState(onDismissRequest)
    val latestContentState = rememberUpdatedState(content)
    val overlayHost = LocalExpressiveOverlayController.current
    val overlayId = remember { "sheet_${java.util.UUID.randomUUID()}" }

    fun runExitAndNotify(notifyCaller: Boolean, customDurMs: Int? = null) {
        if (animatingOut) return
        animatingOut = true
        scope.launch {
            val dur = customDurMs ?: 180
            val fullH = sheetHeightPx.coerceAtLeast(fallbackSlidePx)
            coroutineScope {
                if (dragOffsetY.value > 0f) {
                    launch {
                        dragOffsetY.animateTo(
                            targetValue = fullH,
                            animationSpec = tween(dur, easing = LinearEasing)
                        )
                    }
                } else {
                    launch {
                        enterProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(dur, easing = YoiyaMotion.PopupExitEasing)
                        )
                    }
                }
                launch {
                    scrimAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(dur, easing = YoiyaMotion.PopupExitEasing)
                    )
                }
            }
            mounted = false
            animatingOut = false
            dragOffsetY.snapTo(0f)
            if (notifyCaller) latestOnDismiss()
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            animatingOut = false
            if (!mounted) {
                enterProgress.snapTo(0f)
                scrimAlpha.snapTo(0f)
                dragOffsetY.snapTo(0f)
                mounted = true
            }
            coroutineScope {
                launch {
                    enterProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = YoiyaMotion.spatialDefault()
                    )
                }
                launch {
                    scrimAlpha.animateTo(
                        targetValue = YoiyaMotion.DialogScrimMaxAlpha,
                        animationSpec = tween(YoiyaMotion.DialogScrimEnterMs, easing = YoiyaMotion.EmphasizedDecelerate)
                    )
                }
            }
        } else if (mounted && !animatingOut) {
            animatingOut = true
            val fullH = sheetHeightPx.coerceAtLeast(fallbackSlidePx)
            coroutineScope {
                if (dragOffsetY.value > 0f) {
                    launch {
                        dragOffsetY.animateTo(
                            targetValue = fullH,
                            animationSpec = tween(180, easing = YoiyaMotion.PopupExitEasing)
                        )
                    }
                } else {
                    launch {
                        enterProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(180, easing = YoiyaMotion.PopupExitEasing)
                        )
                    }
                }
                launch {
                    scrimAlpha.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(180, easing = YoiyaMotion.PopupExitEasing)
                    )
                }
            }
            mounted = false
            animatingOut = false
            dragOffsetY.snapTo(0f)
        }
    }

    val requestDismiss: () -> Unit = remember {
        { runExitAndNotify(notifyCaller = true) }
    }

    val sheetBody: @Composable () -> Unit = remember(dismissOnClickOutside, containerColor, shape) {
        {
            val scrimInteraction = remember { MutableInteractionSource() }
            val sheetInteraction = remember { MutableInteractionSource() }
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val h = sheetHeightPx
                            val dragFactor = if (h > 1f) (1f - dragOffsetY.value / h).coerceIn(0f, 1f) else 1f
                            drawRect(Color.Black.copy(alpha = (scrimAlpha.value * dragFactor).coerceIn(0f, 1f)))
                        }
                        .clickable(
                            interactionSource = scrimInteraction,
                            indication = null
                        ) {
                            if (dismissOnClickOutside) requestDismiss()
                        }
                )

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 24.dp)
                        .imePadding()
                        .onSizeChanged { if (it.height > 0) sheetHeightPx = it.height.toFloat() }
                        .graphicsLayer {
                            val fullH = if (sheetHeightPx > 1f) sheetHeightPx else fallbackSlidePx
                            val slideOffset = (1f - enterProgress.value) * fullH
                            translationY = (slideOffset + dragOffsetY.value).coerceAtLeast(0f)
                        }
                        .clickable(
                            interactionSource = sheetInteraction,
                            indication = null
                        ) {},
                    shape = shape,
                    color = containerColor,
                    tonalElevation = 0.dp,
                    shadowElevation = 16.dp
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { handleCoords = it }
                                .pointerInput(Unit) {
                                    val touchSlop = viewConfiguration.touchSlop
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        val startRootY = handleCoords?.localToRoot(down.position)?.y ?: down.position.y
                                        val startOffset = dragOffsetY.value
                                        val tracker = VelocityTracker()
                                        var dragging = false
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            if (!change.pressed) break
                                            val curRootY = handleCoords?.localToRoot(change.position)?.y ?: change.position.y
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
                                            val fullH = sheetHeightPx.coerceAtLeast(dismissThresholdPx * 5f)
                                            if (dragOffsetY.value > dismissThresholdPx || velocityY > 900f) {
                                                val remaining = (fullH - dragOffsetY.value).coerceAtLeast(0f)
                                                val durMs = ((remaining / fullH) * 180f).toInt().coerceIn(50, 170)
                                                runExitAndNotify(notifyCaller = true, customDurMs = durMs)
                                            } else {
                                                scope.launch {
                                                    dragOffsetY.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = YoiyaMotion.spatialFast()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                        ) {
                            ExpressiveSheetDragHandle()
                        }
                        latestContentState.value(this, requestDismiss)
                    }
                }
            }
        }
    }

    if (overlayHost != null) {
        if (mounted) {
            DisposableEffect(overlayHost, overlayId) {
                overlayHost.upsert(
                    id = overlayId,
                    dismissOnBackPress = dismissOnBackPress,
                    onBackRequest = requestDismiss,
                    content = sheetBody
                )
                onDispose {
                    overlayHost.remove(overlayId)
                }
            }
            SideEffect {
                overlayHost.upsert(
                    id = overlayId,
                    dismissOnBackPress = dismissOnBackPress,
                    onBackRequest = requestDismiss,
                    content = sheetBody
                )
            }
        }
        return
    }

    if (!mounted) return

    Dialog(
        onDismissRequest = {
            if (dismissOnBackPress) requestDismiss()
        },
        properties = platformAnimatedDialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false
        )
    ) {
        DisablePlatformDialogDim()
        sheetBody()
    }
}

@Composable
fun <T> ExpressiveBottomSheetHost(
    target: T?,
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    content: @Composable ColumnScope.(value: T, requestDismiss: () -> Unit) -> Unit
) {
    var cached by remember { mutableStateOf(target) }
    if (target != null) cached = target
    val renderTarget = target ?: cached
    ExpressiveBottomSheet(
        visible = target != null,
        onDismissRequest = onDismissRequest,
        dismissOnBackPress = dismissOnBackPress,
        dismissOnClickOutside = dismissOnClickOutside,
        containerColor = containerColor,
        shape = shape
    ) { requestDismiss ->
        if (renderTarget != null) {
            content(this, renderTarget, requestDismiss)
        }
    }
}

/**
 * Nullable-target wrapper around [ExpressiveDialog] that preserves the last non-null
 * value while the exit animation plays out, avoiding blank flashes on close.
 */
@Composable
fun <T> ExpressiveDialogHost(
    target: T?,
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    content: @Composable (value: T, requestDismiss: () -> Unit) -> Unit
) {
    var cached by remember { mutableStateOf(target) }
    if (target != null) cached = target
    val renderTarget = target ?: cached
    ExpressiveDialog(
        visible = target != null,
        onDismissRequest = onDismissRequest,
        dismissOnBackPress = dismissOnBackPress,
        dismissOnClickOutside = dismissOnClickOutside
    ) { requestDismiss ->
        if (renderTarget != null) {
            content(renderTarget, requestDismiss)
        }
    }
}

/**
 * Standard animated AlertDialog replacement aligned to `YoiyaRadius.Pane (24dp)`,
 * `surfaceContainerLowest`, hairline border, and single-row footer layout.
 */
@Composable
fun ExpressiveAlertDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    maxWidth: Dp = 440.dp,
    maxHeight: Dp = 680.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(YoiyaRadius.Pane),
    title: (@Composable () -> Unit)? = null,
    text: (@Composable ColumnScope.() -> Unit)? = null,
    dismissButton: (@Composable (requestDismiss: () -> Unit) -> Unit)? = null,
    confirmButton: (@Composable (requestDismiss: () -> Unit) -> Unit)? = null
) {
    ExpressiveDialog(
        visible = visible,
        onDismissRequest = onDismissRequest,
        dismissOnBackPress = dismissOnBackPress,
        dismissOnClickOutside = dismissOnClickOutside
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .widthIn(min = 280.dp, max = maxWidth)
                .fillMaxWidth()
                .heightIn(max = maxHeight),
            shape = shape,
            color = containerColor,
            border = YoiyaBorder.hairline(0.45f),
            shadowElevation = 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (title != null) {
                    title()
                }
                if (text != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        content = text
                    )
                }
                if (dismissButton != null || confirmButton != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(YoiyaSpacing.ControlGap, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        dismissButton?.invoke(requestDismiss)
                        confirmButton?.invoke(requestDismiss)
                    }
                }
            }
        }
    }
}

@Composable
fun <T> ExpressiveAlertDialogHost(
    target: T?,
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    maxWidth: Dp = 440.dp,
    maxHeight: Dp = 680.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(YoiyaRadius.Pane),
    title: (@Composable (T) -> Unit)? = null,
    text: (@Composable ColumnScope.(T) -> Unit)? = null,
    dismissButton: (@Composable (T, requestDismiss: () -> Unit) -> Unit)? = null,
    confirmButton: (@Composable (T, requestDismiss: () -> Unit) -> Unit)? = null
) {
    var cached by remember { mutableStateOf(target) }
    if (target != null) cached = target
    val renderTarget = target ?: cached
    ExpressiveAlertDialog(
        visible = target != null,
        onDismissRequest = onDismissRequest,
        dismissOnBackPress = dismissOnBackPress,
        dismissOnClickOutside = dismissOnClickOutside,
        maxWidth = maxWidth,
        maxHeight = maxHeight,
        containerColor = containerColor,
        shape = shape,
        title = title?.let { fn -> { if (renderTarget != null) fn(renderTarget) } },
        text = text?.let { fn -> { if (renderTarget != null) fn(renderTarget) } },
        dismissButton = dismissButton?.let { fn -> { req -> if (renderTarget != null) fn(renderTarget, req) } },
        confirmButton = confirmButton?.let { fn -> { req -> if (renderTarget != null) fn(renderTarget, req) } }
    )
}

@Composable
fun CoverImage(
    coverUrl: String,
    title: String,
    coversDir: File,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    placeholderFontSizeSp: Int = 14,
    decodeSizePx: Int = 360,
    transparentWhileLoading: Boolean = false,
    onImageReady: (() -> Unit)? = null
) {
    val platformCtx = LocalPlatformContext.current
    val coverRevision = LocalCoverRevision.current
    val model = remember(coverUrl, coversDir, coverRevision) { resolveCoverModel(coverUrl, coversDir) }
    val cacheKey = remember(coverUrl, decodeSizePx, coverRevision) {
        "${coverUrl.trim()}#$decodeSizePx#$coverRevision"
    }
    val isInMemoryCache = remember(cacheKey, platformCtx, model) {
        model != null && runCatching {
            SingletonImageLoader.get(platformCtx).memoryCache?.get(MemoryCache.Key(cacheKey)) != null
        }.getOrDefault(false)
    }
    val request = remember(model, cacheKey, decodeSizePx, isInMemoryCache, platformCtx) {
        model?.let {
            ImageRequest.Builder(platformCtx)
                .data(it)
                .memoryCacheKey(cacheKey)
                .placeholderMemoryCacheKey(cacheKey)
                .size(decodeSizePx, decodeSizePx)
                .crossfade(if (it is File || isInMemoryCache) 0 else 120)
                .build()
        }
    }
    var loaded by remember(request) { mutableStateOf(isInMemoryCache) }
    var failed by remember(request) { mutableStateOf(false) }
    LaunchedEffect(request, isInMemoryCache) {
        if (isInMemoryCache) {
            onImageReady?.invoke()
        }
    }
    val showPlaceholderBg = !(transparentWhileLoading && !loaded && !failed && request != null)
    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.tertiaryContainer
        )
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .then(if (showPlaceholderBg) Modifier.background(gradient) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (!loaded && (!transparentWhileLoading || failed || request == null)) {
            CoverPlaceholderText(title, placeholderFontSizeSp)
        }
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                onSuccess = {
                    loaded = true
                    failed = false
                    onImageReady?.invoke()
                },
                onError = {
                    loaded = false
                    failed = true
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun CoverPlaceholderText(title: String, fontSizeSp: Int) {
    Text(
        text = title.take(4).ifBlank { "♪" },
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
        fontSize = fontSizeSp.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Clip,
        modifier = Modifier.padding(6.dp)
    )
}
