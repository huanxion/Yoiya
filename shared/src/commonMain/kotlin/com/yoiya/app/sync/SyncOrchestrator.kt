package com.yoiya.app.sync

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.backup.BackupTableRules
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.FushiBlobReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

object SyncOrchestrator {
    private val syncRunning = AtomicBoolean(false)

    fun createAssetStore(config: SyncConfig): SyncAssetStore? {
        return when (config.backendType) {
            SyncBackendType.NONE -> null
            SyncBackendType.WEBDAV -> {
                if (config.webdavUrl.isBlank()) return null
                WebDavAssetStore(
                    rawBaseUrl = config.webdavUrl,
                    username = config.webdavUsername,
                    password = config.webdavPassword,
                    rootPath = config.webdavRootPath
                )
            }
            SyncBackendType.S3 -> {
                if (config.s3Endpoint.isBlank() || config.s3Bucket.isBlank() ||
                    config.s3AccessKey.isBlank() || config.s3SecretKey.isBlank()
                ) return null
                S3AssetStore(
                    rawEndpoint = config.s3Endpoint,
                    region = config.s3Region,
                    bucket = config.s3Bucket,
                    accessKey = config.s3AccessKey,
                    secretKey = config.s3SecretKey,
                    prefix = config.s3Prefix,
                    pathStyle = config.s3PathStyle
                )
            }
            SyncBackendType.LAN -> {
                if (config.lanHostUrl.isBlank() || config.lanAuthToken.isBlank()) return null
                LanInterconnectStore(
                    rawHostUrl = config.lanHostUrl,
                    authToken = config.lanAuthToken
                )
            }
        }
    }

    fun runSync(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        store: SyncAssetStore,
        config: SyncConfig,
        overrides: Map<String, SyncCompareAction> = emptyMap(),
        onProgress: (SyncProgress) -> Unit = {}
    ): SyncRunReport {
        if (!syncRunning.compareAndSet(false, true)) {
            return SyncRunReport().apply { errors.add("已有同步任务正在运行中") }
        }
        val report = SyncRunReport()
        val scope = store.scopeKey
        try {
            onProgress(SyncProgress("init", 0, 4, "正在连接远端存储…"))
            val nsProjects = store.ensureNamespace("projects")
            val nsCovers = store.ensureNamespace("covers")
            val nsState = store.ensureNamespace("state")

            // 1. Sync tombstones
            onProgress(SyncProgress("tombstones", 1, 4, "正在同步删除记录…"))
            val remoteTombstones = try {
                syncTombstones(localDb, store, nsState, config.deviceId, report)
            } catch (err: Throwable) {
                report.errors.add("删除记录同步失败：${err.message}")
                emptyMap()
            }

            // 2. Sync projects & references (3-way baseline with conflict copy protection)
            if (config.syncProjects || config.syncReferences) {
                onProgress(SyncProgress("projects", 2, 4, "正在同步翻译项目与参考库…"))
                syncProjects(
                    localDb = localDb,
                    store = store,
                    nsProjects = nsProjects,
                    nsCovers = nsCovers,
                    scope = scope,
                    config = config,
                    remoteTombstones = remoteTombstones,
                    overrides = overrides,
                    report = report,
                    onProgress = onProgress
                )
            }

            // 3. Sync portable settings, dictionary enable/order, vocab, history, editor positions
            if (config.syncSettingsAndVocab) {
                onProgress(SyncProgress("state", 3, 4, "正在同步设置与生词本…"))
                try {
                    syncSettings(localDb, store, nsState, config.deviceId, report)
                } catch (err: Throwable) {
                    report.errors.add("设置同步失败：${err.message}")
                }
                try {
                    syncVocabAndHistory(localDb, store, nsState, config.deviceId, report)
                } catch (err: Throwable) {
                    report.errors.add("生词本同步失败：${err.message}")
                }
                try {
                    syncPositions(localDb, store, nsState, config.deviceId)
                } catch (err: Throwable) {
                    report.errors.add("编辑位置同步失败：${err.message}")
                }
            }

            // 4. Sync standalone dictionaries (.yydict.zip / legacy .tedict.zip + MD5 manifest)
            if (config.syncDictionaries) {
                onProgress(SyncProgress("dictionaries", 4, 4, "正在同步词典库…"))
                val nsDicts = store.ensureNamespace("dictionaries")
                syncDictionaries(localDb, dictPool, blobReader, store, nsDicts, remoteTombstones, report, onProgress)
            }

            // Persist summary back into device_kv
            val summary = report.summaryLine()
            val updatedCfg = SyncConfigStore.load(localDb).copy(
                lastSyncAt = Instant.now().toString(),
                lastSyncSummary = summary
            )
            SyncConfigStore.save(localDb, updatedCfg)
            onProgress(SyncProgress("done", 4, 4, summary))
            return report
        } finally {
            syncRunning.set(false)
        }
    }

    fun computeSyncDiff(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        store: SyncAssetStore,
        config: SyncConfig
    ): SyncDiffPreview {
        val items = mutableListOf<SyncCompareItem>()
        val errors = mutableListOf<String>()
        val scope = store.scopeKey
        try {
            val baselines = localDb.listProjectBaselines(scope)
            val nsProjects = store.ensureNamespace("projects")
            val remoteEntries = store.listChildren(nsProjects)
                .filter { !it.isFolder && it.name.endsWith(".json") && !ContentHashUtil.isManifestName(it.name) }
                .associateBy { it.name.removeSuffix(".json") }
            val localProjects = localDb.getAllProjectsFull(null).filter { proj ->
                val kind = proj.get("kind")?.asString ?: "project"
                (kind == "project" && config.syncProjects) || (kind == "reference" && config.syncReferences)
            }.associateBy { it.get("id")?.asString ?: "" }

            val allIds = (localProjects.keys + remoteEntries.keys).filter { it.isNotBlank() }.sorted()
            for (id in allIds) {
                val localProj = localProjects[id]
                val remoteEntry = remoteEntries[id]
                if (localProj != null && remoteEntry == null) {
                    val title = localProj.get("title")?.asString ?: id
                    val kind = localProj.get("kind")?.asString ?: "project"
                    items.add(SyncCompareItem(kind, id, title, "仅本机存在", SyncCompareAction.PUSH_LOCAL))
                } else if (localProj == null && remoteEntry != null) {
                    val remoteObj = runCatching { store.getJson(remoteEntry.id) }.getOrNull() ?: continue
                    val kind = remoteObj.get("kind")?.asString ?: "project"
                    if ((kind == "project" && !config.syncProjects) || (kind == "reference" && !config.syncReferences)) continue
                    val title = remoteObj.get("title")?.asString ?: id
                    items.add(SyncCompareItem(kind, id, title, "仅远端存在", SyncCompareAction.PULL_REMOTE))
                } else if (localProj != null && remoteEntry != null) {
                    val remoteObj = runCatching { store.getJson(remoteEntry.id) }.getOrNull() ?: continue
                    val localHash = ensureProjectHash(localDb, localProj)
                    val remoteHash = ensureProjectHash(localDb, remoteObj)
                    if (localHash == remoteHash) continue
                    val baseHash = baselines[id]
                    val title = localProj.get("title")?.asString ?: id
                    val kind = localProj.get("kind")?.asString ?: "project"
                    when {
                        baseHash != null && localHash == baseHash ->
                            items.add(SyncCompareItem(kind, id, title, "远端有新修改", SyncCompareAction.PULL_REMOTE))
                        baseHash != null && remoteHash == baseHash ->
                            items.add(SyncCompareItem(kind, id, title, "本机有新修改", SyncCompareAction.PUSH_LOCAL))
                        else ->
                            items.add(SyncCompareItem(kind, id, title, "双端同时修改（建议保留两份）", SyncCompareAction.KEEP_BOTH, isConflict = true))
                    }
                }
            }

            if (config.syncDictionaries) {
                val nsDicts = store.ensureNamespace("dictionaries")
                val remoteDicts = listRemoteDictEntries(store, nsDicts)
                val localDicts = localDb.listDictionaries()
                    .map { it.asJsonObject }
                    .filter { (it.get("storageVersion")?.asInt ?: 0) >= 1 && dictPool.hasStandaloneDb(it.get("id")?.asString ?: "") }
                    .associateBy { it.get("id")?.asString ?: "" }
                for (did in localDicts.keys - remoteDicts.keys) {
                    val title = localDicts[did]?.get("title")?.asString ?: did
                    items.add(SyncCompareItem("dictionary", did, title, "仅本机有此词典", SyncCompareAction.PUSH_LOCAL))
                }
                for (did in remoteDicts.keys - localDicts.keys) {
                    items.add(SyncCompareItem("dictionary", did, did, "仅远端有此词典", SyncCompareAction.PULL_REMOTE))
                }
            }
        } catch (err: Throwable) {
            errors.add(err.message ?: err.toString())
        }
        return SyncDiffPreview(items, errors)
    }

    fun pushSingleDictionary(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        store: SyncAssetStore,
        dictId: String,
        onProgress: ((Long, Long) -> Unit)? = null
    ) {
        val nsDicts = store.ensureNamespace("dictionaries")
        val tmpZip = File(localDb.tmpDir, "sync_push_$dictId${DictPackageCodec.DICT_PKG_EXT}")
        try {
            val exported = DictPackageCodec.exportDictPackage(localDb, dictPool, blobReader, dictId, tmpZip)
            ContentHashUtil.putAssetWithManifest(
                store = store,
                namespaceId = nsDicts,
                name = "$dictId${DictPackageCodec.DICT_PKG_EXT}",
                file = exported.file,
                mtimeMs = System.currentTimeMillis(),
                onProgress = onProgress
            )
        } finally {
            tmpZip.delete()
        }
    }

    fun pullSingleDictionary(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        store: SyncAssetStore,
        dictId: String,
        onProgress: ((Long, Long) -> Unit)? = null
    ) {
        val nsDicts = store.ensureNamespace("dictionaries")
        val asset = store.findAsset(nsDicts, "$dictId${DictPackageCodec.DICT_PKG_EXT}")
            ?: store.findAsset(nsDicts, "$dictId${DictPackageCodec.LEGACY_DICT_PKG_EXT}")
            ?: error("远端未找到词典：$dictId")
        val tmpZip = File(localDb.tmpDir, "sync_pull_${asset.name}")
        try {
            ContentHashUtil.getAssetVerified(store, nsDicts, asset, tmpZip, localDb.tmpDir, onProgress)
            DictPackageCodec.importDictPackage(localDb, dictPool, blobReader, tmpZip, replaceDictId = dictId)
        } finally {
            tmpZip.delete()
        }
    }

    /**
     * Lists remote dictionary packages matching either `.yydict.zip` or legacy `.tedict.zip`.
     * When both exist for the same dictId, `.yydict.zip` takes precedence.
     */
    private fun listRemoteDictEntries(store: SyncAssetStore, nsDicts: String): Map<String, AssetEntry> {
        val result = linkedMapOf<String, AssetEntry>()
        for (entry in store.listChildren(nsDicts)) {
            if (entry.isFolder || ContentHashUtil.isManifestName(entry.name)) continue
            if (!DictPackageCodec.isDictPackageFilename(entry.name)) continue
            val did = DictPackageCodec.stripDictPackageExt(entry.name)
            val existing = result[did]
            if (existing == null || entry.name.endsWith(DictPackageCodec.DICT_PKG_EXT, ignoreCase = true)) {
                result[did] = entry
            }
        }
        return result
    }

    // ==================== Tombstones ====================

    private fun syncTombstones(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsState: String,
        ownDeviceId: String,
        report: SyncRunReport
    ): Map<Pair<String, String>, Long> {
        val ownName = "tombstones-$ownDeviceId.json"
        val mergedRemote = HashMap<Pair<String, String>, Long>()
        val entries = store.listChildren(nsState)
            .filter { !it.isFolder && it.name.startsWith("tombstones-") && it.name.endsWith(".json") && !ContentHashUtil.isManifestName(it.name) }

        for (e in entries) {
            if (e.name == ownName) continue
            val obj = runCatching { store.getJson(e.id) }.getOrNull() ?: continue
            val items = obj.getAsJsonArray("items") ?: continue
            for (el in items) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                val kind = o.get("kind")?.asString ?: continue
                val key = o.get("itemKey")?.asString ?: continue
                val at = o.get("deletedAt")?.asLong ?: continue
                val pair = kind to key
                val prev = mergedRemote[pair]
                if (prev == null || at > prev) mergedRemote[pair] = at
            }
        }

        // Apply remote tombstones to local DB if deletedAt > localAddedAt (guards re-added items!)
        for ((pair, deletedAt) in mergedRemote) {
            val (kind, itemKey) = pair
            if (kind == "project" || kind == "reference") {
                val row = localDb.getProjectSyncRow(itemKey) ?: continue
                val localAddedAt = row.second
                if (deletedAt > localAddedAt) {
                    localDb.deleteProject(itemKey)
                    localDb.recordTombstone(kind, itemKey, "remote", deletedAt)
                    report.tombstonesApplied++
                }
            }
        }

        // Publish own tombstones snapshot if non-empty
        val ownSnap = buildTombstonesSnapshot(localDb, ownDeviceId)
        if ((ownSnap.getAsJsonArray("items")?.size() ?: 0) > 0) {
            store.putJson(nsState, ownName, ownSnap)
        }
        return mergedRemote
    }

    // ==================== Projects & Covers ====================

    private fun syncProjects(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsProjects: String,
        nsCovers: String,
        scope: String,
        config: SyncConfig,
        remoteTombstones: Map<Pair<String, String>, Long>,
        overrides: Map<String, SyncCompareAction>,
        report: SyncRunReport,
        onProgress: (SyncProgress) -> Unit
    ) {
        val localTombstones = localDb.listTombstones().associate { (it.first to it.second) to it.third.first }
        val baselines = localDb.listProjectBaselines(scope)
        val remoteEntries = store.listChildren(nsProjects)
            .filter { !it.isFolder && it.name.endsWith(".json") && !ContentHashUtil.isManifestName(it.name) }
            .associateBy { it.name.removeSuffix(".json") }
        val localProjects = localDb.getAllProjectsFull(null).filter { proj ->
            val kind = proj.get("kind")?.asString ?: "project"
            (kind == "project" && config.syncProjects) || (kind == "reference" && config.syncReferences)
        }.associateBy { it.get("id")?.asString ?: "" }
        val remoteCovers = runCatching {
            store.listChildren(nsCovers).filter { !it.isFolder }.mapTo(hashSetOf()) { it.name }
        }.getOrDefault(hashSetOf())

        val allIds = (localProjects.keys + remoteEntries.keys).filter { it.isNotBlank() }.sorted()
        allIds.forEachIndexed { idx, id ->
            try {
                val localProj = localProjects[id]
                val remoteEntry = remoteEntries[id]
                val forcedAction = overrides[id]
                if (forcedAction == SyncCompareAction.SKIP) return@forEachIndexed

                if (localProj != null && remoteEntry == null) {
                    val kind = localProj.get("kind")?.asString ?: "project"
                    val localAddedAt = localDb.getProjectSyncRow(id)?.second ?: 0L
                    val tombAt = remoteTombstones[kind to id]
                    if (tombAt != null && tombAt > localAddedAt) return@forEachIndexed
                    onProgress(SyncProgress("projects", idx + 1, allIds.size, "上传：${localProj.get("title")?.asString ?: id}"))
                    uploadCoverIfNeeded(localDb, store, nsCovers, localProj, remoteCovers, report)
                    val hash = pushProjectJson(localDb, store, nsProjects, id, localProj)
                    localDb.setProjectBaseline(scope, id, hash)
                    if (kind == "reference") report.referencesPushed++ else report.projectsPushed++
                } else if (localProj == null && remoteEntry != null) {
                    val remoteObj = pullProjectJsonVerified(localDb, store, nsProjects, remoteEntry) ?: return@forEachIndexed
                    val kind = remoteObj.get("kind")?.asString ?: "project"
                    if ((kind == "project" && !config.syncProjects) || (kind == "reference" && !config.syncReferences)) {
                        return@forEachIndexed
                    }
                    val tombAt = localTombstones[kind to id]
                    val remoteUpdatedMs = parseIsoMs(remoteObj.get("updatedAt")?.asString)
                    if (tombAt != null && tombAt >= remoteUpdatedMs) return@forEachIndexed
                    onProgress(SyncProgress("projects", idx + 1, allIds.size, "拉取：${remoteObj.get("title")?.asString ?: id}"))
                    downloadCoverIfNeeded(localDb, store, nsCovers, remoteObj, remoteCovers, report)
                    val hash = ensureProjectHash(localDb, remoteObj)
                    remoteObj.addProperty("id", id)
                    saveProjectPreservingUpdatedAt(localDb, remoteObj, hash)
                    localDb.setProjectBaseline(scope, id, hash)
                    if (kind == "reference") report.referencesPulled++ else report.projectsPulled++
                } else if (localProj != null && remoteEntry != null) {
                    val remoteObj = pullProjectJsonVerified(localDb, store, nsProjects, remoteEntry) ?: return@forEachIndexed
                    val localHash = ensureProjectHash(localDb, localProj)
                    val remoteHash = ensureProjectHash(localDb, remoteObj)
                    val kind = localProj.get("kind")?.asString ?: "project"
                    if (localHash == remoteHash) {
                        // Even when project JSON hash matches, verify cover integrity in both directions
                        uploadCoverIfNeeded(localDb, store, nsCovers, localProj, remoteCovers, report)
                        downloadCoverIfNeeded(localDb, store, nsCovers, remoteObj, remoteCovers, report)
                        localDb.setProjectBaseline(scope, id, localHash)
                        return@forEachIndexed
                    }
                    val baseHash = baselines[id]
                    val action = forcedAction ?: when {
                        baseHash != null && localHash == baseHash -> SyncCompareAction.PULL_REMOTE
                        baseHash != null && remoteHash == baseHash -> SyncCompareAction.PUSH_LOCAL
                        else -> SyncCompareAction.KEEP_BOTH
                    }
                    when (action) {
                        SyncCompareAction.PUSH_LOCAL -> {
                            uploadCoverIfNeeded(localDb, store, nsCovers, localProj, remoteCovers, report)
                            val hash = pushProjectJson(localDb, store, nsProjects, id, localProj)
                            localDb.setProjectBaseline(scope, id, hash)
                            if (kind == "reference") report.referencesPushed++ else report.projectsPushed++
                        }
                        SyncCompareAction.PULL_REMOTE -> {
                            downloadCoverIfNeeded(localDb, store, nsCovers, remoteObj, remoteCovers, report)
                            remoteObj.addProperty("id", id)
                            saveProjectPreservingUpdatedAt(localDb, remoteObj, remoteHash)
                            localDb.setProjectBaseline(scope, id, remoteHash)
                            if (kind == "reference") report.referencesPulled++ else report.projectsPulled++
                        }
                        SyncCompareAction.KEEP_BOTH -> {
                            val localUpdated = localProj.get("updatedAt")?.asString.orEmpty()
                            val remoteUpdated = remoteObj.get("updatedAt")?.asString.orEmpty()
                            val origTitle = localProj.get("title")?.asString ?: id
                            val copyId = "${kind}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
                            val copyTitle = "$origTitle (同步冲突 · ${config.deviceName})"

                            if (localUpdated >= remoteUpdated) {
                                // Keep local as canonical, save remote as conflict copy
                                val remoteCopy = remoteObj.deepCopy().apply {
                                    addProperty("id", copyId)
                                    addProperty("title", copyTitle)
                                }
                                downloadCoverIfNeeded(localDb, store, nsCovers, remoteCopy, remoteCovers, report)
                                localDb.saveProject(remoteCopy)
                                uploadCoverIfNeeded(localDb, store, nsCovers, localProj, remoteCovers, report)
                                val hash = pushProjectJson(localDb, store, nsProjects, id, localProj)
                                localDb.setProjectBaseline(scope, id, hash)
                            } else {
                                // Save local as conflict copy, adopt remote as canonical
                                val localCopy = localProj.deepCopy().apply {
                                    addProperty("id", copyId)
                                    addProperty("title", copyTitle)
                                }
                                localDb.saveProject(localCopy)
                                downloadCoverIfNeeded(localDb, store, nsCovers, remoteObj, remoteCovers, report)
                                remoteObj.addProperty("id", id)
                                saveProjectPreservingUpdatedAt(localDb, remoteObj, remoteHash)
                                localDb.setProjectBaseline(scope, id, remoteHash)
                            }
                            report.conflicts.add(SyncConflictInfo(id, origTitle, copyId, copyTitle))
                            if (kind == "reference") report.referencesPulled++ else report.projectsPulled++
                        }
                        SyncCompareAction.SKIP -> Unit
                    }
                }
            } catch (err: Throwable) {
                report.errors.add("项目 $id 同步失败：${err.message}")
            }
        }
    }

    private fun pushProjectJson(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsProjects: String,
        projectId: String,
        proj: JsonObject
    ): String {
        val hash = ensureProjectHash(localDb, proj)
        proj.addProperty("contentHash", hash)
        val tmpFile = File(localDb.tmpDir, "sync_proj_${UUID.randomUUID().toString().take(8)}.json")
        try {
            tmpFile.writeText(proj.toString(), Charsets.UTF_8)
            ContentHashUtil.putAssetWithManifest(store, nsProjects, "$projectId.json", tmpFile, System.currentTimeMillis())
        } finally {
            tmpFile.delete()
        }
        return hash
    }

    private fun pullProjectJsonVerified(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsProjects: String,
        entry: AssetEntry
    ): JsonObject? {
        val tmpFile = File(localDb.tmpDir, "sync_proj_in_${UUID.randomUUID().toString().take(8)}.json")
        return try {
            ContentHashUtil.getAssetVerified(store, nsProjects, entry, tmpFile, localDb.tmpDir)
            JsonParser.parseString(tmpFile.readText(Charsets.UTF_8)).asJsonObject
        } finally {
            tmpFile.delete()
        }
    }

    private fun ensureProjectHash(localDb: LocalDb, proj: JsonObject): String {
        val existing = proj.get("contentHash")?.takeIf { !it.isJsonNull }?.asString.orEmpty()
        if (existing.length == 64) return existing
        val kind = proj.get("kind")?.asString ?: "project"
        return localDb.computeProjectContentHash(
            kind = kind,
            title = proj.get("title")?.asString ?: "",
            translatedTitle = proj.get("translatedTitle")?.asString ?: "",
            artist = proj.get("artist")?.asString ?: "",
            vocalist = proj.get("vocalist")?.asString ?: "",
            album = proj.get("album")?.asString ?: "",
            coverUrl = proj.get("coverUrl")?.asString ?: "",
            youtubeUrl = proj.get("youtubeUrl")?.asString ?: "",
            sourceUrlsJson = (proj.get("sourceUrls")?.takeIf { it.isJsonObject } ?: JsonObject()).toString(),
            blocksJson = (proj.get("blocks")?.takeIf { it.isJsonArray } ?: JsonArray()).toString(),
            tagsJson = (proj.get("tags")?.takeIf { it.isJsonArray } ?: JsonArray()).toString()
        )
    }

    private fun saveProjectPreservingUpdatedAt(localDb: LocalDb, proj: JsonObject, hash: String) {
        val saved = localDb.saveProject(proj)
        val remoteUpdated = proj.get("updatedAt")?.takeIf { !it.isJsonNull && it.asString.isNotBlank() }?.asString
        if (remoteUpdated != null) {
            localDb.withDb { d ->
                d.exec(
                    "UPDATE projects SET updated_at = ?, content_hash = ? WHERE id = ?",
                    listOf(remoteUpdated, hash, saved.get("id").asString)
                )
            }
        }
    }

    private fun uploadCoverIfNeeded(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsCovers: String,
        proj: JsonObject,
        remoteCovers: MutableSet<String>,
        report: SyncRunReport
    ) {
        val url = proj.get("coverUrl")?.asString ?: return
        if (!url.startsWith("/covers/")) return
        val rel = url.removePrefix("/covers/").trimStart('/')
        if (rel.isBlank() || rel.contains("..") || rel.contains('/') || rel in remoteCovers) return
        val f = File(localDb.coversDir, rel)
        if (!f.exists() || !f.isFile || f.length() < 200L) return
        runCatching {
            store.putAsset(nsCovers, rel, f)
            remoteCovers.add(rel)
            report.coversTransferred++
        }
    }

    private fun downloadCoverIfNeeded(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsCovers: String,
        proj: JsonObject,
        remoteCovers: Set<String>,
        report: SyncRunReport
    ) {
        val url = proj.get("coverUrl")?.asString ?: return
        if (!url.startsWith("/covers/")) return
        val rel = url.removePrefix("/covers/").trimStart('/')
        if (rel.isBlank() || rel.contains("..") || rel.contains('/')) return
        val dst = File(localDb.coversDir, rel)
        if (dst.exists() && dst.isFile && dst.length() >= 200L) return
        if (rel !in remoteCovers) return
        val entry = store.findAsset(nsCovers, rel) ?: return
        runCatching {
            val tmp = File(localDb.tmpDir, "cover_${UUID.randomUUID().toString().take(8)}.tmp")
            try {
                store.getAsset(entry.id, tmp)
                if (tmp.exists() && tmp.length() >= 200L) {
                    dst.parentFile?.mkdirs()
                    DictPackageCodec.replaceFileAtomically(tmp, dst)
                    report.coversTransferred++
                }
            } finally {
                tmp.delete()
            }
        }
    }

    // ==================== Per-Device State Snapshots ====================

    fun buildSettingsSnapshot(localDb: LocalDb, deviceId: String): JsonObject {
        val rawMap = localDb.getRawSettingsMap()
        val tsMap = localDb.getSettingsTimestamps()
        val entries = JsonObject()
        for ((k, v) in rawMap) {
            if (BackupTableRules.isSensitiveKey(k) || BackupTableRules.isDeviceLocalSettingsKey(k)) continue
            val sanitizedVal = if (k == "aiProviders") BackupTableRules.redactAiProvidersJson(v) else v
            entries.add(k, JsonObject().apply {
                addProperty("value", sanitizedVal)
                addProperty("updatedAt", tsMap[k] ?: 0L)
            })
        }
        val dictPrefs = JsonArray()
        for (el in localDb.listDictionaries()) {
            val o = el.asJsonObject
            dictPrefs.add(JsonObject().apply {
                addProperty("id", o.get("id")?.asString ?: "")
                addProperty("enabled", o.get("enabled")?.asBoolean ?: true)
                addProperty("priority", o.get("priority")?.asInt ?: 50)
            })
        }
        return JsonObject().apply {
            addProperty("deviceId", deviceId)
            add("entries", entries)
            add("dictPrefs", dictPrefs)
        }
    }

    fun buildVocabSnapshot(localDb: LocalDb, deviceId: String): JsonObject {
        return JsonObject().apply {
            addProperty("deviceId", deviceId)
            add("savedVocab", localDb.listSavedVocab(1000))
            val hArr = JsonArray()
            localDb.withDb { d ->
                d.query("SELECT term, updated_at FROM dict_history") { c ->
                    hArr.add(JsonObject().apply {
                        addProperty("term", c.getString(0) ?: "")
                        addProperty("updatedAt", c.getString(1) ?: "")
                    })
                    Unit
                }
            }
            add("history", hArr)
        }
    }

    fun buildPositionsSnapshot(localDb: LocalDb, deviceId: String): JsonObject {
        val arr = JsonArray()
        localDb.listAllEditorPositions().forEach { arr.add(it) }
        return JsonObject().apply {
            addProperty("deviceId", deviceId)
            add("positions", arr)
        }
    }

    fun buildTombstonesSnapshot(localDb: LocalDb, deviceId: String): JsonObject {
        val arr = JsonArray()
        for ((kind, key, pair) in localDb.listTombstones()) {
            arr.add(JsonObject().apply {
                addProperty("kind", kind)
                addProperty("itemKey", key)
                addProperty("deletedAt", pair.first)
                addProperty("deviceId", pair.second)
            })
        }
        return JsonObject().apply {
            addProperty("deviceId", deviceId)
            add("items", arr)
        }
    }

    private fun syncSettings(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsState: String,
        ownDeviceId: String,
        report: SyncRunReport
    ) {
        val ownName = "settings-$ownDeviceId.json"
        val peers = store.listChildren(nsState)
            .filter { !it.isFolder && it.name.startsWith("settings-") && it.name.endsWith(".json") && !ContentHashUtil.isManifestName(it.name) }
        var ownPrev: JsonObject? = null
        val localTs = localDb.getSettingsTimestamps().toMutableMap()
        val localRaw = localDb.getRawSettingsMap()

        for (p in peers) {
            val obj = runCatching { store.getJson(p.id) }.getOrNull() ?: continue
            if (p.name == ownName) {
                ownPrev = obj
                continue
            }
            val entries = obj.getAsJsonObject("entries") ?: continue
            for ((k, el) in entries.entrySet()) {
                if (BackupTableRules.isSensitiveKey(k) || BackupTableRules.isDeviceLocalSettingsKey(k)) continue
                if (!el.isJsonObject) continue
                val eo = el.asJsonObject
                val inVal = eo.get("value")?.asString ?: continue
                val inTs = eo.get("updatedAt")?.asLong ?: 0L
                val curTs = localTs[k] ?: 0L
                if (inTs > curTs) {
                    val finalVal = if (k == "aiProviders") {
                        mergeAiProvidersKeepLocalKeys(localRaw[k], inVal)
                    } else inVal
                    localDb.setSettingWithTimestamp(k, finalVal, inTs)
                    localTs[k] = inTs
                    report.settingsApplied++
                }
            }
        }

        val ownNow = buildSettingsSnapshot(localDb, ownDeviceId)
        if (ownPrev == null || ownPrev.toString() != ownNow.toString()) {
            store.putJson(nsState, ownName, ownNow)
        }
    }

    private fun syncVocabAndHistory(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsState: String,
        ownDeviceId: String,
        report: SyncRunReport
    ) {
        val ownName = "vocab-$ownDeviceId.json"
        val peers = store.listChildren(nsState)
            .filter { !it.isFolder && it.name.startsWith("vocab-") && it.name.endsWith(".json") && !ContentHashUtil.isManifestName(it.name) }
        var ownPrev: JsonObject? = null
        for (p in peers) {
            val obj = runCatching { store.getJson(p.id) }.getOrNull() ?: continue
            if (p.name == ownName) {
                ownPrev = obj
                continue
            }
            val vocabs = obj.getAsJsonArray("savedVocab")
            if (vocabs != null) {
                localDb.withDb { d ->
                    d.inTransaction {
                        for (el in vocabs) {
                            if (!el.isJsonObject) continue
                            val o = el.asJsonObject
                            val expr = o.get("expression")?.asString ?: continue
                            val rd = o.get("reading")?.asString ?: ""
                            val sum = o.get("summary")?.asString ?: ""
                            val at = o.get("savedAt")?.asString ?: ""
                            val curAt = d.query(
                                "SELECT saved_at FROM saved_vocab WHERE expression = ? AND reading = ? LIMIT 1",
                                listOf(expr, rd)
                            ) { it.getString(0) ?: "" }.firstOrNull()
                            if (curAt == null || at > curAt) {
                                d.exec(
                                    "INSERT OR REPLACE INTO saved_vocab (expression, reading, summary, saved_at) VALUES (?,?,?,?)",
                                    listOf(expr, rd, sum, at)
                                )
                                report.vocabMerged++
                            }
                        }
                    }
                }
            }
            val histories = obj.getAsJsonArray("history")
            if (histories != null) {
                localDb.withDb { d ->
                    d.inTransaction {
                        for (el in histories) {
                            if (!el.isJsonObject) continue
                            val o = el.asJsonObject
                            val term = o.get("term")?.asString ?: continue
                            val at = o.get("updatedAt")?.asString ?: ""
                            val curAt = d.query(
                                "SELECT updated_at FROM dict_history WHERE term = ? LIMIT 1",
                                listOf(term)
                            ) { it.getString(0) ?: "" }.firstOrNull()
                            if (curAt == null || at > curAt) {
                                d.exec(
                                    "INSERT OR REPLACE INTO dict_history (term, updated_at) VALUES (?,?)",
                                    listOf(term, at)
                                )
                            }
                        }
                    }
                }
            }
        }
        val ownNow = buildVocabSnapshot(localDb, ownDeviceId)
        if (ownPrev == null || ownPrev.toString() != ownNow.toString()) {
            store.putJson(nsState, ownName, ownNow)
        }
    }

    private fun syncPositions(
        localDb: LocalDb,
        store: SyncAssetStore,
        nsState: String,
        ownDeviceId: String
    ) {
        val ownName = "positions-$ownDeviceId.json"
        val peers = store.listChildren(nsState)
            .filter { !it.isFolder && it.name.startsWith("positions-") && it.name.endsWith(".json") && !ContentHashUtil.isManifestName(it.name) }
        var ownPrev: JsonObject? = null
        for (p in peers) {
            val obj = runCatching { store.getJson(p.id) }.getOrNull() ?: continue
            if (p.name == ownName) {
                ownPrev = obj
                continue
            }
            val positions = obj.getAsJsonArray("positions") ?: continue
            localDb.withDb { d ->
                d.inTransaction {
                    for (el in positions) {
                        if (!el.isJsonObject) continue
                        val o = el.asJsonObject
                        val pid = o.get("projectId")?.asString ?: continue
                        if (d.query("SELECT 1 FROM projects WHERE id = ? LIMIT 1", listOf(pid)) { 1 }.isEmpty()) continue
                        val inAt = o.get("updatedAt")?.asString ?: ""
                        val curAt = d.query(
                            "SELECT updated_at FROM editor_positions WHERE project_id = ? LIMIT 1",
                            listOf(pid)
                        ) { it.getString(0) ?: "" }.firstOrNull()
                        if (curAt == null || inAt > curAt) {
                            d.exec(
                                "INSERT OR REPLACE INTO editor_positions (project_id, last_line_id, block_index, scroll_offset, updated_at) VALUES (?,?,?,?,?)",
                                listOf(
                                    pid,
                                    o.get("lastLineId")?.asString ?: "",
                                    o.get("blockIndex")?.asInt ?: 0,
                                    o.get("scrollOffset")?.asInt ?: 0,
                                    inAt
                                )
                            )
                        }
                    }
                }
            }
        }
        val ownNow = buildPositionsSnapshot(localDb, ownDeviceId)
        if (ownPrev == null || ownPrev.toString() != ownNow.toString()) {
            store.putJson(nsState, ownName, ownNow)
        }
    }

    // ==================== Dictionaries ====================

    private fun syncDictionaries(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        blobReader: FushiBlobReader,
        store: SyncAssetStore,
        nsDicts: String,
        remoteTombstones: Map<Pair<String, String>, Long>,
        report: SyncRunReport,
        onProgress: (SyncProgress) -> Unit
    ) {
        val remoteEntries = listRemoteDictEntries(store, nsDicts)
        val localDicts = localDb.listDictionaries().map { it.asJsonObject }
        val localHealthyIds = localDicts
            .filter { (it.get("storageVersion")?.asInt ?: 0) >= 1 && dictPool.hasStandaloneDb(it.get("id")?.asString ?: "") }
            .mapTo(hashSetOf()) { it.get("id").asString }

        // Push local-only healthy standalone dicts
        for (d in localDicts) {
            val did = d.get("id")?.asString ?: continue
            if (did == LocalDb.LEGACY_BUILTIN_DICT_ID || d.get("format")?.asString == "builtin") continue
            if (did !in localHealthyIds || did in remoteEntries) continue
            if (remoteTombstones.containsKey("dictionary" to did)) continue
            val title = d.get("title")?.asString ?: did
            try {
                onProgress(SyncProgress("dictionaries", 0, 0, "上传词典：$title"))
                pushSingleDictionary(localDb, dictPool, blobReader, store, did)
                report.dictsPushed++
            } catch (err: Throwable) {
                report.errors.add("词典「$title」上传失败：${err.message}")
            }
        }

        // Pull remote-only or missing-file dicts
        for ((did, entry) in remoteEntries) {
            if (did == LocalDb.LEGACY_BUILTIN_DICT_ID) continue
            if (did in localHealthyIds) continue
            try {
                onProgress(SyncProgress("dictionaries", 0, 0, "拉取词典：$did"))
                pullSingleDictionary(localDb, dictPool, blobReader, store, did)
                report.dictsPulled++
            } catch (err: Throwable) {
                report.errors.add("词典「$did」拉取失败：${err.message}")
            }
        }
    }

    private fun mergeAiProvidersKeepLocalKeys(localRaw: String?, incomingRaw: String): String {
        return try {
            val incomingArr = JsonParser.parseString(incomingRaw).asJsonArray
            val localKeyById = mutableMapOf<String, String>()
            if (!localRaw.isNullOrBlank()) {
                val localArr = JsonParser.parseString(localRaw).asJsonArray
                for (el in localArr) {
                    if (!el.isJsonObject) continue
                    val o = el.asJsonObject
                    val id = o.get("id")?.asString ?: continue
                    val key = o.get("apiKey")?.takeIf { !it.isJsonNull }?.asString ?: ""
                    if (key.isNotBlank()) localKeyById[id] = key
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

    private fun parseIsoMs(iso: String?): Long =
        if (iso.isNullOrBlank()) 0L else runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)
}
