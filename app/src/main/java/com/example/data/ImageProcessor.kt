package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class VisualFingerprint(
    val hash: Long?,
    val aspect: Double?
)

object ImageProcessor {
    private const val PAPER_CUTOFF = 200.0
    private const val INK_CUTOFF = 80.0
    private const val NEUTRAL_CHROMA = 38
    private const val MAX_PIXELS = 40_000_000L
    private const val MAX_DIMENSION = 2400

    /**
     * Removes neutral white/near-white paper while preserving colored details and smooth alpha edges.
     * Matches ColorNest web's psdExport.ts extraction algorithm.
     */
    fun stripPaperToTransparent(source: Bitmap): Bitmap {
        val scaled = constrainSize(source, MAX_DIMENSION)
        val width = scaled.width
        val height = scaled.height
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)

        val out = IntArray(pixels.size)
        for (i in pixels.indices) {
            val px = pixels[i]
            val a = Color.alpha(px)
            if (a == 0) {
                out[i] = 0
                continue
            }
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            val minC = min(r, min(g, b))
            val maxC = max(r, max(g, b))

            if (maxC - minC > NEUTRAL_CHROMA) {
                out[i] = px
                continue
            }

            val effR = (r * a + 255 * (255 - a)) / 255.0
            val effG = (g * a + 255 * (255 - a)) / 255.0
            val effB = (b * a + 255 * (255 - a)) / 255.0
            val luma = 0.299 * effR + 0.587 * effG + 0.114 * effB

            when {
                luma >= PAPER_CUTOFF -> out[i] = 0
                luma <= INK_CUTOFF -> out[i] = px
                else -> {
                    val coverage = (PAPER_CUTOFF - luma) / (PAPER_CUTOFF - INK_CUTOFF)
                    val outA = (coverage * a).roundToInt().coerceIn(0, 255)
                    val outR = ((effR - 255.0 * (1.0 - coverage)) / coverage).roundToInt().coerceIn(0, 255)
                    val outG = ((effG - 255.0 * (1.0 - coverage)) / coverage).roundToInt().coerceIn(0, 255)
                    val outB = ((effB - 255.0 * (1.0 - coverage)) / coverage).roundToInt().coerceIn(0, 255)
                    out[i] = Color.argb(outA, outR, outG, outB)
                }
            }
        }

        val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        result.setPixels(out, 0, width, 0, 0, width, height)
        if (scaled !== source) scaled.recycle()
        return result
    }

    /** Returns true when at least 4% of sampled pixels are opaque white or near-white paper. */
    fun hasOpaqueWhiteBackground(bitmap: Bitmap): Boolean {
        if (bitmap.width == 0 || bitmap.height == 0) return false
        val sampleW = min(64, bitmap.width)
        val sampleH = min(64, bitmap.height)
        val sample = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, true)
        val pixels = IntArray(sampleW * sampleH)
        sample.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
        if (sample !== bitmap) sample.recycle()

        var opaqueNearWhite = 0
        for (px in pixels) {
            val a = Color.alpha(px)
            if (a >= 200) {
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val chroma = max(r, max(g, b)) - min(r, min(g, b))
                val luma = 0.299 * r + 0.587 * g + 0.114 * b
                if (chroma <= NEUTRAL_CHROMA && luma >= PAPER_CUTOFF) {
                    opaqueNearWhite++
                }
            }
        }
        return opaqueNearWhite * 100 >= pixels.size * 4
    }

    fun constrainSize(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim && w.toLong() * h.toLong() <= MAX_PIXELS) {
            return bitmap
        }
        val scale = maxDim.toFloat() / max(w, h).toFloat()
        val newW = max(1, (w * scale).roundToInt())
        val newH = max(1, (h * scale).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    fun encodePngBytes(bitmap: Bitmap): ByteArray {
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
    }

    fun decodeBitmapSafe(bytes: ByteArray, maxDim: Int = MAX_DIMENSION): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
        return constrainSize(decoded, maxDim)
    }

    fun decodeFileSafe(path: String, maxDim: Int = MAX_DIMENSION): Bitmap? {
        val file = File(path)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(path, opts) ?: return null
        return constrainSize(decoded, maxDim)
    }

    /** Computes a flat-white composited bitmap for Gemini vision analysis so transparent black lines are clearly visible. */
    fun compositeOnWhiteForAi(path: String, maxDim: Int = 1024): Bitmap? {
        val src = decodeFileSafe(path, maxDim) ?: return null
        val target = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, 0f, 0f, null)
        src.recycle()
        return target
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** 9x8 difference hash (dHash) matching ColorNest web duplicate scanning. */
    fun computeFingerprint(path: String): VisualFingerprint {
        return try {
            val src = decodeFileSafe(path, 512) ?: return VisualFingerprint(null, null)
            val aspect = src.width.toDouble() / src.height.toDouble()
            // Composite on white so transparent PNG line art hashes accurately
            val flat = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            Canvas(flat).apply {
                drawColor(Color.WHITE)
                drawBitmap(src, 0f, 0f, null)
            }
            val tiny = Bitmap.createScaledBitmap(flat, 9, 8, true)
            src.recycle()
            flat.recycle()

            val pixels = IntArray(72)
            tiny.getPixels(pixels, 0, 9, 0, 0, 9, 8)
            tiny.recycle()

            val luma = IntArray(72)
            var minL = 255
            var maxL = 0
            for (i in 0 until 72) {
                val px = pixels[i]
                val v = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
                luma[i] = v
                if (v < minL) minL = v
                if (v > maxL) maxL = v
            }
            if (maxL - minL < 8) return VisualFingerprint(null, aspect)

            var hash = 0L
            var bit = 0
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    if (luma[y * 9 + x] > luma[y * 9 + x + 1]) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }
            VisualFingerprint(hash, aspect)
        } catch (_: Exception) {
            VisualFingerprint(null, null)
        }
    }

    fun buildDuplicateGroups(
        items: List<Art>,
        fingerprints: Map<String, VisualFingerprint>
    ): List<DuplicateGroup> {
        val result = mutableListOf<DuplicateGroup>()
        val subsets = listOf(
            items.filter { !it.copy },
            items.filter { it.copy }
        )
        val artComparator = compareByDescending<Art> { it.favorite }
            .thenByDescending { it.palette != null }
            .thenByDescending { it.shareCount }
            .thenBy { it.created }

        for (subset in subsets) {
            val used = mutableSetOf<String>()
            val exactGroups = subset.groupBy { it.hash }
            for (group in exactGroups.values) {
                if (group.size > 1) {
                    val sorted = group.sortedWith(artComparator)
                    result += DuplicateGroup(sorted, isExactOnly = true)
                    used += sorted.map { it.id }
                }
            }

            val remaining = subset.filter { it.id !in used && fingerprints[it.id]?.hash != null }
            val visited = mutableSetOf<String>()
            for (i in remaining.indices) {
                val anchor = remaining[i]
                if (anchor.id in visited) continue
                val fp = fingerprints[anchor.id] ?: continue
                val h1 = fp.hash ?: continue
                val group = mutableListOf(anchor)
                for (j in i + 1 until remaining.size) {
                    val cand = remaining[j]
                    if (cand.id in visited) continue
                    val other = fingerprints[cand.id] ?: continue
                    val h2 = other.hash ?: continue
                    if (fp.aspect != null && other.aspect != null && abs(fp.aspect - other.aspect) > 0.15) {
                        continue
                    }
                    val distance = java.lang.Long.bitCount(h1 xor h2)
                    if (distance <= 2) {
                        group += cand
                    }
                }
                if (group.size > 1) {
                    val sorted = group.sortedWith(artComparator)
                    result += DuplicateGroup(sorted, isExactOnly = sorted.all { it.hash == sorted.first().hash })
                    visited += sorted.map { it.id }
                }
            }
        }
        return result
    }

    /** Renders every page of a PDF document Uri using Android's native PdfRenderer. */
    suspend fun renderPdfPages(
        context: Context,
        uri: Uri,
        onPageRendered: suspend (pageIndex: Int, pageCount: Int, bitmap: Bitmap) -> Unit
    ) = withContext(Dispatchers.IO) {
        val tempFile = File.createTempFile("colornest_import_", ".pdf", context.cacheDir)
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempFile.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Could not open the selected PDF file.")

            ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    if (count == 0) throw IllegalStateException("This PDF contains no pages.")
                    for (i in 0 until count) {
                        renderer.openPage(i).use { page ->
                            val scale = min(1.8f, MAX_DIMENSION.toFloat() / max(page.width, page.height).toFloat())
                            val w = max(1, (page.width * scale).roundToInt())
                            val h = max(1, (page.height * scale).roundToInt())
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            onPageRendered(i + 1, count, bmp)
                            bmp.recycle()
                        }
                    }
                }
            }
        } finally {
            tempFile.delete()
        }
    }
}
