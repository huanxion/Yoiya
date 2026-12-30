package com.yoiya.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.Alignment

/**
 * Yoiya Compose Multiplatform 统一动效物理参数与转场预设。
 *
 * 遵循 Material 3 Expressive 的 Spatial（空间）与 Effects（效果）分离原则：
 * - Spatial：克制的轻弹性弹簧（dampingRatio 0.80~0.88），用于位移、尺寸、缩放、侧栏与弹窗入场。
 * - Effects：临界阻尼（dampingRatio 1.0，零过冲）或利落贝塞尔曲线，用于透明度、遮罩与颜色。
 */
object YoiyaMotion {
    // ── Spatial 空间弹簧（克制回弹）──────────────────────────────────────
    fun <T> spatialFast(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.80f,
        stiffness = 620f,
        visibilityThreshold = visibilityThreshold
    )

    fun <T> spatialDefault(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.84f,
        stiffness = 420f,
        visibilityThreshold = visibilityThreshold
    )

    fun <T> spatialGentle(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 0.88f,
        stiffness = 320f,
        visibilityThreshold = visibilityThreshold
    )

    // ── Effects 效果弹簧（临界阻尼，零过冲）──────────────────────────────
    fun <T> effectsFast(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 1.0f,
        stiffness = 3800f,
        visibilityThreshold = visibilityThreshold
    )

    fun <T> effectsDefault(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = 1.0f,
        stiffness = 1600f,
        visibilityThreshold = visibilityThreshold
    )

    // ── 统一曲线与时长 ───────────────────────────────────────────────────
    val StandardEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val PopupEnterEasing = CubicBezierEasing(0.22f, 1.06f, 0.36f, 1f)
    val PopupExitEasing = CubicBezierEasing(0.0f, 0.0f, 0.4f, 1f)

    const val DurationFastMs = 150
    const val DurationDefaultMs = 200
    const val DurationSlideMs = 250

    // 弹窗标准参数
    const val DialogScrimEnterMs = 180
    const val DialogExitMs = 150
    const val DialogScrimMaxAlpha = 0.42f

    // 交互按压微缩放
    const val PressScale = 0.97f

    // ── 复用转场预设 ─────────────────────────────────────────────────────
    fun sidebarEnter(expandFrom: Alignment.Horizontal = Alignment.Start): EnterTransition =
        expandHorizontally(
            expandFrom = expandFrom,
            animationSpec = spatialDefault()
        ) + fadeIn(tween(DurationDefaultMs, easing = EmphasizedDecelerate))

    fun sidebarExit(shrinkTowards: Alignment.Horizontal = Alignment.Start): ExitTransition =
        shrinkHorizontally(
            shrinkTowards = shrinkTowards,
            animationSpec = spatialDefault()
        ) + fadeOut(tween(DurationFastMs, easing = PopupExitEasing))

    fun collapseEnter(expandFrom: Alignment.Vertical = Alignment.Top): EnterTransition =
        expandVertically(
            expandFrom = expandFrom,
            animationSpec = tween(DurationDefaultMs, easing = StandardEasing)
        ) + fadeIn(tween(160, easing = EmphasizedDecelerate))

    fun collapseExit(shrinkTowards: Alignment.Vertical = Alignment.Top): ExitTransition =
        shrinkVertically(
            shrinkTowards = shrinkTowards,
            animationSpec = tween(160, easing = StandardEasing)
        ) + fadeOut(tween(120, easing = PopupExitEasing))

    fun overlayScrimEnter(): EnterTransition =
        fadeIn(tween(DialogScrimEnterMs, easing = EmphasizedDecelerate))

    fun overlayScrimExit(): ExitTransition =
        fadeOut(tween(DialogExitMs, easing = PopupExitEasing))

    fun drawerSlideIn(initialOffsetX: (Int) -> Int = { -it }): EnterTransition =
        slideInHorizontally(
            animationSpec = spatialDefault(),
            initialOffsetX = initialOffsetX
        ) + fadeIn(tween(160, easing = EmphasizedDecelerate))

    fun drawerSlideOut(targetOffsetX: (Int) -> Int = { -it }): ExitTransition =
        slideOutHorizontally(
            animationSpec = tween(180, easing = StandardEasing),
            targetOffsetX = targetOffsetX
        ) + fadeOut(tween(130, easing = PopupExitEasing))
}
