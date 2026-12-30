package com.yoiya.app.packs

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.yoiya.app.backup.BackupCategory
import com.yoiya.app.backup.BackupRestoreService
import com.yoiya.app.backup.MergeConflictPolicy
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.DictionaryService
import com.yoiya.app.dict.FushiBlobReader
import com.yoiya.app.sync.AssetEntry
import com.yoiya.app.sync.SyncAssetStore
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class PackInstallResult(
    val itemId: String,
    val title: String,
    val kind: PackItemKind,
    val message: String,
    val dictId: String? = null,
    val referencesImported: Int = 0
)

object PackInstallerService {
    private val defaultHttp = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun installCatalogItem(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        dictService: DictionaryService,
        item: PackCatalogItem,
        activeStore: SyncAssetStore? = null,
        githubMirror: String = "",
        http: OkHttpClient = defaultHttp,
        isCancelled: () -> Boolean = { false },
        onProgress: (PackInstallProgress) -> Unit = {}
    ): PackInstallResult {
        val safeId = sanitizeFilename(item.id)
        val dlDir = File(localDb.tmpDir, "pack_dl").apply { mkdirs() }
        val partFile = File(dlDir, "$safeId.part")
        val readyFile = File(dlDir, "$safeId.ready.zip")
        var downloadedComplete = false

        try {
            if (isCancelled()) throw CancellationException("已取消下载")
            onProgress(PackInstallProgress(item.id, item.title, "downloading", 5, "准备下载 ${item.title}…"))

            if (item.assetPath.isNotBlank() && activeStore != null) {
                val entry = resolveRemoteAsset(activeStore, item.assetPath)
                    ?: throw IllegalStateException("同步源中未找到资源文件：${item.assetPath}")
                val totalHint = entry.sizeBytes ?: item.sizeBytes
                activeStore.getAsset(entry.id, partFile) { read, total ->
                    if (isCancelled()) throw CancellationException("已取消下载")
                    val effTotal = if (total > 0L) total else totalHint
                    val pct = if (effTotal > 0L) ((read * 60L) / effTotal).toInt().coerceIn(5, 65) else 25
                    onProgress(PackInstallProgress(item.id, item.title, "downloading", pct, "正在从同步源下载 ${item.title}…"))
                }
            } else {
                val dlUrl = resolveHttpDownloadUrl(item, githubMirror, http)
                downloadWithResume(dlUrl, partFile, item.sizeBytes, http, isCancelled) { pct, read, total ->
                    val label = if (total > 0L) {
                        "正在下载 ${item.title}（${formatMb(read)} / ${formatMb(total)}）"
                    } else {
                        "正在下载 ${item.title}（${formatMb(read)}）"
                    }
                    onProgress(PackInstallProgress(item.id, item.title, "downloading", pct, label))
                }
            }

            if (isCancelled()) throw CancellationException("已取消安装")
            onProgress(PackInstallProgress(item.id, item.title, "verifying", 68, "正在校验文件完整性…"))

            if (item.md5.isNotBlank()) {
                if (item.sizeBytes > 0L && partFile.length() != item.sizeBytes) {
                    runCatching { partFile.delete() }
                    throw IllegalStateException("文件大小校验失败：${item.title}（期望 ${item.sizeBytes}，实际 ${partFile.length()}）")
                }
                val actualMd5 = DictPackageCodec.computeFileMd5(partFile)
                if (!actualMd5.equals(item.md5, ignoreCase = true)) {
                    runCatching { partFile.delete() }
                    throw IllegalStateException("MD5 校验失败：${item.title}（文件可能已损坏或被篡改）")
                }
            }

            DictPackageCodec.replaceFileAtomically(partFile, readyFile)
            downloadedComplete = true

            onProgress(PackInstallProgress(item.id, item.title, "installing", 78, "正在安装 ${item.title}…"))
            val result = when (item.kind) {
                PackItemKind.REFERENCE_PACK -> {
                    val res = BackupRestoreService.restoreMerge(
                        localDb = localDb,
                        dictPool = dictPool,
                        blobReader = blobReader,
                        zipFile = readyFile,
                        categories = setOf(BackupCategory.REFERENCES),
                        conflictPolicy = MergeConflictPolicy.KEEP_NEWER
                    ) { bp ->
                        val pct = 78 + (bp.progress * 20) / 100
                        onProgress(PackInstallProgress(item.id, item.title, "installing", pct.coerceIn(78, 98), bp.message))
                    }
                    PackInstallResult(
                        itemId = item.id,
                        title = item.title,
                        kind = item.kind,
                        message = "已导入参考库「${item.title}」（${res.referencesImported} 篇，封面 ${res.coversCopied} 张）",
                        referencesImported = res.referencesImported
                    )
                }
                PackItemKind.DICTIONARY_PACK -> {
                    val sourceId = item.sourceId.ifBlank { item.id }
                    if (item.format.equals("yydict", ignoreCase = true) ||
                        item.format.equals("tedict", ignoreCase = true) ||
                        DictPackageCodec.isDictPackage(readyFile)
                    ) {
                        val imported = DictPackageCodec.importDictPackage(
                            localDb = localDb,
                            dictPool = dictPool,
                            blobReader = blobReader,
                            zipFile = readyFile,
                            expectedMd5 = item.md5.takeIf { it.isNotBlank() },
                            replaceDictId = item.installedDictId.takeIf { it.isNotBlank() },
                            sourceIdOverride = sourceId
                        )
                        dictService.invalidateDictCaches()
                        PackInstallResult(
                            itemId = item.id,
                            title = imported.title,
                            kind = item.kind,
                            message = "已快速安装词典「${imported.title}」（${imported.termCount} 词条）",
                            dictId = imported.dictId
                        )
                    } else {
                        val jobObj = dictService.importLocalZipBlocking(readyFile, "$safeId.zip", sourceId)
                        val dictId = jobObj.get("dictId")?.takeIf { !it.isJsonNull }?.asString
                        val msg = jobObj.get("message")?.takeIf { !it.isJsonNull }?.asString ?: "已安装词典「${item.title}」"
                        PackInstallResult(
                            itemId = item.id,
                            title = item.title,
                            kind = item.kind,
                            message = msg,
                            dictId = dictId
                        )
                    }
                }
            }

            PackSourceStore.markPackInstalled(localDb, item)
            onProgress(PackInstallProgress(item.id, item.title, "done", 100, result.message))
            return result
        } finally {
            if (downloadedComplete && readyFile.exists()) {
                runCatching { readyFile.delete() }
            }
        }
    }

    fun installOfflineFile(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        dictService: DictionaryService,
        zipFile: File,
        displayName: String = zipFile.name
    ): PackInstallResult {
        if (!zipFile.exists() || !zipFile.isFile) {
            throw IllegalArgumentException("离线包文件不存在：${zipFile.absolutePath}")
        }
        // 1. Precompiled .yydict.zip / legacy .tedict.zip
        if (DictPackageCodec.isDictPackage(zipFile)) {
            val imported = DictPackageCodec.importDictPackage(
                localDb = localDb,
                dictPool = dictPool,
                blobReader = blobReader,
                zipFile = zipFile
            )
            dictService.invalidateDictCaches()
            return PackInstallResult(
                itemId = imported.dictId,
                title = imported.title,
                kind = PackItemKind.DICTIONARY_PACK,
                message = "已离线安装词典「${imported.title}」（${imported.termCount} 词条）",
                dictId = imported.dictId
            )
        }
        // 2. Yoiya .yypack.zip / .yybackup.zip (and legacy .tepack.zip / .tebackup.zip) containing backup_meta.json
        val inspected = runCatching { BackupRestoreService.inspectBackup(zipFile) }.getOrNull()
        if (inspected != null) {
            val meta = inspected.meta
            val cats = meta.categories.mapNotNull { BackupCategory.fromKey(it) }.toSet()
            val res = BackupRestoreService.restoreMerge(
                localDb = localDb,
                dictPool = dictPool,
                blobReader = blobReader,
                zipFile = zipFile,
                categories = cats,
                conflictPolicy = MergeConflictPolicy.KEEP_NEWER
            )
            dictService.invalidateDictCaches()
            val label = meta.packMeta?.title?.takeIf { it.isNotBlank() } ?: displayName
            val packId = meta.packMeta?.id?.takeIf { it.isNotBlank() }
            if (packId != null) {
                PackSourceStore.markPackInstalled(
                    localDb,
                    PackCatalogItem(
                        id = packId,
                        kind = PackItemKind.REFERENCE_PACK,
                        title = label,
                        version = meta.packMeta.version
                    )
                )
            }
            return PackInstallResult(
                itemId = packId ?: displayName,
                title = label,
                kind = PackItemKind.REFERENCE_PACK,
                message = "已合并导入「$label」（参考 ${res.referencesImported} 篇 / 项目 ${res.projectsImported} 篇 / 词典 ${res.dictsImported} 本）",
                referencesImported = res.referencesImported
            )
        }
        // 3. Fallback: Yomitan / Fushi .zip
        val jobObj = dictService.importLocalZipBlocking(zipFile, displayName, null)
        val dictId = jobObj.get("dictId")?.takeIf { !it.isJsonNull }?.asString
        val msg = jobObj.get("message")?.takeIf { !it.isJsonNull }?.asString ?: "已导入词典「$displayName」"
        return PackInstallResult(
            itemId = dictId ?: displayName,
            title = displayName,
            kind = PackItemKind.DICTIONARY_PACK,
            message = msg,
            dictId = dictId
        )
    }

    internal fun resolveRemoteAsset(store: SyncAssetStore, fullPath: String): AssetEntry? {
        val clean = fullPath.trim().trim('/')
        if (clean.isEmpty()) return null
        val nsPath = clean.substringBeforeLast('/', "")
        val name = clean.substringAfterLast('/')
        val nsId = if (nsPath.isBlank()) "" else store.ensureNamespace(nsPath)
        return store.findAsset(nsId, name)
    }

    private fun resolveHttpDownloadUrl(item: PackCatalogItem, githubMirror: String, http: OkHttpClient): String {
        val direct = item.resolvedDownloadUrl(githubMirror)
        if (direct.isNotBlank()) return direct
        if (item.repo.isNotBlank() && item.assetPattern.isNotBlank()) {
            val apiUrl = "https://api.github.com/repos/${item.repo}/releases/latest"
            val req = Request.Builder().url(apiUrl).header("Accept", "application/vnd.github+json").build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) error("GitHub API HTTP ${res.code}")
                val obj = JsonParser.parseString(res.body?.string() ?: "{}").asJsonObject
                val assets = obj.getAsJsonArray("assets") ?: JsonArray()
                val re = Regex(item.assetPattern)
                for (a in assets) {
                    val ao = a.asJsonObject
                    val name = ao.get("name")?.asString ?: ""
                    if (re.containsMatchIn(name)) {
                        val raw = ao.get("browser_download_url")?.asString ?: continue
                        return if (githubMirror.isNotBlank() && raw.contains("github.com", ignoreCase = true)) {
                            "${githubMirror.trimEnd('/')}/$raw"
                        } else raw
                    }
                }
            }
        }
        error("未找到可用的下载地址：${item.title}")
    }

    private fun downloadWithResume(
        url: String,
        partFile: File,
        expectedSizeHint: Long,
        http: OkHttpClient,
        isCancelled: () -> Boolean,
        onProgress: (pct: Int, read: Long, total: Long) -> Unit
    ) {
        partFile.parentFile?.mkdirs()
        val existingBytes = if (partFile.exists()) partFile.length() else 0L
        val reqBuilder = Request.Builder().url(url).header("User-Agent", "Yoiya/1.0")
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }
        http.newCall(reqBuilder.build()).execute().use { res ->
            if (res.code == 416 && existingBytes > 0L) {
                onProgress(65, existingBytes, existingBytes)
                return
            }
            if (!res.isSuccessful) {
                error("下载失败 HTTP ${res.code}")
            }
            val append = res.code == 206 && existingBytes > 0L
            val contentLen = res.body?.contentLength() ?: -1L
            val total = when {
                append && contentLen > 0L -> existingBytes + contentLen
                contentLen > 0L -> contentLen
                expectedSizeHint > 0L -> expectedSizeHint
                else -> -1L
            }
            var readTotal = if (append) existingBytes else 0L
            res.body?.byteStream()?.use { input ->
                FileOutputStream(partFile, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) throw CancellationException("已取消下载")
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        readTotal += n
                        val pct = if (total > 0L) ((readTotal * 60L) / total).toInt().coerceIn(5, 65) else 25
                        onProgress(pct, readTotal, total)
                    }
                }
            }
        }
    }

    private fun sanitizeFilename(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "pack" }.take(80)

    private fun formatMb(bytes: Long): String =
        if (bytes < 1024L * 1024L) String.format("%.0f KB", bytes / 1024.0)
        else String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
