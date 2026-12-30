package com.yoiya.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yoiya.ui.platform.PlatformInfo

/**
 * Yoiya Compose Multiplatform 统一设计 Token。
 *
 * 所有一级页面、设置子页、弹窗与公共组件应优先引用本文件中的常量，
 * 避免散落的魔数导致跨页面间距、圆角、高度与光学排版漂移。
 * 完整规范说明见 `docs/DESIGN_SYSTEM.md`。
 */
object YoiyaSpacing {
    // 4dp / 8dp 基础步进网格
    val Xxs = 2.dp
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 20.dp
    val Xxl = 24.dp

    // 页面骨架与顶栏锚点（四页一级 Tab 严格一致）
    val PageHorizontalCompact = 16.dp
    val PageHorizontalDesktop = 24.dp
    val PageTopCompact = 12.dp
    val PageTopDesktop = 16.dp
    val HeaderBottomCompact = 8.dp
    val HeaderBottomDesktop = 12.dp

    // 容器与排版节拍
    val SectionGap = 16.dp
    val CardPadding = 16.dp
    val SubCardPaddingHorizontal = 14.dp
    val SubCardPaddingVertical = 10.dp
    val SubCardGap = 8.dp
    val ControlGap = 8.dp
    val FieldLabelGap = 6.dp
    val TitleToSubtitle = 4.dp

    // 桌面双栏与滚动条安全槽位
    val DesktopPaneGap = 20.dp
    val DesktopScrollbarGutter = 14.dp

    // 手机端悬浮底栏避让
    val MobileDockClearance = 112.dp
}

object YoiyaRadius {
    // 三级同心圆角体系：Pane (24) -> Card (20) -> SubCard / Field (14)
    val Pane = 24.dp
    val Card = 20.dp
    val SubCard = 14.dp
    val Field = 14.dp
    val Control = 12.dp
    val CoverSmall = 10.dp
    val CoverLarge = 14.dp
    /** Proportional editor 40dp cover radius matching Card (~9%–12.5% crisp square). */
    val CoverEditorFromCard = 5.dp
    /** Proportional editor 40dp cover radius matching ListRow (10/60 = 16.7% soft square). */
    val CoverEditorFromList = 7.dp
    val EmptyIcon = 16.dp

    fun editorCoverCorner(projectListLayout: String, isCompact: Boolean): Dp {
        val useCard = when (projectListLayout) {
            "card" -> true
            "list" -> false
            else -> !isCompact
        }
        return if (useCard) CoverEditorFromCard else CoverEditorFromList
    }
}

object YoiyaControlSize {
    val HeaderRow = 40.dp
    val Pill = 36.dp
    val Field = 44.dp
    val SearchBar = 48.dp
    val SearchSubmit = 38.dp
    val Slider = 28.dp
    val Chip = 20.dp
    val ButtonIcon = 15.dp
    val MenuIcon = 18.dp
}

object YoiyaBorder {
    val Width = 1.dp
    val FocusWidth = 1.5.dp
    const val HairlineAlpha = 0.28f
    const val GalleryCardAlpha = 0.28f
    /** Desktop (shadowless) light-mode refined Linear/macOS hairline on pure white `#FFFFFF`. */
    const val DesktopLightHairlineAlpha = 0.65f
    /** Craft / Apple Dark Mode vertical top-catchlight specular rim (eliminates 4-sided wireframe box). */
    const val DarkHairlineAlpha = 0.055f
    const val DarkPaneRimAlpha = 0.04f

    @Composable
    fun hairline(alpha: Float = HairlineAlpha): BorderStroke = BorderStroke(
        width = Width,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = alpha)
    )

    @Composable
    fun cardBorder(
        lightAlpha: Float = HairlineAlpha,
        darkAlpha: Float = DarkHairlineAlpha
    ): BorderStroke {
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        return if (isDark) {
            BorderStroke(
                width = Width,
                brush = Brush.verticalGradient(
                    0.0f to Color.White.copy(alpha = darkAlpha),
                    0.32f to Color.White.copy(alpha = darkAlpha * 0.32f),
                    1.0f to Color.White.copy(alpha = darkAlpha * 0.10f)
                )
            )
        } else {
            val effectiveLightAlpha = if (PlatformInfo.isDesktop) {
                lightAlpha.coerceAtLeast(DesktopLightHairlineAlpha)
            } else {
                lightAlpha
            }
            BorderStroke(
                width = Width,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = effectiveLightAlpha)
            )
        }
    }
}

object YoiyaElevation {
    val Card = 5.dp
    val CardHover = 8.dp

    @Composable
    fun Modifier.yoiyaCardShadow(
        shape: Shape,
        elevation: Dp = Card
    ): Modifier {
        // Desktop (Skia/Skiko) draws Modifier.shadow with a hard bottom bevel that looks plastic;
        // desktop cards rely on refined hairlines (`DesktopLightHairlineAlpha`) & dark catchlight rims instead.
        if (PlatformInfo.isDesktop || elevation <= 0.dp) return this
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        return if (isDark) {
            this.shadow(
                elevation = (elevation * 0.85f).coerceAtLeast(3.dp),
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.55f),
                spotColor = Color.Black.copy(alpha = 0.65f)
            )
        } else {
            this.shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.22f),
                spotColor = Color.Black.copy(alpha = 0.26f)
            )
        }
    }
}

object YoiyaLineStyles {
    /** 标题、正文与堆叠文字块：去除首尾多余行距，居中对齐，便于与封面/图标及兄弟文本等距排布 */
    val TrimmedCenter = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )

    /** 单行胶囊、按钮与输入控件：保留对称行高空间，严格垂直居中 */
    val UntrimmedCenter = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.None
    )
}

@Immutable
data class MobileDockMetrics(
    val scale: Float,
    val pillHeight: Dp,
    val pillCorner: Dp,
    val pillInnerPadding: Dp,
    val pillInnerCorner: Dp,
    val slotWidth: Dp,
    val slotHeight: Dp,
    val slotGap: Dp,
    val iconSize: Dp,
    val fabSize: Dp,
    val fabCornerIdle: Dp,
    val fabCornerPressed: Dp,
    val fabIconSize: Dp,
    val groupGap: Dp,
    val glowRadius: Dp,
    val glowOffsetY: Dp,
    val outerPadHorizontal: Dp,
    val outerPadVertical: Dp,
    val listBottomClearance: Dp,
    val emptyCardBottomClearance: Dp,
    val snackbarBottomClearance: Dp,
    val searchTabDockClearance: Dp,
    val editorFloatingBtnSize: Dp,
    val editorFloatingIconSize: Dp,
    val editorFloatingBtnGap: Dp,
    val editorFloatingPadH: Dp,
    val editorFloatingPadV: Dp,
    val editorFloatingDockClearance: Dp
)

/**
 * Computes mobile dock & editor floating toolbar metrics calibrated to the 342dp reference device
 * (main card width 310dp = dock width 310dp, editor 6-button toolbar = 83.6% of screen width).
 *
 * - Dock horizontally aligns flush with main page cards (`screenWidth - 32dp`).
 * - Vertical/icon sizes scale proportionally and cap at 1.12x on 412dp+ wide phones,
 *   distributing any remaining horizontal room cleanly to `slotWidth` & gaps.
 * - Editor toolbar scales uniformly by `(screenWidth / 342dp).coerceIn(0.84f, 1.12f)`.
 */
fun computeMobileDockMetrics(screenWidth: Dp): MobileDockMetrics {
    val cardWidthDp = (screenWidth.value - 32f).coerceIn(240f, 420f)
    val widthRatio = cardWidthDp / 310f
    val sizeScale = widthRatio.coerceIn(0.78f, 1.12f)

    val pillHeight = (60f * sizeScale).dp
    val pillCorner = (30f * sizeScale).dp
    val pillInnerPadding = (5f * sizeScale).dp
    val pillInnerCorner = (25f * sizeScale).dp
    val slotHeight = (48f * sizeScale).dp
    val fabSize = (62f * sizeScale).dp

    val baseBody = 310f * sizeScale
    val extraH = (cardWidthDp - baseBody).coerceAtLeast(0f)
    val groupGapDp = 12f * sizeScale + extraH * 0.22f
    val slotGapDp = 6f * sizeScale + extraH * 0.08f
    val slotWidthDp = (
        (cardWidthDp - fabSize.value - 2f * groupGapDp - 4f * pillInnerPadding.value - 2f * slotGapDp) / 4f
    ).coerceAtLeast(slotHeight.value)

    val toolbarScale = (screenWidth.value / 342f).coerceIn(0.84f, 1.12f)
    val editorFloatingBtnSize = (40f * toolbarScale).dp
    val editorFloatingIconSize = (17f * toolbarScale).dp
    val editorFloatingBtnGap = (6f * toolbarScale).dp
    val editorFloatingPadH = (8f * toolbarScale).dp
    val editorFloatingPadV = (6f * toolbarScale).dp

    return MobileDockMetrics(
        scale = sizeScale,
        pillHeight = pillHeight,
        pillCorner = pillCorner,
        pillInnerPadding = pillInnerPadding,
        pillInnerCorner = pillInnerCorner,
        slotWidth = slotWidthDp.dp,
        slotHeight = slotHeight,
        slotGap = slotGapDp.dp,
        iconSize = (22f * sizeScale).coerceAtLeast(18.5f).dp,
        fabSize = fabSize,
        fabCornerIdle = (31f * sizeScale).dp,
        fabCornerPressed = (20f * sizeScale).dp,
        fabIconSize = (25f * sizeScale).coerceAtLeast(21f).dp,
        groupGap = groupGapDp.dp,
        glowRadius = (50f * sizeScale).dp,
        glowOffsetY = (6f * sizeScale).dp,
        outerPadHorizontal = 16.dp,
        outerPadVertical = (14f * sizeScale).coerceAtLeast(10f).dp,
        listBottomClearance = fabSize + 50.dp,
        emptyCardBottomClearance = fabSize + 28.dp,
        snackbarBottomClearance = fabSize + 20.dp,
        searchTabDockClearance = fabSize + 34.dp,
        editorFloatingBtnSize = editorFloatingBtnSize,
        editorFloatingIconSize = editorFloatingIconSize,
        editorFloatingBtnGap = editorFloatingBtnGap,
        editorFloatingPadH = editorFloatingPadH,
        editorFloatingPadV = editorFloatingPadV,
        editorFloatingDockClearance = editorFloatingBtnSize + editorFloatingPadV * 2 + 44.dp
    )
}

val LocalMobileDockMetrics = compositionLocalOf { computeMobileDockMetrics(342.dp) }
