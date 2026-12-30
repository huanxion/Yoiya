package com.yoiya.app.scrape

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.yoiya.app.data.LocalDb
import com.yoiya.app.model.SongSearchCandidate
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LyricsScraperServiceTest {
    private lateinit var tempDir: File
    private lateinit var localDb: LocalDb
    private lateinit var scraper: LyricsScraperService

    @BeforeTest
    fun setUp() {
        tempDir = Files.createTempDirectory("yoiya-scraper-test").toFile()
        localDb = LocalDb(tempDir)
        scraper = LyricsScraperService(localDb)
    }

    @AfterTest
    fun tearDown() {
        try {
            localDb.close()
        } catch (_: Throwable) {
        }
        tempDir.deleteRecursively()
    }

    @Test
    fun testIsChallengePage() {
        assertTrue(scraper.isChallengePage("<html><title>Just a moment...</title></html>"))
        assertTrue(scraper.isChallengePage("<div id='cf-browser-verification'></div>"))
        assertTrue(scraper.isChallengePage("<script src='/cdn-cgi/challenge-platform/h/b'></script>"))
        assertTrue(scraper.isChallengePage("Attention Required! | Cloudflare"))
        assertFalse(scraper.isChallengePage("<html><body><div id='wikibody'>歌詞</div></body></html>"))
    }

    @Test
    fun testParseManualPastedLyricsHtmlRubyAndNestedRuby() {
        val html = """
            <p><ruby>夜<rt>よる</rt></ruby>に<ruby>駆<rt>か</rt></ruby>ける</p>
            <p><ruby><ruby>星<rt>ほし</rt></ruby><rt>ほしぞら</rt></ruby>を見る</p>
        """.trimIndent()
        val res = scraper.parseManualPastedLyrics(html, "测试HTML", JsonArray())
        val snap = res.getAsJsonObject("snapshot")
        assertEquals("ok", snap.get("status").asString)
        assertTrue(snap.get("hasRuby").asBoolean)
        assertEquals(2, snap.get("lineCount").asInt)

        val blocks = res.getAsJsonArray("blocks")
        assertEquals(2, blocks.size())
        val lines = blocks[0].asJsonObject.getAsJsonObject("stanza").getAsJsonArray("lines")
        assertEquals(1, lines.size())
        val segs0 = lines[0].asJsonObject.getAsJsonArray("segments")
        assertEquals("夜", segs0[0].asJsonObject.get("text").asString)
        assertEquals("よる", segs0[0].asJsonObject.get("ruby").asString)
    }

    @Test
    fun testParseManualPastedLyricsUtatenRubySpan() {
        val html = """
            <span class="ruby"><span class="rb">世界</span><span class="rt">せかい</span></span>を<span class="ruby"><span class="rb">変</span><span class="rt">か</span></span>える<br>
            <br>
            次の<span class="ruby"><span class="rb">朝</span><span class="rt">あさ</span></span>へ
        """.trimIndent()
        val res = scraper.parseManualPastedLyrics(html, "UtaTen粘贴", JsonArray())
        val snap = res.getAsJsonObject("snapshot")
        assertEquals("ok", snap.get("status").asString)
        assertTrue(snap.get("hasRuby").asBoolean)
        assertEquals(2, snap.get("lineCount").asInt)
        assertEquals(2, snap.getAsJsonArray("stanzas").size())
    }

    @Test
    fun testParseManualPastedLyricsInlineBracketsAndPlainText() {
        val inlineText = "千本桜(せんぼんざくら) 夜《よる》ニ紛レ\n君ノ声モ届カナイヨ\n\n此処ハ宴 鋼ノ檻"
        val res = scraper.parseManualPastedLyrics(inlineText, "行内注音", JsonArray())
        val snap = res.getAsJsonObject("snapshot")
        assertEquals("ok", snap.get("status").asString)
        assertTrue(snap.get("hasRuby").asBoolean)
        assertEquals(3, snap.get("lineCount").asInt)
        assertEquals(2, snap.getAsJsonArray("stanzas").size())

        val line0Segs = snap.getAsJsonArray("rubyLines")[0].asJsonArray
        assertEquals("千本桜", line0Segs[0].asJsonObject.get("text").asString)
        assertEquals("せんぼんざくら", line0Segs[0].asJsonObject.get("ruby").asString)

        val plain = "あいうえお\nかきくけこ\n\nさしすせそ"
        val plainRes = scraper.parseManualPastedLyrics(plain, "纯文本", JsonArray())
        val plainSnap = plainRes.getAsJsonObject("snapshot")
        assertEquals("ok", plainSnap.get("status").asString)
        assertFalse(plainSnap.get("hasRuby").asBoolean)
        assertEquals(3, plainSnap.get("lineCount").asInt)
        assertEquals(2, plainSnap.getAsJsonArray("stanzas").size())
    }

    @Test
    fun testParseHmikuHtmlToStanzas() {
        val html = """
            <html><body>
            <div id="wikibody">
              <h2>曲紹介</h2>
              <p>ignore me</p>
              <h3>歌詞</h3>
              <div><ruby>夢<rt>ゆめ</rt></ruby>の中へ<br><br>君を<ruby>探<rt>さが</rt></ruby>す</div>
              <h3>コメント</h3>
              <p>ignore comment</p>
            </div>
            </body></html>
        """.trimIndent()
        val (stanzas, rubyLines) = scraper.parseHmikuHtmlToStanzas(html)
        assertEquals(2, stanzas.size)
        assertEquals("夢の中へ", stanzas[0][0])
        assertEquals("君を探す", stanzas[1][0])
        assertTrue(rubyLines.size() >= 2)
        val firstLineSegs = rubyLines[0].asJsonArray
        assertEquals("夢", firstLineSegs[0].asJsonObject.get("text").asString)
        assertEquals("ゆめ", firstLineSegs[0].asJsonObject.get("ruby").asString)
    }

    @Test
    fun testParseVocaloidWikiHtmlToStanzas() {
        val html = """
            <table>
              <tr><th>Japanese</th><th>Romaji</th><th>English</th></tr>
              <tr>
                <td><ruby>青<rt>あお</rt></ruby>い空<br>白い雲</td>
                <td>aoi sora<br>shiroi kumo</td>
                <td>blue sky<br>white cloud</td>
              </tr>
              <tr>
                <td>走れ走れ</td>
                <td>hashire hashire</td>
                <td>run run</td>
              </tr>
            </table>
        """.trimIndent()
        val (stanzas, rubyLines) = scraper.parseVocaloidWikiHtmlToStanzas(html)
        assertEquals(2, stanzas.size)
        assertEquals(listOf("青い空", "白い雲"), stanzas[0])
        assertEquals(listOf("走れ走れ"), stanzas[1])
        val segs = rubyLines[0].asJsonArray
        assertEquals("青", segs[0].asJsonObject.get("text").asString)
        assertEquals("あお", segs[0].asJsonObject.get("ruby").asString)
    }

    @Test
    fun testParseUtatenHtmlToStanzas() {
        val html = """
            <html><body>
            <div class="lyricBody">
              <div class="hiragana">
                <span class="ruby"><span class="rb">永遠</span><span class="rt">とわ</span></span>に響く<br>
                <br>
                <span class="ruby"><span class="rb">光</span><span class="rt">ひかり</span></span>の歌
              </div>
            </div>
            </body></html>
        """.trimIndent()
        val (stanzas, rubyLines) = scraper.parseUtatenHtmlToStanzas(html)
        assertEquals(2, stanzas.size)
        assertEquals("永遠に響く", stanzas[0][0])
        assertEquals("光の歌", stanzas[1][0])
        val segs = rubyLines[0].asJsonArray
        assertEquals("永遠", segs[0].asJsonObject.get("text").asString)
        assertEquals("とわ", segs[0].asJsonObject.get("ruby").asString)
    }

    @Test
    fun testSongSearchCandidateJsonRoundTrip() {
        val orig = SongSearchCandidate(
            id = "vocadb:12345",
            source = "vocadb",
            title = "千本桜",
            translatedTitle = "千本樱",
            artist = "黒うさP",
            vocalist = "初音ミク",
            album = "5th Anniversary",
            coverUrl = "https://example.com/cover.jpg",
            youtubeUrl = "https://youtu.be/abcd",
            vocadbId = 12345,
            niconicoUrl = "https://www.nicovideo.jp/watch/sm15630734",
            releaseDate = "2011-09-17",
            durationSec = 244
        )
        val parsed = SongSearchCandidate.fromJson(orig.toJson())
        assertEquals(orig, parsed)
        assertNotNull(parsed.vocadbId)
        assertEquals(12345, parsed.vocadbId)
    }

    @Test
    fun testBuildBlocksFromSnapshotTransfersCrossSourceRuby() {
        val plainPrimary = JsonObject().apply {
            addProperty("source", "netease")
            addProperty("label", "网易云")
            addProperty("status", "ok")
            addProperty("hasRuby", false)
            addProperty("lineCount", 1)
            add("stanzas", JsonArray().apply {
                add(JsonArray().apply { add("蒼穹の果てへ") })
            })
        }
        val rubyDonor = JsonObject().apply {
            addProperty("source", "vocaWiki")
            addProperty("label", "VocaWiki")
            addProperty("status", "ok")
            addProperty("hasRuby", true)
            addProperty("lineCount", 1)
            add("stanzas", JsonArray().apply {
                add(JsonArray().apply { add("蒼穹の果てへ") })
            })
            add("rubyLines", JsonArray().apply {
                add(JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("text", "蒼穹")
                        addProperty("ruby", "あてじ")
                    })
                    add(JsonObject().apply { addProperty("text", "の果てへ") })
                })
            })
        }
        val all = JsonArray().apply { add(plainPrimary); add(rubyDonor) }
        val blocks = scraper.buildBlocksFromSnapshot(plainPrimary, all)
        assertEquals(1, blocks.size())
        val segs = blocks[0].asJsonObject
            .getAsJsonObject("stanza")
            .getAsJsonArray("lines")[0].asJsonObject
            .getAsJsonArray("segments")
        assertEquals("蒼穹", segs[0].asJsonObject.get("text").asString)
        assertEquals("あてじ", segs[0].asJsonObject.get("ruby").asString)
    }
}
