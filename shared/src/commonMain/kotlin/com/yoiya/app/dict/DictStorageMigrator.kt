package com.yoiya.app.dict

import com.yoiya.app.data.LocalDb
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

data class MigrationProgress(
    val running: Boolean,
    val totalDicts: Int,
    val doneDicts: Int,
    val currentTitle: String,
    val phase: String,
    val error: String? = null
)

object DictStorageMigrator {
    private const val PAGE_SIZE = 5000
    private val SIDECAR_FILES = listOf("blobs.bin", "blobs3.bin", "dict.zstd", "styles.css", "index.json")
    private val running = AtomicBoolean(false)

    private data class LegacyDictMeta(
        val id: String,
        val title: String,
        val revision: String,
        val format: String,
        val sourceId: String?
    )

    fun needsMigration(localDb: LocalDb): Boolean = localDb.withDb { d ->
        val hasUnmigratedDict = try {
            d.query("SELECT 1 FROM dictionaries WHERE storage_version = 0 LIMIT 1") { 1 }.isNotEmpty()
        } catch (_: Throwable) {
            false
        }
        if (hasUnmigratedDict) return@withDb true
        val hasLegacyRows = try {
            d.query("SELECT 1 FROM dict_terms LIMIT 1") { 1 }.isNotEmpty() ||
                d.query("SELECT 1 FROM dict_meta LIMIT 1") { 1 }.isNotEmpty() ||
                d.query("SELECT 1 FROM dict_kanji LIMIT 1") { 1 }.isNotEmpty()
        } catch (_: Throwable) {
            false
        }
        hasLegacyRows
    }

    fun migrateIfNeeded(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        onProgress: (MigrationProgress) -> Unit = {}
    ): Boolean {
        if (!needsMigration(localDb)) return false
        if (!running.compareAndSet(false, true)) return false

        try {
            val dbLen = localDb.dbFile.length()
            val usable = localDb.dataDir.usableSpace
            if (dbLen > 50L * 1024 * 1024 && usable in 1L until (64L * 1024 * 1024)) {
                val msg = "可用磁盘空间不足（至少需要 64 MB），已跳过词典分库迁移"
                onProgress(MigrationProgress(false, 0, 0, "", "error", error = msg))
                throw IllegalStateException(msg)
            }

            val pending = localDb.withDb { d ->
                d.query(
                    "SELECT id, title, revision, format, source_id FROM dictionaries WHERE storage_version = 0 ORDER BY priority ASC, installed_at ASC"
                ) { c ->
                    LegacyDictMeta(
                        id = c.getString(0) ?: "",
                        title = c.getString(1) ?: "",
                        revision = c.getString(2) ?: "",
                        format = c.getString(3) ?: "yomitan",
                        sourceId = c.getString(4)?.takeIf { it.isNotBlank() }
                    )
                }.filter { it.id.isNotBlank() }
            }

            val total = pending.size
            onProgress(MigrationProgress(true, total, 0, "", "preparing"))

            for ((idx, meta) in pending.withIndex()) {
                val dictId = meta.id
                require(dictPool.isValidDictId(dictId)) { "无效的词典 ID，无法迁移：$dictId" }

                onProgress(MigrationProgress(true, total, idx, meta.title, "migrating"))

                val expectedCounts = localDb.withDb { d ->
                    val tc = d.query("SELECT COUNT(*) FROM dict_terms WHERE dict_id = ?", listOf(dictId)) { it.getInt(0) }.firstOrNull() ?: 0
                    val mc = d.query("SELECT COUNT(*) FROM dict_meta WHERE dict_id = ?", listOf(dictId)) { it.getInt(0) }.firstOrNull() ?: 0
                    val kc = d.query("SELECT COUNT(*) FROM dict_kanji WHERE dict_id = ?", listOf(dictId)) { it.getInt(0) }.firstOrNull() ?: 0
                    Triple(tc, mc, kc)
                }

                val tmpDbFile = File(localDb.tmpDir, "migrate_${dictId}.db")
                var actualTerms = 0
                var actualMeta = 0
                var actualKanji = 0

                try {
                    dictPool.createAndPopulateDictDb(tmpDbFile) { targetDb ->
                        // 1. Stream dict_terms
                        targetDb.prepare(
                            "INSERT INTO terms (expression, reading, definition_tags, rules, score, glossary_json, sequence, term_tags) VALUES (?,?,?,?,?,?,?,?)"
                        ).use { ins ->
                            var lastId = -1L
                            while (true) {
                                val batch = localDb.withDb { srcDb ->
                                    srcDb.query(
                                        """SELECT id, expression, reading, definition_tags, rules, score, glossary_json, sequence, term_tags
                                           FROM dict_terms WHERE dict_id = ? AND id > ? ORDER BY id ASC LIMIT $PAGE_SIZE""",
                                        listOf(dictId, lastId)
                                    ) { c ->
                                        arrayOf<Any>(
                                            c.getLong(0),
                                            c.getString(1) ?: "",
                                            c.getString(2) ?: "",
                                            c.getString(3) ?: "",
                                            c.getString(4) ?: "",
                                            c.getLong(5),
                                            c.getString(6) ?: "[]",
                                            c.getLong(7),
                                            c.getString(8) ?: ""
                                        )
                                    }
                                }
                                if (batch.isEmpty()) break
                                targetDb.inTransaction {
                                    for (r in batch) {
                                        lastId = r[0] as Long
                                        ins.clearBindings()
                                        ins.bindString(1, r[1] as String)
                                        ins.bindString(2, r[2] as String)
                                        ins.bindString(3, r[3] as String)
                                        ins.bindString(4, r[4] as String)
                                        ins.bindLong(5, r[5] as Long)
                                        ins.bindString(6, r[6] as String)
                                        ins.bindLong(7, r[7] as Long)
                                        ins.bindString(8, r[8] as String)
                                        ins.executeInsert()
                                        actualTerms++
                                    }
                                }
                            }
                        }

                        // 2. Stream dict_meta
                        targetDb.prepare(
                            "INSERT INTO meta (expression, mode, data_json) VALUES (?,?,?)"
                        ).use { ins ->
                            var lastId = -1L
                            while (true) {
                                val batch = localDb.withDb { srcDb ->
                                    srcDb.query(
                                        """SELECT id, expression, mode, data_json
                                           FROM dict_meta WHERE dict_id = ? AND id > ? ORDER BY id ASC LIMIT $PAGE_SIZE""",
                                        listOf(dictId, lastId)
                                    ) { c ->
                                        arrayOf<Any>(
                                            c.getLong(0),
                                            c.getString(1) ?: "",
                                            c.getString(2) ?: "",
                                            c.getString(3) ?: "{}"
                                        )
                                    }
                                }
                                if (batch.isEmpty()) break
                                targetDb.inTransaction {
                                    for (r in batch) {
                                        lastId = r[0] as Long
                                        ins.clearBindings()
                                        ins.bindString(1, r[1] as String)
                                        ins.bindString(2, r[2] as String)
                                        ins.bindString(3, r[3] as String)
                                        ins.executeInsert()
                                        actualMeta++
                                    }
                                }
                            }
                        }

                        // 3. Stream dict_kanji
                        targetDb.prepare(
                            "INSERT INTO kanji (character, onyomi, kunyomi, tags, meanings_json, stats_json) VALUES (?,?,?,?,?,?)"
                        ).use { ins ->
                            var lastId = -1L
                            while (true) {
                                val batch = localDb.withDb { srcDb ->
                                    srcDb.query(
                                        """SELECT id, character, onyomi, kunyomi, tags, meanings_json, stats_json
                                           FROM dict_kanji WHERE dict_id = ? AND id > ? ORDER BY id ASC LIMIT $PAGE_SIZE""",
                                        listOf(dictId, lastId)
                                    ) { c ->
                                        arrayOf<Any>(
                                            c.getLong(0),
                                            c.getString(1) ?: "",
                                            c.getString(2) ?: "",
                                            c.getString(3) ?: "",
                                            c.getString(4) ?: "",
                                            c.getString(5) ?: "[]",
                                            c.getString(6) ?: "{}"
                                        )
                                    }
                                }
                                if (batch.isEmpty()) break
                                targetDb.inTransaction {
                                    for (r in batch) {
                                        lastId = r[0] as Long
                                        ins.clearBindings()
                                        ins.bindString(1, r[1] as String)
                                        ins.bindString(2, r[2] as String)
                                        ins.bindString(3, r[3] as String)
                                        ins.bindString(4, r[4] as String)
                                        ins.bindString(5, r[5] as String)
                                        ins.bindString(6, r[6] as String)
                                        ins.executeInsert()
                                        actualKanji++
                                    }
                                }
                            }
                        }
                    }

                    if (actualTerms != expectedCounts.first ||
                        actualMeta != expectedCounts.second ||
                        actualKanji != expectedCounts.third
                    ) {
                        throw IllegalStateException(
                            "词典「${meta.title}」迁移行数不一致：期望 $expectedCounts，实际 ($actualTerms, $actualMeta, $actualKanji)"
                        )
                    }

                    // Move/copy sidecar assets from legacy fushi_dicts/<dictId>/
                    val targetDir = dictPool.dictDir(dictId).apply { mkdirs() }
                    dictPool.closeDict(dictId)
                    blobReader.closeDict(dictId)

                    val legacyDir = File(localDb.fushiDictsDir, dictId)
                    if (legacyDir.isDirectory) {
                        for ((relPath, src) in DictMediaStore.collectPackableDictSidecars(legacyDir)) {
                            val dst = File(targetDir, relPath)
                            if (!dst.exists() || dst.length() != src.length()) {
                                dst.parentFile?.mkdirs()
                                FileInputStream(src).use { inp ->
                                    FileOutputStream(dst).use { out ->
                                        inp.copyTo(out)
                                    }
                                }
                                if (dst.length() != src.length()) {
                                    throw IllegalStateException("词典资源文件复制校验失败：$relPath")
                                }
                            }
                        }
                    }

                    // Place dict.db & dict_meta.json
                    val finalDbFile = dictPool.dictDbFile(dictId)
                    DictPackageCodec.replaceFileAtomically(tmpDbFile, finalDbFile)
                    DictPackageCodec.writeDictMetaJson(
                        targetFile = dictPool.dictMetaFile(dictId),
                        id = dictId,
                        title = meta.title,
                        revision = meta.revision,
                        format = meta.format,
                        sourceId = meta.sourceId,
                        termCount = actualTerms,
                        metaCount = actualMeta,
                        kanjiCount = actualKanji
                    )

                    val md5 = DictPackageCodec.computeFileMd5(finalDbFile)
                    val totalSize = DictPackageCodec.computeDirSizeBytes(targetDir)
                    localDb.updateDictionaryStorageMeta(
                        id = dictId,
                        storageVersion = 1,
                        contentMd5 = md5,
                        sizeBytes = totalSize,
                        termCount = actualTerms,
                        metaCount = actualMeta,
                        kanjiCount = actualKanji
                    )

                    // Only clean up legacy fushi_dicts/<dictId>/ AFTER storage_version = 1 is committed
                    if (legacyDir.exists()) {
                        try {
                            legacyDir.deleteRecursively()
                        } catch (_: Throwable) {
                        }
                    }
                } catch (err: Throwable) {
                    tmpDbFile.delete()
                    File("${tmpDbFile.absolutePath}-wal").takeIf { it.exists() }?.delete()
                    File("${tmpDbFile.absolutePath}-shm").takeIf { it.exists() }?.delete()
                    onProgress(MigrationProgress(false, total, idx, meta.title, "error", error = err.message ?: err.toString()))
                    throw err
                }
            }

            // All dictionaries migrated -> verify zero remain at v0, clear legacy tables, and VACUUM
            val remainingV0 = localDb.withDb { d ->
                d.query("SELECT COUNT(*) FROM dictionaries WHERE storage_version = 0") { it.getInt(0) }.firstOrNull() ?: 0
            }
            if (remainingV0 == 0) {
                onProgress(MigrationProgress(true, total, total, "", "compacting"))
                localDb.withDb { d ->
                    d.inTransaction {
                        d.exec("DELETE FROM dict_terms")
                        d.exec("DELETE FROM dict_meta")
                        d.exec("DELETE FROM dict_kanji")
                    }
                    try {
                        d.exec("VACUUM")
                    } catch (_: Throwable) {
                    }
                }
            }

            onProgress(MigrationProgress(false, total, total, "", "done"))
            return true
        } finally {
            running.set(false)
        }
    }
}
