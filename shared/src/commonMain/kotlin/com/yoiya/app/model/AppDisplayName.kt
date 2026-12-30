package com.yoiya.app.model

import java.util.Locale

object AppDisplayName {
    const val DEFAULT = "Yoiya"
    const val ZH_SIMPLIFIED = "又译"
    const val ZH_TRADITIONAL = "又譯"

    fun resolve(locale: Locale = Locale.getDefault(Locale.Category.DISPLAY)): String {
        if (!locale.language.equals("zh", ignoreCase = true)) return DEFAULT
        val script = locale.script
        if (script.equals("Hant", ignoreCase = true)) return ZH_TRADITIONAL
        if (script.equals("Hans", ignoreCase = true)) return ZH_SIMPLIFIED
        return when (locale.country.uppercase(Locale.ROOT)) {
            "TW", "HK", "MO" -> ZH_TRADITIONAL
            else -> ZH_SIMPLIFIED
        }
    }

    fun current(): String = resolve(Locale.getDefault(Locale.Category.DISPLAY))
}
