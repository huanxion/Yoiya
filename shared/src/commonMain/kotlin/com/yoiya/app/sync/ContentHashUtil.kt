package com.yoiya.app.sync

import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictPackageCodec
import java.io.File
import java.util.UUID

object ContentHashUtil {
    const val MANIFEST_SUFFIX = ".manifest.json"

    fun manifestNameFor(assetName: String): String = "$assetName$MANIFEST_SUFFIX"

    fun isManifestName(name: String): Boolean = name.endsWith(MANIFEST_SUFFIX)

    fun cachedFileMd5(localDb: LocalDb, file: File): String {
        val path = file.canonicalPath
        val size = file.length()
        val mtime = file.lastModified()
        val cached = localDb.withDb { d ->
            d.query(
                "SELECT size_bytes, mtime_ms, md5 FROM content_hash_cache WHERE path = ? LIMIT 1",
                listOf(path)
            ) { Triple(it.getLong(0), it.getLong(1), it.getString(2) ?: "") }.firstOrNull()
        }
        if (cached != null && cached.first == size && cached.second == mtime && cached.third.length == 32) {
            return cached.third
        }
        val md5 = DictPackageCodec.computeFileMd5(file)
        localDb.withDb { d ->
            d.exec(
                """INSERT INTO content_hash_cache (path, size_bytes, mtime_ms, md5) VALUES (?,?,?,?)
                   ON CONFLICT(path) DO UPDATE SET
                     size_bytes = excluded.size_bytes,
                     mtime_ms = excluded.mtime_ms,
                     md5 = excluded.md5""",
                listOf(path, size, mtime, md5)
            )
        }
        return md5
    }

    /**
     * Uploads asset first, verifies remote integrity (size + native hash if supported),
     * then writes `<name>.manifest.json` LAST as the commit marker.
     */
    fun putAssetWithManifest(
        store: SyncAssetStore,
        namespaceId: String,
        name: String,
        file: File,
        mtimeMs: Long = file.lastModified(),
        onProgress: ((Long, Long) -> Unit)? = null
    ): AssetManifest {
        val size = file.length()
        val md5 = DictPackageCodec.computeFileMd5(file)
        val uploaded = store.putAsset(namespaceId, name, file, onProgress)
        val ok = store.verifyRemoteAsset(uploaded.id, md5, size)
        if (!ok) {
            throw IllegalStateException("远端上传校验失败：$name（可能存在截断或损坏）")
        }
        val manifest = AssetManifest(v = 1, md5 = md5, size = size, mtime = mtimeMs)
        store.putJson(namespaceId, manifestNameFor(name), manifest.toJson())
        return manifest
    }

    /**
     * Downloads remote asset into a temp file, validates size + md5 against its sidecar
     * manifest if present, and atomically replaces `destFile` only after passing verification.
     */
    fun getAssetVerified(
        store: SyncAssetStore,
        namespaceId: String,
        asset: AssetEntry,
        destFile: File,
        tmpDir: File,
        onProgress: ((Long, Long) -> Unit)? = null
    ): Boolean {
        tmpDir.mkdirs()
        val tmpFile = File(tmpDir, "sync_dl_${UUID.randomUUID().toString().replace("-", "").take(12)}.tmp")
        try {
            store.getAsset(asset.id, tmpFile, onProgress)
            val manifestEntry = store.findAsset(namespaceId, manifestNameFor(asset.name))
            val manifest = manifestEntry?.let { entry ->
                try {
                    store.getJson(entry.id)?.let { AssetManifest.fromJson(it) }
                } catch (_: Throwable) {
                    null
                }
            }
            if (manifest != null) {
                val actualSize = tmpFile.length()
                if (manifest.size >= 0L && actualSize != manifest.size) {
                    throw IllegalStateException("内容校验失败：${asset.name} 大小不匹配（期望 ${manifest.size}，实际 $actualSize）")
                }
                val actualMd5 = DictPackageCodec.computeFileMd5(tmpFile)
                if (!actualMd5.equals(manifest.md5, ignoreCase = true)) {
                    throw IllegalStateException("内容校验失败：${asset.name} MD5 不匹配")
                }
            }
            DictPackageCodec.replaceFileAtomically(tmpFile, destFile)
            return true
        } catch (err: Throwable) {
            if (tmpFile.exists()) {
                try {
                    tmpFile.delete()
                } catch (_: Throwable) {
                }
            }
            throw err
        }
    }
}
