package com.yoiya.app.dict

import com.yoiya.app.data.SqlEngine
import com.yoiya.app.data.openSqlEngine
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

class DictDatabasePool(val dictsDir: File) {

    private class CachedDictEngine(
        val dbFile: File,
        val engine: SqlEngine
    ) {
        val lock = Any()
    }

    private val cache = ConcurrentHashMap<String, CachedDictEngine>()
    private val validDictIdRegex = Regex("^[a-zA-Z0-9._-]+$")

    init {
        dictsDir.mkdirs()
    }

    fun isValidDictId(dictId: String): Boolean =
        dictId.isNotBlank() && dictId != "." && dictId != ".." && !dictId.contains("..") && validDictIdRegex.matches(dictId)

    fun dictDir(dictId: String): File {
        require(isValidDictId(dictId)) { "无效的词典 ID: $dictId" }
        return File(dictsDir, dictId)
    }

    fun dictDbFile(dictId: String): File = File(dictDir(dictId), DICT_DB_FILENAME)

    fun dictMetaFile(dictId: String): File = File(dictDir(dictId), DICT_META_FILENAME)

    fun hasStandaloneDb(dictId: String): Boolean {
        if (!isValidDictId(dictId)) return false
        val f = dictDbFile(dictId)
        return f.exists() && f.isFile && f.length() > 0L
    }

    private fun getOrOpen(dictId: String): CachedDictEngine? {
        if (!isValidDictId(dictId)) return null
        val f = dictDbFile(dictId)
        if (!f.exists() || !f.isFile || f.length() <= 0L) return null
        cache[dictId]?.let { return it }
        val opened = openSqlEngine(f)
        val created = CachedDictEngine(f, opened)
        val prev = cache.putIfAbsent(dictId, created)
        if (prev != null) {
            try {
                opened.close()
            } catch (_: Throwable) {
            }
            return prev
        }
        return created
    }

    fun <T> withDictDb(dictId: String, block: (SqlEngine) -> T): T? {
        val entry = getOrOpen(dictId) ?: return null
        return synchronized(entry.lock) {
            block(entry.engine)
        }
    }

    fun createAndPopulateDictDb(targetFile: File, block: (SqlEngine) -> Unit) {
        targetFile.parentFile?.mkdirs()
        if (targetFile.exists()) targetFile.delete()
        File("${targetFile.absolutePath}-wal").takeIf { it.exists() }?.delete()
        File("${targetFile.absolutePath}-shm").takeIf { it.exists() }?.delete()
        val engine = openSqlEngine(targetFile)
        try {
            createPerDictSchema(engine)
            block(engine)
            try {
                engine.exec("PRAGMA wal_checkpoint(TRUNCATE)")
            } catch (_: Throwable) {
            }
        } finally {
            try {
                engine.close()
            } catch (_: Throwable) {
            }
        }
    }

    fun exportCleanSnapshot(dictId: String, destFile: File) {
        val entry = getOrOpen(dictId)
            ?: throw IllegalStateException("词典 $dictId 的独立数据库不存在")
        synchronized(entry.lock) {
            destFile.parentFile?.mkdirs()
            if (destFile.exists()) destFile.delete()
            val escaped = destFile.absolutePath.replace("'", "''")
            val vacuumOk = try {
                entry.engine.exec("VACUUM INTO '$escaped'")
                destFile.exists() && destFile.length() > 0L
            } catch (_: Throwable) {
                false
            }
            if (!vacuumOk) {
                try {
                    if (destFile.exists()) destFile.delete()
                    entry.engine.exec("PRAGMA wal_checkpoint(TRUNCATE)")
                } catch (_: Throwable) {
                }
                FileInputStream(entry.dbFile).use { inp ->
                    FileOutputStream(destFile).use { out ->
                        inp.copyTo(out)
                    }
                }
            }
        }
    }

    fun closeDict(dictId: String) {
        val entry = cache.remove(dictId) ?: return
        synchronized(entry.lock) {
            try {
                entry.engine.close()
            } catch (_: Throwable) {
            }
        }
    }

    fun closeAll() {
        for (id in cache.keys.toList()) {
            closeDict(id)
        }
    }

    companion object {
        const val DICT_DB_FILENAME = "dict.db"
        const val DICT_META_FILENAME = "dict_meta.json"

        fun createPerDictSchema(d: SqlEngine) {
            d.exec(
                """
                CREATE TABLE IF NOT EXISTS terms (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  expression TEXT NOT NULL,
                  reading TEXT NOT NULL,
                  definition_tags TEXT NOT NULL DEFAULT '',
                  rules TEXT NOT NULL DEFAULT '',
                  score INTEGER NOT NULL DEFAULT 0,
                  glossary_json TEXT NOT NULL DEFAULT '[]',
                  sequence INTEGER NOT NULL DEFAULT 0,
                  term_tags TEXT NOT NULL DEFAULT ''
                )
                """.trimIndent()
            )
            d.exec("CREATE INDEX IF NOT EXISTS idx_terms_expr ON terms (expression)")
            d.exec("CREATE INDEX IF NOT EXISTS idx_terms_reading ON terms (reading)")

            d.exec(
                """
                CREATE TABLE IF NOT EXISTS meta (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  expression TEXT NOT NULL,
                  mode TEXT NOT NULL,
                  data_json TEXT NOT NULL
                )
                """.trimIndent()
            )
            d.exec("CREATE INDEX IF NOT EXISTS idx_meta_expr ON meta (expression)")
            d.exec("CREATE INDEX IF NOT EXISTS idx_meta_mode_expr ON meta (mode, expression)")

            d.exec(
                """
                CREATE TABLE IF NOT EXISTS kanji (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  character TEXT NOT NULL,
                  onyomi TEXT NOT NULL DEFAULT '',
                  kunyomi TEXT NOT NULL DEFAULT '',
                  tags TEXT NOT NULL DEFAULT '',
                  meanings_json TEXT NOT NULL DEFAULT '[]',
                  stats_json TEXT NOT NULL DEFAULT '{}'
                )
                """.trimIndent()
            )
            d.exec("CREATE INDEX IF NOT EXISTS idx_kanji_char ON kanji (character)")
        }
    }
}
