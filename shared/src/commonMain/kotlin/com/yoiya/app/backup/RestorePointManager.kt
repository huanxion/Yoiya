package com.yoiya.app.backup

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictPackageCodec
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

object RestorePointManager {
    const val MAX_POINTS = 12
    const val MAX_TOTAL_BYTES = 200L * 1024L * 1024L
    const val AUTO_BACKUP_ENABLED_KEY = "auto_backup_enabled"
    const val AUTO_BACKUP_INTERVAL_HOURS_KEY = "auto_backup_interval_hours"

    private const val META_FILENAME = "meta.json"
    private const val DB_FILENAME = "yoiya.db"
    private const val LEGACY_DB_FILENAME = "transeasy.db"

    private fun resolvePointDbFile(dir: File): File? {
        val current = File(dir, DB_FILENAME)
        if (current.exists() && current.length() > 0L) return current
        val legacy = File(dir, LEGACY_DB_FILENAME)
        if (legacy.exists() && legacy.length() > 0L) return legacy
        return null
    }
    private val TS_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS").withZone(ZoneOffset.UTC)
    private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9._-]+$")

    fun createRestorePoint(
        localDb: LocalDb,
        kind: String,
        note: String = ""
    ): RestorePointInfo {
        val safeKind = kind.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "manual" }
        val root = localDb.restorePointsDir.apply { mkdirs() }
        val nowMs = System.currentTimeMillis()
        val nowIso = Instant.ofEpochMilli(nowMs).toString()
        var pointId = "${TS_FMT.format(Instant.ofEpochMilli(nowMs))}-$safeKind"
        if (File(root, pointId).exists()) {
            pointId = "$pointId-${UUID.randomUUID().toString().take(4)}"
        }

        val tmpDir = File(root, "$pointId.tmp")
        if (tmpDir.exists()) tmpDir.deleteRecursively()
        tmpDir.mkdirs()

        try {
            val snapFile = File(tmpDir, DB_FILENAME)
            localDb.exportCleanSnapshot(snapFile)

            val (projCount, refCount, dictCount, schemaVer) = localDb.withDb { d ->
                val pc = d.query("SELECT COUNT(*) FROM projects WHERE kind = 'project'") { it.getInt(0) }.firstOrNull() ?: 0
                val rc = d.query("SELECT COUNT(*) FROM projects WHERE kind = 'reference'") { it.getInt(0) }.firstOrNull() ?: 0
                val dc = d.query("SELECT COUNT(*) FROM dictionaries") { it.getInt(0) }.firstOrNull() ?: 0
                val sv = try {
                    d.query("PRAGMA user_version") { it.getInt(0) }.firstOrNull() ?: CURRENT_BACKUP_SCHEMA_VERSION
                } catch (_: Throwable) {
                    CURRENT_BACKUP_SCHEMA_VERSION
                }
                intArrayOf(pc, rc, dc, sv)
            }.let { arr -> listOf(arr[0], arr[1], arr[2], arr[3]) }

            val sizeBytes = snapFile.length()
            val metaObj = JsonObject().apply {
                addProperty("id", pointId)
                addProperty("kind", safeKind)
                addProperty("createdAt", nowIso)
                addProperty("createdAtMs", nowMs)
                addProperty("schemaVersion", schemaVer)
                addProperty("sizeBytes", sizeBytes)
                addProperty("projectCount", projCount)
                addProperty("referenceCount", refCount)
                addProperty("dictCount", dictCount)
                if (note.isNotBlank()) addProperty("note", note)
            }
            File(tmpDir, META_FILENAME).writeText(metaObj.toString(), Charsets.UTF_8)

            val finalDir = File(root, pointId)
            DictPackageCodec.swapDirectoryAtomically(tmpDir, finalDir)

            val info = RestorePointInfo(
                id = pointId,
                kind = safeKind,
                createdAt = nowIso,
                createdAtMs = nowMs,
                schemaVersion = schemaVer,
                sizeBytes = sizeBytes,
                projectCount = projCount,
                referenceCount = refCount,
                dictCount = dictCount,
                note = note
            )
            pruneRestorePoints(localDb)
            return info
        } catch (err: Throwable) {
            try {
                tmpDir.deleteRecursively()
            } catch (_: Throwable) {
            }
            throw err
        }
    }

    fun listRestorePoints(localDb: LocalDb): List<RestorePointInfo> {
        val root = localDb.restorePointsDir
        if (!root.exists() || !root.isDirectory) return emptyList()
        val children = root.listFiles() ?: return emptyList()
        val out = mutableListOf<RestorePointInfo>()
        for (dir in children) {
            if (!dir.isDirectory || dir.name.endsWith(".tmp")) continue
            val metaFile = File(dir, META_FILENAME)
            val dbFile = resolvePointDbFile(dir) ?: continue
            if (!metaFile.exists()) continue
            try {
                val obj = JsonParser.parseString(metaFile.readText(Charsets.UTF_8)).asJsonObject
                out.add(
                    RestorePointInfo(
                        id = obj.get("id")?.asString ?: dir.name,
                        kind = obj.get("kind")?.asString ?: "manual",
                        createdAt = obj.get("createdAt")?.asString ?: "",
                        createdAtMs = obj.get("createdAtMs")?.asLong ?: dir.lastModified(),
                        schemaVersion = obj.get("schemaVersion")?.asInt ?: CURRENT_BACKUP_SCHEMA_VERSION,
                        sizeBytes = obj.get("sizeBytes")?.asLong ?: dbFile.length(),
                        projectCount = obj.get("projectCount")?.asInt ?: 0,
                        referenceCount = obj.get("referenceCount")?.asInt ?: 0,
                        dictCount = obj.get("dictCount")?.asInt ?: 0,
                        note = obj.get("note")?.takeIf { !it.isJsonNull }?.asString ?: ""
                    )
                )
            } catch (_: Throwable) {
            }
        }
        return out.sortedByDescending { it.createdAtMs }
    }

    fun deleteRestorePoint(localDb: LocalDb, pointId: String): Boolean {
        if (!isValidPointId(pointId)) return false
        val dir = File(localDb.restorePointsDir, pointId)
        if (!dir.exists() || !dir.isDirectory) return false
        return dir.deleteRecursively()
    }

    fun rollbackToRestorePoint(localDb: LocalDb, pointId: String): RestorePointInfo {
        if (!isValidPointId(pointId)) {
            throw IllegalArgumentException("无效的还原点 ID：$pointId")
        }
        val pointDir = File(localDb.restorePointsDir, pointId)
        val pointDb = resolvePointDbFile(pointDir)
        if (!pointDir.isDirectory || pointDb == null) {
            throw IllegalArgumentException("还原点不存在或已损坏：$pointId")
        }

        // 1. Always capture a safety pre_rollback snapshot before touching live DB
        val preRollback = createRestorePoint(localDb, "pre_rollback", "回滚到 $pointId 前自动快照")

        // 2. Preserve device-local KV (sync creds, device_id, auto-backup prefs) in sidecar
        BackupRestoreService.captureDeviceLocalSidecar(localDb)

        // 3. Close live DB, clean WAL/SHM, atomically copy snapshot into place
        val tmpCopy = File(localDb.tmpDir, "rollback_${UUID.randomUUID().toString().take(8)}.db")
        try {
            FileInputStream(pointDb).use { inp ->
                FileOutputStream(tmpCopy).use { out ->
                    inp.copyTo(out)
                }
            }
            localDb.reopen()
            File("${localDb.dbFile.absolutePath}-wal").takeIf { it.exists() }?.delete()
            File("${localDb.dbFile.absolutePath}-shm").takeIf { it.exists() }?.delete()
            DictPackageCodec.replaceFileAtomically(tmpCopy, localDb.dbFile)
        } catch (err: Throwable) {
            tmpCopy.delete()
            throw err
        }

        // 4. Replay sidecar so device_kv is 100% preserved
        BackupRestoreService.recoverPendingRestore(localDb)
        return preRollback
    }

    fun maybeCreateScheduledRestorePoint(localDb: LocalDb): RestorePointInfo? {
        val enabledRaw = localDb.getDeviceKv(AUTO_BACKUP_ENABLED_KEY)?.trim()?.lowercase()
        val enabled = when (enabledRaw) {
            "false", "\"false\"", "0" -> false
            else -> true
        }
        if (!enabled) return null

        val intervalHours = localDb.getDeviceKv(AUTO_BACKUP_INTERVAL_HOURS_KEY)
            ?.trim()?.trim('"')?.toLongOrNull()?.coerceIn(1L, 720L) ?: 24L
        val intervalMs = intervalHours * 3600_000L

        val hasProjects = localDb.withDb { d ->
            d.query("SELECT 1 FROM projects LIMIT 1") { 1 }.isNotEmpty()
        }
        if (!hasProjects) return null

        val lastScheduled = listRestorePoints(localDb).firstOrNull { it.kind == "scheduled" }
        val nowMs = System.currentTimeMillis()
        if (lastScheduled != null && (nowMs - lastScheduled.createdAtMs) < intervalMs) {
            return null
        }
        return createRestorePoint(localDb, "scheduled", "定时自动快照")
    }

    fun pruneRestorePoints(localDb: LocalDb) {
        val root = localDb.restorePointsDir
        if (!root.exists() || !root.isDirectory) return
        val nowMs = System.currentTimeMillis()
        // Delete stale incomplete *.tmp dirs older than 10 minutes
        root.listFiles()?.forEach { f ->
            if (f.isDirectory && f.name.endsWith(".tmp") && (nowMs - f.lastModified()) > 600_000L) {
                try {
                    f.deleteRecursively()
                } catch (_: Throwable) {
                }
            }
        }

        val all = listRestorePoints(localDb)
        if (all.isEmpty()) return

        // Always try to protect newest 2 pre_restore / pre_upgrade safety points
        val protectedIds = all
            .filter { it.kind == "pre_restore" || it.kind == "pre_upgrade" || it.kind == "pre_rollback" }
            .take(2)
            .mapTo(hashSetOf()) { it.id }

        val kept = mutableListOf<RestorePointInfo>()
        var totalBytes = 0L
        for (pt in all) {
            val isProtected = pt.id in protectedIds
            val withinCount = kept.size < MAX_POINTS
            val withinBytes = (totalBytes + pt.sizeBytes) <= MAX_TOTAL_BYTES
            if (isProtected || (withinCount && withinBytes)) {
                kept.add(pt)
                totalBytes += pt.sizeBytes
            } else {
                try {
                    File(root, pt.id).deleteRecursively()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun isValidPointId(pointId: String): Boolean =
        pointId.isNotBlank() && !pointId.contains("..") && VALID_ID_REGEX.matches(pointId)
}
