package com.yoiya.app.backup

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.data.openSqlEngine
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.FushiBlobReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipFile

object BackupRestoreService {
    const val SIDECAR_FILENAME = "restore_preserve.sidecar.json"

    fun inspectBackup(zipFile: File): BackupInspectResult {
        if (!zipFile.exists() || !zipFile.isFile) {
            throw IllegalArgumentException("备份文件不存在：${zipFile.absolutePath}")
        }
        ZipFile(zipFile).use { zf ->
            val metaEntry = zf.getEntry(BACKUP_META_FILENAME)
                ?: throw IllegalArgumentException("无效的备份包：缺少 $BACKUP_META_FILENAME")
            val metaText = zf.getInputStream(metaEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val meta = BackupMeta.fromJson(JsonParser.parseString(metaText).asJsonObject)

            val dictTitles = mutableListOf<String>()
            val entries = zf.entries()
            val metaRegex = Regex("^dicts/[^/]+/${Regex.escape(DictDatabasePool.DICT_META_FILENAME)}$")
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (metaRegex.matches(e.name)) {
                    try {
                        val txt = zf.getInputStream(e).bufferedReader(Charsets.UTF_8).use { it.readText() }
                        val obj = JsonParser.parseString(txt).asJsonObject
                        obj.get("title")?.takeIf { !it.isJsonNull && it.asString.isNotBlank() }?.let {
                            dictTitles.add(it.asString)
                        }
                    } catch (_: Throwable) {
                    }
                }
            }

            return BackupInspectResult(
                meta = meta,
                fileSizeBytes = zipFile.length(),
                isFromNewerApp = meta.isFromNewerApp(CURRENT_BACKUP_SCHEMA_VERSION),
                dictTitles = dictTitles
            )
        }
    }

    /**
     * Captures device-local state (always `device_kv`) plus any categories NOT included
     * in an incoming overwrite backup into a crash-safe sidecar JSON next to yoiya.db.
     */
    fun captureDeviceLocalSidecar(
        localDb: LocalDb,
        preserveSettings: Boolean = false,
        preserveVocab: Boolean = false,
        preserveDictRows: Boolean = false,
        preserveProjectKinds: Set<String> = emptySet()
    ) {
        val sidecar = JsonObject()
        localDb.withDb { d ->
            // 1. device_kv is ALWAYS preserved
            val kvArr = JsonArray()
            d.query("SELECT key, value_json FROM device_kv") { c ->
                kvArr.add(JsonObject().apply {
                    addProperty("key", c.getString(0) ?: "")
                    addProperty("value_json", c.getString(1) ?: "")
                })
                Unit
            }
            sidecar.add("device_kv", kvArr)

            if (preserveSettings) {
                val sArr = JsonArray()
                d.query("SELECT key, value_json FROM settings") { c ->
                    sArr.add(JsonObject().apply {
                        addProperty("key", c.getString(0) ?: "")
                        addProperty("value_json", c.getString(1) ?: "")
                    })
                    Unit
                }
                sidecar.add("settings", sArr)

                val stArr = JsonArray()
                d.query("SELECT key, updated_at FROM settings_timestamps") { c ->
                    stArr.add(JsonObject().apply {
                        addProperty("key", c.getString(0) ?: "")
                        addProperty("updated_at", c.getLong(1))
                    })
                    Unit
                }
                sidecar.add("settings_timestamps", stArr)
            }

            if (preserveVocab) {
                val vArr = JsonArray()
                d.query("SELECT expression, reading, summary, saved_at FROM saved_vocab") { c ->
                    vArr.add(JsonObject().apply {
                        addProperty("expression", c.getString(0) ?: "")
                        addProperty("reading", c.getString(1) ?: "")
                        addProperty("summary", c.getString(2) ?: "")
                        addProperty("saved_at", c.getString(3) ?: "")
                    })
                    Unit
                }
                sidecar.add("saved_vocab", vArr)

                val hArr = JsonArray()
                d.query("SELECT term, updated_at FROM dict_history") { c ->
                    hArr.add(JsonObject().apply {
                        addProperty("term", c.getString(0) ?: "")
                        addProperty("updated_at", c.getString(1) ?: "")
                    })
                    Unit
                }
                sidecar.add("dict_history", hArr)

                val pArr = JsonArray()
                d.query("SELECT project_id, last_line_id, block_index, scroll_offset, updated_at FROM editor_positions") { c ->
                    pArr.add(JsonObject().apply {
                        addProperty("project_id", c.getString(0) ?: "")
                        addProperty("last_line_id", c.getString(1) ?: "")
                        addProperty("block_index", c.getInt(2))
                        addProperty("scroll_offset", c.getInt(3))
                        addProperty("updated_at", c.getString(4) ?: "")
                    })
                    Unit
                }
                sidecar.add("editor_positions", pArr)

                val aiSessArr = JsonArray()
                runCatching {
                    d.query(
                        """SELECT id, project_id, project_title, title, provider_id, model, created_at, updated_at
                           FROM ai_chat_sessions"""
                    ) { c ->
                        aiSessArr.add(JsonObject().apply {
                            addProperty("id", c.getString(0) ?: "")
                            addProperty("project_id", c.getString(1) ?: "")
                            addProperty("project_title", c.getString(2) ?: "")
                            addProperty("title", c.getString(3) ?: "")
                            addProperty("provider_id", c.getString(4) ?: "")
                            addProperty("model", c.getString(5) ?: "")
                            addProperty("created_at", c.getString(6) ?: "")
                            addProperty("updated_at", c.getString(7) ?: "")
                        })
                        Unit
                    }
                }
                sidecar.add("ai_chat_sessions", aiSessArr)

                val aiMsgArr = JsonArray()
                runCatching {
                    d.query(
                        """SELECT id, session_id, role, content, order_idx, created_at
                           FROM ai_chat_messages"""
                    ) { c ->
                        aiMsgArr.add(JsonObject().apply {
                            addProperty("id", c.getString(0) ?: "")
                            addProperty("session_id", c.getString(1) ?: "")
                            addProperty("role", c.getString(2) ?: "")
                            addProperty("content", c.getString(3) ?: "")
                            addProperty("order_idx", c.getInt(4))
                            addProperty("created_at", c.getString(5) ?: "")
                        })
                        Unit
                    }
                }
                sidecar.add("ai_chat_messages", aiMsgArr)
            }

            if (preserveDictRows) {
                val dArr = JsonArray()
                d.query(
                    """SELECT id, title, revision, priority, enabled, format,
                              term_count, meta_count, kanji_count, source_id, installed_at,
                              storage_version, content_md5, size_bytes, updated_at
                       FROM dictionaries"""
                ) { c ->
                    dArr.add(JsonObject().apply {
                        addProperty("id", c.getString(0) ?: "")
                        addProperty("title", c.getString(1) ?: "")
                        addProperty("revision", c.getString(2) ?: "")
                        addProperty("priority", c.getInt(3))
                        addProperty("enabled", c.getInt(4))
                        addProperty("format", c.getString(5) ?: "yomitan")
                        addProperty("term_count", c.getInt(6))
                        addProperty("meta_count", c.getInt(7))
                        addProperty("kanji_count", c.getInt(8))
                        val src = c.getString(9)
                        if (src != null) addProperty("source_id", src)
                        addProperty("installed_at", c.getString(10) ?: "")
                        addProperty("storage_version", c.getInt(11))
                        addProperty("content_md5", c.getString(12) ?: "")
                        addProperty("size_bytes", c.getLong(13))
                        addProperty("updated_at", c.getString(14) ?: "")
                    })
                    Unit
                }
                sidecar.add("dictionaries", dArr)
            }

            if (preserveProjectKinds.isNotEmpty()) {
                val prArr = JsonArray()
                val ph = preserveProjectKinds.joinToString(",") { "?" }
                d.query(
                    """SELECT id, kind, title, translated_title, artist, vocalist, album,
                              cover_url, youtube_url, source_urls_json, blocks_json,
                              scraped_sources_json, tags_json, search_jp, search_zh,
                              content_hash, local_added_at, created_at, updated_at
                       FROM projects WHERE kind IN ($ph)""",
                    preserveProjectKinds.toList()
                ) { c ->
                    prArr.add(JsonObject().apply {
                        addProperty("id", c.getString(0) ?: "")
                        addProperty("kind", c.getString(1) ?: "project")
                        addProperty("title", c.getString(2) ?: "")
                        addProperty("translated_title", c.getString(3) ?: "")
                        addProperty("artist", c.getString(4) ?: "")
                        addProperty("vocalist", c.getString(5) ?: "")
                        addProperty("album", c.getString(6) ?: "")
                        addProperty("cover_url", c.getString(7) ?: "")
                        addProperty("youtube_url", c.getString(8) ?: "")
                        addProperty("source_urls_json", c.getString(9) ?: "{}")
                        addProperty("blocks_json", c.getString(10) ?: "[]")
                        addProperty("scraped_sources_json", c.getString(11) ?: "[]")
                        addProperty("tags_json", c.getString(12) ?: "[]")
                        addProperty("search_jp", c.getString(13) ?: "")
                        addProperty("search_zh", c.getString(14) ?: "")
                        addProperty("content_hash", c.getString(15) ?: "")
                        addProperty("local_added_at", c.getLong(16))
                        addProperty("created_at", c.getString(17) ?: "")
                        addProperty("updated_at", c.getString(18) ?: "")
                    })
                    Unit
                }
                sidecar.add("projects", prArr)
            }
        }

        val sidecarFile = File(localDb.dataDir, SIDECAR_FILENAME)
        val tmpFile = File(localDb.dataDir, "$SIDECAR_FILENAME.tmp")
        tmpFile.writeText(sidecar.toString(), Charsets.UTF_8)
        DictPackageCodec.replaceFileAtomically(tmpFile, sidecarFile)
    }

    /**
     * Replays preserved device-local state from sidecar if present, then removes the sidecar.
     * Safe to invoke on every app startup.
     */
    fun recoverPendingRestore(localDb: LocalDb): Boolean {
        val sidecarFile = File(localDb.dataDir, SIDECAR_FILENAME)
        if (!sidecarFile.exists() || !sidecarFile.isFile) return false

        val obj = JsonParser.parseString(sidecarFile.readText(Charsets.UTF_8)).asJsonObject
        localDb.withDb { d ->
            d.inTransaction {
                obj.getAsJsonArray("device_kv")?.forEach { el ->
                    val o = el.asJsonObject
                    val k = o.get("key")?.asString ?: return@forEach
                    val v = o.get("value_json")?.asString ?: ""
                    d.exec(
                        """INSERT INTO device_kv (key, value_json) VALUES (?, ?)
                           ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json""",
                        listOf(k, v)
                    )
                }
                obj.getAsJsonArray("settings")?.forEach { el ->
                    val o = el.asJsonObject
                    val k = o.get("key")?.asString ?: return@forEach
                    val v = o.get("value_json")?.asString ?: ""
                    d.exec(
                        """INSERT INTO settings (key, value_json) VALUES (?, ?)
                           ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json""",
                        listOf(k, v)
                    )
                }
                obj.getAsJsonArray("settings_timestamps")?.forEach { el ->
                    val o = el.asJsonObject
                    val k = o.get("key")?.asString ?: return@forEach
                    val ts = o.get("updated_at")?.asLong ?: 0L
                    d.exec(
                        """INSERT INTO settings_timestamps (key, updated_at) VALUES (?, ?)
                           ON CONFLICT(key) DO UPDATE SET updated_at = excluded.updated_at""",
                        listOf(k, ts)
                    )
                }
                obj.getAsJsonArray("saved_vocab")?.forEach { el ->
                    val o = el.asJsonObject
                    d.exec(
                        "INSERT OR REPLACE INTO saved_vocab (expression, reading, summary, saved_at) VALUES (?,?,?,?)",
                        listOf(
                            o.get("expression")?.asString ?: "",
                            o.get("reading")?.asString ?: "",
                            o.get("summary")?.asString ?: "",
                            o.get("saved_at")?.asString ?: ""
                        )
                    )
                }
                obj.getAsJsonArray("dict_history")?.forEach { el ->
                    val o = el.asJsonObject
                    d.exec(
                        "INSERT OR REPLACE INTO dict_history (term, updated_at) VALUES (?,?)",
                        listOf(o.get("term")?.asString ?: "", o.get("updated_at")?.asString ?: "")
                    )
                }
                obj.getAsJsonArray("editor_positions")?.forEach { el ->
                    val o = el.asJsonObject
                    d.exec(
                        "INSERT OR REPLACE INTO editor_positions (project_id, last_line_id, block_index, scroll_offset, updated_at) VALUES (?,?,?,?,?)",
                        listOf(
                            o.get("project_id")?.asString ?: "",
                            o.get("last_line_id")?.asString ?: "",
                            o.get("block_index")?.asInt ?: 0,
                            o.get("scroll_offset")?.asInt ?: 0,
                            o.get("updated_at")?.asString ?: ""
                        )
                    )
                }
                obj.getAsJsonArray("ai_chat_sessions")?.forEach { el ->
                    val o = el.asJsonObject
                    runCatching {
                        d.exec(
                            """INSERT OR REPLACE INTO ai_chat_sessions
                               (id, project_id, project_title, title, provider_id, model, created_at, updated_at)
                               VALUES (?,?,?,?,?,?,?,?)""",
                            listOf(
                                o.get("id")?.asString ?: "",
                                o.get("project_id")?.asString ?: "",
                                o.get("project_title")?.asString ?: "",
                                o.get("title")?.asString ?: "",
                                o.get("provider_id")?.asString ?: "",
                                o.get("model")?.asString ?: "",
                                o.get("created_at")?.asString ?: "",
                                o.get("updated_at")?.asString ?: ""
                            )
                        )
                    }
                }
                obj.getAsJsonArray("ai_chat_messages")?.forEach { el ->
                    val o = el.asJsonObject
                    runCatching {
                        d.exec(
                            """INSERT OR REPLACE INTO ai_chat_messages
                               (id, session_id, role, content, order_idx, created_at)
                               VALUES (?,?,?,?,?,?)""",
                            listOf(
                                o.get("id")?.asString ?: "",
                                o.get("session_id")?.asString ?: "",
                                o.get("role")?.asString ?: "",
                                o.get("content")?.asString ?: "",
                                o.get("order_idx")?.asInt ?: 0,
                                o.get("created_at")?.asString ?: ""
                            )
                        )
                    }
                }
                obj.getAsJsonArray("dictionaries")?.forEach { el ->
                    val o = el.asJsonObject
                    d.exec(
                        """INSERT OR REPLACE INTO dictionaries (
                             id, title, revision, priority, enabled, format,
                             term_count, meta_count, kanji_count, source_id, installed_at,
                             storage_version, content_md5, size_bytes, updated_at
                           ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                        listOf(
                            o.get("id")?.asString ?: "",
                            o.get("title")?.asString ?: "",
                            o.get("revision")?.asString ?: "",
                            o.get("priority")?.asInt ?: 50,
                            o.get("enabled")?.asInt ?: 1,
                            o.get("format")?.asString ?: "yomitan",
                            o.get("term_count")?.asInt ?: 0,
                            o.get("meta_count")?.asInt ?: 0,
                            o.get("kanji_count")?.asInt ?: 0,
                            o.get("source_id")?.takeIf { !it.isJsonNull }?.asString,
                            o.get("installed_at")?.asString ?: "",
                            o.get("storage_version")?.asInt ?: 0,
                            o.get("content_md5")?.asString ?: "",
                            o.get("size_bytes")?.asLong ?: 0L,
                            o.get("updated_at")?.asString ?: ""
                        )
                    )
                }
                obj.getAsJsonArray("projects")?.forEach { el ->
                    val o = el.asJsonObject
                    d.exec(
                        """INSERT OR REPLACE INTO projects (
                             id, kind, title, translated_title, artist, vocalist, album,
                             cover_url, youtube_url, source_urls_json, blocks_json,
                             scraped_sources_json, tags_json, search_jp, search_zh,
                             content_hash, local_added_at, created_at, updated_at
                           ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                        listOf(
                            o.get("id")?.asString ?: "",
                            o.get("kind")?.asString ?: "project",
                            o.get("title")?.asString ?: "",
                            o.get("translated_title")?.asString ?: "",
                            o.get("artist")?.asString ?: "",
                            o.get("vocalist")?.asString ?: "",
                            o.get("album")?.asString ?: "",
                            o.get("cover_url")?.asString ?: "",
                            o.get("youtube_url")?.asString ?: "",
                            o.get("source_urls_json")?.asString ?: "{}",
                            o.get("blocks_json")?.asString ?: "[]",
                            o.get("scraped_sources_json")?.asString ?: "[]",
                            o.get("tags_json")?.asString ?: "[]",
                            o.get("search_jp")?.asString ?: "",
                            o.get("search_zh")?.asString ?: "",
                            o.get("content_hash")?.asString ?: "",
                            o.get("local_added_at")?.asLong ?: 0L,
                            o.get("created_at")?.asString ?: "",
                            o.get("updated_at")?.asString ?: ""
                        )
                    )
                }
            }
        }
        sidecarFile.delete()
        return true
    }

    fun restoreOverwrite(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        zipFile: File,
        onProgress: (BackupProgress) -> Unit = {}
    ): RestoreResult {
        val inspected = inspectBackup(zipFile)
        if (inspected.isFromNewerApp) {
            throw IllegalStateException("此备份来自更新版本的 Yoiya（format v${inspected.meta.formatVersion}, schema v${inspected.meta.schemaVersion}），请先升级应用")
        }
        val meta = inspected.meta

        // Settle any previous interrupted restore first
        recoverPendingRestore(localDb)

        val stagingDir = File(
            localDb.tmpDir,
            "restore_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        ).apply { mkdirs() }
        try {
            onProgress(BackupProgress("extracting", 15, "正在校验并解压备份包…"))
            extractZipSafely(zipFile, stagingDir)

            val stagedDb = resolveBackupDbFile(stagingDir)
                ?: throw IllegalArgumentException("备份包内缺少 $BACKUP_DB_FILENAME（或旧版 $LEGACY_BACKUP_DB_FILENAME）")
            // Validate staged DB opens cleanly with core tables
            openSqlEngine(stagedDb).use { d ->
                val tables = d.query("SELECT name FROM sqlite_master WHERE type='table'") { it.getString(0) ?: "" }.toSet()
                if ("projects" !in tables || "settings" !in tables || "dictionaries" !in tables) {
                    throw IllegalStateException("备份数据库结构不完整")
                }
            }
            File("${stagedDb.absolutePath}-wal").takeIf { it.exists() }?.delete()
            File("${stagedDb.absolutePath}-shm").takeIf { it.exists() }?.delete()

            // Mandatory pre-restore safety snapshot
            onProgress(BackupProgress("snapshot", 35, "正在创建覆盖前自动还原点…"))
            val prePoint = RestorePointManager.createRestorePoint(localDb, "pre_restore", "覆盖恢复前自动快照")

            // Capture device-local KV & omitted categories in sidecar
            val hasSettings = BackupCategory.SETTINGS.key in meta.categories
            val hasVocab = BackupCategory.VOCAB_PROGRESS.key in meta.categories
            val hasDicts = BackupCategory.DICTIONARIES.key in meta.categories
            val omittedProjectKinds = buildSet {
                if (BackupCategory.PROJECTS.key !in meta.categories) add("project")
                if (BackupCategory.REFERENCES.key !in meta.categories) add("reference")
            }
            captureDeviceLocalSidecar(
                localDb = localDb,
                preserveSettings = !hasSettings,
                preserveVocab = !hasVocab,
                preserveDictRows = !hasDicts,
                preserveProjectKinds = omittedProjectKinds
            )

            onProgress(BackupProgress("replacing", 60, "正在恢复数据库与资源…"))
            localDb.reopen()
            if (hasDicts) {
                dictPool.closeAll()
                blobReader.closeAll()
            }
            File("${localDb.dbFile.absolutePath}-wal").takeIf { it.exists() }?.delete()
            File("${localDb.dbFile.absolutePath}-shm").takeIf { it.exists() }?.delete()
            DictPackageCodec.replaceFileAtomically(stagedDb, localDb.dbFile)

            // Copy covers
            var coversCopied = 0
            val stagedCovers = File(stagingDir, "covers")
            if (stagedCovers.isDirectory) {
                localDb.coversDir.mkdirs()
                stagedCovers.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(stagedCovers).path.replace('\\', '/')
                    if (!rel.contains("..")) {
                        val dst = File(localDb.coversDir, rel)
                        dst.parentFile?.mkdirs()
                        FileInputStream(f).use { inp -> FileOutputStream(dst).use { out -> inp.copyTo(out) } }
                        coversCopied++
                    }
                }
            }

            // Swap dictionary dirs
            var dictsImported = 0
            val stagedDictsRoot = File(stagingDir, "dicts")
            if (hasDicts && stagedDictsRoot.isDirectory) {
                stagedDictsRoot.listFiles()?.filter { it.isDirectory }?.forEach { dDir ->
                    val dictId = dDir.name
                    if (dictPool.isValidDictId(dictId) && File(dDir, DictDatabasePool.DICT_DB_FILENAME).exists()) {
                        dictPool.closeDict(dictId)
                        blobReader.closeDict(dictId)
                        DictPackageCodec.swapDirectoryAtomically(dDir, dictPool.dictDir(dictId))
                        dictsImported++
                    }
                }
            }

            // Replay sidecar to restore device_kv & omitted categories (and delete sidecar!)
            onProgress(BackupProgress("finalizing", 90, "正在回灌本机同步配置…"))
            recoverPendingRestore(localDb)

            onProgress(BackupProgress("done", 100, "覆盖恢复完成"))
            return RestoreResult(
                mode = RestoreMode.OVERWRITE,
                projectsImported = meta.projectCount,
                referencesImported = meta.referenceCount,
                coversCopied = coversCopied,
                vocabMerged = meta.vocabCount,
                dictsImported = dictsImported,
                settingsRestored = hasSettings,
                preRestorePointId = prePoint.id
            )
        } finally {
            try {
                stagingDir.deleteRecursively()
            } catch (_: Throwable) {
            }
        }
    }

    fun restoreMerge(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        zipFile: File,
        categories: Set<BackupCategory>? = null,
        conflictPolicy: MergeConflictPolicy = MergeConflictPolicy.KEEP_NEWER,
        onProgress: (BackupProgress) -> Unit = {}
    ): RestoreResult {
        val inspected = inspectBackup(zipFile)
        if (inspected.isFromNewerApp) {
            throw IllegalStateException("此备份来自更新版本的 Yoiya，请先升级应用")
        }
        val meta = inspected.meta
        val activeCats = categories ?: meta.categories.mapNotNull { BackupCategory.fromKey(it) }.toSet()

        val stagingDir = File(
            localDb.tmpDir,
            "merge_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        ).apply { mkdirs() }
        try {
            onProgress(BackupProgress("extracting", 15, "正在校验并解压资源包…"))
            extractZipSafely(zipFile, stagingDir)

            val stagedDb = resolveBackupDbFile(stagingDir)
                ?: throw IllegalArgumentException("备份包内缺少 $BACKUP_DB_FILENAME（或旧版 $LEGACY_BACKUP_DB_FILENAME）")

            var projImported = 0
            var projSkipped = 0
            var projConflicts = 0
            var refImported = 0
            var refSkipped = 0
            var coversCopied = 0
            var vocabMerged = 0
            var dictsImported = 0
            var dictsSkipped = 0
            var settingsRestored = false

            val stagedCovers = File(stagingDir, "covers")
            fun ensureCoverCopied(coverUrl: String) {
                if (!coverUrl.startsWith("/covers/") || !stagedCovers.isDirectory) return
                val rel = coverUrl.removePrefix("/covers/").trimStart('/')
                if (rel.isBlank() || rel.contains("..") || rel.contains('\\')) return
                val src = File(stagedCovers, rel)
                val dst = File(localDb.coversDir, rel)
                if (src.exists() && src.isFile && (!dst.exists() || dst.length() < 200L)) {
                    dst.parentFile?.mkdirs()
                    FileInputStream(src).use { inp -> FileOutputStream(dst).use { out -> inp.copyTo(out) } }
                    coversCopied++
                }
            }

            onProgress(BackupProgress("merging", 40, "正在合并数据…"))
            openSqlEngine(stagedDb).use { srcDb ->
                // 1. Merge projects & references
                val wantKinds = buildList {
                    if (BackupCategory.PROJECTS in activeCats) add("project")
                    if (BackupCategory.REFERENCES in activeCats) add("reference")
                }
                if (wantKinds.isNotEmpty()) {
                    val ph = wantKinds.joinToString(",") { "?" }
                    val rows = srcDb.query(
                        """SELECT id, kind, title, translated_title, artist, vocalist, album,
                                  cover_url, youtube_url, source_urls_json, blocks_json,
                                  scraped_sources_json, tags_json, search_jp, search_zh,
                                  content_hash, created_at, updated_at
                           FROM projects WHERE kind IN ($ph)""",
                        wantKinds
                    ) { c ->
                        arrayOf<String>(
                            c.getString(0) ?: "",
                            c.getString(1) ?: "project",
                            c.getString(2) ?: "",
                            c.getString(3) ?: "",
                            c.getString(4) ?: "",
                            c.getString(5) ?: "",
                            c.getString(6) ?: "",
                            c.getString(7) ?: "",
                            c.getString(8) ?: "",
                            c.getString(9) ?: "{}",
                            c.getString(10) ?: "[]",
                            c.getString(11) ?: "[]",
                            c.getString(12) ?: "[]",
                            c.getString(13) ?: "",
                            c.getString(14) ?: "",
                            c.getString(15) ?: "",
                            c.getString(16) ?: "",
                            c.getString(17) ?: ""
                        )
                    }

                    val nowMs = System.currentTimeMillis()
                    localDb.withDb { dst ->
                        dst.inTransaction {
                            for (r in rows) {
                                val id = r[0]
                                val kind = r[1]
                                val title = r[2]
                                val artist = r[4]
                                val coverUrl = r[7]
                                val inHash = r[15].ifBlank {
                                    localDb.computeProjectContentHash(
                                        kind, title, r[3], artist, r[5], r[6],
                                        coverUrl, r[8], r[9], r[10], r[12]
                                    )
                                }
                                val inUpdated = r[17]
                                ensureCoverCopied(coverUrl)

                                // Find matching local row by id (or by title+artist for reference packs)
                                var localRow = dst.query(
                                    "SELECT id, content_hash, updated_at FROM projects WHERE id = ? LIMIT 1",
                                    listOf(id)
                                ) { Triple(it.getString(0) ?: "", it.getString(1) ?: "", it.getString(2) ?: "") }.firstOrNull()
                                if (localRow == null && meta.kind == "pack" && kind == "reference") {
                                    localRow = dst.query(
                                        "SELECT id, content_hash, updated_at FROM projects WHERE kind = 'reference' AND title = ? AND artist = ? LIMIT 1",
                                        listOf(title, artist)
                                    ) { Triple(it.getString(0) ?: "", it.getString(1) ?: "", it.getString(2) ?: "") }.firstOrNull()
                                }

                                if (localRow == null) {
                                    insertProjectRow(dst, id, r, inHash, nowMs)
                                    if (kind == "reference") refImported++ else projImported++
                                } else {
                                    val (localId, localHash, localUpdated) = localRow
                                    if (localHash.isNotEmpty() && localHash == inHash) {
                                        if (kind == "reference") refSkipped++ else projSkipped++
                                    } else {
                                        when (conflictPolicy) {
                                            MergeConflictPolicy.SKIP_EXISTING -> {
                                                if (kind == "reference") refSkipped++ else projSkipped++
                                            }
                                            MergeConflictPolicy.KEEP_NEWER -> {
                                                if (inUpdated > localUpdated) {
                                                    insertProjectRow(dst, localId, r, inHash, nowMs)
                                                    if (kind == "reference") refImported++ else projImported++
                                                } else {
                                                    if (kind == "reference") refSkipped++ else projSkipped++
                                                }
                                            }
                                            MergeConflictPolicy.KEEP_BOTH -> {
                                                val copyId = "${kind}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                                                val copyArr = r.copyOf()
                                                copyArr[2] = "$title (导入副本)"
                                                insertProjectRow(dst, copyId, copyArr, inHash, nowMs)
                                                if (kind == "reference") refImported++ else {
                                                    projImported++
                                                    projConflicts++
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Merge saved_vocab, dict_history, editor_positions, ai_chat_*
                if (BackupCategory.VOCAB_PROGRESS in activeCats) {
                    val vocabs = srcDb.query("SELECT expression, reading, summary, saved_at FROM saved_vocab") { c ->
                        listOf(c.getString(0) ?: "", c.getString(1) ?: "", c.getString(2) ?: "", c.getString(3) ?: "")
                    }
                    val histories = srcDb.query("SELECT term, updated_at FROM dict_history") { c ->
                        (c.getString(0) ?: "") to (c.getString(1) ?: "")
                    }
                    val positions = srcDb.query(
                        "SELECT project_id, last_line_id, block_index, scroll_offset, updated_at FROM editor_positions"
                    ) { c ->
                        arrayOf<Any>(
                            c.getString(0) ?: "",
                            c.getString(1) ?: "",
                            c.getInt(2),
                            c.getInt(3),
                            c.getString(4) ?: ""
                        )
                    }
                    val aiSessions = runCatching {
                        srcDb.query(
                            """SELECT id, project_id, project_title, title, provider_id, model, created_at, updated_at
                               FROM ai_chat_sessions"""
                        ) { c ->
                            listOf(
                                c.getString(0) ?: "",
                                c.getString(1) ?: "",
                                c.getString(2) ?: "",
                                c.getString(3) ?: "",
                                c.getString(4) ?: "",
                                c.getString(5) ?: "",
                                c.getString(6) ?: "",
                                c.getString(7) ?: ""
                            )
                        }
                    }.getOrDefault(emptyList())
                    val aiMsgsBySession = runCatching {
                        srcDb.query(
                            "SELECT id, session_id, role, content, order_idx, created_at FROM ai_chat_messages ORDER BY order_idx ASC"
                        ) { c ->
                            arrayOf<Any>(
                                c.getString(0) ?: "",
                                c.getString(1) ?: "",
                                c.getString(2) ?: "",
                                c.getString(3) ?: "",
                                c.getInt(4),
                                c.getString(5) ?: ""
                            )
                        }.groupBy { it[1] as String }
                    }.getOrDefault(emptyMap())
                    localDb.withDb { dst ->
                        dst.inTransaction {
                            for (v in vocabs) {
                                val existingAt = dst.query(
                                    "SELECT saved_at FROM saved_vocab WHERE expression = ? AND reading = ? LIMIT 1",
                                    listOf(v[0], v[1])
                                ) { it.getString(0) ?: "" }.firstOrNull()
                                if (existingAt == null || v[3] > existingAt) {
                                    dst.exec(
                                        "INSERT OR REPLACE INTO saved_vocab (expression, reading, summary, saved_at) VALUES (?,?,?,?)",
                                        v
                                    )
                                    vocabMerged++
                                }
                            }
                            for ((term, at) in histories) {
                                val existingAt = dst.query(
                                    "SELECT updated_at FROM dict_history WHERE term = ? LIMIT 1",
                                    listOf(term)
                                ) { it.getString(0) ?: "" }.firstOrNull()
                                if (existingAt == null || at > existingAt) {
                                    dst.exec(
                                        "INSERT OR REPLACE INTO dict_history (term, updated_at) VALUES (?,?)",
                                        listOf(term, at)
                                    )
                                }
                            }
                            for (pos in positions) {
                                val pid = pos[0] as String
                                val exists = dst.query("SELECT 1 FROM projects WHERE id = ? LIMIT 1", listOf(pid)) { 1 }.isNotEmpty()
                                if (!exists) continue
                                val existingAt = dst.query(
                                    "SELECT updated_at FROM editor_positions WHERE project_id = ? LIMIT 1",
                                    listOf(pid)
                                ) { it.getString(0) ?: "" }.firstOrNull()
                                if (existingAt == null || (pos[4] as String) > existingAt) {
                                    dst.exec(
                                        "INSERT OR REPLACE INTO editor_positions (project_id, last_line_id, block_index, scroll_offset, updated_at) VALUES (?,?,?,?,?)",
                                        pos.toList()
                                    )
                                }
                            }
                            for (sess in aiSessions) {
                                val sid = sess[0]
                                val pid = sess[1]
                                if (pid.isNotEmpty()) {
                                    val exists = dst.query("SELECT 1 FROM projects WHERE id = ? LIMIT 1", listOf(pid)) { 1 }.isNotEmpty()
                                    if (!exists) continue
                                }
                                val existingAt = runCatching {
                                    dst.query(
                                        "SELECT updated_at FROM ai_chat_sessions WHERE id = ? LIMIT 1",
                                        listOf(sid)
                                    ) { it.getString(0) ?: "" }.firstOrNull()
                                }.getOrNull()
                                if (existingAt == null || sess[7] > existingAt) {
                                    dst.exec(
                                        """INSERT OR REPLACE INTO ai_chat_sessions
                                           (id, project_id, project_title, title, provider_id, model, created_at, updated_at)
                                           VALUES (?,?,?,?,?,?,?,?)""",
                                        sess
                                    )
                                    dst.exec("DELETE FROM ai_chat_messages WHERE session_id = ?", listOf(sid))
                                    aiMsgsBySession[sid].orEmpty().forEach { msg ->
                                        dst.exec(
                                            """INSERT OR REPLACE INTO ai_chat_messages
                                               (id, session_id, role, content, order_idx, created_at)
                                               VALUES (?,?,?,?,?,?)""",
                                            msg.toList()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Merge settings (never wipe non-empty local API keys with empty/redacted values!)
                if (BackupCategory.SETTINGS in activeCats && BackupCategory.SETTINGS.key in meta.categories) {
                    val incomingSettings = srcDb.query("SELECT key, value_json FROM settings") { c ->
                        (c.getString(0) ?: "") to (c.getString(1) ?: "")
                    }
                    if (incomingSettings.isNotEmpty()) {
                        localDb.withDb { dst ->
                            dst.inTransaction {
                                for ((k, v) in incomingSettings) {
                                    if (BackupTableRules.isDeviceLocalSettingsKey(k)) continue
                                    if (BackupTableRules.isSensitiveKey(k)) {
                                        val clean = v.trim().trim('"')
                                        if (clean.isEmpty()) continue
                                    }
                                    if (k == "aiProviders") {
                                        // Preserve any existing local non-empty API keys when merging aiProviders
                                        val localRaw = dst.query(
                                            "SELECT value_json FROM settings WHERE key = 'aiProviders' LIMIT 1"
                                        ) { it.getString(0) }.firstOrNull()
                                        val mergedJson = mergeAiProvidersPreserveKeys(localRaw, v)
                                        dst.exec(
                                            """INSERT INTO settings (key, value_json) VALUES (?, ?)
                                               ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json""",
                                            listOf(k, mergedJson)
                                        )
                                        continue
                                    }
                                    dst.exec(
                                        """INSERT INTO settings (key, value_json) VALUES (?, ?)
                                           ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json""",
                                        listOf(k, v)
                                    )
                                }
                            }
                        }
                        settingsRestored = true
                    }
                }

                // 4. Merge dictionaries
                if (BackupCategory.DICTIONARIES in activeCats) {
                    onProgress(BackupProgress("merging_dicts", 70, "正在合并词典库…"))
                    val stagedDictsRoot = File(stagingDir, "dicts")
                    val dictRows = srcDb.query(
                        """SELECT id, title, revision, priority, enabled, format,
                                  term_count, meta_count, kanji_count, source_id, installed_at
                           FROM dictionaries ORDER BY priority ASC"""
                    ) { c ->
                        arrayOf<Any?>(
                            c.getString(0) ?: "",
                            c.getString(1) ?: "",
                            c.getString(2) ?: "",
                            c.getInt(3),
                            c.getInt(4),
                            c.getString(5) ?: "yomitan",
                            c.getInt(6),
                            c.getInt(7),
                            c.getInt(8),
                            c.getString(9),
                            c.getString(10) ?: Instant.now().toString()
                        )
                    }

                    for (dr in dictRows) {
                        val srcId = dr[0] as String
                        val title = dr[1] as String
                        val format = dr[5] as String
                        val srcDir = File(stagedDictsRoot, srcId)
                        if (!srcDir.isDirectory || !File(srcDir, DictDatabasePool.DICT_DB_FILENAME).exists()) {
                            continue
                        }
                        val localMatch = localDb.withDb { dst ->
                            dst.query(
                                "SELECT id, enabled, priority FROM dictionaries WHERE id = ? OR (title = ? AND format = ?) LIMIT 1",
                                listOf(srcId, title, format)
                            ) { Triple(it.getString(0) ?: "", it.getInt(1), it.getInt(2)) }.firstOrNull()
                        }
                        if (localMatch != null && dictPool.hasStandaloneDb(localMatch.first)) {
                            dictsSkipped++
                            continue
                        }
                        val targetId = localMatch?.first ?: if (dictPool.isValidDictId(srcId)) srcId else {
                            "dict_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                        }
                        val keepEnabled = localMatch?.second ?: (dr[4] as Int)
                        val keepPriority = localMatch?.third ?: (dr[3] as Int)

                        dictPool.closeDict(targetId)
                        blobReader.closeDict(targetId)
                        val targetDir = dictPool.dictDir(targetId)
                        DictPackageCodec.swapDirectoryAtomically(srcDir, targetDir)

                        val finalDb = dictPool.dictDbFile(targetId)
                        val md5 = DictPackageCodec.computeFileMd5(finalDb)
                        val sizeBytes = DictPackageCodec.computeDirSizeBytes(targetDir)
                        val now = Instant.now().toString()
                        localDb.withDb { dst ->
                            dst.exec(
                                """INSERT INTO dictionaries (
                                     id, title, revision, priority, enabled, format,
                                     term_count, meta_count, kanji_count, source_id, installed_at,
                                     storage_version, content_md5, size_bytes, updated_at
                                   ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                                   ON CONFLICT(id) DO UPDATE SET
                                     title = excluded.title,
                                     revision = excluded.revision,
                                     priority = excluded.priority,
                                     enabled = excluded.enabled,
                                     term_count = excluded.term_count,
                                     meta_count = excluded.meta_count,
                                     kanji_count = excluded.kanji_count,
                                     storage_version = 1,
                                     content_md5 = excluded.content_md5,
                                     size_bytes = excluded.size_bytes,
                                     updated_at = excluded.updated_at""",
                                listOf(
                                    targetId, title, dr[2], keepPriority, keepEnabled, format,
                                    dr[6], dr[7], dr[8], dr[9], dr[10],
                                    1, md5, sizeBytes, now
                                )
                            )
                        }
                        dictsImported++
                    }
                }
            }

            onProgress(BackupProgress("done", 100, "合并导入完成"))
            return RestoreResult(
                mode = RestoreMode.MERGE,
                projectsImported = projImported,
                projectsSkipped = projSkipped,
                projectsConflictCopies = projConflicts,
                referencesImported = refImported,
                referencesSkipped = refSkipped,
                coversCopied = coversCopied,
                vocabMerged = vocabMerged,
                dictsImported = dictsImported,
                dictsSkipped = dictsSkipped,
                settingsRestored = settingsRestored
            )
        } finally {
            try {
                stagingDir.deleteRecursively()
            } catch (_: Throwable) {
            }
        }
    }

    private fun insertProjectRow(
        dst: com.yoiya.app.data.SqlEngine,
        targetId: String,
        r: Array<String>,
        contentHash: String,
        localAddedAt: Long
    ) {
        dst.exec(
            """INSERT INTO projects (
                 id, kind, title, translated_title, artist, vocalist, album,
                 cover_url, youtube_url, source_urls_json, blocks_json,
                 scraped_sources_json, tags_json, search_jp, search_zh,
                 content_hash, local_added_at, created_at, updated_at
               ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
               ON CONFLICT(id) DO UPDATE SET
                 kind = excluded.kind,
                 title = excluded.title,
                 translated_title = excluded.translated_title,
                 artist = excluded.artist,
                 vocalist = excluded.vocalist,
                 album = excluded.album,
                 cover_url = excluded.cover_url,
                 youtube_url = excluded.youtube_url,
                 source_urls_json = excluded.source_urls_json,
                 blocks_json = excluded.blocks_json,
                 scraped_sources_json = excluded.scraped_sources_json,
                 tags_json = excluded.tags_json,
                 search_jp = excluded.search_jp,
                 search_zh = excluded.search_zh,
                 content_hash = excluded.content_hash,
                 updated_at = excluded.updated_at""",
            listOf(
                targetId, r[1], r[2], r[3], r[4], r[5], r[6],
                r[7], r[8], r[9], r[10], r[11], r[12], r[13], r[14],
                contentHash, localAddedAt, r[16].ifBlank { Instant.now().toString() },
                r[17].ifBlank { Instant.now().toString() }
            )
        )
    }

    private fun mergeAiProvidersPreserveKeys(localRaw: String?, incomingRaw: String): String {
        return try {
            val incomingArr = JsonParser.parseString(incomingRaw).asJsonArray
            val localKeyById = mutableMapOf<String, String>()
            if (!localRaw.isNullOrBlank()) {
                val localArr = JsonParser.parseString(localRaw).asJsonArray
                for (el in localArr) {
                    if (!el.isJsonObject) continue
                    val o = el.asJsonObject
                    val id = o.get("id")?.asString ?: continue
                    val k = o.get("apiKey")?.takeIf { !it.isJsonNull }?.asString ?: ""
                    if (k.isNotBlank()) localKeyById[id] = k
                }
            }
            for (el in incomingArr) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                val id = o.get("id")?.asString ?: continue
                val inKey = o.get("apiKey")?.takeIf { !it.isJsonNull }?.asString ?: ""
                if (inKey.isBlank() && localKeyById.containsKey(id)) {
                    o.addProperty("apiKey", localKeyById[id])
                }
            }
            incomingArr.toString()
        } catch (_: Throwable) {
            incomingRaw
        }
    }

    private fun extractZipSafely(zipFile: File, stagingDir: File) {
        val canonicalRoot = stagingDir.canonicalPath + File.separator
        ZipFile(zipFile).use { zf ->
            val entries = zf.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name
                if (name.isBlank()) continue
                if (name.contains('\u0000')) {
                    throw SecurityException("备份包内包含非法文件名")
                }
                val target = File(stagingDir, name)
                if (!target.canonicalPath.startsWith(canonicalRoot)) {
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
    }
}
