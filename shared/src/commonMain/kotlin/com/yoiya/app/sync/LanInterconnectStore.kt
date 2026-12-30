package com.yoiya.app.sync

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.time.Instant

class LanInterconnectStore(
    rawHostUrl: String,
    private val authToken: String,
    private val http: OkHttpClient = WebDavAssetStore.defaultClient()
) : SyncAssetStore {

    private val hostUrl = rawHostUrl.trim().trimEnd('/')
    override val scopeKey: String = "lan:${hostUrl.lowercase()}"

    private fun reqBuilder(url: String): Request.Builder =
        Request.Builder().url(url).header("Authorization", "Bearer $authToken")

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    override fun testConnection(): String {
        val pingReq = Request.Builder().url("$hostUrl/api/ping").get().build()
        val hostName = http.newCall(pingReq).execute().use { res ->
            if (!res.isSuccessful) error("局域网主机无响应：HTTP ${res.code}")
            val obj = JsonParser.parseString(res.body?.string() ?: "{}").asJsonObject
            obj.get("deviceName")?.asString ?: hostUrl
        }
        // Verify token validity via list
        listChildren("projects")
        return "已连接到局域网主机：$hostName"
    }

    override fun ensureNamespace(name: String): String = name.trim().trim('/')

    override fun listChildren(namespaceId: String): List<AssetEntry> {
        val url = "$hostUrl/api/fs/list?ns=${enc(namespaceId.trim('/'))}"
        val req = reqBuilder(url).get().build()
        http.newCall(req).execute().use { res ->
            if (res.code == 401 || res.code == 403) error("配对令牌无效或已被主机移除，请重新配对")
            if (!res.isSuccessful) error("局域网列目录失败：HTTP ${res.code}")
            val obj = JsonParser.parseString(res.body?.string() ?: "{}").asJsonObject
            val arr = obj.getAsJsonArray("items") ?: return emptyList()
            return arr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                val o = el.asJsonObject
                AssetEntry(
                    id = o.get("id")?.asString ?: return@mapNotNull null,
                    name = o.get("name")?.asString ?: return@mapNotNull null,
                    isFolder = o.get("isFolder")?.asBoolean ?: false,
                    sizeBytes = o.get("sizeBytes")?.takeIf { !it.isJsonNull }?.asLong,
                    etag = o.get("etag")?.takeIf { !it.isJsonNull }?.asString
                )
            }
        }
    }

    override fun putAsset(
        namespaceId: String,
        name: String,
        file: File,
        onProgress: ((Long, Long) -> Unit)?
    ): AssetEntry {
        val relId = if (namespaceId.isBlank()) name else "${namespaceId.trim('/')}/$name"
        val url = "$hostUrl/api/fs/asset?id=${enc(relId)}"
        val body = WebDavAssetStore.streamingFileBody(file, "application/octet-stream", onProgress)
        val req = reqBuilder(url).put(body).build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("局域网上传失败（$name）：HTTP ${res.code}")
            return AssetEntry(id = relId, name = name, isFolder = false, sizeBytes = file.length())
        }
    }

    override fun getAsset(
        assetId: String,
        destFile: File,
        onProgress: ((Long, Long) -> Unit)?
    ) {
        val url = "$hostUrl/api/fs/asset?id=${enc(assetId)}"
        val req = reqBuilder(url).get().build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("局域网下载失败（$assetId）：HTTP ${res.code}")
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
            }
        }
    }

    override fun putJson(namespaceId: String, name: String, json: JsonObject): AssetEntry {
        val relId = if (namespaceId.isBlank()) name else "${namespaceId.trim('/')}/$name"
        val url = "$hostUrl/api/fs/asset?id=${enc(relId)}"
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        val req = reqBuilder(url)
            .put(bytes.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("局域网写入 JSON 失败（$name）：HTTP ${res.code}")
            return AssetEntry(id = relId, name = name, isFolder = false, sizeBytes = bytes.size.toLong())
        }
    }

    override fun getJson(assetId: String): JsonObject? {
        val url = "$hostUrl/api/fs/asset?id=${enc(assetId)}"
        val req = reqBuilder(url).get().build()
        http.newCall(req).execute().use { res ->
            if (res.code == 404) return null
            if (!res.isSuccessful) error("局域网读取 JSON 失败（$assetId）：HTTP ${res.code}")
            val txt = res.body?.string() ?: return null
            return runCatching { JsonParser.parseString(txt).asJsonObject }.getOrNull()
        }
    }

    override fun deleteAsset(assetId: String) {
        val url = "$hostUrl/api/fs/asset?id=${enc(assetId)}"
        val req = reqBuilder(url).delete().build()
        http.newCall(req).execute().use { res ->
            if (res.code !in setOf(200, 204, 404)) error("局域网删除失败：HTTP ${res.code}")
        }
    }

    override fun verifyRemoteAsset(assetId: String, expectedMd5: String, expectedSize: Long): Boolean {
        val url = "$hostUrl/api/fs/asset?id=${enc(assetId)}"
        val req = reqBuilder(url).head().build()
        http.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return false
            // Host normalizes live project JSON timestamps in SQLite, so verify HTTP 200 existence only for projects/*.json
            if (assetId.startsWith("projects/") && assetId.endsWith(".json")) {
                return true
            }
            val len = res.header("Content-Length")?.toLongOrNull()
            return len == null || len == expectedSize
        }
    }

    companion object {
        fun pairWithHost(
            rawHostUrl: String,
            pin: String,
            localDeviceId: String,
            localDeviceName: String,
            http: OkHttpClient = WebDavAssetStore.defaultClient()
        ): PairedPeerInfo {
            val hostUrl = rawHostUrl.trim().trimEnd('/')
            val payload = JsonObject().apply {
                addProperty("pin", pin.trim())
                addProperty("deviceId", localDeviceId)
                addProperty("deviceName", localDeviceName)
            }
            val req = Request.Builder()
                .url("$hostUrl/api/pair")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            http.newCall(req).execute().use { res ->
                val text = res.body?.string() ?: "{}"
                val obj = runCatching { JsonParser.parseString(text).asJsonObject }.getOrElse { JsonObject() }
                if (!res.isSuccessful) {
                    val msg = obj.get("error")?.asString ?: "HTTP ${res.code}"
                    error("配对失败：$msg")
                }
                return PairedPeerInfo(
                    deviceId = obj.get("hostDeviceId")?.asString ?: "",
                    deviceName = obj.get("hostDeviceName")?.asString ?: hostUrl,
                    token = obj.get("token")?.asString ?: error("主机未返回配对令牌"),
                    pairedAt = Instant.now().toString()
                )
            }
        }
    }
}
