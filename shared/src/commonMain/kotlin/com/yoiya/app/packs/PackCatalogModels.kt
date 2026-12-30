package com.yoiya.app.packs

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.model.AppDisplayName
import java.io.File
import java.time.Instant

const val PACK_CATALOG_FILENAME = "catalog.json"
const val PACK_CATALOG_FORMAT_VERSION = 1

enum class PackItemKind(val key: String, val label: String) {
    REFERENCE_PACK("reference_pack", "参考歌词库"),
    DICTIONARY_PACK("dictionary_pack", "词典");

    companion object {
        fun fromKey(key: String?): PackItemKind = when (key?.lowercase()) {
            "reference_pack", "reference", "ref", "references" -> REFERENCE_PACK
            else -> DICTIONARY_PACK
        }
    }
}

data class PackPreset(
    val id: String,
    val title: String,
    val description: String = "",
    val itemIds: List<String> = emptyList()
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("title", title)
        if (description.isNotBlank()) addProperty("description", description)
        add("itemIds", JsonArray().apply { itemIds.forEach { add(it) } })
    }

    companion object {
        fun fromJson(o: JsonObject): PackPreset = PackPreset(
            id = o.str("id"),
            title = o.str("title"),
            description = o.str("description"),
            itemIds = o.getAsJsonArray("itemIds")
                ?.mapNotNull { if (!it.isJsonNull) it.asString else null }
                .orEmpty()
        )
    }
}

data class PackCatalogItem(
    val id: String,
    val kind: PackItemKind,
    val title: String,
    val subtitle: String = "",
    val description: String = "",
    val version: String = "",
    val category: String = "",
    val sizeBytes: Long = 0L,
    val estimatedSize: String = "",
    val md5: String = "",
    val url: String = "",
    val assetPath: String = "",
    val format: String = "",
    val sourceId: String = "",
    val contentHash: String = "",
    val recommended: Boolean = false,
    val repo: String = "",
    val assetPattern: String = "",
    val baseUrl: String = "",
    val originLabel: String = "",
    val installed: Boolean = false,
    val installedRevision: String = "",
    val installedDictId: String = "",
    val needsRepair: Boolean = false
) {
    fun resolvedDownloadUrl(githubMirror: String = ""): String {
        val raw = url.trim()
        if (raw.isEmpty()) return ""
        val abs = when {
            raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw
            baseUrl.isNotBlank() -> "${baseUrl.trimEnd('/')}/${raw.trimStart('/')}"
            else -> raw
        }
        return if (githubMirror.isNotBlank() && abs.contains("github.com", ignoreCase = true)) {
            "${githubMirror.trimEnd('/')}/$abs"
        } else abs
    }

    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("kind", kind.key)
        addProperty("title", title)
        if (subtitle.isNotBlank()) addProperty("subtitle", subtitle)
        if (description.isNotBlank()) addProperty("description", description)
        if (version.isNotBlank()) addProperty("version", version)
        if (category.isNotBlank()) addProperty("category", category)
        if (sizeBytes > 0L) addProperty("sizeBytes", sizeBytes)
        if (estimatedSize.isNotBlank()) addProperty("estimatedSize", estimatedSize)
        if (md5.isNotBlank()) addProperty("md5", md5)
        if (url.isNotBlank()) addProperty("url", url)
        if (assetPath.isNotBlank()) addProperty("assetPath", assetPath)
        if (format.isNotBlank()) addProperty("format", format)
        if (sourceId.isNotBlank()) addProperty("sourceId", sourceId)
        if (contentHash.isNotBlank()) addProperty("contentHash", contentHash)
        addProperty("recommended", recommended)
        if (repo.isNotBlank()) addProperty("repo", repo)
        if (assetPattern.isNotBlank()) addProperty("assetPattern", assetPattern)
    }

    companion object {
        fun fromJson(o: JsonObject, baseUrl: String = "", originLabel: String = ""): PackCatalogItem = PackCatalogItem(
            id = o.str("id"),
            kind = PackItemKind.fromKey(o.str("kind", "dictionary_pack")),
            title = o.str("title"),
            subtitle = o.str("subtitle"),
            description = o.str("description"),
            version = o.str("version"),
            category = o.str("category"),
            sizeBytes = o.long("sizeBytes", 0L),
            estimatedSize = o.str("estimatedSize"),
            md5 = o.str("md5"),
            url = o.str("url"),
            assetPath = o.str("assetPath"),
            format = o.str("format"),
            sourceId = o.str("sourceId"),
            contentHash = o.str("contentHash"),
            recommended = o.bool("recommended", false),
            repo = o.str("repo"),
            assetPattern = o.str("assetPattern"),
            baseUrl = baseUrl.ifBlank { o.str("baseUrl") },
            originLabel = originLabel
        )
    }
}

data class PackCatalog(
    val formatVersion: Int = PACK_CATALOG_FORMAT_VERSION,
    val title: String = "${AppDisplayName.current()} 推荐资源包",
    val description: String = "",
    val updatedAt: String = "",
    val author: String = "",
    val baseUrl: String = "",
    val presets: List<PackPreset> = emptyList(),
    val items: List<PackCatalogItem> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("formatVersion", formatVersion)
        addProperty("title", title)
        if (description.isNotBlank()) addProperty("description", description)
        addProperty("updatedAt", updatedAt.ifBlank { Instant.now().toString() })
        if (author.isNotBlank()) addProperty("author", author)
        if (baseUrl.isNotBlank()) addProperty("baseUrl", baseUrl)
        add("presets", JsonArray().apply { presets.forEach { add(it.toJson()) } })
        add("items", JsonArray().apply { items.forEach { add(it.toJson()) } })
    }

    companion object {
        fun fromJson(o: JsonObject, fallbackBaseUrl: String = "", originLabel: String = ""): PackCatalog {
            val base = o.str("baseUrl").ifBlank { fallbackBaseUrl }
            val presets = o.getAsJsonArray("presets")
                ?.mapNotNull { if (it.isJsonObject) PackPreset.fromJson(it.asJsonObject) else null }
                .orEmpty()
            val items = o.getAsJsonArray("items")
                ?.mapNotNull {
                    if (it.isJsonObject) PackCatalogItem.fromJson(it.asJsonObject, baseUrl = base, originLabel = originLabel)
                    else null
                }
                ?.filter { it.id.isNotBlank() }
                .orEmpty()
            return PackCatalog(
                formatVersion = o.int("formatVersion", PACK_CATALOG_FORMAT_VERSION),
                title = o.str("title", "${AppDisplayName.current()} 推荐资源包").ifBlank { "${AppDisplayName.current()} 推荐资源包" },
                description = o.str("description"),
                updatedAt = o.str("updatedAt"),
                author = o.str("author"),
                baseUrl = base,
                presets = presets,
                items = items
            )
        }
    }
}

data class InstalledPackRecord(
    val id: String,
    val version: String = "",
    val md5: String = "",
    val installedAt: String = "",
    val kind: String = ""
) {
    fun toJson(): JsonObject = JsonObject().apply {
        addProperty("id", id)
        if (version.isNotBlank()) addProperty("version", version)
        if (md5.isNotBlank()) addProperty("md5", md5)
        if (installedAt.isNotBlank()) addProperty("installedAt", installedAt)
        if (kind.isNotBlank()) addProperty("kind", kind)
    }

    companion object {
        fun fromJson(o: JsonObject): InstalledPackRecord = InstalledPackRecord(
            id = o.str("id"),
            version = o.str("version"),
            md5 = o.str("md5"),
            installedAt = o.str("installedAt"),
            kind = o.str("kind")
        )
    }
}

data class PackSourceConfig(
    val catalogUrls: List<String> = emptyList(),
    val authorModeUnlocked: Boolean = false,
    val installedPacks: Map<String, InstalledPackRecord> = emptyMap()
) {
    fun isAuthorEnvEnabled(): Boolean =
        runCatching { (System.getenv("YOIYA_PACK_AUTHOR") ?: System.getenv("TRANSEASY_PACK_AUTHOR")) == "1" }.getOrDefault(false)

    fun isAuthorModeActive(isDesktop: Boolean): Boolean =
        isDesktop && (authorModeUnlocked || isAuthorEnvEnabled())

    fun toJson(): JsonObject = JsonObject().apply {
        add("catalogUrls", JsonArray().apply { catalogUrls.filter { it.isNotBlank() }.forEach { add(it.trim()) } })
        addProperty("authorModeUnlocked", authorModeUnlocked)
        add("installedPacks", JsonObject().apply {
            installedPacks.forEach { (k, v) -> add(k, v.toJson()) }
        })
    }

    companion object {
        fun fromJson(o: JsonObject): PackSourceConfig {
            val urls = o.getAsJsonArray("catalogUrls")
                ?.mapNotNull { if (!it.isJsonNull) it.asString.trim() else null }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                .orEmpty()
            val installed = linkedMapOf<String, InstalledPackRecord>()
            o.getAsJsonObject("installedPacks")?.entrySet()?.forEach { (k, v) ->
                if (v.isJsonObject) installed[k] = InstalledPackRecord.fromJson(v.asJsonObject)
            }
            return PackSourceConfig(
                catalogUrls = urls,
                authorModeUnlocked = o.bool("authorModeUnlocked", false),
                installedPacks = installed
            )
        }
    }
}

object PackSourceStore {
    const val KV_KEY = "pack_sources"

    fun load(localDb: LocalDb): PackSourceConfig {
        val raw = localDb.getDeviceKv(KV_KEY)
        val parsed = if (!raw.isNullOrBlank()) {
            runCatching { PackSourceConfig.fromJson(JsonParser.parseString(raw).asJsonObject) }
                .getOrDefault(PackSourceConfig())
        } else {
            PackSourceConfig()
        }
        val envAuthor = runCatching { (System.getenv("YOIYA_PACK_AUTHOR") ?: System.getenv("TRANSEASY_PACK_AUTHOR")) == "1" }.getOrDefault(false)
        return if (envAuthor && !parsed.authorModeUnlocked) {
            parsed.copy(authorModeUnlocked = true)
        } else parsed
    }

    fun save(localDb: LocalDb, config: PackSourceConfig): PackSourceConfig {
        localDb.setDeviceKv(KV_KEY, config.toJson().toString())
        return config
    }

    fun unlockAuthorMode(localDb: LocalDb): PackSourceConfig {
        val cur = load(localDb)
        return if (cur.authorModeUnlocked) cur else save(localDb, cur.copy(authorModeUnlocked = true))
    }

    fun markPackInstalled(localDb: LocalDb, item: PackCatalogItem): PackSourceConfig {
        val cur = load(localDb)
        val rec = InstalledPackRecord(
            id = item.id,
            version = item.version,
            md5 = item.md5,
            installedAt = Instant.now().toString(),
            kind = item.kind.key
        )
        return save(localDb, cur.copy(installedPacks = cur.installedPacks + (item.id to rec)))
    }
}

data class PackInstallProgress(
    val itemId: String,
    val title: String,
    val phase: String,
    val progress: Int,
    val message: String
)

data class PackBuildOptions(
    val includeReferences: Boolean = true,
    val selectedDictIds: List<String> = emptyList(),
    val catalogTitle: String = "${AppDisplayName.current()} 推荐资源包",
    val catalogDescription: String = "",
    val catalogVersion: String = "1.0.0",
    val author: String = "",
    val presetTitle: String = "一键推荐组合",
    val baseUrl: String = "",
    val refPackId: String = "yy-reference-pack",
    val refPackTitle: String = "参考歌词库推荐包"
)

data class PackBuildResult(
    val outputDir: File,
    val catalogFile: File,
    val catalog: PackCatalog,
    val filesWritten: Int,
    val totalBytes: Long,
    val uploadedCount: Int = 0,
    val skippedCount: Int = 0
)

private fun JsonObject.str(key: String, default: String = ""): String =
    get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asString }.getOrNull() } ?: default

private fun JsonObject.bool(key: String, default: Boolean): Boolean =
    get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asBoolean }.getOrNull() } ?: default

private fun JsonObject.int(key: String, default: Int): Int =
    get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asInt }.getOrNull() } ?: default

private fun JsonObject.long(key: String, default: Long): Long =
    get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asLong }.getOrNull() } ?: default
