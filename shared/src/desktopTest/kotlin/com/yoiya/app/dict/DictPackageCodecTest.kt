package com.yoiya.app.dict

import com.yoiya.app.data.LocalDb
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DictPackageCodecTest {

    private fun seedStandaloneDict(
        db: LocalDb,
        dictPool: DictDatabasePool,
        dictId: String,
        title: String,
        priority: Int,
        enabled: Boolean,
        css: String = ".sample { font-weight: bold; }"
    ) {
        val dir = dictPool.dictDir(dictId).apply { mkdirs() }
        val dbFile = dictPool.dictDbFile(dictId)
        dictPool.createAndPopulateDictDb(dbFile) { d ->
            d.exec(
                "INSERT INTO terms (expression, reading, definition_tags, rules, score, glossary_json, sequence, term_tags) " +
                    "VALUES ('夜光','やこう','n','',10,'[\"night glow\"]',1,'')"
            )
            d.exec(
                "INSERT INTO meta (expression, mode, data_json) " +
                    "VALUES ('夜光','pitch','{\"reading\":\"やこう\",\"pitches\":[{\"position\":0}]}')"
            )
            d.exec(
                "INSERT INTO kanji (character, onyomi, kunyomi, tags, meanings_json, stats_json) " +
                    "VALUES ('夜','ヤ','よる','kyoiku','[\"night\"]','{}')"
            )
        }
        File(dir, "styles.css").writeText(css, Charsets.UTF_8)
        DictPackageCodec.writeDictMetaJson(
            targetFile = dictPool.dictMetaFile(dictId),
            id = dictId,
            title = title,
            revision = "2026.12",
            format = "yomitan",
            sourceId = "custom:$dictId",
            termCount = 1,
            metaCount = 1,
            kanjiCount = 1
        )
        val md5 = DictPackageCodec.computeFileMd5(dbFile)
        val sizeBytes = DictPackageCodec.computeDirSizeBytes(dir)
        db.withDb { d ->
            d.exec(
                """INSERT INTO dictionaries (
                     id, title, revision, priority, enabled, format,
                     term_count, meta_count, kanji_count, source_id, installed_at,
                     storage_version, content_md5, size_bytes, updated_at
                   ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                listOf(
                    dictId, title, "2026.12", priority, if (enabled) 1 else 0, "yomitan",
                    1, 1, 1, "custom:$dictId", "2026-12-01T00:00:00Z",
                    1, md5, sizeBytes, "2026-12-01T00:00:00Z"
                )
            )
        }
    }

    @Test
    fun testExportImportRoundTripAndReplacePreservesSettings() {
        val srcTmp = Files.createTempDirectory("yoiya-codec-src").toFile()
        val dstTmp = Files.createTempDirectory("yoiya-codec-dst").toFile()
        val srcDb = LocalDb(srcTmp)
        val srcPool = DictDatabasePool(srcDb.dictsDir)
        val srcBlob = FushiBlobReader(srcDb.fushiDictsDir, srcDb.dictsDir)

        val dstDb = LocalDb(dstTmp)
        val dstPool = DictDatabasePool(dstDb.dictsDir)
        val dstBlob = FushiBlobReader(dstDb.fushiDictsDir, dstDb.dictsDir)
        val dstSvc = DictionaryService(dstDb, dstBlob, dstPool)

        try {
            seedStandaloneDict(srcDb, srcPool, "dict_glow", "夜光辞典", priority = 10, enabled = true)
            val pkgFile = File(srcTmp, "dict_glow.yydict.zip")
            val exported = DictPackageCodec.exportDictPackage(srcDb, srcPool, srcBlob, "dict_glow", pkgFile)
            assertTrue(pkgFile.exists() && exported.sizeBytes > 0L)
            assertEquals(32, exported.md5.length)
            assertTrue(DictPackageCodec.isDictPackage(pkgFile))

            // Wrong MD5 must fail cleanly without touching dstDb
            assertFailsWith<IllegalStateException> {
                DictPackageCodec.importDictPackage(
                    dstDb, dstPool, dstBlob, pkgFile,
                    expectedMd5 = "00000000000000000000000000000000"
                )
            }
            assertEquals(0, dstDb.listDictionaries().size())

            // Valid import into empty DB
            val imported = DictPackageCodec.importDictPackage(
                dstDb, dstPool, dstBlob, pkgFile,
                expectedMd5 = exported.md5
            )
            assertEquals("dict_glow", imported.dictId)
            assertEquals("夜光辞典", imported.title)
            assertEquals(1, imported.termCount)
            assertEquals(1, imported.metaCount)
            assertEquals(1, imported.kanjiCount)

            val res = dstSvc.lookupDictionary("夜光", 0, DictLookupOptions(standaloneQuery = true))
            assertEquals(1, res.getAsJsonArray("entries").size())
            assertEquals(1, res.getAsJsonArray("kanji").size())
            assertEquals(".sample { font-weight: bold; }", dstBlob.getAllDictionaryStyles().get("dict_glow")?.asString)

            // Replace existing dict must preserve user's enabled=false and priority=77
            dstDb.updateDictionary("dict_glow", enabled = false, priority = 77)
            val reimported = DictPackageCodec.importDictPackage(
                dstDb, dstPool, dstBlob, pkgFile,
                replaceDictId = "dict_glow"
            )
            assertEquals("dict_glow", reimported.dictId)
            val row = dstDb.getDictionaryRow("dict_glow")!!
            assertFalse(row.get("enabled").asBoolean)
            assertEquals(77, row.get("priority").asInt)
        } finally {
            srcPool.closeAll()
            srcBlob.closeAll()
            srcDb.close()
            dstPool.closeAll()
            dstBlob.closeAll()
            dstDb.close()
            srcTmp.deleteRecursively()
            dstTmp.deleteRecursively()
        }
    }

    @Test
    fun testZipSlipRejected() {
        val tmpDir = Files.createTempDirectory("yoiya-zipslip-test").toFile()
        val db = LocalDb(tmpDir)
        val pool = DictDatabasePool(db.dictsDir)
        val blob = FushiBlobReader(db.fushiDictsDir, db.dictsDir)
        try {
            val evilZip = File(tmpDir, "evil.yydict.zip")
            ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
                zos.putNextEntry(ZipEntry("../evil.txt"))
                zos.write("pwned".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("dict_meta.json"))
                zos.write("{}".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("dict.db"))
                zos.write(ByteArray(16))
                zos.closeEntry()
            }
            assertFailsWith<SecurityException> {
                DictPackageCodec.importDictPackage(db, pool, blob, evilZip)
            }
            assertFalse(File(tmpDir, "evil.txt").exists())
            assertFalse(File(db.tmpDir, "evil.txt").exists())
        } finally {
            pool.closeAll()
            blob.closeAll()
            db.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testLegacyTeDictFilenameAccepted() {
        val srcTmp = Files.createTempDirectory("yoiya-legacy-tedict-src").toFile()
        val dstTmp = Files.createTempDirectory("yoiya-legacy-tedict-dst").toFile()
        val srcDb = LocalDb(srcTmp)
        val srcPool = DictDatabasePool(srcDb.dictsDir)
        val srcBlob = FushiBlobReader(srcDb.fushiDictsDir, srcDb.dictsDir)
        val dstDb = LocalDb(dstTmp)
        val dstPool = DictDatabasePool(dstDb.dictsDir)
        val dstBlob = FushiBlobReader(dstDb.fushiDictsDir, dstDb.dictsDir)
        try {
            seedStandaloneDict(srcDb, srcPool, "dict_legacy", "旧格式辞典", priority = 20, enabled = true)
            val legacyPkg = File(srcTmp, "dict_legacy.tedict.zip")
            DictPackageCodec.exportDictPackage(srcDb, srcPool, srcBlob, "dict_legacy", legacyPkg)
            assertTrue(DictPackageCodec.isDictPackageFilename(legacyPkg.name))
            assertEquals("dict_legacy", DictPackageCodec.stripDictPackageExt(legacyPkg.name))
            assertTrue(DictPackageCodec.isDictPackage(legacyPkg))

            val imported = DictPackageCodec.importDictPackage(dstDb, dstPool, dstBlob, legacyPkg)
            assertEquals("dict_legacy", imported.dictId)
            assertTrue(dstPool.hasStandaloneDb("dict_legacy"))
        } finally {
            srcPool.closeAll(); srcBlob.closeAll(); srcDb.close()
            dstPool.closeAll(); dstBlob.closeAll(); dstDb.close()
            srcTmp.deleteRecursively()
            dstTmp.deleteRecursively()
        }
    }
}
