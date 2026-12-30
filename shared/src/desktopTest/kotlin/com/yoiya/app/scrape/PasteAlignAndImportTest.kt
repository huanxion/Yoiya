package com.yoiya.app.scrape

import com.yoiya.app.data.LocalDb
import com.yoiya.app.model.LyricLine
import com.yoiya.app.model.RubySegment
import com.yoiya.ui.components.editor.alignPastedTranslations
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PasteAlignAndImportTest {

    @Test
    fun testAlignPastedTranslationsOptions() {
        val lines = listOf(
            LyricLine("l1", listOf(RubySegment("君がいた")), ""),
            LyricLine("l2", listOf(RubySegment("雨の夜")), ""),
            LyricLine("l3", listOf(RubySegment("さよなら")), "")
        )

        // Exact with blank lines ignored
        val p1 = alignPastedTranslations(
            rawText = "你曾在那里\n\n下雨的夜晚\n再见\n",
            targetLines = lines,
            ignoreBlankLines = true,
            filterJapaneseLines = false
        )
        assertEquals(3, p1.matchedCount)
        assertEquals(0, p1.extraLineCount)
        assertEquals("你曾在那里", p1.rows[0].candidateTranslation)
        assertEquals("下雨的夜晚", p1.rows[1].candidateTranslation)
        assertEquals("再见", p1.rows[2].candidateTranslation)

        // Blank lines kept as placeholders
        val p2 = alignPastedTranslations(
            rawText = "你曾在那里\n\n再见",
            targetLines = lines,
            ignoreBlankLines = false,
            filterJapaneseLines = false
        )
        assertEquals(3, p2.matchedCount)
        assertEquals("", p2.rows[1].candidateTranslation)
        assertEquals("再见", p2.rows[2].candidateTranslation)

        // Mixed Japanese lines filtered out
        val mixedRaw = "君がいた\n你曾在那里\n雨の夜\n下雨的夜晚\nさよなら\n再见\n多余的一行"
        val pHint = alignPastedTranslations(mixedRaw, lines, ignoreBlankLines = true, filterJapaneseLines = false)
        assertTrue(pHint.suggestsJapaneseFilter)

        val pFiltered = alignPastedTranslations(mixedRaw, lines, ignoreBlankLines = true, filterJapaneseLines = true)
        assertEquals(3, pFiltered.matchedCount)
        assertEquals(1, pFiltered.extraLineCount)
        assertEquals("你曾在那里", pFiltered.rows[0].candidateTranslation)
        assertEquals("下雨的夜晚", pFiltered.rows[1].candidateTranslation)
        assertEquals("再见", pFiltered.rows[2].candidateTranslation)
    }

    @Test
    fun testParseImportedLyricsLayoutsAndTargetKind() {
        val tmpDir = Files.createTempDirectory("yoiya-import-test").toFile()
        val db = LocalDb(tmpDir)
        try {
            val scraper = LyricsScraperService(db)

            // 1. Interleaved JP/ZH into project
            val interleaved = """
                夜の歌
                夜之歌

                空を見上げて
                仰望天空
                君を思い出す
                想起你
            """.trimIndent()
            val proj = scraper.parseImportedLyricsText(
                content = interleaved,
                targetKind = "project",
                annotateRuby = false
            )
            assertEquals("project", proj.get("kind").asString)
            assertTrue(proj.get("id").asString.startsWith("project_"))
            assertEquals("夜の歌", proj.get("title").asString)
            assertEquals("夜之歌", proj.get("translatedTitle").asString)
            assertEquals(0, proj.getAsJsonArray("tags").size())
            val firstLines = proj.getAsJsonArray("blocks").get(0).asJsonObject
                .getAsJsonObject("stanza").getAsJsonArray("lines")
            assertEquals(2, firstLines.size())
            assertEquals("仰望天空", firstLines.get(0).asJsonObject.get("translation").asString)
            assertEquals("想起你", firstLines.get(1).asJsonObject.get("translation").asString)

            // 2. Stanza-paired JP/ZH into reference
            val stanzaPaired = """
                千本桜
                千本樱

                大胆不敵にハイカラ革命
                磊落不羁的摩登革命

                大胆无敌的时髦革命
                这句是第二行译文
            """.trimIndent()
            val ref = scraper.parseImportedLyricsText(
                content = stanzaPaired,
                filename = "test.txt",
                targetKind = "reference",
                annotateRuby = false
            )
            assertEquals("reference", ref.get("kind").asString)
            assertTrue(ref.get("id").asString.startsWith("reference_"))
            assertFalse(ref.getAsJsonArray("tags").size() == 0)

            // 3. Pure Japanese with title override
            val pureJp = """
                朝が来る前に
                僕らは走り出す
            """.trimIndent()
            val pure = scraper.parseImportedLyricsText(
                content = pureJp,
                targetKind = "project",
                titleOverride = "夜明け",
                annotateRuby = false
            )
            assertEquals("夜明け", pure.get("title").asString)
            val pureLines = pure.getAsJsonArray("blocks").get(0).asJsonObject
                .getAsJsonObject("stanza").getAsJsonArray("lines")
            assertEquals(2, pureLines.size())
            assertEquals("", pureLines.get(0).asJsonObject.get("translation").asString)
        } finally {
            db.close()
            tmpDir.deleteRecursively()
        }
    }
}
