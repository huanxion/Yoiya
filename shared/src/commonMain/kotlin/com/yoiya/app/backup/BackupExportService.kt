package com.yoiya.app.backup

import com.yoiya.app.data.LocalDb
import com.yoiya.app.data.openSqlEngine
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictMediaStore
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.FushiBlobReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object BackupExportService {
    private val STORED_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bin", "zstd")
    private val DICT_SIDECARS = listOf("blobs.bin", "blobs3.bin", "dict.zstd", "styles.css", "index.json")
    private val DICT_STORED_NAMES = setOf("blobs.bin", "blobs3.bin", "dict.zstd")

    fun exportBackup(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        outputZip: File,
        options: BackupExportOptions = BackupExportOptions(),
        onProgress: (BackupProgress) -> Unit = {}
    ): BackupExportResult {
        val cats = options.categories
        val isPack = options.packDescriptor != null
        val keepSecrets = options.includeSecrets && !isPack

        val stagingDir = File(
            localDb.tmpDir,
            "backup_export_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        ).apply { mkdirs() }
        val stagedDb = File(stagingDir, BACKUP_DB_FILENAME)
        val metaFile = File(stagingDir, BACKUP_META_FILENAME)

        try {
            onProgress(BackupProgress("snapshotting", 10, "正在生成数据库一致性快照…"))
            localDb.exportCleanSnapshot(stagedDb)

            onProgress(BackupProgress("filtering", 25, "正在按类别裁剪与脱敏…"))
            val coverFiles = linkedMapOf<String, File>()
            val dictsToPack = mutableListOf<String>()
            var projectCount = 0
            var referenceCount = 0
            var vocabCount = 0
            var schemaVersion = CURRENT_BACKUP_SCHEMA_VERSION

            openSqlEngine(stagedDb).use { d ->
                schemaVersion = try {
                    d.query("PRAGMA user_version") { it.getInt(0) }.firstOrNull() ?: CURRENT_BACKUP_SCHEMA_VERSION
                } catch (_: Throwable) {
                    CURRENT_BACKUP_SCHEMA_VERSION
                }

                d.inTransaction {
                    // 1. Always clear ALWAYS_STRIPPED and DEVICE_LOCAL tables
                    for ((table, rule) in BackupTableRules.TABLE_RULES) {
                        when (rule.fate) {
                            BackupTableFate.ALWAYS_STRIPPED,
                            BackupTableFate.DEVICE_LOCAL -> {
                                try {
                                    d.exec("DELETE FROM $table")
                                } catch (_: Throwable) {
                                }
                            }
                            BackupTableFate.FOLLOWS_CATEGORIES -> {
                                if (rule.categories.none { it in cats }) {
                                    try {
                                        d.exec("DELETE FROM $table")
                                    } catch (_: Throwable) {
                                    }
                                }
                            }
                            BackupTableFate.ROW_LEVEL -> Unit
                        }
                    }

                    // 2. Filter projects / references
                    if (BackupCategory.PROJECTS !in cats) {
                        d.exec("DELETE FROM projects WHERE kind = 'project'")
                    }
                    if (BackupCategory.REFERENCES !in cats) {
                        d.exec("DELETE FROM projects WHERE kind = 'reference'")
                    }
                    val selProjs = options.selectedProjectIds
                    if (selProjs != null) {
                        if (selProjs.isEmpty()) {
                            d.exec("DELETE FROM projects")
                        } else {
                            val existingIds = d.query("SELECT id FROM projects") { it.getString(0) ?: "" }
                            for (pid in existingIds) {
                                if (pid !in selProjs) {
                                    d.exec("DELETE FROM projects WHERE id = ?", listOf(pid))
                                }
                            }
                        }
                    }

                    // 3. Filter editor_positions & ai_chat_*
                    if (BackupCategory.VOCAB_PROGRESS !in cats) {
                        d.exec("DELETE FROM editor_positions")
                    } else {
                        d.exec("DELETE FROM editor_positions WHERE project_id NOT IN (SELECT id FROM projects)")
                        runCatching {
                            d.exec("DELETE FROM ai_chat_sessions WHERE project_id != '' AND project_id NOT IN (SELECT id FROM projects)")
                        }
                        runCatching {
                            d.exec("DELETE FROM ai_chat_messages WHERE session_id NOT IN (SELECT id FROM ai_chat_sessions)")
                        }
                    }

                    // 4. Filter & redact settings
                    if (BackupCategory.SETTINGS !in cats) {
                        d.exec("DELETE FROM settings")
                    } else {
                        for (k in BackupTableRules.DEVICE_LOCAL_SETTINGS_KEYS) {
                            d.exec("DELETE FROM settings WHERE key = ?", listOf(k))
                        }
                        if (!keepSecrets) {
                            for (k in BackupTableRules.SENSITIVE_SETTINGS_KEYS) {
                                d.exec("DELETE FROM settings WHERE key = ?", listOf(k))
                            }
                            val aiProvidersRaw = d.query(
                                "SELECT value_json FROM settings WHERE key = 'aiProviders' LIMIT 1"
                            ) { it.getString(0) }.firstOrNull()
                            if (!aiProvidersRaw.isNullOrBlank()) {
                                val redacted = BackupTableRules.redactAiProvidersJson(aiProvidersRaw)
                                d.exec(
                                    "UPDATE settings SET value_json = ? WHERE key = 'aiProviders'",
                                    listOf(redacted)
                                )
                            }
                        }
                    }

                    // 5. Filter dictionaries (avoid ghost rows!)
                    if (BackupCategory.DICTIONARIES !in cats) {
                        d.exec("DELETE FROM dictionaries")
                    } else {
                        val allDicts = d.query("SELECT id, storage_version FROM dictionaries") { c ->
                            (c.getString(0) ?: "") to c.getInt(1)
                        }
                        val selDicts = options.selectedDictIds
                        for ((did, sVer) in allDicts) {
                            val selected = selDicts == null || did in selDicts
                            val available = sVer >= 1 && dictPool.hasStandaloneDb(did)
                            if (selected && available) {
                                dictsToPack.add(did)
                            } else {
                                d.exec("DELETE FROM dictionaries WHERE id = ?", listOf(did))
                            }
                        }
                    }
                }

                // Collect referenced local covers and materialize inline data:image/ covers
                val coverRows = d.query("SELECT id, cover_url FROM projects WHERE cover_url != ''") {
                    (it.getString(0) ?: "") to (it.getString(1) ?: "")
                }
                val inlineCoversDir = File(stagingDir, "inline_covers")
                for ((pid, url) in coverRows) {
                    if (url.startsWith("/covers/")) {
                        val rel = url.removePrefix("/covers/").trimStart('/')
                        if (rel.isBlank() || rel.contains("..") || rel.contains('\\')) continue
                        val file = File(localDb.coversDir, rel)
                        if (file.exists() && file.isFile) {
                            coverFiles[rel] = file
                        }
                    } else if (url.startsWith("data:image/", ignoreCase = true)) {
                        val comma = url.indexOf(',')
                        if (comma <= 0) continue
                        try {
                            val header = url.substring(0, comma).lowercase()
                            val ext = when {
                                header.contains("png") -> ".png"
                                header.contains("webp") -> ".webp"
                                header.contains("gif") -> ".gif"
                                else -> ".jpg"
                            }
                            val payload = url.substring(comma + 1).replace(Regex("\\s+"), "")
                            val bytes = Base64.getDecoder().decode(payload)
                            if (bytes.size > 64) {
                                val hash = MessageDigest.getInstance("SHA-1")
                                    .digest(bytes)
                                    .joinToString("") { "%02x".format(it) }.take(14)
                                val rel = "$hash$ext"
                                inlineCoversDir.mkdirs()
                                val outFile = File(inlineCoversDir, rel)
                                if (!outFile.exists()) outFile.writeBytes(bytes)
                                coverFiles[rel] = outFile
                                d.exec("UPDATE projects SET cover_url = ? WHERE id = ?", listOf("/covers/$rel", pid))
                            }
                        } catch (_: Throwable) {
                        }
                    } else if (url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)) {
                        val localized = runCatching {
                            com.yoiya.app.scrape.LyricsScraperService(localDb).localizeCoverUrl(url)
                        }.getOrDefault("")
                        if (localized.startsWith("/covers/")) {
                            val rel = localized.removePrefix("/covers/").trimStart('/')
                            if (rel.isNotBlank() && !rel.contains("..") && !rel.contains('\\')) {
                                val file = File(localDb.coversDir, rel)
                                if (file.exists() && file.isFile && file.length() >= 200L) {
                                    coverFiles[rel] = file
                                    d.exec("UPDATE projects SET cover_url = ? WHERE id = ?", listOf("/covers/$rel", pid))
                                }
                            }
                        }
                    }
                }

                projectCount = d.query("SELECT COUNT(*) FROM projects WHERE kind = 'project'") { it.getInt(0) }.firstOrNull() ?: 0
                referenceCount = d.query("SELECT COUNT(*) FROM projects WHERE kind = 'reference'") { it.getInt(0) }.firstOrNull() ?: 0
                vocabCount = d.query("SELECT COUNT(*) FROM saved_vocab") { it.getInt(0) }.firstOrNull() ?: 0

                try {
                    d.exec("VACUUM")
                } catch (_: Throwable) {
                }
                try {
                    d.exec("PRAGMA wal_checkpoint(TRUNCATE)")
                } catch (_: Throwable) {
                }
            }
            File("${stagedDb.absolutePath}-wal").takeIf { it.exists() }?.delete()
            File("${stagedDb.absolutePath}-shm").takeIf { it.exists() }?.delete()

            val meta = BackupMeta(
                formatVersion = CURRENT_BACKUP_FORMAT_VERSION,
                schemaVersion = schemaVersion,
                kind = if (isPack) "pack" else "backup",
                appVersion = "1.0",
                createdAt = Instant.now().toString(),
                categories = cats.map { it.key }.toSet(),
                includesSecrets = keepSecrets,
                projectCount = projectCount,
                referenceCount = referenceCount,
                coverCount = coverFiles.size,
                vocabCount = vocabCount,
                dictCount = dictsToPack.size,
                dictIds = dictsToPack.toList(),
                packMeta = options.packDescriptor
            )
            metaFile.writeText(meta.toJson().toString(), Charsets.UTF_8)

            onProgress(BackupProgress("packing", 45, "正在打包备份归档…"))
            outputZip.parentFile?.mkdirs()
            val tmpZip = File(outputZip.parentFile, "${outputZip.name}.${UUID.randomUUID().toString().take(8)}.tmp")
            try {
                ZipOutputStream(FileOutputStream(tmpZip)).use { zos ->
                    writeZipEntry(zos, BACKUP_META_FILENAME, metaFile, stored = false)
                    writeZipEntry(zos, BACKUP_DB_FILENAME, stagedDb, stored = false)

                    for ((rel, file) in coverFiles) {
                        val ext = file.extension.lowercase()
                        writeZipEntry(zos, "covers/$rel", file, stored = ext in STORED_EXTS)
                    }

                    val totalDicts = dictsToPack.size.coerceAtLeast(1)
                    dictsToPack.forEachIndexed { idx, dictId ->
                        onProgress(
                            BackupProgress(
                                phase = "packing_dicts",
                                progress = 55 + ((idx * 40) / totalDicts),
                                message = "正在打包词典 (${idx + 1}/${dictsToPack.size})…"
                            )
                        )
                        val dictSrcDir = dictPool.dictDir(dictId)
                        val snapDictDb = File(stagingDir, "snap_$dictId.db")
                        try {
                            dictPool.exportCleanSnapshot(dictId, snapDictDb)
                            writeZipEntry(zos, "dicts/$dictId/${DictDatabasePool.DICT_DB_FILENAME}", snapDictDb, stored = false)
                            val dMeta = dictPool.dictMetaFile(dictId)
                            if (dMeta.exists() && dMeta.isFile) {
                                writeZipEntry(zos, "dicts/$dictId/${DictDatabasePool.DICT_META_FILENAME}", dMeta, stored = false)
                            }
                            for ((relPath, sf) in DictMediaStore.collectPackableDictSidecars(dictSrcDir)) {
                                writeZipEntry(
                                    zos,
                                    "dicts/$dictId/$relPath",
                                    sf,
                                    stored = DictMediaStore.isAlreadyCompressedAsset(relPath)
                                )
                            }
                            // Reference unused parameter cleanly (blobReader doesn't hold write locks)
                            blobReader.closeDict(dictId)
                        } finally {
                            snapDictDb.delete()
                        }
                    }
                }
                DictPackageCodec.replaceFileAtomically(tmpZip, outputZip)
            } catch (err: Throwable) {
                tmpZip.delete()
                throw err
            }

            onProgress(BackupProgress("verifying", 96, "正在计算校验摘要…"))
            val md5 = DictPackageCodec.computeFileMd5(outputZip)
            val sizeBytes = outputZip.length()
            onProgress(BackupProgress("done", 100, "导出完成"))
            return BackupExportResult(
                file = outputZip,
                meta = meta,
                sizeBytes = sizeBytes,
                md5 = md5
            )
        } finally {
            try {
                stagingDir.deleteRecursively()
            } catch (_: Throwable) {
            }
        }
    }

    private fun writeZipEntry(zos: ZipOutputStream, entryName: String, file: File, stored: Boolean) {
        val entry = ZipEntry(entryName)
        if (stored) {
            val crc = CRC32()
            val buf = ByteArray(64 * 1024)
            var size = 0L
            FileInputStream(file).use { inp ->
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    crc.update(buf, 0, n)
                    size += n
                }
            }
            entry.method = ZipEntry.STORED
            entry.size = size
            entry.compressedSize = size
            entry.crc = crc.value
        } else {
            entry.method = ZipEntry.DEFLATED
        }
        zos.putNextEntry(entry)
        FileInputStream(file).use { inp ->
            inp.copyTo(zos)
        }
        zos.closeEntry()
    }
}
