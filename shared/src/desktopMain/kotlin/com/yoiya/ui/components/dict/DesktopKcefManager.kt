package com.yoiya.ui.components.dict

import dev.datlag.kcef.KCEF
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

sealed interface KcefState {
    data object Idle : KcefState
    data object Initializing : KcefState
    data class Downloading(val progress: Float) : KcefState
    data object Extracting : KcefState
    data object Ready : KcefState
    data object RestartRequired : KcefState
    data class Error(val message: String) : KcefState
}

/**
 * Singleton lifecycle manager for Desktop KCEF (Chromium Embedded Framework).
 * Supports pre-packaged/offline `kcef-bundle` discovery, Windows system proxy,
 * optional mirror URL via `YOIYA_KCEF_MIRROR_URL` (falls back to `TRANSEASY_KCEF_MIRROR_URL`), clean distinction between
 * local startup vs first-time download, and a 25s startup watchdog.
 */
object DesktopKcefManager {
    private const val INIT_TIMEOUT_MS = 25_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<KcefState>(KcefState.Idle)
    val state: StateFlow<KcefState> = _state.asStateFlow()

    private val attemptGen = AtomicInteger(0)

    @Volatile
    private var initStarted = false

    @Volatile
    private var lastDataDir: File? = null

    @Volatile
    private var watchdogJob: Job? = null

    private fun isBundleInstalled(dir: File): Boolean {
        if (!dir.isDirectory) return false
        return try {
            dir.walkTopDown()
                .maxDepth(4)
                .any { f ->
                    f.isFile && (
                        f.name.equals("libcef.dll", ignoreCase = true) ||
                            f.name.equals("jcef_helper.exe", ignoreCase = true) ||
                            f.name.equals("libcef.so", ignoreCase = true) ||
                            f.name.equals("Chromium Embedded Framework", ignoreCase = true)
                        )
                }
        } catch (_: Throwable) {
            false
        }
    }

    private fun resolveBundleDir(dataDir: File): File {
        val envOverride = (System.getenv("YOIYA_KCEF_BUNDLE_DIR") ?: System.getenv("TRANSEASY_KCEF_BUNDLE_DIR"))
            ?.trim().orEmpty()
        if (envOverride.isNotEmpty()) {
            return File(envOverride)
        }
        val appResourcesDir = System.getProperty("compose.application.resources.dir")?.trim().orEmpty()
        if (appResourcesDir.isNotEmpty()) {
            val bundled = File(appResourcesDir, "kcef-bundle")
            if (isBundleInstalled(bundled)) return bundled
        }
        val cwdBundle = File("kcef-bundle")
        if (isBundleInstalled(cwdBundle)) return cwdBundle.canonicalFile
        return File(dataDir, "kcef-bundle")
    }

    private fun cancelWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun startInitWatchdog(gen: Int) {
        cancelWatchdog()
        watchdogJob = scope.launch {
            delay(INIT_TIMEOUT_MS)
            if (attemptGen.get() == gen && _state.value is KcefState.Initializing) {
                System.err.println("[Yoiya-KCEF] Startup watchdog timed out after ${INIT_TIMEOUT_MS}ms")
                _state.value = KcefState.Error("Chromium 词典内核启动超时，请点击重试或重启应用")
                synchronized(this@DesktopKcefManager) {
                    if (attemptGen.get() == gen) {
                        initStarted = false
                    }
                }
            }
        }
    }

    fun ensureInitialized(dataDir: File, forceRetry: Boolean = false) {
        lastDataDir = dataDir
        val bundleDir = resolveBundleDir(dataDir).apply { mkdirs() }
        val preinstalled = isBundleInstalled(bundleDir)
        val gen: Int
        synchronized(this) {
            if (!forceRetry && (initStarted || _state.value is KcefState.Ready)) return
            if (forceRetry) {
                initStarted = false
            }
            initStarted = true
            gen = attemptGen.incrementAndGet()
            _state.value = if (preinstalled) KcefState.Initializing else KcefState.Downloading(0f)
        }
        if (preinstalled) {
            startInitWatchdog(gen)
        } else {
            cancelWatchdog()
        }

        scope.launch {
            try {
                if (System.getProperty("java.net.useSystemProxies").isNullOrBlank()) {
                    System.setProperty("java.net.useSystemProxies", "true")
                }
                // Protect an already-installed local libcef.dll from KCEF wiping the directory
                // if install.lock happens to be missing.
                if (preinstalled) {
                    val lockMarker = File(bundleDir, "install.lock")
                    if (!lockMarker.exists()) {
                        runCatching { lockMarker.createNewFile() }
                    }
                }
                val cacheDir = File(dataDir, "kcef-cache").apply { mkdirs() }
                val mirrorUrl = (System.getenv("YOIYA_KCEF_MIRROR_URL") ?: System.getenv("TRANSEASY_KCEF_MIRROR_URL"))
                    ?.trim().orEmpty()
                val gpuMode = (System.getenv("YOIYA_KCEF_GPU_MODE") ?: System.getProperty("yoiya.kcef.gpuMode") ?: "sw")
                    .trim().lowercase()
                println("[Yoiya-KCEF] installDir=${bundleDir.absolutePath} preinstalled=$preinstalled gpuMode=$gpuMode mirror=${mirrorUrl.ifEmpty { "default(github)" }}")

                var lastLoggedBucket = -1
                KCEF.init(
                    builder = {
                        installDir(bundleDir)
                        when (gpuMode) {
                            "gpu" -> {}
                            "sw-compositing" -> addArgs("--disable-gpu-compositing")
                            else -> addArgs("--disable-gpu", "--disable-gpu-compositing")
                        }
                        addArgs("--disable-background-timer-throttling", "--disable-smooth-scrolling")
                        if (mirrorUrl.isNotEmpty()) {
                            download {
                                custom(mirrorUrl)
                            }
                        }
                        progress {
                            onLocating {
                                if (attemptGen.get() == gen && preinstalled) {
                                    _state.value = KcefState.Initializing
                                }
                            }
                            onDownloading { pct ->
                                if (attemptGen.get() != gen) return@onDownloading
                                cancelWatchdog()
                                val clamped = pct.coerceIn(0f, 100f)
                                val norm = (clamped / 100f).coerceIn(0f, 1f)
                                _state.value = KcefState.Downloading(norm)
                                val bucket = (clamped / 20f).toInt()
                                if (bucket > lastLoggedBucket) {
                                    lastLoggedBucket = bucket
                                    println("[Yoiya-KCEF] Downloading: ${clamped.toInt()}%")
                                }
                            }
                            onExtracting {
                                if (attemptGen.get() != gen) return@onExtracting
                                cancelWatchdog()
                                _state.value = KcefState.Extracting
                            }
                            onInstall {
                                if (attemptGen.get() != gen) return@onInstall
                                _state.value = KcefState.Initializing
                                startInitWatchdog(gen)
                            }
                            onInitializing {
                                if (attemptGen.get() != gen) return@onInitializing
                                _state.value = KcefState.Initializing
                                startInitWatchdog(gen)
                            }
                            onInitialized {
                                if (attemptGen.get() != gen) return@onInitialized
                                cancelWatchdog()
                                println("[Yoiya-KCEF] Ready")
                                _state.value = KcefState.Ready
                                scope.launch {
                                    DesktopOsrDictPool.prewarm("main")
                                    DesktopOsrDictPool.prewarm("popup")
                                }
                            }
                        }
                        settings {
                            cachePath = cacheDir.absolutePath
                        }
                    },
                    onError = { err ->
                        if (attemptGen.get() != gen) return@init
                        cancelWatchdog()
                        val msg = err?.message ?: err?.toString() ?: "未知错误"
                        System.err.println("[Yoiya-KCEF] Error: $msg")
                        err?.printStackTrace()
                        _state.value = KcefState.Error(msg)
                        synchronized(this@DesktopKcefManager) {
                            initStarted = false
                        }
                    },
                    onRestartRequired = {
                        if (attemptGen.get() != gen) return@init
                        cancelWatchdog()
                        println("[Yoiya-KCEF] RestartRequired")
                        _state.value = KcefState.RestartRequired
                    }
                )
            } catch (err: Throwable) {
                if (attemptGen.get() != gen) return@launch
                cancelWatchdog()
                val msg = err.message ?: err.toString()
                System.err.println("[Yoiya-KCEF] Exception: $msg")
                err.printStackTrace()
                _state.value = KcefState.Error(msg)
                synchronized(this@DesktopKcefManager) {
                    initStarted = false
                }
            }
        }
    }

    fun retry() {
        val dir = lastDataDir ?: return
        ensureInitialized(dir, forceRetry = true)
    }

    fun dispose() {
        cancelWatchdog()
        attemptGen.incrementAndGet()
        try {
            DesktopOsrDictPool.disposeAll()
        } catch (_: Throwable) {
        }
        try {
            KCEF.disposeBlocking()
        } catch (_: Throwable) {
        }
    }
}
