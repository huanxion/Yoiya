package com.yoiya.app.sync

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.io.FileOutputStream
import java.net.URI

class S3AssetStore(
    rawEndpoint: String,
    private val region: String = "auto",
    private val bucket: String,
    private val accessKey: String,
    private val secretKey: String,
    prefix: String = "yoiya-sync",
    private val pathStyle: Boolean = true,
    private val http: OkHttpClient = WebDavAssetStore.defaultClient()
) : SyncAssetStore {

    private val endpointUri: URI = URI(rawEndpoint.trim().trimEnd('/'))
    private val cleanPrefix: String = prefix.trim().trim('/').ifBlank { "yoiya-sync" }
    private val cleanRegion: String = region.trim().ifBlank { "auto" }
    private val cleanBucket: String = bucket.trim()

    override val scopeKey: String = "s3:${endpointUri.host?.lowercase()}/$cleanBucket/$cleanPrefix"

    private fun resolveHostAndPath(objectKey: String): Triple<String, String, String> {
        val scheme = endpointUri.scheme ?: "https"
        val portPart = if (endpointUri.port > 0 && endpointUri.port != 80 && endpointUri.port != 443) {
            ":${endpointUri.port}"
        } else ""
        val baseHost = "${endpointUri.host}$portPart"
        val cleanKey = objectKey.trimStart('/')
        return if (pathStyle) {
            val rawPath = if (cleanKey.isEmpty()) "/$cleanBucket" else "/$cleanBucket/$cleanKey"
            val encPath = S3SigV4Signer.encodeCanonicalUri(rawPath)
            Triple(baseHost, rawPath, "$scheme://$baseHost$encPath")
        } else {
            val vhHost = "$cleanBucket.$baseHost"
            val rawPath = "/$cleanKey"
            val encPath = S3SigV4Signer.encodeCanonicalUri(rawPath)
            Triple(vhHost, rawPath, "$scheme://$vhHost$encPath")
        }
    }

    private fun fullKey(relPath: String): String {
        val clean = relPath.trim().trim('/')
        return if (clean.isEmpty()) cleanPrefix else "$cleanPrefix/$clean"
    }

    private fun signedRequest(
        method: String,
        objectKey: String,
        queryParams: Map<String, String> = emptyMap(),
        payloadHash: String = S3SigV4Signer.sha256Hex(ByteArray(0))
    ): Request.Builder {
        val (host, rawPath, baseUrl) = resolveHostAndPath(objectKey)
        val canonicalQuery = S3SigV4Signer.buildCanonicalQuery(queryParams)
        val finalUrl = if (canonicalQuery.isEmpty()) baseUrl else "$baseUrl?$canonicalQuery"
        val signed = S3SigV4Signer.sign(
            method = method,
            host = host,
            rawPath = rawPath,
            queryParams = queryParams,
            accessKey = accessKey,
            secretKey = secretKey,
            region = cleanRegion,
            payloadHash = payloadHash
        )
        return Request.Builder()
            .url(finalUrl)
            .header("Host", signed.host)
            .header("x-amz-date", signed.amzDate)
            .header("x-amz-content-sha256", signed.contentSha256)
            .header("Authorization", signed.authorization)
    }

    override fun testConnection(): String {
        val params = mapOf(
            "list-type" to "2",
            "max-keys" to "1",
            "prefix" to "$cleanPrefix/"
        )
        val req = signedRequest("GET", "", queryParams = params).get().build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                val errBody = res.body?.string()?.take(200).orEmpty()
                error("S3 / R2 连接失败：HTTP ${res.code} ${res.message} $errBody")
            }
            return "S3 / R2 连接成功（$cleanBucket/$cleanPrefix）"
        }
    }

    override fun ensureNamespace(name: String): String = name.trim().trim('/')

    override fun listChildren(namespaceId: String): List<AssetEntry> {
        val ns = namespaceId.trim().trim('/')
        val dirPrefix = if (ns.isEmpty()) "$cleanPrefix/" else "$cleanPrefix/$ns/"
        val results = mutableListOf<AssetEntry>()
        var continuationToken: String? = null

        do {
            val params = linkedMapOf(
                "list-type" to "2",
                "delimiter" to "/",
                "prefix" to dirPrefix
            )
            if (!continuationToken.isNullOrBlank()) {
                params["continuation-token"] = continuationToken
            }
            val req = signedRequest("GET", "", queryParams = params).get().build()
            val (entries, nextToken) = http.newCall(req).execute().use { res ->
                if (res.code == 404) return emptyList()
                if (!res.isSuccessful) {
                    error("S3 ListObjectsV2 失败：HTTP ${res.code} ${res.message}")
                }
                val xml = res.body?.string().orEmpty()
                parseListObjectsV2Xml(xml, dirPrefix, ns)
            }
            results.addAll(entries)
            continuationToken = nextToken
        } while (!continuationToken.isNullOrBlank())

        return results
    }

    override fun putAsset(
        namespaceId: String,
        name: String,
        file: File,
        onProgress: ((Long, Long) -> Unit)?
    ): AssetEntry {
        val relPath = if (namespaceId.isBlank()) name else "${namespaceId.trim('/')}/$name"
        val key = fullKey(relPath)
        val total = file.length()
        val body = WebDavAssetStore.streamingFileBody(file, "application/octet-stream", onProgress)
        val req = signedRequest("PUT", key, payloadHash = "UNSIGNED-PAYLOAD").put(body).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                error("S3 上传失败（$name）：HTTP ${res.code} ${res.message}")
            }
            return AssetEntry(
                id = relPath,
                name = name,
                isFolder = false,
                sizeBytes = total,
                etag = res.header("ETag")?.trim('"')
            )
        }
    }

    override fun getAsset(
        assetId: String,
        destFile: File,
        onProgress: ((Long, Long) -> Unit)?
    ) {
        val key = fullKey(assetId)
        val req = signedRequest("GET", key).get().build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                error("S3 下载失败（$assetId）：HTTP ${res.code} ${res.message}")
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
            } ?: error("S3 响应体为空：$assetId")
        }
    }

    override fun putJson(namespaceId: String, name: String, json: JsonObject): AssetEntry {
        val relPath = if (namespaceId.isBlank()) name else "${namespaceId.trim('/')}/$name"
        val key = fullKey(relPath)
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        val hash = S3SigV4Signer.sha256Hex(bytes)
        val req = signedRequest("PUT", key, payloadHash = hash)
            .put(bytes.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                error("S3 写入 JSON 失败（$name）：HTTP ${res.code} ${res.message}")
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
        val key = fullKey(assetId)
        val req = signedRequest("GET", key).get().build()
        http.newCall(req).execute().use { res ->
            if (res.code == 404) return null
            if (!res.isSuccessful) {
                error("S3 读取 JSON 失败（$assetId）：HTTP ${res.code} ${res.message}")
            }
            val text = res.body?.string() ?: return null
            return runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
        }
    }

    override fun deleteAsset(assetId: String) {
        val key = fullKey(assetId)
        val req = signedRequest("DELETE", key).delete().build()
        http.newCall(req).execute().use { res ->
            if (res.code !in setOf(200, 204, 404)) {
                error("S3 删除失败（$assetId）：HTTP ${res.code} ${res.message}")
            }
        }
    }

    override fun verifyRemoteAsset(assetId: String, expectedMd5: String, expectedSize: Long): Boolean {
        val key = fullKey(assetId)
        val req = signedRequest("HEAD", key).head().build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return false
            val len = res.header("Content-Length")?.toLongOrNull()
            if (len != null && len != expectedSize) return false
            val etag = res.header("ETag")?.trim()?.trim('"')
            // Non-multipart S3/R2 ETags are 32-char hex MD5
            if (!etag.isNullOrBlank() && !etag.contains('-') && etag.length == 32) {
                return etag.equals(expectedMd5, ignoreCase = true)
            }
            return true
        }
    }

    companion object {
        internal fun parseListObjectsV2Xml(
            xml: String,
            dirPrefix: String,
            namespaceRel: String
        ): Pair<List<AssetEntry>, String?> {
            val doc = Jsoup.parse(xml, "", Parser.xmlParser())
            val out = mutableListOf<AssetEntry>()

            // Files under Contents
            for (c in doc.select("Contents")) {
                val key = c.selectFirst("Key")?.text()?.trim() ?: continue
                if (key == dirPrefix || !key.startsWith(dirPrefix)) continue
                val childName = key.removePrefix(dirPrefix).trimEnd('/')
                if (childName.isBlank() || childName.contains('/')) continue
                val size = c.selectFirst("Size")?.text()?.trim()?.toLongOrNull()
                val etag = c.selectFirst("ETag")?.text()?.trim()?.trim('"')
                val relId = if (namespaceRel.isBlank()) childName else "$namespaceRel/$childName"
                out.add(AssetEntry(id = relId, name = childName, isFolder = false, sizeBytes = size, etag = etag))
            }

            // Subfolders under CommonPrefixes
            for (cp in doc.select("CommonPrefixes")) {
                val pfx = cp.selectFirst("Prefix")?.text()?.trim() ?: continue
                if (!pfx.startsWith(dirPrefix)) continue
                val childName = pfx.removePrefix(dirPrefix).trimEnd('/')
                if (childName.isBlank()) continue
                val relId = if (namespaceRel.isBlank()) childName else "$namespaceRel/$childName"
                out.add(AssetEntry(id = relId, name = childName, isFolder = true))
            }

            val isTruncated = doc.selectFirst("IsTruncated")?.text()?.trim()?.equals("true", ignoreCase = true) == true
            val nextToken = if (isTruncated) {
                doc.selectFirst("NextContinuationToken")?.text()?.trim()?.takeIf { it.isNotBlank() }
            } else null

            return out to nextToken
        }
    }
}
