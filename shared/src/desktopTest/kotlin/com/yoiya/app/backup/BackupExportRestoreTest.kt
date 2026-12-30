package com.yoiya.app.backup

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.data.openSqlEngine
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.DictPackageCodec
import com.yoiya.app.dict.FushiBlobReader
import com.yoiya.app.scrape.LyricsScraperService
import com.yoiya.ui.platform.resolveCoverModel
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupExportRestoreTest {

    private fun seedStandaloneDict(
        db: LocalDb,
        pool: DictDatabasePool,
        dictId: String,
        title: String,
        priority: Int = 10,
        enabled: Boolean = true
    ) {
        val dir = pool.dictDir(dictId).apply { mkdirs() }
        val dbFile = pool.dictDbFile(dictId)
        pool.createAndPopulateDictDb(dbFile) { d ->
            d.exec(
                "INSERT INTO terms (expression, reading, rules, score, glossary_json) " +
                    "VALUES ('蒼穹','そうきゅう','',5,'[\"blue sky\"]')"
            )
        }
        File(dir, "styles.css").writeText(".$dictId { color: teal; }", Charsets.UTF_8)
        DictPackageCodec.writeDictMetaJson(
            targetFile = pool.dictMetaFile(dictId),
            id = dictId,
            title = title,
            revision = "1.0",
            format = "yomitan",
            sourceId = "src:$dictId",
            termCount = 1,
            metaCount = 0,
            kanjiCount = 0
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
                    dictId, title, "1.0", priority, if (enabled) 1 else 0, "yomitan",
                    1, 0, 0, "src:$dictId", "2026-12-01T00:00:00Z",
                    1, md5, sizeBytes, "2026-12-01T00:00:00Z"
                )
            )
        }
    }

    private fun seedRichDb(db: LocalDb, pool: DictDatabasePool) {
        db.coversDir.mkdirs()
        File(db.coversDir, "ref_cover.jpg").writeBytes(byteArrayOf(1, 2, 3, 4))
        File(db.coversDir, "proj_cover.jpg").writeBytes(byteArrayOf(5, 6, 7, 8))
        File(db.coversDir, "orphan_cover.jpg").writeBytes(byteArrayOf(9, 9, 9, 9))

        db.saveProject(JsonObject().apply {
            addProperty("id", "proj_1")
            addProperty("kind", "project")
            addProperty("title", "ローリンガール")
            addProperty("artist", "wowaka")
            addProperty("coverUrl", "/covers/proj_cover.jpg")
            add("blocks", JsonArray())
        })
        db.saveProject(JsonObject().apply {
            addProperty("id", "ref_1")
            addProperty("kind", "reference")
            addProperty("title", "メルト")
            addProperty("artist", "ryo")
            addProperty("coverUrl", "/covers/ref_cover.jpg")
            add("blocks", JsonArray())
        })
        db.saveEditorPosition("proj_1", "line_1", 2, 120)
        db.toggleSavedVocab("蒼穹", "そうきゅう", "blue sky")
        db.pushDictHistory("蒼穹")

        db.updateSettings(JsonObject().apply {
            addProperty("themeMode", "dark")
            addProperty("deepseekApiKey", "sk-secret-deepseek")
            addProperty("geminiApiKey", "AIza-secret-gemini")
            addProperty("deeplApiKey", "deepl-secret")
            addProperty("httpProxy", "http://127.0.0.1:7890")
            addProperty("referenceDirHint", "C:\\LocalOnly\\Refs")
            add("aiProviders", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("id", "deepseek")
                    addProperty("name", "DeepSeek")
                    addProperty("protocol", "openai")
                    addProperty("apiKey", "sk-provider-secret")
                    addProperty("baseUrl", "https://api.deepseek.com/v1")
                    addProperty("model", "deepseek-chat")
                    add("models", JsonArray().apply { add("deepseek-chat") })
                    addProperty("enabled", true)
                })
            })
        })
        db.setDeviceKv("sync_webdav_url", "\"https://dav.example.com\"")
        db.setDeviceKv("device_id", "\"dev-src-001\"")

        seedStandaloneDict(db, pool, "dict_a", "CoreJA", priority = 10, enabled = true)
        seedStandaloneDict(db, pool, "dict_b", "ExtraJA", priority = 20, enabled = false)
    }

    @Test
    fun testCategoryFilteringAndSecretRedaction() {
        val tmpDir = Files.createTempDirectory("yoiya-bak-export").toFile()
        val db = LocalDb(tmpDir)
        val pool = DictDatabasePool(db.dictsDir)
        val blob = FushiBlobReader(db.fushiDictsDir, db.dictsDir)
        try {
            seedRichDb(db, pool)

            // 1. Export references + dict_a only
            val refZip = File(tmpDir, "refs_only.yypack.zip")
            val refExport = BackupExportService.exportBackup(
                db, pool, blob, refZip,
                BackupExportOptions(
                    categories = setOf(BackupCategory.REFERENCES, BackupCategory.DICTIONARIES),
                    selectedDictIds = setOf("dict_a")
                )
            )
            assertEquals(0, refExport.meta.projectCount)
            assertEquals(1, refExport.meta.referenceCount)
            assertEquals(1, refExport.meta.coverCount)
            assertEquals(1, refExport.meta.dictCount)
            assertEquals(listOf("dict_a"), refExport.meta.dictIds)
            assertFalse(refExport.meta.includesSecrets)

            val inspect = BackupRestoreService.inspectBackup(refZip)
            assertFalse(inspect.isFromNewerApp)
            assertEquals(listOf("CoreJA"), inspect.dictTitles)

            ZipFile(refZip).use { zf ->
                assertNotNull(zf.getEntry("covers/ref_cover.jpg"))
                assertEquals(null, zf.getEntry("covers/proj_cover.jpg"))
                assertEquals(null, zf.getEntry("covers/orphan_cover.jpg"))
                assertNotNull(zf.getEntry("dicts/dict_a/dict.db"))
                assertEquals(null, zf.getEntry("dicts/dict_b/dict.db"))
            }

            // 2. Settings default redaction strips API keys & referenceDirHint & device_kv
            val redactedZip = File(tmpDir, "settings_redacted.yybackup.zip")
            BackupExportService.exportBackup(
                db, pool, blob, redactedZip,
                BackupExportOptions(categories = setOf(BackupCategory.SETTINGS), includeSecrets = false)
            )
            verifyZipSettingsAndDeviceKv(redactedZip, expectSecrets = false)

            // 3. Personal migration with includeSecrets=true keeps API keys, still strips device_kv & referenceDirHint
            val secretsZip = File(tmpDir, "settings_secrets.yybackup.zip")
            BackupExportService.exportBackup(
                db, pool, blob, secretsZip,
                BackupExportOptions(categories = setOf(BackupCategory.SETTINGS), includeSecrets = true)
            )
            verifyZipSettingsAndDeviceKv(secretsZip, expectSecrets = true)

            // 4. Pack mode forces secret stripping even if includeSecrets=true
            val packZip = File(tmpDir, "forced_strip.yypack.zip")
            val packRes = BackupExportService.exportBackup(
                db, pool, blob, packZip,
                BackupExportOptions(
                    categories = setOf(BackupCategory.SETTINGS, BackupCategory.REFERENCES),
                    includeSecrets = true,
                    packDescriptor = PackDescriptor("p1", "Test Pack", "1.0")
                )
            )
            assertFalse(packRes.meta.includesSecrets)
            verifyZipSettingsAndDeviceKv(packZip, expectSecrets = false)
        } finally {
            pool.closeAll()
            blob.closeAll()
            db.close()
            tmpDir.deleteRecursively()
        }
    }

    private fun verifyZipSettingsAndDeviceKv(zipFile: File, expectSecrets: Boolean) {
        val dbCopy = File.createTempFile("inspect-", ".db")
        try {
            ZipFile(zipFile).use { zf ->
                zf.getInputStream(zf.getEntry("yoiya.db")).use { inp ->
                    FileOutputStream(dbCopy).use { out -> inp.copyTo(out) }
                }
            }
            openSqlEngine(dbCopy).use { d ->
                assertEquals(0, d.query("SELECT COUNT(*) FROM device_kv") { it.getInt(0) }.first())
                val keys = d.query("SELECT key, value_json FROM settings") {
                    (it.getString(0) ?: "") to (it.getString(1) ?: "")
                }.toMap()
                assertFalse(keys.containsKey("referenceDirHint"), "Device-local referenceDirHint must never export")
                assertEquals(expectSecrets, keys.containsKey("deepseekApiKey"))
                assertEquals(expectSecrets, keys.containsKey("geminiApiKey"))
                assertEquals(expectSecrets, keys.containsKey("httpProxy"))
                val provs = JsonParser.parseString(keys["aiProviders"]!!).asJsonArray
                val deepseekKey = provs.first { it.asJsonObject.get("id").asString == "deepseek" }
                    .asJsonObject.get("apiKey").asString
                assertEquals(if (expectSecrets) "sk-provider-secret" else "", deepseekKey)
            }
        } finally {
            dbCopy.delete()
        }
    }

    @Test
    fun testOverwriteRestorePreservesDeviceKvAndCreatesPreRestorePoint() {
        val srcTmp = Files.createTempDirectory("yoiya-ow-src").toFile()
        val dstTmp = Files.createTempDirectory("yoiya-ow-dst").toFile()
        val srcDb = LocalDb(srcTmp)
        val srcPool = DictDatabasePool(srcDb.dictsDir)
        val srcBlob = FushiBlobReader(srcDb.fushiDictsDir, srcDb.dictsDir)

        val dstDb = LocalDb(dstTmp)
        val dstPool = DictDatabasePool(dstDb.dictsDir)
        val dstBlob = FushiBlobReader(dstDb.fushiDictsDir, dstDb.dictsDir)

        try {
            seedRichDb(srcDb, srcPool)
            val fullZip = File(srcTmp, "full.yybackup.zip")
            BackupExportService.exportBackup(srcDb, srcPool, srcBlob, fullZip)

            // Seed target with its own sync config & existing project
            dstDb.setDeviceKv("sync_webdav_url", "\"https://my-personal-nas.local/dav\"")
            dstDb.setDeviceKv("device_id", "\"dev-dst-999\"")
            dstDb.saveProject(JsonObject().apply {
                addProperty("id", "dst_old")
                addProperty("kind", "project")
                addProperty("title", "Old Local Song")
                add("blocks", JsonArray())
            })

            val res = BackupRestoreService.restoreOverwrite(dstDb, dstPool, dstBlob, fullZip)
            assertEquals(RestoreMode.OVERWRITE, res.mode)
            assertNotNull(res.preRestorePointId)
            assertEquals(2, res.dictsImported)
            assertEquals(2, res.coversCopied)

            // Backup projects replaced local projects
            assertEquals(null, dstDb.getProject("dst_old"))
            assertEquals("ローリンガール", dstDb.getProject("proj_1")?.get("title")?.asString)
            assertEquals("メルト", dstDb.getProject("ref_1")?.get("title")?.asString)

            // Target device_kv 100% preserved & sidecar cleaned up
            assertEquals("\"https://my-personal-nas.local/dav\"", dstDb.getDeviceKv("sync_webdav_url"))
            assertEquals("\"dev-dst-999\"", dstDb.getDeviceKv("device_id"))
            assertFalse(File(dstDb.dataDir, BackupRestoreService.SIDECAR_FILENAME).exists())

            // Pre-restore snapshot exists and holds Old Local Song
            val points = RestorePointManager.listRestorePoints(dstDb)
            assertTrue(points.any { it.id == res.preRestorePointId && it.kind == "pre_restore" })

            // Rollback to pre_restore brings back Old Local Song while keeping device_kv!
            val preRollback = RestorePointManager.rollbackToRestorePoint(dstDb, res.preRestorePointId!!)
            assertEquals("pre_rollback", preRollback.kind)
            assertEquals("Old Local Song", dstDb.getProject("dst_old")?.get("title")?.asString)
            assertEquals("\"https://my-personal-nas.local/dav\"", dstDb.getDeviceKv("sync_webdav_url"))

            // Crash-recovery test: manually write sidecar and replay
            val sidecarFile = File(dstDb.dataDir, BackupRestoreService.SIDECAR_FILENAME)
            sidecarFile.writeText(
                """{"device_kv":[{"key":"recovered_key","value_json":"\"ok\""}]}""",
                Charsets.UTF_8
            )
            assertTrue(BackupRestoreService.recoverPendingRestore(dstDb))
            assertEquals("\"ok\"", dstDb.getDeviceKv("recovered_key"))
            assertFalse(sidecarFile.exists())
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
    fun testMergeImportPoliciesAndDictDedup() {
        val srcTmp = Files.createTempDirectory("yoiya-mg-src").toFile()
        val dstTmp = Files.createTempDirectory("yoiya-mg-dst").toFile()
        val srcDb = LocalDb(srcTmp)
        val srcPool = DictDatabasePool(srcDb.dictsDir)
        val srcBlob = FushiBlobReader(srcDb.fushiDictsDir, srcDb.dictsDir)

        val dstDb = LocalDb(dstTmp)
        val dstPool = DictDatabasePool(dstDb.dictsDir)
        val dstBlob = FushiBlobReader(dstDb.fushiDictsDir, dstDb.dictsDir)

        try {
            seedRichDb(srcDb, srcPool)
            val fullZip = File(srcTmp, "merge.yybackup.zip")
            BackupExportService.exportBackup(srcDb, srcPool, srcBlob, fullZip)

            // Seed dstDb with:
            // - its own project "dst_only"
            // - conflicting "proj_1" with different title
            // - its own DeepSeek API key (must NOT be wiped by redacted backup!)
            // - dict_a healthy (must be skipped)
            // - dict_b registered in DB with priority=99,enabled=true BUT missing dict.db file (must restore preserving priority/enabled!)
            dstDb.saveProject(JsonObject().apply {
                addProperty("id", "dst_only")
                addProperty("kind", "project")
                addProperty("title", "Keep Me")
                add("blocks", JsonArray())
            })
            dstDb.saveProject(JsonObject().apply {
                addProperty("id", "proj_1")
                addProperty("kind", "project")
                addProperty("title", "Local Edited Version")
                add("blocks", JsonArray())
            })
            dstDb.updateSettings(JsonObject().apply {
                addProperty("deepseekApiKey", "sk-keep-local")
                add("aiProviders", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("id", "deepseek")
                        addProperty("name", "DeepSeek")
                        addProperty("protocol", "openai")
                        addProperty("apiKey", "sk-keep-local-provider")
                        addProperty("baseUrl", "https://api.deepseek.com/v1")
                        addProperty("model", "deepseek-chat")
                        add("models", JsonArray().apply { add("deepseek-chat") })
                        addProperty("enabled", true)
                    })
                })
            })
            seedStandaloneDict(dstDb, dstPool, "dict_a", "CoreJA", priority = 5, enabled = true)
            dstDb.withDb { d ->
                d.exec(
                    """INSERT INTO dictionaries (
                         id, title, revision, priority, enabled, format,
                         term_count, meta_count, kanji_count, source_id, installed_at, storage_version
                       ) VALUES ('dict_b','ExtraJA','0.9',99,1,'yomitan',0,0,0,'src:dict_b','2026-01-01T00:00:00Z',1)"""
                )
            }

            val mergeBoth = BackupRestoreService.restoreMerge(
                dstDb, dstPool, dstBlob, fullZip,
                conflictPolicy = MergeConflictPolicy.KEEP_BOTH
            )
            assertEquals(1, mergeBoth.projectsConflictCopies)
            assertEquals(1, mergeBoth.referencesImported)
            assertEquals(1, mergeBoth.dictsSkipped, "Healthy dict_a should be skipped")
            assertEquals(1, mergeBoth.dictsImported, "Missing-file dict_b should be restored")
            assertNotNull(dstDb.getProject("dst_only"))
            assertEquals("Local Edited Version", dstDb.getProject("proj_1")?.get("title")?.asString)
            assertEquals(
                "sk-keep-local",
                dstDb.getSettings().get("deepseekApiKey").asString,
                "Redacted backup must never wipe local API key"
            )
            val dsKey = dstDb.getSettings().getAsJsonArray("aiProviders")
                .first { it.asJsonObject.get("id").asString == "deepseek" }
                .asJsonObject.get("apiKey").asString
            assertEquals("sk-keep-local-provider", dsKey)

            val restoredDictB = dstDb.getDictionaryRow("dict_b")!!
            assertTrue(dstPool.hasStandaloneDb("dict_b"))
            assertEquals(99, restoredDictB.get("priority").asInt)
            assertTrue(restoredDictB.get("enabled").asBoolean)

            // Reference pack dedup by (title, artist) even if IDs differ
            srcDb.saveProject(JsonObject().apply {
                addProperty("id", "ref_new_id")
                addProperty("kind", "reference")
                addProperty("title", "メルト")
                addProperty("artist", "ryo")
                add("blocks", JsonArray())
            })
            val packZip = File(srcTmp, "ref_pack.yypack.zip")
            BackupExportService.exportBackup(
                srcDb, srcPool, srcBlob, packZip,
                BackupExportOptions(
                    categories = setOf(BackupCategory.REFERENCES),
                    selectedProjectIds = setOf("ref_new_id"),
                    packDescriptor = PackDescriptor("p_melt", "Melt Pack", "1.1")
                )
            )
            val packMerge = BackupRestoreService.restoreMerge(
                dstDb, dstPool, dstBlob, packZip,
                conflictPolicy = MergeConflictPolicy.SKIP_EXISTING
            )
            assertEquals(1, packMerge.referencesSkipped, "Same (title, artist) in reference pack should dedup")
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
    fun testZipSlipBackupRejected() {
        val tmpDir = Files.createTempDirectory("yoiya-bak-zipslip").toFile()
        val db = LocalDb(tmpDir)
        val pool = DictDatabasePool(db.dictsDir)
        val blob = FushiBlobReader(db.fushiDictsDir, db.dictsDir)
        try {
            val evilZip = File(tmpDir, "evil.yybackup.zip")
            val meta = BackupMeta(createdAt = "2026-12-28T00:00:00Z", categories = setOf("projects"))
            ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
                zos.putNextEntry(ZipEntry(BACKUP_META_FILENAME))
                zos.write(meta.toJson().toString().toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("../escape.txt"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
            assertFailsWith<SecurityException> {
                BackupRestoreService.restoreOverwrite(db, pool, blob, evilZip)
            }
            assertFalse(File(tmpDir, "escape.txt").exists())
        } finally {
            pool.closeAll()
            blob.closeAll()
            db.close()
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testInlineCoverLocalizationAndBackupMaterialization() {
        val srcTmp = Files.createTempDirectory("yoiya-cov-src").toFile()
        val dstTmp = Files.createTempDirectory("yoiya-cov-dst").toFile()
        val srcDb = LocalDb(srcTmp)
        val srcPool = DictDatabasePool(srcDb.dictsDir)
        val srcBlob = FushiBlobReader(srcDb.fushiDictsDir, srcDb.dictsDir)
        val dstDb = LocalDb(dstTmp)
        val dstPool = DictDatabasePool(dstDb.dictsDir)
        val dstBlob = FushiBlobReader(dstDb.fushiDictsDir, dstDb.dictsDir)
        try {
            // 1. Verify LyricsScraperService.localizeCoverUrl writes base64 data URI to /covers/<hash>.jpg
            val sampleJpeg = ByteArray(256) { i -> (i and 0xFF).toByte() }.also {
                it[0] = 0xFF.toByte(); it[1] = 0xD8.toByte(); it[2] = 0xFF.toByte()
            }
            val dataUri = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(sampleJpeg)
            val scraper = LyricsScraperService(srcDb)
            val localized = scraper.localizeCoverUrl(dataUri)
            assertTrue(localized.startsWith("/covers/") && localized.endsWith(".jpg"), "Expected /covers/*.jpg, got $localized")
            val localizedFile = File(srcDb.coversDir, localized.removePrefix("/covers/"))
            assertTrue(localizedFile.exists() && localizedFile.length() == sampleJpeg.size.toLong())

            // 2. Verify BackupExportService materializes inline data:image/ cover inside backup ZIP
            val samplePng = ByteArray(256) { i -> ((i * 3) and 0xFF).toByte() }.also {
                it[0] = 0x89.toByte(); it[1] = 0x50.toByte(); it[2] = 0x4E.toByte(); it[3] = 0x47.toByte()
            }
            val pngDataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(samplePng)
            srcDb.saveProject(JsonObject().apply {
                addProperty("id", "proj_inline_cov")
                addProperty("kind", "project")
                addProperty("title", "Inline Cover Song")
                addProperty("coverUrl", pngDataUri)
                add("blocks", JsonArray())
            })
            val zip = File(srcTmp, "inline_cover.yybackup.zip")
            val exported = BackupExportService.exportBackup(
                srcDb, srcPool, srcBlob, zip,
                BackupExportOptions(categories = setOf(BackupCategory.PROJECTS))
            )
            assertEquals(1, exported.meta.coverCount)

            val restored = BackupRestoreService.restoreMerge(dstDb, dstPool, dstBlob, zip)
            assertEquals(1, restored.coversCopied)
            val restoredUrl = dstDb.getProject("proj_inline_cov")?.get("coverUrl")?.asString.orEmpty()
            assertTrue(restoredUrl.startsWith("/covers/") && restoredUrl.endsWith(".png"), "Expected /covers/*.png, got $restoredUrl")
            val restoredFile = File(dstDb.coversDir, restoredUrl.removePrefix("/covers/"))
            assertTrue(restoredFile.exists() && restoredFile.length() == samplePng.size.toLong())
        } finally {
            srcPool.closeAll(); srcBlob.closeAll(); srcDb.close()
            dstPool.closeAll(); dstBlob.closeAll(); dstDb.close()
            srcTmp.deleteRecursively()
            dstTmp.deleteRecursively()
        }
    }

    @Test
    fun testResolveCoverModelRejectsCorruptTinyFiles() {
        val tmpDir = Files.createTempDirectory("yoiya-cover-model").toFile()
        try {
            val badFile = File(tmpDir, "bad.jpg").apply { writeBytes(ByteArray(199) { 0x11 }) }
            val goodFile = File(tmpDir, "good.jpg").apply { writeBytes(ByteArray(200) { 0x22 }) }
            assertNull(resolveCoverModel("/covers/bad.jpg", tmpDir), "Files < 200B must be rejected")
            val resolved = resolveCoverModel("/covers/good.jpg", tmpDir)
            assertNotNull(resolved, "Files >= 200B must resolve")
            assertEquals(goodFile.canonicalPath, (resolved as File).canonicalPath)
            assertTrue(badFile.exists())
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testLegacyDbZeroCopyMigrationOnStartup() {
        val tmpDir = Files.createTempDirectory("yoiya-legacy-db-mig").toFile()
        try {
            // Seed a legacy transeasy.db before LocalDb ever opens it
            val seedDb = LocalDb(tmpDir)
            seedDb.saveProject(JsonObject().apply {
                addProperty("id", "legacy_proj_1")
                addProperty("kind", "project")
                addProperty("title", "Legacy Song")
                add("blocks", JsonArray())
            })
            seedDb.close()
            val yoiyaDbFile = File(tmpDir, LocalDb.DB_FILENAME)
            val legacyDbFile = File(tmpDir, LocalDb.LEGACY_DB_FILENAME)
            assertTrue(yoiyaDbFile.renameTo(legacyDbFile))
            assertTrue(legacyDbFile.exists() && !yoiyaDbFile.exists())

            // Re-open via LocalDb -> must atomically rename transeasy.db to yoiya.db
            val migrated = LocalDb(tmpDir)
            try {
                assertTrue(yoiyaDbFile.exists(), "Expected yoiya.db after migration")
                assertFalse(legacyDbFile.exists(), "Legacy transeasy.db should be renamed away")
                assertEquals("Legacy Song", migrated.getProject("legacy_proj_1")?.get("title")?.asString)
            } finally {
                migrated.close()
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testLegacyBackupAndRestorePointCompatibility() {
        val srcTmp = Files.createTempDirectory("yoiya-legacy-bak-src").toFile()
        val dstTmp = Files.createTempDirectory("yoiya-legacy-bak-dst").toFile()
        val srcDb = LocalDb(srcTmp)
        val srcPool = DictDatabasePool(srcDb.dictsDir)
        val srcBlob = FushiBlobReader(srcDb.fushiDictsDir, srcDb.dictsDir)
        val dstDb = LocalDb(dstTmp)
        val dstPool = DictDatabasePool(dstDb.dictsDir)
        val dstBlob = FushiBlobReader(dstDb.fushiDictsDir, dstDb.dictsDir)
        try {
            seedRichDb(srcDb, srcPool)
            val newZip = File(srcTmp, "new.yybackup.zip")
            BackupExportService.exportBackup(srcDb, srcPool, srcBlob, newZip)

            // Rewrite zip with legacy transeasy.db entry inside .tebackup.zip
            val legacyZip = File(srcTmp, "legacy.tebackup.zip")
            ZipFile(newZip).use { zf ->
                ZipOutputStream(FileOutputStream(legacyZip)).use { zos ->
                    val entries = zf.entries()
                    while (entries.hasMoreElements()) {
                        val e = entries.nextElement()
                        val targetName = if (e.name == BACKUP_DB_FILENAME) LEGACY_BACKUP_DB_FILENAME else e.name
                        zos.putNextEntry(ZipEntry(targetName))
                        zf.getInputStream(e).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }

            // 1. Merge restore from legacy .tebackup.zip (transeasy.db)
            val merged = BackupRestoreService.restoreMerge(dstDb, dstPool, dstBlob, legacyZip)
            assertTrue(merged.projectsImported >= 1)
            assertNotNull(dstDb.getProject("proj_1"))

            // 2. Overwrite restore from legacy .tebackup.zip (transeasy.db)
            val overwritten = BackupRestoreService.restoreOverwrite(dstDb, dstPool, dstBlob, legacyZip)
            assertNotNull(overwritten.preRestorePointId)
            assertNotNull(dstDb.getProject("proj_1"))

            // 3. Legacy restore point containing transeasy.db must be listed and restorable
            val pt = RestorePointManager.createRestorePoint(dstDb, "manual", "legacy test")
            val ptDir = File(dstDb.restorePointsDir, pt.id)
            val ptNewDb = File(ptDir, LocalDb.DB_FILENAME)
            val ptLegacyDb = File(ptDir, LocalDb.LEGACY_DB_FILENAME)
            assertTrue(ptNewDb.renameTo(ptLegacyDb))
            assertTrue(RestorePointManager.listRestorePoints(dstDb).any { it.id == pt.id })

            dstDb.deleteProject("proj_1")
            assertEquals(null, dstDb.getProject("proj_1"))
            RestorePointManager.rollbackToRestorePoint(dstDb, pt.id)
            assertNotNull(dstDb.getProject("proj_1"))
        } finally {
            srcPool.closeAll(); srcBlob.closeAll(); srcDb.close()
            dstPool.closeAll(); dstBlob.closeAll(); dstDb.close()
            srcTmp.deleteRecursively()
            dstTmp.deleteRecursively()
        }
    }
}
