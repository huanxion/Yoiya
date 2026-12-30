package com.yoiya.app.sync

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.FushiBlobReader
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.SecureRandom
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class LanSyncHostServer(
    private val localDb: LocalDb,
    private val dictPool: DictDatabasePool,
    private val blobReader: FushiBlobReader
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val workers = Executors.newCachedThreadPool { r ->
        Thread(r, "lan-sync-worker").apply { isDaemon = true }
    }
    private val random = SecureRandom()

    @Volatile
    var boundPort: Int = 0
        private set

    @Volatile
    private var activePin: String = ""

    @Volatile
    private var pinExpiresAtMs: Long = 0L

    private val pairAttempts = mutableListOf<Long>()
    private val pairLock = Any()

    private val stateDir: File get() = File(localDb.dataDir, "lan_sync_state").apply { mkdirs() }
    private val packsDir: File get() = File(localDb.dataDir, "published_packs").apply { mkdirs() }
    private val dictCacheDir: File get() = File(localDb.tmpDir, "lan_dict_cache").apply { mkdirs() }

    val isRunning: Boolean get() = running.get()

    fun generatePairingPin(ttlMs: Long = 5 * 60_000L): String {
        val code = (100000 + random.nextInt(900000)).toString()
        activePin = code
        pinExpiresAtMs = System.currentTimeMillis() + ttlMs
        return code
    }

    fun currentPinIfValid(): String? =
        if (activePin.isNotBlank() && System.currentTimeMillis() < pinExpiresAtMs) activePin else null

    fun start(port: Int = 3457): Int {
        if (running.get()) return boundPort
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress("0.0.0.0", port))
        serverSocket = ss
        boundPort = ss.localPort
        running.set(true)
        if (currentPinIfValid() == null) generatePairingPin()

        acceptThread = Thread({
            while (running.get()) {
                try {
                    val client = ss.accept()
                    client.soTimeout = 60_000
                    workers.execute { handleClient(client) }
                } catch (_: Throwable) {
                    if (!running.get()) break
                }
            }
        }, "lan-sync-accept").apply {
            isDaemon = true
            start()
        }
        return boundPort
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        boundPort = 0
    }

    private data class HttpReq(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val contentLength: Long,
        val bodyStream: InputStream
    )

    private fun readLineAscii(inp: InputStream): String? {
        val bos = ByteArrayOutputStream(128)
        var prev = -1
        while (true) {
            val b = inp.read()
            if (b == -1) return if (bos.size() == 0) null else bos.toString("ISO-8859-1")
            if (b == '\n'.code) {
                val raw = bos.toByteArray()
                val len = if (prev == '\r'.code && raw.isNotEmpty()) raw.size - 1 else raw.size
                return String(raw, 0, len, Charsets.ISO_8859_1)
            }
            bos.write(b)
            prev = b
        }
    }

    private fun parseRequest(inp: BufferedInputStream): HttpReq? {
        val startLine = readLineAscii(inp) ?: return null
        val parts = startLine.split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val rawTarget = parts[1]
        val rawPath = rawTarget.substringBefore('?')
        val queryStr = rawTarget.substringAfter('?', "")
        val query = linkedMapOf<String, String>()
        if (queryStr.isNotBlank()) {
            for (pair in queryStr.split('&')) {
                val eq = pair.indexOf('=')
                if (eq > 0) {
                    val k = decode(pair.substring(0, eq))
                    val v = decode(pair.substring(eq + 1))
                    query[k] = v
                }
            }
        }
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLineAscii(inp) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
        }
        val contentLength = headers["content-length"]?.toLongOrNull() ?: 0L
        return HttpReq(method, decode(rawPath), query, headers, contentLength, inp)
    }

    private fun readBodyBytes(req: HttpReq, maxBytes: Int = 25 * 1024 * 1024): ByteArray {
        if (req.contentLength <= 0L) return ByteArray(0)
        if (req.contentLength > maxBytes) throw IllegalArgumentException("请求体过大")
        val out = ByteArray(req.contentLength.toInt())
        var off = 0
        while (off < out.size) {
            val n = req.bodyStream.read(out, off, out.size - off)
            if (n <= 0) break
            off += n
        }
        return if (off == out.size) out else out.copyOf(off)
    }

    private fun streamBodyToFile(req: HttpReq, target: File) {
        target.parentFile?.mkdirs()
        FileOutputStream(target).use { out ->
            val buf = ByteArray(64 * 1024)
            var remaining = req.contentLength
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val n = req.bodyStream.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
        }
    }

    private fun sendResponse(
        out: BufferedOutputStream,
        status: Int,
        reason: String,
        contentType: String,
        bodyBytes: ByteArray
    ) {
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.ISO_8859_1))
        if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
        out.flush()
    }

    private fun sendJson(out: BufferedOutputStream, status: Int, reason: String, obj: JsonObject) {
        sendResponse(out, status, reason, "application/json; charset=utf-8", obj.toString().toByteArray(Charsets.UTF_8))
    }

    private fun sendFile(
        out: BufferedOutputStream,
        file: File,
        contentType: String,
        headOnly: Boolean,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val len = file.length()
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: $len\r\n")
            for ((k, v) in extraHeaders) append("$k: $v\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.ISO_8859_1))
        if (!headOnly) {
            FileInputStream(file).use { inp ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
            }
        }
        out.flush()
    }

    private fun isAuthorized(req: HttpReq): Boolean {
        val auth = req.headers["authorization"] ?: return false
        if (!auth.startsWith("Bearer ", ignoreCase = true)) return false
        val token = auth.substring(7).trim()
        if (token.isBlank()) return false
        val cfg = SyncConfigStore.load(localDb)
        return cfg.pairedPeers.any { it.token == token }
    }

    private fun parseDictIdFromRel(rel: String): String = when {
        rel.endsWith(".yydict.zip.manifest.json") -> rel.removeSuffix(".yydict.zip.manifest.json")
        rel.endsWith(".tedict.zip.manifest.json") -> rel.removeSuffix(".tedict.zip.manifest.json")
        else -> DictPackageCodec.stripDictPackageExt(rel)
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            val inp = BufferedInputStream(sock.getInputStream(), 64 * 1024)
            val out = BufferedOutputStream(sock.getOutputStream(), 64 * 1024)
            try {
                val req = parseRequest(inp) ?: return
                if (req.path == "/api/ping" && req.method == "GET") {
                    val cfg = SyncConfigStore.load(localDb)
                    sendJson(out, 200, "OK", JsonObject().apply {
                        addProperty("ok", true)
                        addProperty("app", "Yoiya")
                        addProperty("deviceId", cfg.deviceId)
                        addProperty("deviceName", cfg.deviceName)
                        addProperty("version", 1)
                    })
                    return
                }
                if (req.path == "/api/pair" && req.method == "POST") {
                    handlePair(req, out)
                    return
                }
                if (!isAuthorized(req)) {
                    sendJson(out, 401, "Unauthorized", JsonObject().apply { addProperty("error", "未配对或令牌无效") })
                    return
                }
                if (req.path == "/api/fs/list" && req.method == "GET") {
                    val ns = req.query["ns"]?.trim()?.trim('/').orEmpty()
                    handleList(ns, out)
                    return
                }
                if (req.path == "/api/fs/asset") {
                    val id = req.query["id"]?.trim()?.trim('/').orEmpty()
                    if (id.isBlank() || id.contains("..") || id.contains('\\')) {
                        sendJson(out, 400, "Bad Request", JsonObject().apply { addProperty("error", "非法资源路径") })
                        return
                    }
                    when (req.method) {
                        "GET", "HEAD" -> handleGetAsset(id, req.method == "HEAD", out)
                        "PUT" -> handlePutAsset(id, req, out)
                        "DELETE" -> handleDeleteAsset(id, out)
                        else -> sendJson(out, 405, "Method Not Allowed", JsonObject().apply { addProperty("error", "不支持的方法") })
                    }
                    return
                }
                sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "未找到接口") })
            } catch (err: Throwable) {
                runCatching {
                    sendJson(out, 500, "Internal Server Error", JsonObject().apply {
                        addProperty("error", err.message ?: err.toString())
                    })
                }
            }
        }
    }

    private fun handlePair(req: HttpReq, out: BufferedOutputStream) {
        val now = System.currentTimeMillis()
        synchronized(pairLock) {
            pairAttempts.removeAll { now - it > 60_000L }
            if (pairAttempts.size >= 5) {
                sendJson(out, 429, "Too Many Requests", JsonObject().apply { addProperty("error", "配对尝试过于频繁，请稍后再试") })
                return
            }
            pairAttempts.add(now)
        }
        val body = runCatching {
            JsonParser.parseString(String(readBodyBytes(req, 64 * 1024), Charsets.UTF_8)).asJsonObject
        }.getOrNull() ?: run {
            sendJson(out, 400, "Bad Request", JsonObject().apply { addProperty("error", "请求格式无效") })
            return
        }
        val pin = body.get("pin")?.asString?.trim() ?: ""
        val validPin = currentPinIfValid()
        if (validPin == null || pin != validPin) {
            sendJson(out, 403, "Forbidden", JsonObject().apply { addProperty("error", "配对码错误或已过期") })
            return
        }
        val peerId = body.get("deviceId")?.asString?.trim()?.takeIf { it.isNotBlank() }
            ?: "peer_${UUID.randomUUID().toString().take(8)}"
        val peerName = body.get("deviceName")?.asString?.trim()?.ifBlank { "未知设备" } ?: "未知设备"
        val token = ByteArray(16).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

        val cfg = SyncConfigStore.load(localDb)
        val nextPeers = cfg.pairedPeers.filterNot { it.deviceId == peerId } + PairedPeerInfo(
            deviceId = peerId,
            deviceName = peerName,
            token = token,
            pairedAt = Instant.now().toString()
        )
        SyncConfigStore.save(localDb, cfg.copy(pairedPeers = nextPeers))

        sendJson(out, 200, "OK", JsonObject().apply {
            addProperty("token", token)
            addProperty("hostDeviceId", cfg.deviceId)
            addProperty("hostDeviceName", cfg.deviceName)
        })
    }

    private fun handleList(ns: String, out: BufferedOutputStream) {
        val arr = JsonArray()
        fun addEntry(id: String, name: String, isFolder: Boolean = false, sizeBytes: Long? = null, etag: String? = null) {
            arr.add(JsonObject().apply {
                addProperty("id", id)
                addProperty("name", name)
                addProperty("isFolder", isFolder)
                if (sizeBytes != null) addProperty("sizeBytes", sizeBytes)
                if (!etag.isNullOrBlank()) addProperty("etag", etag)
            })
        }

        when {
            ns == "projects" -> {
                for (proj in localDb.getAllProjectsFull(null)) {
                    val pid = proj.get("id")?.asString ?: continue
                    val bytes = proj.toString().toByteArray(Charsets.UTF_8)
                    addEntry("projects/$pid.json", "$pid.json", sizeBytes = bytes.size.toLong())
                }
            }
            ns == "covers" -> {
                localDb.coversDir.listFiles()?.filter { it.isFile }?.forEach { f ->
                    addEntry("covers/${f.name}", f.name, sizeBytes = f.length())
                }
            }
            ns == "dictionaries" -> {
                val dicts = localDb.listDictionaries()
                for (el in dicts) {
                    val o = el.asJsonObject
                    val did = o.get("id")?.asString ?: continue
                    val sv = o.get("storageVersion")?.asInt ?: 0
                    if (sv >= 1 && dictPool.hasStandaloneDb(did)) {
                        val size = o.get("sizeBytes")?.asLong ?: 0L
                        val name = "$did.yydict.zip"
                        addEntry("dictionaries/$name", name, sizeBytes = size)
                    }
                }
            }
            ns == "state" -> {
                val cfg = SyncConfigStore.load(localDb)
                val seen = HashSet<String>()
                for (name in listOf(
                    "settings-${cfg.deviceId}.json",
                    "vocab-${cfg.deviceId}.json",
                    "positions-${cfg.deviceId}.json",
                    "tombstones-${cfg.deviceId}.json"
                )) {
                    seen.add(name)
                    addEntry("state/$name", name)
                }
                stateDir.listFiles()?.filter { it.isFile }?.forEach { f ->
                    if (seen.add(f.name)) addEntry("state/${f.name}", f.name, sizeBytes = f.length())
                }
            }
            ns == "packs" || ns.startsWith("packs/") -> {
                val sub = ns.removePrefix("packs").trim('/')
                val dir = if (sub.isEmpty()) packsDir else File(packsDir, sub)
                if (dir.isDirectory && dir.canonicalPath.startsWith(packsDir.canonicalPath)) {
                    dir.listFiles()?.forEach { f ->
                        val rel = f.relativeTo(packsDir).path.replace('\\', '/')
                        addEntry("packs/$rel", f.name, isFolder = f.isDirectory, sizeBytes = if (f.isFile) f.length() else null)
                    }
                }
            }
        }
        sendJson(out, 200, "OK", JsonObject().apply { add("items", arr) })
    }

    private fun handleGetAsset(id: String, headOnly: Boolean, out: BufferedOutputStream) {
        val ns = id.substringBefore('/')
        val rel = id.substringAfter('/', "")
        if (rel.isBlank()) {
            sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "不存在") })
            return
        }

        when (ns) {
            "projects" -> {
                if (ContentHashUtil.isManifestName(rel)) {
                    val pid = rel.removeSuffix(".json.manifest.json")
                    val proj = localDb.getProject(pid)
                        ?: return sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "项目不存在") })
                    val bytes = proj.toString().toByteArray(Charsets.UTF_8)
                    val md5 = bytesMd5(bytes)
                    val manifest = AssetManifest(1, md5, bytes.size.toLong(), System.currentTimeMillis()).toJson()
                    sendJson(out, 200, "OK", manifest)
                    return
                }
                val pid = rel.removeSuffix(".json")
                val proj = localDb.getProject(pid)
                    ?: return sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "项目不存在") })
                val bytes = proj.toString().toByteArray(Charsets.UTF_8)
                val body = if (headOnly) ByteArray(0) else bytes
                val header = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: application/json; charset=utf-8\r\n")
                    append("Content-Length: ${if (headOnly) 0 else bytes.size}\r\n")
                    val hash = localDb.getProjectSyncRow(pid)?.first.orEmpty()
                    if (hash.isNotBlank()) append("X-Project-Hash: $hash\r\n")
                    append("Connection: close\r\n\r\n")
                }
                out.write(header.toByteArray(Charsets.ISO_8859_1))
                if (body.isNotEmpty()) out.write(body)
                out.flush()
            }
            "covers" -> {
                val f = safeChild(localDb.coversDir, rel)
                    ?: return sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "封面不存在") })
                sendFile(out, f, "application/octet-stream", headOnly)
            }
            "dictionaries" -> {
                if (ContentHashUtil.isManifestName(rel)) {
                    val did = parseDictIdFromRel(rel)
                    val pkg = ensureCachedDictZip(did)
                        ?: return sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "词典不存在") })
                    val md5 = DictPackageCodec.computeFileMd5(pkg)
                    val manifest = AssetManifest(1, md5, pkg.length(), pkg.lastModified()).toJson()
                    sendJson(out, 200, "OK", manifest)
                    return
                }
                val did = parseDictIdFromRel(rel)
                val pkg = ensureCachedDictZip(did)
                    ?: return sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "词典不存在") })
                sendFile(out, pkg, "application/zip", headOnly)
            }
            "state" -> {
                val cfg = SyncConfigStore.load(localDb)
                val live = buildHostStateSnapshot(cfg.deviceId, rel)
                if (live != null) {
                    val bytes = live.toString().toByteArray(Charsets.UTF_8)
                    sendResponse(out, 200, "OK", "application/json; charset=utf-8", if (headOnly) ByteArray(0) else bytes)
                    return
                }
                val f = safeChild(stateDir, rel)
                    ?: return sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "状态文件不存在") })
                sendFile(out, f, "application/json; charset=utf-8", headOnly)
            }
            "packs" -> {
                val f = safeChild(packsDir, rel)
                    ?: return sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "资源包不存在") })
                sendFile(out, f, "application/octet-stream", headOnly)
            }
            else -> sendJson(out, 404, "Not Found", JsonObject().apply { addProperty("error", "未知命名空间") })
        }
    }

    private fun handlePutAsset(id: String, req: HttpReq, out: BufferedOutputStream) {
        val ns = id.substringBefore('/')
        val rel = id.substringAfter('/', "")
        if (rel.isBlank() || ContentHashUtil.isManifestName(rel)) {
            // Manifest writes from LAN clients are accepted as no-op because host generates live manifests
            readBodyBytes(req, 64 * 1024)
            sendJson(out, 200, "OK", JsonObject().apply { addProperty("ok", true) })
            return
        }

        when (ns) {
            "projects" -> {
                val raw = String(readBodyBytes(req), Charsets.UTF_8)
                val obj = JsonParser.parseString(raw).asJsonObject
                val pid = rel.removeSuffix(".json")
                obj.addProperty("id", pid)
                localDb.saveProject(obj)
                sendJson(out, 200, "OK", JsonObject().apply { addProperty("ok", true) })
            }
            "covers" -> {
                val dst = File(localDb.coversDir, rel)
                if (!dst.canonicalPath.startsWith(localDb.coversDir.canonicalPath + File.separator)) {
                    sendJson(out, 400, "Bad Request", JsonObject().apply { addProperty("error", "非法文件名") })
                    return
                }
                val tmp = File(localDb.tmpDir, "lan_cover_${UUID.randomUUID().toString().take(8)}.tmp")
                streamBodyToFile(req, tmp)
                DictPackageCodec.replaceFileAtomically(tmp, dst)
                sendJson(out, 200, "OK", JsonObject().apply { addProperty("ok", true) })
            }
            "dictionaries" -> {
                val did = parseDictIdFromRel(rel)
                val tmp = File(localDb.tmpDir, "lan_dict_in_${UUID.randomUUID().toString().take(8)}.zip")
                try {
                    streamBodyToFile(req, tmp)
                    DictPackageCodec.importDictPackage(localDb, dictPool, blobReader, tmp, replaceDictId = did)
                } finally {
                    tmp.delete()
                }
                sendJson(out, 200, "OK", JsonObject().apply { addProperty("ok", true) })
            }
            "state" -> {
                val raw = String(readBodyBytes(req), Charsets.UTF_8)
                val f = File(stateDir, rel)
                if (!f.canonicalPath.startsWith(stateDir.canonicalPath + File.separator)) {
                    sendJson(out, 400, "Bad Request", JsonObject().apply { addProperty("error", "非法文件名") })
                    return
                }
                f.writeText(raw, Charsets.UTF_8)
                sendJson(out, 200, "OK", JsonObject().apply { addProperty("ok", true) })
            }
            else -> {
                readBodyBytes(req)
                sendJson(out, 400, "Bad Request", JsonObject().apply { addProperty("error", "该命名空间只读") })
            }
        }
    }

    private fun handleDeleteAsset(id: String, out: BufferedOutputStream) {
        val ns = id.substringBefore('/')
        val rel = id.substringAfter('/', "")
        when (ns) {
            "projects" -> {
                val pid = rel.removeSuffix(".json")
                localDb.deleteProject(pid)
            }
            "state" -> safeChild(stateDir, rel)?.delete()
        }
        sendJson(out, 200, "OK", JsonObject().apply { addProperty("ok", true) })
    }

    private fun ensureCachedDictZip(dictId: String): File? {
        val row = localDb.getDictionaryRow(dictId) ?: return null
        if ((row.get("storageVersion")?.asInt ?: 0) < 1 || !dictPool.hasStandaloneDb(dictId)) return null
        val contentMd5 = row.get("contentMd5")?.asString.orEmpty()
        val cached = File(dictCacheDir, "${dictId}_${contentMd5.take(8)}.yydict.zip")
        if (cached.exists() && cached.length() > 0L) return cached
        DictPackageCodec.exportDictPackage(localDb, dictPool, blobReader, dictId, cached)
        return cached
    }

    private fun buildHostStateSnapshot(hostDeviceId: String, fileName: String): JsonObject? {
        return when (fileName) {
            "settings-$hostDeviceId.json" -> SyncOrchestrator.buildSettingsSnapshot(localDb, hostDeviceId)
            "vocab-$hostDeviceId.json" -> SyncOrchestrator.buildVocabSnapshot(localDb, hostDeviceId)
            "positions-$hostDeviceId.json" -> SyncOrchestrator.buildPositionsSnapshot(localDb, hostDeviceId)
            "tombstones-$hostDeviceId.json" -> SyncOrchestrator.buildTombstonesSnapshot(localDb, hostDeviceId)
            else -> null
        }
    }

    private fun safeChild(root: File, rel: String): File? {
        val f = File(root, rel)
        val ok = f.canonicalPath.startsWith(root.canonicalPath + File.separator) && f.exists() && f.isFile
        return if (ok) f else null
    }

    private fun bytesMd5(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("MD5").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun decode(raw: String): String =
        try { URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8") } catch (_: Throwable) { raw }
}
