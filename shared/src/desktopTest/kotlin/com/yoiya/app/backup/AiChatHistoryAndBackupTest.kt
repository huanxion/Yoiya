package com.yoiya.app.backup

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictDatabasePool
import com.yoiya.app.dict.FushiBlobReader
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AiChatHistoryAndBackupTest {

    private fun seedProject(db: LocalDb, id: String, title: String) {
        db.saveProject(JsonObject().apply {
            addProperty("id", id)
            addProperty("kind", "project")
            addProperty("title", title)
            add("blocks", JsonArray())
        })
    }

    @Test
    fun testAiSessionCrudCascadeAndBackupRoundTrip() {
        val dirA = Files.createTempDirectory("yoiya-ai-a").toFile()
        val dirB = Files.createTempDirectory("yoiya-ai-b").toFile()
        val dirC = Files.createTempDirectory("yoiya-ai-c").toFile()
        val backupZip = Files.createTempFile("yoiya-ai-bk", ".zip").toFile()

        val dbA = LocalDb(dirA)
        val dbB = LocalDb(dirB)
        val dbC = LocalDb(dirC)
        try {
            seedProject(dbA, "proj_1", "1000年生きてる")
            seedProject(dbA, "proj_2", "消失")

            // Save 2 sessions under proj_1 and 1 standalone session
            dbA.upsertAiSessionWithMessages(
                sessionId = "s_song1_a",
                projectId = "proj_1",
                projectTitle = "1000年生きてる",
                title = "副歌意象解析",
                providerId = "deepseek",
                model = "deepseek-chat",
                messages = listOf(
                    Triple("m1", "user", "请解析副歌"),
                    Triple("m2", "assistant", "副歌表达了超越时间的存在感。")
                )
            )
            dbA.upsertAiSessionWithMessages(
                sessionId = "s_song1_b",
                projectId = "proj_1",
                projectTitle = "1000年生きてる",
                title = "当て字讨论",
                providerId = "gemini",
                model = "gemini-2.5-flash",
                messages = listOf(
                    Triple("m3", "user", "这里有特殊读音吗")
                )
            )
            dbA.upsertAiSessionWithMessages(
                sessionId = "s_standalone",
                projectId = "",
                projectTitle = "",
                title = "独立语法提问",
                providerId = "deepseek",
                model = "deepseek-chat",
                messages = listOf(
                    Triple("m4", "user", "〜てしまう和〜ちゃう区别")
                )
            )
            dbA.upsertAiSessionWithMessages(
                sessionId = "s_song2",
                projectId = "proj_2",
                projectTitle = "消失",
                title = "语速吐槽",
                providerId = "deepseek",
                model = "deepseek-chat",
                messages = listOf(Triple("m5", "user", "这段怎么翻"))
            )

            assertEquals(2, dbA.listAiSessions(projectId = "proj_1").size())
            assertEquals(1, dbA.listAiSessions(standaloneOnly = true).size())
            assertEquals(4, dbA.listAiSessions().size())
            assertEquals(2, dbA.getAiSessionMessages("s_song1_a").size)

            // Rename session and reject blank title
            assertTrue(dbA.renameAiSession("s_song1_a", "副歌意象深度解析"))
            assertTrue(!dbA.renameAiSession("s_song1_a", "   "))
            val renamedList = dbA.listAiSessions(projectId = "proj_1")
            val renamedEntry = renamedList
                .map { it.asJsonObject }
                .firstOrNull { it.get("id")?.asString == "s_song1_a" }
            assertEquals("副歌意象深度解析", renamedEntry?.get("title")?.asString)

            // Deleting proj_2 cascades to its AI sessions
            assertTrue(dbA.deleteProject("proj_2"))
            assertEquals(0, dbA.listAiSessions(projectId = "proj_2").size())
            assertEquals(3, dbA.listAiSessions().size())

            // Export backup and verify overwrite restore
            val poolA = DictDatabasePool(dbA.dictsDir)
            val blobA = FushiBlobReader(dbA.fushiDictsDir)
            BackupExportService.exportBackup(dbA, poolA, blobA, backupZip)

            val poolB = DictDatabasePool(dbB.dictsDir)
            val blobB = FushiBlobReader(dbB.fushiDictsDir)
            BackupRestoreService.restoreOverwrite(dbB, poolB, blobB, backupZip)
            assertEquals(3, dbB.listAiSessions().size())
            assertEquals(2, dbB.getAiSessionMessages("s_song1_a").size)
            val restoredEntry = dbB.listAiSessions(projectId = "proj_1")
                .map { it.asJsonObject }
                .firstOrNull { it.get("id")?.asString == "s_song1_a" }
            assertEquals("副歌意象深度解析", restoredEntry?.get("title")?.asString)

            // Merge restore into fresh DB with proj_1 present
            seedProject(dbC, "proj_1", "1000年生きてる")
            val poolC = DictDatabasePool(dbC.dictsDir)
            val blobC = FushiBlobReader(dbC.fushiDictsDir)
            BackupRestoreService.restoreMerge(
                localDb = dbC,
                dictPool = poolC,
                blobReader = blobC,
                zipFile = backupZip,
                categories = setOf(BackupCategory.PROJECTS, BackupCategory.VOCAB_PROGRESS)
            )
            assertEquals(3, dbC.listAiSessions().size())
            assertEquals(2, dbC.listAiSessions(projectId = "proj_1").size())
            assertEquals(1, dbC.listAiSessions(standaloneOnly = true).size())
            assertEquals(2, dbC.getAiSessionMessages("s_song1_a").size)
        } finally {
            dbA.close()
            dbB.close()
            dbC.close()
            dirA.deleteRecursively()
            dirB.deleteRecursively()
            dirC.deleteRecursively()
            backupZip.delete()
        }
    }
}
