package com.yoiya.ui.platform

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import com.yoiya.app.model.CoverColorExtraction
import com.yoiya.app.model.PickedFileData
import com.yoiya.app.model.SystemAccentInfo
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Timeout
import java.io.File
import java.io.IOException
import java.net.Proxy
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

expect object PlatformInfo {
    val name: String
    val isDesktop: Boolean
}

@Composable
expect fun rememberSystemAccent(): SystemAccentInfo

@Composable
expect fun rememberPlatformNativeDynamicColorScheme(
    isDark: Boolean,
    refreshKey: Int = 0
): ColorScheme?

expect suspend fun extractCoverColor(
    coverUrl: String,
    coversDir: File,
    coverRevision: Int = 0
): CoverColorExtraction?

expect suspend fun extractDominantColor(coverUrl: String, coversDir: File): String?

expect fun getLanUrls(port: Int): List<String>

@Composable
expect fun rememberMultiFilePicker(
    mimeTypes: List<String>,
    extensions: List<String>,
    onResult: (List<PickedFileData>) -> Unit
): () -> Unit

@Composable
expect fun rememberFolderFilesPicker(
    extensions: List<String>,
    onResult: (List<PickedFileData>) -> Unit
): () -> Unit

@Composable
expect fun rememberCompressedImagePicker(
    maxSizePx: Int = 600,
    jpegQuality: Int = 85,
    onResult: (dataUrl: String?) -> Unit
): () -> Unit

data class PickedBinaryFile(
    val file: File,
    val displayName: String,
    val isTempCopy: Boolean
)

@Composable
expect fun rememberBinaryFilePicker(
    mimeTypes: List<String>,
    extensions: List<String>,
    tmpDir: File,
    onResult: (PickedBinaryFile?, error: String?) -> Unit
): () -> Unit

@Composable
expect fun rememberBinaryFileSaver(
    onResult: (savedName: String?, error: String?) -> Unit
): (suggestedFilename: String, mimeType: String, sourceFile: File, deleteSourceAfter: Boolean) -> Unit

@Composable
expect fun rememberTextFileSaver(
    onResult: (savedName: String?, error: String?) -> Unit
): (suggestedFilename: String, mimeType: String, content: String) -> Unit

@Composable
expect fun rememberExternalUrlOpener(): (String) -> Unit

@Composable
expect fun rememberJapaneseSpeaker(): (String) -> Unit

@Composable
expect fun rememberLocalizedAppName(): String

expect fun platformDefaultFontFamily(): FontFamily?

expect fun platformJapaneseFontFamily(): FontFamily?

expect fun platformNoFontPaddingStyle(): androidx.compose.ui.text.PlatformTextStyle?

expect fun platformAnimatedDialogProperties(
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true
): androidx.compose.ui.window.DialogProperties

@Composable
expect fun DisablePlatformDialogDim()

@Composable
expect fun rememberLxgwFontFamily(): FontFamily?

private class ProxyFallbackCall(
    private val primary: OkHttpClient,
    private val direct: OkHttpClient,
    private val originalRequest: Request
) : Call {
    private val cancelled = AtomicBoolean(false)
    private val active = AtomicReference<Call>(primary.newCall(originalRequest))

    override fun request(): Request = originalRequest

    override fun isCanceled(): Boolean = cancelled.get()

    override fun isExecuted(): Boolean = active.get().isExecuted()

    override fun cancel() {
        cancelled.set(true)
        active.get().cancel()
    }

    override fun clone(): Call = ProxyFallbackCall(primary, direct, originalRequest)

    override fun timeout(): Timeout = active.get().timeout()

    override fun execute(): Response {
        val reqWithUa = ensureUserAgent(originalRequest)
        val first = active.get()
        val callToRun = if (reqWithUa === originalRequest) first else primary.newCall(reqWithUa).also { active.set(it) }
        return try {
            val res = callToRun.execute()
            if (!res.isSuccessful && shouldFallbackOnStatus(res.code) && !cancelled.get()) {
                res.close()
                val fallback = direct.newCall(reqWithUa)
                active.set(fallback)
                fallback.execute()
            } else {
                res
            }
        } catch (err: IOException) {
            if (cancelled.get()) throw err
            val fallback = direct.newCall(reqWithUa)
            active.set(fallback)
            fallback.execute()
        }
    }

    override fun enqueue(responseCallback: Callback) {
        val reqWithUa = ensureUserAgent(originalRequest)
        val first = if (reqWithUa === originalRequest) active.get() else primary.newCall(reqWithUa).also { active.set(it) }
        first.enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                if (!response.isSuccessful && shouldFallbackOnStatus(response.code) && !cancelled.get()) {
                    response.close()
                    val fallback = direct.newCall(reqWithUa)
                    active.set(fallback)
                    fallback.enqueue(object : Callback {
                        override fun onResponse(c2: Call, r2: Response) {
                            responseCallback.onResponse(this@ProxyFallbackCall, r2)
                        }

                        override fun onFailure(c2: Call, e2: IOException) {
                            responseCallback.onFailure(this@ProxyFallbackCall, e2)
                        }
                    })
                    return
                }
                responseCallback.onResponse(this@ProxyFallbackCall, response)
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cancelled.get()) {
                    responseCallback.onFailure(this@ProxyFallbackCall, e)
                    return
                }
                val fallback = direct.newCall(reqWithUa)
                active.set(fallback)
                fallback.enqueue(object : Callback {
                    override fun onResponse(c2: Call, r2: Response) {
                        responseCallback.onResponse(this@ProxyFallbackCall, r2)
                    }

                    override fun onFailure(c2: Call, e2: IOException) {
                        responseCallback.onFailure(this@ProxyFallbackCall, e2)
                    }
                })
            }
        })
    }

    private fun shouldFallbackOnStatus(code: Int): Boolean =
        code == 403 || code == 407 || code == 502 || code == 503 || code == 504

    private fun ensureUserAgent(req: Request): Request {
        if (!req.header("User-Agent").isNullOrBlank()) return req
        return req.newBuilder()
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36")
            .build()
    }
}

private val sharedImageCallFactory: Call.Factory by lazy {
    val primary = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    val direct = primary.newBuilder()
        .proxy(Proxy.NO_PROXY)
        .build()
    Call.Factory { req -> ProxyFallbackCall(primary, direct, req) }
}

/**
 * Installs a shared Coil3 ImageLoader whose OkHttp fetcher retries directly
 * (`Proxy.NO_PROXY`) when the system HTTP proxy drops TLS handshakes (e.g.
 * `is1-ssl.mzstatic.com` via local Clash/Mihomo proxies).
 */
fun initYoiyaImageLoader() {
    SingletonImageLoader.setSafe { ctx ->
        ImageLoader.Builder(ctx)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { sharedImageCallFactory }))
            }
            .build()
    }
}

internal fun fetchUrlBytesWithProxyFallback(url: String): ByteArray? {
    return try {
        val req = Request.Builder().url(url).get().build()
        sharedImageCallFactory.newCall(req).execute().use { res ->
            if (!res.isSuccessful) null else res.body?.bytes()
        }
    } catch (_: Throwable) {
        null
    }
}

/**
 * Resolves a cover URL stored in SQLite into a Coil3-compatible model.
 */
fun resolveCoverModel(coverUrl: String, coversDir: File): Any? {
    val trimmed = coverUrl.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("/covers/")) {
        val rel = trimmed.removePrefix("/covers/")
        if (rel.contains("..")) return null
        val f = File(coversDir, rel)
        return if (f.exists() && f.isFile && f.length() >= 200L) f else null
    }
    if (trimmed.startsWith("data:image/")) {
        val comma = trimmed.indexOf(',')
        if (comma > 0) {
            return try {
                Base64.getDecoder().decode(trimmed.substring(comma + 1))
            } catch (_: Throwable) {
                null
            }
        }
        return null
    }
    return trimmed
}

private const val COVER_COLOR_SENTINEL = 0x00000001
private const val COVER_COLOR_CACHE_LIMIT = 64

private val coverColorCacheLock = Any()
private val coverColorLruCache = object : LinkedHashMap<String, CoverColorExtraction>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CoverColorExtraction>?): Boolean {
        return size > COVER_COLOR_CACHE_LIMIT
    }
}

internal fun buildCoverColorCacheKey(coverUrl: String, coversDir: File, coverRevision: Int): String? {
    val trimmed = coverUrl.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed.startsWith("/covers/")) {
        val rel = trimmed.removePrefix("/covers/")
        if (rel.contains("..")) return null
        val f = File(coversDir, rel)
        return if (f.exists() && f.isFile) {
            "file:$rel|${f.length()}|${f.lastModified()}|$coverRevision"
        } else null
    }
    return "url:${trimmed.hashCode()}|${trimmed.length}|$coverRevision"
}

internal fun getCachedCoverColor(cacheKey: String): CoverColorExtraction? =
    synchronized(coverColorCacheLock) { coverColorLruCache[cacheKey] }

internal fun putCachedCoverColor(cacheKey: String, result: CoverColorExtraction) {
    synchronized(coverColorCacheLock) { coverColorLruCache[cacheKey] = result }
}

private fun formatRgbHex(argb: Int): String {
    val r = (argb ushr 16) and 0xFF
    val g = (argb ushr 8) and 0xFF
    val b = argb and 0xFF
    return String.format("#%02X%02X%02X", r, g, b)
}

/**
 * Extracts a representative seed color using Google Material standard
 * QuantizerCelebi (128 clusters) + HCT Score ranking.
 * Detects near-monochrome / black-and-white artwork so the theme switches to
 * a clean neutral Monochrome palette instead of amplifying JPEG compression noise
 * or falling back to Google Blue.
 */
internal fun extractCoverColorFromArgbPixels(pixels: IntArray): CoverColorExtraction? {
    if (pixels.isEmpty()) return null
    val opaque = IntArray(pixels.size)
    var n = 0
    for (argb in pixels) {
        val a = (argb ushr 24) and 0xFF
        if (a < 128) continue
        opaque[n++] = (0xFF shl 24) or (argb and 0x00FFFFFF)
    }
    if (n == 0) return null
    val input = if (n == opaque.size) opaque else opaque.copyOf(n)

    val quantized: Map<Int, Int> = try {
        QuantizerCelebi.quantize(input, 128)
    } catch (_: Throwable) {
        return null
    }
    if (quantized.isEmpty()) return null

    var totalCount = 0L
    var chromaticCount = 0L
    var weightedToneSum = 0.0
    for ((color, count) in quantized) {
        if (count <= 0) continue
        val hct = Hct.fromInt(color)
        totalCount += count.toLong()
        weightedToneSum += hct.tone * count.toDouble()
        if (hct.chroma >= 14.0 && hct.tone in 5.0..96.0) {
            chromaticCount += count.toLong()
        }
    }
    if (totalCount <= 0L) return null

    val scored = try {
        Score.score(
            colorsToPopulation = quantized,
            desired = 4,
            fallbackColorArgb = COVER_COLOR_SENTINEL,
            filter = true
        )
    } catch (_: Throwable) {
        emptyList()
    }

    val chromaticRatio = chromaticCount.toDouble() / totalCount.toDouble()
    val isAchromatic = scored.isEmpty() ||
        scored.first() == COVER_COLOR_SENTINEL ||
        chromaticRatio < 0.03

    return if (isAchromatic) {
        val avgTone = (weightedToneSum / totalCount.toDouble()).coerceIn(38.0, 62.0)
        val neutralArgb = Hct.from(0.0, 0.0, avgTone).toInt()
        CoverColorExtraction(hex = formatRgbHex(neutralArgb), isAchromatic = true)
    } else {
        CoverColorExtraction(hex = formatRgbHex(scored.first()), isAchromatic = false)
    }
}

internal fun loadCoverBytes(coverUrl: String, coversDir: File): ByteArray? {
    val trimmed = coverUrl.trim()
    if (trimmed.isEmpty()) return null
    return try {
        when {
            trimmed.startsWith("/covers/") -> {
                val rel = trimmed.removePrefix("/covers/")
                if (rel.contains("..")) return null
                val f = File(coversDir, rel)
                if (f.exists() && f.isFile) f.readBytes() else null
            }
            trimmed.startsWith("data:image/") -> {
                val comma = trimmed.indexOf(',')
                if (comma > 0) Base64.getDecoder().decode(trimmed.substring(comma + 1)) else null
            }
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> {
                fetchUrlBytesWithProxyFallback(trimmed)
            }
            else -> null
        }
    } catch (_: Throwable) {
        null
    }
}
