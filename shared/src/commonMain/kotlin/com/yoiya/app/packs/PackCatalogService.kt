package com.yoiya.app.packs

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictionaryService
import com.yoiya.app.model.AppDisplayName
import com.yoiya.app.sync.SyncAssetStore
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object PackCatalogService {
    private val defaultHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun loadMergedCatalog(
        localDb: LocalDb,
        dictPool: DictDatabasePool,
        dictService: DictionaryService,
        activeStore: SyncAssetStore? = null,
        githubMirror: String = "",
        http: OkHttpClient = defaultHttp
    ): PackCatalog {
        val sourceCfg = PackSourceStore.load(localDb)
        val mergedItems = linkedMapOf<String, PackCatalogItem>()
        val mergedPresets = linkedMapOf<String, PackPreset>()
        val warnings = mutableListOf<String>()
        var catalogTitle = "${AppDisplayName.current()} 推荐资源包"
        var catalogDesc = ""
        var catalogAuthor = ""
        var catalogUpdated = ""

        // 1. Active sync backend packs/catalog.json (highest priority)
        if (activeStore != null) {
            try {
                val packsNs = activeStore.ensureNamespace("packs")
                val catEntry = activeStore.findAsset(packsNs, PACK_CATALOG_FILENAME)
                val catJson = catEntry?.let { activeStore.getJson(it.id) }
                if (catJson != null) {
                    val remote = PackCatalog.fromJson(catJson, originLabel = "同步源")
                    catalogTitle = remote.title
                    catalogDesc = remote.description
                    catalogAuthor = remote.author
                    catalogUpdated = remote.updatedAt
                    remote.items.forEach { item ->
                        val rel = item.url.trim().trimStart('/')
                        val remoteAssetPath = if (
                            rel.isNotBlank() &&
                            !rel.startsWith("http://", ignoreCase = true) &&
                            !rel.startsWith("https://", ignoreCase = true)
                        ) {
                            if (rel.startsWith("packs/")) rel else "packs/$rel"
                        } else {
                            item.assetPath
                        }
                        mergedItems.putIfAbsent(item.id, item.copy(assetPath = remoteAssetPath))
                    }
                    remote.presets.forEach { p -> mergedPresets.putIfAbsent(p.id, p) }
                }
            } catch (err: Throwable) {
                warnings.add("同步源目录读取失败：${err.message ?: err}")
            }
        }

        // 2. Custom subscribed HTTP/HTTPS catalog.json URLs
        for (rawUrl in sourceCfg.catalogUrls) {
            val cleanUrl = rawUrl.trim()
            if (cleanUrl.isBlank()) continue
            try {
                val reqUrl = if (githubMirror.isNotBlank() && cleanUrl.contains("github.com", ignoreCase = true)) {
                    "${githubMirror.trimEnd('/')}/$cleanUrl"
                } else cleanUrl
                val req = Request.Builder()
                    .url(reqUrl)
                    .header("User-Agent", "Yoiya/1.0")
                    .header("Accept", "application/json")
                    .build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) {
                        warnings.add("订阅源 HTTP ${res.code}：$cleanUrl")
                        return@use
                    }
                    val body = res.body?.string().orEmpty()
                    val obj = JsonParser.parseString(body).asJsonObject
                    val fallbackBase = cleanUrl.substringBeforeLast('/', "")
                    val sub = PackCatalog.fromJson(obj, fallbackBaseUrl = fallbackBase, originLabel = "订阅源")
                    sub.items.forEach { item -> mergedItems.putIfAbsent(item.id, item) }
                    sub.presets.forEach { p -> mergedPresets.putIfAbsent(p.id, p) }
                }
            } catch (err: Throwable) {
                warnings.add("订阅源不可用 ($cleanUrl)：${err.message ?: err}")
            }
        }

        // 3. Built-in 26 open-source Yomitan dictionaries
        val builtinArr = dictService.getRecommendedPacksWithStatus()
        val starterIds = mutableListOf<String>()
        for (el in builtinArr) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            val id = o.strOrEmpty("id")
            if (id.isBlank()) continue
            val rec = o.get("recommended")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
            if (rec) starterIds.add(id)
            mergedItems.putIfAbsent(
                id,
                PackCatalogItem(
                    id = id,
                    kind = PackItemKind.DICTIONARY_PACK,
                    title = o.strOrEmpty("title"),
                    subtitle = o.strOrEmpty("subtitle"),
                    description = o.strOrEmpty("description"),
                    category = o.strOrEmpty("category"),
                    estimatedSize = o.strOrEmpty("estimatedSize"),
                    url = o.strOrEmpty("directUrl"),
                    format = "yomitan",
                    sourceId = id,
                    recommended = rec,
                    repo = o.strOrEmpty("repo"),
                    assetPattern = o.strOrEmpty("assetPattern"),
                    originLabel = "开源目录"
                )
            )
        }
        if (starterIds.isNotEmpty()) {
            mergedPresets.putIfAbsent(
                "open-vocaloid-starter",
                PackPreset(
                    id = "open-vocaloid-starter",
                    title = "开源术力口词典入门组合",
                    description = "精选日中核心、Wiktionary、Nico-Pixiv 百科、文型、音调与 JPDB 词频",
                    itemIds = starterIds
                )
            )
        }

        // 4. Enrich every item with real local installation / integrity state
        val refCount = localDb.withDb { d ->
            d.query("SELECT COUNT(*) FROM projects WHERE kind = 'reference'") { it.getInt(0) }.firstOrNull() ?: 0
        }
        val dictRows = localDb.listDictionaries().mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
        val enriched = mergedItems.values.map { item ->
            enrichItemStatus(item, sourceCfg, refCount, dictRows, dictPool)
        }

        return PackCatalog(
            formatVersion = PACK_CATALOG_FORMAT_VERSION,
            title = catalogTitle,
            description = catalogDesc,
            updatedAt = catalogUpdated,
            author = catalogAuthor,
            presets = mergedPresets.values.toList(),
            items = enriched,
            warnings = warnings
        )
    }

    private fun enrichItemStatus(
        item: PackCatalogItem,
        sourceCfg: PackSourceConfig,
        localRefCount: Int,
        dictRows: List<JsonObject>,
        dictPool: DictDatabasePool
    ): PackCatalogItem {
        val rec = sourceCfg.installedPacks[item.id]
        return when (item.kind) {
            PackItemKind.REFERENCE_PACK -> {
                if (rec != null && localRefCount > 0) {
                    item.copy(installed = true, installedRevision = rec.version, needsRepair = false)
                } else if (rec != null && localRefCount == 0) {
                    item.copy(installed = false, installedRevision = rec.version, needsRepair = true)
                } else {
                    item.copy(installed = false, needsRepair = false)
                }
            }
            PackItemKind.DICTIONARY_PACK -> {
                val candidates = setOfNotNull(
                    item.sourceId.takeIf { it.isNotBlank() },
                    item.id.takeIf { it.isNotBlank() }
                )
                val match = dictRows.firstOrNull { o ->
                    val sid = o.strOrEmpty("sourceId")
                    val did = o.strOrEmpty("id")
                    (sid.isNotBlank() && sid in candidates) || did in candidates
                }
                if (match != null) {
                    val did = match.strOrEmpty("id")
                    val rev = match.strOrEmpty("revision")
                    val storageVer = match.get("storageVersion")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                    val dbOk = if (storageVer >= 1) dictPool.hasStandaloneDb(did) else true
                    if (dbOk) {
                        item.copy(
                            installed = true,
                            installedDictId = did,
                            installedRevision = rev,
                            needsRepair = false
                        )
                    } else {
                        item.copy(
                            installed = false,
                            installedDictId = did,
                            installedRevision = rev,
                            needsRepair = true
                        )
                    }
                } else {
                    item.copy(installed = false, needsRepair = false)
                }
            }
        }
    }

    private fun JsonObject.strOrEmpty(key: String): String =
        get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asString }.getOrNull() } ?: ""
}
