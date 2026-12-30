package com.yoiya.app.dict

import com.github.luben.zstd.ZstdDictDecompress
import com.github.luben.zstd.ZstdInputStream
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap

class FushiBlobReader(
    private val fushiDictsDir: File,
    private val dictsDir: File? = null
) {

    private class CachedReader(
        val raf: RandomAccessFile,
        val size: Long,
        val dictBytes: ByteArray?
    ) {
        val lock = Any()
        var zstdDict: ZstdDictDecompress? = null
    }

    private val cache = ConcurrentHashMap<String, CachedReader>()

    init {
        fushiDictsDir.mkdirs()
        dictsDir?.mkdirs()
    }

    private fun resolveDictDir(dictId: String): File? {
        val modern = dictsDir?.let { File(it, dictId) }
        if (modern != null && modern.isDirectory &&
            (File(modern, "blobs.bin").exists() || File(modern, "blobs3.bin").exists())
        ) {
            return modern
        }
        val legacy = File(fushiDictsDir, dictId)
        if (legacy.isDirectory &&
            (File(legacy, "blobs.bin").exists() || File(legacy, "blobs3.bin").exists())
        ) {
            return legacy
        }
        return null
    }

    private fun getReader(dictId: String): CachedReader? {
        cache[dictId]?.let { return it }
        val dir = resolveDictDir(dictId) ?: return null
        val blobFile = when {
            File(dir, "blobs.bin").exists() -> File(dir, "blobs.bin")
            File(dir, "blobs3.bin").exists() -> File(dir, "blobs3.bin")
            else -> return null
        }
        val zstdDictFile = File(dir, "dict.zstd")
        val dictBytes = if (zstdDictFile.exists()) zstdDictFile.readBytes() else null
        val raf = RandomAccessFile(blobFile, "r")
        val created = CachedReader(raf, blobFile.length(), dictBytes)
        val prev = cache.putIfAbsent(dictId, created)
        if (prev != null) {
            try { raf.close() } catch (_: Throwable) {}
            return prev
        }
        return created
    }

    fun readFushiGlossary(dictId: String, offset: Long, len: Int): JsonArray {
        if (len <= 0 || offset < 0) return JsonArray()
        val reader = getReader(dictId) ?: return JsonArray()
        if (offset + len > reader.size) return JsonArray()

        return try {
            val comp = ByteArray(len)
            synchronized(reader.lock) {
                reader.raf.seek(offset)
                reader.raf.readFully(comp)
            }

            val decompBytes = if (
                comp.size >= 4 &&
                comp[0] == 0x28.toByte() &&
                comp[1] == 0xB5.toByte() &&
                comp[2] == 0x2F.toByte() &&
                comp[3] == 0xFD.toByte()
            ) {
                decompressZstd(comp, reader)
            } else {
                comp
            }

            val text = String(decompBytes, Charsets.UTF_8)
            val parsed = JsonParser.parseString(text)
            if (parsed.isJsonArray) parsed.asJsonArray
            else JsonArray().apply { add(parsed) }
        } catch (_: Throwable) {
            JsonArray()
        }
    }

    private fun decompressZstd(comp: ByteArray, reader: CachedReader): ByteArray {
        if (reader.dictBytes != null) {
            try {
                val dict = synchronized(reader.lock) {
                    reader.zstdDict ?: ZstdDictDecompress(reader.dictBytes).also { reader.zstdDict = it }
                }
                ZstdInputStream(ByteArrayInputStream(comp)).use { zis ->
                    zis.setDict(dict)
                    return zis.readBytes()
                }
            } catch (_: Throwable) {
                // Fallback without dictionary
            }
        }
        ZstdInputStream(ByteArrayInputStream(comp)).use { zis ->
            return zis.readBytes()
        }
    }

    fun closeDict(dictId: String) {
        val reader = cache.remove(dictId) ?: return
        synchronized(reader.lock) {
            try { reader.raf.close() } catch (_: Throwable) {}
            try { reader.zstdDict?.close() } catch (_: Throwable) {}
        }
    }

    fun cleanupFushiDictFiles(dictId: String) {
        closeDict(dictId)
        val legacyDir = File(fushiDictsDir, dictId)
        if (legacyDir.exists()) {
            try { legacyDir.deleteRecursively() } catch (_: Throwable) {}
        }
        val modernDir = dictsDir?.let { File(it, dictId) }
        if (modernDir != null && modernDir.exists()) {
            try { modernDir.deleteRecursively() } catch (_: Throwable) {}
        }
    }

    fun getAllDictionaryStyles(): JsonObject {
        val out = JsonObject()
        fun scanRoot(root: File) {
            val dirs = root.listFiles() ?: return
            for (dir in dirs) {
                if (!dir.isDirectory) continue
                val cssFile = File(dir, "styles.css")
                if (cssFile.exists() && cssFile.isFile) {
                    try {
                        val css = cssFile.readText(Charsets.UTF_8)
                        if (css.isNotBlank()) out.addProperty(dir.name, css)
                    } catch (_: Throwable) {}
                }
            }
        }
        scanRoot(fushiDictsDir)
        dictsDir?.let { scanRoot(it) }
        return out
    }

    fun saveDictionaryStyle(dictId: String, css: String) {
        if (!Regex("^[a-zA-Z0-9._-]+$").matches(dictId) || dictId.contains("..")) {
            throw IllegalArgumentException("无效的词典 ID")
        }
        val dir = File(dictsDir ?: fushiDictsDir, dictId).apply { mkdirs() }
        File(dir, "styles.css").writeText(css, Charsets.UTF_8)
    }

    fun closeAll() {
        for (id in cache.keys.toList()) {
            closeDict(id)
        }
    }
}
