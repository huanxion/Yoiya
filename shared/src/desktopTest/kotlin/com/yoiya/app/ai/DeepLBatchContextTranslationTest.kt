package com.yoiya.app.ai

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DeepLBatchContextTranslationTest {

    private data class RecordedRequest(
        val path: String,
        val authHeader: String?,
        val body: JsonObject
    )

    private fun withMockServer(
        handler: (RecordedRequest) -> String,
        block: (baseUrl: String, requests: List<RecordedRequest>) -> Unit
    ) {
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val rawBody = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val parsed = JsonParser.parseString(rawBody).asJsonObject
            val rec = RecordedRequest(
                path = exchange.requestURI.path,
                authHeader = exchange.requestHeaders.getFirst("Authorization"),
                body = parsed
            )
            requests.add(rec)
            val responseJson = handler(rec).toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(200, responseJson.size.toLong())
            exchange.responseBody.use { it.write(responseJson) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}", requests)
        } finally {
            server.stop(0)
        }
    }

    private fun officialResponse(texts: List<String>): String {
        val arr = JsonArray()
        for (t in texts) {
            arr.add(JsonObject().apply {
                addProperty("text", t)
                addProperty("detected_source_language", "JA")
            })
        }
        return JsonObject().apply { add("translations", arr) }.toString()
    }

    private fun deeplxResponse(text: String): String {
        return JsonObject().apply {
            addProperty("code", 200)
            addProperty("data", text)
        }.toString()
    }

    private fun officialSettings(apiKey: String = "test-deepl-key"): JsonObject = JsonObject().apply {
        addProperty("deeplMode", "free")
        addProperty("deeplApiKey", apiKey)
    }

    private fun deeplxSettings(url: String): JsonObject = JsonObject().apply {
        addProperty("deeplMode", "custom")
        addProperty("deeplCustomUrl", url)
        addProperty("deeplApiKey", "")
    }

    @Test
    fun testOfficialApiSendsWholeSongInSingleRequestWithStanzaSeparators() {
        val lines = (1..12).map { "歌詞$it" }
        val stanzaIds = listOf("s1", "s1", "s1", "s1", "s2", "s2", "s2", "s2", "s3", "s3", "s3", "s3")
        val service = AiTranslateService()

        withMockServer(
            handler = { rec ->
                val text = rec.body.getAsJsonArray("text").get(0).asString
                val out = text.split("\n").joinToString("\n") { l ->
                    if (l.isBlank()) "" else "译:$l"
                }
                officialResponse(listOf(out))
            }
        ) { baseUrl, requests ->
            service.officialDeepLEndpointOverride = "$baseUrl/v2/translate"
            val result = service.translateBatchWithDeepL(
                lines = lines,
                settings = officialSettings(),
                targetLang = "ZH",
                sourceLang = "JA",
                stanzaIds = stanzaIds
            )

            assertEquals(1, requests.size)
            val req = requests[0]
            assertEquals("DeepL-Auth-Key test-deepl-key", req.authHeader)
            val textArr = req.body.getAsJsonArray("text")
            assertEquals(1, textArr.size())
            val expectedJoined =
                "歌詞1\n歌詞2\n歌詞3\n歌詞4\n\n歌詞5\n歌詞6\n歌詞7\n歌詞8\n\n歌詞9\n歌詞10\n歌詞11\n歌詞12"
            assertEquals(expectedJoined, textArr.get(0).asString)
            assertTrue(req.body.get("preserve_formatting").asBoolean)
            assertFalse(req.body.has("context"))
            assertEquals(lines.map { "译:$it" }, result)
        }
    }

    @Test
    fun testCustomDeepLXSendsWholeSongInSingleRequest() {
        val lines = (1..10).map { "行$it" }
        val stanzaIds = List(5) { "a" } + List(5) { "b" }
        val service = AiTranslateService()

        withMockServer(
            handler = { rec ->
                val text = rec.body.get("text").asString
                val out = text.split("\n").joinToString("\n") { l ->
                    if (l.isBlank()) "" else "ZH-$l"
                }
                deeplxResponse(out)
            }
        ) { baseUrl, requests ->
            val result = service.translateBatchWithDeepL(
                lines = lines,
                settings = deeplxSettings("$baseUrl/translate"),
                targetLang = "ZH",
                sourceLang = "JA",
                stanzaIds = stanzaIds
            )

            assertEquals(1, requests.size)
            val sent = requests[0].body.get("text").asString
            assertEquals("行1\n行2\n行3\n行4\n行5\n\n行6\n行7\n行8\n行9\n行10", sent)
            assertEquals(lines.map { "ZH-$it" }, result)
        }
    }

    @Test
    fun testGlobalLineMatchRecoversWhenBlankLineSeparatorsAreDropped() {
        val lines = listOf("A1", "A2", "B1", "B2", "C1", "C2")
        val stanzaIds = listOf("s1", "s1", "s2", "s2", "s3", "s3")
        val service = AiTranslateService()

        withMockServer(
            handler = { rec ->
                val text = rec.body.getAsJsonArray("text").get(0).asString
                // Strip blank lines between stanzas, returning single '\n' everywhere
                val stripped = text.split("\n").filter { it.isNotBlank() }.joinToString("\n") { "T:$it" }
                officialResponse(listOf(stripped))
            }
        ) { baseUrl, requests ->
            service.officialDeepLEndpointOverride = "$baseUrl/v2/translate"
            val result = service.translateBatchWithDeepL(
                lines = lines,
                settings = officialSettings(),
                targetLang = "ZH",
                sourceLang = "JA",
                stanzaIds = stanzaIds
            )

            assertEquals(1, requests.size)
            assertEquals(lines.map { "T:$it" }, result)
        }
    }

    @Test
    fun testPartialStanzaMismatchRetriesOnlyBadStanzaAndFallsBackToArrayWithContext() {
        val lines = listOf("S1L1", "S1L2", "S2L1", "S2L2", "S2L3", "S3L1", "S3L2")
        val stanzaIds = listOf("s1", "s1", "s2", "s2", "s2", "s3", "s3")
        val service = AiTranslateService()

        withMockServer(
            handler = { rec ->
                val arr = rec.body.getAsJsonArray("text")
                if (arr.size() > 1) {
                    // Array fallback returns exact 1:1 items
                    officialResponse(arr.map { "ARR:${it.asString}" })
                } else {
                    val text = arr.get(0).asString
                    when {
                        text.contains("S1L1") && text.contains("S3L2") -> {
                            // Whole song: S1 and S3 match 1:1, S2 merges 3 lines into 2
                            officialResponse(
                                listOf("OK:S1L1\nOK:S1L2\n\nMERGED_1\nMERGED_2\n\nOK:S3L1\nOK:S3L2")
                            )
                        }
                        text == "S2L1\nS2L2\nS2L3" -> {
                            // Retry of S2 alone still merges into 2 lines
                            officialResponse(listOf("MERGED_AGAIN_1\nMERGED_AGAIN_2"))
                        }
                        else -> officialResponse(listOf(text))
                    }
                }
            }
        ) { baseUrl, requests ->
            service.officialDeepLEndpointOverride = "$baseUrl/v2/translate"
            val result = service.translateBatchWithDeepL(
                lines = lines,
                settings = officialSettings(),
                targetLang = "ZH",
                sourceLang = "JA",
                stanzaIds = stanzaIds
            )

            assertEquals(3, requests.size)
            // Request 1: whole song
            assertEquals(1, requests[0].body.getAsJsonArray("text").size())
            // Request 2: only S2 retried alone, with full-song context
            assertEquals("S2L1\nS2L2\nS2L3", requests[1].body.getAsJsonArray("text").get(0).asString)
            assertNotNull(requests[1].body.get("context")?.asString)
            // Request 3: array fallback ONLY for S2, with full-song context
            val fallbackArr = requests[2].body.getAsJsonArray("text")
            assertEquals(listOf("S2L1", "S2L2", "S2L3"), fallbackArr.map { it.asString })
            val ctx = requests[2].body.get("context")?.asString
            assertNotNull(ctx)
            assertTrue(ctx.contains("S1L1") && ctx.contains("S3L2"))

            // S1 and S3 kept their whole-song contextual translations
            assertEquals(
                listOf("OK:S1L1", "OK:S1L2", "ARR:S2L1", "ARR:S2L2", "ARR:S2L3", "OK:S3L1", "OK:S3L2"),
                result
            )
        }
    }

    @Test
    fun testCustomDeepLXBinarySplitAvoidsSingleLineFallback() {
        val lines = listOf("L1", "L2", "L3", "L4")
        val stanzaIds = listOf("s1", "s1", "s1", "s1")
        val service = AiTranslateService()

        withMockServer(
            handler = { rec ->
                val text = rec.body.get("text").asString
                val parts = text.split("\n")
                if (parts.size == 4) {
                    // 4-line request drifts to 3 lines
                    deeplxResponse("BAD1\nBAD2\nBAD3")
                } else {
                    // 2-line halves translate cleanly
                    deeplxResponse(parts.joinToString("\n") { "BIN:$it" })
                }
            }
        ) { baseUrl, requests ->
            val result = service.translateBatchWithDeepL(
                lines = lines,
                settings = deeplxSettings("$baseUrl/translate"),
                targetLang = "ZH",
                sourceLang = "JA",
                stanzaIds = stanzaIds
            )

            // 1 initial 4-line call + 2 two-line binary-split calls = 3 total
            assertEquals(3, requests.size)
            assertEquals("L1\nL2\nL3\nL4", requests[0].body.get("text").asString)
            assertEquals("L1\nL2", requests[1].body.get("text").asString)
            assertEquals("L3\nL4", requests[2].body.get("text").asString)
            assertEquals(listOf("BIN:L1", "BIN:L2", "BIN:L3", "BIN:L4"), result)
        }
    }

    @Test
    fun testPartialUntranslatedModeSendsExplicitContextText() {
        val lines = listOf("U1", "U2")
        val stanzaIds = listOf("g0", "g1")
        val fullSongCtx = "FULL1\nU1\n\nFULL2\nU2"
        val service = AiTranslateService()

        withMockServer(
            handler = { rec ->
                val text = rec.body.getAsJsonArray("text").get(0).asString
                officialResponse(listOf(text.replace("\n\n", "\n\n").split("\n").joinToString("\n") {
                    if (it.isBlank()) "" else "CTX:$it"
                }))
            }
        ) { baseUrl, requests ->
            service.officialDeepLEndpointOverride = "$baseUrl/v2/translate"
            val result = service.translateBatchWithDeepL(
                lines = lines,
                settings = officialSettings(),
                targetLang = "ZH",
                sourceLang = "JA",
                stanzaIds = stanzaIds,
                contextText = fullSongCtx
            )

            assertEquals(1, requests.size)
            assertEquals("U1\n\nU2", requests[0].body.getAsJsonArray("text").get(0).asString)
            assertEquals(fullSongCtx, requests[0].body.get("context").asString)
            assertEquals(listOf("CTX:U1", "CTX:U2"), result)
        }
    }

    @Test
    fun testPackDeepLGroupsByBudgetKeepsStanzasIntactWhenPossible() {
        val service = AiTranslateService()
        val lines = listOf(
            "1234567890", // 10
            "1234567890", // 10 (stanza 0 = 21 with '\n')
            "abcdefghij", // 10
            "abcdefghij", // 10 (stanza 1 = 21 with '\n')
            "klmnopqrst", // 10 (stanza 2 = 10)
            "uvwx",       // 4
            "yz12"        // 4  (stanza 3 = 9)
        )
        val groups = listOf(
            listOf(0, 1),
            listOf(2, 3),
            listOf(4),
            listOf(5, 6)
        )

        // Budget 30: stanza 0 (21) alone, stanza 1 (21) alone, stanza 2 (10) + '\n\n' (2) + stanza 3 (9) = 21 together
        val batches = service.packDeepLGroupsByBudget(lines, groups, maxChars = 30)
        assertEquals(
            listOf(
                listOf(listOf(0, 1)),
                listOf(listOf(2, 3)),
                listOf(listOf(4), listOf(5, 6))
            ),
            batches
        )
    }

    @Test
    fun testBlankLinesAndEmbeddedNewlineSanitization() {
        val lines = listOf("first\r\npart", "   ", "second\nline", "")
        val service = AiTranslateService()

        withMockServer(
            handler = { rec ->
                val text = rec.body.getAsJsonArray("text").get(0).asString
                assertEquals("first part\n\nsecond line", text)
                officialResponse(listOf("第一句\n\n第二句"))
            }
        ) { baseUrl, requests ->
            service.officialDeepLEndpointOverride = "$baseUrl/v2/translate"
            val result = service.translateBatchWithDeepL(
                lines = lines,
                settings = officialSettings(),
                targetLang = "ZH",
                sourceLang = "JA"
            )

            assertEquals(1, requests.size)
            assertEquals(listOf("第一句", "", "第二句", ""), result)
        }
    }
}
