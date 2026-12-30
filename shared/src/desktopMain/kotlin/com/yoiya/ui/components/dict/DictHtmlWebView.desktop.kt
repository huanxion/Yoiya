package com.yoiya.ui.components.dict

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.Gson
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.ui.components.ExpressiveTonalButton
import kotlinx.coroutines.delay
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
actual fun DictHtmlWebView(
    payload: DictLookupPayload,
    dictStyles: Map<String, String>,
    savedKeys: Set<String>,
    compact: Boolean,
    compactMeta: Boolean,
    expandMode: String,
    fontScale: Float,
    showAskAi: Boolean,
    showDeepL: Boolean,
    containerColor: Color?,
    bottomContentPaddingDp: Int,
    horizontalContentPaddingDp: Int,
    slotKey: String,
    dictsDir: File?,
    legacyFushiDictsDir: File?,
    modifier: Modifier,
    onLookupTerm: (String) -> Unit,
    onToggleSave: (expression: String, reading: String, summary: String) -> Unit,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
    onAskAi: ((String) -> Unit)?,
    onDeepL: ((String) -> Unit)?,
    onOpenExternalUrl: (String) -> Unit
) {
    if (dictsDir != null || legacyFushiDictsDir != null) {
        DesktopOsrDictPool.configureMediaDirs(dictsDir, legacyFushiDictsDir)
    }
    val kcefState by DesktopKcefManager.state.collectAsState()

    when (val st = kcefState) {
        is KcefState.Ready -> {
            DesktopOsrDictWebView(
                slotKey = slotKey,
                payload = payload,
                dictStyles = dictStyles,
                savedKeys = savedKeys,
                compact = compact,
                compactMeta = compactMeta,
                expandMode = expandMode,
                fontScale = fontScale,
                showAskAi = showAskAi,
                showDeepL = showDeepL,
                containerColor = containerColor,
                bottomContentPaddingDp = bottomContentPaddingDp,
                horizontalContentPaddingDp = horizontalContentPaddingDp,
                modifier = modifier,
                onLookupTerm = onLookupTerm,
                onToggleSave = onToggleSave,
                onSpeak = onSpeak,
                onCopy = onCopy,
                onAskAi = onAskAi,
                onDeepL = onDeepL,
                onOpenExternalUrl = onOpenExternalUrl
            )
        }
        is KcefState.Initializing -> {
            Column(modifier = modifier) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "正在启动桌面词典渲染内核…（当前暂以基础模式显示）",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                DictPlainFallbackView(
                    payload = payload,
                    fontScale = fontScale,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
        is KcefState.Extracting -> {
            Column(modifier = modifier) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "正在解压桌面 Chromium 词典内核…（当前暂以基础模式显示）",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                DictPlainFallbackView(
                    payload = payload,
                    fontScale = fontScale,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
        is KcefState.Downloading -> {
            Column(modifier = modifier) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "首次准备桌面 Chromium 词典渲染内核… ${(st.progress * 100).roundToInt()}%（当前暂以基础模式显示）",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    if (st.progress > 0f) {
                        LinearProgressIndicator(
                            progress = { st.progress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
                DictPlainFallbackView(
                    payload = payload,
                    fontScale = fontScale,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
        is KcefState.RestartRequired -> {
            Column(modifier = modifier) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Chromium 词典内核已安装，重启应用后生效（当前暂以基础模式显示）",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                DictPlainFallbackView(
                    payload = payload,
                    fontScale = fontScale,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
        is KcefState.Error, is KcefState.Idle -> {
            val errMsg = (st as? KcefState.Error)?.message ?: "正在等待初始化词典 WebView 内核"
            Column(modifier = modifier) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Chromium 内核暂不可用（$errMsg），已降级为基础释义",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    ExpressiveTonalButton(
                        text = "重试",
                        height = 36.dp,
                        onClick = { DesktopKcefManager.retry() }
                    )
                }
                DictPlainFallbackView(
                    payload = payload,
                    fontScale = fontScale,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun DesktopOsrDictWebView(
    slotKey: String,
    payload: DictLookupPayload,
    dictStyles: Map<String, String>,
    savedKeys: Set<String>,
    compact: Boolean,
    compactMeta: Boolean,
    expandMode: String,
    fontScale: Float,
    showAskAi: Boolean,
    showDeepL: Boolean,
    containerColor: Color?,
    bottomContentPaddingDp: Int,
    horizontalContentPaddingDp: Int,
    modifier: Modifier,
    onLookupTerm: (String) -> Unit,
    onToggleSave: (expression: String, reading: String, summary: String) -> Unit,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
    onAskAi: ((String) -> Unit)?,
    onDeepL: ((String) -> Unit)?,
    onOpenExternalUrl: (String) -> Unit
) {
    val session = remember(slotKey) { DesktopOsrDictPool.getOrCreateSession(slotKey) }
    if (session == null) {
        DictPlainFallbackView(
            payload = payload,
            fontScale = fontScale,
            modifier = modifier
        )
        return
    }

    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f
    // Opaque OSR matches the host container fill for subpixel AA and lower compositing cost.
    val hostBg = containerColor ?: colorScheme.surfaceContainerLow
    val themeJson = remember(colorScheme, isDark, hostBg) {
        buildThemeCssVarsJson(colorScheme, isDark, hostBg = hostBg)
    }
    val gson = remember { Gson() }
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }

    val latestLookup by rememberUpdatedState(onLookupTerm)
    val latestToggleSave by rememberUpdatedState(onToggleSave)
    val latestSpeak by rememberUpdatedState(onSpeak)
    val latestCopy by rememberUpdatedState(onCopy)
    val latestAskAi by rememberUpdatedState(onAskAi)
    val latestDeepL by rememberUpdatedState(onDeepL)
    val latestOpenUrl by rememberUpdatedState(onOpenExternalUrl)

    val attachToken = remember(session) { Any() }

    DisposableEffect(session, attachToken) {
        session.attach(
            token = attachToken,
            actionHandler = { rawJson ->
                dispatchDictBridgeAction(
                    rawJson = rawJson,
                    onLookupTerm = latestLookup,
                    onToggleSave = latestToggleSave,
                    onSpeak = latestSpeak,
                    onCopy = latestCopy,
                    onAskAi = latestAskAi,
                    onDeepL = latestDeepL,
                    onOpenExternalUrl = latestOpenUrl
                )
            },
            externalUrlHandler = { url ->
                latestOpenUrl(url)
            }
        )
        onDispose {
            // Refcounted detach: never freezes Chromium if a new branch already attached
            session.detach(attachToken)
        }
    }

    var canvasSizePx by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(session, attachToken, canvasSizePx, density.density) {
        if (canvasSizePx.width > 0 && canvasSizePx.height > 0) {
            session.updateViewport(attachToken, canvasSizePx.width, canvasSizePx.height, density.density)
        }
    }

    val renderSeqCounter = remember(session) { intArrayOf(0) }
    val renderPair = remember(
        payload,
        dictStyles,
        compact,
        compactMeta,
        expandMode,
        showAskAi,
        showDeepL,
        bottomContentPaddingDp,
        horizontalContentPaddingDp
    ) {
        val nextSeq = ++renderSeqCounter[0]
        val json = buildDictRenderPayloadJson(
            payload = payload,
            dictStyles = dictStyles,
            savedKeys = savedKeys,
            compact = compact,
            compactMeta = compactMeta,
            expandMode = expandMode,
            fontScale = fontScale,
            showAskAi = showAskAi,
            showDeepL = showDeepL,
            renderSeq = nextSeq,
            bottomPaddingPx = bottomContentPaddingDp,
            horizontalPaddingPx = horizontalContentPaddingDp
        )
        nextSeq to json
    }
    val renderSeq = renderPair.first
    val renderJson = renderPair.second
    val savedKeysJson = remember(savedKeys) { buildSavedKeysJson(savedKeys) }

    val readySignal = session.shellReadyTick
    val isReady = session.mainLoaded || readySignal > 0

    LaunchedEffect(session, isReady, readySignal, themeJson) {
        if (!isReady) return@LaunchedEffect
        if (session.needsThemePush(themeJson) || readySignal > 0) {
            session.executeJs("window.__updateTheme && window.__updateTheme(${gson.toJson(themeJson)});")
        }
    }

    LaunchedEffect(session, isReady, readySignal, renderSeq, renderJson) {
        if (!isReady) return@LaunchedEffect
        val mustPush = session.needsRenderPush(renderJson) || session.ackedSeq < renderSeq
        if (!mustPush) return@LaunchedEffect
        val pushJs = "window.__updateTheme && window.__updateTheme(${gson.toJson(themeJson)});" +
            "window.__renderDictState && window.__renderDictState(${gson.toJson(renderJson)});" +
            "window.__updateFontScale && window.__updateFontScale($fontScale);" +
            "window.__updateSavedKeys && window.__updateSavedKeys(${gson.toJson(savedKeysJson)});"
        session.executeJs(pushJs)
        val retries = listOf(60L, 140L, 320L, 700L, 1200L)
        for (waitMs in retries) {
            if (session.ackedSeq >= renderSeq) break
            delay(waitMs)
            if (session.ackedSeq >= renderSeq) break
            session.executeJs(pushJs)
        }
    }

    LaunchedEffect(session, isReady, readySignal, fontScale) {
        if (!isReady) return@LaunchedEffect
        if (session.needsFontScalePush(fontScale)) {
            session.executeJs("window.__updateFontScale && window.__updateFontScale($fontScale);")
        }
    }

    LaunchedEffect(session, isReady, readySignal, savedKeysJson) {
        if (!isReady) return@LaunchedEffect
        if (session.needsSavedKeysPush(savedKeysJson)) {
            session.executeJs("window.__updateSavedKeys && window.__updateSavedKeys(${gson.toJson(savedKeysJson)});")
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .focusRequester(focusRequester)
            .focusable()
            .onGloballyPositioned { coords ->
                val sz = coords.size
                if (sz.width > 0 && sz.height > 0 && sz != canvasSizePx) {
                    canvasSizePx = sz
                    session.updateViewport(attachToken, sz.width, sz.height, density.density)
                }
            }
            .onSizeChanged { sz ->
                if (sz.width > 0 && sz.height > 0) {
                    canvasSizePx = sz
                    session.updateViewport(attachToken, sz.width, sz.height, density.density)
                }
            }
            .pointerHoverIcon(session.cursorIcon)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    ev.isCtrlPressed && (
                        ev.key == Key.Equals ||
                            ev.key == Key.Plus ||
                            ev.key == Key.Minus ||
                            ev.key == Key.Zero ||
                            ev.key == Key.NumPadAdd ||
                            ev.key == Key.NumPadSubtract ||
                            ev.key == Key.NumPad0
                        ) -> {
                        true
                    }
                    ev.isCtrlPressed && ev.key == Key.C -> {
                        session.copySelection()
                        true
                    }
                    ev.key == Key.DirectionDown -> {
                        session.sendKey(KeyEvent.KEY_PRESSED, KeyEvent.VK_DOWN)
                        session.sendKey(KeyEvent.KEY_RELEASED, KeyEvent.VK_DOWN)
                        true
                    }
                    ev.key == Key.DirectionUp -> {
                        session.sendKey(KeyEvent.KEY_PRESSED, KeyEvent.VK_UP)
                        session.sendKey(KeyEvent.KEY_RELEASED, KeyEvent.VK_UP)
                        true
                    }
                    ev.key == Key.PageDown -> {
                        session.sendKey(KeyEvent.KEY_PRESSED, KeyEvent.VK_PAGE_DOWN)
                        session.sendKey(KeyEvent.KEY_RELEASED, KeyEvent.VK_PAGE_DOWN)
                        true
                    }
                    ev.key == Key.PageUp -> {
                        session.sendKey(KeyEvent.KEY_PRESSED, KeyEvent.VK_PAGE_UP)
                        session.sendKey(KeyEvent.KEY_RELEASED, KeyEvent.VK_PAGE_UP)
                        true
                    }
                    ev.key == Key.Home || ev.key == Key.MoveHome -> {
                        session.sendKey(KeyEvent.KEY_PRESSED, KeyEvent.VK_HOME)
                        session.sendKey(KeyEvent.KEY_RELEASED, KeyEvent.VK_HOME)
                        true
                    }
                    ev.key == Key.MoveEnd -> {
                        session.sendKey(KeyEvent.KEY_PRESSED, KeyEvent.VK_END)
                        session.sendKey(KeyEvent.KEY_RELEASED, KeyEvent.VK_END)
                        true
                    }
                    else -> false
                }
            }
            .pointerInput(session, density.density) {
                var lastClickTime = 0L
                var lastClickX = 0f
                var lastClickY = 0f
                var clickCount = 0
                var activeButton = MouseEvent.NOBUTTON

                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Main)
                        val change = event.changes.firstOrNull() ?: continue
                        val xDip = (change.position.x / density.density).roundToInt()
                        val yDip = (change.position.y / density.density).roundToInt()

                        var mods = 0
                        if (event.keyboardModifiers.isShiftPressed) mods = mods or InputEvent.SHIFT_DOWN_MASK
                        if (event.keyboardModifiers.isCtrlPressed) mods = mods or InputEvent.CTRL_DOWN_MASK
                        if (event.keyboardModifiers.isAltPressed) mods = mods or InputEvent.ALT_DOWN_MASK
                        if (event.buttons.isPrimaryPressed) mods = mods or InputEvent.BUTTON1_DOWN_MASK
                        if (event.buttons.isTertiaryPressed) mods = mods or InputEvent.BUTTON2_DOWN_MASK
                        if (event.buttons.isSecondaryPressed) mods = mods or InputEvent.BUTTON3_DOWN_MASK

                        when (event.type) {
                            PointerEventType.Move -> {
                                val id = if (event.buttons.isPrimaryPressed || event.buttons.isSecondaryPressed || event.buttons.isTertiaryPressed) {
                                    MouseEvent.MOUSE_DRAGGED
                                } else {
                                    MouseEvent.MOUSE_MOVED
                                }
                                session.sendMouse(id, xDip, yDip, mods)
                            }
                            PointerEventType.Press -> {
                                runCatching { focusRequester.requestFocus() }
                                val now = System.currentTimeMillis()
                                val dist = hypot(
                                    (change.position.x - lastClickX).toDouble(),
                                    (change.position.y - lastClickY).toDouble()
                                )
                                clickCount = if (now - lastClickTime <= 400L && dist <= 8.0 * density.density) {
                                    (clickCount % 3) + 1
                                } else {
                                    1
                                }
                                lastClickTime = now
                                lastClickX = change.position.x
                                lastClickY = change.position.y
                                activeButton = when {
                                    event.buttons.isSecondaryPressed -> MouseEvent.BUTTON3
                                    event.buttons.isTertiaryPressed -> MouseEvent.BUTTON2
                                    else -> MouseEvent.BUTTON1
                                }
                                session.sendMouse(MouseEvent.MOUSE_PRESSED, xDip, yDip, mods, clickCount, activeButton)
                                change.consume()
                            }
                            PointerEventType.Release -> {
                                session.sendMouse(MouseEvent.MOUSE_RELEASED, xDip, yDip, mods, clickCount.coerceAtLeast(1), activeButton)
                                if (activeButton == MouseEvent.BUTTON1) {
                                    session.sendMouse(MouseEvent.MOUSE_CLICKED, xDip, yDip, mods, clickCount.coerceAtLeast(1), activeButton)
                                }
                                activeButton = MouseEvent.NOBUTTON
                                change.consume()
                            }
                            PointerEventType.Exit -> {
                                session.sendMouse(MouseEvent.MOUSE_EXITED, xDip, yDip, mods)
                            }
                            PointerEventType.Enter -> {
                                session.sendMouse(MouseEvent.MOUSE_ENTERED, xDip, yDip, mods)
                            }
                            PointerEventType.Scroll -> {
                                val awtWheel = event.awtEventOrNull as? MouseWheelEvent
                                if (event.keyboardModifiers.isCtrlPressed || awtWheel?.isControlDown == true) {
                                    change.consume()
                                    continue
                                }
                                val dx = change.scrollDelta.x.toDouble()
                                val dy = change.scrollDelta.y.toDouble()
                                if (dx != 0.0 || dy != 0.0) {
                                    val isBlockScroll = awtWheel?.scrollType == MouseWheelEvent.WHEEL_BLOCK_SCROLL
                                    val pixelsPerNotch = when {
                                        isBlockScroll ->
                                            maxOf(240.0, session.viewH * 0.85)
                                        awtWheel != null && awtWheel.scrollAmount > 0 ->
                                            awtWheel.scrollAmount * (100.0 / 3.0)
                                        else -> 100.0
                                    }
                                    val isTouchpad = OsrScrollClassifier.isTouchpadDelta(
                                        dxDelta = dx,
                                        dyDelta = dy,
                                        preciseWheelRotation = awtWheel?.preciseWheelRotation,
                                        isBlockScroll = isBlockScroll
                                    )
                                    if (isTouchpad) {
                                        session.resetScrollAccumulator()
                                        session.scrollBy(
                                            xDip = xDip,
                                            yDip = yDip,
                                            dxDip = dx * pixelsPerNotch,
                                            dyDip = dy * pixelsPerNotch
                                        )
                                    } else {
                                        session.sendWheelDelta(
                                            xDip = xDip,
                                            yDip = yDip,
                                            dxDelta = dx,
                                            dyDelta = dy,
                                            modifiers = mods and InputEvent.CTRL_DOWN_MASK.inv(),
                                            pixelsPerNotch = pixelsPerNotch
                                        )
                                    }
                                    change.consume()
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }
    ) {
        val frameVer = session.presenter.frameVersion
        if (frameVer >= 0L) {
            drawIntoCanvas { composeCanvas ->
                session.presenter.drawToSkiaCanvas(
                    composeCanvas.nativeCanvas,
                    size.width,
                    size.height
                )
            }
        }
    }
}
