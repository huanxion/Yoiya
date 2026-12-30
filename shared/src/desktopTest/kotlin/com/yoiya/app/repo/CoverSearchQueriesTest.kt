package com.yoiya.app.repo

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoverSearchQueriesTest {

    @Test
    fun titleAndArtistProducePrimaryAndTitleFallback() {
        assertEquals(
            listOf("シャルル バルーン", "シャルル"),
            buildCoverSearchQueries("シャルル", "バルーン", "")
        )
    }

    @Test
    fun stripsBracketedAndFeatNoiseForFallback() {
        assertEquals(
            listOf(
                "アンノウン・マザーグース (feat. 初音ミク) ヒトリエ",
                "アンノウン・マザーグース (feat. 初音ミク)",
                "アンノウン・マザーグース ヒトリエ",
                "アンノウン・マザーグース",
                "不为人知的鹅妈妈童谣（中文版）",
                "不为人知的鹅妈妈童谣"
            ),
            buildCoverSearchQueries(
                "アンノウン・マザーグース (feat. 初音ミク)",
                "ヒトリエ",
                "不为人知的鹅妈妈童谣（中文版）"
            )
        )
    }

    @Test
    fun noArtistFallsBackToCleanedTitleAndTranslatedTitle() {
        assertEquals(
            listOf("バカ通信 ver.GUMI", "バカ通信", "笨蛋通信"),
            buildCoverSearchQueries("バカ通信 ver.GUMI", "", "笨蛋通信")
        )
    }

    @Test
    fun translatedTitleOnlyWorks() {
        assertEquals(
            listOf("夏霞露"),
            buildCoverSearchQueries("", "", "夏霞露")
        )
    }

    @Test
    fun emptyMetadataReturnsEmptyList() {
        assertTrue(buildCoverSearchQueries("  ", "", "   ").isEmpty())
    }
}
