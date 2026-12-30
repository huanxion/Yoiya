package com.yoiya.app.sync

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.FushiBlobReader
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class InMemoryAssetStore(override val scopeKey: String = "mem://test") : SyncAssetStore {
    val files = LinkedHashMap<String, ByteArray>()
    val folders = HashSet<String>()

    override fun testConnection(): String = "OK"

    override fun ensureNamespace(name: String): String {
        val clean = name.trim().trim('/')
        folders.add(clean)
        return clean
    }

    override fun listChildren(namespaceId: String): List<AssetEntry> {
        val prefix = if (namespaceId.isBlank()) "" else "${namespaceId.trim('/')}/"
        return files.entries
            .filter { (k, _) -> k.startsWith(prefix) && !k.removePrefix(prefix).contains('/') }
            .map { (k, bytes) ->
                AssetEntry(
                    id = k,
                    name = k.removePrefix(prefix),
                    isFolder = false,
                    sizeBytes = bytes.size.toLong()
                )
            }
    }

    override fun putAsset(
        namespaceId: String,
        name: String,
        file: File,
        onProgress: ((Long, Long) -> Unit)?
    ): AssetEntry {
        val id = if (namespaceId.isBlank()) name else "${namespaceId.trim('/')}/$name"
        val bytes = file.readBytes()
        files[id] = bytes
        onProgress?.invoke(bytes.size.toLong(), bytes.size.toLong())
        return AssetEntry(id, name, false, bytes.size.toLong())
    }

    override fun getAsset(assetId: String, destFile: File, onProgress: ((Long, Long) -> Unit)?) {
        val bytes = files[assetId] ?: error("Missing $assetId")
        destFile.parentFile?.mkdirs()
        destFile.writeBytes(bytes)
        onProgress?.invoke(bytes.size.toLong(), bytes.size.toLong())
    }

    override fun putJson(namespaceId: String, name: String, json: JsonObject): AssetEntry {
        val id = if (namespaceId.isBlank()) name else "${namespaceId.trim('/')}/$name"
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        files[id] = bytes
        return AssetEntry(id, name, false, bytes.size.toLong())
    }

    override fun getJson(assetId: String): JsonObject? {
        val bytes = files[assetId] ?: return null
        return JsonParser.parseString(String(bytes, Charsets.UTF_8)).asJsonObject
    }

    override fun deleteAsset(assetId: String) {
        files.remove(assetId)
    }

    override fun verifyRemoteAsset(assetId: String, expectedMd5: String, expectedSize: Long): Boolean {
        val bytes = files[assetId] ?: return false
        return bytes.size.toLong() == expectedSize
    }
}

class SyncOrchestratorTest {

    private fun seedStandaloneDict(db: LocalDb, pool: DictDatabasePool, dictId: String, title: String) {
        val dir = pool.dictDir(dictId).apply { mkdirs() }
        val dbFile = pool.dictDbFile(dictId)
        pool.createAndPopulateDictDb(dbFile) { d ->
            d.exec(
                "INSERT INTO terms (expression, reading, rules, score, glossary_json) " +
                    "VALUES ('星','ほし','',10,'[\"star\"]')"
            )
        }
        DictPackageCodec.writeDictMetaJson(
            targetFile = pool.dictMetaFile(dictId),
            id = dictId,
            title = title,
            revision = "1.0",
            format = "yomitan",
            sourceId = null,
            termCount = 1,
            metaCount = 0,
            kanjiCount = 0
        )
        db.withDb { d ->
            d.exec(
                """INSERT INTO dictionaries (
                     id, title, revision, priority, enabled, format,
                     term_count, meta_count, kanji_count, installed_at,
                     storage_version, content_md5, size_bytes, updated_at
                   ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                listOf(
                    dictId, title, "1.0", 10, 1, "yomitan",
                    1, 0, 0, "2026-12-01T00:00:00Z",
                    1, DictPackageCodec.computeFileMd5(dbFile), DictPackageCodec.computeDirSizeBytes(dir), "2026-12-01T00:00:00Z"
                )
            )
        }
    }

    @Test
    fun testFastForwardConflictCopyTombstoneAndSettingsRedaction() {
        val tmpA = Files.createTempDirectory("yoiya-sync-a").toFile()
        val tmpB = Files.createTempDirectory("yoiya-sync-b").toFile()
        val dbA = LocalDb(tmpA)
        val poolA = DictDatabasePool(dbA.dictsDir)
        val blobA = FushiBlobReader(dbA.fushiDictsDir, dbA.dictsDir)

        val dbB = LocalDb(tmpB)
        val poolB = DictDatabasePool(dbB.dictsDir)
        val blobB = FushiBlobReader(dbB.fushiDictsDir, dbB.dictsDir)

        val store = InMemoryAssetStore()
        try {
            val cfgA = SyncConfig(deviceId = "dev_a", deviceName = "PC-A", backendType = SyncBackendType.WEBDAV, syncDictionaries = true)
            val cfgB = SyncConfig(deviceId = "dev_b", deviceName = "Phone-B", backendType = SyncBackendType.WEBDAV, syncDictionaries = true)
            SyncConfigStore.save(dbA, cfgA)
            SyncConfigStore.save(dbB, cfgB)

            // Seed Device A with project + cover (>= 200B valid fixture) + settings (with secret!) + standalone dict
            dbA.coversDir.mkdirs()
            val validCoverBytes = ByteArray(256) { ((it * 31) and 0xFF).toByte() }
            File(dbA.coversDir, "c1.jpg").writeBytes(validCoverBytes)
            dbA.saveProject(JsonObject().apply {
                addProperty("id", "song_1")
                addProperty("kind", "project")
                addProperty("title", "天ノ弱")
                addProperty("coverUrl", "/covers/c1.jpg")
                add("blocks", JsonArray())
            })
            dbA.updateSettings(JsonObject().apply {
                addProperty("themeMode", "dark")
                addProperty("deepseekApiKey", "sk-never-sync-me")
                addProperty("referenceDirHint", "D:\\Secret\\LocalPath")
            })
            dbA.toggleSavedVocab("天ノ弱", "あまのじゃく", "contrarian")
            seedStandaloneDict(dbA, poolA, "dict_sync", "SyncDict")

            // Round 1: A pushes, B pulls
            val rA1 = SyncOrchestrator.runSync(dbA, poolA, blobA, store, cfgA)
            assertEquals(1, rA1.projectsPushed)
            assertEquals(1, rA1.dictsPushed)
            assertTrue(rA1.errors.isEmpty(), "Unexpected errors: ${rA1.errors}")

            // Verify secret API key & referenceDirHint did NOT enter remote settings JSON
            val remoteSettings = store.getJson("state/settings-dev_a.json")!!
            val remoteEntries = remoteSettings.getAsJsonObject("entries")
            assertFalse(remoteEntries.has("deepseekApiKey"))
            assertFalse(remoteEntries.has("referenceDirHint"))
            assertTrue(remoteEntries.has("themeMode"))

            val rB1 = SyncOrchestrator.runSync(dbB, poolB, blobB, store, cfgB)
            assertEquals(1, rB1.projectsPulled)
            assertEquals(1, rB1.dictsPulled)
            assertEquals("天ノ弱", dbB.getProject("song_1")?.get("title")?.asString)
            assertTrue(File(dbB.coversDir, "c1.jpg").exists())
            assertTrue(poolB.hasStandaloneDb("dict_sync"))
            assertEquals("dark", dbB.getSettings().get("themeMode").asString)
            assertEquals("", dbB.getSettings().get("deepseekApiKey").asString)
            assertEquals(1, dbB.listSavedVocab().size())

            // Round 2: Concurrent edit on BOTH A and B -> conflict copy protects BOTH translations!
            dbA.saveProject(dbA.getProject("song_1")!!.apply { addProperty("title", "天ノ弱 (PC编辑)") })
            Thread.sleep(20)
            dbB.saveProject(dbB.getProject("song_1")!!.apply { addProperty("title", "天ノ弱 (手机编辑)") })

            SyncOrchestrator.runSync(dbA, poolA, blobA, store, cfgA)
            val rB2 = SyncOrchestrator.runSync(dbB, poolB, blobB, store, cfgB)
            assertEquals(1, rB2.conflicts.size, "Concurrent edit must produce a conflict copy")
            val allB = dbB.getAllProjectsFull("project")
            assertEquals(2, allB.size, "Both PC and Phone versions must be preserved on B")
            assertTrue(allB.any { it.get("title").asString.contains("同步冲突") })

            // Round 3: Tombstone deletes song_2 on B, but does NOT delete a song re-added after deletedAt
            dbA.saveProject(JsonObject().apply {
                addProperty("id", "song_del")
                addProperty("kind", "project")
                addProperty("title", "ToDelete")
                add("blocks", JsonArray())
            })
            SyncOrchestrator.runSync(dbA, poolA, blobA, store, cfgA)
            SyncOrchestrator.runSync(dbB, poolB, blobB, store, cfgB)
            assertNotNull(dbB.getProject("song_del"))

            val deletedAt = System.currentTimeMillis() + 5000L
            dbA.deleteProject("song_del")
            dbA.recordTombstone("project", "song_del", "dev_a", deletedAt)
            SyncOrchestrator.runSync(dbA, poolA, blobA, store, cfgA)
            val rB3 = SyncOrchestrator.runSync(dbB, poolB, blobB, store, cfgB)
            assertEquals(1, rB3.tombstonesApplied)
            assertNull(dbB.getProject("song_del"))

            // Corrupt remote dict bytes -> MD5 manifest mismatch must reject download without polluting local DB!
            val tmpC = Files.createTempDirectory("yoiya-sync-c").toFile()
            val dbC = LocalDb(tmpC)
            val poolC = DictDatabasePool(dbC.dictsDir)
            val blobC = FushiBlobReader(dbC.fushiDictsDir, dbC.dictsDir)
            try {
                store.files["dictionaries/dict_sync.yydict.zip"] = byteArrayOf(1, 2, 3, 4, 5)
                val cfgC = SyncConfig(deviceId = "dev_c", deviceName = "Tablet-C", backendType = SyncBackendType.WEBDAV, syncDictionaries = true)
                val rC = SyncOrchestrator.runSync(dbC, poolC, blobC, store, cfgC)
                assertEquals(0, rC.dictsPulled)
                assertTrue(rC.errors.any { it.contains("校验") || it.contains("MD5") || it.contains("大小") })
                assertFalse(poolC.hasStandaloneDb("dict_sync"))
            } finally {
                poolC.closeAll()
                blobC.closeAll()
                dbC.close()
                tmpC.deleteRecursively()
            }

            // Remote legacy .tedict.zip alongside .yydict.zip must still be discovered and pulled cleanly
            val legacyStore = InMemoryAssetStore("mem://legacy-sync")
            val tmpLegacyPull = Files.createTempDirectory("yoiya-sync-legacy-pull").toFile()
            val dbLegacy = LocalDb(tmpLegacyPull)
            val poolLegacy = DictDatabasePool(dbLegacy.dictsDir)
            val blobLegacy = FushiBlobReader(dbLegacy.fushiDictsDir, dbLegacy.dictsDir)
            try {
                val legacyDictZip = File(tmpLegacyPull, "dict_sync.tedict.zip")
                DictPackageCodec.exportDictPackage(dbA, poolA, blobA, "dict_sync", legacyDictZip)
                legacyStore.files["dictionaries/dict_sync.tedict.zip"] = legacyDictZip.readBytes()
                val cfgL = SyncConfig(deviceId = "dev_l", deviceName = "LegacyPull-L", backendType = SyncBackendType.WEBDAV, syncDictionaries = true)
                val rL = SyncOrchestrator.runSync(dbLegacy, poolLegacy, blobLegacy, legacyStore, cfgL)
                assertTrue(rL.errors.isEmpty(), "Legacy .tedict.zip sync errors: ${rL.errors}")
                assertEquals(1, rL.dictsPulled)
                assertTrue(poolLegacy.hasStandaloneDb("dict_sync"))
            } finally {
                poolLegacy.closeAll()
                blobLegacy.closeAll()
                dbLegacy.close()
                tmpLegacyPull.deleteRecursively()
            }
        } finally {
            poolA.closeAll()
            blobA.closeAll()
            dbA.close()
            poolB.closeAll()
            blobB.closeAll()
            dbB.close()
            tmpA.deleteRecursively()
            tmpB.deleteRecursively()
        }
    }

    @Test
    fun testSyncRepairsMissingAndCorruptLocalCoverWhenProjectHashMatches() {
        val tmpA = Files.createTempDirectory("yoiya-sync-cov-a").toFile()
        val tmpB = Files.createTempDirectory("yoiya-sync-cov-b").toFile()
        val dbA = LocalDb(tmpA)
        val poolA = DictDatabasePool(dbA.dictsDir)
        val blobA = FushiBlobReader(dbA.fushiDictsDir, dbA.dictsDir)
        val dbB = LocalDb(tmpB)
        val poolB = DictDatabasePool(dbB.dictsDir)
        val blobB = FushiBlobReader(dbB.fushiDictsDir, dbB.dictsDir)
        val store = InMemoryAssetStore("mem://cover-repair")
        try {
            val cfgA = SyncConfig(deviceId = "dev_a", deviceName = "PC-A", backendType = SyncBackendType.WEBDAV, syncDictionaries = false)
            val cfgB = SyncConfig(deviceId = "dev_b", deviceName = "Phone-B", backendType = SyncBackendType.WEBDAV, syncDictionaries = false)
            SyncConfigStore.save(dbA, cfgA)
            SyncConfigStore.save(dbB, cfgB)

            val coverBytes = ByteArray(512) { idx -> ((idx * 17 + 3) and 0xFF).toByte() }
            dbA.coversDir.mkdirs()
            File(dbA.coversDir, "c1.jpg").writeBytes(coverBytes)
            dbA.saveProject(JsonObject().apply {
                addProperty("id", "song_cov")
                addProperty("kind", "project")
                addProperty("title", "Cover Repair Test")
                addProperty("coverUrl", "/covers/c1.jpg")
                add("blocks", JsonArray())
            })

            // Initial sync: A pushes, B pulls -> localHash == remoteHash on subsequent syncs
            assertTrue(SyncOrchestrator.runSync(dbA, poolA, blobA, store, cfgA).errors.isEmpty())
            assertTrue(SyncOrchestrator.runSync(dbB, poolB, blobB, store, cfgB).errors.isEmpty())
            val bCover = File(dbB.coversDir, "c1.jpg")
            assertTrue(bCover.exists() && bCover.readBytes().contentEquals(coverBytes))

            // Case 1: B deletes local cover file while project hash still matches remote
            assertTrue(bCover.delete())
            assertFalse(bCover.exists())
            val repairMissing = SyncOrchestrator.runSync(dbB, poolB, blobB, store, cfgB)
            assertTrue(repairMissing.errors.isEmpty(), "Repair missing cover errors: ${repairMissing.errors}")
            assertTrue(bCover.exists() && bCover.readBytes().contentEquals(coverBytes), "Missing cover must be re-downloaded when hashes match")

            // Case 2: B has corrupt tiny cover file (< 200B) while project hash still matches remote
            bCover.writeBytes(ByteArray(10) { 0x42 })
            val repairCorrupt = SyncOrchestrator.runSync(dbB, poolB, blobB, store, cfgB)
            assertTrue(repairCorrupt.errors.isEmpty(), "Repair corrupt cover errors: ${repairCorrupt.errors}")
            assertTrue(bCover.length() == coverBytes.size.toLong() && bCover.readBytes().contentEquals(coverBytes), "Corrupt cover must be repaired from remote")
        } finally {
            poolA.closeAll()
            blobA.closeAll()
            dbA.close()
            poolB.closeAll()
            blobB.closeAll()
            dbB.close()
            tmpA.deleteRecursively()
            tmpB.deleteRecursively()
        }
    }
}
