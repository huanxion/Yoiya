package com.yoiya.app.data

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.StringReader
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

class LocalDb(val dataDir: File) {
    val coversDir = File(dataDir, "covers")
    val tmpDir = File(dataDir, "tmp")
    val fushiDictsDir = File(dataDir, "fushi_dicts")
    val dictsDir = File(dataDir, "dicts")
    val restorePointsDir = File(dataDir, "restore_points")
    val dbFile: File = migrateLegacyDbIfNeeded(dataDir)

    companion object {
        const val DB_FILENAME = "yoiya.db"
        const val LEGACY_DB_FILENAME = "transeasy.db"
        const val LEGACY_BUILTIN_DICT_ID = "builtin_vocaloid_core"

        /**
         * Performs an O(1) same-volume rename of legacy `transeasy.db` (+ `-wal`/`-shm`)
         * to `yoiya.db`. If rename fails (e.g., locked by another process), falls back to
         * opening `transeasy.db` so existing data is never shadowed by an empty new DB.
         */
        fun migrateLegacyDbIfNeeded(dataDir: File): File {
            val newDb = File(dataDir, DB_FILENAME)
            val oldDb = File(dataDir, LEGACY_DB_FILENAME)
            if (newDb.exists() || !oldDb.exists()) return newDb
            val renamed = runCatching { oldDb.renameTo(newDb) }.getOrDefault(false)
            if (renamed) {
                for (suffix in listOf("-wal", "-shm")) {
                    val oldSide = File(dataDir, "$LEGACY_DB_FILENAME$suffix")
                    val newSide = File(dataDir, "$DB_FILENAME$suffix")
                    if (oldSide.exists() && !newSide.exists()) {
                        runCatching { oldSide.renameTo(newSide) }
                    }
                }
                return newDb
            }
            System.err.println(
                "[Yoiya] Warning: failed to rename legacy ${oldDb.absolutePath} to ${newDb.absolutePath}; falling back to legacy DB."
            )
            return oldDb
        }
    }

    val gson = Gson()
    private val dbLock = Any()

    @Volatile
    private var engineRef: SqlEngine? = null

    private fun ensureEngine(): SqlEngine {
        engineRef?.let { return it }
        synchronized(dbLock) {
            engineRef?.let { return it }
            coversDir.mkdirs()
            tmpDir.mkdirs()
            fushiDictsDir.mkdirs()
            dictsDir.mkdirs()
            val d = openSqlEngine(dbFile)
            val userVersion = try {
                d.query("PRAGMA user_version") { row -> row.getInt(0) }.firstOrNull() ?: 0
            } catch (_: Throwable) {
                0
            }
            if (userVersion < 1) {
                createSchema(d)
                try {
                    d.exec("PRAGMA user_version = 1")
                } catch (_: Throwable) {
                }
            }
            if (userVersion < 2) {
                createV2Schema(d)
                try {
                    d.exec("PRAGMA user_version = 2")
                } catch (_: Throwable) {
                }
            }
            if (userVersion < 3) {
                createV3Schema(d)
                try {
                    d.exec("PRAGMA user_version = 3")
                } catch (_: Throwable) {
                }
            }
            if (userVersion < 4) {
                createV4Schema(d)
                try {
                    d.exec("PRAGMA user_version = 4")
                } catch (_: Throwable) {
                }
            }
            if (userVersion < 5) {
                createV5Schema(d)
                try {
                    d.exec("PRAGMA user_version = 5")
                } catch (_: Throwable) {
                }
            }
            if (userVersion < 6) {
                createV6Schema(d)
                try {
                    d.exec("PRAGMA user_version = 6")
                } catch (_: Throwable) {
                }
            }
            engineRef = d
            return d
        }
    }

    private fun createSchema(d: SqlEngine) {
        d.exec(
            """
            CREATE TABLE IF NOT EXISTS projects (
              id TEXT PRIMARY KEY,
              kind TEXT NOT NULL CHECK (kind IN ('project', 'reference')),
              title TEXT NOT NULL,
              translated_title TEXT NOT NULL DEFAULT '',
              artist TEXT NOT NULL DEFAULT '',
              vocalist TEXT NOT NULL DEFAULT '',
              album TEXT NOT NULL DEFAULT '',
              cover_url TEXT NOT NULL DEFAULT '',
              youtube_url TEXT NOT NULL DEFAULT '',
              source_urls_json TEXT NOT NULL DEFAULT '{}',
              blocks_json TEXT NOT NULL DEFAULT '[]',
              scraped_sources_json TEXT NOT NULL DEFAULT '[]',
              tags_json TEXT NOT NULL DEFAULT '[]',
              search_jp TEXT NOT NULL DEFAULT '',
              search_zh TEXT NOT NULL DEFAULT '',
              created_at TEXT NOT NULL,
              updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        d.exec("CREATE INDEX IF NOT EXISTS idx_projects_kind_updated ON projects (kind, updated_at DESC)")

        d.exec(
            """
            CREATE TABLE IF NOT EXISTS dictionaries (
              id TEXT PRIMARY KEY,
              title TEXT NOT NULL,
              revision TEXT NOT NULL DEFAULT '',
              priority INTEGER NOT NULL DEFAULT 100,
              enabled INTEGER NOT NULL DEFAULT 1,
              format TEXT NOT NULL DEFAULT 'yomitan',
              term_count INTEGER NOT NULL DEFAULT 0,
              meta_count INTEGER NOT NULL DEFAULT 0,
              kanji_count INTEGER NOT NULL DEFAULT 0,
              source_id TEXT,
              installed_at TEXT NOT NULL
            )
            """.trimIndent()
        )

        d.exec(
            """
            CREATE TABLE IF NOT EXISTS dict_terms (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              dict_id TEXT NOT NULL,
              expression TEXT NOT NULL,
              reading TEXT NOT NULL,
              definition_tags TEXT NOT NULL DEFAULT '',
              rules TEXT NOT NULL DEFAULT '',
              score INTEGER NOT NULL DEFAULT 0,
              glossary_json TEXT NOT NULL DEFAULT '[]',
              sequence INTEGER NOT NULL DEFAULT 0,
              term_tags TEXT NOT NULL DEFAULT '',
              FOREIGN KEY (dict_id) REFERENCES dictionaries(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        d.exec("CREATE INDEX IF NOT EXISTS idx_dict_terms_expr ON dict_terms (expression)")
        d.exec("CREATE INDEX IF NOT EXISTS idx_dict_terms_reading ON dict_terms (reading)")
        d.exec("CREATE INDEX IF NOT EXISTS idx_dict_terms_dict ON dict_terms (dict_id)")

        d.exec(
            """
            CREATE TABLE IF NOT EXISTS dict_meta (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              dict_id TEXT NOT NULL,
              expression TEXT NOT NULL,
              mode TEXT NOT NULL,
              data_json TEXT NOT NULL,
              FOREIGN KEY (dict_id) REFERENCES dictionaries(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        d.exec("CREATE INDEX IF NOT EXISTS idx_dict_meta_expr ON dict_meta (expression)")
        d.exec("CREATE INDEX IF NOT EXISTS idx_dict_meta_dict ON dict_meta (dict_id)")

        d.exec(
            """
            CREATE TABLE IF NOT EXISTS dict_kanji (
              id INTEGER PRIMARY KEY AUTOINCREMENT,
              dict_id TEXT NOT NULL,
              character TEXT NOT NULL,
              onyomi TEXT NOT NULL DEFAULT '',
              kunyomi TEXT NOT NULL DEFAULT '',
              tags TEXT NOT NULL DEFAULT '',
              meanings_json TEXT NOT NULL DEFAULT '[]',
              stats_json TEXT NOT NULL DEFAULT '{}',
              FOREIGN KEY (dict_id) REFERENCES dictionaries(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        d.exec("CREATE INDEX IF NOT EXISTS idx_dict_kanji_char ON dict_kanji (character)")
        d.exec("CREATE INDEX IF NOT EXISTS idx_dict_kanji_dict ON dict_kanji (dict_id)")

        d.exec(
            """
            CREATE TABLE IF NOT EXISTS settings (
              key TEXT PRIMARY KEY,
              value_json TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createV2Schema(d: SqlEngine) {
        d.exec(
            """
            CREATE TABLE IF NOT EXISTS dict_history (
              term TEXT PRIMARY KEY,
              updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        d.exec("CREATE INDEX IF NOT EXISTS idx_dict_history_updated ON dict_history (updated_at DESC)")

        d.exec(
            """
            CREATE TABLE IF NOT EXISTS saved_vocab (
              expression TEXT NOT NULL,
              reading TEXT NOT NULL DEFAULT '',
              summary TEXT NOT NULL DEFAULT '',
              saved_at TEXT NOT NULL,
              PRIMARY KEY (expression, reading)
            )
            """.trimIndent()
        )
        d.exec("CREATE INDEX IF NOT EXISTS idx_saved_vocab_saved ON saved_vocab (saved_at DESC)")
    }

    private fun createV3Schema(d: SqlEngine) {
        d.exec(
            """
            CREATE TABLE IF NOT EXISTS editor_positions (
              project_id TEXT PRIMARY KEY,
              last_line_id TEXT NOT NULL DEFAULT '',
              block_index INTEGER NOT NULL DEFAULT 0,
              scroll_offset INTEGER NOT NULL DEFAULT 0,
              updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun existingColumns(d: SqlEngine, table: String): Set<String> =
        try {
            d.query("PRAGMA table_info($table)") { row -> row.getString(1) ?: "" }.toSet()
        } catch (_: Throwable) {
            emptySet()
        }

    private fun createV4Schema(d: SqlEngine) {
        val cols = existingColumns(d, "dictionaries")
        if ("storage_version" !in cols) {
            d.exec("ALTER TABLE dictionaries ADD COLUMN storage_version INTEGER NOT NULL DEFAULT 0")
        }
        if ("content_md5" !in cols) {
            d.exec("ALTER TABLE dictionaries ADD COLUMN content_md5 TEXT NOT NULL DEFAULT ''")
        }
        if ("size_bytes" !in cols) {
            d.exec("ALTER TABLE dictionaries ADD COLUMN size_bytes INTEGER NOT NULL DEFAULT 0")
        }
        if ("updated_at" !in cols) {
            d.exec("ALTER TABLE dictionaries ADD COLUMN updated_at TEXT NOT NULL DEFAULT ''")
        }
    }

    private fun createV5Schema(d: SqlEngine) {
        val projCols = existingColumns(d, "projects")
        if ("content_hash" !in projCols) {
            d.exec("ALTER TABLE projects ADD COLUMN content_hash TEXT NOT NULL DEFAULT ''")
        }
        if ("local_added_at" !in projCols) {
            d.exec("ALTER TABLE projects ADD COLUMN local_added_at INTEGER NOT NULL DEFAULT 0")
        }

        d.exec(
            """
            CREATE TABLE IF NOT EXISTS device_kv (
              key TEXT PRIMARY KEY,
              value_json TEXT NOT NULL
            )
            """.trimIndent()
        )
        d.exec(
            """
            CREATE TABLE IF NOT EXISTS sync_project_baselines (
              scope TEXT NOT NULL,
              project_id TEXT NOT NULL,
              base_hash TEXT NOT NULL,
              synced_at INTEGER NOT NULL,
              PRIMARY KEY (scope, project_id)
            )
            """.trimIndent()
        )
        d.exec(
            """
            CREATE TABLE IF NOT EXISTS sync_tombstones (
              kind TEXT NOT NULL,
              item_key TEXT NOT NULL,
              deleted_at INTEGER NOT NULL,
              device_id TEXT NOT NULL,
              PRIMARY KEY (kind, item_key)
            )
            """.trimIndent()
        )
        d.exec(
            """
            CREATE TABLE IF NOT EXISTS content_hash_cache (
              path TEXT PRIMARY KEY,
              size_bytes INTEGER NOT NULL,
              mtime_ms INTEGER NOT NULL,
              md5 TEXT NOT NULL
            )
            """.trimIndent()
        )
        d.exec(
            """
            CREATE TABLE IF NOT EXISTS settings_timestamps (
              key TEXT PRIMARY KEY,
              updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createV6Schema(d: SqlEngine) {
        d.exec(
            """
            CREATE TABLE IF NOT EXISTS ai_chat_sessions (
              id TEXT PRIMARY KEY,
              project_id TEXT NOT NULL DEFAULT '',
              project_title TEXT NOT NULL DEFAULT '',
              title TEXT NOT NULL DEFAULT '',
              provider_id TEXT NOT NULL DEFAULT '',
              model TEXT NOT NULL DEFAULT '',
              created_at TEXT NOT NULL,
              updated_at TEXT NOT NULL
            )
            """.trimIndent()
        )
        d.exec("CREATE INDEX IF NOT EXISTS idx_ai_sessions_project_updated ON ai_chat_sessions (project_id, updated_at DESC)")

        d.exec(
            """
            CREATE TABLE IF NOT EXISTS ai_chat_messages (
              id TEXT PRIMARY KEY,
              session_id TEXT NOT NULL,
              role TEXT NOT NULL,
              content TEXT NOT NULL,
              order_idx INTEGER NOT NULL,
              created_at TEXT NOT NULL,
              FOREIGN KEY (session_id) REFERENCES ai_chat_sessions(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        d.exec("CREATE INDEX IF NOT EXISTS idx_ai_messages_session_order ON ai_chat_messages (session_id, order_idx ASC)")
    }

    fun <T> withDb(block: (SqlEngine) -> T): T = synchronized(dbLock) { block(ensureEngine()) }

    fun reopen() {
        synchronized(dbLock) {
            val prev = engineRef
            engineRef = null
            try {
                prev?.close()
            } catch (_: Throwable) {
            }
        }
    }

    fun exportCleanSnapshot(destFile: File) {
        withDb { d ->
            destFile.parentFile?.mkdirs()
            if (destFile.exists()) destFile.delete()
            val escaped = destFile.absolutePath.replace("'", "''")
            val vacuumOk = try {
                d.exec("VACUUM INTO '$escaped'")
                destFile.exists() && destFile.length() > 0L
            } catch (_: Throwable) {
                false
            }
            if (!vacuumOk) {
                try {
                    if (destFile.exists()) destFile.delete()
                    d.exec("PRAGMA wal_checkpoint(TRUNCATE)")
                } catch (_: Throwable) {
                }
                FileInputStream(dbFile).use { inp ->
                    FileOutputStream(destFile).use { out ->
                        inp.copyTo(out)
                    }
                }
            }
        }
    }

    private fun computeSha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) {
                val v = b.toInt() and 0xFF
                append("0123456789abcdef"[v ushr 4])
                append("0123456789abcdef"[v and 0x0F])
            }
        }
    }

    fun computeProjectContentHash(
        kind: String,
        title: String,
        translatedTitle: String,
        artist: String,
        vocalist: String,
        album: String,
        coverUrl: String,
        youtubeUrl: String,
        sourceUrlsJson: String,
        blocksJson: String,
        tagsJson: String
    ): String {
        val canonical = listOf(
            kind, title, translatedTitle, artist, vocalist, album,
            coverUrl, youtubeUrl, sourceUrlsJson, blocksJson, tagsJson
        ).joinToString("\u0000")
        return computeSha256Hex(canonical)
    }

    fun safeParseArray(raw: String?): JsonArray {
        if (raw.isNullOrBlank()) return JsonArray()
        return try {
            val el = JsonParser.parseString(raw)
            if (el.isJsonArray) el.asJsonArray else JsonArray()
        } catch (_: Throwable) {
            JsonArray()
        }
    }

    fun safeParseObject(raw: String?): JsonObject {
        if (raw.isNullOrBlank()) return JsonObject()
        return try {
            val el = JsonParser.parseString(raw)
            if (el.isJsonObject) el.asJsonObject else JsonObject()
        } catch (_: Throwable) {
            JsonObject()
        }
    }

    private fun safeParseElement(raw: String?): JsonElement? {
        if (raw.isNullOrBlank()) return null
        return try {
            JsonParser.parseString(raw)
        } catch (_: Throwable) {
            null
        }
    }

    private data class BlockStats(
        val searchJp: String,
        val searchZh: String,
        val stanzaCount: Int,
        val lineCount: Int,
        val translatedCount: Int
    )

    private fun extractSearchText(blocks: JsonArray): BlockStats {
        val jpParts = mutableListOf<String>()
        val zhParts = mutableListOf<String>()
        var stanzaCount = 0
        var lineCount = 0
        var translatedCount = 0

        fun visitLines(lines: JsonArray) {
            stanzaCount++
            for (el in lines) {
                if (!el.isJsonObject) continue
                val lineObj = el.asJsonObject
                lineCount++
                val segs = lineObj.getAsJsonArray("segments") ?: JsonArray()
                val jp = buildString {
                    for (s in segs) {
                        if (s.isJsonObject) append(s.asJsonObject.get("text")?.asString ?: "")
                    }
                }
                if (jp.isNotBlank()) jpParts.add(jp)
                val tr = lineObj.get("translation")?.asString ?: ""
                if (tr.isNotBlank()) {
                    translatedCount++
                    zhParts.add(tr)
                }
            }
        }

        for (b in blocks) {
            if (!b.isJsonObject) continue
            val bObj = b.asJsonObject
            if (bObj.get("type")?.asString == "stanza") {
                val stz = bObj.getAsJsonObject("stanza")
                visitLines(stz?.getAsJsonArray("lines") ?: JsonArray())
            } else {
                val stanzas = bObj.getAsJsonArray("stanzas") ?: JsonArray()
                for (s in stanzas) {
                    if (s.isJsonObject) visitLines(s.asJsonObject.getAsJsonArray("lines") ?: JsonArray())
                }
            }
        }
        return BlockStats(
            searchJp = jpParts.joinToString("\n"),
            searchZh = zhParts.joinToString("\n"),
            stanzaCount = stanzaCount,
            lineCount = lineCount,
            translatedCount = translatedCount
        )
    }

    /**
     * Streaming stats counter for listProjects() that skips heavy `segments` arrays
     * without allocating a Gson DOM tree or concatenating discarded lyrics text.
     */
    private fun countBlockStatsFast(blocksJson: String?): Triple<Int, Int, Int> {
        if (blocksJson.isNullOrBlank()) return Triple(0, 0, 0)
        var stanzaCount = 0
        var lineCount = 0
        var translatedCount = 0
        fun readLines(reader: JsonReader) {
            stanzaCount++
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != com.google.gson.stream.JsonToken.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                lineCount++
                reader.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    if (name == "translation") {
                        if (reader.peek() == com.google.gson.stream.JsonToken.STRING) {
                            if (reader.nextString().isNotBlank()) translatedCount++
                        } else {
                            reader.skipValue()
                        }
                    } else {
                        reader.skipValue()
                    }
                }
                reader.endObject()
            }
            reader.endArray()
        }
        fun readStanzaObject(reader: JsonReader) {
            reader.beginObject()
            while (reader.hasNext()) {
                if (reader.nextName() == "lines" && reader.peek() == com.google.gson.stream.JsonToken.BEGIN_ARRAY) {
                    readLines(reader)
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
        }
        return try {
            JsonReader(StringReader(blocksJson)).use { reader ->
                if (reader.peek() != com.google.gson.stream.JsonToken.BEGIN_ARRAY) return Triple(0, 0, 0)
                reader.beginArray()
                while (reader.hasNext()) {
                    if (reader.peek() != com.google.gson.stream.JsonToken.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "stanza" -> {
                                if (reader.peek() == com.google.gson.stream.JsonToken.BEGIN_OBJECT) {
                                    readStanzaObject(reader)
                                } else reader.skipValue()
                            }
                            "stanzas" -> {
                                if (reader.peek() == com.google.gson.stream.JsonToken.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        if (reader.peek() == com.google.gson.stream.JsonToken.BEGIN_OBJECT) {
                                            readStanzaObject(reader)
                                        } else reader.skipValue()
                                    }
                                    reader.endArray()
                                } else reader.skipValue()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                reader.endArray()
            }
            Triple(stanzaCount, lineCount, translatedCount)
        } catch (_: Throwable) {
            Triple(0, 0, 0)
        }
    }

    fun listProjects(kind: String?): JsonArray = withDb { d ->
        val sql = if (kind == "project" || kind == "reference") {
            "SELECT id, kind, title, translated_title, artist, vocalist, album, cover_url, youtube_url, blocks_json, created_at, updated_at FROM projects WHERE kind = ? ORDER BY updated_at DESC"
        } else {
            "SELECT id, kind, title, translated_title, artist, vocalist, album, cover_url, youtube_url, blocks_json, created_at, updated_at FROM projects ORDER BY updated_at DESC"
        }
        val args = if (kind == "project" || kind == "reference") listOf(kind) else emptyList()
        val arr = JsonArray()
        d.query(sql, args) { c ->
            val (stanzaCount, lineCount, translatedCount) = countBlockStatsFast(c.getString(9))
            JsonObject().apply {
                addProperty("id", c.getString(0) ?: "")
                addProperty("kind", c.getString(1) ?: "project")
                addProperty("title", c.getString(2) ?: "")
                addProperty("translatedTitle", c.getString(3) ?: "")
                addProperty("artist", c.getString(4) ?: "")
                addProperty("vocalist", c.getString(5) ?: "")
                addProperty("album", c.getString(6) ?: "")
                addProperty("coverUrl", c.getString(7) ?: "")
                addProperty("youtubeUrl", c.getString(8) ?: "")
                addProperty("stanzaCount", stanzaCount)
                addProperty("lineCount", lineCount)
                addProperty("translatedCount", translatedCount)
                addProperty("createdAt", c.getString(10) ?: "")
                addProperty("updatedAt", c.getString(11) ?: "")
            }
        }.forEach { arr.add(it) }
        arr
    }

    private fun rowToProject(c: SqlRow): JsonObject {
        return JsonObject().apply {
            addProperty("id", c.getString(0) ?: "")
            addProperty("kind", c.getString(1) ?: "project")
            addProperty("title", c.getString(2) ?: "")
            addProperty("translatedTitle", c.getString(3) ?: "")
            addProperty("artist", c.getString(4) ?: "")
            addProperty("vocalist", c.getString(5) ?: "")
            addProperty("album", c.getString(6) ?: "")
            addProperty("coverUrl", c.getString(7) ?: "")
            addProperty("youtubeUrl", c.getString(8) ?: "")
            add("sourceUrls", safeParseObject(c.getString(9)))
            add("blocks", safeParseArray(c.getString(10)))
            add("scrapedSources", safeParseArray(c.getString(11)))
            add("tags", safeParseArray(c.getString(12)))
            addProperty("createdAt", c.getString(13) ?: "")
            addProperty("updatedAt", c.getString(14) ?: "")
        }
    }

    fun getProject(id: String): JsonObject? = withDb { d ->
        d.query(
            """SELECT id, kind, title, translated_title, artist, vocalist, album, cover_url, youtube_url,
                      source_urls_json, blocks_json, scraped_sources_json, tags_json, created_at, updated_at
               FROM projects WHERE id = ?""",
            listOf(id)
        ) { rowToProject(it) }.firstOrNull()
    }

    fun getAllProjectsFull(kind: String?): List<JsonObject> = withDb { d ->
        val sql = if (kind == "project" || kind == "reference") {
            """SELECT id, kind, title, translated_title, artist, vocalist, album, cover_url, youtube_url,
                      source_urls_json, blocks_json, scraped_sources_json, tags_json, created_at, updated_at
               FROM projects WHERE kind = ? ORDER BY updated_at DESC"""
        } else {
            """SELECT id, kind, title, translated_title, artist, vocalist, album, cover_url, youtube_url,
                      source_urls_json, blocks_json, scraped_sources_json, tags_json, created_at, updated_at
               FROM projects ORDER BY updated_at DESC"""
        }
        val args = if (kind == "project" || kind == "reference") listOf(kind) else emptyList()
        d.query(sql, args) { rowToProject(it) }
    }

    fun saveProject(proj: JsonObject): JsonObject = withDb { d ->
        val now = Instant.now().toString()
        val nowMs = System.currentTimeMillis()
        val kind = if (proj.get("kind")?.asString == "reference") "reference" else "project"
        val id = proj.get("id")?.asString?.takeIf { it.isNotBlank() }
            ?: "${kind}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val existingMeta = d.query(
            "SELECT created_at, local_added_at FROM projects WHERE id = ?",
            listOf(id)
        ) { (it.getString(0) ?: "") to it.getLong(1) }.firstOrNull()
        val createdAt = existingMeta?.first?.takeIf { it.isNotBlank() }
            ?: proj.get("createdAt")?.asString?.takeIf { it.isNotBlank() }
            ?: now
        val localAddedAt = existingMeta?.second?.takeIf { it > 0L }
            ?: proj.get("localAddedAt")?.takeIf { !it.isJsonNull }?.let { runCatching { it.asLong }.getOrNull() }?.takeIf { it > 0L }
            ?: nowMs
        val title = proj.get("title")?.asString ?: ""
        val translatedTitle = proj.get("translatedTitle")?.asString ?: ""
        val artist = proj.get("artist")?.asString ?: ""
        val vocalist = proj.get("vocalist")?.asString ?: ""
        val album = proj.get("album")?.asString ?: ""
        val coverUrl = proj.get("coverUrl")?.asString ?: ""
        val youtubeUrl = proj.get("youtubeUrl")?.asString ?: ""
        val sourceUrlsJson = (proj.get("sourceUrls")?.takeIf { it.isJsonObject } ?: JsonObject()).toString()
        val blocks = proj.getAsJsonArray("blocks") ?: JsonArray()
        val blocksJson = blocks.toString()
        val scrapedJson = (proj.get("scrapedSources")?.takeIf { it.isJsonArray } ?: JsonArray()).toString()
        val tagsJson = (proj.get("tags")?.takeIf { it.isJsonArray } ?: JsonArray()).toString()
        val contentHash = computeProjectContentHash(
            kind = kind,
            title = title,
            translatedTitle = translatedTitle,
            artist = artist,
            vocalist = vocalist,
            album = album,
            coverUrl = coverUrl,
            youtubeUrl = youtubeUrl,
            sourceUrlsJson = sourceUrlsJson,
            blocksJson = blocksJson,
            tagsJson = tagsJson
        )
        val stats = extractSearchText(blocks)

        d.exec(
            """
            INSERT INTO projects (
              id, kind, title, translated_title, artist, vocalist, album, cover_url, youtube_url,
              source_urls_json, blocks_json, scraped_sources_json, tags_json,
              search_jp, search_zh, content_hash, local_added_at, created_at, updated_at
            ) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            ON CONFLICT(id) DO UPDATE SET
              kind = excluded.kind,
              title = excluded.title,
              translated_title = excluded.translated_title,
              artist = excluded.artist,
              vocalist = excluded.vocalist,
              album = excluded.album,
              cover_url = excluded.cover_url,
              youtube_url = excluded.youtube_url,
              source_urls_json = excluded.source_urls_json,
              blocks_json = excluded.blocks_json,
              scraped_sources_json = excluded.scraped_sources_json,
              tags_json = excluded.tags_json,
              search_jp = excluded.search_jp,
              search_zh = excluded.search_zh,
              content_hash = excluded.content_hash,
              local_added_at = CASE WHEN projects.local_added_at > 0 THEN projects.local_added_at ELSE excluded.local_added_at END,
              updated_at = excluded.updated_at
            """.trimIndent(),
            listOf(
                id,
                kind,
                title,
                translatedTitle,
                artist,
                vocalist,
                album,
                coverUrl,
                youtubeUrl,
                sourceUrlsJson,
                blocksJson,
                scrapedJson,
                tagsJson,
                stats.searchJp,
                stats.searchZh,
                contentHash,
                localAddedAt,
                createdAt,
                now
            )
        )

        proj.deepCopy().apply {
            addProperty("id", id)
            addProperty("kind", kind)
            addProperty("contentHash", contentHash)
            addProperty("localAddedAt", localAddedAt)
            addProperty("createdAt", createdAt)
            addProperty("updatedAt", now)
        }
    }

    fun deleteProject(id: String): Boolean = withDb { d ->
        try {
            d.exec("DELETE FROM editor_positions WHERE project_id = ?", listOf(id))
        } catch (_: Throwable) {
        }
        try {
            d.exec(
                "DELETE FROM ai_chat_messages WHERE session_id IN (SELECT id FROM ai_chat_sessions WHERE project_id = ?)",
                listOf(id)
            )
            d.exec("DELETE FROM ai_chat_sessions WHERE project_id = ?", listOf(id))
        } catch (_: Throwable) {
        }
        d.exec("DELETE FROM projects WHERE id = ?", listOf(id)) > 0
    }

    fun listAllEditorPositions(): List<JsonObject> = withDb { d ->
        d.query(
            "SELECT project_id, last_line_id, block_index, scroll_offset, updated_at FROM editor_positions"
        ) { c ->
            JsonObject().apply {
                addProperty("projectId", c.getString(0) ?: "")
                addProperty("lastLineId", c.getString(1) ?: "")
                addProperty("blockIndex", c.getInt(2).coerceAtLeast(0))
                addProperty("scrollOffset", c.getInt(3).coerceAtLeast(0))
                addProperty("updatedAt", c.getString(4) ?: "")
            }
        }
    }

    fun getEditorPosition(projectId: String): JsonObject? = withDb { d ->
        if (projectId.isBlank()) return@withDb null
        d.query(
            "SELECT project_id, last_line_id, block_index, scroll_offset, updated_at FROM editor_positions WHERE project_id = ? LIMIT 1",
            listOf(projectId)
        ) { c ->
            JsonObject().apply {
                addProperty("projectId", c.getString(0) ?: projectId)
                addProperty("lastLineId", c.getString(1) ?: "")
                addProperty("blockIndex", c.getInt(2).coerceAtLeast(0))
                addProperty("scrollOffset", c.getInt(3).coerceAtLeast(0))
                addProperty("updatedAt", c.getString(4) ?: "")
            }
        }.firstOrNull()
    }

    fun saveEditorPosition(
        projectId: String,
        lastLineId: String,
        blockIndex: Int,
        scrollOffset: Int
    ): JsonObject = withDb { d ->
        val now = Instant.now().toString()
        val safeBlock = blockIndex.coerceAtLeast(0)
        val safeOffset = scrollOffset.coerceAtLeast(0)
        d.exec(
            """
            INSERT INTO editor_positions (project_id, last_line_id, block_index, scroll_offset, updated_at)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT(project_id) DO UPDATE SET
              last_line_id = excluded.last_line_id,
              block_index = excluded.block_index,
              scroll_offset = excluded.scroll_offset,
              updated_at = excluded.updated_at
            """.trimIndent(),
            listOf(projectId, lastLineId, safeBlock, safeOffset, now)
        )
        JsonObject().apply {
            addProperty("projectId", projectId)
            addProperty("lastLineId", lastLineId)
            addProperty("blockIndex", safeBlock)
            addProperty("scrollOffset", safeOffset)
            addProperty("updatedAt", now)
        }
    }

    fun searchLyrics(
        qRaw: String,
        scope: String,
        limit: Int,
        morphologicalMatch: Boolean = false,
        advancedSyntax: Boolean = false
    ): JsonObject {
        val kind = if (scope == "project" || scope == "reference") scope else null
        val projects = getAllProjectsFull(kind)
        return com.yoiya.app.dict.CorpusSearchEngine.searchProjects(
            projects = projects,
            qRaw = qRaw,
            limit = limit,
            options = com.yoiya.app.dict.CorpusSearchOptions(
                morphologicalMatch = morphologicalMatch,
                advancedSyntax = advancedSyntax
            )
        )
    }

    // ==================== Dictionaries ====================

    private fun mapDictionaryRow(c: SqlRow): JsonObject = JsonObject().apply {
        addProperty("id", c.getString(0) ?: "")
        addProperty("title", c.getString(1) ?: "")
        addProperty("revision", c.getString(2) ?: "")
        addProperty("priority", c.getInt(3))
        addProperty("enabled", c.getInt(4) != 0)
        addProperty("format", c.getString(5) ?: "yomitan")
        addProperty("termCount", c.getInt(6))
        addProperty("metaCount", c.getInt(7))
        addProperty("kanjiCount", c.getInt(8))
        val src = c.getString(9)
        if (!src.isNullOrEmpty()) addProperty("sourceId", src)
        addProperty("installedAt", c.getString(10) ?: "")
        addProperty("storageVersion", c.getInt(11))
        addProperty("contentMd5", c.getString(12) ?: "")
        addProperty("sizeBytes", c.getLong(13))
        addProperty("updatedAt", c.getString(14) ?: "")
    }

    fun listDictionaries(): JsonArray = withDb { d ->
        val arr = JsonArray()
        d.query(
            """SELECT id, title, revision, priority, enabled, format, term_count, meta_count, kanji_count,
                      source_id, installed_at, storage_version, content_md5, size_bytes, updated_at
               FROM dictionaries ORDER BY priority ASC, installed_at ASC"""
        ) { c -> mapDictionaryRow(c) }.forEach { arr.add(it) }
        arr
    }

    fun getDictionaryRow(id: String): JsonObject? = withDb { d ->
        d.query(
            """SELECT id, title, revision, priority, enabled, format, term_count, meta_count, kanji_count,
                      source_id, installed_at, storage_version, content_md5, size_bytes, updated_at
               FROM dictionaries WHERE id = ? LIMIT 1""",
            listOf(id)
        ) { c -> mapDictionaryRow(c) }.firstOrNull()
    }

    fun updateDictionaryStorageMeta(
        id: String,
        storageVersion: Int,
        contentMd5: String,
        sizeBytes: Long,
        updatedAt: String = Instant.now().toString(),
        termCount: Int? = null,
        metaCount: Int? = null,
        kanjiCount: Int? = null
    ) = withDb { d ->
        if (termCount != null && metaCount != null && kanjiCount != null) {
            d.exec(
                """UPDATE dictionaries
                   SET storage_version = ?, content_md5 = ?, size_bytes = ?, updated_at = ?,
                       term_count = ?, meta_count = ?, kanji_count = ?
                   WHERE id = ?""",
                listOf(storageVersion, contentMd5, sizeBytes, updatedAt, termCount, metaCount, kanjiCount, id)
            )
        } else {
            d.exec(
                """UPDATE dictionaries
                   SET storage_version = ?, content_md5 = ?, size_bytes = ?, updated_at = ?
                   WHERE id = ?""",
                listOf(storageVersion, contentMd5, sizeBytes, updatedAt, id)
            )
        }
    }

    // ==================== Device-local KV ====================

    fun getDeviceKv(key: String): String? = withDb { d ->
        d.query("SELECT value_json FROM device_kv WHERE key = ? LIMIT 1", listOf(key)) {
            it.getString(0)
        }.firstOrNull()
    }

    fun setDeviceKv(key: String, valueJson: String) = withDb { d ->
        d.exec(
            """INSERT INTO device_kv (key, value_json) VALUES (?, ?)
               ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json""",
            listOf(key, valueJson)
        )
    }

    fun deleteDeviceKv(key: String) = withDb { d ->
        d.exec("DELETE FROM device_kv WHERE key = ?", listOf(key))
    }

    fun listAllDeviceKv(): Map<String, String> = withDb { d ->
        val out = LinkedHashMap<String, String>()
        d.query("SELECT key, value_json FROM device_kv ORDER BY key ASC") { c ->
            val k = c.getString(0) ?: ""
            val v = c.getString(1) ?: ""
            if (k.isNotEmpty()) out[k] = v
            Unit
        }
        out
    }

    // ==================== Sync Baselines, Tombstones & Settings Timestamps ====================

    fun getProjectBaseline(scope: String, projectId: String): String? = withDb { d ->
        d.query(
            "SELECT base_hash FROM sync_project_baselines WHERE scope = ? AND project_id = ? LIMIT 1",
            listOf(scope, projectId)
        ) { it.getString(0) }.firstOrNull()
    }

    fun listProjectBaselines(scope: String): Map<String, String> = withDb { d ->
        val out = HashMap<String, String>()
        d.query(
            "SELECT project_id, base_hash FROM sync_project_baselines WHERE scope = ?",
            listOf(scope)
        ) { c ->
            val id = c.getString(0) ?: ""
            val h = c.getString(1) ?: ""
            if (id.isNotEmpty()) out[id] = h
            Unit
        }
        out
    }

    fun setProjectBaseline(scope: String, projectId: String, baseHash: String, syncedAtMs: Long = System.currentTimeMillis()) = withDb { d ->
        d.exec(
            """INSERT INTO sync_project_baselines (scope, project_id, base_hash, synced_at) VALUES (?,?,?,?)
               ON CONFLICT(scope, project_id) DO UPDATE SET
                 base_hash = excluded.base_hash,
                 synced_at = excluded.synced_at""",
            listOf(scope, projectId, baseHash, syncedAtMs)
        )
    }

    fun recordTombstone(kind: String, itemKey: String, deviceId: String, deletedAtMs: Long = System.currentTimeMillis()) = withDb { d ->
        d.exec(
            """INSERT INTO sync_tombstones (kind, item_key, deleted_at, device_id) VALUES (?,?,?,?)
               ON CONFLICT(kind, item_key) DO UPDATE SET
                 deleted_at = MAX(sync_tombstones.deleted_at, excluded.deleted_at),
                 device_id = CASE WHEN excluded.deleted_at >= sync_tombstones.deleted_at THEN excluded.device_id ELSE sync_tombstones.device_id END""",
            listOf(kind, itemKey, deletedAtMs, deviceId)
        )
    }

    fun listTombstones(): List<Triple<String, String, Pair<Long, String>>> = withDb { d ->
        d.query("SELECT kind, item_key, deleted_at, device_id FROM sync_tombstones") { c ->
            Triple(
                c.getString(0) ?: "",
                c.getString(1) ?: "",
                c.getLong(2) to (c.getString(3) ?: "")
            )
        }
    }

    fun getSettingsTimestamps(): Map<String, Long> = withDb { d ->
        val out = HashMap<String, Long>()
        d.query("SELECT key, updated_at FROM settings_timestamps") { c ->
            val k = c.getString(0) ?: ""
            if (k.isNotEmpty()) out[k] = c.getLong(1)
            Unit
        }
        out
    }

    fun setSettingWithTimestamp(key: String, valueJson: String, updatedAtMs: Long) = withDb { d ->
        d.inTransaction {
            d.exec(
                """INSERT INTO settings (key, value_json) VALUES (?, ?)
                   ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json""",
                listOf(key, valueJson)
            )
            d.exec(
                """INSERT INTO settings_timestamps (key, updated_at) VALUES (?, ?)
                   ON CONFLICT(key) DO UPDATE SET updated_at = excluded.updated_at""",
                listOf(key, updatedAtMs)
            )
        }
    }

    fun getRawSettingsMap(): Map<String, String> = withDb { d ->
        val out = LinkedHashMap<String, String>()
        d.query("SELECT key, value_json FROM settings") { c ->
            val k = c.getString(0) ?: ""
            val v = c.getString(1) ?: ""
            if (k.isNotEmpty()) out[k] = v
            Unit
        }
        out
    }

    fun getProjectSyncRow(id: String): Triple<String, Long, String>? = withDb { d ->
        d.query(
            "SELECT content_hash, local_added_at, updated_at FROM projects WHERE id = ? LIMIT 1",
            listOf(id)
        ) { Triple(it.getString(0) ?: "", it.getLong(1), it.getString(2) ?: "") }.firstOrNull()
    }

    fun updateDictionary(id: String, enabled: Boolean?, priority: Int?) = withDb { d ->
        if (enabled != null) {
            d.exec(
                "UPDATE dictionaries SET enabled = ? WHERE id = ?",
                listOf(if (enabled) 1 else 0, id)
            )
        }
        if (priority != null) {
            d.exec(
                "UPDATE dictionaries SET priority = ? WHERE id = ?",
                listOf(priority, id)
            )
        }
    }

    fun reorderDictionaries(orderedIds: List<String>) = withDb { d ->
        d.inTransaction {
            orderedIds.forEachIndexed { idx, id ->
                d.exec(
                    "UPDATE dictionaries SET priority = ? WHERE id = ?",
                    listOf((idx + 1) * 10, id)
                )
            }
        }
    }

    fun deleteDictionary(id: String) = withDb { d ->
        d.exec("DELETE FROM dictionaries WHERE id = ?", listOf(id))
    }

    fun listLegacyBuiltinDictionaryIds(): List<String> = withDb { d ->
        d.query(
            "SELECT id FROM dictionaries WHERE id = ? OR format = 'builtin'",
            listOf(LEGACY_BUILTIN_DICT_ID)
        ) { c -> c.getString(0) ?: "" }.filter { it.isNotBlank() }
    }

    fun deleteLegacyDictRows(id: String) = withDb { d ->
        for (table in listOf("dict_terms", "dict_meta", "dict_kanji")) {
            runCatching { d.exec("DELETE FROM $table WHERE dict_id = ?", listOf(id)) }
        }
    }

    // ==================== Dictionary History & Saved Vocab ====================

    fun listDictHistory(limit: Int = 10): List<String> = withDb { d ->
        d.query(
            "SELECT term FROM dict_history ORDER BY updated_at DESC LIMIT ?",
            listOf(limit.coerceIn(1, 100))
        ) { c -> c.getString(0) ?: "" }.filter { it.isNotBlank() }
    }

    fun pushDictHistory(termRaw: String, limit: Int = 10): List<String> {
        val term = termRaw.trim()
        if (term.isEmpty()) return listDictHistory(limit)
        val now = Instant.now().toString()
        val safeLimit = limit.coerceIn(1, 100)
        return withDb { d ->
            d.inTransaction {
                d.exec(
                    """
                    INSERT INTO dict_history (term, updated_at) VALUES (?, ?)
                    ON CONFLICT(term) DO UPDATE SET updated_at = excluded.updated_at
                    """.trimIndent(),
                    listOf(term, now)
                )
                d.exec(
                    """
                    DELETE FROM dict_history WHERE term NOT IN (
                      SELECT term FROM dict_history ORDER BY updated_at DESC LIMIT ?
                    )
                    """.trimIndent(),
                    listOf(safeLimit)
                )
            }
            d.query(
                "SELECT term FROM dict_history ORDER BY updated_at DESC LIMIT ?",
                listOf(safeLimit)
            ) { c -> c.getString(0) ?: "" }.filter { it.isNotBlank() }
        }
    }

    fun clearDictHistory() = withDb { d ->
        d.exec("DELETE FROM dict_history")
    }

    fun listSavedVocab(limit: Int = 300): JsonArray = withDb { d ->
        val arr = JsonArray()
        d.query(
            "SELECT expression, reading, summary, saved_at FROM saved_vocab ORDER BY saved_at DESC LIMIT ?",
            listOf(limit.coerceIn(1, 1000))
        ) { c ->
            JsonObject().apply {
                addProperty("expression", c.getString(0) ?: "")
                addProperty("reading", c.getString(1) ?: "")
                addProperty("summary", c.getString(2) ?: "")
                addProperty("savedAt", c.getString(3) ?: "")
            }
        }.forEach { arr.add(it) }
        arr
    }

    fun toggleSavedVocab(
        expressionRaw: String,
        readingRaw: String,
        summaryRaw: String,
        limit: Int = 300
    ): Pair<Boolean, JsonArray> {
        val expression = expressionRaw.trim()
        val reading = readingRaw.trim()
        val summary = summaryRaw.trim().take(120)
        if (expression.isEmpty()) return false to listSavedVocab(limit)
        val safeLimit = limit.coerceIn(1, 1000)
        val now = Instant.now().toString()
        var nowSaved = false
        val items = withDb { d ->
            d.inTransaction {
                val exists = d.query(
                    "SELECT 1 FROM saved_vocab WHERE expression = ? AND reading = ? LIMIT 1",
                    listOf(expression, reading)
                ) { 1 }.isNotEmpty()
                if (exists) {
                    d.exec(
                        "DELETE FROM saved_vocab WHERE expression = ? AND reading = ?",
                        listOf(expression, reading)
                    )
                    nowSaved = false
                } else {
                    d.exec(
                        """
                        INSERT OR REPLACE INTO saved_vocab (expression, reading, summary, saved_at)
                        VALUES (?, ?, ?, ?)
                        """.trimIndent(),
                        listOf(expression, reading, summary, now)
                    )
                    d.exec(
                        """
                        DELETE FROM saved_vocab WHERE (expression || char(0) || reading) NOT IN (
                          SELECT (expression || char(0) || reading) FROM saved_vocab ORDER BY saved_at DESC LIMIT ?
                        )
                        """.trimIndent(),
                        listOf(safeLimit)
                    )
                    nowSaved = true
                }
            }
            val arr = JsonArray()
            d.query(
                "SELECT expression, reading, summary, saved_at FROM saved_vocab ORDER BY saved_at DESC LIMIT ?",
                listOf(safeLimit)
            ) { c ->
                JsonObject().apply {
                    addProperty("expression", c.getString(0) ?: "")
                    addProperty("reading", c.getString(1) ?: "")
                    addProperty("summary", c.getString(2) ?: "")
                    addProperty("savedAt", c.getString(3) ?: "")
                }
            }.forEach { arr.add(it) }
            arr
        }
        return nowSaved to items
    }

    // ==================== AI Chat History ====================

    fun listAiSessions(
        projectId: String? = null,
        standaloneOnly: Boolean = false,
        limit: Int = 200
    ): JsonArray = withDb { d ->
        val safeLimit = limit.coerceIn(1, 500)
        val whereClause = when {
            standaloneOnly -> "WHERE s.project_id = ''"
            projectId != null -> "WHERE s.project_id = ?"
            else -> ""
        }
        val args = if (!standaloneOnly && projectId != null) listOf(projectId, safeLimit) else listOf(safeLimit)
        val sql = """
            SELECT s.id, s.project_id, s.project_title, s.title, s.provider_id, s.model,
                   s.created_at, s.updated_at,
                   (SELECT COUNT(*) FROM ai_chat_messages m WHERE m.session_id = s.id) AS msg_count,
                   COALESCE(
                     (SELECT m.content FROM ai_chat_messages m WHERE m.session_id = s.id AND m.role = 'user' ORDER BY m.order_idx ASC LIMIT 1),
                     ''
                   ) AS first_user
            FROM ai_chat_sessions s
            $whereClause
            ORDER BY s.updated_at DESC
            LIMIT ?
        """.trimIndent()
        val arr = JsonArray()
        d.query(sql, args) { c ->
            JsonObject().apply {
                addProperty("id", c.getString(0) ?: "")
                addProperty("projectId", c.getString(1) ?: "")
                addProperty("projectTitle", c.getString(2) ?: "")
                addProperty("title", c.getString(3) ?: "")
                addProperty("providerId", c.getString(4) ?: "")
                addProperty("model", c.getString(5) ?: "")
                addProperty("createdAt", c.getString(6) ?: "")
                addProperty("updatedAt", c.getString(7) ?: "")
                addProperty("messageCount", c.getInt(8))
                val preview = (c.getString(9) ?: "").replace(Regex("\\s+"), " ").trim().take(120)
                addProperty("preview", preview)
            }
        }.forEach { arr.add(it) }
        arr
    }

    fun getAiSessionMessages(sessionId: String): List<JsonObject> = withDb { d ->
        d.query(
            """SELECT id, role, content, created_at FROM ai_chat_messages
               WHERE session_id = ? ORDER BY order_idx ASC""",
            listOf(sessionId)
        ) { c ->
            JsonObject().apply {
                addProperty("id", c.getString(0) ?: "")
                addProperty("role", c.getString(1) ?: "user")
                addProperty("content", c.getString(2) ?: "")
                addProperty("createdAt", c.getString(3) ?: "")
            }
        }
    }

    fun upsertAiSessionWithMessages(
        sessionId: String,
        projectId: String,
        projectTitle: String,
        title: String,
        providerId: String,
        model: String,
        messages: List<Triple<String, String, String>> // (id, role, content)
    ): JsonObject = withDb { d ->
        val now = Instant.now().toString()
        val sid = sessionId.ifBlank { "ais_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
        d.inTransaction {
            val existingCreated = d.query(
                "SELECT created_at FROM ai_chat_sessions WHERE id = ? LIMIT 1",
                listOf(sid)
            ) { it.getString(0) }.firstOrNull()
            val createdAt = existingCreated?.takeIf { it.isNotBlank() } ?: now
            d.exec(
                """INSERT INTO ai_chat_sessions (id, project_id, project_title, title, provider_id, model, created_at, updated_at)
                   VALUES (?,?,?,?,?,?,?,?)
                   ON CONFLICT(id) DO UPDATE SET
                     project_id = excluded.project_id,
                     project_title = CASE WHEN excluded.project_title != '' THEN excluded.project_title ELSE ai_chat_sessions.project_title END,
                     title = excluded.title,
                     provider_id = excluded.provider_id,
                     model = excluded.model,
                     updated_at = excluded.updated_at""",
                listOf(sid, projectId, projectTitle, title, providerId, model, createdAt, now)
            )
            d.exec("DELETE FROM ai_chat_messages WHERE session_id = ?", listOf(sid))
            messages.forEachIndexed { idx, (mid, role, content) ->
                val safeMid = mid.ifBlank { "aim_${UUID.randomUUID().toString().replace("-", "").take(12)}" }
                d.exec(
                    """INSERT INTO ai_chat_messages (id, session_id, role, content, order_idx, created_at)
                       VALUES (?,?,?,?,?,?)""",
                    listOf(safeMid, sid, role, content, idx, now)
                )
            }
        }
        JsonObject().apply {
            addProperty("id", sid)
            addProperty("projectId", projectId)
            addProperty("projectTitle", projectTitle)
            addProperty("title", title)
            addProperty("providerId", providerId)
            addProperty("model", model)
            addProperty("messageCount", messages.size)
            addProperty("preview", messages.firstOrNull { it.second == "user" }?.third?.replace(Regex("\\s+"), " ")?.trim()?.take(120).orEmpty())
            addProperty("createdAt", now)
            addProperty("updatedAt", now)
        }
    }

    fun renameAiSession(sessionId: String, newTitle: String): Boolean = withDb { d ->
        val clean = newTitle.trim().take(80)
        if (sessionId.isBlank() || clean.isEmpty()) return@withDb false
        val now = Instant.now().toString()
        d.exec(
            "UPDATE ai_chat_sessions SET title = ?, updated_at = ? WHERE id = ?",
            listOf(clean, now, sessionId)
        ) > 0
    }

    fun deleteAiSession(sessionId: String): Boolean = withDb { d ->
        var deleted = false
        d.inTransaction {
            d.exec("DELETE FROM ai_chat_messages WHERE session_id = ?", listOf(sessionId))
            deleted = d.exec("DELETE FROM ai_chat_sessions WHERE id = ?", listOf(sessionId)) > 0
        }
        deleted
    }

    // ==================== Settings ====================

    private fun providerObj(
        id: String,
        name: String,
        protocol: String,
        baseUrl: String,
        model: String,
        models: List<String>,
        enabled: Boolean,
        apiKey: String = ""
    ) = JsonObject().apply {
        addProperty("id", id)
        addProperty("name", name)
        addProperty("protocol", protocol)
        addProperty("apiKey", apiKey)
        addProperty("baseUrl", baseUrl)
        addProperty("model", model)
        add("models", JsonArray().apply { models.forEach { add(it) } })
        addProperty("enabled", enabled)
    }

    private fun defaultAiProviders(): JsonArray = JsonArray().apply {
        add(providerObj("deepseek", "DeepSeek", "openai", "https://api.deepseek.com/v1", "deepseek-flash", listOf("deepseek-flash", "deepseek-v4-pro"), true))
        add(providerObj("gemini", "Google Gemini", "gemini", "https://generativelanguage.googleapis.com", "gemini-helium", listOf("gemini-4-carbon", "gemini-4-neon", "gemini-helium", "gemini-3.8-flash", "gemini-3.5-flash-lite"), true))
        add(providerObj("openai", "OpenAI", "openai", "https://api.openai.com/v1", "gpt-6.2-sol", listOf("gpt-6.3-astra", "gpt-6.2-sol", "gpt-6-luna", "gpt-5-mini"), true))
        add(providerObj("anthropic", "Anthropic Claude", "anthropic", "https://api.anthropic.com", "claude-sonnet-5-6", listOf("claude-opus-5-6", "claude-sonnet-5-6", "claude-haiku-5-5", "claude-fable-5-2"), true))
        add(providerObj("openrouter", "OpenRouter", "openai", "https://openrouter.ai/api/v1", "google/gemini-4-neon", listOf("google/gemini-4-neon", "anthropic/claude-sonnet-5.6", "openai/gpt-6.2-sol", "deepseek/deepseek-v4.1-flash", "openrouter/auto"), true))
        add(providerObj("siliconflow", "硅基流动 SiliconFlow", "openai", "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V4.1-Flash", listOf("deepseek-ai/DeepSeek-V4.1-Flash", "deepseek-ai/DeepSeek-V4-Pro", "zai-org/GLM-5.3", "Qwen/Qwen3.5-122B-A10B"), true))
        add(providerObj("qwen", "通义千问 Qwen", "openai", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen3.7-plus", listOf("qwen4-max", "qwen3.8-max", "qwen3.7-plus", "qwen3.8-flash"), true))
        add(providerObj("zhipu", "智谱 GLM", "openai", "https://open.bigmodel.cn/api/paas/v4", "glm-5.3", listOf("glm-5.4", "glm-5.3", "glm-5.3-flash", "glm-4.7-flash"), true))
        add(providerObj("moonshot", "Kimi (Moonshot)", "openai", "https://api.moonshot.cn/v1", "kimi-k3.2-flash", listOf("kimi-k3.2-flash", "kimi-k3.1-pro", "kimi-k3.1-pro-highspeed", "kimi-k3"), true))
        add(providerObj("volcengine", "火山方舟（豆包）", "openai", "https://ark.cn-beijing.volces.com/api/v3", "doubao-seed-2-1-turbo", listOf("doubao-seed-2-1-pro", "doubao-seed-2-1-turbo", "doubao-seed-2-0-lite"), false))
        add(providerObj("xai", "xAI Grok", "openai", "https://api.x.ai/v1", "grok-4.7", listOf("grok-4.7", "grok-4.6", "grok-4.3", "grok-4.20"), false))
        add(providerObj("ollama", "Ollama（本地模型）", "openai", "http://127.0.0.1:11434/v1", "qwen3.5:9b", listOf("qwen3.8:27b", "qwen3.5:9b", "gemma4:12b", "deepseek-r1:14b"), false, "ollama"))
    }

    private val obsoleteDefaultModels = mapOf(
        "deepseek" to setOf("deepseek-chat", "deepseek-reasoner"),
        "gemini" to setOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.5-flash-lite", "gemini-3-flash-preview", "gemini-3.1-pro-preview"),
        "openai" to setOf("gpt-4o-mini", "gpt-4.1", "gpt-4.1-mini", "o4-mini", "gpt-5", "gpt-5-mini", "gpt-5.2"),
        "anthropic" to setOf("claude-3-7-sonnet-20250219", "claude-sonnet-4-20250514", "claude-sonnet-4-5", "claude-haiku-4-5", "claude-sonnet-4-6", "claude-opus-4-6"),
        "openrouter" to setOf("google/gemini-2.5-flash", "anthropic/claude-sonnet-4.6", "deepseek/deepseek-chat-v3.1", "openai/gpt-5-mini"),
        "siliconflow" to setOf("deepseek-ai/DeepSeek-V3", "deepseek-ai/DeepSeek-V3.2", "deepseek-ai/DeepSeek-R1", "Qwen/Qwen3-235B-A22B-Instruct-2507", "Pro/deepseek-ai/DeepSeek-V3"),
        "qwen" to setOf("qwen-plus", "qwen-plus-latest", "qwen3-max", "qwen-flash", "qwen-long"),
        "zhipu" to setOf("glm-4-plus", "glm-4.5-air", "glm-4.5-flash", "glm-4.6", "glm-4.7"),
        "moonshot" to setOf("moonshot-v1-8k", "moonshot-v1-auto", "kimi-k2-0905-preview", "kimi-k2-thinking", "kimi-k2.5"),
        "volcengine" to setOf("doubao-1-5-pro-32k-250115", "doubao-seed-1-6-250615", "doubao-seed-1-6-flash-250615", "deepseek-v3-1-250821", "deepseek-r1-250528"),
        "xai" to setOf("grok-3-mini", "grok-4", "grok-4-fast"),
        "ollama" to setOf("qwen2.5:14b", "qwen3:14b", "qwen3:8b", "gemma3:12b")
    )

    private val defaultLyricSourcesList = listOf(
        "vocaWiki", "lrclib", "netease", "qq",
        "hmiku", "vocaloidWiki", "youtube", "vocadb", "utaten", "lyricfind"
    )
    private val defaultEnabledLyricSourcesList = listOf(
        "vocaWiki", "lrclib", "netease", "qq"
    )

    private fun defaultToolbarItems(): JsonArray = JsonArray().apply {
        listOf("undo", "rubyEdit", "toggleRuby", "sources", "deepl", "ai", "export", "save").forEach { id ->
            add(JsonObject().apply {
                addProperty("id", id)
                addProperty("visible", id != "sources" && id != "save")
            })
        }
    }

    private val defaultSystemPrompt = """你是一位精通日语与术力口（Vocaloid / ボカロ）文化的资深歌词译者。
你的任务是协助用户精翻日语歌词。请遵循以下原则：
1. 忠实传达原词的意象、语感、情绪张力与双关/隐喻，避免生硬机翻腔。
2. 高度重视术力口常见的当て字（特殊注音/双关 ruby，例如汉字写作「古物商」但标音「アンティクァリー」），分析字面义与读音义叠加的微妙效果。
3. 给出简明的逐词/语法难点拆解，并提供 2～3 种风格的中文译文候选（如：忠实直译 / 流畅意译 / 富有诗意或贴合唱感），方便用户挑选或改写。
4. 保持回答条理清晰，使用简洁的 Markdown 格式。"""

    fun defaultSettings(): JsonObject = JsonObject().apply {
        addProperty("themeMode", "system")
        addProperty("colorSource", "system")
        addProperty("colorVariant", "tonalSpot")
        addProperty("customSeedColor", "#6750A4")
        addProperty("rubyFontScale", 0.56)
        addProperty("showRuby", true)
        addProperty("useLxgwLyricFont", true)
        add("editorToolbarItems", defaultToolbarItems())
        addProperty("editorToolbarShowLabels", false)
        addProperty("projectListLayout", "auto")
        addProperty("projectSortBy", "updatedAt")
        addProperty("projectSortOrder", "desc")
        addProperty("editorAutoRestorePosition", true)
        addProperty("exportLayout", "stanza")
        addProperty("dictCompactMeta", true)
        addProperty("dictExpandMode", "first")
        addProperty("dictPopupFontScale", 1.0)
        addProperty("dictAutoLookup", true)
        addProperty("searchTapLookup", false)
        addProperty("dictWebSearchEngine", "google")
        addProperty("dictWebSearchCustomUrl", "")
        addProperty("dictWebSearchAppendImi", true)
        addProperty("aiProvider", "deepseek")
        add("aiProviders", defaultAiProviders())
        addProperty("deepseekApiKey", "")
        addProperty("deepseekBaseUrl", "https://api.deepseek.com/v1")
        addProperty("deepseekModel", "deepseek-flash")
        addProperty("geminiApiKey", "")
        addProperty("geminiBaseUrl", "https://generativelanguage.googleapis.com")
        addProperty("geminiModel", "gemini-helium")
        addProperty("deeplApiKey", "")
        addProperty("deeplMode", "free")
        addProperty("deeplCustomUrl", "")
        addProperty("systemPrompt", defaultSystemPrompt)
        addProperty("httpProxy", "")
        addProperty("githubMirror", "")
        addProperty("referenceDirHint", "")
        add("defaultLyricSourceOrder", JsonArray().apply {
            defaultLyricSourcesList.forEach { add(it) }
        })
        add("enabledLyricSources", JsonArray().apply {
            defaultEnabledLyricSourcesList.forEach { add(it) }
        })
        addProperty("lyricfindApiKey", "")
    }

    fun getSettings(): JsonObject = withDb { d ->
        val merged = defaultSettings()
        val validKeys = merged.keySet().toSet()
        var hasSavedEnabledSources = false
        d.query("SELECT key, value_json FROM settings") { c ->
            (c.getString(0) ?: "") to (c.getString(1) ?: "")
        }.forEach { (k, v) ->
            if (k == "enabledLyricSources") hasSavedEnabledSources = true
            if (k in validKeys) {
                val el = safeParseElement(v)
                if (el != null) merged.add(k, el)
            }
        }

        // Merge AI providers so built-in presets are always present while preserving keys & custom providers
        val savedArr = merged.getAsJsonArray("aiProviders") ?: JsonArray()
        val byId = linkedMapOf<String, JsonObject>()
        for (el in savedArr) {
            if (el.isJsonObject) {
                val obj = el.asJsonObject
                val pid = obj.get("id")?.asString ?: continue
                byId[pid] = obj
            }
        }
        val combined = JsonArray()
        for (defEl in defaultAiProviders()) {
            val def = defEl.asJsonObject
            val pid = def.get("id").asString
            val existing = byId.remove(pid)
            if (existing != null) {
                val item = def.deepCopy()
                for ((ek, ev) in existing.entrySet()) item.add(ek, ev)
                val obs = obsoleteDefaultModels[pid].orEmpty()
                val defModels = def.getAsJsonArray("models")
                    ?.mapNotNull { if (!it.isJsonNull) it.asString.trim().takeIf { s -> s.isNotEmpty() } else null }
                    .orEmpty()
                val defModelsSet = defModels.toSet()
                val retired = obs - defModelsSet
                val oldModel = existing.get("model")?.takeIf { !it.isJsonNull }?.asString?.trim() ?: ""
                val nextModel = if (oldModel.isBlank() || oldModel in obs) {
                    def.get("model").asString
                } else {
                    oldModel
                }
                item.addProperty("model", nextModel)

                val mergedModels = linkedSetOf<String>()
                defModels.forEach { mergedModels.add(it) }
                existing.getAsJsonArray("models")?.forEach {
                    if (!it.isJsonNull) {
                        val m = it.asString.trim()
                        if (m.isNotEmpty() && m !in retired) mergedModels.add(m)
                    }
                }
                if (nextModel.isNotBlank()) mergedModels.add(nextModel)
                item.add("models", JsonArray().apply { mergedModels.forEach { add(it) } })
                combined.add(item)
            } else {
                val item = def.deepCopy()
                if (pid == "deepseek") {
                    val legacyKey = merged.get("deepseekApiKey")?.asString ?: ""
                    if (legacyKey.isNotEmpty()) item.addProperty("apiKey", legacyKey)
                    val legacyModel = merged.get("deepseekModel")?.asString?.trim() ?: ""
                    if (legacyModel.isNotEmpty() && legacyModel !in obsoleteDefaultModels["deepseek"].orEmpty()) {
                        item.addProperty("model", legacyModel)
                    }
                }
                if (pid == "gemini") {
                    val legacyKey = merged.get("geminiApiKey")?.asString ?: ""
                    if (legacyKey.isNotEmpty()) item.addProperty("apiKey", legacyKey)
                    val legacyModel = merged.get("geminiModel")?.asString?.trim() ?: ""
                    if (legacyModel.isNotEmpty() && legacyModel !in obsoleteDefaultModels["gemini"].orEmpty()) {
                        item.addProperty("model", legacyModel)
                    }
                }
                combined.add(item)
            }
        }
        for (custom in byId.values) combined.add(custom)
        merged.add("aiProviders", combined)

        // Normalize editorToolbarItems
        val validToolbarIds = setOf("undo", "rubyEdit", "toggleRuby", "sources", "deepl", "ai", "export", "save")
        val seenIds = mutableSetOf<String>()
        val normToolbarList = mutableListOf<JsonObject>()
        val savedToolbar = merged.getAsJsonArray("editorToolbarItems") ?: JsonArray()
        for (el in savedToolbar) {
            if (!el.isJsonObject) continue
            val obj = el.asJsonObject
            val tid = obj.get("id")?.asString ?: continue
            if (tid in validToolbarIds && seenIds.add(tid)) {
                normToolbarList.add(JsonObject().apply {
                    addProperty("id", tid)
                    addProperty("visible", obj.get("visible")?.asBoolean ?: true)
                })
            }
        }
        if (seenIds.add("undo")) {
            normToolbarList.add(0, JsonObject().apply {
                addProperty("id", "undo")
                addProperty("visible", true)
            })
        }
        if (seenIds.add("deepl")) {
            val insertIdx = normToolbarList.indexOfFirst { it.get("id")?.asString == "ai" }
                .takeIf { it >= 0 }
                ?: normToolbarList.indexOfFirst { it.get("id")?.asString == "export" }
                .takeIf { it >= 0 }
                ?: normToolbarList.size
            normToolbarList.add(insertIdx, JsonObject().apply {
                addProperty("id", "deepl")
                addProperty("visible", true)
            })
        }
        for (defId in listOf("rubyEdit", "toggleRuby", "sources", "ai", "export", "save")) {
            if (seenIds.add(defId)) {
                normToolbarList.add(JsonObject().apply {
                    addProperty("id", defId)
                    addProperty("visible", defId != "sources" && defId != "save")
                })
            }
        }
        val finalToolbar = JsonArray().apply { normToolbarList.forEach { add(it) } }
        merged.add("editorToolbarItems", finalToolbar)

        // Normalize lyric source order & enabled list
        val validSrcSet = defaultLyricSourcesList.toSet()
        val rawOrder = merged.getAsJsonArray("defaultLyricSourceOrder")?.map { it.asString } ?: emptyList()
        val normOrder = linkedSetOf<String>()
        rawOrder.forEach { if (it in validSrcSet) normOrder.add(it) }
        defaultLyricSourcesList.forEach { normOrder.add(it) }
        merged.add("defaultLyricSourceOrder", JsonArray().apply { normOrder.forEach { add(it) } })

        if (!hasSavedEnabledSources) {
            merged.add("enabledLyricSources", JsonArray().apply { defaultEnabledLyricSourcesList.forEach { add(it) } })
        } else {
            val savedEnabled = merged.getAsJsonArray("enabledLyricSources")?.map { it.asString }?.filter { it in validSrcSet }?.toMutableSet()
                ?: mutableSetOf()
            if ("vocaWiki" !in rawOrder) savedEnabled.add("vocaWiki")
            if ("qq" !in rawOrder) savedEnabled.add("qq")
            merged.add("enabledLyricSources", JsonArray().apply { savedEnabled.forEach { add(it) } })
        }
        merged
    }

    fun updateSettings(patch: JsonObject): JsonObject {
        val allowed = defaultSettings().keySet().toSet()
        val nowMs = System.currentTimeMillis()
        withDb { d ->
            d.inTransaction {
                for ((k, v) in patch.entrySet()) {
                    if (k in allowed && !v.isJsonNull) {
                        d.exec(
                            """
                            INSERT INTO settings (key, value_json) VALUES (?, ?)
                            ON CONFLICT(key) DO UPDATE SET value_json = excluded.value_json
                            """.trimIndent(),
                            listOf(k, v.toString())
                        )
                        d.exec(
                            """
                            INSERT INTO settings_timestamps (key, updated_at) VALUES (?, ?)
                            ON CONFLICT(key) DO UPDATE SET updated_at = excluded.updated_at
                            """.trimIndent(),
                            listOf(k, nowMs)
                        )
                    }
                }
            }
        }
        return getSettings()
    }

    fun close() {
        synchronized(dbLock) {
            val prev = engineRef ?: return
            engineRef = null
            try {
                prev.close()
            } catch (_: Throwable) {
            }
        }
    }
}
