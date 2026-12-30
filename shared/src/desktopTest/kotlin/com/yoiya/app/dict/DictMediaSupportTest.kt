package com.yoiya.app.dict

import com.yoiya.app.backup.BackupCategory
import com.yoiya.app.backup.BackupExportOptions
import com.yoiya.app.backup.BackupExportService
import com.yoiya.app.backup.BackupRestoreService
import com.yoiya.app.data.LocalDb
import com.yoiya.ui.components.dict.buildDictShellHtml
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictMediaSupportTest {

    @Test
    fun testParseMediaRequestPathAndPercentDecode() {
        assertEquals(
            "fushi_abc" to "daijirin2/漢-default.svg",
            DictMediaStore.parseMediaRequestPath("/__dict_media__/fushi_abc/daijirin2/%E6%BC%A2-default.svg")
        )
        assertEquals(
            "yom_1" to "genkokr5/コラムあ_1.png",
            DictMediaStore.parseMediaRequestPath("/__dict_media__/yom_1/genkokr5/%E3%82%B3%E3%83%A9%E3%83%A0%E3%81%82_1.png?v=1")
        )
        // Must preserve literal '+' rather than converting it to space
        assertEquals(
            "yom_1" to "img/a+b c.png",
            DictMediaStore.parseMediaRequestPath("/__dict_media__/yom_1/img/a+b%20c.png")
        )
        // Reject traversal & invalid dict IDs
        assertNull(DictMediaStore.parseMediaRequestPath("/__dict_media__/yom_1/../secret.db"))
        assertNull(DictMediaStore.parseMediaRequestPath("/__dict_media__/yom_1/img/%2e%2e/dict.db"))
        assertNull(DictMediaStore.parseMediaRequestPath("/__dict_media__/..%2fbad/img/a.png"))
        assertNull(DictMediaStore.parseMediaRequestPath("/__dict_media__/onlydict"))
        assertNull(DictMediaStore.parseMediaRequestPath("/other/yom_1/img/a.png"))
    }

    @Test
    fun testResolveMediaFileFallbacksAndSafety() {
        val tmp = Files.createTempDirectory("yoiya-media-resolve").toFile()
        try {
            val dictsDir = File(tmp, "dicts").apply { mkdirs() }
            val legacyDir = File(tmp, "fushi_dicts").apply { mkdirs() }
            val dictId = "fushi_demo"
            val dictRoot = File(dictsDir, dictId).apply { mkdirs() }
            val mediaRoot = File(dictRoot, DictMediaStore.MEDIA_DIR_NAME).apply { mkdirs() }

            // Create internal DB files that must never be served from root fallback
            File(dictRoot, "dict.db").writeBytes(byteArrayOf(1, 2, 3))
            File(dictRoot, "blobs.bin").writeBytes(byteArrayOf(4, 5, 6))

            // Primary media/ hit
            val primaryImg = File(mediaRoot, "img/Pic.PNG").apply { parentFile.mkdirs() }
            primaryImg.writeBytes(byteArrayOf(10, 20, 30))

            // Root fallback hit
            val rootFallback = File(dictRoot, "extra/icon.svg").apply { parentFile.mkdirs() }
            rootFallback.writeBytes("<svg/>".toByteArray())

            // Legacy fushi_dicts fallback hit
            val legacyImg = File(File(legacyDir, dictId), "legacy/old.jpg").apply { parentFile.mkdirs() }
            legacyImg.writeBytes(byteArrayOf(7, 8, 9))

            assertEquals(primaryImg.canonicalFile, DictMediaStore.resolveMediaFile(dictsDir, dictId, "img/Pic.PNG", legacyDir)?.canonicalFile)
            // Case-insensitive leaf fallback
            assertEquals(primaryImg.canonicalFile, DictMediaStore.resolveMediaFile(dictsDir, dictId, "img/pic.png", legacyDir)?.canonicalFile)
            // Root & legacy fallbacks
            assertEquals(rootFallback.canonicalFile, DictMediaStore.resolveMediaFile(dictsDir, dictId, "extra/icon.svg", legacyDir)?.canonicalFile)
            assertEquals(legacyImg.canonicalFile, DictMediaStore.resolveMediaFile(dictsDir, dictId, "legacy/old.jpg", legacyDir)?.canonicalFile)
            // Must block internal files & traversal
            assertNull(DictMediaStore.resolveMediaFile(dictsDir, dictId, "dict.db", legacyDir))
            assertNull(DictMediaStore.resolveMediaFile(dictsDir, dictId, "blobs.bin", legacyDir))
            assertNull(DictMediaStore.resolveMediaFile(dictsDir, dictId, "../other/a.png", legacyDir))
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun testYomitanImportExtractsMediaAndSkipsBanks() {
        val tmp = Files.createTempDirectory("yoiya-yom-media").toFile()
        val db = LocalDb(tmp)
        val blob = FushiBlobReader(db.fushiDictsDir, db.dictsDir)
        val pool = DictDatabasePool(db.dictsDir)
        val svc = DictionaryService(db, blob, pool)
        try {
            val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)
            val bmpBytes = byteArrayOf(0x42, 0x4D, 5, 6, 7, 8)
            val svgBytes = "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".toByteArray(Charsets.UTF_8)

            val zipFile = File(tmp, "sample_yom.zip")
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                fun put(name: String, data: ByteArray) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
                put("wrapped/index.json", """{"title":"Media Yomitan","revision":"1.0"}""".toByteArray())
                put("wrapped/styles.css", ".foo { color: red; }".toByteArray())
                put("wrapped/term_bank_1.json", """[["猫","ねこ","n","",10,["cat"],1,""]]""".toByteArray())
                put("wrapped/img/a.png", pngBytes)
                put("wrapped/image/dictionary/jc03/gaiji/05000001c830.bmp", bmpBytes)
                put("wrapped/daijirin2/漢-default.svg", svgBytes)
                put("wrapped/__MACOSX/._junk.png", byteArrayOf(9, 9))
                put("wrapped/.DS_Store", byteArrayOf(0))
            }

            val job = svc.importLocalZipBlocking(zipFile, "sample_yom.zip")
            val dictId = job.get("dictId").asString
            assertNotNull(DictMediaStore.resolveMediaFile(db.dictsDir, dictId, "img/a.png"))
            assertContentEquals(
                pngBytes,
                DictMediaStore.resolveMediaFile(db.dictsDir, dictId, "img/a.png")!!.readBytes()
            )
            assertContentEquals(
                bmpBytes,
                DictMediaStore.resolveMediaFile(db.dictsDir, dictId, "image/dictionary/jc03/gaiji/05000001c830.bmp")!!.readBytes()
            )
            assertContentEquals(
                svgBytes,
                DictMediaStore.resolveMediaFile(db.dictsDir, dictId, "daijirin2/漢-default.svg")!!.readBytes()
            )
            // Bank JSONs, index.json, styles.css, and junk metadata must NOT be inside media/
            val mediaDir = File(pool.dictDir(dictId), DictMediaStore.MEDIA_DIR_NAME)
            assertFalse(File(mediaDir, "term_bank_1.json").exists())
            assertFalse(File(mediaDir, "index.json").exists())
            assertFalse(File(mediaDir, "styles.css").exists())
            assertFalse(File(mediaDir, "__MACOSX/._junk.png").exists())
            assertFalse(File(mediaDir, ".DS_Store").exists())
        } finally {
            pool.closeAll()
            blob.closeAll()
            db.close()
            tmp.deleteRecursively()
        }
    }

    @Test
    fun testFushiImportExtractsMediaAndSkipsInternalFiles() {
        val tmp = Files.createTempDirectory("yoiya-fushi-media").toFile()
        val db = LocalDb(tmp)
        val blob = FushiBlobReader(db.fushiDictsDir, db.dictsDir)
        val pool = DictDatabasePool(db.dictsDir)
        val svc = DictionaryService(db, blob, pool)
        try {
            val imgBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
            val keyHeader = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("FDKEYIX1".toByteArray(Charsets.US_ASCII))
                position(16)
                putLong(0L) // 0 buckets
            }.array()

            val zipFile = File(tmp, "sample.fushi.zip")
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                fun put(name: String, data: ByteArray) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
                put("dictionaryResources/DemoDict/index.json", """{"title":"Demo Fushi","revision":"1"}""".toByteArray())
                put("dictionaryResources/DemoDict/key.index", keyHeader)
                put("dictionaryResources/DemoDict/blobs.bin", byteArrayOf(0, 1, 2, 3))
                put("dictionaryResources/DemoDict/.fushidicts_2", byteArrayOf())
                put("dictionaryResources/DemoDict/img/idiom001.jpg", imgBytes)
            }

            svc.importLocalZipBlocking(zipFile, "sample.fushi.zip")
            val dictId = db.listDictionaries().first().asJsonObject.get("id").asString
            val resolved = DictMediaStore.resolveMediaFile(db.dictsDir, dictId, "img/idiom001.jpg")
            assertNotNull(resolved)
            assertContentEquals(imgBytes, resolved.readBytes())

            val mediaDir = File(pool.dictDir(dictId), DictMediaStore.MEDIA_DIR_NAME)
            assertFalse(File(mediaDir, "key.index").exists())
            assertFalse(File(mediaDir, "blobs.bin").exists())
            assertFalse(File(mediaDir, ".fushidicts_2").exists())
        } finally {
            pool.closeAll()
            blob.closeAll()
            db.close()
            tmp.deleteRecursively()
        }
    }

    @Test
    fun testDictPackageAndBackupRoundTripPreserveNestedMedia() {
        val srcTmp = Files.createTempDirectory("yoiya-media-rt-src").toFile()
        val dstTmp = Files.createTempDirectory("yoiya-media-rt-dst").toFile()
        val dstBackupTmp = Files.createTempDirectory("yoiya-media-bk-dst").toFile()
        val srcDb = LocalDb(srcTmp)
        val srcPool = DictDatabasePool(srcDb.dictsDir)
        val srcBlob = FushiBlobReader(srcDb.fushiDictsDir, srcDb.dictsDir)
        val srcSvc = DictionaryService(srcDb, srcBlob, srcPool)

        val dstDb = LocalDb(dstTmp)
        val dstPool = DictDatabasePool(dstDb.dictsDir)
        val dstBlob = FushiBlobReader(dstDb.fushiDictsDir, dstDb.dictsDir)

        val bkDb = LocalDb(dstBackupTmp)
        val bkPool = DictDatabasePool(bkDb.dictsDir)
        val bkBlob = FushiBlobReader(bkDb.fushiDictsDir, bkDb.dictsDir)

        try {
            val svgBytes = "<svg><circle r=\"5\"/></svg>".toByteArray(Charsets.UTF_8)
            val yomZip = File(srcTmp, "rt.zip")
            ZipOutputStream(FileOutputStream(yomZip)).use { zos ->
                fun put(name: String, data: ByteArray) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
                put("index.json", """{"title":"RT Media Dict","revision":"1.0"}""".toByteArray())
                put("term_bank_1.json", """[["図","ず","n","",10,["diagram"],1,""]]""".toByteArray())
                put("diagrams/sub/fig1.svg", svgBytes)
            }
            val dictId = srcSvc.importLocalZipBlocking(yomZip, "rt.zip").get("dictId").asString

            // 1. DictPackageCodec round-trip
            val pkg = File(srcTmp, "$dictId.yydict.zip")
            DictPackageCodec.exportDictPackage(srcDb, srcPool, srcBlob, dictId, pkg)
            val imported = DictPackageCodec.importDictPackage(dstDb, dstPool, dstBlob, pkg)
            val pkgMedia = DictMediaStore.resolveMediaFile(dstDb.dictsDir, imported.dictId, "diagrams/sub/fig1.svg")
            assertNotNull(pkgMedia)
            assertContentEquals(svgBytes, pkgMedia.readBytes())

            // 2. BackupExportService + BackupRestoreService.restoreMerge round-trip
            val backupZip = File(srcTmp, "backup.zip")
            BackupExportService.exportBackup(
                localDb = srcDb,
                dictPool = srcPool,
                blobReader = srcBlob,
                outputZip = backupZip,
                options = BackupExportOptions(categories = setOf(BackupCategory.DICTIONARIES))
            )
            val res = BackupRestoreService.restoreMerge(
                localDb = bkDb,
                dictPool = bkPool,
                blobReader = bkBlob,
                zipFile = backupZip,
                categories = setOf(BackupCategory.DICTIONARIES)
            )
            assertEquals(1, res.dictsImported)
            val bkMedia = DictMediaStore.resolveMediaFile(bkDb.dictsDir, dictId, "diagrams/sub/fig1.svg")
            assertNotNull(bkMedia)
            assertContentEquals(svgBytes, bkMedia.readBytes())
        } finally {
            srcPool.closeAll(); srcBlob.closeAll(); srcDb.close()
            dstPool.closeAll(); dstBlob.closeAll(); dstDb.close()
            bkPool.closeAll(); bkBlob.closeAll(); bkDb.close()
            srcTmp.deleteRecursively()
            dstTmp.deleteRecursively()
            dstBackupTmp.deleteRecursively()
        }
    }

    @Test
    fun testFushiMediaArchiveBinarySearchAndRoundTrip() {
        val srcTmp = Files.createTempDirectory("yoiya-fushi-mbin-src").toFile()
        val dstTmp = Files.createTempDirectory("yoiya-fushi-mbin-dst").toFile()
        val srcDb = LocalDb(srcTmp)
        val srcPool = DictDatabasePool(srcDb.dictsDir)
        val srcBlob = FushiBlobReader(srcDb.fushiDictsDir, srcDb.dictsDir)
        val srcSvc = DictionaryService(srcDb, srcBlob, srcPool)

        val dstDb = LocalDb(dstTmp)
        val dstPool = DictDatabasePool(dstDb.dictsDir)
        val dstBlob = FushiBlobReader(dstDb.fushiDictsDir, dstDb.dictsDir)

        try {
            val entries = listOf(
                "daijirin2/漢-default.svg" to "<svg id=\"kan\"/>".toByteArray(Charsets.UTF_8),
                "gaiji/#ws一.svg" to "<svg id=\"ws\"/>".toByteArray(Charsets.UTF_8),
                "img/pic01.png" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 9, 8, 7)
            ).sortedWith { a, b ->
                val ab = a.first.toByteArray(Charsets.UTF_8)
                val bb = b.first.toByteArray(Charsets.UTF_8)
                val min = minOf(ab.size, bb.size)
                var cmp = 0
                for (i in 0 until min) {
                    cmp = (ab[i].toInt() and 0xFF) - (bb[i].toInt() and 0xFF)
                    if (cmp != 0) break
                }
                if (cmp != 0) cmp else ab.size - bb.size
            }

            val binOut = ByteArrayOutputStream()
            val offsets = ArrayList<Long>(entries.size)
            for ((path, data) in entries) {
                offsets.add(binOut.size().toLong())
                val pathBytes = path.toByteArray(Charsets.UTF_8)
                binOut.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(pathBytes.size.toShort()).array())
                binOut.write(pathBytes)
                binOut.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(data.size).array())
                binOut.write(data)
            }
            val idxBuf = ByteBuffer.allocate(4 + offsets.size * 8).order(ByteOrder.LITTLE_ENDIAN)
            idxBuf.putInt(offsets.size)
            for (off in offsets) idxBuf.putLong(off)
            val idxBytes = idxBuf.array()
            val binBytes = binOut.toByteArray()

            val keyHeader = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("FDKEYIX1".toByteArray(Charsets.US_ASCII))
                position(16)
                putLong(0L)
            }.array()

            val zipFile = File(srcTmp, "archive.fushi.zip")
            ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                fun put(name: String, data: ByteArray) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(data)
                    zos.closeEntry()
                }
                put("dictionaryResources/ArchiveDict/index.json", """{"title":"Archive Fushi","revision":"1"}""".toByteArray())
                put("dictionaryResources/ArchiveDict/key.index", keyHeader)
                put("dictionaryResources/ArchiveDict/blobs.bin", byteArrayOf(0, 1, 2, 3))
                put("dictionaryResources/ArchiveDict/media.idx", idxBytes)
                put("dictionaryResources/ArchiveDict/media.bin", binBytes)
            }

            srcSvc.importLocalZipBlocking(zipFile, "archive.fushi.zip")
            val dictId = srcDb.listDictionaries().first().asJsonObject.get("id").asString
            val dictDir = srcPool.dictDir(dictId)
            assertTrue(File(dictDir, DictMediaStore.FUSHI_MEDIA_IDX).isFile)
            assertTrue(File(dictDir, DictMediaStore.FUSHI_MEDIA_BIN).isFile)
            // Must not be duplicated under media/
            assertFalse(File(File(dictDir, DictMediaStore.MEDIA_DIR_NAME), DictMediaStore.FUSHI_MEDIA_BIN).exists())

            // Verify resolveMedia binary search hits every entry & blocks raw archive access
            for ((path, expected) in entries) {
                val resolved = DictMediaStore.resolveMedia(srcDb.dictsDir, dictId, path)
                assertNotNull(resolved, "Missing media archive entry: $path")
                assertEquals(expected.size.toLong(), resolved.contentLength)
                assertContentEquals(expected, resolved.openStream().use { it.readBytes() })
            }
            assertEquals("image/svg+xml", DictMediaStore.resolveMedia(srcDb.dictsDir, dictId, "daijirin2/漢-default.svg")?.mimeType)
            assertNull(DictMediaStore.resolveMedia(srcDb.dictsDir, dictId, "img/missing.png"))
            assertNull(DictMediaStore.resolveMedia(srcDb.dictsDir, dictId, "media.idx"))
            assertNull(DictMediaStore.resolveMedia(srcDb.dictsDir, dictId, "media.bin"))

            // Verify DictPackageCodec export/import round-trip preserves media.idx + media.bin
            val pkg = File(srcTmp, "$dictId.yydict.zip")
            DictPackageCodec.exportDictPackage(srcDb, srcPool, srcBlob, dictId, pkg)
            val imported = DictPackageCodec.importDictPackage(dstDb, dstPool, dstBlob, pkg)
            for ((path, expected) in entries) {
                val resolved = DictMediaStore.resolveMedia(dstDb.dictsDir, imported.dictId, path)
                assertNotNull(resolved, "Missing round-tripped media archive entry: $path")
                assertContentEquals(expected, resolved.openStream().use { it.readBytes() })
            }
        } finally {
            srcPool.closeAll(); srcBlob.closeAll(); srcDb.close()
            dstPool.closeAll(); dstBlob.closeAll(); dstDb.close()
            srcTmp.deleteRecursively()
            dstTmp.deleteRecursively()
        }
    }

    @Test
    fun testDictShellHtmlIncludesMediaRenderingSupport() {
        val html = buildDictShellHtml()
        assertTrue(html.contains("/__dict_media__/"), "Missing media URL prefix")
        assertTrue(html.contains("function renderImageNode("), "Missing renderImageNode")
        assertTrue(html.contains("appearance === 'monochrome'"), "Missing monochrome SVG mask handling")
        assertTrue(html.contains("dict-img-lightbox"), "Missing lightbox CSS")
        assertTrue(html.contains(".onerror = function()"), "Missing broken image fallback handler")
        assertFalse(html.contains("\${"), "Shell HTML must not contain unescaped Kotlin interpolation artifacts")
    }
}
