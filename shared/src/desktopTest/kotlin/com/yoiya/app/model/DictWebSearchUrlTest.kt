package com.yoiya.app.model

import kotlin.test.Test
import kotlin.test.assertEquals

class DictWebSearchUrlTest {

    @Test
    fun testGeneralEnginesRespectAppendImi() {
        assertEquals(
            "https://www.google.com/search?q=%E3%81%A9%E3%81%8F%E3%81%A9%E3%81%8F+%E6%84%8F%E5%91%B3",
            buildDictWebSearchUrl("どくどく", "google", "", appendImi = true)
        )
        assertEquals(
            "https://www.google.com/search?q=%E3%81%A9%E3%81%8F%E3%81%A9%E3%81%8F",
            buildDictWebSearchUrl("どくどく", "google", "", appendImi = false)
        )
        assertEquals(
            "https://www.bing.com/search?q=%E8%92%BC%E7%A9%B9+%E6%84%8F%E5%91%B3",
            buildDictWebSearchUrl("蒼穹", "bing", "", appendImi = true)
        )
        assertEquals(
            "https://www.baidu.com/s?wd=%E8%92%BC%E7%A9%B9",
            buildDictWebSearchUrl("蒼穹", "baidu", "", appendImi = false)
        )
        assertEquals(
            "https://duckduckgo.com/?q=%E8%92%BC%E7%A9%B9+%E6%84%8F%E5%91%B3",
            buildDictWebSearchUrl("蒼穹", "duckduckgo", "", appendImi = true)
        )
    }

    @Test
    fun testDedicatedDictionarySitesIgnoreAppendImi() {
        assertEquals(
            "https://www.weblio.jp/content/%E8%92%BC%E7%A9%B9",
            buildDictWebSearchUrl(" 蒼穹 ", "weblio", "", appendImi = true)
        )
        assertEquals(
            "https://jisho.org/search/%E8%92%BC%E7%A9%B9",
            buildDictWebSearchUrl("蒼穹", "jisho", "", appendImi = true)
        )
    }

    @Test
    fun testCustomTemplateAndFallbacks() {
        assertEquals(
            "https://example.com/lookup?term=%E8%92%BC%E7%A9%B9&lang=ja",
            buildDictWebSearchUrl("蒼穹", "custom", "https://example.com/lookup?term={q}&lang=ja", appendImi = false)
        )
        assertEquals(
            "https://example.com/search/%E8%92%BC%E7%A9%B9",
            buildDictWebSearchUrl("蒼穹", "custom", "https://example.com/search/", appendImi = false)
        )
        assertEquals(
            "https://www.google.com/search?q=%E8%92%BC%E7%A9%B9+%E6%84%8F%E5%91%B3",
            buildDictWebSearchUrl("蒼穹", "custom", "   ", appendImi = true)
        )
        assertEquals(
            "https://www.google.com/search?q=%E8%92%BC%E7%A9%B9",
            buildDictWebSearchUrl("蒼穹", "custom", "javascript:alert(1)", appendImi = false)
        )
    }
}
