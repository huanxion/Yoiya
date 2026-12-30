package com.yoiya.app.sync

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.FushiBlobReader
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LanSyncRoundTripTest {

    @Test
    fun testLanHostPairingAndFullBidirectionalSync() {
        val hostTmp = Files.createTempDirectory("yoiya-lan-host").toFile()
        val clientTmp = Files.createTempDirectory("yoiya-lan-client").toFile()
        val hostDb = LocalDb(hostTmp)
        val hostPool = DictDatabasePool(hostDb.dictsDir)
        val hostBlob = FushiBlobReader(hostDb.fushiDictsDir, hostDb.dictsDir)
        val server = LanSyncHostServer(hostDb, hostPool, hostBlob)

        val clientDb = LocalDb(clientTmp)
        val clientPool = DictDatabasePool(clientDb.dictsDir)
        val clientBlob = FushiBlobReader(clientDb.fushiDictsDir, clientDb.dictsDir)

        try {
            SyncConfigStore.save(hostDb, SyncConfig(deviceId = "host_pc", deviceName = "MyPC"))
            SyncConfigStore.save(clientDb, SyncConfig(deviceId = "client_phone", deviceName = "MyPhone"))

            // Seed Host with project, cover, and standalone dictionary
            hostDb.coversDir.mkdirs()
            File(hostDb.coversDir, "host_cover.jpg").writeBytes(ByteArray(256) { (it % 251).toByte() })
            hostDb.saveProject(JsonObject().apply {
                addProperty("id", "host_song_1")
                addProperty("kind", "project")
                addProperty("title", "ホスト曲")
                addProperty("coverUrl", "/covers/host_cover.jpg")
                add("blocks", JsonArray())
            })
            val dictDir = hostPool.dictDir("lan_dict_1").apply { mkdirs() }
            val dictDbFile = hostPool.dictDbFile("lan_dict_1")
            hostPool.createAndPopulateDictDb(dictDbFile) { d ->
                d.exec("INSERT INTO terms (expression, reading, rules, score, glossary_json) VALUES ('月','つき','',10,'[\"moon\"]')")
            }
            DictPackageCodec.writeDictMetaJson(hostPool.dictMetaFile("lan_dict_1"), "lan_dict_1", "LanDict", "1.0", "yomitan", null, 1, 0, 0)
            hostDb.withDb { d ->
                d.exec(
                    """INSERT INTO dictionaries (
                         id, title, revision, priority, enabled, format,
                         term_count, meta_count, kanji_count, installed_at,
                         storage_version, content_md5, size_bytes, updated_at
                       ) VALUES ('lan_dict_1','LanDict','1.0',10,1,'yomitan',1,0,0,'2026-12-01T00:00:00Z',1,?,?, '2026-12-01T00:00:00Z')""",
                    listOf(DictPackageCodec.computeFileMd5(dictDbFile), DictPackageCodec.computeDirSizeBytes(dictDir))
                )
            }

            // Seed Client with its own project
            clientDb.saveProject(JsonObject().apply {
                addProperty("id", "client_song_1")
                addProperty("kind", "project")
                addProperty("title", "スマホ曲")
                add("blocks", JsonArray())
            })

            val port = server.start(0)
            val hostUrl = "http://127.0.0.1:$port"
            val pin = server.generatePairingPin()

            // Wrong PIN must fail
            assertFailsWith<IllegalStateException> {
                LanInterconnectStore.pairWithHost(hostUrl, "000000", "client_phone", "MyPhone")
            }

            // Correct PIN returns bearer token
            val paired = LanInterconnectStore.pairWithHost(hostUrl, pin, "client_phone", "MyPhone")
            assertEquals("MyPC", paired.deviceName)
            assertTrue(paired.token.isNotBlank())

            val lanStore = LanInterconnectStore(hostUrl, paired.token)
            assertTrue(lanStore.testConnection().contains("MyPC"))

            val clientCfg = SyncConfigStore.load(clientDb).copy(
                backendType = SyncBackendType.LAN,
                lanHostUrl = hostUrl,
                lanAuthToken = paired.token,
                syncDictionaries = true
            )
            val report = SyncOrchestrator.runSync(clientDb, clientPool, clientBlob, lanStore, clientCfg)
            assertTrue(report.errors.isEmpty(), "LAN sync errors: ${report.errors}")
            assertEquals(1, report.projectsPulled)
            assertEquals(1, report.projectsPushed)
            assertEquals(1, report.dictsPulled)

            // Verify both ends now have both songs, cover, and dictionary!
            assertEquals("ホスト曲", clientDb.getProject("host_song_1")?.get("title")?.asString)
            assertTrue(File(clientDb.coversDir, "host_cover.jpg").exists())
            assertTrue(clientPool.hasStandaloneDb("lan_dict_1"))
            assertNotNull(hostDb.getProject("client_song_1"))
            assertEquals("スマホ曲", hostDb.getProject("client_song_1")?.get("title")?.asString)

            // Verify LAN host still serves legacy .tedict.zip requests and reports app="Yoiya"
            val http = WebDavAssetStore.defaultClient()
            http.newCall(okhttp3.Request.Builder().url("$hostUrl/api/ping").get().build()).execute().use { res ->
                assertEquals(200, res.code)
                val body = res.body?.string().orEmpty()
                assertTrue(body.contains("\"app\":\"Yoiya\""), "Expected app=Yoiya in ping: $body")
            }
            http.newCall(
                okhttp3.Request.Builder()
                    .url("$hostUrl/api/fs/asset?id=dictionaries%2Flan_dict_1.tedict.zip")
                    .header("Authorization", "Bearer ${paired.token}")
                    .head()
                    .build()
            ).execute().use { res ->
                assertEquals(200, res.code, "LAN host must still serve legacy .tedict.zip")
            }
        } finally {
            server.stop()
            hostPool.closeAll()
            hostBlob.closeAll()
            hostDb.close()
            clientPool.closeAll()
            clientBlob.closeAll()
            clientDb.close()
            hostTmp.deleteRecursively()
            clientTmp.deleteRecursively()
        }
    }
}
