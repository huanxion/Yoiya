package com.yoiya.ui

import androidx.compose.ui.unit.dp
import com.yoiya.app.ai.AiTranslateService
import com.yoiya.app.data.LocalDb
import com.yoiya.app.dict.DictionaryService
import com.yoiya.app.dict.FushiBlobReader
import com.yoiya.app.model.AiChatMessage
import com.yoiya.app.model.LyricSearchHit
import com.yoiya.app.repo.YoiyaRepository
import com.yoiya.app.scrape.LyricsScraperService
import com.yoiya.ui.components.search.SearchScreenState
import com.yoiya.ui.state.AppStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchAndAiHistoryStateTest {

    private fun withStore(block: suspend (AppStore, SearchScreenState, LocalDb) -> Unit) {
        val tmpDir = Files.createTempDirectory("yoiya-search-ai-test").toFile()
        val db = LocalDb(tmpDir)
        val blobReader = FushiBlobReader(db.fushiDictsDir, db.dictsDir)
        val dictService = DictionaryService(db, blobReader)
        val scraper = LyricsScraperService(db)
        val ai = AiTranslateService()
        val repo = YoiyaRepository(
            localDb = db,
            blobReader = blobReader,
            dictService = dictService,
            scraper = scraper,
            ai = ai,
            runtimeLabel = "Test"
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = AppStore(repo, scope)
        val state = SearchScreenState(store, scope)
        try {
            runBlocking {
                block(store, state, db)
            }
        } finally {
            state.dispose()
            scope.cancel()
            dictService.dictPool.closeAll()
            blobReader.closeAll()
            db.close()
            tmpDir.deleteRecursively()
        }
    }

    private fun sampleHit(projectId: String, title: String, jp: String = "光る言葉"): LyricSearchHit =
        LyricSearchHit(
            projectId = projectId,
            kind = "project",
            title = title,
            translatedTitle = "",
            artist = "Artist",
            coverUrl = "",
            blockId = "b1",
            stanzaId = "s1",
            lineId = "l1",
            lineIndex = 0,
            jpText = jp,
            segments = emptyList(),
            translation = "闪耀的话语"
        )

    @Test
    fun testResolvedDesktopToolWidthMatchesDictionary() {
        withStore { _, state, _ ->
            assertEquals(348.dp, state.resolvedDesktopToolWidth(totalWidth = 1200.dp, availableContentWidth = 1138.dp))
            assertEquals(324.dp, state.resolvedDesktopToolWidth(totalWidth = 1000.dp, availableContentWidth = 938.dp))

            state.desktopToolWidthOverrideDp = 250f
            assertEquals(280.dp, state.resolvedDesktopToolWidth(totalWidth = 1200.dp, availableContentWidth = 1138.dp))

            state.desktopToolWidthOverrideDp = 460f
            assertEquals(460.dp, state.resolvedDesktopToolWidth(totalWidth = 1200.dp, availableContentWidth = 1138.dp))
        }
    }

    @Test
    fun testHandoffHitToAiSongAttribution() {
        withStore { _, state, _ ->
            // Empty chat + hit from proj_a binds in place
            state.handoffHitToAi(sampleHit("proj_a", "Song A"), isSinglePane = false)
            assertEquals("proj_a", state.aiSessionProjectId)
            assertEquals("Song A", state.aiSessionProjectTitle)

            // Same song with existing messages keeps messages & binding
            state.aiMessages.add(AiChatMessage("m1", "user", "第一问"))
            state.aiSessionId = "ais_a"
            state.handoffHitToAi(sampleHit("proj_a", "Song A", "別の歌詞"), isSinglePane = false)
            assertEquals(1, state.aiMessages.size)
            assertEquals("ais_a", state.aiSessionId)
            assertEquals("proj_a", state.aiSessionProjectId)

            // Different song with existing messages starts a fresh session bound to proj_b
            state.handoffHitToAi(sampleHit("proj_b", "Song B", "新しい歌"), isSinglePane = false)
            assertTrue(state.aiMessages.isEmpty())
            assertNull(state.aiSessionId)
            assertEquals("proj_b", state.aiSessionProjectId)
            assertEquals("Song B", state.aiSessionProjectTitle)

            // Word lookup originated from proj_b preserves binding and clears pending lookup project
            state.dictLookupProjectId = "proj_b"
            state.dictLookupProjectTitle = "Song B"
            state.handoffWordToAi("言葉", isSinglePane = false)
            assertEquals("proj_b", state.aiSessionProjectId)
            assertEquals("Song B", state.aiSessionProjectTitle)
            assertEquals("", state.dictLookupProjectId)
            assertEquals("", state.dictLookupProjectTitle)
            assertTrue(state.aiInput.contains("Song B"))
        }
    }

    @Test
    fun testAppStoreAiHistorySingleSourceOfTruth() {
        withStore { store, state, _ ->
            val v0 = store.aiHistoryVersion
            val saved = store.saveAiSession(
                sessionId = "ais_sync_1",
                projectId = "proj_x",
                projectTitle = "Song X",
                title = "原标题",
                providerId = "deepseek",
                model = "deepseek-flash",
                messages = listOf(AiChatMessage("m1", "user", "你好"))
            )
            assertTrue(saved != null)
            assertTrue(store.aiHistoryVersion > v0)
            assertEquals(1, store.aiHistorySessions.size)
            assertEquals("原标题", state.aiHistorySessions.first().title)

            state.aiSessionId = "ais_sync_1"
            state.aiSessionTitle = "原标题"
            state.aiMessages.add(AiChatMessage("m1", "user", "你好"))

            // Rename updates AppStore and syncs open session title
            assertTrue(store.renameAiSession("ais_sync_1", "新标题"))
            assertEquals("新标题", store.aiHistorySessions.first().title)
            state.syncActiveSessionWithStore()
            assertEquals("新标题", state.aiSessionTitle)
            assertEquals("proj_x", state.aiSessionProjectId)

            // Delete removes from AppStore and clears deleted open session
            assertTrue(store.deleteAiSession("ais_sync_1"))
            assertTrue(store.aiHistorySessions.isEmpty())
            state.syncActiveSessionWithStore()
            assertNull(state.aiSessionId)
            assertEquals("", state.aiSessionTitle)
            assertEquals("", state.aiSessionProjectId)
            assertTrue(state.aiMessages.isEmpty())
        }
    }
}
