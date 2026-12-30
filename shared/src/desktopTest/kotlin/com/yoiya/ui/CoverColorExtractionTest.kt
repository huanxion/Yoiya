package com.yoiya.ui

import com.google.gson.JsonParser
import com.materialkolor.hct.Hct
import com.yoiya.app.data.LocalDb
import com.yoiya.app.model.AppSettings
import com.yoiya.app.model.LastCoverColorState
import com.yoiya.ui.platform.extractCoverColorFromArgbPixels
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CoverColorExtractionTest {

    private fun parseArgb(hex: String): Int {
        val clean = hex.removePrefix("#")
        return (0xFF shl 24) or clean.toInt(16)
    }

    private fun hueDiff(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }

    @Test
    fun dominantBlueNotHijackedBySmallRedCornerDot() {
        val size = 128
        val pixels = IntArray(size * size)
        val blue = parseArgb("#4A7FB5")
        val redDot = parseArgb("#FF1744")
        val total = size * size
        val redCount = (total * 0.01).toInt() // 1% area
        for (i in 0 until total) {
            pixels[i] = if (i < redCount) redDot else blue
        }

        val extracted = extractCoverColorFromArgbPixels(pixels)
        assertNotNull(extracted)
        assertFalse(extracted.isAchromatic, "Blue dominant image should be chromatic")
        val targetHue = Hct.fromInt(blue).hue
        val actualHue = Hct.fromInt(parseArgb(extracted.hex)).hue
        assertTrue(
            hueDiff(actualHue, targetHue) < 25.0,
            "Expected hue near blue ($targetHue), got ${extracted.hex} (hue=$actualHue)"
        )
    }

    @Test
    fun whiteBackgroundWithMikuCyanSubjectExtractsCyan() {
        val size = 128
        val pixels = IntArray(size * size)
        val white = parseArgb("#FFFFFF")
        val cyan = parseArgb("#39C5BB")
        val total = size * size
        val cyanCount = (total * 0.25).toInt()
        for (i in 0 until total) {
            pixels[i] = if (i < cyanCount) cyan else white
        }

        val extracted = extractCoverColorFromArgbPixels(pixels)
        assertNotNull(extracted)
        assertFalse(extracted.isAchromatic, "25% cyan artwork should be chromatic")
        val targetHue = Hct.fromInt(cyan).hue
        val actualHue = Hct.fromInt(parseArgb(extracted.hex)).hue
        assertTrue(
            hueDiff(actualHue, targetHue) < 25.0,
            "Expected hue near cyan ($targetHue), got ${extracted.hex} (hue=$actualHue)"
        )
    }

    @Test
    fun grayscaleAndNoisyMonochromeDetectedAsAchromatic() {
        val size = 128
        val pixels = IntArray(size * size)
        val total = size * size
        for (i in 0 until total) {
            val v = if (i % 2 == 0) 0x22 else 0xDD
            pixels[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        // Inject < 2% chromatic JPEG-like fringe pixels
        val fringe = parseArgb("#4477AA")
        val fringeCount = (total * 0.012).toInt()
        for (i in 0 until fringeCount) {
            pixels[i] = fringe
        }

        val extracted = extractCoverColorFromArgbPixels(pixels)
        assertNotNull(extracted)
        assertTrue(extracted.isAchromatic, "Grayscale with <2% noise should be detected as achromatic, got $extracted")
        assertNotEquals("#4285F4", extracted.hex.uppercase(), "Must never fall back to Google Blue")
        val hct = Hct.fromInt(parseArgb(extracted.hex))
        assertTrue(hct.chroma < 5.0, "Achromatic preview hex should be neutral gray, got chroma=${hct.chroma}")
    }

    @Test
    fun lastCoverColorStatePersistsInDeviceKvAndDefaultVariantIsTonalSpot() {
        val defaults = AppSettings()
        assertEquals("tonalSpot", defaults.colorVariant)

        val tmpDir = Files.createTempDirectory("yoiya_cover_color_test").toFile()
        val db = LocalDb(tmpDir)
        try {
            val dbDefaults = AppSettings.fromJson(db.getSettings())
            assertEquals("tonalSpot", dbDefaults.colorVariant)

            val saved = LastCoverColorState(
                projectId = "song_001",
                title = "砂の惑星",
                coverUrl = "/covers/song_001.jpg",
                seedHex = "#39C5BB",
                isAchromatic = false
            )
            db.setDeviceKv("last_cover_color_state", saved.toJson().toString())

            val raw = db.getDeviceKv("last_cover_color_state")
            assertNotNull(raw)
            val restored = LastCoverColorState.fromJson(JsonParser.parseString(raw).asJsonObject)
            assertEquals(saved, restored)
        } finally {
            db.close()
            tmpDir.deleteRecursively()
        }
    }
}
