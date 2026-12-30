package com.yoiya.app.backup

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.io.File

const val CURRENT_BACKUP_FORMAT_VERSION = 1
const val CURRENT_BACKUP_SCHEMA_VERSION = 6
const val BACKUP_META_FILENAME = "backup_meta.json"
const val BACKUP_DB_FILENAME = "yoiya.db"
const val LEGACY_BACKUP_DB_FILENAME = "transeasy.db"
const val BACKUP_FILE_EXT = ".yybackup.zip"
const val LEGACY_BACKUP_FILE_EXT = ".tebackup.zip"

fun resolveBackupDbFile(dir: File): File? {
    val current = File(dir, BACKUP_DB_FILENAME)
    if (current.exists() && current.length() > 0L) return current
    val legacy = File(dir, LEGACY_BACKUP_DB_FILENAME)
    if (legacy.exists() && legacy.length() > 0L) return legacy
    return null
}

enum class BackupCategory(val key: String, val label: String) {
    PROJECTS("projects", "翻译项目"),
    REFERENCES("references", "参考歌词库"),
    VOCAB_PROGRESS("vocab_progress", "生词本、历史与编辑位置"),
    SETTINGS("settings", "应用设置"),
    DICTIONARIES("dictionaries", "已安装词典");

    companion object {
        fun fromKey(key: String): BackupCategory? = entries.firstOrNull { it.key == key }
    }
}

enum class RestoreMode { OVERWRITE, MERGE }

enum class MergeConflictPolicy { KEEP_NEWER, SKIP_EXISTING, KEEP_BOTH }

data class PackDescriptor(
    val id: String,
    val title: String,
    val version: String,
    val description: String = "",
    val author: String = ""
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("title", title)
        addProperty("version", version)
        if (description.isNotBlank()) addProperty("description", description)
        if (author.isNotBlank()) addProperty("author", author)
    }

    companion object {
        fun fromJson(o: JsonObject): PackDescriptor = PackDescriptor(
            id = o.get("id")?.takeIf { !it.isJsonNull }?.asString ?: "",
            title = o.get("title")?.takeIf { !it.isJsonNull }?.asString ?: "",
            version = o.get("version")?.takeIf { !it.isJsonNull }?.asString ?: "",
            description = o.get("description")?.takeIf { !it.isJsonNull }?.asString ?: "",
            author = o.get("author")?.takeIf { !it.isJsonNull }?.asString ?: ""
        )
    }
}

data class BackupExportOptions(
    val categories: Set<BackupCategory> = BackupCategory.entries.toSet(),
    val includeSecrets: Boolean = false,
    val selectedProjectIds: Set<String>? = null,
    val selectedDictIds: Set<String>? = null,
    val packDescriptor: PackDescriptor? = null
)

data class BackupMeta(
    val formatVersion: Int = CURRENT_BACKUP_FORMAT_VERSION,
    val schemaVersion: Int = CURRENT_BACKUP_SCHEMA_VERSION,
    val kind: String = "backup",
    val appVersion: String = "1.0",
    val createdAt: String,
    val categories: Set<String>,
    val includesSecrets: Boolean = false,
    val projectCount: Int = 0,
    val referenceCount: Int = 0,
    val coverCount: Int = 0,
    val vocabCount: Int = 0,
    val dictCount: Int = 0,
    val dictIds: List<String> = emptyList(),
    val packMeta: PackDescriptor? = null
) {
    fun isFromNewerApp(localSchemaVersion: Int = CURRENT_BACKUP_SCHEMA_VERSION): Boolean =
        formatVersion > CURRENT_BACKUP_FORMAT_VERSION || schemaVersion > localSchemaVersion

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("formatVersion", formatVersion)
        addProperty("schemaVersion", schemaVersion)
        addProperty("kind", kind)
        addProperty("appVersion", appVersion)
        addProperty("createdAt", createdAt)
        add("categories", JsonArray().apply { categories.sorted().forEach { add(it) } })
        addProperty("includesSecrets", includesSecrets)
        addProperty("projectCount", projectCount)
        addProperty("referenceCount", referenceCount)
        addProperty("coverCount", coverCount)
        addProperty("vocabCount", vocabCount)
        addProperty("dictCount", dictCount)
        add("dictIds", JsonArray().apply { dictIds.forEach { add(it) } })
        if (packMeta != null) add("packMeta", packMeta.toJson())
    }

    companion object {
        fun fromJson(o: JsonObject): BackupMeta {
            val cats = o.getAsJsonArray("categories")
                ?.mapNotNull { if (!it.isJsonNull) it.asString else null }
                ?.toSet()
                .orEmpty()
            val dIds = o.getAsJsonArray("dictIds")
                ?.mapNotNull { if (!it.isJsonNull) it.asString else null }
                .orEmpty()
            val pm = o.get("packMeta")?.takeIf { it.isJsonObject }?.let { PackDescriptor.fromJson(it.asJsonObject) }
            return BackupMeta(
                formatVersion = o.get("formatVersion")?.takeIf { !it.isJsonNull }?.asInt ?: 1,
                schemaVersion = o.get("schemaVersion")?.takeIf { !it.isJsonNull }?.asInt ?: 1,
                kind = o.get("kind")?.takeIf { !it.isJsonNull }?.asString ?: "backup",
                appVersion = o.get("appVersion")?.takeIf { !it.isJsonNull }?.asString ?: "",
                createdAt = o.get("createdAt")?.takeIf { !it.isJsonNull }?.asString ?: "",
                categories = cats,
                includesSecrets = o.get("includesSecrets")?.takeIf { !it.isJsonNull }?.asBoolean ?: false,
                projectCount = o.get("projectCount")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
                referenceCount = o.get("referenceCount")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
                coverCount = o.get("coverCount")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
                vocabCount = o.get("vocabCount")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
                dictCount = o.get("dictCount")?.takeIf { !it.isJsonNull }?.asInt ?: 0,
                dictIds = dIds,
                packMeta = pm
            )
        }
    }
}

data class BackupInspectResult(
    val meta: BackupMeta,
    val fileSizeBytes: Long,
    val isFromNewerApp: Boolean,
    val dictTitles: List<String>
)

data class BackupProgress(
    val phase: String,
    val progress: Int,
    val message: String
)

data class BackupExportResult(
    val file: File,
    val meta: BackupMeta,
    val sizeBytes: Long,
    val md5: String
)

data class RestoreResult(
    val mode: RestoreMode,
    val projectsImported: Int = 0,
    val projectsSkipped: Int = 0,
    val projectsConflictCopies: Int = 0,
    val referencesImported: Int = 0,
    val referencesSkipped: Int = 0,
    val coversCopied: Int = 0,
    val vocabMerged: Int = 0,
    val dictsImported: Int = 0,
    val dictsSkipped: Int = 0,
    val settingsRestored: Boolean = false,
    val preRestorePointId: String? = null
)

data class RestorePointInfo(
    val id: String,
    val kind: String,
    val createdAt: String,
    val createdAtMs: Long,
    val schemaVersion: Int,
    val sizeBytes: Long,
    val projectCount: Int,
    val referenceCount: Int,
    val dictCount: Int,
    val note: String = ""
)
