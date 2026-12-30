package com.yoiya.app.dict

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CorpusSearchEngineTest {

    private fun makeProject(
        id: String,
        title: String,
        artist: String,
        lines: List<Pair<String, String>>
    ): JsonObject = JsonObject().apply {
        addProperty("id", id)
        addProperty("kind", "project")
        addProperty("title", title)
        addProperty("translatedTitle", "")
        addProperty("artist", artist)
        add("blocks", JsonArray().apply {
            add(JsonObject().apply {
                addProperty("id", "blk_1")
                addProperty("type", "stanza")
                add("stanza", JsonObject().apply {
                    addProperty("id", "stz_1")
                    addProperty("title", "段落 1")
                    add("lines", JsonArray().apply {
                        lines.forEachIndexed { idx, (jp, zh) ->
                            add(JsonObject().apply {
                                addProperty("id", "ln_${id}_$idx")
                                add("segments", JsonArray().apply {
                                    add(JsonObject().apply {
                                        addProperty("text", jp)
                                    })
                                })
                                addProperty("translation", zh)
                            })
                        }
                    })
                })
            })
        })
    }

    @Test
    fun testMorphologicalLemmaMatchesConjugations() {
        val proj = makeProject(
            "p1", "测试曲", "P主",
            listOf(
                "千年を生きてる" to "活了一千年",
                "それでも生きていく" to "即便如此也要活下去",
                "食べちゃった記憶" to "吃掉了的记忆",
                "美しかった夜空" to "曾经美丽的夜空"
            )
        )

        val liveRes = CorpusSearchEngine.searchProjects(
            projects = listOf(proj),
            qRaw = "生きる",
            limit = 50,
            options = CorpusSearchOptions(morphologicalMatch = true, advancedSyntax = false)
        )
        val liveHits = liveRes.getAsJsonArray("hits")
        assertTrue(liveHits.size() >= 2, "Expected lemma 生きる to match 生きてる and 生きていく, got ${liveHits.size()}")
        assertNotNull(liveHits.get(0).asJsonObject.getAsJsonObject("matchedJpSpan"))

        val eatRes = CorpusSearchEngine.searchProjects(
            projects = listOf(proj),
            qRaw = "食べる",
            limit = 50,
            options = CorpusSearchOptions(morphologicalMatch = true, advancedSyntax = false)
        )
        assertEquals(1, eatRes.getAsJsonArray("hits").size(), "Expected lemma 食べる to match 食べちゃった")

        val beautyRes = CorpusSearchEngine.searchProjects(
            projects = listOf(proj),
            qRaw = "美しい",
            limit = 50,
            options = CorpusSearchOptions(morphologicalMatch = true, advancedSyntax = false)
        )
        assertEquals(1, beautyRes.getAsJsonArray("hits").size(), "Expected lemma 美しい to match 美しかった")
    }

    @Test
    fun testMorphologicalInflectedFormMatchesOnlyExactForm() {
        val proj = makeProject(
            "p2", "测试曲2", "P主",
            listOf(
                "りんごを食べた" to "吃了苹果",
                "りんごを食べない" to "不吃苹果",
                "りんごを食べる" to "吃苹果",
                "まだ生きてる" to "还活着",
                "強く生きよう" to "坚强地活下去"
            )
        )

        val ateRes = CorpusSearchEngine.searchProjects(
            projects = listOf(proj),
            qRaw = "食べた",
            limit = 50,
            options = CorpusSearchOptions(morphologicalMatch = true, advancedSyntax = false)
        )
        val ateHits = ateRes.getAsJsonArray("hits")
        assertEquals(1, ateHits.size(), "Inflected query 食べた should match ONLY りんごを食べた")
        assertTrue(ateHits.get(0).asJsonObject.get("jpText").asString.contains("食べた"))

        val livingRes = CorpusSearchEngine.searchProjects(
            projects = listOf(proj),
            qRaw = "生きてる",
            limit = 50,
            options = CorpusSearchOptions(morphologicalMatch = true, advancedSyntax = false)
        )
        val livingHits = livingRes.getAsJsonArray("hits")
        assertEquals(1, livingHits.size(), "Inflected query 生きてる should match ONLY まだ生きてる")
        assertTrue(livingHits.get(0).asJsonObject.get("jpText").asString.contains("生きてる"))
    }

    @Test
    fun testAdvancedSyntaxOperators() {
        val proj = makeProject(
            "p3", "星屑", "MikuP",
            listOf(
                "愛してないと言った" to "说着不爱了",
                "夜の空に星が降る" to "夜空中星辰坠落",
                "星空を見上げる" to "仰望星空",
                "月が綺麗ですね" to "今晚月色真美"
            )
        )
        val opts = CorpusSearchOptions(morphologicalMatch = false, advancedSyntax = true)

        // Wildcard *
        val w1 = CorpusSearchEngine.searchProjects(listOf(proj), "愛*ない", 50, opts)
        assertEquals(1, w1.getAsJsonArray("hits").size())

        // Space AND
        val a1 = CorpusSearchEngine.searchProjects(listOf(proj), "夜 空", 50, opts)
        assertEquals(1, a1.getAsJsonArray("hits").size())

        // OR
        val o1 = CorpusSearchEngine.searchProjects(listOf(proj), "月 | 愛してない", 50, opts)
        assertEquals(2, o1.getAsJsonArray("hits").size())

        // Negation
        val n1 = CorpusSearchEngine.searchProjects(listOf(proj), "星 -星空", 50, opts)
        assertEquals(1, n1.getAsJsonArray("hits").size())
        assertTrue(n1.getAsJsonArray("hits").get(0).asJsonObject.get("jpText").asString.contains("星が降る"))

        // Field prefix zh:
        val f1 = CorpusSearchEngine.searchProjects(listOf(proj), "zh:月色", 50, opts)
        assertEquals(1, f1.getAsJsonArray("hits").size())
        assertNotNull(f1.getAsJsonArray("hits").get(0).asJsonObject.getAsJsonObject("matchedZhSpan"))

        // Regex
        val r1 = CorpusSearchEngine.searchProjects(listOf(proj), "/(月|星)が/", 50, opts)
        assertEquals(2, r1.getAsJsonArray("hits").size())

        // Invalid regex surfaces friendly error
        assertFailsWith<IllegalArgumentException> {
            CorpusSearchEngine.searchProjects(listOf(proj), "/[unclosed/", 50, opts)
        }
    }

    @Test
    fun testCombinedMorphologicalAndAdvancedSyntax() {
        val proj = makeProject(
            "p4", "组合测试", "Tester",
            listOf(
                "君と生きていく" to "与你一同活下去",
                "独りで生きてる" to "独自活着"
            )
        )
        val res = CorpusSearchEngine.searchProjects(
            projects = listOf(proj),
            qRaw = "生きる -独り",
            limit = 50,
            options = CorpusSearchOptions(morphologicalMatch = true, advancedSyntax = true)
        )
        val hits = res.getAsJsonArray("hits")
        assertEquals(1, hits.size())
        assertFalse(hits.get(0).asJsonObject.get("jpText").asString.contains("独り"))
    }
}
