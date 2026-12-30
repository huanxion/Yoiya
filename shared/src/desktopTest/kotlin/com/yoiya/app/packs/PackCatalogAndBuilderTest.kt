package com.yoiya.app.packs

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.DictionaryService
import com.yoiya.app.dict.FushiBlobReader
import com.yoiya.app.sync.InMemoryAssetStore
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PackCatalogAndBuilderTest {

    private fun seedStandaloneDict(
        db: LocalDb,
        pool: DictDatabasePool,
        dictId: String,
        title: String,
        sourceId: String? = dictId
    ) {
        val dir = pool.dictDir(dictId).apply { mkdirs() }
        val dbFile = pool.dictDbFile(dictId)
        pool.createAndPopulateDictDb(dbFile) { d ->
            d.exec(
                "INSERT INTO terms (expression, reading, rules, score, glossary_json) " +
                    "VALUES ('夜明け','よあけ','n',10,'[\"dawn\"]')"
            )
        }
        DictPackageCodec.writeDictMetaJson(
            targetFile = pool.dictMetaFile(dictId),
            id = dictId,
            title = title,
            revision = "1.0",
            format = "yomitan",
            sourceId = sourceId,
            termCount = 1,
            metaCount = 0,
            kanjiCount = 0
        )
        db.withDb { d ->
            d.exec(
                """INSERT INTO dictionaries (
                     id, title, revision, priority, enabled, format,
                     term_count, meta_count, kanji_count, source_id, installed_at,
                     storage_version, content_md5, size_bytes, updated_at
                   ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                listOf(
                    dictId, title, "1.0", 10, 1, "yomitan",
                    1, 0, 0, sourceId, "2026-12-01T00:00:00Z",
                    1, DictPackageCodec.computeFileMd5(dbFile),
                    DictPackageCodec.computeDirSizeBytes(dir),
                    "2026-12-01T00:00:00Z"
                )
            )
        }
    }

    private fun seedAuthorDb(db: LocalDb, pool: DictDatabasePool) {
        db.coversDir.mkdirs()
        File(db.coversDir, "ref1.jpg").writeBytes(byteArrayOf(11, 22, 33, 44))
        File(db.coversDir, "ref2.jpg").writeBytes(byteArrayOf(55, 66, 77, 88))
        File(db.coversDir, "priv.jpg").writeBytes(byteArrayOf(99, 100, 101))

        db.saveProject(JsonObject().apply {
            addProperty("id", "priv_song_1")
            addProperty("kind", "project")
            addProperty("title", "私密未发布翻译")
            addProperty("artist", "PrivateArtist")
            addProperty("coverUrl", "/covers/priv.jpg")
            add("blocks", JsonArray())
        })
        db.saveProject(JsonObject().apply {
            addProperty("id", "ref_song_1")
            addProperty("kind", "reference")
            addProperty("title", "1000年生きてる")
            addProperty("artist", "いよわ")
            addProperty("coverUrl", "/covers/ref1.jpg")
            add("blocks", JsonArray())
        })
        db.saveProject(JsonObject().apply {
            addProperty("id", "ref_song_2")
            addProperty("kind", "reference")
            addProperty("title", "少女レイ")
            addProperty("artist", "みきとP")
            addProperty("coverUrl", "/covers/ref2.jpg")
            add("blocks", JsonArray())
        })
        db.updateSettings(JsonObject().apply {
            addProperty("deepseekApiKey", "sk-author-secret-do-not-leak")
            addProperty("themeMode", "dark")
        })
        db.setDeviceKv("pack_sources", """{"authorModeUnlocked":true}""")
        db.setDeviceKv("sync_config", """{"webdavPassword":"secret-sync-password"}""")

        seedStandaloneDict(db, pool, "dict_vocaloid", "术力口核心词典", sourceId = "dict_vocaloid")
    }

    @Test
    fun testPublishIncrementalSkipPrivacyInstallRepairAndTamperRejection() {
        val authorDir = Files.createTempDirectory("te-pack-author").toFile()
        val clientDir = Files.createTempDirectory("te-pack-client").toFile()
        val tamperClientDir = Files.createTempDirectory("te-pack-tamper").toFile()

        val authorDb = LocalDb(authorDir)
        val authorPool = DictDatabasePool(authorDb.dictsDir)
        val authorBlob = FushiBlobReader(authorDb.fushiDictsDir, authorDb.dictsDir)

        val clientDb = LocalDb(clientDir)
        val clientPool = DictDatabasePool(clientDb.dictsDir)
        val clientBlob = FushiBlobReader(clientDb.fushiDictsDir, clientDb.dictsDir)
        val clientDictService = DictionaryService(clientDb, clientBlob, clientPool)

        val tamperDb = LocalDb(tamperClientDir)
        val tamperPool = DictDatabasePool(tamperDb.dictsDir)
        val tamperBlob = FushiBlobReader(tamperDb.fushiDictsDir, tamperDb.dictsDir)
        val tamperDictService = DictionaryService(tamperDb, tamperBlob, tamperPool)

        val store = InMemoryAssetStore("mem://packs")
        try {
            seedAuthorDb(authorDb, authorPool)

            val options = PackBuildOptions(
                includeReferences = true,
                selectedDictIds = listOf("dict_vocaloid"),
                catalogTitle = "测试推荐包",
                catalogVersion = "1.0.0",
                author = "Author",
                presetTitle = "一键推荐"
            )

            // 1. First publish uploads both ref pack & dict pack
            val pub1 = PackBuilderService.publishToSyncBackend(authorDb, authorPool, authorBlob, store, options)
            assertEquals(2, pub1.uploadedCount)
            assertEquals(0, pub1.skippedCount)
            assertTrue(store.files.containsKey("packs/catalog.json"))

            // 2. Re-publish unchanged skips both files incrementally
            val pub2 = PackBuilderService.publishToSyncBackend(authorDb, authorPool, authorBlob, store, options)
            assertEquals(0, pub2.uploadedCount)
            assertEquals(2, pub2.skippedCount)

            // 3. Client loads merged catalog and sees both items + preset as not installed
            val catalog = PackCatalogService.loadMergedCatalog(clientDb, clientPool, clientDictService, store)
            val refItem = catalog.items.firstOrNull { it.id == "yy-reference-pack" }
            val dictItem = catalog.items.firstOrNull { it.id == "dict_vocaloid" }
            assertTrue(refItem != null, "Reference pack must appear in merged catalog")
            assertTrue(dictItem != null, "Dictionary pack must appear in merged catalog")
            assertFalse(refItem.installed)
            assertFalse(dictItem.installed)
            assertTrue(catalog.presets.any { it.id == "author-recommended" && it.itemIds.size == 2 })

            // 4. Install both items on clean client
            val refInstall = PackInstallerService.installCatalogItem(
                clientDb, clientPool, clientBlob, clientDictService, refItem, store
            )
            val dictInstall = PackInstallerService.installCatalogItem(
                clientDb, clientPool, clientBlob, clientDictService, dictItem, store
            )
            assertEquals(2, refInstall.referencesImported)
            assertEquals("dict_vocaloid", dictInstall.dictId)

            // Verify references + covers + dict exist on client
            assertEquals(2, clientDb.getAllProjectsFull("reference").size)
            assertTrue(File(clientDb.coversDir, "ref1.jpg").exists())
            assertTrue(File(clientDb.coversDir, "ref2.jpg").exists())
            assertTrue(clientPool.hasStandaloneDb("dict_vocaloid"))
            val terms = clientPool.withDictDb("dict_vocaloid") { d ->
                d.query("SELECT expression FROM terms") { it.getString(0) ?: "" }
            }.orEmpty()
            assertEquals(listOf("夜明け"), terms)

            // Verify ZERO private data / secrets / device_kv leaked
            assertEquals(0, clientDb.getAllProjectsFull("project").size)
            assertFalse(File(clientDb.coversDir, "priv.jpg").exists())
            assertEquals("", clientDb.getSettings().get("deepseekApiKey").asString)
            assertEquals(null, clientDb.getDeviceKv("sync_config"))
            assertFalse(PackSourceStore.load(clientDb).authorModeUnlocked)

            // 5. Reload catalog shows installed = true
            val reloaded = PackCatalogService.loadMergedCatalog(clientDb, clientPool, clientDictService, store)
            assertTrue(reloaded.items.first { it.id == "yy-reference-pack" }.installed)
            assertTrue(reloaded.items.first { it.id == "dict_vocaloid" }.installed)
            assertFalse(reloaded.items.first { it.id == "dict_vocaloid" }.needsRepair)

            // 6. Delete standalone dict.db -> catalog detects needsRepair = true
            clientPool.closeDict("dict_vocaloid")
            assertTrue(clientPool.dictDbFile("dict_vocaloid").delete())
            val repairCatalog = PackCatalogService.loadMergedCatalog(clientDb, clientPool, clientDictService, store)
            val brokenDict = repairCatalog.items.first { it.id == "dict_vocaloid" }
            assertFalse(brokenDict.installed)
            assertTrue(brokenDict.needsRepair)

            // 7. MD5 tamper rejection leaves tamper client clean
            store.files["packs/dicts/dict_vocaloid.yydict.zip"] = byteArrayOf(1, 2, 3, 4, 5, 6)
            assertFailsWith<IllegalStateException> {
                PackInstallerService.installCatalogItem(
                    tamperDb, tamperPool, tamperBlob, tamperDictService, dictItem, store
                )
            }
            assertFalse(tamperPool.hasStandaloneDb("dict_vocaloid"))
            assertEquals(0, tamperDb.listDictionaries().size())
        } finally {
            authorPool.closeAll(); authorBlob.closeAll(); authorDb.close()
            clientPool.closeAll(); clientBlob.closeAll(); clientDb.close()
            tamperPool.closeAll(); tamperBlob.closeAll(); tamperDb.close()
            authorDir.deleteRecursively()
            clientDir.deleteRecursively()
            tamperClientDir.deleteRecursively()
        }
    }

    @Test
    fun testInstallOfflineFileForYyPackAndLegacyTePack() {
        val authorDir = Files.createTempDirectory("yy-offline-author").toFile()
        val exportDir = Files.createTempDirectory("yy-offline-export").toFile()
        val clientDir = Files.createTempDirectory("yy-offline-client").toFile()

        val authorDb = LocalDb(authorDir)
        val authorPool = DictDatabasePool(authorDb.dictsDir)
        val authorBlob = FushiBlobReader(authorDb.fushiDictsDir, authorDb.dictsDir)

        val clientDb = LocalDb(clientDir)
        val clientPool = DictDatabasePool(clientDb.dictsDir)
        val clientBlob = FushiBlobReader(clientDb.fushiDictsDir, clientDb.dictsDir)
        val clientDictService = DictionaryService(clientDb, clientBlob, clientPool)

        try {
            seedAuthorDb(authorDb, authorPool)
            val built = PackBuilderService.buildLocalPackDirectory(
                authorDb,
                authorPool,
                authorBlob,
                exportDir,
                PackBuildOptions(
                    includeReferences = true,
                    selectedDictIds = listOf("dict_vocaloid"),
                    catalogTitle = "离线测试包",
                    catalogVersion = "2.0.0"
                )
            )
            val refZip = File(exportDir, built.catalog.items.first { it.kind == PackItemKind.REFERENCE_PACK }.url)
            val dictZip = File(exportDir, built.catalog.items.first { it.kind == PackItemKind.DICTIONARY_PACK }.url)
            assertTrue(refZip.exists())
            assertTrue(dictZip.exists())

            val refRes = PackInstallerService.installOfflineFile(
                clientDb, clientPool, clientBlob, clientDictService, refZip, refZip.name
            )
            assertEquals(PackItemKind.REFERENCE_PACK, refRes.kind)
            assertEquals(2, refRes.referencesImported)
            assertEquals(0, clientDb.getAllProjectsFull("project").size)

            val dictRes = PackInstallerService.installOfflineFile(
                clientDb, clientPool, clientBlob, clientDictService, dictZip, dictZip.name
            )
            assertEquals(PackItemKind.DICTIONARY_PACK, dictRes.kind)
            assertEquals("dict_vocaloid", dictRes.dictId)
            assertTrue(clientPool.hasStandaloneDb("dict_vocaloid"))

            // Verify legacy .tepack.zip and .tedict.zip offline files also install seamlessly
            val legacyRefZip = File(exportDir, "legacy_refs.tepack.zip")
            refZip.copyTo(legacyRefZip, overwrite = true)
            val legacyDictZip = File(exportDir, "legacy_dict.tedict.zip")
            dictZip.copyTo(legacyDictZip, overwrite = true)
            val legacyRefRes = PackInstallerService.installOfflineFile(
                clientDb, clientPool, clientBlob, clientDictService, legacyRefZip, legacyRefZip.name
            )
            assertEquals(PackItemKind.REFERENCE_PACK, legacyRefRes.kind)
            val legacyDictRes = PackInstallerService.installOfflineFile(
                clientDb, clientPool, clientBlob, clientDictService, legacyDictZip, legacyDictZip.name
            )
            assertEquals("dict_vocaloid", legacyDictRes.dictId)
        } finally {
            authorPool.closeAll(); authorBlob.closeAll(); authorDb.close()
            clientPool.closeAll(); clientBlob.closeAll(); clientDb.close()
            authorDir.deleteRecursively()
            exportDir.deleteRecursively()
            clientDir.deleteRecursively()
        }
    }
}
