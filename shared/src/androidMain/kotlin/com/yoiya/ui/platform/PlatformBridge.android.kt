package com.yoiya.ui.platform

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import com.yoiya.app.model.AppDisplayName
import com.yoiya.app.model.CoverColorExtraction
import com.yoiya.app.model.PickedFileData
import com.yoiya.app.model.SystemAccentInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.Locale

actual object PlatformInfo {
    actual val name: String = "Android (${Build.VERSION.RELEASE})"
    actual val isDesktop: Boolean = false
}

@Composable
actual fun rememberSystemAccent(): SystemAccentInfo {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return remember(config, resumeTick) {
        val isDark = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val hex = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val color = context.getColor(android.R.color.system_accent1_500)
                String.format("#%06X", 0xFFFFFF and color)
            } catch (_: Throwable) {
                "#6750A4"
            }
        } else {
            "#6750A4"
        }
        SystemAccentInfo(
            hex = hex,
            isDark = isDark,
            source = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "android-monet" else "default",
            revision = resumeTick
        )
    }
}

@Composable
actual fun rememberPlatformNativeDynamicColorScheme(
    isDark: Boolean,
    refreshKey: Int
): ColorScheme? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val context = LocalContext.current
    val config = LocalConfiguration.current
    return remember(context, config, isDark, refreshKey) {
        try {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } catch (_: Throwable) {
            null
        }
    }
}

actual suspend fun extractCoverColor(
    coverUrl: String,
    coversDir: File,
    coverRevision: Int
): CoverColorExtraction? = withContext(Dispatchers.IO) {
    val cacheKey = buildCoverColorCacheKey(coverUrl, coversDir, coverRevision)
    if (cacheKey != null) {
        getCachedCoverColor(cacheKey)?.let { return@withContext it }
    }
    val bytes = loadCoverBytes(coverUrl, coversDir) ?: return@withContext null
    try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        var sampleSize = 1
        val maxSrc = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxSrc / (sampleSize * 2) >= 128) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val orig = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return@withContext null
        val targetSize = 128
        val scaled = if (orig.width != targetSize || orig.height != targetSize) {
            Bitmap.createScaledBitmap(orig, targetSize, targetSize, true)
        } else orig
        val pixels = IntArray(targetSize * targetSize)
        scaled.getPixels(pixels, 0, targetSize, 0, 0, targetSize, targetSize)
        if (scaled != orig) scaled.recycle()
        orig.recycle()
        val extracted = extractCoverColorFromArgbPixels(pixels)
        if (extracted != null && cacheKey != null) {
            putCachedCoverColor(cacheKey, extracted)
        }
        extracted
    } catch (_: Throwable) {
        null
    }
}

actual suspend fun extractDominantColor(coverUrl: String, coversDir: File): String? =
    extractCoverColor(coverUrl, coversDir, 0)?.hex

actual fun getLanUrls(port: Int): List<String> = listOf("http://127.0.0.1:$port")

private fun queryDisplayName(context: Context, uri: Uri): String {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    } catch (_: Throwable) {
        uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }
}

@Composable
actual fun rememberMultiFilePicker(
    mimeTypes: List<String>,
    extensions: List<String>,
    onResult: (List<PickedFileData>) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val picked = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    try {
                        val name = queryDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: return@mapNotNull null
                        PickedFileData(name = name, bytes = bytes)
                    } catch (_: Throwable) {
                        null
                    }
                }
            }
            if (picked.isNotEmpty()) onResult(picked)
        }
    }
    return {
        val types = if (mimeTypes.isEmpty()) arrayOf("*/*") else mimeTypes.toTypedArray()
        launcher.launch(types)
    }
}

private fun collectFolderFiles(
    context: Context,
    treeUri: Uri,
    parentDocId: String,
    extSet: Set<String>,
    depth: Int,
    out: MutableList<PickedFileData>,
    maxDepth: Int = 4,
    maxFiles: Int = 300
) {
    if (depth > maxDepth || out.size >= maxFiles) return
    val childrenUri = try {
        DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    } catch (_: Throwable) {
        return
    }
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE
    )
    val subDirs = mutableListOf<String>()
    val filesToRead = mutableListOf<Pair<String, String>>()
    try {
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
            val idIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (c.moveToNext()) {
                val docId = if (idIdx >= 0) c.getString(idIdx) else null
                val name = if (nameIdx >= 0) c.getString(nameIdx) else null
                val mime = if (mimeIdx >= 0) c.getString(mimeIdx) else null
                if (docId.isNullOrBlank() || name.isNullOrBlank()) continue
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (depth < maxDepth) subDirs.add(docId)
                } else {
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (extSet.isEmpty() || ext in extSet) {
                        filesToRead.add(docId to name)
                    }
                }
            }
        }
    } catch (_: Throwable) {
        return
    }
    for ((docId, name) in filesToRead) {
        if (out.size >= maxFiles) return
        try {
            val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val bytes = context.contentResolver.openInputStream(fileUri)?.use { it.readBytes() }
            if (bytes != null) {
                out.add(PickedFileData(name = name, bytes = bytes))
            }
        } catch (_: Throwable) {
        }
    }
    for (subId in subDirs) {
        if (out.size >= maxFiles) return
        collectFolderFiles(context, treeUri, subId, extSet, depth + 1, out, maxDepth, maxFiles)
    }
}

@Composable
actual fun rememberFolderFilesPicker(
    extensions: List<String>,
    onResult: (List<PickedFileData>) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extSet = remember(extensions) { extensions.map { it.lowercase(Locale.ROOT).trimStart('.') }.toSet() }
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val picked = withContext(Dispatchers.IO) {
                val out = mutableListOf<PickedFileData>()
                try {
                    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    collectFolderFiles(context, treeUri, rootDocId, extSet, 0, out)
                } catch (_: Throwable) {
                }
                out
            }
            onResult(picked)
        }
    }
    return {
        launcher.launch(null)
    }
}

@Composable
actual fun rememberCompressedImagePicker(
    maxSizePx: Int,
    jpegQuality: Int,
    onResult: (dataUrl: String?) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val dataUrl = withContext(Dispatchers.IO) {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext null
                    val orig = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: return@withContext null
                    val maxDim = maxOf(orig.width, orig.height, 1)
                    val ratio = minOf(1f, maxSizePx.toFloat() / maxDim.toFloat())
                    val w = maxOf(1, (orig.width * ratio).toInt())
                    val h = maxOf(1, (orig.height * ratio).toInt())
                    val scaled = if (ratio < 1f) Bitmap.createScaledBitmap(orig, w, h, true) else orig
                    val bos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(50, 95), bos)
                    if (scaled != orig) scaled.recycle()
                    orig.recycle()
                    val b64 = Base64.getEncoder().encodeToString(bos.toByteArray())
                    "data:image/jpeg;base64,$b64"
                } catch (_: Throwable) {
                    null
                }
            }
            onResult(dataUrl)
        }
    }
    return {
        launcher.launch(arrayOf("image/*"))
    }
}

actual fun platformDefaultFontFamily(): FontFamily? = null

actual fun platformJapaneseFontFamily(): FontFamily? = null

actual fun platformNoFontPaddingStyle(): PlatformTextStyle? =
    PlatformTextStyle(includeFontPadding = false)

actual fun platformAnimatedDialogProperties(
    dismissOnBackPress: Boolean,
    dismissOnClickOutside: Boolean
): androidx.compose.ui.window.DialogProperties = androidx.compose.ui.window.DialogProperties(
    dismissOnBackPress = dismissOnBackPress,
    dismissOnClickOutside = dismissOnClickOutside,
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false
)

@Composable
actual fun DisablePlatformDialogDim() {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        window.setLayout(
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.MATCH_PARENT
        )
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        window.addFlags(
            android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS or
                android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        )
        @Suppress("DEPRECATION")
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        val lp = window.attributes
        var lpChanged = false
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            val targetCutoutMode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (lp.layoutInDisplayCutoutMode != targetCutoutMode) {
                lp.layoutInDisplayCutoutMode = targetCutoutMode
                lpChanged = true
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            if (lp.fitInsetsTypes != 0 || lp.fitInsetsSides != 0 || !lp.isFitInsetsIgnoringVisibility) {
                lp.fitInsetsTypes = 0
                lp.fitInsetsSides = 0
                lp.isFitInsetsIgnoringVisibility = true
                lpChanged = true
            }
        }
        if (lpChanged) {
            window.attributes = lp
        }
        @Suppress("DEPRECATION")
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
}

private val androidLxgwLock = Any()

@Volatile
private var cachedAndroidLxgwFont: FontFamily? = null

@Volatile
private var androidLxgwLoaded = false

fun preloadAndroidLxgwFont(context: Context): FontFamily? {
    cachedAndroidLxgwFont?.let { return it }
    if (androidLxgwLoaded) return null
    synchronized(androidLxgwLock) {
        cachedAndroidLxgwFont?.let { return it }
        if (androidLxgwLoaded) return null
        val loaded = try {
            val tf = android.graphics.Typeface.createFromAsset(
                context.applicationContext.assets,
                "fonts/LXGWWenKai-Regular.ttf"
            )
            // Pre-warm Skia/HarfBuzz cmap/GSUB tables on IO thread to avoid first-editor-open shaping stall
            android.graphics.Paint().apply {
                typeface = tf
                textSize = 48f
            }.measureText("あいうえおアイウエオ漢字日本語訳文点击输入译文段落")
            FontFamily(tf)
        } catch (_: Throwable) {
            null
        }
        cachedAndroidLxgwFont = loaded
        androidLxgwLoaded = true
        return loaded
    }
}

@Composable
actual fun rememberLxgwFontFamily(): FontFamily? {
    val context = LocalContext.current
    var font by remember { mutableStateOf(cachedAndroidLxgwFont) }
    LaunchedEffect(Unit) {
        if (font == null && !androidLxgwLoaded) {
            font = withContext(Dispatchers.IO) { preloadAndroidLxgwFont(context) }
        }
    }
    return font
}

private data class SaveDocRequest(
    val filename: String,
    val mimeType: String
)

private class CreateDocumentWithMimeContract : ActivityResultContract<SaveDocRequest, Uri?>() {
    override fun createIntent(context: Context, input: SaveDocRequest): Intent {
        return Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType
            putExtra(Intent.EXTRA_TITLE, input.filename)
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? {
        return if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
    }
}

@Composable
actual fun rememberBinaryFilePicker(
    mimeTypes: List<String>,
    extensions: List<String>,
    tmpDir: File,
    onResult: (PickedBinaryFile?, error: String?) -> Unit
): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    tmpDir.mkdirs()
                    val displayName = queryDisplayName(context, uri)
                    val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                        .ifBlank { extensions.firstOrNull()?.trimStart('.') ?: "bin" }
                    val tmpFile = File(tmpDir, "picked_${java.util.UUID.randomUUID().toString().replace("-", "").take(12)}.$ext")
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        tmpFile.outputStream().use { out ->
                            inp.copyTo(out, 64 * 1024)
                        }
                    } ?: error("无法读取所选文件")
                    PickedBinaryFile(file = tmpFile, displayName = displayName, isTempCopy = true) to null
                } catch (err: Throwable) {
                    null to (err.message ?: err.toString())
                }
            }
            onResult(res.first, res.second)
        }
    }
    return {
        val types = if (mimeTypes.isEmpty()) arrayOf("*/*") else mimeTypes.toTypedArray()
        launcher.launch(types)
    }
}

@Composable
actual fun rememberBinaryFileSaver(
    onResult: (savedName: String?, error: String?) -> Unit
): (suggestedFilename: String, mimeType: String, sourceFile: File, deleteSourceAfter: Boolean) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pendingSource = remember { arrayOf<File?>(null) }
    val pendingDelete = remember { booleanArrayOf(false) }
    val pendingName = remember { arrayOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(
        contract = CreateDocumentWithMimeContract()
    ) { uri ->
        val src = pendingSource[0]
        val shouldDelete = pendingDelete[0]
        val fallbackName = pendingName[0]
        pendingSource[0] = null
        pendingDelete[0] = false
        pendingName[0] = null
        if (uri == null || src == null) {
            if (shouldDelete && src != null) {
                try { src.delete() } catch (_: Throwable) {}
            }
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri, "w")?.use { out ->
                        src.inputStream().use { inp ->
                            inp.copyTo(out, 64 * 1024)
                        }
                        out.flush()
                    } ?: error("无法打开目标文件写入流")
                    queryDisplayName(context, uri).ifBlank { fallbackName ?: src.name } to null
                } catch (err: Throwable) {
                    null to (err.message ?: err.toString())
                } finally {
                    if (shouldDelete) {
                        try { src.delete() } catch (_: Throwable) {}
                    }
                }
            }
            onResult(res.first, res.second)
        }
    }
    return { suggestedFilename, mimeType, sourceFile, deleteSourceAfter ->
        pendingSource[0] = sourceFile
        pendingDelete[0] = deleteSourceAfter
        pendingName[0] = suggestedFilename
        try {
            launcher.launch(SaveDocRequest(suggestedFilename, mimeType))
        } catch (err: Throwable) {
            pendingSource[0] = null
            pendingDelete[0] = false
            pendingName[0] = null
            if (deleteSourceAfter) {
                try { sourceFile.delete() } catch (_: Throwable) {}
            }
            onResult(null, err.message ?: "无法打开文件选择器")
        }
    }
}

@Composable
actual fun rememberTextFileSaver(
    onResult: (savedName: String?, error: String?) -> Unit
): (suggestedFilename: String, mimeType: String, content: String) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pendingContent = remember { arrayOf<String?>(null) }
    val pendingName = remember { arrayOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(
        contract = CreateDocumentWithMimeContract()
    ) { uri ->
        val text = pendingContent[0]
        val fallbackName = pendingName[0]
        pendingContent[0] = null
        pendingName[0] = null
        if (uri == null || text == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                        out.flush()
                    } ?: error("无法打开目标文件写入流")
                    queryDisplayName(context, uri).ifBlank { fallbackName ?: "export.txt" } to null
                } catch (err: Throwable) {
                    null to (err.message ?: err.toString())
                }
            }
            onResult(result.first, result.second)
        }
    }
    return { suggestedFilename, mimeType, content ->
        pendingContent[0] = content
        pendingName[0] = suggestedFilename
        try {
            launcher.launch(SaveDocRequest(suggestedFilename, mimeType))
        } catch (err: Throwable) {
            pendingContent[0] = null
            pendingName[0] = null
            onResult(null, err.message ?: "无法打开文件选择器")
        }
    }
}

@Composable
actual fun rememberExternalUrlOpener(): (String) -> Unit {
    val context = LocalContext.current
    return { rawUrl ->
        val trimmed = rawUrl.trim()
        if (trimmed.isNotEmpty()) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmed)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Throwable) {
            }
        }
    }
}

@Composable
actual fun rememberJapaneseSpeaker(): (String) -> Unit {
    val context = LocalContext.current
    val ttsHolder = remember { arrayOfNulls<TextToSpeech>(1) }
    val readyRef = remember { booleanArrayOf(false) }
    val pendingTextRef = remember { arrayOfNulls<String>(1) }

    DisposableEffect(Unit) {
        onDispose {
            try {
                ttsHolder[0]?.stop()
                ttsHolder[0]?.shutdown()
            } catch (_: Throwable) {
            }
            ttsHolder[0] = null
            readyRef[0] = false
        }
    }

    return { rawText ->
        val clean = rawText.trim()
        if (clean.isNotEmpty()) {
            val existing = ttsHolder[0]
            if (existing == null) {
                pendingTextRef[0] = clean
                var instance: TextToSpeech? = null
                instance = TextToSpeech(context.applicationContext) { status ->
                    val ok = status == TextToSpeech.SUCCESS
                    if (ok) {
                        try {
                            instance?.language = Locale.JAPANESE
                            instance?.setSpeechRate(0.95f)
                        } catch (_: Throwable) {
                        }
                    }
                    readyRef[0] = ok
                    val pending = pendingTextRef[0]
                    pendingTextRef[0] = null
                    if (ok && !pending.isNullOrBlank()) {
                        try {
                            instance?.speak(pending, TextToSpeech.QUEUE_FLUSH, null, "dict_tts")
                        } catch (_: Throwable) {
                        }
                    }
                }
                ttsHolder[0] = instance
            } else if (readyRef[0]) {
                try {
                    existing.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "dict_tts")
                } catch (_: Throwable) {
                }
            } else {
                pendingTextRef[0] = clean
            }
        }
    }
}

@Composable
actual fun rememberLocalizedAppName(): String {
    val config = LocalConfiguration.current
    return remember(config) {
        val locale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !config.locales.isEmpty) {
            config.locales[0]
        } else {
            Locale.getDefault(Locale.Category.DISPLAY)
        }
        AppDisplayName.resolve(locale)
    }
}
