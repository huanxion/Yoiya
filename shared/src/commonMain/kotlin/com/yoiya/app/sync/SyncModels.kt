package com.yoiya.app.sync

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import java.util.UUID

enum class SyncBackendType(val key: String, val label: String) {
    NONE("none", "关闭"),
    WEBDAV("webdav", "WebDAV"),
    S3("s3", "S3 / R2"),
    LAN("lan", "局域网互联");

    companion object {
        fun fromKey(key: String?): SyncBackendType =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: NONE
    }
}

data class PairedPeerInfo(
    val deviceId: String,
    val deviceName: String,
    val token: String,
    val pairedAt: String
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("deviceId", deviceId)
        addProperty("deviceName", deviceName)
        addProperty("token", token)
        addProperty("pairedAt", pairedAt)
    }

    companion object {
        fun fromJson(o: JsonObject): PairedPeerInfo = PairedPeerInfo(
            deviceId = o.get("deviceId")?.takeIf { !it.isJsonNull }?.asString ?: "",
            deviceName = o.get("deviceName")?.takeIf { !it.isJsonNull }?.asString ?: "",
            token = o.get("token")?.takeIf { !it.isJsonNull }?.asString ?: "",
            pairedAt = o.get("pairedAt")?.takeIf { !it.isJsonNull }?.asString ?: ""
        )
    }
}

data class SyncConfig(
    val deviceId: String = "",
    val deviceName: String = "",
    val backendType: SyncBackendType = SyncBackendType.NONE,
    val webdavUrl: String = "",
    val webdavUsername: String = "",
    val webdavPassword: String = "",
    val webdavRootPath: String = "yoiya-sync",
    val s3Endpoint: String = "",
    val s3Region: String = "auto",
    val s3Bucket: String = "",
    val s3AccessKey: String = "",
    val s3SecretKey: String = "",
    val s3Prefix: String = "yoiya-sync",
    val s3PathStyle: Boolean = true,
    val lanHostUrl: String = "",
    val lanAuthToken: String = "",
    val lanHostName: String = "",
    val lanServerEnabled: Boolean = false,
    val lanServerPort: Int = 3457,
    val pairedPeers: List<PairedPeerInfo> = emptyList(),
    val autoSyncEnabled: Boolean = false,
    val syncProjects: Boolean = true,
    val syncReferences: Boolean = true,
    val syncSettingsAndVocab: Boolean = true,
    val syncDictionaries: Boolean = false,
    val lastSyncAt: String = "",
    val lastSyncSummary: String = ""
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("deviceId", deviceId)
        addProperty("deviceName", deviceName)
        addProperty("backendType", backendType.key)
        addProperty("webdavUrl", webdavUrl)
        addProperty("webdavUsername", webdavUsername)
        addProperty("webdavPassword", webdavPassword)
        addProperty("webdavRootPath", webdavRootPath)
        addProperty("s3Endpoint", s3Endpoint)
        addProperty("s3Region", s3Region)
        addProperty("s3Bucket", s3Bucket)
        addProperty("s3AccessKey", s3AccessKey)
        addProperty("s3SecretKey", s3SecretKey)
        addProperty("s3Prefix", s3Prefix)
        addProperty("s3PathStyle", s3PathStyle)
        addProperty("lanHostUrl", lanHostUrl)
        addProperty("lanAuthToken", lanAuthToken)
        addProperty("lanHostName", lanHostName)
        addProperty("lanServerEnabled", lanServerEnabled)
        addProperty("lanServerPort", lanServerPort)
        add("pairedPeers", JsonArray().apply { pairedPeers.forEach { add(it.toJson()) } })
        addProperty("autoSyncEnabled", autoSyncEnabled)
        addProperty("syncProjects", syncProjects)
        addProperty("syncReferences", syncReferences)
        addProperty("syncSettingsAndVocab", syncSettingsAndVocab)
        addProperty("syncDictionaries", syncDictionaries)
        addProperty("lastSyncAt", lastSyncAt)
        addProperty("lastSyncSummary", lastSyncSummary)
    }

    companion object {
        fun fromJson(o: JsonObject): SyncConfig {
            val peers = o.getAsJsonArray("pairedPeers")
                ?.mapNotNull { if (it.isJsonObject) PairedPeerInfo.fromJson(it.asJsonObject) else null }
                .orEmpty()
            return SyncConfig(
                deviceId = o.str("deviceId"),
                deviceName = o.str("deviceName"),
                backendType = SyncBackendType.fromKey(o.str("backendType", "none")),
                webdavUrl = o.str("webdavUrl"),
                webdavUsername = o.str("webdavUsername"),
                webdavPassword = o.str("webdavPassword"),
                webdavRootPath = o.str("webdavRootPath", "yoiya-sync").ifBlank { "yoiya-sync" },
                s3Endpoint = o.str("s3Endpoint"),
                s3Region = o.str("s3Region", "auto").ifBlank { "auto" },
                s3Bucket = o.str("s3Bucket"),
                s3AccessKey = o.str("s3AccessKey"),
                s3SecretKey = o.str("s3SecretKey"),
                s3Prefix = o.str("s3Prefix", "yoiya-sync").ifBlank { "yoiya-sync" },
                s3PathStyle = o.bool("s3PathStyle", true),
                lanHostUrl = o.str("lanHostUrl"),
                lanAuthToken = o.str("lanAuthToken"),
                lanHostName = o.str("lanHostName"),
                lanServerEnabled = o.bool("lanServerEnabled", false),
                lanServerPort = o.int("lanServerPort", 3457).coerceIn(1024, 65535),
                pairedPeers = peers,
                autoSyncEnabled = o.bool("autoSyncEnabled", false),
                syncProjects = o.bool("syncProjects", true),
                syncReferences = o.bool("syncReferences", true),
                syncSettingsAndVocab = o.bool("syncSettingsAndVocab", true),
                syncDictionaries = o.bool("syncDictionaries", false),
                lastSyncAt = o.str("lastSyncAt"),
                lastSyncSummary = o.str("lastSyncSummary")
            )
        }

        private fun JsonObject.str(key: String, default: String = ""): String =
            get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asString }.getOrNull() } ?: default

        private fun JsonObject.bool(key: String, default: Boolean): Boolean =
            get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asBoolean }.getOrNull() } ?: default

        private fun JsonObject.int(key: String, default: Int): Int =
            get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asInt }.getOrNull() } ?: default
    }
}

object SyncConfigStore {
    const val KV_KEY = "sync_config"

    private fun defaultDeviceName(): String {
        val os = System.getProperty("os.name") ?: "Device"
        val lower = os.lowercase()
        return when {
            lower.contains("win") -> "Windows 桌面端"
            lower.contains("mac") -> "macOS 桌面端"
            lower.contains("linux") -> "Linux / Android"
            else -> "Yoiya 设备"
        }
    }

    fun load(localDb: LocalDb): SyncConfig {
        val raw = localDb.getDeviceKv(KV_KEY)
        val parsed = if (!raw.isNullOrBlank()) {
            runCatching { SyncConfig.fromJson(JsonParser.parseString(raw).asJsonObject) }.getOrNull()
        } else null
        if (parsed != null && parsed.deviceId.isNotBlank()) {
            return if (parsed.deviceName.isBlank()) {
                parsed.copy(deviceName = defaultDeviceName()).also { save(localDb, it) }
            } else parsed
        }
        val fresh = (parsed ?: SyncConfig()).copy(
            deviceId = parsed?.deviceId?.takeIf { it.isNotBlank() }
                ?: "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}",
            deviceName = parsed?.deviceName?.takeIf { it.isNotBlank() } ?: defaultDeviceName()
        )
        save(localDb, fresh)
        return fresh
    }

    fun save(localDb: LocalDb, config: SyncConfig) {
        localDb.setDeviceKv(KV_KEY, config.toJson().toString())
    }
}

data class AssetEntry(
    val id: String,
    val name: String,
    val isFolder: Boolean = false,
    val sizeBytes: Long? = null,
    val etag: String? = null
)

data class AssetManifest(
    val v: Int = 1,
    val md5: String,
    val size: Long,
    val mtime: Long
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("v", v)
        addProperty("md5", md5)
        addProperty("size", size)
        addProperty("mtime", mtime)
    }

    companion object {
        fun fromJson(o: JsonObject): AssetManifest? {
            val md5 = o.get("md5")?.takeIf { !it.isJsonNull }?.asString ?: return null
            val size = o.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: -1L
            val mtime = o.get("mtime")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
            return AssetManifest(
                v = o.get("v")?.takeIf { !it.isJsonNull }?.asInt ?: 1,
                md5 = md5,
                size = size,
                mtime = mtime
            )
        }
    }
}

data class SyncProgress(
    val phase: String,
    val current: Int,
    val total: Int,
    val message: String
)

data class SyncConflictInfo(
    val projectId: String,
    val title: String,
    val conflictCopyId: String,
    val conflictCopyTitle: String
)

data class SyncRunReport(
    var projectsPushed: Int = 0,
    var projectsPulled: Int = 0,
    var referencesPushed: Int = 0,
    var referencesPulled: Int = 0,
    var coversTransferred: Int = 0,
    var settingsApplied: Int = 0,
    var vocabMerged: Int = 0,
    var dictsPushed: Int = 0,
    var dictsPulled: Int = 0,
    var tombstonesApplied: Int = 0,
    val conflicts: MutableList<SyncConflictInfo> = mutableListOf(),
    val errors: MutableList<String> = mutableListOf()
) {
    val hasChanges: Boolean
        get() = projectsPushed + projectsPulled + referencesPushed + referencesPulled +
            settingsApplied + vocabMerged + dictsPushed + dictsPulled + tombstonesApplied > 0

    fun summaryLine(): String {
        val parts = mutableListOf<String>()
        if (projectsPushed > 0) parts.add("上传项目 $projectsPushed")
        if (projectsPulled > 0) parts.add("拉取项目 $projectsPulled")
        if (referencesPushed > 0) parts.add("上传参考 $referencesPushed")
        if (referencesPulled > 0) parts.add("拉取参考 $referencesPulled")
        if (dictsPushed > 0) parts.add("上传词典 $dictsPushed")
        if (dictsPulled > 0) parts.add("拉取词典 $dictsPulled")
        if (settingsApplied > 0) parts.add("设置 $settingsApplied")
        if (vocabMerged > 0) parts.add("生词 $vocabMerged")
        if (tombstonesApplied > 0) parts.add("删除同步 $tombstonesApplied")
        if (conflicts.isNotEmpty()) parts.add("冲突副本 ${conflicts.size}")
        if (errors.isNotEmpty()) parts.add("错误 ${errors.size}")
        return if (parts.isEmpty()) "已是最新，无需同步" else parts.joinToString(" · ")
    }
}

enum class SyncCompareAction(val label: String) {
    PUSH_LOCAL("推送本地"),
    PULL_REMOTE("拉取远端"),
    KEEP_BOTH("保留两份"),
    SKIP("跳过")
}

data class SyncCompareItem(
    val kind: String,
    val id: String,
    val title: String,
    val subtitle: String,
    val recommendedAction: SyncCompareAction,
    val isConflict: Boolean = false
)

data class SyncDiffPreview(
    val items: List<SyncCompareItem>,
    val errors: List<String> = emptyList()
)
