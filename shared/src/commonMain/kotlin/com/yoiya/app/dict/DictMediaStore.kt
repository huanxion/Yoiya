package com.yoiya.app.dict

import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

data class ResolvedDictMedia(
    val mimeType: String,
    val contentLength: Long,
    val openStream: () -> InputStream
)

object DictMediaStore {
    const val MEDIA_DIR_NAME = "media"
    const val MEDIA_URL_PREFIX = "/__dict_media__/"
    const val FUSHI_MEDIA_IDX = "media.idx"
    const val FUSHI_MEDIA_BIN = "media.bin"

    private val VALID_DICT_ID_REGEX = Regex("^[a-zA-Z0-9._-]+$")
    private val INTERNAL_ROOT_FILES = setOf(
        "dict.db",
        "dict.db-wal",
        "dict.db-shm",
        "dict.db-journal",
        "dict_meta.json",
        "blobs.bin",
        "blobs3.bin",
        "dict.zstd",
        "key.index",
        FUSHI_MEDIA_IDX,
        FUSHI_MEDIA_BIN
    )
    private val SKIPPED_METADATA_FILES = setOf(".ds_store", "thumbs.db", "desktop.ini")
    private val BANK_JSON_REGEX = Regex(
        "^(?:term_bank|term_meta_bank|kanji_bank|kanji_meta_bank|tag_bank)_\\d+\\.json$",
        RegexOption.IGNORE_CASE
    )
    private val ALREADY_COMPRESSED_EXTS = setOf(
        "jpg", "jpeg", "jfif", "png", "webp", "gif", "avif",
        "bin", "zstd", "woff2", "mp3", "ogg", "aac", "m4a"
    )

    fun isValidDictId(dictId: String): Boolean =
        dictId.isNotBlank() &&
            dictId != "." &&
            dictId != ".." &&
            !dictId.contains("..") &&
            VALID_DICT_ID_REGEX.matches(dictId)

    fun normalizeRelativePath(rawPath: String): String? {
        if (rawPath.contains('\u0000')) return null
        var cleaned = rawPath.trim().replace('\\', '/')
        if (cleaned.isEmpty()) return null
        while (cleaned.startsWith("./")) {
            cleaned = cleaned.substring(2)
        }
        cleaned = cleaned.trimStart('/')
        if (cleaned.isEmpty()) return null
        val segments = cleaned.split('/')
        val out = ArrayList<String>(segments.size)
        for (seg in segments) {
            when (seg) {
                "", "." -> continue
                ".." -> return null
                else -> out.add(seg)
            }
        }
        if (out.isEmpty()) return null
        return out.joinToString("/")
    }

    private fun isJunkMetadata(normPath: String): Boolean {
        val parts = normPath.split('/')
        if (parts.any { it.equals("__MACOSX", ignoreCase = true) }) return true
        val fileName = parts.last().lowercase()
        return fileName in SKIPPED_METADATA_FILES
    }

    fun isExtractableYomitanAsset(relPath: String): Boolean {
        val norm = normalizeRelativePath(relPath) ?: return false
        if (isJunkMetadata(norm)) return false
        val isRoot = !norm.contains('/')
        if (isRoot) {
            val lower = norm.lowercase()
            if (lower == "index.json" ||
                lower == "styles.css" ||
                lower == "dict.db" ||
                lower == "dict_meta.json" ||
                BANK_JSON_REGEX.matches(norm)
            ) {
                return false
            }
        }
        return true
    }

    fun isExtractableFushiAsset(relPath: String): Boolean {
        val norm = normalizeRelativePath(relPath) ?: return false
        if (isJunkMetadata(norm)) return false
        val isRoot = !norm.contains('/')
        if (isRoot) {
            val lower = norm.lowercase()
            if (lower in INTERNAL_ROOT_FILES ||
                lower == "styles.css" ||
                lower == "index.json" ||
                lower.startsWith(".fushidicts_") ||
                BANK_JSON_REGEX.matches(norm)
            ) {
                return false
            }
        }
        return true
    }

    fun extractZipEntryToMedia(
        zf: ZipFile,
        entry: ZipEntry,
        dictDir: File,
        relPath: String
    ): File? {
        val norm = normalizeRelativePath(relPath) ?: return null
        val mediaRoot = File(dictDir, MEDIA_DIR_NAME).apply { mkdirs() }
        val canonicalRoot = mediaRoot.canonicalPath + File.separator
        val target = File(mediaRoot, norm)
        if (!target.canonicalPath.startsWith(canonicalRoot)) {
            throw SecurityException("检测到非法词典媒体路径，已拒绝解压：$relPath")
        }
        target.parentFile?.mkdirs()
        zf.getInputStream(entry).use { inp ->
            FileOutputStream(target).use { out ->
                inp.copyTo(out)
            }
        }
        return target
    }

    fun percentDecodeSegment(segment: String): String {
        if (!segment.contains('%')) return segment
        val bytes = ByteArrayOutputStream(segment.length)
        var i = 0
        while (i < segment.length) {
            val ch = segment[i]
            if (ch == '%' && i + 2 < segment.length) {
                val hi = Character.digit(segment[i + 1], 16)
                val lo = Character.digit(segment[i + 2], 16)
                if (hi >= 0 && lo >= 0) {
                    bytes.write((hi shl 4) or lo)
                    i += 3
                    continue
                }
            }
            val cp = segment.codePointAt(i)
            val charCount = Character.charCount(cp)
            val utf8 = segment.substring(i, i + charCount).toByteArray(Charsets.UTF_8)
            bytes.write(utf8)
            i += charCount
        }
        return bytes.toString(Charsets.UTF_8)
    }

    fun parseMediaRequestPath(rawPath: String): Pair<String, String>? {
        val trimmed = rawPath.substringBefore('?').substringBefore('#')
        if (!trimmed.startsWith(MEDIA_URL_PREFIX)) return null
        val rest = trimmed.removePrefix(MEDIA_URL_PREFIX)
        if (rest.isEmpty()) return null
        val parts = rest.split('/')
        if (parts.size < 2) return null
        val dictId = percentDecodeSegment(parts[0])
        if (!isValidDictId(dictId)) return null
        val decodedRest = parts.drop(1).joinToString("/") { percentDecodeSegment(it) }
        val relPath = normalizeRelativePath(decodedRest) ?: return null
        return dictId to relPath
    }

    fun resolveMediaFile(
        dictsDir: File?,
        dictId: String,
        rawPath: String,
        legacyFushiDir: File? = null
    ): File? {
        if (!isValidDictId(dictId)) return null
        val cleanRel = normalizeRelativePath(rawPath) ?: return null
        val isRootInternal = !cleanRel.contains('/') && cleanRel.lowercase() in INTERNAL_ROOT_FILES

        val roots = buildList<Pair<File, Boolean>> {
            dictsDir?.let { add(File(File(it, dictId), MEDIA_DIR_NAME) to true) }
            if (!isRootInternal) {
                dictsDir?.let { add(File(it, dictId) to false) }
                legacyFushiDir?.let { add(File(it, dictId) to false) }
            }
        }

        for ((root, _) in roots) {
            if (!root.isDirectory) continue
            val canonicalRoot = try {
                root.canonicalPath + File.separator
            } catch (_: Throwable) {
                continue
            }
            val exact = File(root, cleanRel)
            val exactCanonical = try {
                exact.canonicalPath
            } catch (_: Throwable) {
                continue
            }
            if (!exactCanonical.startsWith(canonicalRoot)) continue
            if (exact.exists() && exact.isFile) {
                return exact
            }
            // Case-insensitive leaf fallback for ext4/f2fs case mismatches
            val parent = exact.parentFile ?: continue
            if (!parent.isDirectory) continue
            val leafName = exact.name
            val ciMatch = parent.listFiles()?.firstOrNull { f ->
                f.isFile && f.name.equals(leafName, ignoreCase = true)
            } ?: continue
            val ciCanonical = try {
                ciMatch.canonicalPath
            } catch (_: Throwable) {
                continue
            }
            if (ciCanonical.startsWith(canonicalRoot)) {
                return ciMatch
            }
        }
        return null
    }

    private fun compareUnsignedBytes(a: ByteArray, b: ByteArray): Int {
        val minLen = minOf(a.size, b.size)
        for (i in 0 until minLen) {
            val diff = (a[i].toInt() and 0xFF) - (b[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return a.size - b.size
    }

    fun readFromFushiMediaArchive(dictDir: File, cleanRelPath: String): ByteArray? {
        val candidates = listOf(
            File(dictDir, FUSHI_MEDIA_IDX) to File(dictDir, FUSHI_MEDIA_BIN),
            File(File(dictDir, MEDIA_DIR_NAME), FUSHI_MEDIA_IDX) to File(File(dictDir, MEDIA_DIR_NAME), FUSHI_MEDIA_BIN)
        )
        val targetBytes = cleanRelPath.toByteArray(Charsets.UTF_8)
        for ((idxFile, binFile) in candidates) {
            if (!idxFile.isFile || !binFile.isFile) continue
            val hit = try {
                RandomAccessFile(idxFile, "r").use { idxRaf ->
                    val idxLen = idxRaf.length()
                    if (idxLen < 12L) return@use null
                    val countBuf = ByteArray(4)
                    idxRaf.readFully(countBuf)
                    val count = ByteBuffer.wrap(countBuf).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    if (count <= 0L || idxLen < 4L + count * 8L) return@use null

                    RandomAccessFile(binFile, "r").use { binRaf ->
                        val binLen = binRaf.length()
                        val offBuf = ByteArray(8)
                        val len2 = ByteArray(2)
                        val len4 = ByteArray(4)
                        var lo = 0L
                        var hi = count - 1L
                        while (lo <= hi) {
                            val mid = (lo + hi) ushr 1
                            idxRaf.seek(4L + mid * 8L)
                            idxRaf.readFully(offBuf)
                            val offset = ByteBuffer.wrap(offBuf).order(ByteOrder.LITTLE_ENDIAN).long
                            if (offset < 0L || offset + 6L > binLen) return@use null
                            binRaf.seek(offset)
                            binRaf.readFully(len2)
                            val pathLen = ByteBuffer.wrap(len2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                            if (pathLen <= 0 || pathLen > 4096 || offset + 2L + pathLen + 4L > binLen) {
                                return@use null
                            }
                            val pathBytes = ByteArray(pathLen)
                            binRaf.readFully(pathBytes)
                            val cmp = compareUnsignedBytes(pathBytes, targetBytes)
                            when {
                                cmp == 0 -> {
                                    binRaf.readFully(len4)
                                    val dataLen = ByteBuffer.wrap(len4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                                    if (dataLen !in 0L..(64L * 1024L * 1024L) ||
                                        offset + 2L + pathLen + 4L + dataLen > binLen
                                    ) {
                                        return@use null
                                    }
                                    val data = ByteArray(dataLen.toInt())
                                    binRaf.readFully(data)
                                    return@use data
                                }
                                cmp < 0 -> lo = mid + 1L
                                else -> hi = mid - 1L
                            }
                        }
                        null
                    }
                }
            } catch (_: Throwable) {
                null
            }
            if (hit != null) return hit
        }
        return null
    }

    fun resolveMedia(
        dictsDir: File?,
        dictId: String,
        rawPath: String,
        legacyFushiDir: File? = null
    ): ResolvedDictMedia? {
        if (!isValidDictId(dictId)) return null
        val cleanRel = normalizeRelativePath(rawPath) ?: return null
        val file = resolveMediaFile(dictsDir, dictId, cleanRel, legacyFushiDir)
        if (file != null) {
            val mime = mimeTypeForPath(file.name)
            return ResolvedDictMedia(
                mimeType = mime,
                contentLength = file.length(),
                openStream = { BufferedInputStream(FileInputStream(file)) }
            )
        }
        val archiveRoots = buildList {
            dictsDir?.let { add(File(it, dictId)) }
            legacyFushiDir?.let { add(File(it, dictId)) }
        }
        for (root in archiveRoots) {
            if (!root.isDirectory) continue
            val bytes = readFromFushiMediaArchive(root, cleanRel) ?: continue
            return ResolvedDictMedia(
                mimeType = mimeTypeForPath(cleanRel),
                contentLength = bytes.size.toLong(),
                openStream = { ByteArrayInputStream(bytes) }
            )
        }
        return null
    }

    fun mimeTypeForPath(path: String): String {
        val ext = path.substringBefore('?').substringBefore('#')
            .substringAfterLast('.', "")
            .lowercase()
        return when (ext) {
            "png" -> "image/png"
            "jpg", "jpeg", "jfif" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg", "svgz" -> "image/svg+xml"
            "bmp" -> "image/bmp"
            "avif" -> "image/avif"
            "ico" -> "image/x-icon"
            "tif", "tiff" -> "image/tiff"
            "mp3" -> "audio/mpeg"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "aac", "m4a" -> "audio/aac"
            "woff2" -> "font/woff2"
            "woff" -> "font/woff"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            else -> "application/octet-stream"
        }
    }

    fun collectPackableDictSidecars(dictDir: File): List<Pair<String, File>> {
        if (!dictDir.isDirectory) return emptyList()
        val excludedRoot = setOf(
            "dict.db",
            "dict.db-wal",
            "dict.db-shm",
            "dict.db-journal",
            "dict_meta.json",
            "key.index"
        )
        return dictDir.walkTopDown()
            .filter { it.isFile }
            .mapNotNull { file ->
                val rel = file.relativeTo(dictDir).path.replace('\\', '/')
                val lowerName = file.name.lowercase()
                if (rel in excludedRoot ||
                    lowerName.endsWith(".tmp") ||
                    lowerName.contains(".bak_")
                ) {
                    null
                } else {
                    rel to file
                }
            }
            .sortedBy { it.first }
            .toList()
    }

    fun isAlreadyCompressedAsset(relPath: String): Boolean {
        val ext = relPath.substringAfterLast('.', "").lowercase()
        return ext in ALREADY_COMPRESSED_EXTS
    }
}
