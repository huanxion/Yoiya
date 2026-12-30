package com.yoiya.ui.components.dict

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.viewinterop.AndroidView
import com.google.gson.Gson
import com.yoiya.app.dict.DictMediaStore
import com.yoiya.app.model.DictLookupPayload
import com.yoiya.ui.navigation.LocalPageActive
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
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
    val colorScheme = MaterialTheme.colorScheme
    val pageActive = LocalPageActive.current
    val isDark = colorScheme.background.luminance() < 0.5f
    val themeJson = remember(colorScheme, isDark) { buildThemeCssVarsJson(colorScheme, isDark) }
    val shellHtml = remember { buildDictShellHtml() }
    val gson = remember { Gson() }

    val latestLookup by rememberUpdatedState(onLookupTerm)
    val latestToggleSave by rememberUpdatedState(onToggleSave)
    val latestSpeak by rememberUpdatedState(onSpeak)
    val latestCopy by rememberUpdatedState(onCopy)
    val latestAskAi by rememberUpdatedState(onAskAi)
    val latestDeepL by rememberUpdatedState(onDeepL)
    val latestOpenUrl by rememberUpdatedState(onOpenExternalUrl)

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val cachedWebView = remember { arrayOfNulls<WebView>(1) }
    val dictsDirRef = remember { AtomicReference<File?>(null) }
    val legacyFushiDirRef = remember { AtomicReference<File?>(null) }
    dictsDirRef.set(dictsDir)
    legacyFushiDirRef.set(legacyFushiDictsDir)
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pageReady by remember { mutableStateOf(false) }

    val renderJson = remember(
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
        buildDictRenderPayloadJson(
            payload = payload,
            dictStyles = dictStyles,
            savedKeys = savedKeys,
            compact = compact,
            compactMeta = compactMeta,
            expandMode = expandMode,
            fontScale = fontScale,
            showAskAi = showAskAi,
            showDeepL = showDeepL,
            bottomPaddingPx = bottomContentPaddingDp,
            horizontalPaddingPx = horizontalContentPaddingDp
        )
    }
    val savedKeysJson = remember(savedKeys) { buildSavedKeysJson(savedKeys) }

    // Push theme incrementally with zero reload
    LaunchedEffect(pageReady, webViewRef, themeJson) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!pageReady) return@LaunchedEffect
        wv.evaluateJavascript("window.__updateTheme && window.__updateTheme(${gson.toJson(themeJson)});", null)
    }

    // Push full dict entries only when query/result/styles/options change
    LaunchedEffect(pageReady, webViewRef, renderJson) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!pageReady) return@LaunchedEffect
        wv.evaluateJavascript("window.__updateTheme && window.__updateTheme(${gson.toJson(themeJson)});", null)
        wv.evaluateJavascript("window.__renderDictState && window.__renderDictState(${gson.toJson(renderJson)});", null)
    }

    // Incremental font scale update without scroll reset
    LaunchedEffect(pageReady, webViewRef, fontScale) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!pageReady) return@LaunchedEffect
        wv.evaluateJavascript("window.__updateFontScale && window.__updateFontScale($fontScale);", null)
    }

    // Incremental star/bookmark update without scroll reset
    LaunchedEffect(pageReady, webViewRef, savedKeysJson) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (!pageReady) return@LaunchedEffect
        wv.evaluateJavascript("window.__updateSavedKeys && window.__updateSavedKeys(${gson.toJson(savedKeysJson)});", null)
    }

    DisposableEffect(Unit) {
        onDispose {
            val wv = cachedWebView[0] ?: webViewRef
            try {
                (wv?.parent as? ViewGroup)?.removeView(wv)
                wv?.stopLoading()
                wv?.removeJavascriptInterface("YoiyaDictBridge")
                wv?.destroy()
            } catch (_: Throwable) {
            }
            cachedWebView[0] = null
            webViewRef = null
        }
    }

    if (pageActive) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                val existing = cachedWebView[0]
                if (existing != null) {
                    (existing.parent as? ViewGroup)?.removeView(existing)
                    existing.translationX = 0f
                    existing.translationY = 0f
                    existing.scaleX = 1f
                    existing.scaleY = 1f
                    existing.alpha = 1f
                    existing.visibility = View.VISIBLE
                    existing.post {
                        existing.requestLayout()
                        existing.invalidate()
                    }
                    webViewRef = existing
                    existing
                } else {
                    val fallbackDictsDir = File(ctx.filesDir, "data/dicts")
                    val fallbackLegacyDir = File(ctx.filesDir, "data/fushi_dicts")
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(AndroidColor.TRANSPARENT)
                        isVerticalScrollBarEnabled = true
                        isHorizontalScrollBarEnabled = false
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = false
                            databaseEnabled = false
                            allowFileAccess = false
                            allowContentAccess = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            cacheMode = WebSettings.LOAD_NO_CACHE
                            textZoom = 100
                            setSupportZoom(false)
                            builtInZoomControls = false
                            displayZoomControls = false
                        }
                        setOnTouchListener { v, _ ->
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            false
                        }
                        addJavascriptInterface(object {
                            @JavascriptInterface
                            fun postMessage(rawJson: String) {
                                mainHandler.post {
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
                                }
                            }
                        }, "YoiyaDictBridge")
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val uri = request?.url ?: return super.shouldInterceptRequest(view, request)
                                val encodedPath = uri.encodedPath ?: ""
                                if (uri.host.equals("yoiya.local", ignoreCase = true) &&
                                    encodedPath.startsWith(DictMediaStore.MEDIA_URL_PREFIX)
                                ) {
                                    val parsed = DictMediaStore.parseMediaRequestPath(encodedPath)
                                    if (parsed != null) {
                                        val (dictId, relPath) = parsed
                                        val media = DictMediaStore.resolveMedia(
                                            dictsDir = dictsDirRef.get() ?: fallbackDictsDir,
                                            dictId = dictId,
                                            rawPath = relPath,
                                            legacyFushiDir = legacyFushiDirRef.get() ?: fallbackLegacyDir
                                        )
                                        if (media != null) {
                                            val mime = media.mimeType
                                            val encoding = if (mime.startsWith("image/svg") || mime.startsWith("text/")) "UTF-8" else null
                                            return try {
                                                WebResourceResponse(
                                                    mime,
                                                    encoding,
                                                    200,
                                                    "OK",
                                                    mapOf(
                                                        "Cache-Control" to "no-cache",
                                                        "Access-Control-Allow-Origin" to "*"
                                                    ),
                                                    media.openStream()
                                                )
                                            } catch (_: Throwable) {
                                                null
                                            }
                                        }
                                    }
                                    return WebResourceResponse(
                                        "text/plain",
                                        "UTF-8",
                                        404,
                                        "Not Found",
                                        emptyMap(),
                                        ByteArrayInputStream(ByteArray(0))
                                    )
                                }
                                return super.shouldInterceptRequest(view, request)
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString() ?: return false
                                if (url.startsWith("https://yoiya.local/")) return false
                                if (url.startsWith("http://") || url.startsWith("https://")) {
                                    latestOpenUrl(url)
                                    return true
                                }
                                return true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                pageReady = true
                            }
                        }
                        visibility = View.VISIBLE
                        cachedWebView[0] = this
                        webViewRef = this
                        loadDataWithBaseURL("https://yoiya.local/", shellHtml, "text/html", "UTF-8", null)
                    }
                }
            },
            update = { view ->
                if (view.visibility != View.VISIBLE) {
                    view.visibility = View.VISIBLE
                }
                if (view.translationX != 0f || view.translationY != 0f) {
                    view.translationX = 0f
                    view.translationY = 0f
                }
                if (view.alpha != 1f) {
                    view.alpha = 1f
                }
            },
            onRelease = { view ->
                try {
                    (view.parent as? ViewGroup)?.removeView(view)
                } catch (_: Throwable) {
                }
            }
        )
    }
}
