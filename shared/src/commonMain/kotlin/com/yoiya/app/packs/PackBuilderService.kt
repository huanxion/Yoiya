package com.yoiya.app.packs

import com.yoiya.app.backup.BackupCategory
import com.yoiya.app.backup.BackupExportOptions
import com.yoiya.app.backup.BackupExportService
import com.yoiya.app.backup.PackDescriptor
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictMediaStore
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.FushiBlobReader
import com.yoiya.app.model.AppDisplayName
import com.yoiya.app.sync.ContentHashUtil
import com.yoiya.app.sync.SyncAssetStore
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

object PackBuilderService {
    private val DICT_SIDECARS = listOf("blobs.bin", "blobs3.bin", "dict.zstd", "styles.css", "index.json")

    /**
     * Exports a distributable pack directory (`refs/<id>-<ver>.yypack.zip`, `dicts/<dictId>.yydict.zip`, `catalog.json`).
     * Hard-enforces privacy: reference pack exports ONLY `BackupCategory.REFERENCES` with
     * `includeSecrets = false` and non-null `packDescriptor` — private projects, settings,
     * API keys, and `device_kv` can NEVER leak into a built pack.
     */
    fun buildLocalPackDirectory(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        outputDir: File,
        options: PackBuildOptions,
        onProgress: (PackInstallProgress) -> Unit = {}
    ): PackBuildResult {
        val refsDir = File(outputDir, "refs").apply { mkdirs() }
        val dictsDir = File(outputDir, "dicts").apply { mkdirs() }
        val items = mutableListOf<PackCatalogItem>()
        var filesWritten = 0
        var totalBytes = 0L

        val safeRefId = options.refPackId.trim().replace(Regex("[^a-zA-Z0-9._-]"), "-").ifBlank { "yy-reference-pack" }
        val safeVer = options.catalogVersion.trim().replace(Regex("[^a-zA-Z0-9._-]"), "-").ifBlank { "1.0.0" }

        val totalSteps = (if (options.includeReferences) 1 else 0) + options.selectedDictIds.size
        var doneSteps = 0

        if (options.includeReferences) {
            val fileName = "$safeRefId-$safeVer.yypack.zip"
            val outZip = File(refsDir, fileName)
            val contentHash = computeReferencesContentHash(localDb, safeRefId, safeVer)
            onProgress(PackInstallProgress(safeRefId, options.refPackTitle, "packing", 5, "正在导出脱敏参考歌词库…"))
            val res = BackupExportService.exportBackup(
                localDb = localDb,
                dictPool = dictPool,
                blobReader = blobReader,
                outputZip = outZip,
                options = BackupExportOptions(
                    categories = setOf(BackupCategory.REFERENCES),
                    includeSecrets = false,
                    packDescriptor = PackDescriptor(
                        id = safeRefId,
                        title = options.refPackTitle.ifBlank { "参考歌词库推荐包" },
                        version = safeVer,
                        description = options.catalogDescription,
                        author = options.author
                    )
                )
            )
            items.add(
                PackCatalogItem(
                    id = safeRefId,
                    kind = PackItemKind.REFERENCE_PACK,
                    title = options.refPackTitle.ifBlank { "参考歌词库推荐包" },
                    subtitle = "${res.meta.referenceCount} 篇参考歌词 · ${res.meta.coverCount} 张封面",
                    description = options.catalogDescription,
                    version = safeVer,
                    category = "reference",
                    sizeBytes = res.sizeBytes,
                    estimatedSize = formatSize(res.sizeBytes),
                    md5 = res.md5,
                    url = "refs/$fileName",
                    format = "yypack",
                    contentHash = contentHash,
                    recommended = true
                )
            )
            filesWritten++
            totalBytes += res.sizeBytes
            doneSteps++
        }

        for (dictId in options.selectedDictIds) {
            val row = localDb.getDictionaryRow(dictId) ?: continue
            val storageVer = row.get("storageVersion")?.takeIf { !it.isJsonNull }?.asInt ?: 0
            if (storageVer < 1 || !dictPool.hasStandaloneDb(dictId)) continue
            val title = row.get("title")?.takeIf { !it.isJsonNull }?.asString ?: dictId
            val rev = row.get("revision")?.takeIf { !it.isJsonNull }?.asString ?: safeVer
            val sourceId = row.get("sourceId")?.takeIf { !it.isJsonNull }?.asString ?: dictId
            val fileName = "$dictId.yydict.zip"
            val outZip = File(dictsDir, fileName)
            val contentHash = computeDictContentHash(localDb, dictPool, dictId)

            val pct = if (totalSteps > 0) 10 + (doneSteps * 80) / totalSteps else 50
            onProgress(PackInstallProgress(dictId, title, "packing", pct, "正在导出词典「$title」…"))
            val exported = DictPackageCodec.exportDictPackage(localDb, dictPool, blobReader, dictId, outZip)
            items.add(
                PackCatalogItem(
                    id = dictId,
                    kind = PackItemKind.DICTIONARY_PACK,
                    title = exported.title,
                    subtitle = "预编译高速词典 · .yydict.zip",
                    version = rev,
                    category = "dict",
                    sizeBytes = exported.sizeBytes,
                    estimatedSize = formatSize(exported.sizeBytes),
                    md5 = exported.md5,
                    url = "dicts/$fileName",
                    format = "yydict",
                    sourceId = sourceId,
                    contentHash = contentHash,
                    recommended = true
                )
            )
            filesWritten++
            totalBytes += exported.sizeBytes
            doneSteps++
        }

        val catalog = createCatalog(options, items)
        val catalogFile = File(outputDir, PACK_CATALOG_FILENAME)
        catalogFile.writeText(catalog.toJson().toString(), Charsets.UTF_8)
        onProgress(PackInstallProgress("catalog", catalog.title, "done", 100, "已生成推荐包（$filesWritten 个文件，共 ${formatSize(totalBytes)}）"))

        return PackBuildResult(
            outputDir = outputDir,
            catalogFile = catalogFile,
            catalog = catalog,
            filesWritten = filesWritten,
            totalBytes = totalBytes
        )
    }

    /**
     * Incrementally publishes a built pack to `packs/` on the active sync backend.
     * Compares deterministic content hashes against existing remote `catalog.json` BEFORE
     * exporting or uploading so unchanged dicts/references are skipped with zero wasted
     * I/O or bandwidth; `packs/catalog.json` is uploaded LAST as the atomic commit marker.
     */
    fun publishToSyncBackend(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        store: SyncAssetStore,
        options: PackBuildOptions,
        onProgress: (PackInstallProgress) -> Unit = {}
    ): PackBuildResult {
        val stagingDir = File(
            localDb.tmpDir,
            "pack_publish_${UUID.randomUUID().toString().replace("-", "").take(10)}"
        ).apply { mkdirs() }
        try {
            val refsDir = File(stagingDir, "refs").apply { mkdirs() }
            val dictsDir = File(stagingDir, "dicts").apply { mkdirs() }
            val packsNs = store.ensureNamespace("packs")

            // Read existing remote catalog.json to enable deterministic content-hash incremental skip
            val existingRemoteByUrl = mutableMapOf<String, PackCatalogItem>()
            val oldCatalogEntry = store.findAsset(packsNs, PACK_CATALOG_FILENAME)
            if (oldCatalogEntry != null) {
                runCatching {
                    store.getJson(oldCatalogEntry.id)?.let { obj ->
                        PackCatalog.fromJson(obj).items.forEach { it ->
                            if (it.url.isNotBlank() && it.md5.isNotBlank()) {
                                existingRemoteByUrl[it.url.trim().trimStart('/')] = it
                            }
                        }
                    }
                }
            }

            val safeRefId = options.refPackId.trim().replace(Regex("[^a-zA-Z0-9._-]"), "-").ifBlank { "yy-reference-pack" }
            val safeVer = options.catalogVersion.trim().replace(Regex("[^a-zA-Z0-9._-]"), "-").ifBlank { "1.0.0" }
            val totalSteps = ((if (options.includeReferences) 1 else 0) + options.selectedDictIds.size).coerceAtLeast(1)
            var doneSteps = 0

            val finalItems = mutableListOf<PackCatalogItem>()
            var uploadedCount = 0
            var skippedCount = 0
            var filesWritten = 0
            var totalBytes = 0L

            fun remoteAssetExists(relUrl: String): Boolean {
                val nsSub = relUrl.substringBeforeLast('/', "")
                val name = relUrl.substringAfterLast('/')
                val targetNs = if (nsSub.isBlank()) packsNs else store.ensureNamespace("packs/$nsSub")
                return store.findAsset(targetNs, name) != null
            }

            fun uploadItem(relUrl: String, file: File) {
                val nsSub = relUrl.substringBeforeLast('/', "")
                val name = relUrl.substringAfterLast('/')
                val targetNs = if (nsSub.isBlank()) packsNs else store.ensureNamespace("packs/$nsSub")
                ContentHashUtil.putAssetWithManifest(store, targetNs, name, file)
            }

            if (options.includeReferences) {
                val fileName = "$safeRefId-$safeVer.yypack.zip"
                val relUrl = "refs/$fileName"
                val localHash = computeReferencesContentHash(localDb, safeRefId, safeVer)
                val remoteItem = existingRemoteByUrl[relUrl]
                if (remoteItem != null && remoteItem.contentHash == localHash && remoteAssetExists(relUrl)) {
                    skippedCount++
                    finalItems.add(remoteItem.copy(contentHash = localHash))
                    totalBytes += remoteItem.sizeBytes
                    onProgress(
                        PackInstallProgress(
                            safeRefId,
                            remoteItem.title,
                            "skipped",
                            ((doneSteps + 1) * 90) / totalSteps,
                            "未变更，已跳过上传：${remoteItem.title}"
                        )
                    )
                } else {
                    val outZip = File(refsDir, fileName)
                    onProgress(
                        PackInstallProgress(
                            safeRefId,
                            options.refPackTitle,
                            "packing",
                            (doneSteps * 90) / totalSteps,
                            "正在导出脱敏参考歌词库…"
                        )
                    )
                    val res = BackupExportService.exportBackup(
                        localDb = localDb,
                        dictPool = dictPool,
                        blobReader = blobReader,
                        outputZip = outZip,
                        options = BackupExportOptions(
                            categories = setOf(BackupCategory.REFERENCES),
                            includeSecrets = false,
                            packDescriptor = PackDescriptor(
                                id = safeRefId,
                                title = options.refPackTitle.ifBlank { "参考歌词库推荐包" },
                                version = safeVer,
                                description = options.catalogDescription,
                                author = options.author
                            )
                        )
                    )
                    onProgress(
                        PackInstallProgress(
                            safeRefId,
                            options.refPackTitle,
                            "uploading",
                            (doneSteps * 90 + 45) / totalSteps,
                            "正在上传参考歌词库…"
                        )
                    )
                    uploadItem(relUrl, outZip)
                    finalItems.add(
                        PackCatalogItem(
                            id = safeRefId,
                            kind = PackItemKind.REFERENCE_PACK,
                            title = options.refPackTitle.ifBlank { "参考歌词库推荐包" },
                            subtitle = "${res.meta.referenceCount} 篇参考歌词 · ${res.meta.coverCount} 张封面",
                            description = options.catalogDescription,
                            version = safeVer,
                            category = "reference",
                            sizeBytes = res.sizeBytes,
                            estimatedSize = formatSize(res.sizeBytes),
                            md5 = res.md5,
                            url = relUrl,
                            format = "yypack",
                            contentHash = localHash,
                            recommended = true
                        )
                    )
                    uploadedCount++
                    filesWritten++
                    totalBytes += res.sizeBytes
                }
                doneSteps++
            }

            for (dictId in options.selectedDictIds) {
                val row = localDb.getDictionaryRow(dictId) ?: continue
                val storageVer = row.get("storageVersion")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                if (storageVer < 1 || !dictPool.hasStandaloneDb(dictId)) continue
                val title = row.get("title")?.takeIf { !it.isJsonNull }?.asString ?: dictId
                val rev = row.get("revision")?.takeIf { !it.isJsonNull }?.asString ?: safeVer
                val sourceId = row.get("sourceId")?.takeIf { !it.isJsonNull }?.asString ?: dictId
                val fileName = "$dictId.yydict.zip"
                val relUrl = "dicts/$fileName"
                val localHash = computeDictContentHash(localDb, dictPool, dictId)
                val remoteItem = existingRemoteByUrl[relUrl]

                if (remoteItem != null && remoteItem.contentHash == localHash && remoteAssetExists(relUrl)) {
                    skippedCount++
                    finalItems.add(remoteItem.copy(contentHash = localHash))
                    totalBytes += remoteItem.sizeBytes
                    onProgress(
                        PackInstallProgress(
                            dictId,
                            title,
                            "skipped",
                            ((doneSteps + 1) * 90) / totalSteps,
                            "未变更，已跳过上传：$title"
                        )
                    )
                } else {
                    val outZip = File(dictsDir, fileName)
                    onProgress(
                        PackInstallProgress(
                            dictId,
                            title,
                            "packing",
                            (doneSteps * 90) / totalSteps,
                            "正在导出词典「$title」…"
                        )
                    )
                    val exported = DictPackageCodec.exportDictPackage(localDb, dictPool, blobReader, dictId, outZip)
                    onProgress(
                        PackInstallProgress(
                            dictId,
                            title,
                            "uploading",
                            (doneSteps * 90 + 45) / totalSteps,
                            "正在上传词典「$title」…"
                        )
                    )
                    uploadItem(relUrl, outZip)
                    finalItems.add(
                        PackCatalogItem(
                            id = dictId,
                            kind = PackItemKind.DICTIONARY_PACK,
                            title = exported.title,
                            subtitle = "预编译高速词典 · .yydict.zip",
                            version = rev,
                            category = "dict",
                            sizeBytes = exported.sizeBytes,
                            estimatedSize = formatSize(exported.sizeBytes),
                            md5 = exported.md5,
                            url = relUrl,
                            format = "yydict",
                            sourceId = sourceId,
                            contentHash = localHash,
                            recommended = true
                        )
                    )
                    uploadedCount++
                    filesWritten++
                    totalBytes += exported.sizeBytes
                }
                doneSteps++
            }

            val catalog = createCatalog(options, finalItems)
            val catalogFile = File(stagingDir, PACK_CATALOG_FILENAME)
            catalogFile.writeText(catalog.toJson().toString(), Charsets.UTF_8)

            // Upload catalog.json LAST as atomic commit marker
            onProgress(PackInstallProgress("catalog", catalog.title, "uploading", 95, "正在提交目录清单 catalog.json…"))
            store.putJson(packsNs, PACK_CATALOG_FILENAME, catalog.toJson())
            onProgress(
                PackInstallProgress(
                    "catalog",
                    catalog.title,
                    "done",
                    100,
                    "发布完成：上传 $uploadedCount 个，跳过 $skippedCount 个未变更文件"
                )
            )

            return PackBuildResult(
                outputDir = stagingDir,
                catalogFile = catalogFile,
                catalog = catalog,
                filesWritten = filesWritten,
                totalBytes = totalBytes,
                uploadedCount = uploadedCount,
                skippedCount = skippedCount
            )
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    private fun createCatalog(options: PackBuildOptions, items: List<PackCatalogItem>): PackCatalog {
        val presets = if (items.isNotEmpty()) {
            listOf(
                PackPreset(
                    id = "author-recommended",
                    title = options.presetTitle.ifBlank { "一键推荐组合" },
                    description = options.catalogDescription,
                    itemIds = items.map { it.id }
                )
            )
        } else emptyList()
        return PackCatalog(
            formatVersion = PACK_CATALOG_FORMAT_VERSION,
            title = options.catalogTitle.ifBlank { "${AppDisplayName.current()} 推荐资源包" },
            description = options.catalogDescription,
            updatedAt = Instant.now().toString(),
            author = options.author,
            baseUrl = options.baseUrl.trim(),
            presets = presets,
            items = items
        )
    }

    private fun computeReferencesContentHash(localDb: LocalDb, refPackId: String, version: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update("refpack:$refPackId:$version\n".toByteArray(Charsets.UTF_8))
        val refs = localDb.withDb { d ->
            d.query(
                "SELECT id, updated_at, content_hash, cover_url FROM projects WHERE kind = 'reference' ORDER BY id ASC"
            ) { c ->
                listOf(
                    c.getString(0) ?: "",
                    c.getString(1) ?: "",
                    c.getString(2) ?: "",
                    c.getString(3) ?: ""
                )
            }
        }
        val coverRels = sortedSetOf<String>()
        for (row in refs) {
            md.update(row.joinToString("|").toByteArray(Charsets.UTF_8))
            md.update('\n'.code.toByte())
            val cov = row[3]
            if (cov.startsWith("/covers/")) {
                val rel = cov.removePrefix("/covers/").trimStart('/')
                if (rel.isNotBlank() && !rel.contains("..") && !rel.contains('\\')) {
                    coverRels.add(rel)
                }
            }
        }
        for (rel in coverRels) {
            val f = File(localDb.coversDir, rel)
            val hash = if (f.exists() && f.isFile) DictPackageCodec.computeFileMd5(f) else "missing"
            md.update("cover:$rel:$hash\n".toByteArray(Charsets.UTF_8))
        }
        return md.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun computeDictContentHash(localDb: LocalDb, dictPool: DictDatabasePool, dictId: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val row = localDb.getDictionaryRow(dictId)
        val dbFile = dictPool.dictDbFile(dictId)
        val dbMd5 = row?.get("contentMd5")?.takeIf { !it.isJsonNull && it.asString.isNotBlank() }?.asString
            ?: if (dbFile.exists()) DictPackageCodec.computeFileMd5(dbFile) else "missing"
        val rev = row?.get("revision")?.takeIf { !it.isJsonNull }?.asString ?: ""
        val title = row?.get("title")?.takeIf { !it.isJsonNull }?.asString ?: dictId
        val format = row?.get("format")?.takeIf { !it.isJsonNull }?.asString ?: ""
        val srcId = row?.get("sourceId")?.takeIf { !it.isJsonNull }?.asString ?: ""
        md.update("dict:$dictId|$title|$rev|$format|$srcId|$dbMd5\n".toByteArray(Charsets.UTF_8))
        val dDir = dictPool.dictDir(dictId)
        for ((relPath, sf) in DictMediaStore.collectPackableDictSidecars(dDir)) {
            md.update("sc:$relPath:${sf.length()}:${sf.lastModified()}\n".toByteArray(Charsets.UTF_8))
        }
        return md.digest().joinToString("") { "%02x".format(it) }.take(32)
    }

    private fun formatSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format("%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format("%.1f MB", mb)
        return String.format("%.2f GB", mb / 1024.0)
    }
}
