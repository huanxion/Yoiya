package com.yoiya.app.backup

import com.yoiya.app.data.LocalDb
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackupTableRulesGuardTest {

    @Test
    fun testEveryLocalDbTableIsRegisteredInBackupTableRules() {
        val tmpDir = Files.createTempDirectory("yoiya-rules-guard").toFile()
        val db = LocalDb(tmpDir)
        try {
            val actualTables = db.withDb { d ->
                d.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name") {
                    it.getString(0) ?: ""
                }.filter { it.isNotBlank() }.toSet()
            }
            val registeredTables = BackupTableRules.TABLE_RULES.keys

            val missing = actualTables - registeredTables
            val phantom = registeredTables - actualTables

            assertTrue(
                missing.isEmpty(),
                "以下 LocalDb 表未在 BackupTableRules.TABLE_RULES 中登记，请显式指定备份去向：$missing"
            )
            assertTrue(
                phantom.isEmpty(),
                "以下 BackupTableRules.TABLE_RULES 登记的表在 LocalDb schema 中不存在：$phantom"
            )
            assertEquals(actualTables, registeredTables)
        } finally {
            db.close()
            tmpDir.deleteRecursively()
        }
    }
}
