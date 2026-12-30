package com.yoiya.app.dict

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.yoiya.app.data.LocalDb
import com.yoiya.app.model.DictFullEntry
import com.yoiya.app.model.parseDictLookupPayload
import com.yoiya.ui.components.dict.AuxSubEntryKind
import com.yoiya.ui.components.dict.buildDictShellHtml
import com.yoiya.ui.components.dict.firstPrimaryGlossaryForSummary
import com.yoiya.ui.components.dict.groupEntriesByDictionary
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictionaryLookupEngineTest {

    private fun headwordList(res: JsonObject): List<Triple<String, String, List<String>>> {
        val out = mutableListOf<Triple<String, String, List<String>>>()
        val seen = linkedMapOf<String, MutableList<String>>()
        val entries = res.getAsJsonArray("entries") ?: JsonArray()
        for (el in entries) {
            val o = el.asJsonObject
            val expr = o.get("expression")?.asString ?: ""
            val rd = o.get("reading")?.asString ?: ""
            val dictTitle = o.get("dictTitle")?.asString ?: ""
            val key = "$expr|$rd"
            seen.getOrPut(key) { mutableListOf() }.add(dictTitle)
        }
        for ((k, dicts) in seen) {
            val parts = k.split("|", limit = 2)
            out.add(Triple(parts[0], parts.getOrElse(1) { "" }, dicts))
        }
        return out
    }

    @Test
    fun testTextProcessorPipeline() {
        // ハト: original steps=0, はと steps=1
        val hatoVars = JapaneseTextProcessor.process("ハト")
        val orig = hatoVars.firstOrNull { it.text == "ハト" }
        val hira = hatoVars.firstOrNull { it.text == "はと" }
        assertNotNull(orig)
        assertNotNull(hira)
        assertEquals(0, orig.steps)
        assertEquals(1, hira.steps)

        // Prolonged sound mark expansion
        val ramenVars = JapaneseTextProcessor.process("ラーメン").map { it.text }
        assertTrue("らあめん" in ramenVars, "Expected らあめん in $ramenVars")

        // Consecutive emphatic collapse
        val zuttoVars = JapaneseTextProcessor.process("ずっっと").map { it.text }
        assertTrue("ずっと" in zuttoVars, "Expected ずっと in $zuttoVars")

        // Halfwidth katakana NFKC
        val meganeVars = JapaneseTextProcessor.process("ﾒｶﾞﾈ").map { it.text }
        assertTrue("メガネ" in meganeVars, "Expected メガネ in $meganeVars")

        // Iteration marks
        val sasakiVars = JapaneseTextProcessor.process("佐々木").map { it.text }
        assertTrue("佐佐木" in sasakiVars, "Expected 佐佐木 in $sasakiVars")
        val kogoVars = JapaneseTextProcessor.process("こゞ").map { it.text }
        assertTrue("こご" in kogoVars, "Expected こご in $kogoVars")

        // Digits to kanji
        val febVars = JapaneseTextProcessor.process("2月").map { it.text }
        assertTrue("二月" in febVars, "Expected 二月 in $febVars")

        // Strip interior middle dot
        val carminaVars = JapaneseTextProcessor.process("カルミナ・ブラーナ").map { it.text }
        assertTrue("カルミナブラーナ" in carminaVars, "Expected カルミナブラーナ in $carminaVars")

        // Kanji variant standardization
        assertTrue(JapaneseTextProcessor.kanjiVariantCount() > 1000, "Expected kanji variants loaded")
        val sakuraVars = JapaneseTextProcessor.process("櫻").map { it.text }
        assertTrue("桜" in sakuraVars, "Expected 桜 in $sakuraVars")

        // Katakana mid-word protection
        val midVars = JapaneseTextProcessor.process("をテス", nextChar = 'ト'.code)
        assertEquals(1, midVars.size)
        assertEquals(0, midVars[0].maxRewrite)
    }

    @Test
    fun testDeinflectorAndPosFilter() {
        assertTrue(JapaneseDeinflector.loadedRuleCount() >= 900, "Expected >=900 ja rules, got ${JapaneseDeinflector.loadedRuleCount()}")
        assertEquals(22, JapaneseDeinflector.loadedConditionCount())

        val tetteCands = JapaneseDeinflector.deinflect("てって")
        val tetsu = tetteCands.firstOrNull { it.text == "てつ" }
        assertNotNull(tetsu, "てって should produce candidate てつ with v5 condition")
        assertFalse(JapaneseDeinflector.rowMatchesPos("", tetsu.conditions, isWildcardDict = false))
        assertTrue(JapaneseDeinflector.rowMatchesPos("", tetsu.conditions, isWildcardDict = true))
        assertTrue(JapaneseDeinflector.rowMatchesPos("v5", tetsu.conditions, isWildcardDict = false))

        // requiresPartOfSpeech blocks archaic へ->う on wildcard dict
        val uchiheCands = JapaneseDeinflector.deinflect("うちへ")
        val uchuu = uchiheCands.firstOrNull { it.text == "うちう" }
        if (uchuu != null) {
            assertTrue((uchuu.conditions and JapaneseDeinflector.REQUIRES_POS_BIT) != 0L)
            assertFalse(JapaneseDeinflector.rowMatchesPos("", uchuu.conditions, isWildcardDict = true))
            assertFalse(JapaneseDeinflector.rowMatchesPos("*", uchuu.conditions, isWildcardDict = true))
        }
    }

    @Test
    fun testMixedOrthography() {
        assertTrue(MixedOrthographyMatcher.isMixed("棚にあげる"))
        assertTrue(MixedOrthographyMatcher.matchesMixedOrthography("棚にあげる", "棚に上げる", "たなにあげる"))
        assertFalse(MixedOrthographyMatcher.matchesMixedOrthography("足がく", "足掻く", "あがく"))
    }

    @Test
    fun testRubyReadingMatcher() {
        val mAshita = RubyReadingMatcher(listOf(RubyReadingSpan(0, 2, "あした")))
        assertEquals(1, mAshita.agreement("明日", "明日", "あした"))
        assertEquals(-1, mAshita.agreement("明日", "明日", "あす"))

        val mAsu = RubyReadingMatcher(listOf(RubyReadingSpan(0, 2, "あす")))
        assertEquals(1, mAsu.agreement("明日", "明日", "あす"))
        assertEquals(-1, mAsu.agreement("明日", "明日", "あした"))
    }

    @Test
    fun testRedirectGlossaryResolver() {
        val formOfJson = JsonParser.parseString("""[["怖気づく", ["alternative kanji"]]]""").asJsonArray
        val r1 = RedirectGlossaryResolver.parseRedirects(formOfJson)
        assertNotNull(r1)
        assertEquals(1, r1.size)
        assertEquals("怖気づく", r1[0].formOf)

        val jitendexJson = JsonParser.parseString(
            """[{"type":"structured-content","content":{"tag":"div","data":{"content":"redirect-glossary"},"content":[{"tag":"a","href":"?query=%E6%80%96%E6%B0%97%E3%81%A5%E3%81%8F&wildcards=off","content":"怖気づく"}]}}]"""
        ).asJsonArray
        val r2 = RedirectGlossaryResolver.parseRedirects(jitendexJson)
        assertNotNull(r2)
        assertEquals("怖気づく", r2[0].formOf)

        val normalJson = JsonParser.parseString("""["regular definition"]""").asJsonArray
        assertNull(RedirectGlossaryResolver.parseRedirects(normalJson))
    }

    @Test
    fun testSyntheticDbFrequencyModesAndKansaiProtection() {
        val tmpDir = Files.createTempDirectory("yoiya-dict-test").toFile()
        try {
            val db = LocalDb(tmpDir)
            val svc = DictionaryService(db, FushiBlobReader(db.fushiDictsDir))
            db.withDb { d ->
                d.exec("INSERT INTO dictionaries (id, title, priority, enabled, format, term_count, meta_count, installed_at) VALUES ('d1','TestDict',10,1,'yomitan',6,0,'2026-01-01T00:00:00Z')")
                d.exec("INSERT INTO dictionaries (id, title, priority, enabled, format, term_count, meta_count, installed_at) VALUES ('f_bccwj','BCCWJ',20,1,'yomitan',0,1,'2026-01-01T00:00:00Z')")
                d.exec("INSERT INTO dictionaries (id, title, priority, enabled, format, term_count, meta_count, installed_at) VALUES ('f_jpdb','JPDBv2',30,1,'yomitan',0,2,'2026-01-01T00:00:00Z')")

                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','波止','はと','',0,'[\"pier\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','鳩','はと','',0,'[\"pigeon\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','ハト','ハト','',0,'[\"pigeon kata\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','は','は','',0,'[\"topic\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','もらう','もらう','v5',0,'[\"receive\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','鉄','てつ','',0,'[\"iron\"]')")

                // BCCWJ lacks 鳩 but has 波止=48002
                d.exec("INSERT INTO dict_meta (dict_id, expression, mode, data_json) VALUES ('f_bccwj','波止','freq','{\"reading\":\"はと\",\"frequency\":{\"value\":48002,\"displayValue\":\"48002\"}}')")
                // JPDBv2 has 鳩=12635, 波止=187609
                d.exec("INSERT INTO dict_meta (dict_id, expression, mode, data_json) VALUES ('f_jpdb','鳩','freq','{\"reading\":\"はと\",\"frequency\":{\"value\":12635,\"displayValue\":\"12635\"}}')")
                d.exec("INSERT INTO dict_meta (dict_id, expression, mode, data_json) VALUES ('f_jpdb','波止','freq','{\"reading\":\"はと\",\"frequency\":{\"value\":187609,\"displayValue\":\"187609\"}}')")

                // Redirect test: 怖気つく -> 怖気づく
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','怖気つく','おじけつく','',0,'[[\"怖気づく\",[\"alt\"]]]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','怖気づく','おじけづく','v5',0,'[\"to get frightened\"]')")

                // Empty reading merge test
                d.exec("INSERT INTO dictionaries (id, title, priority, enabled, format, term_count, meta_count, installed_at) VALUES ('d2','Meikyo3',15,1,'yomitan',1,0,'2026-01-01T00:00:00Z')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','てって','','',0,'[\"from d1\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d2','てって','てって','',0,'[\"from d2\"]')")

                // Prefix preservation + Kuromoji hiragana split repair test: あだになる
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','あ','あ','',0,'[\"interjection\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','あだ','あだ','',0,'[\"vain / harm\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d2','仇','あだ','',0,'[\"harm / foe\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','仇になる','あだになる','',0,'[\"to backfire\"]')")

                // Backward-scan particle boundary regression: まるで魔性の物語
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','の物語','の物語','',0,'[\"11 stories\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','物語','ものがたり','',0,'[\"story\"]')")

                // 2nd/3rd-char tap whole-word priority regressions
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','あなた','あなた','',0,'[\"you\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','なた','なた','',0,'[\"hatchet\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','忘れ物','わすれもの','',0,'[\"lost item\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','物','もの','',0,'[\"thing\"]')")

                // Yoon split (別れじ) & mid-token cross-boundary (れじゃ) regressions
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','お別れ','おわかれ','',0,'[\"farewell\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','別れ','わかれ','',0,'[\"parting\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','別れじ','わかれじ','',0,'[\"old parting\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','れじゃ','れじゃ','',0,'[\"leisure\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','じゃない','じゃない','',0,'[\"is not\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','学校','がっこう','',0,'[\"school\"]')")

                // Predicate + か collision regression: 見えるか？ -> 見える before rare 見えるか / 見える化
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','見える','みえる','v1',0,'[\"to be visible\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','見えるか','みえるか','',0,'[\"visualization kana\"]')")
                d.exec("INSERT INTO dict_terms (dict_id, expression, reading, rules, score, glossary_json) VALUES ('d1','見える化','みえるか','',0,'[\"visualization\"]')")
                d.exec("INSERT INTO dict_meta (dict_id, expression, mode, data_json) VALUES ('f_jpdb','見える','freq','{\"reading\":\"みえる\",\"frequency\":{\"value\":116,\"displayValue\":\"116\"}}')")
                d.exec("INSERT INTO dict_meta (dict_id, expression, mode, data_json) VALUES ('f_jpdb','見える化','freq','{\"reading\":\"みえるか\",\"frequency\":{\"value\":127220,\"displayValue\":\"127220\"}}')")
            }
            svc.invalidateDictCaches()

            // 1. Harmonic mode: ハト first, 鳩 before 波止, no single-char は
            val hHarmonic = headwordList(svc.lookupDictionary("ハト", 0, DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic")))
            assertEquals("ハト", hHarmonic[0].first)
            val idxHato = hHarmonic.indexOfFirst { it.first == "鳩" }
            val idxPier = hHarmonic.indexOfFirst { it.first == "波止" }
            assertTrue(idxHato in 0 until idxPier, "Harmonic: expected 鳩 before 波止, got $hHarmonic")
            assertTrue(hHarmonic.none { it.first == "は" }, "Standalone query should suppress short prefix は")

            // 2. Auto mode: BCCWJ priority puts 波止 before 鳩
            val hAuto = headwordList(svc.lookupDictionary("ハト", 0, DictLookupOptions(standaloneQuery = true, frequencyMode = "auto")))
            assertEquals("ハト", hAuto[0].first)
            assertTrue(hAuto.indexOfFirst { it.first == "波止" } < hAuto.indexOfFirst { it.first == "鳩" }, "Auto: expected 波止 before 鳩 due to BCCWJ priority")

            // 3. Single mode (JPDBv2): 鳩 before 波止
            val hSingle = headwordList(svc.lookupDictionary("ハト", 0, DictLookupOptions(standaloneQuery = true, frequencyMode = "single", frequencyDictId = "f_jpdb")))
            assertTrue(hSingle.indexOfFirst { it.first == "鳩" } < hSingle.indexOfFirst { it.first == "波止" })

            // 4. てって merges empty reading with reading="てって" & filters noun 鉄
            val hTette = headwordList(svc.lookupDictionary("てって", 0, DictLookupOptions(standaloneQuery = true)))
            assertEquals("てって", hTette[0].first)
            assertTrue("TestDict" in hTette[0].third && "Meikyo3" in hTette[0].third, "Expected merged dicts, got ${hTette[0]}")
            assertTrue(hTette.none { it.first == "鉄" }, "Noun 鉄 should be filtered out by POS check")

            // 5. Redirect followed
            val hRedir = headwordList(svc.lookupDictionary("怖気つく", 0, DictLookupOptions(standaloneQuery = true)))
            assertTrue(hRedir.any { it.first == "怖気づく" }, "Expected redirect target 怖気づく in $hRedir")

            // 6. Kansai-ben protection on もらうためには
            val hKansai = svc.lookupDictionary("もらうためには", 0, DictLookupOptions(standaloneQuery = false))
            val morauSpan = hKansai.getAsJsonObject("matchedSpan")
            assertEquals("もらう", morauSpan?.get("text")?.asString, "Should not swallow た from ためには")

            // 7. あだになる keeps multi-char prefix あだ, drops 1-char kana あ, and repairs tokens to あだ / に / なる
            val adaRes = svc.lookupDictionary("あだになる", 0, DictLookupOptions(standaloneQuery = true))
            val adaHws = headwordList(adaRes)
            assertEquals("仇になる", adaHws.firstOrNull()?.first)
            assertTrue(adaHws.any { it.first == "あだ" || it.first == "仇" }, "Expected あだ/仇 prefix match in $adaHws")
            assertTrue(adaHws.none { it.first == "あ" }, "Expected 1-char kana あ suppressed in $adaHws")
            val adaTokens = adaRes.getAsJsonArray("tokens").map { it.asJsonObject.get("surface").asString }
            assertEquals(listOf("あだ", "に", "なる"), adaTokens)

            // 8. まるで魔性の物語 at offset 6 (物) and 7 (語) must match 物語, never の物語
            for (off in listOf(6, 7)) {
                val resStory = svc.lookupDictionary(
                    "まるで魔性の物語",
                    off,
                    DictLookupOptions(standaloneQuery = false, rubyReadings = listOf(RubyReadingSpan(6, 8, "ストーリー")))
                )
                val storyHws = headwordList(resStory)
                assertEquals("物語", storyHws.firstOrNull()?.first, "offset=$off should rank 物語 #1, got $storyHws")
                assertEquals("物語", resStory.getAsJsonObject("matchedSpan")?.get("text")?.asString)
                assertTrue(storyHws.none { it.first == "の物語" }, "offset=$off should never cross particle の into の物語: $storyHws")
            }

            // 9. Tapping 2nd/3rd char of あなた must select あなた, not なた
            for (off in listOf(1, 2)) {
                val resAnata = svc.lookupDictionary("あなたしか見えないの", off, DictLookupOptions(standaloneQuery = false))
                val anataHws = headwordList(resAnata)
                assertEquals("あなた", anataHws.firstOrNull()?.first, "offset=$off should rank あなた #1, got $anataHws")
                assertEquals("あなた", resAnata.getAsJsonObject("matchedSpan")?.get("text")?.asString)
            }
            // 10. Split 1-char tail 忘れ|物 recovers 忘れ物
            val resWasure = svc.lookupDictionary("忘れ物", 2, DictLookupOptions(standaloneQuery = false))
            assertEquals("忘れ物", headwordList(resWasure).firstOrNull()?.first)
            assertEquals("忘れ物", resWasure.getAsJsonObject("matchedSpan")?.get("text")?.asString)

            // 11. 別れじゃない: forbid cutting before ゃ (no 別れじ), demote cross-boundary れじゃ
            for (off in listOf(0, 1)) {
                val r = svc.lookupDictionary("別れじゃない", off, DictLookupOptions(standaloneQuery = false))
                val hws = headwordList(r)
                assertEquals("別れ", hws.firstOrNull()?.first, "別れじゃない offset=$off got $hws")
                assertEquals("別れ", r.getAsJsonObject("matchedSpan")?.get("text")?.asString)
                assertTrue(hws.none { it.first == "別れじ" }, "Must never split じゃ into じ | ゃ: $hws")
            }
            val rReja = svc.lookupDictionary("別れじゃない", 1, DictLookupOptions(standaloneQuery = false))
            val rejaHws = headwordList(rReja)
            val idxWakare = rejaHws.indexOfFirst { it.first == "別れ" }
            val idxReja = rejaHws.indexOfFirst { it.first == "れじゃ" }
            assertTrue(idxWakare >= 0 && (idxReja < 0 || idxWakare < idxReja), "Expected 別れ before れじゃ: $rejaHws")

            // 12. お別れじゃない at じ -> じゃない, never 別れじ
            val rOwaJi = svc.lookupDictionary("お別れじゃない", 3, DictLookupOptions(standaloneQuery = false))
            val owaJiHws = headwordList(rOwaJi)
            assertEquals("じゃない", owaJiHws.firstOrNull()?.first)
            assertTrue(owaJiHws.none { it.first == "別れじ" })

            // 13. Small っ must NOT be blocked: 学校って still matches 学校
            val rGakko = svc.lookupDictionary("学校って", 0, DictLookupOptions(standaloneQuery = false))
            assertTrue(headwordList(rGakko).any { it.first == "学校" }, "Expected 学校 in 学校って")

            // 14. 見えるか？ ranks 見える #1 (demoting rare 見えるか/見える化), while 見える化？ still ranks 見える化 #1
            for (st in listOf(false, true)) {
                val rMieruKa = svc.lookupDictionary("見えるか？", 0, DictLookupOptions(standaloneQuery = st))
                val hws = headwordList(rMieruKa)
                assertEquals("見える", hws.firstOrNull()?.first, "見えるか？ standalone=$st got $hws")
                assertEquals("見える", rMieruKa.getAsJsonObject("matchedSpan")?.get("text")?.asString)
            }
            val rMieruKaKanji = svc.lookupDictionary("見える化？", 0, DictLookupOptions(standaloneQuery = false))
            assertEquals("見える化", headwordList(rMieruKaKanji).firstOrNull()?.first)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testRealLocalDatabaseIntegration() {
        val dataDir = listOf(File("data"), File("../data"), File("../../data"))
            .firstOrNull { File(it, LocalDb.DB_FILENAME).exists() || File(it, LocalDb.LEGACY_DB_FILENAME).exists() }
        if (dataDir == null) {
            println("Skipping real DB integration test: local data directory not found")
            return
        }
        val db = LocalDb(dataDir)
        val svc = DictionaryService(db, FushiBlobReader(db.fushiDictsDir))

        fun runAndLog(q: String, opts: DictLookupOptions): JsonObject {
            val t0 = System.nanoTime()
            val res = svc.lookupDictionary(q, 0, opts)
            val ms = (System.nanoTime() - t0) / 1_000_000.0
            val hws = headwordList(res)
            println("[$q] (${String.format("%.1f", ms)} ms) -> ${hws.size} headwords:")
            hws.take(8).forEachIndexed { idx, (e, r, dicts) ->
                println("  ${idx + 1}. $e [$r] -> ${dicts.distinct().joinToString(" | ")}")
            }
            return res
        }

        // 1. ハト
        val hatoRes = runAndLog("ハト", DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic"))
        val hatoHws = headwordList(hatoRes)
        assertEquals("ハト", hatoHws.firstOrNull()?.first, "Card #1 for ハト must be katakana ハト")
        val idxPigeon = hatoHws.indexOfFirst { it.first == "鳩" }
        val idxPier = hatoHws.indexOfFirst { it.first == "波止" }
        assertTrue(idxPigeon >= 0 && (idxPier < 0 || idxPigeon < idxPier), "鳩 must rank before 波止: $hatoHws")
        assertTrue(hatoHws.none { it.first == "は" || it.first == "ハ" }, "No single-char は/ハ noise allowed")

        // 2. てって
        val tetteRes = runAndLog("てって", DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic"))
        val tetteHws = headwordList(tetteRes)
        assertEquals("てって", tetteHws.firstOrNull()?.first, "Card #1 for てって must be てって")
        val tetteDicts = tetteHws[0].third.toSet()
        assertTrue("明鏡日汉双解辞典" in tetteDicts, "Expected 明鏡日汉双解辞典 in $tetteDicts")
        assertTrue("明鏡国語辞典 第三版" in tetteDicts, "Expected 明鏡国語辞典 第三版 in $tetteDicts")
        val badPosTaggedNouns = setOf("哲", "徹", "撤", "轍", "迭")
        assertTrue(tetteHws.none { it.first in badPosTaggedNouns }, "POS-tagged noun deinflections must not appear: ${tetteHws.map { it.first }}")
        // Verify 鉄 (if surfaced via wildcard dict Pixiv) never comes from any POS-tagged dict like 明鏡 / Jitendex / JMdict
        val tetsuIron = tetteHws.firstOrNull { it.first == "鉄" }
        if (tetsuIron != null) {
            assertTrue(
                tetsuIron.third.all { it.contains("Pixiv") || it.contains("JMnedict") },
                "鉄 must only come from POS-less wildcard dict, got ${tetsuIron.third}"
            )
        }

        // Warm latency check on ハト
        runAndLog("ハト", DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic"))

        // 3. Additional Vocaloid / Fushi test queries
        runAndLog("持ってって", DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        runAndLog("棚にあげる", DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic"))
        val kansaiRes = runAndLog("もらうためには", DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        assertEquals("もらう", kansaiRes.getAsJsonObject("matchedSpan")?.get("text")?.asString)
        runAndLog("怖気つく", DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic"))
        runAndLog("ずっっと", DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic"))

        // 4. Verify sequence emission & merged dictionary sections on real DB
        val realHatoPayload = parseDictLookupPayload(hatoRes)
        val realHatoSections = groupEntriesByDictionary(realHatoPayload.entries.filter { it.expression == "鳩" && it.reading == "はと" })
        val sanseido = realHatoSections.firstOrNull { it.dictTitle.contains("三省堂") }
        assertNotNull(sanseido, "Expected merged 三省堂 section for 鳩[はと]")
        assertEquals(1, sanseido.mainEntries.size)
        assertTrue(sanseido.auxEntries.any { it.auxKind == AuxSubEntryKind.IDIOM }, "Expected 句 in 三省堂 auxEntries for 鳩")
        assertEquals("含句", sanseido.auxHeaderHint)
        assertTrue(sanseido.mainEntries[0].entry.sequence > 0, "Expected non-zero sequence on real DB entries")

        val realDaijirin = realHatoSections.firstOrNull { it.dictTitle.contains("大辞林") }
        assertNotNull(realDaijirin, "Expected merged 大辞林 section for 鳩[はと]")
        assertTrue(realDaijirin.auxEntries.any { it.auxKind == AuxSubEntryKind.IDIOM })

        val motsuPayload = parseDictLookupPayload(svc.lookupDictionary("持つ", 0, DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic")))
        val motsuSections = groupEntriesByDictionary(motsuPayload.entries.filter { it.expression == "持つ" && it.reading == "もつ" })
        val motsuJmdict = motsuSections.firstOrNull { it.dictTitle.contains("JMdict") }
        if (motsuJmdict != null) {
            assertEquals(8, motsuJmdict.mainEntries.size)
            assertEquals("8 条", motsuJmdict.mainCountHint)
            val motsuSeqs = motsuJmdict.mainEntries.map { it.entry.sequence }
            assertEquals(motsuSeqs.sorted(), motsuSeqs, "JMdict senses must be ordered by sequence ASC")
        } else {
            println("Skipping JMdict assertion for 持つ: JMdict is disabled in local DB")
        }

        val aiPayload = parseDictLookupPayload(svc.lookupDictionary("あい", 0, DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic")))
        val aiSections = groupEntriesByDictionary(aiPayload.entries.filter { it.expression == "あい" && it.reading == "あい" })
        val aiMeikyo = aiSections.firstOrNull { it.dictTitle == "明鏡日汉双解辞典" }
        assertNotNull(aiMeikyo, "Expected single merged 明鏡日汉双解辞典 section for あい")
        assertEquals(8, aiMeikyo.mainEntries.size)
        assertEquals("8 条", aiMeikyo.mainCountHint)
        val aiSeqs = aiMeikyo.mainEntries.map { it.entry.sequence }
        assertEquals(aiSeqs.sorted(), aiSeqs, "Meikyo homographs must be ordered by sequence ASC")

        // 5. Real DB: あだになる keeps あだ/仇 prefix matches, suppresses 1-char kana あ, repairs tokens
        val adaRes = runAndLog("あだになる", DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic"))
        val adaHws = headwordList(adaRes)
        if (adaHws.any { it.first == "仇になる" }) {
            assertEquals("仇になる", adaHws.firstOrNull()?.first)
        } else {
            println("Note: 仇になる not in currently enabled local dicts (JMdict/Jitendex disabled)")
        }
        assertTrue(adaHws.any { it.first == "あだ" && it.second == "あだ" }, "Expected あだ in $adaHws")
        assertTrue(adaHws.any { it.first == "仇" && it.second == "あだ" }, "Expected 仇 in $adaHws")
        assertTrue(adaHws.none { it.first == "あ" || it.first == "亜" || it.first == "阿" }, "Expected 1-char kana noise dropped: $adaHws")
        val adaTokens = adaRes.getAsJsonArray("tokens").map { it.asJsonObject.get("surface").asString }
        assertEquals(listOf("あだ", "に", "なる"), adaTokens)

        val adaOffset2 = svc.lookupDictionary("あだになる", 2, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        val adaOffset2Tokens = adaOffset2.getAsJsonArray("tokens").map { it.asJsonObject.get("surface").asString }
        assertEquals(listOf("あだ", "に", "なる"), adaOffset2Tokens)

        // 6. Real DB: たなにあげる repairs tokens to たな / に / あげる
        val tanaRes = svc.lookupDictionary("たなにあげる", 0, DictLookupOptions(standaloneQuery = true, frequencyMode = "harmonic"))
        val tanaTokens = tanaRes.getAsJsonArray("tokens").map { it.asJsonObject.get("surface").asString }
        assertEquals(listOf("たな", "に", "あげる"), tanaTokens)

        // 7. Real DB: まるで魔性の物語 must never hijack 物語 with 大辞泉's の物語
        val storyRuby = listOf(RubyReadingSpan(6, 8, "ストーリー"))
        for (off in listOf(6, 7)) {
            val resStory = svc.lookupDictionary(
                "まるで魔性の物語",
                off,
                DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic", rubyReadings = storyRuby)
            )
            val storyHws = headwordList(resStory)
            assertEquals("物語", storyHws.firstOrNull()?.first, "Real DB offset=$off should rank 物語 #1, got $storyHws")
            assertEquals("物語", resStory.getAsJsonObject("matchedSpan")?.get("text")?.asString)
            assertTrue(storyHws.none { it.first == "の物語" }, "Real DB offset=$off should exclude の物語: $storyHws")
        }
        val resMasho = svc.lookupDictionary(
            "まるで魔性の物語",
            4,
            DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic", rubyReadings = listOf(RubyReadingSpan(3, 5, "ましょう")))
        )
        assertEquals("魔性", resMasho.getAsJsonObject("matchedSpan")?.get("text")?.asString)

        // 8. Real DB: tapping 2nd/3rd char selects whole word within token boundaries
        for (off in listOf(1, 2)) {
            val resAnata = svc.lookupDictionary("あなたしか見えないの", off, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
            val anataHws = headwordList(resAnata)
            assertEquals("あなた", anataHws.firstOrNull()?.first, "Real DB あなたしか見えないの offset=$off got $anataHws")
            assertEquals("あなた", resAnata.getAsJsonObject("matchedSpan")?.get("text")?.asString)
        }
        for (off in listOf(6, 7)) {
            val resMienai = svc.lookupDictionary("あなたしか見えないの", off, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
            val mienaiHws = headwordList(resMienai)
            assertEquals("見えない", resMienai.getAsJsonObject("matchedSpan")?.get("text")?.asString, "Real DB offset=$off got $mienaiHws")
            assertTrue(
                mienaiHws.firstOrNull()?.first in setOf("見えない", "見える"),
                "Real DB offset=$off expected 見えない/見える first, got $mienaiHws"
            )
            assertTrue(
                mienaiHws.take(3).any { it.first == "見える" },
                "Real DB offset=$off expected 見える in top 3, got $mienaiHws"
            )
        }
        for (off in listOf(4, 5)) {
            val resKugi = svc.lookupDictionary("誰もが釘付け", off, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
            val kugiHws = headwordList(resKugi)
            assertEquals("釘付け", resKugi.getAsJsonObject("matchedSpan")?.get("text")?.asString, "Real DB 誰もが釘付け offset=$off got $kugiHws")
            assertEquals("釘付け", kugiHws.firstOrNull()?.first, "Real DB 誰もが釘付け offset=$off got $kugiHws")
        }
        val resWasure = svc.lookupDictionary("忘れ物", 2, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        assertEquals("忘れ物", resWasure.getAsJsonObject("matchedSpan")?.get("text")?.asString)
        assertEquals("忘れ物", headwordList(resWasure).firstOrNull()?.first)

        // 9. Real DB: お別れじゃない & 別れじゃない yoon cut + mid-token cross-boundary demotion
        val owa1 = svc.lookupDictionary("お別れじゃない", 1, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        val owa1Hws = headwordList(owa1)
        assertEquals("お別れ", owa1Hws.firstOrNull()?.first, "お別れじゃない[1] got $owa1Hws")
        assertTrue(owa1Hws.none { it.first == "別れじ" }, "Must not contain 別れじ: $owa1Hws")
        assertTrue(owa1Hws.take(3).any { it.first == "別れ" }, "Expected 別れ in top 3: $owa1Hws")

        val owa2 = svc.lookupDictionary("お別れじゃない", 2, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        val owa2Hws = headwordList(owa2)
        assertEquals("お別れ", owa2Hws.firstOrNull()?.first, "お別れじゃない[2] got $owa2Hws")
        assertTrue(owa2Hws.none { it.first == "別れじ" }, "Must not contain 別れじ: $owa2Hws")
        val owa2IdxWakare = owa2Hws.indexOfFirst { it.first == "別れ" }
        val owa2IdxReja = owa2Hws.indexOfFirst { it.first == "れじゃ" }
        assertTrue(owa2IdxWakare >= 0 && (owa2IdxReja < 0 || owa2IdxWakare < owa2IdxReja), "Expected 別れ before れじゃ: $owa2Hws")

        val owa3 = svc.lookupDictionary("お別れじゃない", 3, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        val owa3Hws = headwordList(owa3)
        assertEquals("じゃない", owa3Hws.firstOrNull()?.first, "お別れじゃない[3] got $owa3Hws")
        assertTrue(owa3Hws.none { it.first == "別れじ" }, "Must not contain 別れじ: $owa3Hws")

        val wa0 = svc.lookupDictionary("別れじゃない", 0, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        val wa0Hws = headwordList(wa0)
        assertEquals("別れ", wa0Hws.firstOrNull()?.first, "別れじゃない[0] got $wa0Hws")
        assertEquals("別れ", wa0.getAsJsonObject("matchedSpan")?.get("text")?.asString)
        assertTrue(wa0Hws.none { it.first == "別れじ" }, "Must not contain 別れじ: $wa0Hws")

        val wa1 = svc.lookupDictionary("別れじゃない", 1, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        val wa1Hws = headwordList(wa1)
        assertEquals("別れ", wa1Hws.firstOrNull()?.first, "別れじゃない[1] got $wa1Hws")
        assertEquals("別れ", wa1.getAsJsonObject("matchedSpan")?.get("text")?.asString)
        assertTrue(wa1Hws.none { it.first == "別れじ" }, "Must not contain 別れじ: $wa1Hws")
        val wa1IdxReja = wa1Hws.indexOfFirst { it.first == "れじゃ" }
        assertTrue(wa1IdxReja < 0 || wa1IdxReja > 0, "れじゃ must be demoted below 別れ: $wa1Hws")

        val gakko = svc.lookupDictionary("学校って", 0, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        assertTrue(headwordList(gakko).any { it.first == "学校" }, "Small っ must not block 学校 in 学校って")

        // 10. Real DB: 見えるか？ -> #1 見える (demoting 見えるか/見える化), while 見える化？ -> #1 見える化, 誰か -> #1 誰か
        for (st in listOf(false, true)) {
            val rMieru = svc.lookupDictionary("見えるか？", 0, DictLookupOptions(standaloneQuery = st, frequencyMode = "harmonic"))
            val hws = headwordList(rMieru)
            assertEquals("見える", hws.firstOrNull()?.first, "Real DB 見えるか？ standalone=$st got $hws")
            assertEquals("見える", rMieru.getAsJsonObject("matchedSpan")?.get("text")?.asString)
        }
        val rMieruKanji = svc.lookupDictionary("見える化？", 0, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        assertEquals("見える化", headwordList(rMieruKanji).firstOrNull()?.first)
        val rDareka = svc.lookupDictionary("誰か", 0, DictLookupOptions(standaloneQuery = false, frequencyMode = "harmonic"))
        assertEquals("誰か", headwordList(rDareka).firstOrNull()?.first)
    }

    @Test
    fun testDictSectionGroupingAndShellHtml() {
        fun mkEntry(
            dictId: String,
            dictTitle: String,
            priority: Int,
            defTags: List<String>,
            seq: Long,
            glossText: String,
            score: Int = 0
        ) = DictFullEntry(
            dictId = dictId,
            dictTitle = dictTitle,
            dictPriority = priority,
            expression = "持つ",
            reading = "もつ",
            definitionTags = defTags,
            termTags = emptyList(),
            score = score,
            glossaryJson = JsonArray().apply { add(glossText) },
            deinflectReasons = emptyList(),
            matchedText = "持つ",
            matchedLength = 2,
            pitches = emptyList(),
            frequencies = emptyList(),
            sequence = seq
        )

        val entries = listOf(
            // Out-of-order sequences for JMdict
            mkEntry("jmd", "JMdict", 20, listOf("3", "v5t", "vt"), 103, "sense 3"),
            mkEntry("jmd", "JMdict", 20, listOf("forms"), 110, "alt form"),
            mkEntry("jmd", "JMdict", 20, listOf("1", "v5t", "vt"), 101, "sense 1"),
            mkEntry("jmd", "JMdict", 20, listOf("2", "v5t", "vt"), 102, "sense 2"),
            mkEntry("jmd", "JMdict", 20, listOf("4", "v5t", "vi"), 104, "sense 4"),
            // Single main + 子 + 句 in 三省堂 (put aux first to ensure main still leads)
            mkEntry("san", "三省堂", 10, listOf("句"), 202, "idiom list"),
            mkEntry("san", "三省堂", 10, listOf("子"), 201, "compound list"),
            mkEntry("san", "三省堂", 10, listOf("他五"), 200, "main def"),
            // Single main only (no aux) -> headerDefTags populated, body displayTags empty
            mkEntry("mk", "明鏡", 5, listOf("1", "他五", "動", "A", "B"), 50, "meikyo def"),
            // Aux-only dict
            mkEntry("auxonly", "附属辞典", 30, listOf("句"), 300, "only idiom")
        )

        val sections = groupEntriesByDictionary(entries)
        assertEquals(listOf("mk", "san", "jmd", "auxonly"), sections.map { it.dictId })

        val mk = sections[0]
        assertEquals(listOf("他五", "動", "A"), mk.headerDefTags)
        assertTrue(mk.mainEntries[0].displayTags.isEmpty())
        assertNull(mk.mainCountHint)
        assertNull(mk.auxHeaderHint)

        val san = sections[1]
        assertEquals(1, san.mainEntries.size)
        assertEquals(listOf("他五"), san.mainEntries[0].displayTags)
        assertEquals(emptyList(), san.headerDefTags)
        assertEquals(listOf(AuxSubEntryKind.SUB, AuxSubEntryKind.IDIOM), san.auxEntries.map { it.auxKind })
        assertEquals("含子·句", san.auxHeaderHint)
        assertEquals("子词条 · 惯用句 (2)", san.auxSectionTitle)

        val jmd = sections[2]
        assertEquals(4, jmd.mainEntries.size)
        assertEquals("4 条", jmd.mainCountHint)
        assertEquals("含异体", jmd.auxHeaderHint)
        assertEquals("异体写法", jmd.auxSectionTitle)
        assertEquals(listOf(101L, 102L, 103L, 104L), jmd.mainEntries.map { it.entry.sequence })
        // Numeric tags stripped & consecutive duplicate POS suppressed
        assertEquals(listOf("v5t", "vt"), jmd.mainEntries[0].displayTags)
        assertEquals(emptyList(), jmd.mainEntries[1].displayTags)
        assertEquals(emptyList(), jmd.mainEntries[2].displayTags)
        assertEquals(listOf("v5t", "vi"), jmd.mainEntries[3].displayTags)
        assertEquals(listOf(AuxSubEntryKind.FORMS), jmd.auxEntries.map { it.auxKind })

        val auxOnly = sections[3]
        assertTrue(auxOnly.mainEntries.isEmpty())
        assertEquals(1, auxOnly.auxEntries.size)
        assertEquals("含句", auxOnly.auxHeaderHint)
        assertEquals("惯用句", auxOnly.auxSectionTitle)

        // Summary prefers first main entry over aux entry
        assertEquals("meikyo def", firstPrimaryGlossaryForSummary(sections, entries)?.asString)
        assertEquals("only idiom", firstPrimaryGlossaryForSummary(listOf(auxOnly), listOf(entries.last()))?.asString)

        // Verify shell HTML contains new CSS/JS without unescaped Kotlin interpolation artifacts
        val html = buildDictShellHtml()
        assertTrue(html.contains(".dict-aux-box"), "Expected .dict-aux-box CSS in shell HTML")
        assertTrue(html.contains("function groupEntriesByDictionary("), "Expected groupEntriesByDictionary JS in shell HTML")
        assertTrue(html.contains("function classifyAuxSubEntry("), "Expected classifyAuxSubEntry JS in shell HTML")
        assertFalse(html.contains("\${"), "Shell HTML should not contain unescaped Kotlin template artifacts")
    }
}
