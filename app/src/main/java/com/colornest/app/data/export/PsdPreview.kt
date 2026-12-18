package com.colornest.app.data.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.LruCache
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.max

/**
 * Decodes ColorNest PSD composites (raw or PackBits RLE, RGB or Grayscale) as well as
 * raster artwork files (PNG/JPEG/WebP), and adapts line art for the active UI theme:
 * crisp white lines over dark surfaces in dark mode, and crisp black lines over white
 * surfaces in light mode, while keeping colored fills and transparency intact.
 */
object PsdPreview {
    private val displayCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private fun cacheKey(file: File, isDarkTheme: Boolean, maxDimensionPx: Int): String =
        "${file.absolutePath}:${file.length()}:${file.lastModified()}:$isDarkTheme:$maxDimensionPx"

    fun getCachedDisplayBitmap(
        file: File,
        isDarkTheme: Boolean = false,
        maxDimensionPx: Int = 0
    ): Bitmap? {
        if (!file.isFile) return null
        return displayCache.get(cacheKey(file, isDarkTheme, maxDimensionPx))
            ?.takeUnless { it.isRecycled }
    }

    /** Returns an in-memory theme-adapted preview; no PNG is written to storage. */
    fun bitmapForDisplay(
        file: File,
        isDarkTheme: Boolean = false,
        maxDimensionPx: Int = 0
    ): Bitmap? {
        if (!file.isFile) return null
        val key = cacheKey(file, isDarkTheme, maxDimensionPx)
        displayCache.get(key)?.takeUnless { it.isRecycled }?.let { return it }
        val bitmap = decode(file, isDarkTheme, maxDimensionPx) ?: return null
        displayCache.put(key, bitmap)
        return bitmap
    }

    /**
     * Decodes the PSD's actual merged composite without theme adaptation.
     * Use this for file exports and interoperability; display previews must not
     * be used as an export source because they intentionally remove/recolor ink.
     */
    fun decodeMergedComposite(file: File, maxDimensionPx: Int = 0): Bitmap? {
        if (!file.isFile) return null
        return if (isPsdFile(file)) {
            decodePsdRawBitmap(file, maxDimensionPx)
        } else {
            decodeRasterRawBitmap(file, maxDimensionPx)
        }
    }

    fun decode(
        file: File,
        isDarkTheme: Boolean = false,
        maxDimensionPx: Int = 0
    ): Bitmap? {
        if (!file.isFile) return null
        val raw = if (isPsdFile(file)) {
            decodePsdRawBitmap(file, maxDimensionPx)
        } else {
            decodeRasterRawBitmap(file, maxDimensionPx)
        } ?: return null

        return try {
            adaptBitmapForTheme(raw, isDarkTheme)
        } finally {
            if (!raw.isRecycled) raw.recycle()
        }
    }

    fun adaptBitmapForTheme(source: Bitmap, isDarkTheme: Boolean): Bitmap {
        val width = source.width.coerceAtLeast(1)
        val height = source.height.coerceAtLeast(1)
        val argbSource = if (source.config == Bitmap.Config.ARGB_8888) {
            source
        } else {
            source.copy(Bitmap.Config.ARGB_8888, false)
        }
        val pixels = IntArray(width * height)
        try {
            argbSource.getPixels(pixels, 0, width, 0, 0, width, height)
        } finally {
            if (argbSource !== source && !argbSource.isRecycled) {
                argbSource.recycle()
            }
        }
        adaptPixelsForTheme(pixels, isDarkTheme)
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    /**
     * Converts straight ARGB pixel buffer into theme-ready display pixels:
     * - Transparent pixels remain transparent.
     * - Colored artwork fills (User Gallery copies) keep their original colors.
     * - Neutral/dark ink lines render as pure white (#FFFFFF) in dark mode or
     *   pure black (#000000) in light mode with smooth anti-aliased alpha.
     * - White and near-white paper turns transparent so the preview surface shows cleanly.
     */
    fun adaptPixelsForTheme(pixels: IntArray, isDarkTheme: Boolean) {
        val lineRgb = if (isDarkTheme) 0x00FFFFFF else 0x00000000
        for (i in pixels.indices) {
            val p = pixels[i]
            val srcA = (p ushr 24) and 0xFF
            if (srcA == 0) {
                pixels[i] = Color.TRANSPARENT
                continue
            }

            val r = (p ushr 16) and 0xFF
            val g = (p ushr 8) and 0xFF
            val b = p and 0xFF

            val maxC = maxOf(r, g, b)
            val minC = minOf(r, g, b)
            val sat = maxC - minC
            val rawLuma = (299 * r + 587 * g + 114 * b) / 1000

            // Treat distinctly colored fills separately, while still converting slightly tinted dark ink.
            val isNeutralOrDarkInk = sat <= 40 || (rawLuma < 85 && sat < 70)
            if (!isNeutralOrDarkInk) {
                pixels[i] = p
                continue
            }

            val alpha = if (srcA < 255) {
                // Pre-cleaned transparent line art: preserve smooth edge alpha while dropping near-white halo.
                if (rawLuma >= 230) {
                    0
                } else {
                    val lumaAlpha = ((230 - rawLuma) * 255 / 150).coerceIn(0, 255)
                    (srcA * lumaAlpha) / 255
                }
            } else {
                // Opaque image / PSD merged composite over paper.
                if (rawLuma >= 230) {
                    0
                } else {
                    ((230 - rawLuma) * 255 / 150).coerceIn(0, 255)
                }
            }

            pixels[i] = if (alpha <= 0) {
                Color.TRANSPARENT
            } else {
                (alpha shl 24) or lineRgb
            }
        }
    }

    private fun isPsdFile(file: File): Boolean {
        if (file.extension.equals("psd", ignoreCase = true)) return true
        return try {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() < 4L) return false
                val sig = ByteArray(4)
                raf.readFully(sig)
                String(sig, Charsets.US_ASCII) == "8BPS"
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun decodeRasterRawBitmap(file: File, maxDimensionPx: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w <= 0 || h <= 0) return null

            var sampleSize = 1
            if (maxDimensionPx > 0) {
                val largest = max(w, h)
                while (largest / (sampleSize * 2) >= maxDimensionPx) {
                    sampleSize *= 2
                }
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            downsampleIfNeeded(decoded, maxDimensionPx)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodePsdRawBitmap(psd: File, maxDimensionPx: Int): Bitmap? {
        return try {
            RandomAccessFile(psd, "r").use { file ->
                if (file.length() < 26L) return null
                val header = ByteArray(26)
                file.readFully(header)
                if (String(header, 0, 4, Charsets.US_ASCII) != "8BPS") return null
                val version = u16(header, 4)
                if (version != 1) return null
                val channels = u16(header, 12)
                val height = u32(header, 14)
                val width = u32(header, 18)
                val depth = u16(header, 22)
                val mode = u16(header, 24)
                val validMode = (mode == 3 && channels >= 3) || (mode == 1 && channels >= 1)
                if (!validMode || depth != 8 || width <= 0 || height <= 0 ||
                    width.toLong() * height.toLong() > 25_000_000L
                ) {
                    return null
                }

                file.seek(26)
                skipSection(file) // Color Mode Data
                skipSection(file) // Image Resources
                skipSection(file) // Layer and Mask Info

                val compression = file.readUnsignedShort()
                val pixelCount = width * height
                val readChannels = when (mode) {
                    1 -> minOf(channels, 2) // Grayscale (+ optional Alpha)
                    else -> minOf(channels, 4) // RGB (+ optional Alpha)
                }

                val planeData: Array<ByteArray> = when (compression) {
                    0 -> Array(readChannels) {
                        ByteArray(pixelCount).also { file.readFully(it) }
                    }
                    1 -> {
                        val rowByteCounts = IntArray(channels * height)
                        for (idx in rowByteCounts.indices) {
                            rowByteCounts[idx] = file.readUnsignedShort()
                        }
                        Array(readChannels) { ch ->
                            val channelBytes = ByteArray(pixelCount)
                            val rowStart = ch * height
                            for (row in 0 until height) {
                                val compressedLen = rowByteCounts[rowStart + row]
                                val compressedRow = ByteArray(compressedLen)
                                file.readFully(compressedRow)
                                decodePackBitsRow(
                                    src = compressedRow,
                                    dst = channelBytes,
                                    dstOffset = row * width,
                                    expectedWidth = width
                                )
                            }
                            channelBytes
                        }
                    }
                    else -> return null
                }

                val pixels = IntArray(pixelCount)
                if (mode == 1) {
                    val gray = planeData[0]
                    val alphaPlane = if (readChannels >= 2) planeData[1] else null
                    for (i in 0 until pixelCount) {
                        val v = gray[i].toInt() and 255
                        val a = alphaPlane?.let { it[i].toInt() and 255 } ?: 255
                        pixels[i] = Color.argb(a, v, v, v)
                    }
                } else {
                    val red = planeData[0]
                    val green = planeData[1]
                    val blue = planeData[2]
                    val alphaPlane = if (readChannels >= 4) planeData[3] else null
                    for (i in 0 until pixelCount) {
                        val r = red[i].toInt() and 255
                        val g = green[i].toInt() and 255
                        val b = blue[i].toInt() and 255
                        val a = alphaPlane?.let { it[i].toInt() and 255 } ?: 255
                        pixels[i] = Color.argb(a, r, g, b)
                    }
                }

                val full = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
                downsampleIfNeeded(full, maxDimensionPx)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun downsampleIfNeeded(source: Bitmap, maxDimensionPx: Int): Bitmap {
        if (maxDimensionPx <= 0) return source
        val largest = max(source.width, source.height)
        if (largest <= maxDimensionPx || largest <= 0) return source
        val scale = maxDimensionPx.toFloat() / largest.toFloat()
        val targetW = (source.width * scale).toInt().coerceAtLeast(1)
        val targetH = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, targetW, targetH, true)
        if (scaled !== source && !source.isRecycled) {
            source.recycle()
        }
        return scaled
    }

    internal fun decodePackBitsRow(
        src: ByteArray,
        dst: ByteArray,
        dstOffset: Int,
        expectedWidth: Int
    ) {
        var s = 0
        var d = 0
        while (s < src.size && d < expectedWidth) {
            val header = src[s++].toInt() // signed byte: -128..127
            when {
                header in 0..127 -> {
                    val count = header + 1
                    val copyLen = minOf(count, src.size - s, expectedWidth - d)
                    System.arraycopy(src, s, dst, dstOffset + d, copyLen)
                    s += count
                    d += copyLen
                }
                header in -127..-1 -> {
                    if (s >= src.size) break
                    val count = 1 - header
                    val value = src[s++]
                    val fillLen = minOf(count, expectedWidth - d)
                    for (k in 0 until fillLen) {
                        dst[dstOffset + d + k] = value
                    }
                    d += fillLen
                }
                else -> {
                    // -128 is a PackBits no-op
                }
            }
        }
    }

    private fun skipSection(file: RandomAccessFile) {
        val length = file.readInt().toLong() and 0xffffffffL
        file.seek(file.filePointer + length)
    }

    private fun u16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 255) shl 8) or (bytes[offset + 1].toInt() and 255)

    private fun u32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 255) shl 24) or
            ((bytes[offset + 1].toInt() and 255) shl 16) or
            ((bytes[offset + 2].toInt() and 255) shl 8) or
            (bytes[offset + 3].toInt() and 255)
}
