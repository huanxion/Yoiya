package com.yoiya.app.dict

import com.yoiya.app.data.LocalDb
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DictStorageMigratorTest {

    @Test
    fun testMigrateLegacyDictsPreservesLookupAndCleansLegacyTables() {
        val tmpDir = Files.createTempDirectory("yoiya-migrator-test").toFile()
        val db = LocalDb(tmpDir)
        val blobReader = FushiBlobReader(db.fushiDictsDir, db.dictsDir)
        val dictPool = DictDatabasePool(db.dictsDir)
        val svc = DictionaryService(db, blobReader, dictPool)

        try {
            // Seed 3 legacy storage_version=0 dictionaries:
            // 1. builtin term dict
            // 2. yomitan term + kanji + styles.css
            // 3. fushi dict with pitch/freq meta + mock blobs.bin + dict.zstd + term pointing into blob
            val fushiPayload = "[\"blob glossary definition\"]".toByteArray(Charsets.UTF_8)
            val legacyFushiDir = File(db.fushiDictsDir, "fushi_d3").apply { mkdirs() }
            File(legacyFushiDir, "blobs.bin").writeBytes(fushiPayload)
            File(legacyFushiDir, "dict.zstd").writeBytes(byteArrayOf(1, 2, 3, 4))
            File(legacyFushiDir, "styles.css").writeText(".fushi-test { color: blue; }", Charsets.UTF_8)

            val legacyYomDir = File(db.fushiDictsDir, "yom_d2").apply { mkdirs() }
            File(legacyYomDir, "styles.css").writeText(".yom-test { color: red; }", Charsets.UTF_8)

            db.withDb { d ->
                d.exec(
                    "INSERT INTO dictionaries (id, title, revision, priority, enabled, format, term_count, meta_count, kanji_count, source_id, installed_at, storage_version) " +
                        "VALUES ('builtin_d1','BuiltinCore','1.0',30,1,'builtin',1,0,0,'builtin','2026-01-01T00:00:00Z',0)"
                )
                d.exec(
                    "INSERT INTO dictionaries (id, title, revision, priority, enabled, format, term_count, meta_count, kanji_count, source_id, installed_at, storage_version) " +
                        "VALUES ('yom_d2','YomTest','2.0',10,1,'yomitan',2,0,1,'yom-src','2026-01-01T00:00:00Z',0)"
                )
                d.exec(
                    "INSERT INTO dictionaries (id, title, revision, priority, enabled, format, term_count, meta_count, kanji_count, source_id, installed_at, storage_version) " +
                        "VALUES ('fushi_d3','FushiTest','3.0',20,1,'fushi',1,2,0,'fushi:FushiTest','2026-01-01T00:00:00Z',0)"
                )

                // Builtin term
                d.exec(
                    "INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) " +
                        "VALUES ('builtin_d1','星屑','ほしくず','',5,'[\"stardust\"]')"
                )
                // Yomitan terms (same expression across dicts tests TermRowKey collision safety)
                d.exec(
                    "INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) " +
                        "VALUES ('yom_d2','星屑','ほしくず','',10,'[\"star dust (yomitan)\"]')"
                )
                d.exec(
                    "INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) " +
                        "VALUES ('yom_d2','怖気つく','おじけつく','',0,'[[\"星屑\",[\"alt\"]]]')"
                )
                // Yomitan kanji
                d.exec(
                    "INSERT INTO dict_kanji (dict_id, character, onyomi, kunyomi, tags, meanings_json, stats_json) " +
                        "VALUES ('yom_d2','星','セイ ショウ','ほし','kyoiku','[\"star\"]','{\"strokes\":\"9\"}')"
                )
                // Fushi blob term
                d.exec(
                    "INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) " +
                        "VALUES ('fushi_d3','星屑','ほしくず','',8,'{\"__fushiBlob\":true,\"offset\":0,\"len\":${fushiPayload.size}}')"
                )
                // Fushi pitch & freq meta
                d.exec(
                    "INSERT INTO dict_meta (dict_id, expression, mode, data_json) " +
                        "VALUES ('fushi_d3','星屑','pitch','{\"reading\":\"ほしくず\",\"pitches\":[{\"position\":2}]}')"
                )
                d.exec(
                    "INSERT INTO dict_meta (dict_id, expression, mode, data_json) " +
                        "VALUES ('fushi_d3','星屑','freq','{\"reading\":\"ほしくず\",\"frequency\":{\"value\":1234,\"displayValue\":\"1234\"}}')"
                )
            }

            assertTrue(DictStorageMigrator.needsMigration(db))
            val beforeLookup = svc.lookupDictionary("星屑", 0, DictLookupOptions(standaloneQuery = true))
            val beforeEntries = beforeLookup.getAsJsonArray("entries")
            val beforeKanji = beforeLookup.getAsJsonArray("kanji")
            assertEquals(3, beforeEntries.size(), "Expected 3 entries across 3 dicts before migration")
            assertEquals(1, beforeKanji.size())

            // Run migration
            val events = mutableListOf<MigrationProgress>()
            val didMigrate = DictStorageMigrator.migrateIfNeeded(db, dictPool, blobReader) { events.add(it) }
            assertTrue(didMigrate)
            assertTrue(events.any { it.phase == "done" })
            assertFalse(DictStorageMigrator.needsMigration(db))

            // Re-run is a no-op
            assertFalse(DictStorageMigrator.migrateIfNeeded(db, dictPool, blobReader))

            // Verify storage_version=1 and standalone files exist
            val list = db.listDictionaries()
            assertEquals(3, list.size())
            for (el in list) {
                val o = el.asJsonObject
                val id = o.get("id").asString
                assertEquals(1, o.get("storageVersion").asInt, "Expected storageVersion=1 for $id")
                assertTrue(dictPool.dictDbFile(id).exists(), "Missing dict.db for $id")
                assertTrue(dictPool.dictMetaFile(id).exists(), "Missing dict_meta.json for $id")
                assertTrue(o.get("contentMd5").asString.length == 32, "Missing MD5 for $id")
                assertTrue(o.get("sizeBytes").asLong > 0L, "Missing sizeBytes for $id")
            }

            // Verify sidecars moved and legacy dirs cleaned up
            assertTrue(File(dictPool.dictDir("fushi_d3"), "blobs.bin").exists())
            assertTrue(File(dictPool.dictDir("fushi_d3"), "dict.zstd").exists())
            assertTrue(File(dictPool.dictDir("fushi_d3"), "styles.css").exists())
            assertTrue(File(dictPool.dictDir("yom_d2"), "styles.css").exists())
            assertFalse(legacyFushiDir.exists(), "Legacy fushi_dicts/fushi_d3 should be removed after commit")
            assertFalse(legacyYomDir.exists(), "Legacy fushi_dicts/yom_d2 should be removed after commit")

            // Verify legacy tables emptied
            db.withDb { d ->
                assertEquals(0, d.query("SELECT COUNT(*) FROM dict_terms") { it.getInt(0) }.first())
                assertEquals(0, d.query("SELECT COUNT(*) FROM dict_meta") { it.getInt(0) }.first())
                assertEquals(0, d.query("SELECT COUNT(*) FROM dict_kanji") { it.getInt(0) }.first())
            }

            // Verify lookup after migration matches identically (and row id=1 in each dict.db does NOT collide!)
            svc.invalidateDictCaches()
            val afterLookup = svc.lookupDictionary("星屑", 0, DictLookupOptions(standaloneQuery = true))
            val afterEntries = afterLookup.getAsJsonArray("entries")
            val afterKanji = afterLookup.getAsJsonArray("kanji")
            assertEquals(3, afterEntries.size(), "All 3 dicts' entries must appear without rowId collision")
            assertEquals(1, afterKanji.size())
            assertEquals(
                beforeEntries.map { it.asJsonObject.get("dictId").asString to it.asJsonObject.get("glossary").toString() },
                afterEntries.map { it.asJsonObject.get("dictId").asString to it.asJsonObject.get("glossary").toString() }
            )
            // Verify pitch & freq still attached
            val firstEntry = afterEntries.get(0).asJsonObject
            assertEquals(1, firstEntry.getAsJsonArray("pitches").size())
            assertEquals(2, firstEntry.getAsJsonArray("pitches").get(0).asJsonObject.get("position").asInt)
            assertEquals(1, firstEntry.getAsJsonArray("frequencies").size())
            assertEquals("1234", firstEntry.getAsJsonArray("frequencies").get(0).asJsonObject.get("displayValue").asString)

            // Verify styles still loaded from dicts/
            val styles = blobReader.getAllDictionaryStyles()
            assertEquals(".fushi-test { color: blue; }", styles.get("fushi_d3")?.asString)
            assertEquals(".yom-test { color: red; }", styles.get("yom_d2")?.asString)
        } finally {
            dictPool.closeAll()
            blobReader.closeAll()
            db.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testLocalDbV5SchemaHelpersAndSnapshot() {
        val tmpDir = Files.createTempDirectory("yoiya-v5-test").toFile()
        val db = LocalDb(tmpDir)
        try {
            val saved = db.saveProject(com.google.gson.JsonObject().apply {
                addProperty("kind", "project")
                addProperty("title", "千本桜")
                addProperty("artist", "黒うさP")
            })
            assertTrue(saved.get("contentHash").asString.length == 64)
            assertTrue(saved.get("localAddedAt").asLong > 0L)

            db.setDeviceKv("device_id", "\"dev-test-1\"")
            assertEquals("\"dev-test-1\"", db.getDeviceKv("device_id"))
            assertTrue(db.listAllDeviceKv().containsKey("device_id"))
            db.deleteDeviceKv("device_id")
            assertEquals(null, db.getDeviceKv("device_id"))

            val snap = File(tmpDir, "snapshot.db")
            db.exportCleanSnapshot(snap)
            assertTrue(snap.exists() && snap.length() > 0L)
            db.reopen()
            assertEquals("千本桜", db.getProject(saved.get("id").asString)?.get("title")?.asString)
        } finally {
            db.close()
            tmpDir.deleteRecursively()
        }
    }
}
