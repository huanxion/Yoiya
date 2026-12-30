package com.yoiya.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme
import com.yoiya.ui.platform.platformDefaultFontFamily
import com.yoiya.ui.platform.platformNoFontPaddingStyle
import com.yoiya.ui.platform.rememberPlatformNativeDynamicColorScheme
import kotlin.math.roundToInt

val ExpressiveSpringSpatial = YoiyaMotion.spatialDefault<Float>()

val ExpressiveSpringBounce = YoiyaMotion.spatialFast<Float>()

val YoiyaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(YoiyaRadius.Control),
    medium = RoundedCornerShape(YoiyaRadius.SubCard),
    large = RoundedCornerShape(YoiyaRadius.Card),
    extraLarge = RoundedCornerShape(YoiyaRadius.Pane)
)

private fun buildAppTypography(fontFamily: FontFamily?): Typography {
    val base = Typography()
    val noFontPadding = platformNoFontPaddingStyle()
    fun TextStyle.headingStyle(): TextStyle = copy(
        fontFamily = fontFamily ?: this.fontFamily,
        lineHeight = 1.25.em,
        platformStyle = noFontPadding,
        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
    )
    fun TextStyle.bodyStyle(): TextStyle = copy(
        fontFamily = fontFamily ?: this.fontFamily,
        lineHeight = 1.45.em,
        platformStyle = noFontPadding,
        lineHeightStyle = YoiyaLineStyles.TrimmedCenter
    )
    fun TextStyle.labelStyle(): TextStyle = copy(
        fontFamily = fontFamily ?: this.fontFamily,
        lineHeight = 1.2.em,
        platformStyle = noFontPadding,
        lineHeightStyle = YoiyaLineStyles.UntrimmedCenter
    )
    return base.copy(
        displayLarge = base.displayLarge.headingStyle(),
        displayMedium = base.displayMedium.headingStyle(),
        displaySmall = base.displaySmall.headingStyle(),
        headlineLarge = base.headlineLarge.headingStyle(),
        headlineMedium = base.headlineMedium.headingStyle(),
        headlineSmall = base.headlineSmall.headingStyle(),
        titleLarge = base.titleLarge.headingStyle(),
        titleMedium = base.titleMedium.headingStyle(),
        titleSmall = base.titleSmall.headingStyle(),
        bodyLarge = base.bodyLarge.bodyStyle(),
        bodyMedium = base.bodyMedium.bodyStyle(),
        bodySmall = base.bodySmall.bodyStyle(),
        labelLarge = base.labelLarge.labelStyle(),
        labelMedium = base.labelMedium.labelStyle(),
        labelSmall = base.labelSmall.labelStyle()
    )
}

fun parseHexColor(hex: String, fallback: Color = Color(0xFF6750A4)): Color {
    val clean = hex.trim().removePrefix("#")
    return try {
        when (clean.length) {
            6 -> Color(0xFF000000L or clean.toLong(16))
            8 -> Color(clean.toLong(16))
            else -> fallback
        }
    } catch (_: Throwable) {
        fallback
    }
}

fun colorToHex(color: Color): String {
    val r = (color.red * 255f).toInt().coerceIn(0, 255)
    val g = (color.green * 255f).toInt().coerceIn(0, 255)
    val b = (color.blue * 255f).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

@Immutable
data class YoiyaThemeParams(
    val seedHex: String,
    val isDark: Boolean,
    val variant: String,
    val isAchromaticSeed: Boolean = false,
    val useNativeDynamicScheme: Boolean = false,
    val nativeRefreshKey: Int = 0
)

/**
 * Zero-recomposition theme switcher:
 * captures the outgoing frame into a GPU [rememberGraphicsLayer] snapshot, applies the
 * incoming [ColorScheme] in strictly 1 recomposition underneath, and cross-fades the
 * snapshot out over 220ms purely on the GPU. Rapid continuous seed drags (e.g. RGB sliders)
 * bypass snapshot capture for instant real-time feedback.
 */
@Composable
fun YoiyaThemeTransitionHost(
    targetParams: YoiyaThemeParams,
    animateEnabled: Boolean,
    onSystemBarStyleChanged: ((surfaceColor: Color, isDark: Boolean) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val graphicsLayer = rememberGraphicsLayer()
    var recordForCapture by remember { mutableStateOf(false) }
    var appliedParams by remember { mutableStateOf(targetParams) }
    var snapshotBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    val fadeAlpha = remember { Animatable(0f) }
    val lastSeedChangeTs = remember { longArrayOf(0L) }

    LaunchedEffect(targetParams) {
        if (targetParams == appliedParams) return@LaunchedEffect
        val modeOrStyleChanged = targetParams.isDark != appliedParams.isDark ||
            targetParams.variant != appliedParams.variant ||
            targetParams.useNativeDynamicScheme != appliedParams.useNativeDynamicScheme ||
            targetParams.isAchromaticSeed != appliedParams.isAchromaticSeed
        val now = System.currentTimeMillis()
        val rapidSeedDrag = !modeOrStyleChanged && (now - lastSeedChangeTs[0] < 260L)
        lastSeedChangeTs[0] = now

        if (!animateEnabled || rapidSeedDrag) {
            recordForCapture = false
            snapshotBitmap = null
            appliedParams = targetParams
            return@LaunchedEffect
        }

        // On-demand single-frame recording: zero permanent offscreen RenderTarget during normal scrolling
        recordForCapture = true
        withFrameNanos { }
        val captured = if (graphicsLayer.size.width > 0 && graphicsLayer.size.height > 0) {
            runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
        } else null
        recordForCapture = false

        if (captured != null) {
            snapshotBitmap = captured
            fadeAlpha.snapTo(1f)
        }
        appliedParams = targetParams
        if (captured != null) {
            withFrameNanos { }
            fadeAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 220, easing = YoiyaMotion.StandardEasing)
            )
            snapshotBitmap = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (recordForCapture) {
                        Modifier.drawWithContent {
                            graphicsLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(graphicsLayer)
                        }
                    } else Modifier
                )
        ) {
            YoiyaTheme(
                seedHex = appliedParams.seedHex,
                isDark = appliedParams.isDark,
                variant = appliedParams.variant,
                isAchromaticSeed = appliedParams.isAchromaticSeed,
                useNativeDynamicScheme = appliedParams.useNativeDynamicScheme,
                nativeRefreshKey = appliedParams.nativeRefreshKey,
                onSystemBarStyleChanged = onSystemBarStyleChanged,
                content = content
            )
        }

        val snap = snapshotBitmap
        if (snap != null) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = fadeAlpha.value.coerceIn(0f, 1f)
                    }
            ) {
                val w = size.width.roundToInt().coerceAtLeast(1)
                val h = size.height.roundToInt().coerceAtLeast(1)
                drawImage(
                    image = snap,
                    dstSize = IntSize(w, h)
                )
            }
        }
    }
}

@Composable
fun YoiyaTheme(
    seedHex: String,
    isDark: Boolean,
    variant: String,
    isAchromaticSeed: Boolean = false,
    useNativeDynamicScheme: Boolean = false,
    nativeRefreshKey: Int = 0,
    onSystemBarStyleChanged: ((surfaceColor: Color, isDark: Boolean) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val style = if (isAchromaticSeed) {
        PaletteStyle.Monochrome
    } else {
        when (variant) {
            "vibrant" -> PaletteStyle.Vibrant
            "tonalSpot" -> PaletteStyle.TonalSpot
            "expressive" -> PaletteStyle.Expressive
            else -> PaletteStyle.Fidelity
        }
    }
    val seedColor = parseHexColor(seedHex)
    val appTypography = remember { buildAppTypography(platformDefaultFontFamily()) }

    val nativeScheme = if (useNativeDynamicScheme) {
        rememberPlatformNativeDynamicColorScheme(isDark = isDark, refreshKey = nativeRefreshKey)
    } else {
        null
    }
    val rawScheme = nativeScheme ?: rememberDynamicColorScheme(
        seedColor = seedColor,
        isDark = isDark,
        isAmoled = false,
        style = style
    )
    val cleanTarget = if (isDark) {
        rawScheme.copy(
            background = Color(0xFF0B0C0E),
            surface = Color(0xFF0B0C0E),
            surfaceBright = Color(0xFF313642),
            surfaceDim = Color(0xFF08090B),
            surfaceContainerLowest = Color(0xFF1C1E24),
            surfaceContainerLow = Color(0xFF14161B),
            surfaceContainer = Color(0xFF23262E),
            surfaceContainerHigh = Color(0xFF2B2F39),
            surfaceContainerHighest = Color(0xFF343945),
            surfaceVariant = Color(0xFF262A33),
            outlineVariant = Color(0xFF3A404E)
        )
    } else {
        rawScheme.copy(
            background = Color(0xFFFFFFFF),
            surface = Color(0xFFFFFFFF),
            surfaceBright = Color(0xFFFFFFFF),
            surfaceDim = Color(0xFFF2F4F7),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFF8F9FA),
            surfaceContainer = Color(0xFFF3F4F6),
            surfaceContainerHigh = Color(0xFFECEEF2),
            surfaceContainerHighest = Color(0xFFE4E7EC),
            surfaceVariant = Color(0xFFF1F3F5),
            outlineVariant = Color(0xFFDCE1EA)
        )
    }

    MaterialTheme(
        colorScheme = cleanTarget,
        typography = appTypography,
        shapes = YoiyaShapes
    ) {
        val surface = cleanTarget.background
        LaunchedEffect(surface, isDark) {
            onSystemBarStyleChanged?.invoke(surface, isDark)
        }
        content()
    }
}
