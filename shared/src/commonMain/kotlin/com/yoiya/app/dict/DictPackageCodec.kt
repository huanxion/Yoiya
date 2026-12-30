package com.yoiya.app.dict

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.data.openSqlEngine
import com.yoiya.app.model.AppDisplayName
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ExportedDictPackage(
    val file: File,
    val dictId: String,
    val title: String,
    val sizeBytes: Long,
    val md5: String
)

data class ImportedDictResult(
    val dictId: String,
    val title: String,
    val revision: String,
    val format: String,
    val termCount: Int,
    val metaCount: Int,
    val kanjiCount: Int,
    val sizeBytes: Long,
    val md5: String
)

object DictPackageCodec {
    const val DICT_META_FILENAME = DictDatabasePool.DICT_META_FILENAME
    const val DICT_DB_FILENAME = DictDatabasePool.DICT_DB_FILENAME
    const val DICT_PKG_EXT = ".yydict.zip"
    const val LEGACY_DICT_PKG_EXT = ".tedict.zip"
    const val DICT_PKG_FORMAT_VERSION = 1

    private val SIDECAR_FILENAMES = listOf("blobs.bin", "blobs3.bin", "dict.zstd", "styles.css", "index.json")
    private val STORED_FILENAMES = setOf("blobs.bin", "blobs3.bin", "dict.zstd")

    fun isDictPackageFilename(name: String): Boolean =
        name.endsWith(DICT_PKG_EXT, ignoreCase = true) || name.endsWith(LEGACY_DICT_PKG_EXT, ignoreCase = true)

    fun stripDictPackageExt(name: String): String = when {
        name.endsWith(DICT_PKG_EXT, ignoreCase = true) -> name.dropLast(DICT_PKG_EXT.length)
        name.endsWith(LEGACY_DICT_PKG_EXT, ignoreCase = true) -> name.dropLast(LEGACY_DICT_PKG_EXT.length)
        else -> name
    }

    fun computeFileMd5(file: File): String {
        val md = MessageDigest.getInstance("MD5")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { inp ->
            while (true) {
                val n = inp.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun computeDirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    fun writeDictMetaJson(
        targetFile: File,
        id: String,
        title: String,
        revision: String,
        format: String,
        sourceId: String?,
        termCount: Int,
        metaCount: Int,
        kanjiCount: Int,
        storageVersion: Int = 1
    ) {
        val obj = JsonObject().apply {
            addProperty("formatVersion", DICT_PKG_FORMAT_VERSION)
            addProperty("id", id)
            addProperty("title", title)
            addProperty("revision", revision)
            addProperty("format", format)
            if (!sourceId.isNullOrBlank()) addProperty("sourceId", sourceId)
            addProperty("termCount", termCount)
            addProperty("metaCount", metaCount)
            addProperty("kanjiCount", kanjiCount)
            addProperty("storageVersion", storageVersion)
            addProperty("updatedAt", Instant.now().toString())
        }
        targetFile.parentFile?.mkdirs()
        targetFile.writeText(obj.toString(), Charsets.UTF_8)
    }

    fun isDictPackage(zipFile: File): Boolean {
        if (!zipFile.exists() || !zipFile.isFile) return false
        return try {
            ZipFile(zipFile).use { zf ->
                var hasMeta = false
                var hasDb = false
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val name = entries.nextElement().name
                    if (name == DICT_META_FILENAME) hasMeta = true
                    if (name == DICT_DB_FILENAME) hasDb = true
                    if (hasMeta && hasDb) return@use true
                }
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun exportDictPackage(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        dictId: String,
        outputZip: File
    ): ExportedDictPackage {
        val row = localDb.getDictionaryRow(dictId)
            ?: throw IllegalArgumentException("未找到词典记录：$dictId")
        val storageVersion = row.get("storageVersion")?.asInt ?: 0
        if (storageVersion != 1 || !dictPool.hasStandaloneDb(dictId)) {
            throw IllegalStateException("词典「${row.get("title")?.asString ?: dictId}」尚未迁移为独立分库格式")
        }
        val title = row.get("title")?.asString ?: dictId
        val revision = row.get("revision")?.asString ?: ""
        val format = row.get("format")?.asString ?: "yomitan"
        val sourceId = row.get("sourceId")?.takeIf { !it.isJsonNull }?.asString
        val termCount = row.get("termCount")?.asInt ?: 0
        val metaCount = row.get("metaCount")?.asInt ?: 0
        val kanjiCount = row.get("kanjiCount")?.asInt ?: 0

        val srcDir = dictPool.dictDir(dictId)
        val tmpDir = File(localDb.tmpDir, "export_yydict_${UUID.randomUUID().toString().replace("-", "").take(10)}").apply { mkdirs() }
        val tmpDb = File(tmpDir, DICT_DB_FILENAME)
        val tmpMeta = File(tmpDir, DICT_META_FILENAME)

        try {
            dictPool.exportCleanSnapshot(dictId, tmpDb)
            writeDictMetaJson(
                targetFile = tmpMeta,
                id = dictId,
                title = title,
                revision = revision,
                format = format,
                sourceId = sourceId,
                termCount = termCount,
                metaCount = metaCount,
                kanjiCount = kanjiCount
            )
            // Keep unused param referenced in case future sidecars need flushing
            blobReader.closeDict(dictId)

            outputZip.parentFile?.mkdirs()
            val tmpZip = File(outputZip.parentFile, "${outputZip.name}.${UUID.randomUUID().toString().take(8)}.tmp")
            try {
                ZipOutputStream(FileOutputStream(tmpZip)).use { zos ->
                    writeZipFileEntry(zos, DICT_META_FILENAME, tmpMeta, stored = false)
                    writeZipFileEntry(zos, DICT_DB_FILENAME, tmpDb, stored = false)
                    for ((relPath, file) in DictMediaStore.collectPackableDictSidecars(srcDir)) {
                        writeZipFileEntry(zos, relPath, file, stored = DictMediaStore.isAlreadyCompressedAsset(relPath))
                    }
                }
                replaceFileAtomically(tmpZip, outputZip)
            } catch (err: Throwable) {
                tmpZip.delete()
                throw err
            }

            val sizeBytes = outputZip.length()
            val md5 = computeFileMd5(outputZip)
            return ExportedDictPackage(
                file = outputZip,
                dictId = dictId,
                title = title,
                sizeBytes = sizeBytes,
                md5 = md5
            )
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    fun importDictPackage(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        zipFile: File,
        expectedMd5: String? = null,
        replaceDictId: String? = null,
        sourceIdOverride: String? = null
    ): ImportedDictResult {
        if (!zipFile.exists() || !zipFile.isFile) {
            throw IllegalArgumentException("词典包文件不存在：${zipFile.absolutePath}")
        }
        val actualPkgMd5 = computeFileMd5(zipFile)
        if (!expectedMd5.isNullOrBlank() && !actualPkgMd5.equals(expectedMd5.trim(), ignoreCase = true)) {
            throw IllegalStateException("词典包校验失败：MD5 不匹配（期望 $expectedMd5，实际 $actualPkgMd5）")
        }

        val stagingDir = File(localDb.tmpDir, "yydict_${UUID.randomUUID().toString().replace("-", "").take(12)}").apply { mkdirs() }
        val stagingCanonical = stagingDir.canonicalPath + File.separator
        try {
            // Strict ZipSlip-safe extraction
            ZipFile(zipFile).use { zf ->
                val entries = zf.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    if (name.isBlank()) continue
                    if (name.contains('\u0000')) {
                        throw SecurityException("词典包内包含非法文件名")
                    }
                    val target = File(stagingDir, name)
                    val targetCanonical = target.canonicalPath
                    if (!targetCanonical.startsWith(stagingCanonical)) {
                        throw SecurityException("检测到路径穿越条目，已拒绝导入：$name")
                    }
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        zf.getInputStream(entry).use { inp ->
                            FileOutputStream(target).use { out ->
                                inp.copyTo(out)
                            }
                        }
                    }
                }
            }

            val metaFile = File(stagingDir, DICT_META_FILENAME)
            val dbFile = File(stagingDir, DICT_DB_FILENAME)
            if (!metaFile.exists() || !dbFile.exists()) {
                throw IllegalArgumentException("无效的 .yydict.zip：缺少 dict_meta.json 或 dict.db")
            }

            val metaObj = JsonParser.parseString(metaFile.readText(Charsets.UTF_8)).asJsonObject
            val formatVersion = metaObj.get("formatVersion")?.takeIf { !it.isJsonNull }?.asInt ?: 1
            if (formatVersion > DICT_PKG_FORMAT_VERSION) {
                throw IllegalStateException("词典包格式版本过高（v$formatVersion），请先升级 ${AppDisplayName.current()}")
            }

            // Validate standalone dict.db opens cleanly and count actual rows
            val (termCount, metaCount, kanjiCount) = openSqlEngine(dbFile).use { d ->
                val tables = d.query("SELECT name FROM sqlite_master WHERE type='table'") { it.getString(0) ?: "" }.toSet()
                if ("terms" !in tables || "meta" !in tables || "kanji" !in tables) {
                    throw IllegalStateException("无效的 dict.db：缺少 terms / meta / kanji 表")
                }
                val tc = d.query("SELECT COUNT(*) FROM terms") { it.getInt(0) }.firstOrNull() ?: 0
                val mc = d.query("SELECT COUNT(*) FROM meta") { it.getInt(0) }.firstOrNull() ?: 0
                val kc = d.query("SELECT COUNT(*) FROM kanji") { it.getInt(0) }.firstOrNull() ?: 0
                Triple(tc, mc, kc)
            }

            val title = metaObj.get("title")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() }
                ?: zipFile.nameWithoutExtension.removeSuffix(".yydict").removeSuffix(".tedict")
            val revision = metaObj.get("revision")?.takeIf { !it.isJsonNull }?.asString ?: ""
            val format = metaObj.get("format")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() } ?: "yomitan"
            val sourceId = sourceIdOverride ?: metaObj.get("sourceId")?.takeIf { !it.isJsonNull }?.asString
            val metaId = metaObj.get("id")?.takeIf { !it.isJsonNull }?.asString

            val targetDictId = when {
                !replaceDictId.isNullOrBlank() && dictPool.isValidDictId(replaceDictId) -> replaceDictId
                !metaId.isNullOrBlank() && dictPool.isValidDictId(metaId) -> {
                    val existing = localDb.getDictionaryRow(metaId)
                    if (existing == null || existing.get("title")?.asString == title) {
                        metaId
                    } else {
                        "yydict_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                    }
                }
                else -> "yydict_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            }

            val existingRow = localDb.getDictionaryRow(targetDictId)
            val keepEnabled = existingRow?.get("enabled")?.asBoolean ?: true
            val keepPriority = existingRow?.get("priority")?.asInt ?: 50
            val keepInstalledAt = existingRow?.get("installedAt")?.asString?.takeIf { it.isNotBlank() }
                ?: Instant.now().toString()
            val finalSourceId = sourceId ?: existingRow?.get("sourceId")?.takeIf { !it.isJsonNull }?.asString
            val dbMd5 = computeFileMd5(dbFile)
            val now = Instant.now().toString()

            // Rewrite meta file with resolved targetDictId and verified row counts
            writeDictMetaJson(
                targetFile = metaFile,
                id = targetDictId,
                title = title,
                revision = revision,
                format = format,
                sourceId = finalSourceId,
                termCount = termCount,
                metaCount = metaCount,
                kanjiCount = kanjiCount
            )
            // Remove any stray WAL/SHM created during validation open
            File("${dbFile.absolutePath}-wal").takeIf { it.exists() }?.delete()
            File("${dbFile.absolutePath}-shm").takeIf { it.exists() }?.delete()

            val targetDir = dictPool.dictDir(targetDictId)
            dictPool.closeDict(targetDictId)
            blobReader.closeDict(targetDictId)

            swapDirectoryAtomically(stagingDir, targetDir)

            val totalDirBytes = computeDirSizeBytes(targetDir)
            localDb.withDb { d ->
                d.exec(
                    """
                    INSERT INTO dictionaries (
                      id, title, revision, priority, enabled, format,
                      term_count, meta_count, kanji_count, source_id, installed_at,
                      storage_version, content_md5, size_bytes, updated_at
                    ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    ON CONFLICT(id) DO UPDATE SET
                      title = excluded.title,
                      revision = excluded.revision,
                      priority = excluded.priority,
                      enabled = excluded.enabled,
                      format = excluded.format,
                      term_count = excluded.term_count,
                      meta_count = excluded.meta_count,
                      kanji_count = excluded.kanji_count,
                      source_id = excluded.source_id,
                      storage_version = 1,
                      content_md5 = excluded.content_md5,
                      size_bytes = excluded.size_bytes,
                      updated_at = excluded.updated_at
                    """.trimIndent(),
                    listOf(
                        targetDictId, title, revision, keepPriority, if (keepEnabled) 1 else 0, format,
                        termCount, metaCount, kanjiCount, finalSourceId, keepInstalledAt,
                        1, dbMd5, totalDirBytes, now
                    )
                )
            }

            return ImportedDictResult(
                dictId = targetDictId,
                title = title,
                revision = revision,
                format = format,
                termCount = termCount,
                metaCount = metaCount,
                kanjiCount = kanjiCount,
                sizeBytes = totalDirBytes,
                md5 = actualPkgMd5
            )
        } finally {
            if (stagingDir.exists()) {
                try {
                    stagingDir.deleteRecursively()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun writeZipFileEntry(zos: ZipOutputStream, entryName: String, file: File, stored: Boolean) {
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

    internal fun replaceFileAtomically(src: File, dst: File) {
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return
        val backup = if (dst.exists()) File(dst.parentFile, "${dst.name}.bak_${UUID.randomUUID().toString().take(6)}") else null
        try {
            if (backup != null && !dst.renameTo(backup)) {
                dst.delete()
            }
            if (!src.renameTo(dst)) {
                FileInputStream(src).use { inp ->
                    FileOutputStream(dst).use { out ->
                        inp.copyTo(out)
                    }
                }
                src.delete()
            }
            backup?.delete()
        } catch (err: Throwable) {
            if (backup != null && backup.exists() && !dst.exists()) {
                backup.renameTo(dst)
            }
            throw err
        }
    }

    internal fun swapDirectoryAtomically(stagingDir: File, targetDir: File) {
        targetDir.parentFile?.mkdirs()
        val oldBackup = if (targetDir.exists()) {
            File(targetDir.parentFile, "${targetDir.name}.old_${UUID.randomUUID().toString().take(6)}")
        } else null
        try {
            if (oldBackup != null) {
                if (!targetDir.renameTo(oldBackup)) {
                    targetDir.deleteRecursively()
                }
            }
            if (!stagingDir.renameTo(targetDir)) {
                stagingDir.copyRecursively(targetDir, overwrite = true)
            }
            if (oldBackup != null && oldBackup.exists()) {
                try {
                    oldBackup.deleteRecursively()
                } catch (_: Throwable) {
                }
            }
        } catch (err: Throwable) {
            if (oldBackup != null && oldBackup.exists() && !targetDir.exists()) {
                oldBackup.renameTo(targetDir)
            }
            throw err
        }
    }
}
