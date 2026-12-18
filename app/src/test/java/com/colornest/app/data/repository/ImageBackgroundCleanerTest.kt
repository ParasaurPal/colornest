package com.colornest.app.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageBackgroundCleanerTest {
    @Test
    fun removesPureAndNearWhiteNeutralPaper() {
        val pixels = intArrayOf(0xFFFFFFFF.toInt(), 0xFFE6E6E6.toInt())
        ImageBackgroundCleaner.stripWhiteAndNearWhiteFromPixels(pixels)
        assertEquals(0, pixels[0])
        assertEquals(0, pixels[1])
    }

    @Test
    fun preservesBrightColoredPixels() {
        val pixels = intArrayOf(
            0xFFFFE080.toInt(), // pale yellow
            0xFFFFBFE0.toInt(), // pale pink
            0xFFBFEAFF.toInt()  // pale blue
        )
        val original = pixels.copyOf()
        ImageBackgroundCleaner.stripWhiteAndNearWhiteFromPixels(pixels)
        assertTrue(pixels.contentEquals(original))
    }

    @Test
    fun keepsDarkInkOpaqueAndSoftensNeutralAntialiasing() {
        val pixels = intArrayOf(0xFF202020.toInt(), 0xFF969696.toInt())
        ImageBackgroundCleaner.stripWhiteAndNearWhiteFromPixels(pixels)
        assertEquals(0xFF202020.toInt(), pixels[0])
        val edgeAlpha = (pixels[1] ushr 24) and 0xFF
        assertTrue("Gray antialiasing should become partially transparent", edgeAlpha in 1..254)
    }

    @Test
    fun clearsAlreadyTransparentPixels() {
        val pixels = intArrayOf(0x00123456)
        ImageBackgroundCleaner.stripWhiteAndNearWhiteFromPixels(pixels)
        assertEquals(0, pixels[0])
    }
}
