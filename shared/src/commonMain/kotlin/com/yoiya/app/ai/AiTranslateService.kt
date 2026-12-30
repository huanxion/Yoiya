package com.yoiya.app.ai

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketException
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

class AiTranslateService {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
    private val directHttp = http.newBuilder()
        .proxy(Proxy.NO_PROXY)
        .build()

    @Volatile
    private var cachedProxyKey: String = ""
    @Volatile
    private var cachedProxyClient: OkHttpClient = http

    internal var officialDeepLEndpointOverride: String? = null

    private val nonChatModelRegex = Regex(
        "(:batch$|embedding|embed-|whisper|\\btts\\b|\\basr\\b|transcribe|dall-e|imagen|cogview|cogvideo|\\bwan\\d|seedance|seedream|lyria|rerank|moderation|omni-moderation|realtime|live-duplex|speech|-image|\\bocr\\b)",
        RegexOption.IGNORE_CASE
    )

    private fun resolveHttpClient(httpProxy: String): OkHttpClient {
        val rawProxy = httpProxy.trim()
        if (rawProxy.isEmpty()) return http
        if (rawProxy == cachedProxyKey) return cachedProxyClient
        synchronized(this) {
            if (rawProxy == cachedProxyKey) return cachedProxyClient
            val built = try {
                val normalized = if (rawProxy.contains("://")) rawProxy else "http://$rawProxy"
                val uri = URI(normalized)
                val scheme = (uri.scheme ?: "http").lowercase()
                val host = uri.host?.takeIf { it.isNotBlank() }
                val port = uri.port
                if (host == null || port <= 0) {
                    http
                } else {
                    val proxyType = if (scheme == "socks" || scheme == "socks5" || scheme == "socks4") {
                        Proxy.Type.SOCKS
                    } else {
                        Proxy.Type.HTTP
                    }
                    http.newBuilder()
                        .proxy(Proxy(proxyType, InetSocketAddress(host, port)))
                        .build()
                }
            } catch (_: Throwable) {
                http
            }
            cachedProxyKey = rawProxy
            cachedProxyClient = built
            return built
        }
    }

    private fun isLocalHost(host: String): Boolean {
        val h = host.lowercase()
        return h == "localhost" || h == "127.0.0.1" || h == "::1" || h == "0.0.0.0"
    }

    private fun shouldRetryDirect(
        err: IOException,
        req: Request,
        usedDirect: Boolean,
        explicitProxy: Boolean
    ): Boolean {
        if (usedDirect) return false
        if (!explicitProxy && isLocalHost(req.url.host)) return false
        val msg = err.message.orEmpty()
        return err is SSLException ||
            err is ConnectException ||
            err is SocketException ||
            err is UnknownHostException ||
            msg.contains("handshake", ignoreCase = true) ||
            msg.contains("proxy", ignoreCase = true)
    }

    internal fun <T> executeWithProxyFallback(
        req: Request,
        httpProxy: String = "",
        isCancelled: () -> Boolean = { false },
        onCallCreated: ((Call) -> Unit)? = null,
        handleResponse: (Response) -> T
    ): T {
        val primary = resolveHttpClient(httpProxy)
        val explicitProxy = primary !== http
        val firstCall = primary.newCall(req)
        onCallCreated?.invoke(firstCall)
        return try {
            firstCall.execute().use(handleResponse)
        } catch (firstErr: IOException) {
            if (isCancelled() || firstCall.isCanceled()) throw firstErr
            if (!shouldRetryDirect(firstErr, req, usedDirect = false, explicitProxy = explicitProxy)) {
                throw firstErr
            }
            val directCall = directHttp.newCall(req)
            onCallCreated?.invoke(directCall)
            try {
                directCall.execute().use(handleResponse)
            } catch (secondErr: IOException) {
                if (isCancelled() || directCall.isCanceled()) throw secondErr
                if (firstErr is SSLHandshakeException || firstErr is SSLException) {
                    throw IOException(
                        "网络/代理 TLS 握手失败（${firstErr.message}），自动回退直连也失败（${secondErr.message}）；请检查代理节点或网络环境",
                        firstErr
                    )
                }
                throw secondErr
            }
        }
    }

    internal fun filterAndSortFetchedModels(
        rawIds: List<String>,
        preferredIds: List<String> = emptyList()
    ): List<String> {
        val deduped = linkedSetOf<String>()
        for (raw in rawIds) {
            val id = raw.trim()
            if (id.isNotEmpty()) deduped.add(id)
        }
        if (deduped.isEmpty()) return emptyList()

        val filtered = deduped.filterNot { nonChatModelRegex.containsMatchIn(it) }
        val pool = if (filtered.isNotEmpty()) filtered else deduped.toList()
        val poolSet = pool.toSet()

        val result = linkedSetOf<String>()
        for (pref in preferredIds) {
            val id = pref.trim()
            if (id.isNotEmpty() && id in poolSet) {
                result.add(id)
            }
        }
        pool.sorted().forEach { result.add(it) }
        return result.toList()
    }

    private fun resolveProviderConfig(
        settings: JsonObject,
        providerId: String?,
        overrideConfig: JsonObject?
    ): JsonObject {
        val id = providerId?.takeIf { it.isNotBlank() }
            ?: settings.get("aiProvider")?.asString?.takeIf { it.isNotBlank() }
            ?: "deepseek"
        val providers = settings.getAsJsonArray("aiProviders") ?: JsonArray()
        var found: JsonObject? = null
        for (el in providers) {
            if (el.isJsonObject && el.asJsonObject.get("id")?.asString == id) {
                found = el.asJsonObject.deepCopy()
                break
            }
        }
        if (found != null) {
            if (overrideConfig != null) {
                for ((k, v) in overrideConfig.entrySet()) found.add(k, v)
            }
            return found
        }
        if (overrideConfig != null && overrideConfig.has("baseUrl")) {
            return overrideConfig.deepCopy()
        }
        for (el in providers) {
            if (el.isJsonObject && el.asJsonObject.get("enabled")?.asBoolean == true) {
                return el.asJsonObject.deepCopy()
            }
        }
        if (providers.size() > 0) return providers.get(0).asJsonObject.deepCopy()
        error("未配置任何 AI 提供商，请前往「设置」添加。")
    }

    private fun resolveDeepLEndpoint(mode: String, customUrl: String): String {
        val override = officialDeepLEndpointOverride?.trim()?.takeIf { it.isNotEmpty() }
        if ((mode == "free" || mode == "pro") && override != null) {
            return override
        }
        return when {
            mode == "pro" -> "https://api.deepl.com/v2/translate"
            mode == "custom" && customUrl.isNotEmpty() -> customUrl
            else -> "https://api-free.deepl.com/v2/translate"
        }
    }

    internal data class DeepLAlignmentResult(
        val matched: Map<Int, String>,
        val mismatchedGroups: List<List<Int>>
    )

    internal fun sanitizeDeepLLine(raw: String): String =
        raw.replace(Regex("[\r\n]+"), " ").trim()

    internal fun buildDeepLLineGroups(
        lines: List<String>,
        nonBlankIndices: List<Int>,
        stanzaIds: List<String>?
    ): List<List<Int>> {
        if (nonBlankIndices.isEmpty()) return emptyList()
        val groups = mutableListOf<MutableList<Int>>()
        for (idx in nonBlankIndices) {
            if (lines.getOrNull(idx).isNullOrBlank()) continue
            val lastGroup = groups.lastOrNull()
            val prevIdx = lastGroup?.lastOrNull()
            val sameGroup = if (prevIdx == null) {
                false
            } else if (stanzaIds != null) {
                idx == prevIdx + 1 && stanzaIds.getOrNull(idx) == stanzaIds.getOrNull(prevIdx)
            } else {
                idx == prevIdx + 1
            }
            if (sameGroup && lastGroup != null) {
                lastGroup.add(idx)
            } else {
                groups.add(mutableListOf(idx))
            }
        }
        return groups
    }

    internal fun packDeepLGroupsByBudget(
        lines: List<String>,
        groups: List<List<Int>>,
        maxChars: Int
    ): List<List<List<Int>>> {
        if (groups.isEmpty()) return emptyList()
        val budget = maxChars.coerceAtLeast(1)

        fun groupCharLen(group: List<Int>): Int {
            var sum = 0
            for (i in group.indices) {
                if (i > 0) sum += 1 // '\n'
                sum += sanitizeDeepLLine(lines[group[i]]).length
            }
            return sum
        }

        val normalizedGroups = mutableListOf<List<Int>>()
        for (group in groups) {
            if (groupCharLen(group) <= budget || group.size <= 1) {
                normalizedGroups.add(group)
            } else {
                var current = mutableListOf<Int>()
                var currentLen = 0
                for (idx in group) {
                    val lineLen = sanitizeDeepLLine(lines[idx]).length
                    val addedLen = if (current.isEmpty()) lineLen else currentLen + 1 + lineLen
                    if (current.isNotEmpty() && addedLen > budget) {
                        normalizedGroups.add(current)
                        current = mutableListOf(idx)
                        currentLen = lineLen
                    } else {
                        current.add(idx)
                        currentLen = addedLen
                    }
                }
                if (current.isNotEmpty()) normalizedGroups.add(current)
            }
        }

        val batches = mutableListOf<List<List<Int>>>()
        var currentBatch = mutableListOf<List<Int>>()
        var currentBatchLen = 0
        for (group in normalizedGroups) {
            val gLen = groupCharLen(group)
            val addedLen = if (currentBatch.isEmpty()) gLen else currentBatchLen + 2 + gLen // '\n\n'
            if (currentBatch.isNotEmpty() && addedLen > budget) {
                batches.add(currentBatch)
                currentBatch = mutableListOf(group)
                currentBatchLen = gLen
            } else {
                currentBatch.add(group)
                currentBatchLen = addedLen
            }
        }
        if (currentBatch.isNotEmpty()) batches.add(currentBatch)
        return batches
    }

    internal fun alignDeepLTranslatedGroups(
        groups: List<List<Int>>,
        rawTranslated: String
    ): DeepLAlignmentResult {
        if (groups.isEmpty()) return DeepLAlignmentResult(emptyMap(), emptyList())
        val normalized = rawTranslated.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return DeepLAlignmentResult(emptyMap(), groups)

        if (groups.size == 1 && groups[0].size == 1) {
            val joined = normalized.split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            return DeepLAlignmentResult(mapOf(groups[0][0] to joined), emptyList())
        }

        val allOutLines = normalized.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        val flatIndices = groups.flatten()

        var paraMatched: MutableMap<Int, String>? = null
        var paraMismatched: MutableList<List<Int>>? = null
        if (groups.size > 1) {
            val paragraphs = normalized.split(Regex("\n[ \t]*\n+"))
                .map { p -> p.split("\n").map { it.trim() }.filter { it.isNotEmpty() } }
                .filter { it.isNotEmpty() }
            if (paragraphs.size == groups.size) {
                val matched = linkedMapOf<Int, String>()
                val mismatched = mutableListOf<List<Int>>()
                for (gIdx in groups.indices) {
                    val g = groups[gIdx]
                    val p = paragraphs[gIdx]
                    if (p.size == g.size) {
                        for (i in g.indices) {
                            matched[g[i]] = p[i]
                        }
                    } else {
                        mismatched.add(g)
                    }
                }
                if (mismatched.isEmpty()) {
                    return DeepLAlignmentResult(matched, emptyList())
                }
                paraMatched = matched
                paraMismatched = mismatched
            }
        }

        if (allOutLines.size == flatIndices.size) {
            val globalMatched = linkedMapOf<Int, String>()
            for (i in flatIndices.indices) {
                globalMatched[flatIndices[i]] = allOutLines[i]
            }
            return DeepLAlignmentResult(globalMatched, emptyList())
        }

        if (paraMatched != null && paraMismatched != null && paraMatched.isNotEmpty()) {
            return DeepLAlignmentResult(paraMatched, paraMismatched)
        }

        return DeepLAlignmentResult(emptyMap(), groups)
    }

    fun translateWithDeepL(
        text: String,
        settings: JsonObject,
        targetLang: String = "ZH",
        sourceLang: String? = null,
        context: String? = null,
        preserveFormatting: Boolean = false,
        isCancelled: () -> Boolean = { false },
        onCallCreated: ((Call) -> Unit)? = null
    ): JsonObject {
        val mode = settings.get("deeplMode")?.asString ?: "free"
        val customUrl = settings.get("deeplCustomUrl")?.asString?.trim() ?: ""
        val apiKey = settings.get("deeplApiKey")?.asString?.trim() ?: ""
        val httpProxy = settings.get("httpProxy")?.asString?.trim().orEmpty()
        val endpoint = resolveDeepLEndpoint(mode, customUrl)
        val isOfficialApi = mode != "custom"
        val isCustomDeepLX = mode == "custom" && !endpoint.contains("/v2/translate")

        if (isCustomDeepLX) {
            val body = JsonObject().apply {
                addProperty("text", text)
                addProperty("source_lang", sourceLang ?: "JA")
                addProperty("target_lang", targetLang)
            }
            val rb = Request.Builder()
                .url(endpoint)
                .post(body.toString().toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
            if (apiKey.isNotEmpty()) rb.header("Authorization", "Bearer $apiKey")
            return executeWithProxyFallback(rb.build(), httpProxy, isCancelled, onCallCreated) { res ->
                val raw = res.body?.string() ?: ""
                if (!res.isSuccessful) error("DeepL 自定义接口错误 (HTTP ${res.code}): ${raw.take(200)}")
                val data = JsonParser.parseString(raw).asJsonObject
                val translated = data.get("data")?.asString
                    ?: data.getAsJsonArray("translations")?.get(0)?.asJsonObject?.get("text")?.asString
                    ?: ""
                JsonObject().apply { addProperty("text", translated) }
            }
        }

        if (apiKey.isEmpty()) error("请先在「设置」中填入 DeepL API Key（或切换为自定义 DeepLX 接口）。")
        val body = JsonObject().apply {
            add("text", JsonArray().apply { add(text) })
            addProperty("target_lang", targetLang)
            if (!sourceLang.isNullOrBlank()) addProperty("source_lang", sourceLang)
            if (isOfficialApi && preserveFormatting) addProperty("preserve_formatting", true)
            if (isOfficialApi && !context.isNullOrBlank()) addProperty("context", context)
        }
        val req = Request.Builder()
            .url(endpoint)
            .post(body.toString().toRequestBody(jsonMedia))
            .header("Content-Type", "application/json")
            .header("Authorization", "DeepL-Auth-Key $apiKey")
            .build()
        return executeWithProxyFallback(req, httpProxy, isCancelled, onCallCreated) { res ->
            val raw = res.body?.string() ?: ""
            if (!res.isSuccessful) error("DeepL 错误 (HTTP ${res.code}): ${raw.take(240)}")
            val data = JsonParser.parseString(raw).asJsonObject
            val first = data.getAsJsonArray("translations")?.get(0)?.asJsonObject
            JsonObject().apply {
                addProperty("text", first?.get("text")?.asString ?: "")
                first?.get("detected_source_language")?.asString?.let {
                    addProperty("detectedSourceLang", it)
                }
            }
        }
    }

    private fun translateArrayWithDeepL(
        texts: List<String>,
        endpoint: String,
        apiKey: String,
        httpProxy: String,
        isOfficialApi: Boolean,
        targetLang: String,
        sourceLang: String?,
        context: String?,
        isCancelled: () -> Boolean,
        onCallCreated: ((Call) -> Unit)?
    ): List<String>? {
        if (texts.isEmpty()) return emptyList()
        if (apiKey.isEmpty()) error("请先在「设置」中填入 DeepL API Key（或切换为自定义 DeepLX 接口）。")
        val out = mutableListOf<String>()
        for (chunk in texts.chunked(40)) {
            if (isCancelled()) throw CancellationException("DeepL 翻译已取消")
            val body = JsonObject().apply {
                add("text", JsonArray().apply { chunk.forEach { add(it) } })
                addProperty("target_lang", targetLang)
                if (!sourceLang.isNullOrBlank()) addProperty("source_lang", sourceLang)
                if (isOfficialApi) {
                    addProperty("preserve_formatting", true)
                    if (!context.isNullOrBlank()) addProperty("context", context)
                }
            }
            val req = Request.Builder()
                .url(endpoint)
                .post(body.toString().toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .header("Authorization", "DeepL-Auth-Key $apiKey")
                .build()
            val chunkResult = executeWithProxyFallback(req, httpProxy, isCancelled, onCallCreated) { res ->
                val raw = res.body?.string() ?: ""
                if (!res.isSuccessful) error("DeepL 错误 (HTTP ${res.code}): ${raw.take(240)}")
                val data = JsonParser.parseString(raw).asJsonObject
                val arr = data.getAsJsonArray("translations") ?: JsonArray()
                if (arr.size() != chunk.size) return@executeWithProxyFallback null
                List(chunk.size) { i ->
                    arr.get(i)?.asJsonObject?.get("text")?.asString?.trim().orEmpty()
                }
            } ?: return null
            out.addAll(chunkResult)
        }
        return out
    }

    /**
     * Batch translate lines as whole stanza/song text to preserve cross-line context,
     * then split and align back to the original 1:1 line list.
     *
     * On line-count drift:
     * - Preserves already-aligned stanzas and retries only mismatched stanzas.
     * - Retries a mismatched stanza alone (with full-song `context` on Official API).
     * - Falls back to `/v2/translate` array (with `context` on Official API), or binary split
     *   for custom DeepLX / quirky proxies whose array output drifts.
     */
    fun translateBatchWithDeepL(
        lines: List<String>,
        settings: JsonObject,
        targetLang: String = "ZH",
        sourceLang: String? = "JA",
        stanzaIds: List<String>? = null,
        contextText: String? = null,
        isCancelled: () -> Boolean = { false },
        onCallCreated: ((Call) -> Unit)? = null,
        onProgress: ((done: Int, total: Int, stage: String) -> Unit)? = null,
        onPartialTranslated: ((Map<Int, String>) -> Unit)? = null
    ): List<String> {
        if (lines.isEmpty()) return emptyList()
        val result = MutableList(lines.size) { "" }
        val nonBlankIndices = lines.indices.filter { lines[it].isNotBlank() }
        if (nonBlankIndices.isEmpty()) return result

        val mode = settings.get("deeplMode")?.asString ?: "free"
        val customUrl = settings.get("deeplCustomUrl")?.asString?.trim() ?: ""
        val apiKey = settings.get("deeplApiKey")?.asString?.trim() ?: ""
        val httpProxy = settings.get("httpProxy")?.asString?.trim().orEmpty()
        val endpoint = resolveDeepLEndpoint(mode, customUrl)
        val isOfficialApi = mode != "custom"
        val isCustomDeepLX = mode == "custom" && !endpoint.contains("/v2/translate")

        val groups = buildDeepLLineGroups(lines, nonBlankIndices, stanzaIds)
        val maxChars = if (isCustomDeepLX) 3500 else 12000
        val packedBatches = packDeepLGroupsByBudget(lines, groups, maxChars)

        val nonBlankWholeText = groups.joinToString("\n\n") { g ->
            g.joinToString("\n") { sanitizeDeepLLine(lines[it]) }
        }
        val explicitContext = contextText?.takeIf { it.isNotBlank() }?.take(12000)
        val fallbackContext = (explicitContext ?: nonBlankWholeText).take(12000)

        val total = nonBlankIndices.size
        var done = 0

        fun applyMatched(matched: Map<Int, String>, stage: String) {
            if (matched.isNotEmpty()) {
                for ((origIdx, text) in matched) {
                    result[origIdx] = text
                }
                done += matched.size
                onPartialTranslated?.invoke(matched)
            }
            onProgress?.invoke(done, total, stage)
        }

        fun resolveMismatchedGroup(group: List<Int>, alreadyTriedAlone: Boolean) {
            if (group.isEmpty()) return
            if (isCancelled()) throw CancellationException("DeepL 翻译已取消")

            if (group.size == 1) {
                val origIdx = group[0]
                val raw = translateWithDeepL(
                    text = sanitizeDeepLLine(lines[origIdx]),
                    settings = settings,
                    targetLang = targetLang,
                    sourceLang = sourceLang,
                    context = if (isOfficialApi) fallbackContext else null,
                    preserveFormatting = isOfficialApi,
                    isCancelled = isCancelled,
                    onCallCreated = onCallCreated
                ).get("text")?.asString.orEmpty()
                val joined = raw.replace("\r\n", "\n").replace("\r", "\n")
                    .split("\n")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString(" ")
                result[origIdx] = joined
                done += 1
                if (joined.isNotEmpty()) {
                    onPartialTranslated?.invoke(mapOf(origIdx to joined))
                }
                onProgress?.invoke(done, total, "正在按段补齐…")
                return
            }

            if (!alreadyTriedAlone) {
                val stanzaText = group.joinToString("\n") { sanitizeDeepLLine(lines[it]) }
                val out = translateWithDeepL(
                    text = stanzaText,
                    settings = settings,
                    targetLang = targetLang,
                    sourceLang = sourceLang,
                    context = if (isOfficialApi) fallbackContext else null,
                    preserveFormatting = isOfficialApi,
                    isCancelled = isCancelled,
                    onCallCreated = onCallCreated
                ).get("text")?.asString.orEmpty()
                val aligned = alignDeepLTranslatedGroups(listOf(group), out)
                if (aligned.mismatchedGroups.isEmpty() && aligned.matched.size == group.size) {
                    applyMatched(aligned.matched, "正在按段补齐…")
                    return
                }
            }

            if (!isCustomDeepLX) {
                val arrOut = translateArrayWithDeepL(
                    texts = group.map { sanitizeDeepLLine(lines[it]) },
                    endpoint = endpoint,
                    apiKey = apiKey,
                    httpProxy = httpProxy,
                    isOfficialApi = isOfficialApi,
                    targetLang = targetLang,
                    sourceLang = sourceLang,
                    context = if (isOfficialApi) fallbackContext else null,
                    isCancelled = isCancelled,
                    onCallCreated = onCallCreated
                )
                if (arrOut != null && arrOut.size == group.size) {
                    val matched = linkedMapOf<Int, String>()
                    for (i in group.indices) {
                        matched[group[i]] = arrOut[i]
                    }
                    applyMatched(matched, "正在按段补齐…")
                    return
                }
            }

            val mid = group.size / 2
            resolveMismatchedGroup(group.subList(0, mid), alreadyTriedAlone = false)
            resolveMismatchedGroup(group.subList(mid, group.size), alreadyTriedAlone = false)
        }

        val initialStage = if (packedBatches.size == 1) "正在整曲提交翻译…" else "正在整段批量翻译…"
        for (batchGroups in packedBatches) {
            if (isCancelled()) throw CancellationException("DeepL 翻译已取消")
            onProgress?.invoke(done, total, initialStage)
            val payload = batchGroups.joinToString("\n\n") { g ->
                g.joinToString("\n") { sanitizeDeepLLine(lines[it]) }
            }
            val batchContext = if (isOfficialApi) {
                explicitContext ?: if (packedBatches.size > 1) fallbackContext else null
            } else {
                null
            }
            val translated = translateWithDeepL(
                text = payload,
                settings = settings,
                targetLang = targetLang,
                sourceLang = sourceLang,
                context = batchContext,
                preserveFormatting = isOfficialApi,
                isCancelled = isCancelled,
                onCallCreated = onCallCreated
            ).get("text")?.asString.orEmpty()
            val alignment = alignDeepLTranslatedGroups(batchGroups, translated)
            if (alignment.matched.isNotEmpty()) {
                val stageAfter = if (alignment.mismatchedGroups.isEmpty()) initialStage else "检测到局部行数偏差，正在按段补齐…"
                applyMatched(alignment.matched, stageAfter)
            }
            if (alignment.mismatchedGroups.isNotEmpty()) {
                onProgress?.invoke(done, total, "检测到局部行数偏差，正在按段补齐…")
                for (mismatched in alignment.mismatchedGroups) {
                    resolveMismatchedGroup(mismatched, alreadyTriedAlone = (batchGroups.size == 1))
                }
            }
        }
        return result
    }

    fun fetchProviderModels(config: JsonObject, httpProxy: String = ""): List<String> {
        val base = (config.get("baseUrl")?.asString ?: "").trimEnd('/')
        val apiKey = (config.get("apiKey")?.asString ?: "").trim()
        val protocol = config.get("protocol")?.asString ?: "openai"
        if (base.isEmpty()) error("请先填写 Base URL")

        val preferredIds = buildList {
            config.get("model")?.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            config.getAsJsonArray("models")?.forEach { el ->
                if (!el.isJsonNull) {
                    el.asString.trim().takeIf { it.isNotEmpty() }?.let { add(it) }
                }
            }
        }

        if (protocol == "gemini") {
            if (apiKey.isEmpty()) error("请先填写 Gemini API Key")
            val encKey = URLEncoder.encode(apiKey, "UTF-8")
            val req = Request.Builder().url("$base/v1beta/models?key=$encKey").header("Accept", "application/json").build()
            return executeWithProxyFallback(req, httpProxy) { res ->
                if (!res.isSuccessful) error("获取模型失败 (HTTP ${res.code})")
                val obj = JsonParser.parseString(res.body?.string() ?: "{}").asJsonObject
                val arr = obj.getAsJsonArray("models") ?: return@executeWithProxyFallback emptyList()
                val raw = arr.mapNotNull { el ->
                    val m = el.asJsonObject
                    val methods = m.getAsJsonArray("supportedGenerationMethods")
                    val canGen = methods?.any { it.asString == "generateContent" } == true
                    if (canGen) m.get("name")?.asString?.removePrefix("models/") else null
                }
                filterAndSortFetchedModels(raw, preferredIds)
            }
        }

        if (protocol == "anthropic") {
            if (apiKey.isEmpty()) error("请先填写 Anthropic API Key")
            val req = Request.Builder()
                .url("$base/v1/models")
                .header("Accept", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .build()
            return executeWithProxyFallback(req, httpProxy) { res ->
                if (!res.isSuccessful) error("获取模型失败 (HTTP ${res.code})")
                val obj = JsonParser.parseString(res.body?.string() ?: "{}").asJsonObject
                val arr = obj.getAsJsonArray("data") ?: return@executeWithProxyFallback emptyList()
                val raw = arr.mapNotNull { it.asJsonObject.get("id")?.asString }
                filterAndSortFetchedModels(raw, preferredIds)
            }
        }

        val url = if (base.endsWith("/models")) base else "$base/models"
        val rb = Request.Builder().url(url).header("Accept", "application/json")
        if (apiKey.isNotEmpty()) rb.header("Authorization", "Bearer $apiKey")
        return executeWithProxyFallback(rb.build(), httpProxy) { res ->
            if (!res.isSuccessful) error("获取模型失败 (HTTP ${res.code})")
            val obj = JsonParser.parseString(res.body?.string() ?: "{}").asJsonObject
            obj.getAsJsonArray("data")?.let { arr ->
                val raw = arr.mapNotNull { it.asJsonObject.get("id")?.asString }
                return@executeWithProxyFallback filterAndSortFetchedModels(raw, preferredIds)
            }
            obj.getAsJsonArray("models")?.let { arr ->
                val raw = arr.mapNotNull {
                    val m = it.asJsonObject
                    m.get("id")?.asString ?: m.get("name")?.asString
                }
                return@executeWithProxyFallback filterAndSortFetchedModels(raw, preferredIds)
            }
            emptyList()
        }
    }

    fun streamAiChat(
        providerId: String?,
        modelOverride: String?,
        overrideConfig: JsonObject?,
        messages: JsonArray,
        settings: JsonObject,
        isCancelled: () -> Boolean = { false },
        onCallCreated: ((okhttp3.Call) -> Unit)? = null,
        onChunk: (String) -> Unit
    ): String {
        val cfg = resolveProviderConfig(settings, providerId, overrideConfig)
        val protocol = cfg.get("protocol")?.asString ?: "openai"
        val cfgId = cfg.get("id")?.asString ?: ""
        val cfgName = cfg.get("name")?.asString ?: cfgId
        val model = (modelOverride?.takeIf { it.isNotBlank() } ?: cfg.get("model")?.asString ?: "").trim()
        val base = (cfg.get("baseUrl")?.asString ?: "").trimEnd('/')
        val apiKey = (cfg.get("apiKey")?.asString ?: "").trim()
        val systemPrompt = settings.get("systemPrompt")?.asString ?: ""
        val httpProxy = settings.get("httpProxy")?.asString?.trim().orEmpty()

        if (apiKey.isEmpty() && cfgId != "ollama") error("请先在「设置」中填写 $cfgName 的 API Key。")
        if (model.isEmpty()) error("请先为 $cfgName 选择或输入模型名称。")

        if (protocol == "gemini") {
            val encModel = URLEncoder.encode(model, "UTF-8")
            val encKey = URLEncoder.encode(apiKey, "UTF-8")
            val url = "$base/v1beta/models/$encModel:streamGenerateContent?alt=sse&key=$encKey"
            val contents = JsonArray()
            for (el in messages) {
                val m = el.asJsonObject
                val role = m.get("role")?.asString ?: "user"
                if (role == "system") continue
                contents.add(JsonObject().apply {
                    addProperty("role", if (role == "assistant") "model" else "user")
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply { addProperty("text", m.get("content")?.asString ?: "") })
                    })
                })
            }
            val payload = JsonObject().apply {
                add("contents", contents)
                if (systemPrompt.isNotEmpty()) {
                    add("systemInstruction", JsonObject().apply {
                        add("parts", JsonArray().apply {
                            add(JsonObject().apply { addProperty("text", systemPrompt) })
                        })
                    })
                }
            }
            val req = Request.Builder().url(url).post(payload.toString().toRequestBody(jsonMedia)).build()
            return executeSse(req, cfgName, { dataStr ->
                try {
                    val j = JsonParser.parseString(dataStr).asJsonObject
                    val parts = j.getAsJsonArray("candidates")?.get(0)?.asJsonObject
                        ?.getAsJsonObject("content")?.getAsJsonArray("parts")
                    parts?.joinToString("") { it.asJsonObject.get("text")?.asString ?: "" }?.takeIf { it.isNotEmpty() }
                } catch (_: Throwable) { null }
            }, isCancelled, onCallCreated, onChunk, httpProxy)
        }

        if (protocol == "anthropic") {
            val url = if (base.endsWith("/messages")) base else "$base/v1/messages"
            val msgs = JsonArray()
            for (el in messages) {
                val m = el.asJsonObject
                val role = m.get("role")?.asString ?: continue
                if (role == "system") continue
                msgs.add(JsonObject().apply {
                    addProperty("role", role)
                    addProperty("content", m.get("content")?.asString ?: "")
                })
            }
            val payload = JsonObject().apply {
                addProperty("model", model)
                addProperty("max_tokens", 4096)
                addProperty("stream", true)
                add("messages", msgs)
                if (systemPrompt.isNotEmpty()) addProperty("system", systemPrompt)
            }
            val req = Request.Builder()
                .url(url)
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .post(payload.toString().toRequestBody(jsonMedia))
                .build()
            return executeSse(req, cfgName, { dataStr ->
                try {
                    val j = JsonParser.parseString(dataStr).asJsonObject
                    if (j.get("type")?.asString == "content_block_delta") {
                        j.getAsJsonObject("delta")?.get("text")?.asString
                    } else null
                } catch (_: Throwable) { null }
            }, isCancelled, onCallCreated, onChunk, httpProxy)
        }

        // OpenAI-compatible protocol
        val url = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        val fullMsgs = JsonArray()
        if (systemPrompt.isNotEmpty()) {
            fullMsgs.add(JsonObject().apply {
                addProperty("role", "system")
                addProperty("content", systemPrompt)
            })
        }
        for (el in messages) {
            val m = el.asJsonObject
            if (m.get("role")?.asString == "system") continue
            fullMsgs.add(m.deepCopy())
        }
        val payload = JsonObject().apply {
            addProperty("model", model)
            add("messages", fullMsgs)
            addProperty("stream", true)
        }
        val rb = Request.Builder().url(url).post(payload.toString().toRequestBody(jsonMedia))
        if (apiKey.isNotEmpty()) rb.header("Authorization", "Bearer $apiKey")
        if (cfgId == "openrouter") {
            rb.header("HTTP-Referer", "https://github.com/huanxion/Yoiya")
            rb.header("X-Title", "Yoiya")
        }

        var reasoningStarted = false
        var reasoningClosed = false
        return executeSse(rb.build(), cfgName, { dataStr ->
            if (dataStr == "[DONE]") return@executeSse null
            try {
                val j = JsonParser.parseString(dataStr).asJsonObject
                val delta = j.getAsJsonArray("choices")?.get(0)?.asJsonObject?.getAsJsonObject("delta") ?: return@executeSse null
                val rc = delta.get("reasoning_content")?.takeIf { !it.isJsonNull }?.asString
                if (!rc.isNullOrEmpty()) {
                    val prefix = if (!reasoningStarted) "> **思考过程**\n> " else ""
                    reasoningStarted = true
                    return@executeSse prefix + rc.replace("\n", "\n> ")
                }
                val content = delta.get("content")?.takeIf { !it.isJsonNull }?.asString
                if (!content.isNullOrEmpty()) {
                    val sep = if (reasoningStarted && !reasoningClosed) "\n\n---\n\n" else ""
                    if (reasoningStarted) reasoningClosed = true
                    return@executeSse sep + content
                }
                null
            } catch (_: Throwable) { null }
        }, isCancelled, onCallCreated, onChunk, httpProxy)
    }

    private fun executeSse(
        req: Request,
        cfgName: String,
        extractDelta: (String) -> String?,
        isCancelled: () -> Boolean,
        onCallCreated: ((Call) -> Unit)?,
        onChunk: (String) -> Unit,
        httpProxy: String = ""
    ): String {
        val full = StringBuilder()
        var activeCall: Call? = null
        val trackingOnCallCreated: (Call) -> Unit = { call ->
            activeCall = call
            onCallCreated?.invoke(call)
        }
        executeWithProxyFallback(req, httpProxy, isCancelled, trackingOnCallCreated) { res ->
            if (!res.isSuccessful) {
                val err = res.body?.string() ?: ""
                error("$cfgName 错误 (HTTP ${res.code}): ${err.take(300)}")
            }
            val stream = res.body?.byteStream() ?: error("$cfgName 返回空响应")
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    if (isCancelled() || activeCall?.isCanceled() == true) break
                    val line = reader.readLine() ?: break
                    if (isCancelled() || activeCall?.isCanceled() == true) break
                    if (!line.startsWith("data:")) continue
                    val dataStr = line.substring(5).trim()
                    if (dataStr.isEmpty()) continue
                    val delta = extractDelta(dataStr)
                    if (!delta.isNullOrEmpty()) {
                        full.append(delta)
                        onChunk(delta)
                    }
                }
            }
        }
        return full.toString()
    }
}
