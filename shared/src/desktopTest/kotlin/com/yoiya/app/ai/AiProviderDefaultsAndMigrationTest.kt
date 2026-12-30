package com.yoiya.app.ai

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.sun.net.httpserver.HttpServer
import com.yoiya.app.data.LocalDb
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AiProviderDefaultsAndMigrationTest {

    @Test
    fun testFreshDbHasUpdated2026ProviderDefaults() {
        val tmpDir = Files.createTempDirectory("yoiya-ai-defaults").toFile()
        val db = LocalDb(tmpDir)
        try {
            val settings = db.getSettings()
            assertEquals("deepseek-flash", settings.get("deepseekModel").asString)
            assertEquals("gemini-helium", settings.get("geminiModel").asString)

            val providers = settings.getAsJsonArray("aiProviders").associate {
                it.asJsonObject.get("id").asString to it.asJsonObject
            }
            assertEquals(12, providers.size)
            assertEquals("deepseek-flash", providers["deepseek"]!!.get("model").asString)
            assertEquals("gemini-helium", providers["gemini"]!!.get("model").asString)
            assertEquals("gpt-6.2-sol", providers["openai"]!!.get("model").asString)
            assertEquals("claude-sonnet-5-6", providers["anthropic"]!!.get("model").asString)
            assertEquals("google/gemini-4-neon", providers["openrouter"]!!.get("model").asString)
            assertEquals("deepseek-ai/DeepSeek-V4.1-Flash", providers["siliconflow"]!!.get("model").asString)
            assertEquals("qwen3.7-plus", providers["qwen"]!!.get("model").asString)
            assertEquals("glm-5.3", providers["zhipu"]!!.get("model").asString)
            assertEquals("kimi-k3.2-flash", providers["moonshot"]!!.get("model").asString)
            assertEquals("doubao-seed-2-1-turbo", providers["volcengine"]!!.get("model").asString)
            assertEquals("grok-4.7", providers["xai"]!!.get("model").asString)
            assertEquals("qwen3.5:9b", providers["ollama"]!!.get("model").asString)
        } finally {
            db.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testMigrationUpgradesObsoleteModelsPrunesPresetsAndPreservesKeysAndCustom() {
        val tmpDir = Files.createTempDirectory("yoiya-ai-migrate").toFile()
        val db = LocalDb(tmpDir)
        try {
            val legacyArr = JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("id", "deepseek")
                    addProperty("name", "DeepSeek")
                    addProperty("protocol", "openai")
                    addProperty("apiKey", "sk-test-ds")
                    addProperty("baseUrl", "https://api.deepseek.com/v1")
                    addProperty("model", "deepseek-chat")
                    add("models", JsonArray().apply {
                        add("deepseek-chat")
                        add("deepseek-reasoner")
                        add("custom-finetune")
                    })
                    addProperty("enabled", true)
                })
                add(JsonObject().apply {
                    addProperty("id", "moonshot")
                    addProperty("name", "Kimi (Moonshot)")
                    addProperty("protocol", "openai")
                    addProperty("apiKey", "sk-test-kimi")
                    addProperty("baseUrl", "https://api.moonshot.cn/v1")
                    addProperty("model", "kimi-k2.5")
                    add("models", JsonArray().apply {
                        add("kimi-k2.5")
                        add("moonshot-v1-8k")
                    })
                    addProperty("enabled", true)
                })
                add(JsonObject().apply {
                    addProperty("id", "openai")
                    addProperty("name", "OpenAI")
                    addProperty("protocol", "openai")
                    addProperty("apiKey", "sk-test-oai")
                    addProperty("baseUrl", "https://api.openai.com/v1")
                    addProperty("model", "gpt-5-mini")
                    add("models", JsonArray().apply {
                        add("gpt-5-mini")
                        add("gpt-4o-mini")
                    })
                    addProperty("enabled", true)
                })
                add(JsonObject().apply {
                    addProperty("id", "custom_relay")
                    addProperty("name", "My Relay")
                    addProperty("protocol", "openai")
                    addProperty("apiKey", "sk-custom")
                    addProperty("baseUrl", "https://relay.example.com/v1")
                    addProperty("model", "my-custom-model")
                    add("models", JsonArray().apply { add("my-custom-model") })
                    addProperty("enabled", true)
                    addProperty("isCustom", true)
                })
            }
            db.updateSettings(JsonObject().apply {
                add("aiProviders", legacyArr)
            })

            val providers = db.getSettings().getAsJsonArray("aiProviders").associate {
                it.asJsonObject.get("id").asString to it.asJsonObject
            }

            val ds = providers["deepseek"]!!
            assertEquals("deepseek-flash", ds.get("model").asString)
            assertEquals("sk-test-ds", ds.get("apiKey").asString)
            val dsModels = ds.getAsJsonArray("models").map { it.asString }
            assertFalse("deepseek-chat" in dsModels)
            assertFalse("deepseek-reasoner" in dsModels)
            assertTrue("deepseek-flash" in dsModels)
            assertTrue("deepseek-v4-pro" in dsModels)
            assertTrue("custom-finetune" in dsModels)

            val kimi = providers["moonshot"]!!
            assertEquals("kimi-k3.2-flash", kimi.get("model").asString)
            assertEquals("sk-test-kimi", kimi.get("apiKey").asString)
            val kimiModels = kimi.getAsJsonArray("models").map { it.asString }
            assertFalse("kimi-k2.5" in kimiModels)
            assertFalse("moonshot-v1-8k" in kimiModels)
            assertTrue("kimi-k3.2-flash" in kimiModels)

            // gpt-5-mini is still in OpenAI's new default models list, so it must NOT be pruned
            val oai = providers["openai"]!!
            assertEquals("gpt-6.2-sol", oai.get("model").asString)
            val oaiModels = oai.getAsJsonArray("models").map { it.asString }
            assertTrue("gpt-5-mini" in oaiModels)
            assertFalse("gpt-4o-mini" in oaiModels)

            val custom = providers["custom_relay"]!!
            assertEquals("my-custom-model", custom.get("model").asString)
            assertEquals("sk-custom", custom.get("apiKey").asString)
            assertTrue(custom.get("isCustom").asBoolean)
        } finally {
            db.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testFilterAndSortFetchedModels() {
        val svc = AiTranslateService()
        val raw = listOf(
            "text-embedding-3-large",
            "gpt-6.2-sol:batch",
            "zeta-chat",
            "whisper-1",
            "alpha-chat",
            "gemini-4-neon",
            "gemini-4-neon",
            "cogview-4",
            "deepseek-v4-pro",
            "qwen-tts-latest",
            "custom-image"
        )
        val result = svc.filterAndSortFetchedModels(raw, preferredIds = listOf("gemini-4-neon", "deepseek-v4-pro", "missing-id"))
        assertEquals(listOf("gemini-4-neon", "deepseek-v4-pro", "alpha-chat", "zeta-chat"), result)

        // Fallback when all entries match non-chat regex so custom endpoints are never emptied
        val onlySpecialized = listOf("my-embedding-v2", "my-embedding-v1")
        assertEquals(listOf("my-embedding-v1", "my-embedding-v2"), svc.filterAndSortFetchedModels(onlySpecialized))
    }

    @Test
    fun testExecuteWithProxyFallbackRetriesDirectOnUnreachableProxy() {
        val svc = AiTranslateService()
        val closedPort = ServerSocket(0).use { it.localPort }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/models") { exchange ->
            val body = """{"data":[{"id":"mock-model"}]}""".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}/models"
            val req = Request.Builder().url(url).build()
            val body = svc.executeWithProxyFallback(req, httpProxy = "http://127.0.0.1:$closedPort") { res ->
                assertEquals(200, res.code)
                res.body?.string().orEmpty()
            }
            assertTrue(body.contains("mock-model"))
        } finally {
            server.stop(0)
        }
    }
}
