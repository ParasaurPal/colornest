package com.colornest.app.data.repository

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min

/**
 * Strips white and near-white backgrounds from coloring book illustrations,
 * turning paper/background pixels fully transparent (0x00000000) while
 * keeping black/dark line art opaque and de-haloed along anti-aliased edges.
 */
object ImageBackgroundCleaner {

    private const val NEAR_WHITE_LUMA_CUTOFF = 200
    private const val NEAR_WHITE_MIN_CHANNEL_CUTOFF = 180
    private const val NEUTRAL_CHROMA_MAX = 38
    private const val OPAQUE_LINE_LUMA_CUTOFF = 80

    fun removeWhiteAndMakeTransparent(bitmap: Bitmap) {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return

        bitmap.setHasAlpha(true)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        stripWhiteAndNearWhiteFromPixels(pixels)
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    /**
     * Pure-Kotlin pixel processor operating on straight (unpremultiplied) ARGB ints.
     */
    fun stripWhiteAndNearWhiteFromPixels(pixels: IntArray) {
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val srcA = (pixel ushr 24) and 0xFF
            if (srcA == 0) {
                pixels[i] = 0
                continue
            }

            val rawR = (pixel ushr 16) and 0xFF
            val rawG = (pixel ushr 8) and 0xFF
            val rawB = pixel and 0xFF

            // Evaluate effective color over white if the source had partial transparency
            val effR: Int
            val effG: Int
            val effB: Int
            if (srcA == 255) {
                effR = rawR
                effG = rawG
                effB = rawB
            } else {
                val invA = 255 - srcA
                effR = (rawR * srcA + 255 * invA) / 255
                effG = (rawG * srcA + 255 * invA) / 255
                effB = (rawB * srcA + 255 * invA) / 255
            }

            val minC = min(effR, min(effG, effB))
            val maxC = max(effR, max(effG, effB))
            val chroma = maxC - minC
            val luma = (299 * effR + 587 * effG + 114 * effB) / 1000

            when {
                // Pure white, off-white, cream paper, and light-gray noise -> completely transparent
                chroma <= NEUTRAL_CHROMA_MAX &&
                    (luma >= NEAR_WHITE_LUMA_CUTOFF || minC >= NEAR_WHITE_MIN_CHANNEL_CUTOFF) -> {
                    pixels[i] = 0
                }
                // Dark line art -> fully opaque (preserving existing source alpha if any)
                luma <= OPAQUE_LINE_LUMA_CUTOFF -> {
                    pixels[i] = (srcA shl 24) or (rawR shl 16) or (rawG shl 8) or rawB
                }
                // Mid-tone neutral gray -> smooth anti-aliased edge, un-blended from white paper
                chroma <= NEUTRAL_CHROMA_MAX -> {
                    val t = (NEAR_WHITE_LUMA_CUTOFF - luma).toFloat() /
                        (NEAR_WHITE_LUMA_CUTOFF - OPAQUE_LINE_LUMA_CUTOFF).toFloat()
                    val edgeAlpha = (t * 255f).toInt().coerceIn(0, 255)
                    val finalAlpha = if (srcA == 255) edgeAlpha else (edgeAlpha * srcA) / 255
                    if (finalAlpha <= 0) {
                        pixels[i] = 0
                    } else {
                        val aFloat = edgeAlpha / 255f
                        val invAFloat = 1f - aFloat
                        val outR = ((effR - 255f * invAFloat) / aFloat).toInt().coerceIn(0, 255)
                        val outG = ((effG - 255f * invAFloat) / aFloat).toInt().coerceIn(0, 255)
                        val outB = ((effB - 255f * invAFloat) / aFloat).toInt().coerceIn(0, 255)
                        pixels[i] = (finalAlpha shl 24) or (outR shl 16) or (outG shl 8) or outB
                    }
                }
                // Distinctly colored non-white artwork -> keep intact
                else -> {
                    pixels[i] = (srcA shl 24) or (rawR shl 16) or (rawG shl 8) or rawB
                }
            }
        }
    }

    /**
     * Quick heuristic to detect if an existing image on disk still has an opaque
     * white or near-white background that should be stripped.
     */
    fun needsWhiteRemoval(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false

        val stepX = max(1, w / 32)
        val stepY = max(1, h / 32)
        var sampled = 0
        var opaqueNearWhite = 0

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                val a = (pixel ushr 24) and 0xFF
                if (a >= 200) {
                    val r = (pixel ushr 16) and 0xFF
                    val g = (pixel ushr 8) and 0xFF
                    val b = pixel and 0xFF
                    val minC = min(r, min(g, b))
                    val maxC = max(r, max(g, b))
                    val chroma = maxC - minC
                    val luma = (299 * r + 587 * g + 114 * b) / 1000
                    if (chroma <= NEUTRAL_CHROMA_MAX &&
                        (luma >= NEAR_WHITE_LUMA_CUTOFF || minC >= NEAR_WHITE_MIN_CHANNEL_CUTOFF)
                    ) {
                        opaqueNearWhite++
                    }
                }
                sampled++
                x += stepX
            }
            y += stepY
        }

        if (sampled == 0) return false
        return opaqueNearWhite * 100 >= sampled * 4 // >= 4% of sampled points are opaque white/near-white
    }

    /**
     * Returns true when an illustration is uncolored line art (negligible colorful fills),
     * so automated cleanup won't disturb user-colored copies with white highlights.
     */
    fun isMostlyUncoloredLineArt(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return true

        val stepX = max(1, w / 32)
        val stepY = max(1, h / 32)
        var opaqueSamples = 0
        var colorfulSamples = 0

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val pixel = bitmap.getPixel(x, y)
                val a = (pixel ushr 24) and 0xFF
                if (a >= 128) {
                    opaqueSamples++
                    val r = (pixel ushr 16) and 0xFF
                    val g = (pixel ushr 8) and 0xFF
                    val b = pixel and 0xFF
                    val chroma = max(r, max(g, b)) - min(r, min(g, b))
                    if (chroma > 48) {
                        colorfulSamples++
                    }
                }
                x += stepX
            }
            y += stepY
        }

        if (opaqueSamples == 0) return true
        return colorfulSamples * 100 < opaqueSamples * 5
    }

    /**
     * Composites a transparent line-art bitmap onto solid white paper so AI vision
     * models (and JPEG compressors without alpha) see crisp black lines on white.
     */
    fun compositeOnWhite(source: Bitmap): Bitmap {
        val whiteBacked = Bitmap.createBitmap(
            source.width.coerceAtLeast(1),
            source.height.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(whiteBacked)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, 0f, 0f, null)
        return whiteBacked
    }
}
