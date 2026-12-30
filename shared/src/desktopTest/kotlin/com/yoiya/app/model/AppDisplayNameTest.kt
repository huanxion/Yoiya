package com.yoiya.app.model

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class AppDisplayNameTest {

    @Test
    fun testSimplifiedChinese() {
        val locales = listOf(
            Locale.forLanguageTag("zh-Hans-CN"),
            Locale.forLanguageTag("zh-Hans-SG"),
            Locale.forLanguageTag("zh-Hans-HK"),
            Locale("zh", "CN"),
            Locale("zh", "SG"),
            Locale("zh")
        )
        for (loc in locales) {
            assertEquals("又译", AppDisplayName.resolve(loc), "Expected 又译 for $loc")
        }
    }

    @Test
    fun testTraditionalChinese() {
        val locales = listOf(
            Locale.forLanguageTag("zh-Hant-TW"),
            Locale.forLanguageTag("zh-Hant-HK"),
            Locale.forLanguageTag("zh-Hant-MO"),
            Locale.forLanguageTag("zh-Hant-CN"),
            Locale("zh", "TW"),
            Locale("zh", "HK"),
            Locale("zh", "MO")
        )
        for (loc in locales) {
            assertEquals("又譯", AppDisplayName.resolve(loc), "Expected 又譯 for $loc")
        }
    }

    @Test
    fun testOtherLanguagesFallbackToYoiya() {
        val locales = listOf(
            Locale.forLanguageTag("en-US"),
            Locale.forLanguageTag("en-CN"),
            Locale.forLanguageTag("ja-JP"),
            Locale.forLanguageTag("ko-KR"),
            Locale.forLanguageTag("fr-FR")
        )
        for (loc in locales) {
            assertEquals("Yoiya", AppDisplayName.resolve(loc), "Expected Yoiya for $loc")
        }
    }
}
