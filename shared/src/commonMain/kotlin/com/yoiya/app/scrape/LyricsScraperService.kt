package com.yoiya.app.scrape

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.JapaneseAnalyzer
import com.yoiya.app.dict.RubySegmentDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

class LyricsScraperService(private val localDb: LocalDb) {
    private val ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private val defaultHttp = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    private val directHttp = defaultHttp.newBuilder()
        .proxy(Proxy.NO_PROXY)
        .build()

    @Volatile
    private var cachedProxyKey: String = ""
    @Volatile
    private var cachedProxyClient: OkHttpClient = defaultHttp

    private fun resolveHttpClient(): OkHttpClient {
        val rawProxy = try {
            localDb.getSettings().get("httpProxy")?.asString?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        if (rawProxy.isEmpty()) return defaultHttp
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
                    defaultHttp
                } else {
                    val proxyType = if (scheme == "socks" || scheme == "socks5" || scheme == "socks4") {
                        Proxy.Type.SOCKS
                    } else {
                        Proxy.Type.HTTP
                    }
                    defaultHttp.newBuilder()
                        .proxy(Proxy(proxyType, InetSocketAddress(host, port)))
                        .build()
                }
            } catch (_: Throwable) {
                defaultHttp
            }
            cachedProxyKey = rawProxy
            cachedProxyClient = built
            return built
        }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
    private fun genId(prefix: String): String = "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(10)}"

    private fun getStr(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val rb = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept-Language", "ja,zh-CN;q=0.9,zh;q=0.8,en;q=0.7")
        for ((k, v) in headers) rb.header(k, v)
        resolveHttpClient().newCall(rb.build()).execute().use { res ->
            return res.code to (res.body?.string() ?: "")
        }
    }

    private fun isTimeoutError(err: Throwable): Boolean {
        if (err is SocketTimeoutException) return true
        val msg = err.message ?: ""
        return Regex("abort|timeout", RegexOption.IGNORE_CASE).containsMatchIn(msg)
    }

    internal fun isChallengePage(html: String): Boolean {
        return html.contains("Just a moment") ||
            html.contains("cf-browser-verification") ||
            html.contains("challenge-platform") ||
            html.contains("Attention Required! | Cloudflare")
    }

    fun buildManualSearchLinks(q: String): JsonArray = JsonArray().apply {
        val eq = enc(q)
        add(JsonObject().apply {
            addProperty("source", "vocaWiki"); addProperty("label", "VocaWiki")
            addProperty("url", "https://voca.wiki/index.php?search=$eq")
        })
        add(JsonObject().apply {
            addProperty("source", "qq"); addProperty("label", "QQ 音乐")
            addProperty("url", "https://y.qq.com/n/ryqq/search?w=$eq")
        })
        add(JsonObject().apply {
            addProperty("source", "vocadb"); addProperty("label", "VocaDB")
            addProperty("url", "https://vocadb.net/Search?searchType=Song&filter=$eq")
            addProperty("reason", "如遇 Cloudflare 验证，可在浏览器打开手动查看")
        })
        add(JsonObject().apply {
            addProperty("source", "hmiku"); addProperty("label", "初音ミク Wiki")
            addProperty("url", "https://w.atwiki.jp/hmiku/search?andor=and&keyword=$eq")
        })
        add(JsonObject().apply {
            addProperty("source", "vocaloidWiki"); addProperty("label", "Vocaloid Lyrics Wiki")
            addProperty("url", "https://vocaloidlyrics.miraheze.org/wiki/Special:Search?search=$eq")
        })
        add(JsonObject().apply {
            addProperty("source", "utaten"); addProperty("label", "UtaTen")
            addProperty("url", "https://utaten.com/search?title=$eq")
        })
    }

    fun searchSongsMultiSource(qRaw: String, includeQq: Boolean = true): JsonObject {
        val q = qRaw.trim()
        val candidates = mutableListOf<JsonObject>()
        val sources = JsonArray()
        if (q.isEmpty()) {
            return JsonObject().apply {
                add("candidates", JsonArray())
                add("sources", sources)
                add("manualSearchLinks", JsonArray())
            }
        }

        val sourceTasks = buildList<Pair<String, () -> List<JsonObject>>> {
            add("itunes" to { searchItunes(q) })
            add("vocadb" to { searchVocaDb(q) })
            add("netease" to { searchNetease(q) })
            if (includeQq) add("qq" to { searchQqMusic(q) })
        }

        val resultsBySource = runBlocking(Dispatchers.IO) {
            supervisorScope {
                sourceTasks.map { (name, fn) ->
                    name to async {
                        try {
                            Result.success(fn())
                        } catch (err: Throwable) {
                            Result.failure(err)
                        }
                    }
                }.map { (name, def) -> name to def.await() }
            }
        }

        for ((name, outcome) in resultsBySource) {
            outcome.fold(
                onSuccess = { list ->
                    candidates.addAll(list)
                    sources.add(JsonObject().apply {
                        addProperty("source", name)
                        addProperty("status", "ok")
                        addProperty("count", list.size)
                    })
                },
                onFailure = { err ->
                    sources.add(JsonObject().apply {
                        addProperty("source", name)
                        addProperty("status", "error")
                        addProperty("count", 0)
                        addProperty("message", err.message ?: err.toString())
                    })
                }
            )
        }

        val norm = { s: String -> s.lowercase().replace(Regex("[\\s　・\\-_'\"()（）【】「」『』]"), "") }
        val merged = JsonArray()
        val mergedList = mutableListOf<JsonObject>()
        for (item in candidates) {
            val key = norm(item.get("title")?.asString ?: "")
            val src = item.get("source")?.asString ?: ""
            val existing = mergedList.firstOrNull { m ->
                norm(m.get("title")?.asString ?: "") == key &&
                    (m.get("source")?.asString == "itunes" || m.get("source")?.asString == "vocadb" || src == m.get("source")?.asString)
            }
            if (existing != null) {
                if (existing.get("coverUrl")?.asString.isNullOrEmpty() && !item.get("coverUrl")?.asString.isNullOrEmpty()) {
                    existing.addProperty("coverUrl", item.get("coverUrl").asString)
                }
                if (existing.get("translatedTitle")?.asString.isNullOrEmpty() && !item.get("translatedTitle")?.asString.isNullOrEmpty()) {
                    existing.addProperty("translatedTitle", item.get("translatedTitle").asString)
                }
                if (existing.get("album")?.asString.isNullOrEmpty() && !item.get("album")?.asString.isNullOrEmpty()) {
                    existing.addProperty("album", item.get("album").asString)
                }
                if (existing.get("youtubeUrl")?.asString.isNullOrEmpty() && !item.get("youtubeUrl")?.asString.isNullOrEmpty()) {
                    existing.addProperty("youtubeUrl", item.get("youtubeUrl").asString)
                }
                if (existing.get("vocalist")?.asString.isNullOrEmpty() && !item.get("vocalist")?.asString.isNullOrEmpty()) {
                    existing.addProperty("vocalist", item.get("vocalist").asString)
                }
                if (existing.get("releaseDate")?.asString.isNullOrEmpty() && !item.get("releaseDate")?.asString.isNullOrEmpty()) {
                    existing.addProperty("releaseDate", item.get("releaseDate").asString)
                }
                if ((existing.get("durationSec") == null || existing.get("durationSec").isJsonNull) && item.get("durationSec") != null && !item.get("durationSec").isJsonNull) {
                    existing.add("durationSec", item.get("durationSec"))
                }
                if ((existing.get("vocadbId") == null || existing.get("vocadbId").isJsonNull) && item.get("vocadbId") != null && !item.get("vocadbId").isJsonNull) {
                    existing.add("vocadbId", item.get("vocadbId"))
                }
                continue
            }
            mergedList.add(item)
            merged.add(item)
        }

        return JsonObject().apply {
            add("candidates", merged)
            add("sources", sources)
            add("manualSearchLinks", buildManualSearchLinks(q))
        }
    }

    private fun searchVocaDb(query: String): List<JsonObject> {
        val url = "https://vocadb.net/api/songs?query=${enc(query)}&fields=MainPicture,Artists,PVs,Names,Lyrics&maxResults=12&nameMatchMode=Auto&lang=Japanese"
        val (code, body) = getStr(url, mapOf("Accept" to "application/json"))
        if (code !in 200..299) error("VocaDB HTTP $code")
        val items = JsonParser.parseString(body).asJsonObject.getAsJsonArray("items") ?: return emptyList()
        return items.mapNotNull { el ->
            val song = el.asJsonObject
            val producers = mutableListOf<String>()
            val vocalists = mutableListOf<String>()
            song.getAsJsonArray("artists")?.forEach { ae ->
                val a = ae.asJsonObject
                val n = a.get("name")?.asString ?: a.getAsJsonObject("artist")?.get("name")?.asString ?: return@forEach
                val cats = a.get("categories")?.asString ?: ""
                if (cats.contains("Producer")) producers.add(n)
                if (cats.contains("Vocalist")) vocalists.add(n)
            }
            val pvs = song.getAsJsonArray("pvs")
            val ytPv = pvs?.firstOrNull { it.asJsonObject.get("service")?.asString == "Youtube" }?.asJsonObject
            val pvId = ytPv?.get("pvId")?.asString
            val mp = song.getAsJsonObject("mainPicture")
            val coverUrl = mp?.get("urlOriginal")?.asString
                ?: mp?.get("urlThumb")?.asString
                ?: ytPv?.get("thumbUrl")?.asString
                ?: pvId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                ?: ""
            JsonObject().apply {
                val id = song.get("id")?.asInt ?: 0
                addProperty("id", "vocadb:$id")
                addProperty("source", "vocadb")
                addProperty("title", song.get("name")?.asString ?: song.get("defaultName")?.asString ?: "")
                addProperty("artist", if (producers.isNotEmpty()) producers.joinToString(" / ") else song.get("artistString")?.asString ?: "")
                addProperty("vocalist", vocalists.joinToString(", "))
                addProperty("coverUrl", coverUrl)
                ytPv?.get("url")?.asString?.let { addProperty("youtubeUrl", it) }
                addProperty("vocadbId", id)
                song.get("publishDate")?.asString?.take(10)?.let { addProperty("releaseDate", it) }
                song.get("lengthSeconds")?.takeIf { !it.isJsonNull }?.asInt?.let { addProperty("durationSec", it) }
            }
        }
    }

    private fun searchItunes(query: String): List<JsonObject> {
        val url = "https://itunes.apple.com/search?term=${enc(query)}&country=jp&entity=song&limit=8"
        val (code, body) = getStr(url, mapOf("Accept" to "application/json"))
        if (code !in 200..299) error("iTunes HTTP $code")
        val items = JsonParser.parseString(body).asJsonObject.getAsJsonArray("results") ?: return emptyList()
        return items.map { el ->
            val it = el.asJsonObject
            JsonObject().apply {
                addProperty("id", "itunes:${it.get("trackId")?.asLong ?: 0}")
                addProperty("source", "itunes")
                addProperty("title", it.get("trackName")?.asString ?: "")
                addProperty("artist", it.get("artistName")?.asString ?: "")
                it.get("collectionName")?.asString?.let { addProperty("album", it) }
                addProperty("coverUrl", (it.get("artworkUrl100")?.asString ?: "").replace("100x100bb", "600x600bb"))
                it.get("releaseDate")?.asString?.take(10)?.let { addProperty("releaseDate", it) }
                it.get("trackTimeMillis")?.takeIf { !it.isJsonNull }?.asLong?.let { addProperty("durationSec", (it / 1000).toInt()) }
            }
        }
    }

    private fun searchNetease(query: String): List<JsonObject> {
        val url = "https://music.163.com/api/cloudsearch/pc?s=${enc(query)}&type=1&limit=8&offset=0"
        val (code, body) = getStr(url, mapOf("Accept" to "application/json", "Referer" to "https://music.163.com/"))
        if (code !in 200..299) error("NetEase HTTP $code")
        val songs = JsonParser.parseString(body).asJsonObject
            .getAsJsonObject("result")?.getAsJsonArray("songs") ?: return emptyList()
        return songs.map { el ->
            val s = el.asJsonObject
            val artists = s.getAsJsonArray("ar")?.joinToString(" / ") { it.asJsonObject.get("name")?.asString ?: "" } ?: ""
            val al = s.getAsJsonObject("al")
            val pic = al?.get("picUrl")?.asString ?: ""
            JsonObject().apply {
                addProperty("id", "netease:${s.get("id")?.asLong ?: 0}")
                addProperty("source", "netease")
                addProperty("title", s.get("name")?.asString ?: "")
                s.getAsJsonArray("tns")?.takeIf { it.size() > 0 }?.get(0)?.asString?.let { addProperty("translatedTitle", it) }
                addProperty("artist", artists)
                al?.get("name")?.asString?.let { addProperty("album", it) }
                addProperty("coverUrl", if (pic.isNotEmpty()) "$pic?param=600y600" else "")
                s.get("dt")?.takeIf { !it.isJsonNull }?.asLong?.let { addProperty("durationSec", (it / 1000).toInt()) }
            }
        }
    }

    private fun postJson(url: String, jsonBody: String, headers: Map<String, String> = emptyMap()): Pair<Int, String> {
        val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
        val rb = Request.Builder()
            .url(url)
            .post(body)
            .header("User-Agent", ua)
            .header("Accept", "application/json")
        for ((k, v) in headers) rb.header(k, v)
        resolveHttpClient().newCall(rb.build()).execute().use { res ->
            return res.code to (res.body?.string() ?: "")
        }
    }

    private fun searchQqMusic(query: String): List<JsonObject> {
        val payload = JsonObject().apply {
            add("comm", JsonObject().apply {
                addProperty("ct", "19")
                addProperty("cv", "1859")
                addProperty("uin", "0")
            })
            add("req", JsonObject().apply {
                addProperty("method", "DoSearchForQQMusicDesktop")
                addProperty("module", "music.search.SearchCgiService")
                add("param", JsonObject().apply {
                    addProperty("grp", 1)
                    addProperty("num_per_page", 8)
                    addProperty("page_num", 1)
                    addProperty("query", query)
                    addProperty("search_type", 0)
                })
            })
        }
        val (code, body) = postJson(
            "https://u.y.qq.com/cgi-bin/musicu.fcg",
            payload.toString(),
            mapOf("Referer" to "https://y.qq.com/")
        )
        if (code !in 200..299) error("QQ音乐 HTTP $code")
        val list = JsonParser.parseString(body).asJsonObject
            .getAsJsonObject("req")?.getAsJsonObject("data")?.getAsJsonObject("body")
            ?.getAsJsonObject("song")?.getAsJsonArray("list") ?: return emptyList()
        return list.mapNotNull { el ->
            val s = el.asJsonObject
            val mid = s.get("mid")?.asString?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val singers = s.getAsJsonArray("singer")?.joinToString(" / ") { it.asJsonObject.get("name")?.asString ?: "" } ?: ""
            val album = s.getAsJsonObject("album")
            val albumMid = album?.get("mid")?.asString ?: ""
            JsonObject().apply {
                addProperty("id", "qq:$mid")
                addProperty("source", "qq")
                addProperty("title", s.get("name")?.asString ?: s.get("title")?.asString ?: "")
                addProperty("artist", singers)
                album?.get("name")?.asString?.let { addProperty("album", it) }
                addProperty("coverUrl", if (albumMid.isNotEmpty()) "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg" else "")
                s.get("time_public")?.asString?.takeIf { it.isNotBlank() }?.let { addProperty("releaseDate", it) }
                s.get("interval")?.takeIf { !it.isJsonNull }?.asInt?.let { addProperty("durationSec", it) }
            }
        }
    }

    private fun scrapeQqMusic(candidate: JsonObject): JsonObject {
        val title = candidate.get("title")?.asString ?: ""
        val artist = (candidate.get("artist")?.asString ?: "").split(Regex("[/,&×]")).firstOrNull()?.trim() ?: ""
        val base = JsonObject().apply {
            addProperty("source", "qq")
            addProperty("label", "QQ 音乐歌词")
            addProperty("manualUrl", "https://y.qq.com/n/ryqq/search?w=${enc(title)}")
            addProperty("status", "empty")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
        }
        return try {
            val idStr = candidate.get("id")?.asString ?: ""
            var songMid = if (idStr.startsWith("qq:")) idStr.removePrefix("qq:") else ""
            if (songMid.isEmpty()) {
                val q = if (artist.isNotEmpty()) "$title $artist" else title
                val list = searchQqMusic(q)
                val norm = { x: String -> x.lowercase().replace(Regex("\\s+"), "") }
                val picked = list.firstOrNull { norm(it.get("title")?.asString ?: "") == norm(title) } ?: list.firstOrNull()
                songMid = picked?.get("id")?.asString?.removePrefix("qq:") ?: ""
            }
            if (songMid.isEmpty()) return base.apply { addProperty("message", "QQ 音乐未找到「$title」") }
            val pageUrl = "https://y.qq.com/n/ryqq/songDetail/$songMid"
            val (code, body) = getStr(
                "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=${enc(songMid)}&format=json&inCharset=utf8&outCharset=utf-8&g_tk=5381",
                mapOf("Accept" to "application/json", "Referer" to "https://y.qq.com/")
            )
            if (code !in 200..299) return base.apply { addProperty("url", pageUrl); addProperty("status", "error"); addProperty("message", "HTTP $code") }
            val b64 = JsonParser.parseString(body).asJsonObject.get("lyric")?.asString ?: ""
            if (b64.isBlank()) return base.apply { addProperty("url", pageUrl); addProperty("message", "QQ 音乐该曲目暂无歌词") }
            val decoded = String(java.util.Base64.getMimeDecoder().decode(b64), Charsets.UTF_8)
            val lrcMetaRe = Regex("^\\[(?:ti|ar|al|by|offset|kana|id|hash|sign|total|re|ve):[^]]*]$", RegexOption.IGNORE_CASE)
            val filtered = decoded.replace("\r\n", "\n").split("\n").filter { !lrcMetaRe.matches(it.trim()) }.joinToString("\n")
            val stanzas = textToStanzas(filtered, skipCredits = true)
            val lc = stanzas.sumOf { it.size }
            if (lc == 0) return base.apply { addProperty("url", pageUrl); addProperty("message", "歌词正文为空") }
            base.apply {
                addProperty("url", pageUrl)
                addProperty("manualUrl", pageUrl)
                addProperty("status", "ok")
                addProperty("lineCount", lc)
                add("stanzas", stanzasToJson(stanzas))
                addProperty("rawText", decoded.take(5000))
            }
        } catch (err: Throwable) {
            base.apply { addProperty("status", "error"); addProperty("message", err.message ?: err.toString()) }
        }
    }

    private fun cleanVocaWikiTitle(raw: String): String {
        return raw
            .replace(Regex("\\s*[（(]\\s*(?:feat\\.?|ft\\.?|with)\\s+[^）)]+[）)]\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(?:feat\\.?|ft\\.?)\\s+.+$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*-\\s*Single\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*[（(]\\s*(?:初音ミク|鏡音リン|鏡音レン|巡音ルカ|MEIKO|KAITO|GUMI|IA|重音テト|歌愛ユキ|flower|v flower|可不|裏命|星界|狐子|羽累|結月ゆかり|琴葉茜|琴葉葵|ずんだもん)[^）)]*[）)]\\s*$", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun normalizeVocaWikiMatchKey(s: String): String {
        val nfkc = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFKC).lowercase()
        return nfkc
            .replace(Regex("\\s*[（(]\\s*(?:feat\\.?|ft\\.?|with)\\s+[^）)]+[）)]\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*[（(]\\s*(?:曲|歌曲|vocaloid)\\s*[）)]\\s*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[\\s\\p{P}\\p{S}]+"), "")
    }

    private fun diceSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.length < 2 || b.length < 2) return 0.0
        val counts = HashMap<String, Int>()
        for (i in 0 until a.length - 1) {
            val bg = a.substring(i, i + 2)
            counts[bg] = (counts[bg] ?: 0) + 1
        }
        var hits = 0
        for (i in 0 until b.length - 1) {
            val bg = b.substring(i, i + 2)
            val c = counts[bg] ?: 0
            if (c > 0) {
                hits++
                counts[bg] = c - 1
            }
        }
        return (2.0 * hits) / ((a.length - 1) + (b.length - 1)).toDouble()
    }

    private fun isVocaWikiTitleMatch(hitTitle: String, candidates: List<String>): Boolean {
        val hit = normalizeVocaWikiMatchKey(hitTitle)
        if (hit.isEmpty()) return false
        for (cand in candidates) {
            val nc = normalizeVocaWikiMatchKey(cand)
            if (nc.isEmpty()) continue
            if (hit == nc) return true
            if (
                (hit.contains(nc) || nc.contains(hit)) &&
                minOf(hit.length, nc.length).toDouble() / maxOf(hit.length, nc.length).toDouble() >= 0.72
            ) {
                return true
            }
            if (hit.length >= 3 && nc.length >= 3 && diceSimilarity(hit, nc) >= 0.72) {
                return true
            }
        }
        return false
    }

    private fun fetchParsedVocaWikiPage(api: String, title: String): Pair<String, String>? {
        val (pc, pb) = getStr(
            "$api?action=parse&page=${enc(title)}&redirects=1&prop=text&format=json",
            mapOf("Accept" to "application/json")
        )
        if (pc !in 200..299) return null
        val root = JsonParser.parseString(pb).asJsonObject
        if (root.has("error")) return null
        val parseObj = root.getAsJsonObject("parse") ?: return null
        val html = parseObj.getAsJsonObject("text")?.get("*")?.asString ?: return null
        if (html.isBlank()) return null
        val resolvedTitle = parseObj.get("title")?.asString?.takeIf { it.isNotBlank() } ?: title
        return resolvedTitle to html
    }

    private fun scrapeVocaWiki(candidate: JsonObject): JsonObject {
        val title = candidate.get("title")?.asString?.trim() ?: ""
        val trTitle = candidate.get("translatedTitle")?.asString?.trim() ?: ""
        val base = JsonObject().apply {
            addProperty("source", "vocaWiki")
            addProperty("label", "VocaWiki (voca.wiki)")
            addProperty("manualUrl", "https://voca.wiki/index.php?search=${enc(title)}")
            addProperty("status", "empty")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
        }
        return try {
            val api = "https://voca.wiki/api.php"
            val cleaned = cleanVocaWikiTitle(title)
            val directCandidates = linkedSetOf<String>().apply {
                if (title.isNotBlank()) add(title)
                if (cleaned.isNotBlank()) add(cleaned)
                if (trTitle.isNotBlank()) add(trTitle)
            }.toList()

            val tried = mutableSetOf<String>()
            var resolvedTitle = ""
            var lastFoundTitle = ""
            var lineEls = org.jsoup.select.Elements()

            fun tryCandidate(cand: String): Boolean {
                val key = cand.trim()
                if (key.isEmpty() || !tried.add(key)) return false
                val parsed = fetchParsedVocaWikiPage(api, key) ?: return false
                val (rTitle, html) = parsed
                tried.add(rTitle)
                lastFoundTitle = rTitle
                val doc = Jsoup.parseBodyFragment(html)
                val found = doc.select(".Lyrics .Lyrics-line")
                if (found.isNotEmpty()) {
                    resolvedTitle = rTitle
                    lineEls = found
                    return true
                }
                return false
            }

            // 1. Direct lookup with &redirects=1 (handles #REDIRECT pages like プシ -> Ψ)
            for (cand in directCandidates) {
                if (tryCandidate(cand)) break
            }

            // 2. Fallback: intitle-first search API with STRICT normalized title matching
            if (lineEls.isEmpty()) {
                val exactHits = mutableListOf<String>()
                val fuzzyHits = mutableListOf<String>()
                val seenHits = mutableSetOf<String>()

                fun collectHits(srsearch: String) {
                    val (sc, sb) = getStr(
                        "$api?action=query&list=search&srsearch=${enc(srsearch)}&srlimit=6&format=json",
                        mapOf("Accept" to "application/json")
                    )
                    if (sc !in 200..299) return
                    val hits = JsonParser.parseString(sb).asJsonObject
                        .getAsJsonObject("query")?.getAsJsonArray("search") ?: return
                    for (h in hits) {
                        val ht = h.asJsonObject.get("title")?.asString?.trim() ?: continue
                        if (ht.isEmpty() || ht in seenHits) continue
                        if (!isVocaWikiTitleMatch(ht, directCandidates)) continue
                        seenHits.add(ht)
                        val hitKey = normalizeVocaWikiMatchKey(ht)
                        val isExact = directCandidates.any { normalizeVocaWikiMatchKey(it) == hitKey }
                        if (isExact) exactHits.add(ht) else fuzzyHits.add(ht)
                    }
                }

                for (term in directCandidates) {
                    collectHits("intitle:$term")
                    if (exactHits.isNotEmpty() || fuzzyHits.isNotEmpty()) break
                }
                if (exactHits.isEmpty() && fuzzyHits.isEmpty()) {
                    for (term in directCandidates) {
                        collectHits(term)
                        if (exactHits.isNotEmpty() || fuzzyHits.isNotEmpty()) break
                    }
                }

                val searchHits = exactHits + fuzzyHits
                var attempts = 0
                for (hitTitle in searchHits) {
                    if (attempts >= 3) break
                    if (hitTitle.trim() in tried) continue
                    attempts++
                    if (tryCandidate(hitTitle)) break
                }
            }

            if (lineEls.isEmpty()) {
                if (lastFoundTitle.isNotEmpty()) {
                    val pageUrl = "https://voca.wiki/wiki/${enc(lastFoundTitle.replace(" ", "_"))}"
                    return base.apply { addProperty("url", pageUrl); addProperty("manualUrl", pageUrl); addProperty("message", "页面未找到 .Lyrics 歌词区块") }
                }
                return base.apply { addProperty("message", "voca.wiki 未收录「$title」") }
            }
            val pageUrl = "https://voca.wiki/wiki/${enc(resolvedTitle.replace(" ", "_"))}"

            val stanzas = mutableListOf<List<String>>()
            val rubyLines = JsonArray()
            val cur = mutableListOf<String>()
            var hasRuby = false

            fun parseSegs(el: Element): List<RubySegmentDto> {
                val out = mutableListOf<RubySegmentDto>()
                val clean = el.clone()
                clean.select(".template-ruby-hidden, rp, sup.reference, .reference, .mw-editsection, .mw-collapsible.mw-collapsed, style, script").remove()
                fun walk(n: Node) {
                    if (n is TextNode) {
                        val t = n.wholeText
                        if (t.isNotEmpty()) out.add(RubySegmentDto(t))
                        return
                    }
                    if (n !is Element) return
                    if (n.tagName().lowercase() == "ruby") {
                        // Jsoup's select("ruby") includes `n` itself; > 1 means nested <ruby> descendants
                        if (n.select("ruby").size > 1) {
                            for (c in n.childNodes()) {
                                if (c is Element && (c.tagName().lowercase() == "rt" || c.tagName().lowercase() == "rp")) continue
                                walk(c)
                            }
                            return
                        }
                        val rb = StringBuilder()
                        val rt = StringBuilder()
                        for (c in n.childNodes()) {
                            if (c is TextNode) rb.append(c.wholeText)
                            else if (c is Element) {
                                when (c.tagName().lowercase()) {
                                    "rt" -> rt.append(c.text())
                                    "rb" -> rb.append(c.text())
                                    "rp" -> {}
                                    else -> rb.append(c.text())
                                }
                            }
                        }
                        val t = rb.toString().trim()
                        val r = rt.toString().trim()
                        if (t.isNotEmpty()) out.add(RubySegmentDto(t, r.ifEmpty { null }))
                        return
                    }
                    for (c in n.childNodes()) walk(c)
                }
                for (c in clean.childNodes()) walk(c)
                return JapaneseAnalyzer.compactRubySegments(out)
            }

            for (ln in lineEls) {
                val orig = ln.selectFirst(".Lyrics-original") ?: continue
                val segs = parseSegs(orig)
                val lineText = segs.joinToString("") { it.text }.trim()
                if (lineText.isEmpty()) {
                    if (cur.isNotEmpty()) { stanzas.add(cur.toList()); cur.clear(); rubyLines.add(JsonArray()) }
                    continue
                }
                cur.add(lineText)
                if (segs.any { !it.ruby.isNullOrEmpty() }) hasRuby = true
                rubyLines.add(segListToJson(segs))
            }
            if (cur.isNotEmpty()) stanzas.add(cur.toList())
            val lc = stanzas.sumOf { it.size }
            if (lc == 0) return base.apply { addProperty("url", pageUrl); addProperty("message", "歌词正文为空") }
            base.apply {
                addProperty("url", pageUrl)
                addProperty("manualUrl", pageUrl)
                addProperty("status", "ok")
                addProperty("hasRuby", hasRuby)
                addProperty("lineCount", lc)
                add("stanzas", stanzasToJson(stanzas))
                add("rubyLines", rubyLines)
            }
        } catch (err: Throwable) {
            base.apply { addProperty("status", "error"); addProperty("message", err.message ?: err.toString()) }
        }
    }

    private fun scrapeLyricFind(candidate: JsonObject, apiKey: String): JsonObject {
        val title = candidate.get("title")?.asString ?: ""
        val artist = (candidate.get("artist")?.asString ?: "").split(Regex("[/,&×]")).firstOrNull()?.trim() ?: ""
        val base = JsonObject().apply {
            addProperty("source", "lyricfind")
            addProperty("label", "LyricFind")
            addProperty("manualUrl", "https://lyrics.lyricfind.com/search?q=${enc(title)}")
            addProperty("status", "needs_manual")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
            addProperty("message", "未配置 LyricFind API Key，请在「设置 → 歌词源」填入或点击手动打开")
        }
        val key = apiKey.trim()
        if (key.isEmpty()) return base
        return try {
            val sUrl = "https://api.lyricfind.com/search.do?apikey=${enc(key)}&reqtype=default&searchtype=track&track=${enc(title)}" +
                (if (artist.isNotEmpty()) "&artist=${enc(artist)}" else "") + "&output=json"
            val (sc, sb) = getStr(sUrl, mapOf("Accept" to "application/json"))
            if (sc !in 200..299) return base.apply { addProperty("status", "error"); addProperty("message", "LyricFind HTTP $sc") }
            val sj = JsonParser.parseString(sb).asJsonObject
            val codeNum = sj.getAsJsonObject("response")?.get("code")?.asInt ?: 0
            if (codeNum >= 200) return base.apply { addProperty("status", "error"); addProperty("message", sj.getAsJsonObject("response")?.get("message")?.asString ?: "API code $codeNum") }
            val lfid = sj.getAsJsonArray("tracks")?.firstOrNull()?.asJsonObject?.get("lfid")?.asString ?: ""
            if (lfid.isEmpty()) return base.apply { addProperty("status", "empty"); addProperty("message", "LyricFind 未找到「$title」") }
            val (lc, lb) = getStr("https://api.lyricfind.com/lyric.do?apikey=${enc(key)}&reqtype=default&trackid=lfid:${enc(lfid)}&output=json", mapOf("Accept" to "application/json"))
            if (lc !in 200..299) return base.apply { addProperty("status", "error"); addProperty("message", "LyricFind 歌词 HTTP $lc") }
            val rawLyrics = JsonParser.parseString(lb).asJsonObject.getAsJsonObject("track")?.get("lyrics")?.asString ?: ""
            val stanzas = textToStanzas(rawLyrics)
            val cnt = stanzas.sumOf { it.size }
            if (cnt == 0) return base.apply { addProperty("status", "empty"); addProperty("message", "暂无可用歌词") }
            base.apply {
                addProperty("status", "ok")
                remove("message")
                addProperty("lineCount", cnt)
                add("stanzas", stanzasToJson(stanzas))
                addProperty("rawText", rawLyrics.take(5000))
            }
        } catch (err: Throwable) {
            base.apply { addProperty("status", "error"); addProperty("message", err.message ?: err.toString()) }
        }
    }

    private fun scrapeVocaDbBuiltIn(candidate: JsonObject): JsonObject? {
        val id = candidate.get("vocadbId")?.takeIf { !it.isJsonNull }?.asInt ?: return null
        return try {
            val (code, body) = getStr("https://vocadb.net/api/songs/$id/details", mapOf("Accept" to "application/json"))
            if (code !in 200..299) return null
            val root = JsonParser.parseString(body).asJsonObject
            val list = root.getAsJsonArray("lyricsFromParents")
                ?: root.getAsJsonObject("song")?.getAsJsonArray("lyrics") ?: return null
            val jp = list.firstOrNull { it.asJsonObject.get("cultureCode")?.asString == "ja" && !it.asJsonObject.get("value")?.asString.isNullOrBlank() }
                ?: list.firstOrNull { it.asJsonObject.get("translationType")?.asString == "Original" && !it.asJsonObject.get("value")?.asString.isNullOrBlank() }
                ?: list.firstOrNull { !it.asJsonObject.get("value")?.asString.isNullOrBlank() }
                ?: return null
            val value = jp.asJsonObject.get("value")?.asString ?: return null
            val stanzas = textToStanzas(value)
            val lc = stanzas.sumOf { it.size }
            JsonObject().apply {
                addProperty("source", "vocadb")
                addProperty("label", "VocaDB 内置歌词")
                addProperty("url", jp.asJsonObject.get("url")?.asString ?: "https://vocadb.net/S/$id")
                addProperty("manualUrl", "https://vocadb.net/S/$id")
                addProperty("status", if (lc > 0) "ok" else "empty")
                addProperty("hasRuby", false)
                addProperty("lineCount", lc)
                add("stanzas", stanzasToJson(stanzas))
            }
        } catch (_: Throwable) { null }
    }

    private fun detectImageExtFromMagic(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        // JPEG: FF D8 FF
        if ((bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
        ) return ".jpg"
        // PNG: 89 50 4E 47
        if ((bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1].toInt() == 0x50 &&
            bytes[2].toInt() == 0x4E &&
            bytes[3].toInt() == 0x47
        ) return ".png"
        // GIF: GIF8
        if (bytes[0].toInt() == 0x47 &&
            bytes[1].toInt() == 0x49 &&
            bytes[2].toInt() == 0x46 &&
            bytes[3].toInt() == 0x38
        ) return ".gif"
        // WebP: RIFF....WEBP
        if (bytes[0].toInt() == 0x52 &&
            bytes[1].toInt() == 0x49 &&
            bytes[2].toInt() == 0x46 &&
            bytes[3].toInt() == 0x46 &&
            bytes[8].toInt() == 0x57 &&
            bytes[9].toInt() == 0x45 &&
            bytes[10].toInt() == 0x42 &&
            bytes[11].toInt() == 0x50
        ) return ".webp"
        return null
    }

    private fun writeCoverAtomically(hash: String, ext: String, bytes: ByteArray): String {
        localDb.coversDir.mkdirs()
        val dst = File(localDb.coversDir, "$hash$ext")
        val tmp = File(localDb.coversDir, "$hash$ext.${UUID.randomUUID().toString().take(8)}.tmp")
        try {
            tmp.writeBytes(bytes)
            if (dst.exists()) dst.delete()
            if (!tmp.renameTo(dst)) {
                tmp.copyTo(dst, overwrite = true)
                tmp.delete()
            }
        } catch (err: Throwable) {
            runCatching { tmp.delete() }
            throw err
        }
        return "/covers/$hash$ext"
    }

    private fun isExistingLocalCoverValid(coverUrl: String): Boolean {
        if (!coverUrl.startsWith("/covers/")) return false
        val rel = coverUrl.removePrefix("/covers/").trimStart('/')
        if (rel.isBlank() || rel.contains("..") || rel.contains('\\')) return false
        val f = File(localDb.coversDir, rel)
        return f.exists() && f.isFile && f.length() >= 200L
    }

    private fun fetchImageBytes(client: OkHttpClient, coverUrl: String): Pair<String, ByteArray>? {
        return try {
            val req = Request.Builder().url(coverUrl).header("User-Agent", ua).build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val ct = res.header("Content-Type") ?: ""
                val bytes = res.body?.bytes() ?: return null
                if (bytes.size < 200) return null
                val magicExt = detectImageExtFromMagic(bytes)
                val mimeIsImage = ct.startsWith("image/", ignoreCase = true)
                if (magicExt == null && !mimeIsImage) return null
                val ext = magicExt ?: when {
                    ct.contains("png", ignoreCase = true) -> ".png"
                    ct.contains("webp", ignoreCase = true) -> ".webp"
                    ct.contains("gif", ignoreCase = true) -> ".gif"
                    else -> ".jpg"
                }
                ext to bytes
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun downloadCoverLocally(coverUrl: String?): String {
        if (coverUrl.isNullOrBlank()) return ""
        val trimmed = coverUrl.trim()
        if (trimmed.startsWith("/covers/")) {
            return if (isExistingLocalCoverValid(trimmed)) trimmed else ""
        }
        val candidates = buildList {
            add(trimmed)
            if (trimmed.contains("600x600bb")) {
                add(trimmed.replace("600x600bb", "300x300bb"))
                add(trimmed.replace("600x600bb", "100x100bb"))
            }
        }.distinct()
        return try {
            var fetched: Pair<String, ByteArray>? = null
            for (cand in candidates) {
                fetched = fetchImageBytes(resolveHttpClient(), cand)
                    ?: fetchImageBytes(directHttp, cand)
                if (fetched != null) break
            }
            if (fetched == null) return trimmed
            val (ext, bytes) = fetched
            val hash = MessageDigest.getInstance("SHA-1")
                .digest(trimmed.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }.take(14)
            writeCoverAtomically(hash, ext, bytes)
        } catch (_: Throwable) {
            trimmed
        }
    }

    fun localizeCoverUrl(coverUrl: String?): String {
        val trimmed = coverUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("/covers/")) {
            return if (isExistingLocalCoverValid(trimmed)) trimmed else ""
        }
        if (trimmed.startsWith("data:image/", ignoreCase = true)) {
            val comma = trimmed.indexOf(',')
            if (comma <= 0) return trimmed
            return try {
                val header = trimmed.substring(0, comma).lowercase()
                val payload = trimmed.substring(comma + 1).replace(Regex("\\s+"), "")
                val bytes = java.util.Base64.getDecoder().decode(payload)
                if (bytes.size >= 200) {
                    val ext = detectImageExtFromMagic(bytes) ?: when {
                        header.contains("png") -> ".png"
                        header.contains("webp") -> ".webp"
                        header.contains("gif") -> ".gif"
                        else -> ".jpg"
                    }
                    val hash = MessageDigest.getInstance("SHA-1")
                        .digest(bytes)
                        .joinToString("") { "%02x".format(it) }.take(14)
                    writeCoverAtomically(hash, ext, bytes)
                } else trimmed
            } catch (_: Throwable) {
                trimmed
            }
        }
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return downloadCoverLocally(trimmed)
        }
        return trimmed
    }

    private fun splitRubyLinesIntoStanzas(rawLines: List<List<RubySegmentDto>>): Pair<List<List<String>>, JsonArray> {
        val stanzas = mutableListOf<List<String>>()
        val rubyLines = JsonArray()
        val cur = mutableListOf<String>()
        for (segs in rawLines) {
            val text = segs.joinToString("") { it.text }.trim()
            if (text.isEmpty()) {
                if (cur.isNotEmpty()) {
                    stanzas.add(cur.toList())
                    cur.clear()
                    rubyLines.add(JsonArray())
                }
                continue
            }
            val cleaned = JapaneseAnalyzer.compactRubySegments(segs).toMutableList()
            while (cleaned.isNotEmpty() && cleaned.first().ruby.isNullOrEmpty() && cleaned.first().text.isBlank()) {
                cleaned.removeAt(0)
            }
            if (cleaned.isNotEmpty() && cleaned.first().ruby.isNullOrEmpty()) {
                val t = cleaned.first().text.trimStart()
                if (t.isEmpty()) cleaned.removeAt(0) else cleaned[0] = cleaned[0].copy(text = t)
            }
            while (cleaned.isNotEmpty() && cleaned.last().ruby.isNullOrEmpty() && cleaned.last().text.isBlank()) {
                cleaned.removeAt(cleaned.lastIndex)
            }
            if (cleaned.isNotEmpty() && cleaned.last().ruby.isNullOrEmpty()) {
                val t = cleaned.last().text.trimEnd()
                if (t.isEmpty()) cleaned.removeAt(cleaned.lastIndex) else cleaned[cleaned.lastIndex] = cleaned.last().copy(text = t)
            }
            cur.add(text)
            rubyLines.add(segListToJson(cleaned))
        }
        if (cur.isNotEmpty()) stanzas.add(cur.toList())
        while (rubyLines.size() > 0 && rubyLines.get(rubyLines.size() - 1).isJsonArray &&
            rubyLines.get(rubyLines.size() - 1).asJsonArray.size() == 0
        ) {
            rubyLines.remove(rubyLines.size() - 1)
        }
        return stanzas to rubyLines
    }

    private fun parseHtmlNodesToRubyLines(nodes: List<Node>): List<List<RubySegmentDto>> {
        val lines = mutableListOf(mutableListOf<RubySegmentDto>())
        fun pushText(text: String) {
            val parts = text.replace("\r", "").split("\n")
            parts.forEachIndexed { idx, part ->
                if (idx > 0) lines.add(mutableListOf())
                if (part.isNotEmpty()) lines.last().add(RubySegmentDto(part))
            }
        }
        fun walk(node: Node) {
            if (node is TextNode) {
                pushText(node.wholeText)
                return
            }
            if (node !is Element) return
            val tag = node.tagName().lowercase()
            if (tag == "br") {
                lines.add(mutableListOf())
                return
            }
            if (tag == "ruby") {
                val baseParts = StringBuilder()
                val rtParts = StringBuilder()
                for (child in node.childNodes()) {
                    if (child is TextNode) {
                        baseParts.append(child.wholeText)
                    } else if (child is Element) {
                        when (child.tagName().lowercase()) {
                            "rt" -> rtParts.append(child.text())
                            "rp" -> {}
                            else -> baseParts.append(child.text())
                        }
                    }
                }
                val t = baseParts.toString().trim()
                val r = rtParts.toString().trim()
                if (t.isNotEmpty()) lines.last().add(RubySegmentDto(t, r.ifEmpty { null }))
                return
            }
            if (tag == "script" || tag == "style") return
            val isBlock = tag == "p" || tag == "div" || tag == "li"
            if (isBlock && lines.last().isNotEmpty()) lines.add(mutableListOf())
            for (child in node.childNodes()) walk(child)
            if (isBlock && lines.last().isNotEmpty()) lines.add(mutableListOf())
        }
        for (n in nodes) walk(n)
        return lines
    }

    internal fun parseHmikuHtmlToStanzas(pageHtml: String): Pair<List<List<String>>, JsonArray> {
        val doc = Jsoup.parse(pageHtml)
        val body = doc.selectFirst("#wikibody") ?: return emptyList<List<String>>() to JsonArray()
        val lyricsHeading = body.select("h2, h3, h4").firstOrNull { it.text().trim().contains("歌詞") }
            ?: return emptyList<List<String>>() to JsonArray()
        val collected = mutableListOf<Node>()
        var cur = lyricsHeading.nextElementSibling()
        while (cur != null) {
            val tag = cur.tagName().lowercase()
            if (tag == "h2" || tag == "h3" || tag == "h4") {
                val ht = cur.text().trim()
                if (ht.isNotEmpty() && !ht.contains("歌詞")) break
            }
            collected.add(cur)
            cur = cur.nextElementSibling()
        }
        return splitRubyLinesIntoStanzas(parseHtmlNodesToRubyLines(collected))
    }

    private fun scrapeHmiku(candidate: JsonObject): JsonObject {
        val title = candidate.get("title")?.asString?.trim() ?: ""
        val artist = candidate.get("artist")?.asString?.trim() ?: ""
        val searchUrl = "https://w.atwiki.jp/hmiku/search?andor=and&keyword=${enc(title)}"
        val base = JsonObject().apply {
            addProperty("source", "hmiku")
            addProperty("label", "初音ミク Wiki")
            addProperty("manualUrl", searchUrl)
            addProperty("status", "empty")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
        }
        return try {
            val (sc, searchHtml) = getStr(searchUrl)
            if (sc == 403 || sc == 503) {
                return base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "HTTP $sc 拦截验证，请在浏览器打开后手动复制歌词/HTML")
                }
            }
            if (sc !in 200..299) {
                return base.apply { addProperty("status", "error"); addProperty("message", "搜索 HTTP $sc") }
            }
            if (isChallengePage(searchHtml)) {
                return base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "检测到 Cloudflare 验证，请点击「手动打开」完成验证并粘贴歌词")
                }
            }
            val sDoc = Jsoup.parse(searchHtml)
            val pageRe = Regex("/hmiku/pages/\\d+\\.html")
            val candidates = mutableListOf<Pair<String, String>>()
            sDoc.select("#wikibody a, .search-result a, main a").forEach { el ->
                val href = el.attr("href")
                val text = el.text().trim()
                if (pageRe.containsMatchIn(href) && text.isNotEmpty()) {
                    val fullHref = when {
                        href.startsWith("http") -> href
                        href.startsWith("//") -> "https:$href"
                        else -> "https://w.atwiki.jp$href"
                    }
                    candidates.add(fullHref to text)
                }
            }
            val norm = { s: String -> s.lowercase().replace(Regex("\\s+"), "") }
            val nt = norm(title)
            val chosen = candidates.firstOrNull { norm(it.second) == nt }
                ?: candidates.firstOrNull { norm(it.second).contains(nt) }
                ?: candidates.firstOrNull()
                ?: return base.apply {
                    addProperty("message", "未找到「$title」词条${if (artist.isNotEmpty()) " ($artist)" else ""}")
                }
            val targetHref = chosen.first
            val (pc, pageHtml) = getStr(targetHref)
            if (pc == 403 || pc == 503) {
                return base.apply {
                    addProperty("url", targetHref)
                    addProperty("manualUrl", targetHref)
                    addProperty("status", "needs_manual")
                    addProperty("message", "页面 HTTP $pc，请手动打开验证并复制歌词")
                }
            }
            if (pc !in 200..299) {
                return base.apply {
                    addProperty("url", targetHref)
                    addProperty("manualUrl", targetHref)
                    addProperty("status", "error")
                    addProperty("message", "页面 HTTP $pc")
                }
            }
            if (isChallengePage(pageHtml)) {
                return base.apply {
                    addProperty("url", targetHref)
                    addProperty("manualUrl", targetHref)
                    addProperty("status", "needs_manual")
                    addProperty("message", "检测到 Cloudflare 验证，请手动打开验证并粘贴歌词")
                }
            }
            val (stanzas, rubyLines) = parseHmikuHtmlToStanzas(pageHtml)
            val lc = stanzas.sumOf { it.size }
            if (lc == 0) {
                return base.apply {
                    addProperty("url", targetHref)
                    addProperty("manualUrl", targetHref)
                    addProperty("message", "词条中未找到有效「歌詞」内容")
                }
            }
            val hasRuby = rubyLines.any { rl ->
                rl.isJsonArray && rl.asJsonArray.any { it.isJsonObject && !it.asJsonObject.get("ruby")?.asString.isNullOrEmpty() }
            }
            base.apply {
                addProperty("url", targetHref)
                addProperty("manualUrl", targetHref)
                addProperty("status", "ok")
                addProperty("hasRuby", hasRuby)
                addProperty("lineCount", lc)
                add("stanzas", stanzasToJson(stanzas))
                add("rubyLines", rubyLines)
            }
        } catch (err: Throwable) {
            if (isTimeoutError(err)) {
                base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "连接超时（可在浏览器手动打开并粘贴歌词）")
                }
            } else {
                base.apply {
                    addProperty("status", "error")
                    addProperty("message", err.message ?: err.toString())
                }
            }
        }
    }

    internal fun parseVocaloidWikiHtmlToStanzas(html: String): Pair<List<List<String>>, JsonArray> {
        val doc = Jsoup.parseBodyFragment(html)
        val bestTable = doc.select("table").firstOrNull { t ->
            val headerText = t.selectFirst("tr")?.text()?.lowercase() ?: ""
            headerText.contains("japanese") || headerText.contains("romaji") || headerText.contains("lyrics")
        } ?: return emptyList<List<String>>() to JsonArray()

        val rows = bestTable.select("tr")
        if (rows.isEmpty()) return emptyList<List<String>>() to JsonArray()
        val firstCells = rows[0].select("th, td")
        val jpColIdx = firstCells.indexOfFirst { it.text().lowercase().contains("japanese") }.takeIf { it >= 0 } ?: 0

        val stanzas = mutableListOf<List<String>>()
        val rubyLines = JsonArray()
        val cur = mutableListOf<String>()

        for (i in 1 until rows.size) {
            val cells = rows[i].select("td")
            if (cells.isEmpty()) continue
            val cell = cells[minOf(jpColIdx, cells.lastIndex)]
            val parsedLines = parseHtmlNodesToRubyLines(cell.childNodes())
            for (segs in parsedLines) {
                val text = segs.joinToString("") { it.text }.trim()
                if (text.isEmpty()) {
                    if (cur.isNotEmpty()) {
                        stanzas.add(cur.toList())
                        cur.clear()
                        rubyLines.add(JsonArray())
                    }
                    continue
                }
                cur.add(text)
                rubyLines.add(segListToJson(JapaneseAnalyzer.compactRubySegments(segs)))
            }
            if (cur.isNotEmpty()) {
                stanzas.add(cur.toList())
                cur.clear()
                rubyLines.add(JsonArray())
            }
        }
        while (rubyLines.size() > 0 && rubyLines.get(rubyLines.size() - 1).isJsonArray &&
            rubyLines.get(rubyLines.size() - 1).asJsonArray.size() == 0
        ) {
            rubyLines.remove(rubyLines.size() - 1)
        }
        return stanzas to rubyLines
    }

    private fun scrapeVocaloidWiki(candidate: JsonObject): JsonObject {
        val title = candidate.get("title")?.asString?.trim() ?: ""
        val manualUrl = "https://vocaloidlyrics.miraheze.org/wiki/Special:Search?search=${enc(title)}"
        val base = JsonObject().apply {
            addProperty("source", "vocaloidWiki")
            addProperty("label", "Vocaloid Lyrics Wiki")
            addProperty("manualUrl", manualUrl)
            addProperty("status", "empty")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
        }
        return try {
            val api = "https://vocaloidlyrics.miraheze.org/w/api.php"
            val (sc, rawSearch) = getStr(
                "$api?action=query&list=search&srsearch=${enc(title)}&srlimit=5&format=json",
                mapOf("Accept" to "application/json")
            )
            if (sc == 403 || sc == 503) {
                return base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "检测到 Cloudflare 拦截 ($sc)，请点击「手动打开」完成验证并粘贴歌词/HTML")
                }
            }
            if (sc !in 200..299) {
                return base.apply { addProperty("status", "error"); addProperty("message", "API HTTP $sc") }
            }
            if (isChallengePage(rawSearch)) {
                return base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "检测到 Cloudflare 验证，请点击「手动打开」完成验证并粘贴歌词/HTML")
                }
            }
            val results = JsonParser.parseString(rawSearch).asJsonObject
                .getAsJsonObject("query")?.getAsJsonArray("search")
            if (results == null || results.size() == 0) {
                return base.apply { addProperty("message", "未找到「$title」词条") }
            }
            val pageTitle = results[0].asJsonObject.get("title")?.asString ?: ""
            val pageUrl = "https://vocaloidlyrics.miraheze.org/wiki/${enc(pageTitle.replace(" ", "_"))}"
            val (pc, parseBody) = getStr(
                "$api?action=parse&page=${enc(pageTitle)}&prop=text&format=json",
                mapOf("Accept" to "application/json")
            )
            if (pc == 403 || pc == 503) {
                return base.apply {
                    addProperty("url", pageUrl)
                    addProperty("manualUrl", pageUrl)
                    addProperty("status", "needs_manual")
                    addProperty("message", "检测到 Cloudflare 拦截 ($pc)，请手动打开验证并粘贴歌词/HTML")
                }
            }
            if (pc !in 200..299) {
                return base.apply {
                    addProperty("url", pageUrl)
                    addProperty("status", "error")
                    addProperty("message", "解析 HTTP $pc")
                }
            }
            val html = JsonParser.parseString(parseBody).asJsonObject
                .getAsJsonObject("parse")?.getAsJsonObject("text")?.get("*")?.asString ?: ""
            if (html.isBlank()) {
                return base.apply { addProperty("url", pageUrl); addProperty("message", "页面正文为空") }
            }
            val (stanzas, rubyLines) = parseVocaloidWikiHtmlToStanzas(html)
            val lc = stanzas.sumOf { it.size }
            if (lc == 0) {
                return base.apply { addProperty("url", pageUrl); addProperty("message", "未找到有效歌词对照表") }
            }
            val hasRuby = rubyLines.any { rl ->
                rl.isJsonArray && rl.asJsonArray.any { it.isJsonObject && !it.asJsonObject.get("ruby")?.asString.isNullOrEmpty() }
            }
            base.apply {
                addProperty("url", pageUrl)
                addProperty("manualUrl", pageUrl)
                addProperty("status", "ok")
                addProperty("hasRuby", hasRuby)
                addProperty("lineCount", lc)
                add("stanzas", stanzasToJson(stanzas))
                add("rubyLines", rubyLines)
            }
        } catch (err: Throwable) {
            if (isTimeoutError(err)) {
                base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "连接超时，请手动打开并粘贴歌词")
                }
            } else {
                base.apply {
                    addProperty("status", "error")
                    addProperty("message", err.message ?: err.toString())
                }
            }
        }
    }

    internal fun parseUtatenHtmlToStanzas(pageHtml: String): Pair<List<List<String>>, JsonArray> {
        val doc = Jsoup.parse(pageHtml)
        val container = doc.selectFirst(".lyricBody .hiragana") ?: return emptyList<List<String>>() to JsonArray()
        val lines = mutableListOf(mutableListOf<RubySegmentDto>())
        for (node in container.childNodes()) {
            when (node) {
                is TextNode -> {
                    val parts = node.wholeText.replace("\r", "").split("\n")
                    parts.forEachIndexed { idx, p ->
                        if (idx > 0) lines.add(mutableListOf())
                        if (p.isNotEmpty()) lines.last().add(RubySegmentDto(p))
                    }
                }
                is Element -> {
                    val tag = node.tagName().lowercase()
                    if (tag == "br") {
                        lines.add(mutableListOf())
                    } else if (node.hasClass("ruby")) {
                        val rb = node.selectFirst(".rb")?.text()?.trim() ?: ""
                        val rt = node.selectFirst(".rt")?.text()?.trim() ?: ""
                        if (rb.isNotEmpty()) lines.last().add(RubySegmentDto(rb, rt.ifEmpty { null }))
                    } else {
                        val txt = node.text()
                        if (txt.isNotEmpty()) lines.last().add(RubySegmentDto(txt))
                    }
                }
            }
        }
        return splitRubyLinesIntoStanzas(lines)
    }

    private fun scrapeUtaten(candidate: JsonObject): JsonObject {
        val title = candidate.get("title")?.asString?.trim() ?: ""
        val firstArtist = (candidate.get("artist")?.asString ?: "").split(Regex("[/,]")).firstOrNull()?.trim() ?: ""
        val searchUrl = "https://utaten.com/search?title=${enc(title)}" +
            if (firstArtist.isNotEmpty()) "&artist_name=${enc(firstArtist)}" else ""
        val base = JsonObject().apply {
            addProperty("source", "utaten")
            addProperty("label", "UtaTen 标音库")
            addProperty("manualUrl", "https://utaten.com/search?title=${enc(title)}")
            addProperty("status", "empty")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
        }
        return try {
            var (sc, searchHtml) = getStr(searchUrl)
            if (sc == 403 || sc == 503) {
                return base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "UtaTen 需要手动验证，请打开网页并粘贴含 Ruby 的歌词 HTML 或正文")
                }
            }
            if (sc !in 200..299) {
                return base.apply { addProperty("status", "error"); addProperty("message", "搜索 HTTP $sc") }
            }
            if (searchHtml.isBlank() || isChallengePage(searchHtml)) {
                return base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "UtaTen 返回空页或验证拦截，请点击「手动打开」复制标音歌词粘贴进来")
                }
            }
            var firstHref = Jsoup.parse(searchHtml).selectFirst("a[href^=/lyric/]")?.attr("href") ?: ""
            if (firstHref.isEmpty() && firstArtist.isNotEmpty()) {
                val (sc2, html2) = getStr("https://utaten.com/search?title=${enc(title)}")
                if (sc2 in 200..299 && html2.isNotBlank() && !isChallengePage(html2)) {
                    firstHref = Jsoup.parse(html2).selectFirst("a[href^=/lyric/]")?.attr("href") ?: ""
                }
            }
            if (firstHref.isEmpty()) {
                return base.apply { addProperty("message", "UtaTen 未找到「$title」") }
            }
            val pageUrl = if (firstHref.startsWith("http")) firstHref else "https://utaten.com$firstHref"
            val (pc, pageHtml) = getStr(pageUrl)
            if (pc == 403 || pc == 503 || isChallengePage(pageHtml)) {
                return base.apply {
                    addProperty("url", pageUrl)
                    addProperty("manualUrl", pageUrl)
                    addProperty("status", "needs_manual")
                    addProperty("message", "UtaTen 页面需要手动验证，请打开网页复制标音歌词")
                }
            }
            if (pc !in 200..299) {
                return base.apply {
                    addProperty("url", pageUrl)
                    addProperty("status", "error")
                    addProperty("message", "页面 HTTP $pc")
                }
            }
            val (stanzas, rubyLines) = parseUtatenHtmlToStanzas(pageHtml)
            val lc = stanzas.sumOf { it.size }
            if (lc == 0) {
                return base.apply {
                    addProperty("url", pageUrl)
                    addProperty("manualUrl", pageUrl)
                    addProperty("message", "未找到有效 .hiragana 标音歌词")
                }
            }
            val hasRuby = rubyLines.any { rl ->
                rl.isJsonArray && rl.asJsonArray.any { it.isJsonObject && !it.asJsonObject.get("ruby")?.asString.isNullOrEmpty() }
            }
            base.apply {
                addProperty("url", pageUrl)
                addProperty("manualUrl", pageUrl)
                addProperty("status", "ok")
                addProperty("hasRuby", hasRuby)
                addProperty("lineCount", lc)
                add("stanzas", stanzasToJson(stanzas))
                add("rubyLines", rubyLines)
            }
        } catch (err: Throwable) {
            if (isTimeoutError(err)) {
                base.apply {
                    addProperty("status", "needs_manual")
                    addProperty("message", "连接超时，请手动打开并粘贴歌词")
                }
            } else {
                base.apply {
                    addProperty("status", "error")
                    addProperty("message", err.message ?: err.toString())
                }
            }
        }
    }

    fun scrapeSongFull(
        candidate: JsonObject,
        sourceOrder: List<String>,
        enabledSources: Set<String> = setOf("vocaWiki", "hmiku", "vocaloidWiki", "qq", "netease", "lrclib", "youtube", "vocadb", "utaten"),
        lyricfindApiKey: String = ""
    ): JsonObject {
        val activeOrder = mutableListOf<String>()
        sourceOrder.forEach { if (it in enabledSources && it !in activeOrder) activeOrder.add(it) }
        enabledSources.forEach { if (it !in activeOrder) activeOrder.add(it) }

        val (snapshots, localCover) = runBlocking(Dispatchers.IO) {
            supervisorScope {
                val coverDeferred = async { downloadCoverLocally(candidate.get("coverUrl")?.asString) }
                val sourceDeferreds = activeOrder.map { src ->
                    async {
                        when (src) {
                            "vocaWiki" -> scrapeVocaWiki(candidate)
                            "qq" -> scrapeQqMusic(candidate)
                            "lrclib" -> scrapeLrclib(candidate)
                            "netease" -> scrapeNetease(candidate)
                            "youtube" -> scrapeYouTube(candidate.get("youtubeUrl")?.asString)
                            "vocadb" -> scrapeVocaDbBuiltIn(candidate)
                            "hmiku" -> scrapeHmiku(candidate)
                            "vocaloidWiki" -> scrapeVocaloidWiki(candidate)
                            "utaten" -> scrapeUtaten(candidate)
                            "lyricfind" -> scrapeLyricFind(candidate, lyricfindApiKey)
                            else -> null
                        }
                    }
                }
                val list = sourceDeferreds.mapNotNull { it.await() }
                list to coverDeferred.await()
            }
        }

        val chosen = activeOrder.firstNotNullOfOrNull { src ->
            snapshots.firstOrNull {
                it.get("source")?.asString == src &&
                    it.get("status")?.asString == "ok" &&
                    (it.get("lineCount")?.asInt ?: 0) > 0
            }
        } ?: snapshots.firstOrNull {
            it.get("status")?.asString == "ok" &&
                (it.get("lineCount")?.asInt ?: 0) > 0
        }

        val snapArr = JsonArray().apply { snapshots.forEach { add(it) } }
        val blocks = if (chosen != null) buildBlocksFromSnapshot(chosen, snapArr) else JsonArray()
        val sourceUrls = JsonObject().apply {
            candidate.get("youtubeUrl")?.asString?.takeIf { it.isNotBlank() }?.let { addProperty("youtube", it) }
            snapshots.forEach { s ->
                val src = s.get("source")?.asString ?: return@forEach
                val u = s.get("url")?.asString ?: s.get("manualUrl")?.asString ?: return@forEach
                addProperty(src, u)
            }
        }

        return JsonObject().apply {
            add("candidate", candidate)
            addProperty("localCoverUrl", localCover)
            addProperty("selectedSource", chosen?.get("source")?.asString ?: "none")
            add("blocks", blocks)
            add("sourceUrls", sourceUrls)
            add("scrapedSources", snapArr)
        }
    }

    private fun makeNeedsManualSnapshot(source: String, label: String, manualUrl: String) = JsonObject().apply {
        addProperty("source", source)
        addProperty("label", label)
        addProperty("manualUrl", manualUrl)
        addProperty("status", "needs_manual")
        addProperty("message", "请在浏览器打开并粘贴歌词 / HTML")
        addProperty("hasRuby", false)
        addProperty("lineCount", 0)
        add("stanzas", JsonArray())
    }

    private val tsRegex = Regex("\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?]")
    private val creditRegex = Regex("^(?:作词|作曲|编曲|制作人|混音|母带|调校|调声|演唱|歌手|词|曲|編曲|作詞|唄|歌|illust|movie|mix|mastering|vocal)\\s*[:：]", RegexOption.IGNORE_CASE)

    private fun textToStanzas(text: String, skipCredits: Boolean = false): List<List<String>> {
        val stanzas = mutableListOf<List<String>>()
        val cur = mutableListOf<String>()
        for (raw in text.replace("\r\n", "\n").replace("\r", "\n").split("\n")) {
            val cleaned = raw.replace(tsRegex, "").trim()
            if (cleaned.isEmpty()) {
                if (cur.isNotEmpty()) { stanzas.add(cur.toList()); cur.clear() }
                continue
            }
            if (skipCredits && creditRegex.containsMatchIn(cleaned)) continue
            cur.add(cleaned)
        }
        if (cur.isNotEmpty()) stanzas.add(cur.toList())
        return stanzas
    }

    private fun stanzasToJson(stanzas: List<List<String>>) = JsonArray().apply {
        for (s in stanzas) add(JsonArray().apply { s.forEach { add(it) } })
    }

    private fun scrapeLrclib(candidate: JsonObject): JsonObject {
        val title = candidate.get("title")?.asString ?: ""
        val artist = (candidate.get("artist")?.asString ?: "").split(Regex("[/,&×]")).firstOrNull()?.trim() ?: ""
        val base = JsonObject().apply {
            addProperty("source", "lrclib")
            addProperty("label", "LRCLIB（匹配 iTunes 元数据）")
            addProperty("manualUrl", "https://lrclib.net/")
            addProperty("status", "empty")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
        }
        return try {
            val q = if (artist.isNotEmpty()) "$title $artist" else title
            val (code, body) = getStr("https://lrclib.net/api/search?q=${enc(q)}", mapOf("Accept" to "application/json"))
            var list = if (code in 200..299) JsonParser.parseString(body).asJsonArray else JsonArray()
            if (list.size() == 0 && artist.isNotEmpty()) {
                val (c2, b2) = getStr("https://lrclib.net/api/search?q=${enc(title)}", mapOf("Accept" to "application/json"))
                if (c2 in 200..299) list = JsonParser.parseString(b2).asJsonArray
            }
            val track = list.map { it.asJsonObject }.firstOrNull {
                it.get("instrumental")?.asBoolean != true &&
                    (!it.get("plainLyrics")?.asString.isNullOrBlank() || !it.get("syncedLyrics")?.asString.isNullOrBlank())
            } ?: return base.apply { addProperty("message", "LRCLIB 未找到「$title」") }
            val raw = track.get("plainLyrics")?.asString?.takeIf { it.isNotBlank() } ?: track.get("syncedLyrics")?.asString ?: ""
            val stanzas = textToStanzas(raw)
            val lc = stanzas.sumOf { it.size }
            if (lc == 0) return base
            base.apply {
                addProperty("url", "https://lrclib.net/api/get/${track.get("id")?.asLong}")
                addProperty("status", "ok")
                addProperty("lineCount", lc)
                add("stanzas", stanzasToJson(stanzas))
                addProperty("rawText", raw.take(5000))
            }
        } catch (err: Throwable) {
            base.apply { addProperty("status", "error"); addProperty("message", err.message ?: err.toString()) }
        }
    }

    private fun scrapeNetease(candidate: JsonObject): JsonObject {
        val title = candidate.get("title")?.asString ?: ""
        val artist = (candidate.get("artist")?.asString ?: "").split(Regex("[/,&×]")).firstOrNull()?.trim() ?: ""
        val base = JsonObject().apply {
            addProperty("source", "netease")
            addProperty("label", "网易云音乐歌词")
            addProperty("manualUrl", "https://music.163.com/#/search/m/?s=${enc(title)}")
            addProperty("status", "empty")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
        }
        return try {
            val idStr = candidate.get("id")?.asString ?: ""
            var songId = if (idStr.startsWith("netease:")) idStr.removePrefix("netease:") else ""
            if (songId.isEmpty()) {
                val q = if (artist.isNotEmpty()) "$title $artist" else title
                val (sc, sb) = getStr("https://music.163.com/api/cloudsearch/pc?s=${enc(q)}&type=1&limit=5&offset=0", mapOf("Referer" to "https://music.163.com/"))
                if (sc in 200..299) {
                    val songs = JsonParser.parseString(sb).asJsonObject.getAsJsonObject("result")?.getAsJsonArray("songs")
                    if (songs != null && songs.size() > 0) songId = songs.get(0).asJsonObject.get("id")?.asLong?.toString() ?: ""
                }
            }
            if (songId.isEmpty()) return base.apply { addProperty("message", "网易云未找到「$title」") }
            val (lc, lb) = getStr("https://music.163.com/api/song/lyric?id=$songId&lv=1&tv=1", mapOf("Referer" to "https://music.163.com/"))
            if (lc !in 200..299) return base.apply { addProperty("status", "error"); addProperty("message", "HTTP $lc") }
            val lrc = JsonParser.parseString(lb).asJsonObject.getAsJsonObject("lrc")?.get("lyric")?.asString ?: ""
            val stanzas = textToStanzas(lrc, skipCredits = true)
            val lineCount = stanzas.sumOf { it.size }
            if (lineCount == 0) return base
            base.apply {
                addProperty("url", "https://music.163.com/song?id=$songId")
                addProperty("manualUrl", "https://music.163.com/song?id=$songId")
                addProperty("status", "ok")
                addProperty("lineCount", lineCount)
                add("stanzas", stanzasToJson(stanzas))
                addProperty("rawText", lrc.take(5000))
            }
        } catch (err: Throwable) {
            base.apply { addProperty("status", "error"); addProperty("message", err.message ?: err.toString()) }
        }
    }

    private fun scrapeYouTube(youtubeUrl: String?): JsonObject {
        val base = JsonObject().apply {
            addProperty("source", "youtube")
            addProperty("label", "YouTube 简介区")
            if (!youtubeUrl.isNullOrBlank()) addProperty("url", youtubeUrl)
            addProperty("status", "empty")
            addProperty("hasRuby", false)
            addProperty("lineCount", 0)
            add("stanzas", JsonArray())
        }
        if (youtubeUrl.isNullOrBlank()) return base
        return try {
            val (code, html) = getStr(youtubeUrl)
            if (code !in 200..299) return base.apply { addProperty("status", "error"); addProperty("message", "HTTP $code") }
            val m = Regex("\"shortDescription\":\"((?:\\\\.|[^\"])*)\"").find(html) ?: return base
            val desc = JsonParser.parseString("\"${m.groupValues[1]}\"").asString
            val stanzas = textToStanzas(desc)
            val lc = stanzas.sumOf { it.size }
            if (lc < 4) return base
            base.apply {
                addProperty("status", "ok")
                addProperty("lineCount", lc)
                add("stanzas", stanzasToJson(stanzas))
                addProperty("rawText", desc.take(5000))
            }
        } catch (err: Throwable) {
            base.apply { addProperty("status", "error"); addProperty("message", err.message ?: err.toString()) }
        }
    }

    fun parseManualPastedLyrics(content: String, label: String, existingSnapshots: JsonArray): JsonObject {
        val trimmed = content.trim()
        val hasHtml = Regex("<\\s*(ruby|span|br|p|div)\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        val rawLines = mutableListOf(mutableListOf<RubySegmentDto>())

        if (hasHtml) {
            val doc = Jsoup.parseBodyFragment("<div id=\"__root__\">$trimmed</div>")
            doc.select("#__root__ .template-ruby-hidden, #__root__ rp, #__root__ sup.reference, #__root__ .reference, #__root__ .mw-editsection, #__root__ .mw-collapsible.mw-collapsed, #__root__ style, #__root__ script").remove()
            fun pushText(txt: String) {
                val parts = txt.replace("\r", "").split("\n")
                parts.forEachIndexed { idx, p ->
                    if (idx > 0) rawLines.add(mutableListOf())
                    if (p.isNotEmpty()) rawLines.last().add(RubySegmentDto(p))
                }
            }
            fun walk(node: Node) {
                if (node is TextNode) { pushText(node.wholeText); return }
                if (node !is Element) return
                val tag = node.tagName().lowercase()
                if (tag == "br") { rawLines.add(mutableListOf()); return }
                if (tag == "ruby") {
                    if (node.select("ruby").size > 1) {
                        for (c in node.childNodes()) {
                            if (c is Element && (c.tagName().lowercase() == "rt" || c.tagName().lowercase() == "rp")) continue
                            walk(c)
                        }
                        return
                    }
                    val base = StringBuilder()
                    val rt = StringBuilder()
                    for (c in node.childNodes()) {
                        if (c is TextNode) base.append(c.wholeText)
                        else if (c is Element) {
                            when (c.tagName().lowercase()) {
                                "rt" -> rt.append(c.text())
                                "rp" -> {}
                                else -> base.append(c.text())
                            }
                        }
                    }
                    val t = base.toString().trim()
                    val r = rt.toString().trim()
                    if (t.isNotEmpty()) rawLines.last().add(RubySegmentDto(t, r.ifEmpty { null }))
                    return
                }
                if (node.hasClass("ruby")) {
                    val rb = node.selectFirst(".rb")?.text()?.trim() ?: ""
                    val rt = node.selectFirst(".rt")?.text()?.trim() ?: ""
                    if (rb.isNotEmpty()) { rawLines.last().add(RubySegmentDto(rb, rt.ifEmpty { null })); return }
                }
                val isBlock = tag == "p" || tag == "div" || tag == "li"
                if (isBlock && rawLines.last().isNotEmpty()) rawLines.add(mutableListOf())
                for (c in node.childNodes()) walk(c)
                if (isBlock && rawLines.last().isNotEmpty()) rawLines.add(mutableListOf())
            }
            doc.selectFirst("#__root__")?.childNodes()?.forEach { walk(it) }
        } else {
            val inlineRe = Regex("([\\u4E00-\\u9FFF\\u3400-\\u4DBF々]+)(?:《([^》]+)》|[（(]([\\u3040-\\u309F\\u30A0-\\u30FFー\\s]+)[)）])")
            for (line in trimmed.replace("\r\n", "\n").replace("\r", "\n").split("\n")) {
                val segs = mutableListOf<RubySegmentDto>()
                var last = 0
                for (m in inlineRe.findAll(line)) {
                    if (m.range.first > last) segs.add(RubySegmentDto(line.substring(last, m.range.first)))
                    val r = (m.groupValues[2].ifEmpty { m.groupValues[3] }).trim()
                    segs.add(RubySegmentDto(m.groupValues[1], r.ifEmpty { null }))
                    last = m.range.last + 1
                }
                if (last < line.length) segs.add(RubySegmentDto(line.substring(last)))
                rawLines.add(segs)
            }
        }

        val stanzas = mutableListOf<List<String>>()
        val rubyLines = JsonArray()
        val cur = mutableListOf<String>()
        var hasRuby = false
        for (segs in rawLines) {
            val lineText = segs.joinToString("") { it.text }.trim()
            if (lineText.isEmpty()) {
                if (cur.isNotEmpty()) { stanzas.add(cur.toList()); cur.clear(); rubyLines.add(JsonArray()) }
                continue
            }
            cur.add(lineText)
            val sArr = JsonArray()
            for (s in segs) {
                if (!s.ruby.isNullOrEmpty()) hasRuby = true
                sArr.add(segToJson(s))
            }
            rubyLines.add(sArr)
        }
        if (cur.isNotEmpty()) stanzas.add(cur.toList())
        val lineCount = stanzas.sumOf { it.size }

        val snapshot = JsonObject().apply {
            addProperty("source", "manual")
            addProperty("label", label)
            addProperty("status", if (lineCount > 0) "ok" else "empty")
            addProperty("hasRuby", hasRuby)
            addProperty("lineCount", lineCount)
            add("stanzas", stanzasToJson(stanzas))
            add("rubyLines", rubyLines)
            addProperty("rawText", trimmed.take(4000))
        }
        val all = JsonArray().apply { add(snapshot); existingSnapshots.forEach { add(it) } }
        val blocks = if (lineCount > 0) buildBlocksFromSnapshot(snapshot, all) else JsonArray()
        return JsonObject().apply {
            add("snapshot", snapshot)
            add("blocks", blocks)
        }
    }

    private fun segToJson(seg: RubySegmentDto) = JsonObject().apply {
        addProperty("text", seg.text)
        if (!seg.ruby.isNullOrEmpty()) addProperty("ruby", seg.ruby)
    }

    fun segListToJson(list: List<RubySegmentDto>) = JsonArray().apply {
        list.forEach { add(segToJson(it)) }
    }

    fun buildBlocksFromSnapshot(chosen: JsonObject, allSnapshots: JsonArray): JsonArray {
        val glossary = linkedMapOf<String, String>()
        for (el in allSnapshots) {
            val s = el.asJsonObject
            if (s.get("hasRuby")?.asBoolean != true) continue
            val rLines = s.getAsJsonArray("rubyLines") ?: continue
            for (rl in rLines) {
                if (!rl.isJsonArray) continue
                for (se in rl.asJsonArray) {
                    val so = se.asJsonObject
                    val t = so.get("text")?.asString ?: continue
                    val r = so.get("ruby")?.asString ?: continue
                    if (JapaneseAnalyzer.hasKanji(t) && t !in glossary) glossary[t] = r
                }
            }
        }
        val sortedKeys = glossary.keys.sortedByDescending { it.length }

        fun applyRuby(lineText: String): List<RubySegmentDto> {
            if (lineText.isBlank() || !JapaneseAnalyzer.hasKanji(lineText)) return listOf(RubySegmentDto(lineText))
            if (sortedKeys.isEmpty()) return JapaneseAnalyzer.annotateJapaneseLine(lineText)
            val out = mutableListOf<RubySegmentDto>()
            val buf = StringBuilder()
            var i = 0
            fun flush() {
                if (buf.isEmpty()) return
                val s = buf.toString()
                buf.clear()
                if (JapaneseAnalyzer.hasKanji(s)) out.addAll(JapaneseAnalyzer.annotateJapaneseLine(s))
                else out.add(RubySegmentDto(s))
            }
            while (i < lineText.length) {
                val match = sortedKeys.firstOrNull { lineText.startsWith(it, i) }
                if (match != null) {
                    flush()
                    out.add(RubySegmentDto(match, glossary[match]))
                    i += match.length
                } else {
                    buf.append(lineText[i++])
                }
            }
            flush()
            return JapaneseAnalyzer.compactRubySegments(out)
        }

        val blocks = JsonArray()
        val stanzas = chosen.getAsJsonArray("stanzas") ?: return blocks
        val rubyLines = chosen.getAsJsonArray("rubyLines")
        var rubyCursor = 0

        for (sIdx in 0 until stanzas.size()) {
            val sArr = stanzas.get(sIdx).asJsonArray
            val lines = JsonArray()
            for (lEl in sArr) {
                val lineText = lEl.asString
                var segs: List<RubySegmentDto>? = null
                if (chosen.get("hasRuby")?.asBoolean == true && rubyLines != null) {
                    while (rubyCursor < rubyLines.size() && rubyLines.get(rubyCursor).asJsonArray.size() == 0) {
                        rubyCursor++
                    }
                    if (rubyCursor < rubyLines.size()) {
                        val cand = rubyLines.get(rubyCursor).asJsonArray
                        val joined = cand.joinToString("") { it.asJsonObject.get("text")?.asString ?: "" }.trim()
                        if (joined == lineText.trim()) {
                            rubyCursor++
                            val filled = mutableListOf<RubySegmentDto>()
                            for (ce in cand) {
                                val co = ce.asJsonObject
                                val t = co.get("text")?.asString ?: ""
                                val r = co.get("ruby")?.asString
                                if (!r.isNullOrEmpty() || !JapaneseAnalyzer.hasKanji(t)) filled.add(RubySegmentDto(t, r))
                                else filled.addAll(applyRuby(t))
                            }
                            segs = JapaneseAnalyzer.compactRubySegments(filled)
                        }
                    }
                }
                val finalSegs = segs ?: applyRuby(lineText)
                lines.add(JsonObject().apply {
                    addProperty("id", genId("ln"))
                    add("segments", segListToJson(finalSegs))
                    addProperty("translation", "")
                })
            }
            if (lines.size() > 0) {
                blocks.add(JsonObject().apply {
                    addProperty("id", genId("blk"))
                    addProperty("type", "stanza")
                    add("stanza", JsonObject().apply {
                        addProperty("id", genId("stz"))
                        addProperty("title", "段落 ${sIdx + 1}")
                        addProperty("collapsed", false)
                        add("lines", lines)
                    })
                })
            }
        }
        return blocks
    }

    // ==================== Reference Library Import / Export ====================

    fun parseReferenceLyricsText(content: String, filename: String, annotateRuby: Boolean = true): JsonObject =
        parseImportedLyricsText(
            content = content,
            filename = filename,
            targetKind = "reference",
            annotateRuby = annotateRuby
        )

    fun parseImportedLyricsText(
        content: String,
        filename: String = "",
        targetKind: String = "reference",
        titleOverride: String = "",
        translatedTitleOverride: String = "",
        artistOverride: String = "",
        annotateRuby: Boolean = true
    ): JsonObject {
        val kind = if (targetKind == "project") "project" else "reference"
        val norm = content.removePrefix("\uFEFF").replace("\r\n", "\n").replace("\r", "\n")
        val rawBlocks = norm.split(Regex("\\n[ \\t]*\\n+"))
            .map { chunk -> chunk.split("\n").map { it.trimEnd() }.filter { it.isNotBlank() } }
            .filter { it.isNotEmpty() }

        val baseName = if (filename.isNotBlank()) File(filename).nameWithoutExtension.trim() else ""
        val uIdx = baseName.lastIndexOf('_')
        var title = if (titleOverride.isNotBlank()) titleOverride.trim()
        else if (uIdx in 1 until baseName.length - 1) baseName.substring(0, uIdx).trimEnd('_').trim()
        else baseName
        var trTitle = if (translatedTitleOverride.isNotBlank()) translatedTitleOverride.trim()
        else if (uIdx in 1 until baseName.length - 1) baseName.substring(uIdx + 1).trim()
        else ""

        var startIdx = 0
        if (rawBlocks.isNotEmpty()) {
            val h = rawBlocks[0]
            if (titleOverride.isNotBlank()) {
                if (h.size == 1 && h[0].trim() == titleOverride.trim()) startIdx = 1
                else if (h.size == 2 && h[0].trim() == titleOverride.trim()) {
                    if (trTitle.isBlank()) trTitle = h[1].trim()
                    startIdx = 1
                }
            } else {
                if (h.size == 1 && rawBlocks.size > 1) {
                    title = h[0].trim()
                    startIdx = 1
                } else if (h.size == 2 && h[0].length <= 64 && h[1].length <= 64 && rawBlocks.size > 1) {
                    title = h[0].trim()
                    if (trTitle.isBlank()) trTitle = h[1].trim()
                    startIdx = 1
                }
            }
        }
        if (title.isBlank()) {
            title = rawBlocks.firstOrNull()?.firstOrNull()?.trim()?.take(48)?.ifBlank { "未命名歌词" } ?: "未命名歌词"
        }

        val kanaRe = Regex("[\\u3040-\\u309F\\u30A0-\\u30FF]")
        val contentBlocks = rawBlocks.drop(startIdx)

        // Check if content follows interleaved JP/ZH line pairing inside blocks
        fun isBlockInterleaved(lines: List<String>): Boolean {
            if (lines.size < 2) return false
            var pairs = 0
            var matchedPairs = 0
            var idx = 0
            while (idx + 1 < lines.size) {
                pairs++
                if (kanaRe.containsMatchIn(lines[idx]) && !kanaRe.containsMatchIn(lines[idx + 1])) {
                    matchedPairs++
                }
                idx += 2
            }
            return pairs > 0 && matchedPairs.toDouble() / pairs.toDouble() >= 0.6
        }

        fun makeLineJson(jp: String, zh: String): JsonObject {
            val segs = if (jp.isNotBlank() && annotateRuby) JapaneseAnalyzer.annotateJapaneseLine(jp)
            else listOf(RubySegmentDto(jp))
            return JsonObject().apply {
                addProperty("id", genId("ln"))
                add("segments", segListToJson(segs))
                addProperty("translation", zh)
            }
        }

        val totalBlocksWithPairs = contentBlocks.count { it.size >= 2 }
        val interleavedCount = contentBlocks.count { isBlockInterleaved(it) }
        val useInterleaved = totalBlocksWithPairs > 0 &&
            interleavedCount.toDouble() / totalBlocksWithPairs.toDouble() >= 0.6

        val blocks = JsonArray()
        var sIdx = 0
        if (useInterleaved) {
            for (lines in contentBlocks) {
                val lArr = JsonArray()
                var k = 0
                while (k < lines.size) {
                    val cur = lines[k]
                    val next = lines.getOrNull(k + 1)
                    if (next != null && kanaRe.containsMatchIn(cur) && !kanaRe.containsMatchIn(next)) {
                        lArr.add(makeLineJson(cur, next))
                        k += 2
                    } else if (kanaRe.containsMatchIn(cur)) {
                        lArr.add(makeLineJson(cur, ""))
                        k += 1
                    } else {
                        lArr.add(makeLineJson("", cur))
                        k += 1
                    }
                }
                sIdx++
                blocks.add(JsonObject().apply {
                    addProperty("id", genId("blk"))
                    addProperty("type", "stanza")
                    add("stanza", JsonObject().apply {
                        addProperty("id", genId("stz"))
                        addProperty("title", "段落 $sIdx")
                        addProperty("collapsed", false)
                        add("lines", lArr)
                    })
                })
            }
        } else {
            val runs = mutableListOf<Pair<String, MutableList<String>>>()
            for (lines in contentBlocks) {
                val isJp = lines.any { kanaRe.containsMatchIn(it) }
                val lang = if (isJp) "jp" else "zh"
                val prev = runs.lastOrNull()
                if (prev != null && prev.first == lang) prev.second.addAll(lines)
                else runs.add(lang to lines.toMutableList())
            }

            var i = 0
            while (i < runs.size) {
                val (lang, lines) = runs[i]
                val jpLines = if (lang == "jp") lines else emptyList()
                val zhLines = if (lang == "jp" && i + 1 < runs.size && runs[i + 1].first == "zh") {
                    i += 2; runs[i - 1].second
                } else if (lang == "jp") {
                    i += 1; emptyList()
                } else {
                    i += 1; lines
                }
                val maxLen = maxOf(jpLines.size, zhLines.size)
                val lArr = JsonArray()
                for (j in 0 until maxLen) {
                    lArr.add(makeLineJson(jpLines.getOrNull(j) ?: "", zhLines.getOrNull(j) ?: ""))
                }
                sIdx++
                blocks.add(JsonObject().apply {
                    addProperty("id", genId("blk"))
                    addProperty("type", "stanza")
                    add("stanza", JsonObject().apply {
                        addProperty("id", genId("stz"))
                        addProperty("title", "段落 $sIdx")
                        addProperty("collapsed", false)
                        add("lines", lArr)
                    })
                })
            }
        }

        val id = if (kind == "project") {
            "project_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        } else {
            val idHash = MessageDigest.getInstance("SHA-1")
                .digest("reference:$title:${filename.ifBlank { content.take(64) }}".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }.take(12)
            "reference_$idHash"
        }
        val now = Instant.now().toString()
        return JsonObject().apply {
            addProperty("id", id)
            addProperty("kind", kind)
            addProperty("title", title)
            addProperty("translatedTitle", trTitle)
            addProperty("artist", artistOverride.trim())
            addProperty("vocalist", "")
            addProperty("album", "")
            addProperty("coverUrl", "")
            addProperty("youtubeUrl", "")
            add("sourceUrls", JsonObject())
            add("blocks", blocks)
            add("tags", JsonArray().apply { if (kind == "reference") add("参考库") })
            addProperty("createdAt", now)
            addProperty("updatedAt", now)
        }
    }

    fun exportProjectToTxt(proj: JsonObject, layout: String = "stanza"): String {
        val parts = mutableListOf<String>()
        val title = proj.get("title")?.asString ?: ""
        val tr = proj.get("translatedTitle")?.asString ?: ""
        parts.add(if (tr.isNotEmpty()) "$title\n$tr" else title)

        fun pushLines(lines: JsonArray) {
            if (layout == "interleaved") {
                val pairs = mutableListOf<String>()
                for (l in lines) {
                    val lo = l.asJsonObject
                    val jp = (lo.getAsJsonArray("segments") ?: JsonArray())
                        .joinToString("") { it.asJsonObject.get("text")?.asString ?: "" }
                    val zh = (lo.get("translation")?.asString ?: "").trim()
                    when {
                        jp.isNotBlank() && zh.isNotEmpty() -> pairs.add("$jp\n$zh")
                        jp.isNotBlank() -> pairs.add(jp)
                        zh.isNotEmpty() -> pairs.add(zh)
                    }
                }
                if (pairs.isNotEmpty()) parts.add(pairs.joinToString("\n"))
            } else {
                val jp = lines.joinToString("\n") { l ->
                    (l.asJsonObject.getAsJsonArray("segments") ?: JsonArray())
                        .joinToString("") { it.asJsonObject.get("text")?.asString ?: "" }
                }.trim()
                val zh = lines.joinToString("\n") { l -> l.asJsonObject.get("translation")?.asString ?: "" }.trim()
                if (jp.isNotEmpty()) parts.add(jp)
                if (zh.isNotEmpty()) parts.add(zh)
            }
        }
        val blocks = proj.getAsJsonArray("blocks") ?: JsonArray()
        for (b in blocks) {
            val bo = b.asJsonObject
            if (bo.get("type")?.asString == "stanza") {
                pushLines(bo.getAsJsonObject("stanza")?.getAsJsonArray("lines") ?: JsonArray())
            } else {
                bo.getAsJsonArray("stanzas")?.forEach { s ->
                    pushLines(s.asJsonObject.getAsJsonArray("lines") ?: JsonArray())
                }
            }
        }
        return parts.joinToString("\n\n") + "\n"
    }

    fun exportProjectToMarkdown(proj: JsonObject, layout: String = "stanza"): String {
        val out = mutableListOf<String>()
        out.add("# ${proj.get("title")?.asString ?: ""}")
        proj.get("translatedTitle")?.asString?.takeIf { it.isNotEmpty() }?.let { out.add("**$it**") }
        val meta = listOfNotNull(
            proj.get("artist")?.asString?.takeIf { it.isNotEmpty() }?.let { "作者：$it" },
            proj.get("vocalist")?.asString?.takeIf { it.isNotEmpty() }?.let { "歌姬：$it" },
            proj.get("album")?.asString?.takeIf { it.isNotEmpty() }?.let { "专辑：$it" }
        )
        if (meta.isNotEmpty()) out.add("> ${meta.joinToString(" · ")}")
        out.add("")
        fun toRuby(lo: JsonObject): String =
            (lo.getAsJsonArray("segments") ?: JsonArray()).joinToString("") { se ->
                val so = se.asJsonObject
                val t = so.get("text")?.asString ?: ""
                val r = so.get("ruby")?.asString
                if (!r.isNullOrEmpty()) "<ruby>$t<rt>$r</rt></ruby>" else t
            }
        fun writeStz(title: String?, lines: JsonArray) {
            if (!title.isNullOrEmpty()) out.add("### $title")
            out.add("")
            if (layout == "interleaved") {
                for (el in lines) {
                    val lo = el.asJsonObject
                    val rHtml = toRuby(lo)
                    val zh = (lo.get("translation")?.asString ?: "").trim()
                    when {
                        rHtml.isNotEmpty() && zh.isNotEmpty() -> out.add("$rHtml  \n*$zh*")
                        rHtml.isNotEmpty() -> out.add(rHtml)
                        zh.isNotEmpty() -> out.add("*$zh*")
                    }
                }
                out.add("")
            } else {
                val jpLines = lines.map { toRuby(it.asJsonObject) }.filter { it.isNotEmpty() }
                val zhLines = lines.map { (it.asJsonObject.get("translation")?.asString ?: "").trim() }.filter { it.isNotEmpty() }
                if (jpLines.isNotEmpty()) {
                    out.add(jpLines.joinToString("  \n"))
                    out.add("")
                }
                if (zhLines.isNotEmpty()) {
                    out.add(zhLines.joinToString("  \n") { "*$it*" })
                    out.add("")
                }
            }
        }
        for (b in proj.getAsJsonArray("blocks") ?: JsonArray()) {
            val bo = b.asJsonObject
            if (bo.get("type")?.asString == "stanza") {
                val s = bo.getAsJsonObject("stanza") ?: continue
                writeStz(s.get("title")?.asString, s.getAsJsonArray("lines") ?: JsonArray())
            } else {
                out.add("## ${bo.get("title")?.asString ?: "大段"}")
                out.add("")
                bo.getAsJsonArray("stanzas")?.forEach { s ->
                    val so = s.asJsonObject
                    writeStz(so.get("title")?.asString, so.getAsJsonArray("lines") ?: JsonArray())
                }
            }
        }
        return out.joinToString("\n").replace(Regex("\\n{3,}"), "\n\n").trimEnd() + "\n"
    }
}
