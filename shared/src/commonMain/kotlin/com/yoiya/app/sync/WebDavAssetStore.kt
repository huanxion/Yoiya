package com.yoiya.app.sync

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class WebDavAssetStore(
    rawBaseUrl: String,
    private val username: String,
    private val password: String,
    rootPath: String = "yoiya-sync",
    private val http: OkHttpClient = defaultClient()
) : SyncAssetStore {

    private val baseUrl = rawBaseUrl.trim().trimEnd('/')
    private val cleanRoot = rootPath.trim().trim('/').ifBlank { "yoiya-sync" }
    private val authHeader: String? = if (username.isNotBlank() || password.isNotBlank()) {
        Credentials.basic(username, password, Charsets.UTF_8)
    } else null

    override val scopeKey: String = "webdav:${baseUrl.lowercase()}/$cleanRoot"

    private fun buildUrl(relPath: String, isDir: Boolean = false): String {
        val parts = (listOf(cleanRoot) + relPath.trim('/').split('/'))
            .filter { it.isNotBlank() }
            .joinToString("/") { encodeSegment(it) }
        val tail = if (isDir) "/" else ""
        return "$baseUrl/$parts$tail"
    }

    private fun requestBuilder(url: String): Request.Builder {
        val b = Request.Builder().url(url)
        if (authHeader != null) b.header("Authorization", authHeader)
        return b
    }

    override fun testConnection(): String {
        ensureRootCollection()
        val url = buildUrl("", isDir = true)
        val req = requestBuilder(url)
            .method("PROPFIND", null)
            .header("Depth", "0")
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful && res.code != 207) {
                error("WebDAV 连接失败：HTTP ${res.code} ${res.message}")
            }
            return "WebDAV 连接成功（$baseUrl/$cleanRoot）"
        }
    }

    private fun ensureRootCollection() {
        val segs = cleanRoot.split('/').filter { it.isNotBlank() }
        var cur = baseUrl
        for (seg in segs) {
            cur = "$cur/${encodeSegment(seg)}"
            mkcolIgnoreExists("$cur/")
        }
    }

    private fun mkcolIgnoreExists(url: String) {
        val req = requestBuilder(url).method("MKCOL", null).build()
        http.newCall(req).execute().use { res ->
            // 201 Created, 405 Already Exists, 301/302 Redirect, 409 Conflict (parent missing handled by caller)
            if (res.code !in setOf(200, 201, 204, 301, 302, 405)) {
                error("WebDAV MKCOL 失败（$url）：HTTP ${res.code} ${res.message}")
            }
        }
    }

    override fun ensureNamespace(name: String): String {
        val clean = name.trim().trim('/')
        ensureRootCollection()
        if (clean.isNotEmpty()) {
            var acc = ""
            for (seg in clean.split('/').filter { it.isNotBlank() }) {
                acc = if (acc.isEmpty()) seg else "$acc/$seg"
                mkcolIgnoreExists(buildUrl(acc, isDir = true))
            }
        }
        return clean
    }

    override fun listChildren(namespaceId: String): List<AssetEntry> {
        val url = buildUrl(namespaceId, isDir = true)
        val req = requestBuilder(url)
            .method("PROPFIND", PROPFIND_BODY.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", "1")
            .build()
        http.newCall(req).execute().use { res ->
            if (res.code == 404) return emptyList()
            if (res.code != 207 && !res.isSuccessful) {
                error("WebDAV PROPFIND 失败：HTTP ${res.code} ${res.message}")
            }
            val xml = res.body?.string() ?: return emptyList()
            val reqPath = runCatching { URI(url).rawPath }.getOrDefault("/")
            return parsePropfindXml(xml, reqPath, namespaceId.trim('/'))
        }
    }

    override fun putAsset(
        namespaceId: String,
        name: String,
        file: File,
        onProgress: ((Long, Long) -> Unit)?
    ): AssetEntry {
        val relPath = if (namespaceId.isBlank()) name else "${namespaceId.trim('/')}/$name"
        val url = buildUrl(relPath, isDir = false)
        val total = file.length()
        val body = streamingFileBody(file, "application/octet-stream", onProgress)
        val req = requestBuilder(url).put(body).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                error("WebDAV 上传失败（$name）：HTTP ${res.code} ${res.message}")
            }
            val etag = res.header("ETag")?.trim('"')
            return AssetEntry(id = relPath, name = name, isFolder = false, sizeBytes = total, etag = etag)
        }
    }

    override fun getAsset(
        assetId: String,
        destFile: File,
        onProgress: ((Long, Long) -> Unit)?
    ) {
        val url = buildUrl(assetId, isDir = false)
        val req = requestBuilder(url).get().build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                error("WebDAV 下载失败（$assetId）：HTTP ${res.code} ${res.message}")
            }
            val total = res.body?.contentLength() ?: -1L
            destFile.parentFile?.mkdirs()
            res.body?.byteStream()?.use { inp ->
                FileOutputStream(destFile).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var readTotal = 0L
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        readTotal += n
                        onProgress?.invoke(readTotal, total)
                    }
                }
            } ?: error("WebDAV 响应体为空：$assetId")
        }
    }

    override fun putJson(namespaceId: String, name: String, json: JsonObject): AssetEntry {
        val relPath = if (namespaceId.isBlank()) name else "${namespaceId.trim('/')}/$name"
        val url = buildUrl(relPath, isDir = false)
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        val req = requestBuilder(url)
            .put(bytes.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                error("WebDAV 写入 JSON 失败（$name）：HTTP ${res.code} ${res.message}")
            }
            return AssetEntry(
                id = relPath,
                name = name,
                isFolder = false,
                sizeBytes = bytes.size.toLong(),
                etag = res.header("ETag")?.trim('"')
            )
        }
    }

    override fun getJson(assetId: String): JsonObject? {
        val url = buildUrl(assetId, isDir = false)
        val req = requestBuilder(url).get().build()
        http.newCall(req).execute().use { res ->
            if (res.code == 404) return null
            if (!res.isSuccessful) {
                error("WebDAV 读取 JSON 失败（$assetId）：HTTP ${res.code} ${res.message}")
            }
            val text = res.body?.string() ?: return null
            if (text.trimStart().startsWith("<")) {
                error("WebDAV 返回了 HTML 错误页而非 JSON（请检查地址与权限）")
            }
            return runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
        }
    }

    override fun deleteAsset(assetId: String) {
        val url = buildUrl(assetId, isDir = false)
        val req = requestBuilder(url).delete().build()
        http.newCall(req).execute().use { res ->
            if (res.code !in setOf(200, 204, 404)) {
                error("WebDAV 删除失败（$assetId）：HTTP ${res.code} ${res.message}")
            }
        }
    }

    override fun verifyRemoteAsset(assetId: String, expectedMd5: String, expectedSize: Long): Boolean {
        val url = buildUrl(assetId, isDir = false)
        val req = requestBuilder(url).head().build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return false
            val lenHeader = res.header("Content-Length")?.toLongOrNull()
            if (lenHeader != null && lenHeader != expectedSize) return false
            return true
        }
    }

    companion object {
        private const val PROPFIND_BODY = """<?xml version="1.0" encoding="utf-8"?>
<D:propfind xmlns:D="DAV:"><D:prop><D:displayname/><D:getcontentlength/><D:getetag/><D:resourcetype/></D:prop></D:propfind>"""

        internal fun encodeSegment(seg: String): String =
            URLEncoder.encode(seg, "UTF-8").replace("+", "%20")

        internal fun parsePropfindXml(
            xml: String,
            requestedRawPath: String,
            namespaceRel: String = ""
        ): List<AssetEntry> {
            val doc = Jsoup.parse(xml, "", Parser.xmlParser())
            val normalizedReqPath = decodePath(requestedRawPath).trimEnd('/')
            val responses = doc.select("*|response").ifEmpty {
                doc.allElements.filter { it.tagName().substringAfter(':').equals("response", ignoreCase = true) }
            }
            val out = mutableListOf<AssetEntry>()
            val seenNames = HashSet<String>()

            for (resp in responses) {
                val hrefRaw = resp.children()
                    .firstOrNull { it.tagName().substringAfter(':').equals("href", ignoreCase = true) }
                    ?.text()?.trim() ?: continue
                val decodedHref = decodePath(
                    try {
                        if (hrefRaw.startsWith("http://") || hrefRaw.startsWith("https://")) {
                            URI(hrefRaw).rawPath
                        } else hrefRaw
                    } catch (_: Throwable) {
                        hrefRaw
                    }
                ).trimEnd('/')

                if (decodedHref.equals(normalizedReqPath, ignoreCase = true)) continue
                val childName = decodedHref.substringAfterLast('/')
                if (childName.isBlank() || !seenNames.add(childName)) continue

                val isFolder = resp.allElements.any {
                    it.tagName().substringAfter(':').equals("collection", ignoreCase = true)
                } || hrefRaw.endsWith("/")

                val lenStr = resp.allElements
                    .firstOrNull { it.tagName().substringAfter(':').equals("getcontentlength", ignoreCase = true) }
                    ?.text()?.trim()
                val etag = resp.allElements
                    .firstOrNull { it.tagName().substringAfter(':').equals("getetag", ignoreCase = true) }
                    ?.text()?.trim()?.trim('"')

                val relId = if (namespaceRel.isBlank()) childName else "$namespaceRel/$childName"
                out.add(
                    AssetEntry(
                        id = relId,
                        name = childName,
                        isFolder = isFolder,
                        sizeBytes = lenStr?.toLongOrNull(),
                        etag = etag?.takeIf { it.isNotBlank() }
                    )
                )
            }
            return out
        }

        private fun decodePath(raw: String): String {
            return try {
                URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
            } catch (_: Throwable) {
                raw
            }
        }

        internal fun streamingFileBody(
            file: File,
            contentType: String,
            onProgress: ((Long, Long) -> Unit)?
        ): RequestBody = object : RequestBody() {
            override fun contentType() = contentType.toMediaType()
            override fun contentLength(): Long = file.length()
            override fun writeTo(sink: BufferedSink) {
                val total = file.length()
                val buf = ByteArray(64 * 1024)
                var written = 0L
                FileInputStream(file).use { inp ->
                    while (true) {
                        val n = inp.read(buf)
                        if (n <= 0) break
                        sink.write(buf, 0, n)
                        written += n
                        onProgress?.invoke(written, total)
                    }
                }
            }
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
