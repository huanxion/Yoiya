package com.yoiya.app.backup

import com.google.gson.JsonParser

enum class BackupTableFate {
    FOLLOWS_CATEGORIES,
    ROW_LEVEL,
    DEVICE_LOCAL,
    ALWAYS_STRIPPED
}

data class BackupTableRule(
    val fate: BackupTableFate,
    val categories: Set<BackupCategory> = emptySet(),
    val handler: String = ""
)

object BackupTableRules {
    /**
     * Single source of truth for EVERY table in LocalDb.kt.
     * Guarded by BackupTableRulesGuardTest so new tables cannot be forgotten.
     */
    val TABLE_RULES: Map<String, BackupTableRule> = linkedMapOf(
        "projects" to BackupTableRule(BackupTableFate.ROW_LEVEL, handler = "filterProjects"),
        "dictionaries" to BackupTableRule(BackupTableFate.ROW_LEVEL, handler = "filterDictionaries"),
        "dict_terms" to BackupTableRule(BackupTableFate.ALWAYS_STRIPPED),
        "dict_meta" to BackupTableRule(BackupTableFate.ALWAYS_STRIPPED),
        "dict_kanji" to BackupTableRule(BackupTableFate.ALWAYS_STRIPPED),
        "settings" to BackupTableRule(BackupTableFate.ROW_LEVEL, handler = "filterAndRedactSettings"),
        "settings_timestamps" to BackupTableRule(BackupTableFate.FOLLOWS_CATEGORIES, setOf(BackupCategory.SETTINGS)),
        "dict_history" to BackupTableRule(BackupTableFate.FOLLOWS_CATEGORIES, setOf(BackupCategory.VOCAB_PROGRESS)),
        "saved_vocab" to BackupTableRule(BackupTableFate.FOLLOWS_CATEGORIES, setOf(BackupCategory.VOCAB_PROGRESS)),
        "editor_positions" to BackupTableRule(BackupTableFate.ROW_LEVEL, handler = "filterEditorPositions"),
        "ai_chat_sessions" to BackupTableRule(BackupTableFate.FOLLOWS_CATEGORIES, setOf(BackupCategory.VOCAB_PROGRESS)),
        "ai_chat_messages" to BackupTableRule(BackupTableFate.FOLLOWS_CATEGORIES, setOf(BackupCategory.VOCAB_PROGRESS)),
        "device_kv" to BackupTableRule(BackupTableFate.DEVICE_LOCAL),
        "sync_project_baselines" to BackupTableRule(BackupTableFate.DEVICE_LOCAL),
        "content_hash_cache" to BackupTableRule(BackupTableFate.DEVICE_LOCAL),
        "sync_tombstones" to BackupTableRule(BackupTableFate.ALWAYS_STRIPPED)
    )

    val SENSITIVE_SETTINGS_KEYS: Set<String> = setOf(
        "deepseekApiKey",
        "geminiApiKey",
        "deeplApiKey",
        "lyricfindApiKey",
        "httpProxy"
    )

    val DEVICE_LOCAL_SETTINGS_KEYS: Set<String> = setOf(
        "referenceDirHint"
    )

    fun redactAiProvidersJson(rawJson: String): String {
        return try {
            val el = JsonParser.parseString(rawJson)
            if (!el.isJsonArray) return rawJson
            val arr = el.asJsonArray
            for (item in arr) {
                if (item.isJsonObject) {
                    item.asJsonObject.addProperty("apiKey", "")
                }
            }
            arr.toString()
        } catch (_: Throwable) {
            rawJson
        }
    }

    fun isSensitiveKey(key: String): Boolean = key in SENSITIVE_SETTINGS_KEYS

    fun isDeviceLocalSettingsKey(key: String): Boolean = key in DEVICE_LOCAL_SETTINGS_KEYS
}
