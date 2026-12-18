package com.colornest.app.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.colornest.app.data.export.PsdPreview
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.data.model.DuplicateEntry
import com.colornest.app.data.model.DuplicateGroup
import com.colornest.app.data.model.DuplicateMatchType
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import kotlin.math.abs

object DuplicateScanner {

    private data class ImageFingerprint(
        val illustration: IllustrationEntity,
        val fileSizeBytes: Long,
        val sha256: String,
        val dHash: Long?,
        val aspectRatio: Float?
    )

    suspend fun findDuplicateGroups(
        illustrations: List<IllustrationEntity>,
        onProgress: suspend (scanned: Int, total: Int) -> Unit
    ): List<DuplicateGroup> {
        val total = illustrations.size
        val fingerprints = ArrayList<ImageFingerprint>(total)

        for ((index, item) in illustrations.withIndex()) {
            currentCoroutineContext().ensureActive()
            onProgress(index + 1, total)

            if (item.localImagePath.isBlank()) continue
            val file = File(item.localImagePath)
            if (!file.exists() || !file.isFile) continue

            val size = file.length()
            val sha256 = computeSha256(file) ?: continue
            val (dHash, aspect) = computeDHashAndAspect(file)
            fingerprints.add(
                ImageFingerprint(
                    illustration = item,
                    fileSizeBytes = size,
                    sha256 = sha256,
                    dHash = dHash,
                    aspectRatio = aspect
                )
            )
        }

        // Scan originals separately from User Gallery copies so intentional copies aren't flagged against originals
        val originals = fingerprints.filter { !it.illustration.isCopy }
        val copies = fingerprints.filter { it.illustration.isCopy }

        val groups = mutableListOf<DuplicateGroup>()
        groups.addAll(clusterPartition(originals, prefix = "orig"))
        groups.addAll(clusterPartition(copies, prefix = "copy"))
        return groups
    }

    private fun clusterPartition(
        items: List<ImageFingerprint>,
        prefix: String
    ): List<DuplicateGroup> {
        if (items.size < 2) return emptyList()

        val result = mutableListOf<DuplicateGroup>()
        val usedIds = mutableSetOf<Long>()

        // 1. Exact SHA-256 matches
        val bySha = items.groupBy { it.sha256 }
        bySha.values
            .filter { it.size >= 2 }
            .forEachIndexed { idx, groupItems ->
                groupItems.forEach { usedIds.add(it.illustration.id) }
                result.add(
                    buildGroup(
                        groupId = "${prefix}_exact_$idx",
                        matchType = DuplicateMatchType.EXACT,
                        members = groupItems
                    )
                )
            }

        // 2. Perceptual dHash visual matches among remaining items
        val remaining = items.filter { it.illustration.id !in usedIds && it.dHash != null && it.dHash != 0L }
        val visitedVisual = mutableSetOf<Long>()

        for (i in remaining.indices) {
            val anchor = remaining[i]
            if (anchor.illustration.id in visitedVisual) continue

            val cluster = mutableListOf(anchor)
            val anchorHash = anchor.dHash ?: continue
            val anchorRatio = anchor.aspectRatio

            for (j in (i + 1) until remaining.size) {
                val candidate = remaining[j]
                if (candidate.illustration.id in visitedVisual) continue
                val candidateHash = candidate.dHash ?: continue
                val candidateRatio = candidate.aspectRatio

                if (anchorRatio != null && candidateRatio != null && abs(anchorRatio - candidateRatio) > 0.15f) {
                    continue
                }
                if (hammingDistance(anchorHash, candidateHash) <= 2) {
                    cluster.add(candidate)
                }
            }

            if (cluster.size >= 2) {
                cluster.forEach { visitedVisual.add(it.illustration.id) }
                result.add(
                    buildGroup(
                        groupId = "${prefix}_visual_${result.size}",
                        matchType = DuplicateMatchType.VISUAL,
                        members = cluster
                    )
                )
            }
        }

        return result
    }

    private fun buildGroup(
        groupId: String,
        matchType: DuplicateMatchType,
        members: List<ImageFingerprint>
    ): DuplicateGroup {
        val sorted = members.sortedWith(
            compareByDescending<ImageFingerprint> { it.illustration.isFavorite }
                .thenByDescending { it.illustration.colorPaletteJson.isNotBlank() }
                .thenByDescending { !it.illustration.driveImageId.isNullOrBlank() }
                .thenByDescending { it.illustration.shareCount }
                .thenBy { it.illustration.timestamp }
                .thenBy { it.illustration.id }
        )

        val entries = sorted.mapIndexed { idx, fp ->
            DuplicateEntry(
                illustration = fp.illustration,
                fileSizeBytes = fp.fileSizeBytes,
                matchType = matchType,
                isRecommendedKeep = idx == 0
            )
        }
        return DuplicateGroup(
            groupId = groupId,
            matchType = matchType,
            entries = entries
        )
    }

    private fun computeSha256(file: File): String? {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16 * 1024)
            FileInputStream(file).use { input ->
                var read = input.read(buffer)
                while (read != -1) {
                    digest.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    private fun computeDHashAndAspect(file: File): Pair<Long?, Float?> {
        var sampledBitmap: Bitmap? = null
        var scaledBitmap: Bitmap? = null
        return try {
            if (file.extension.equals("psd", ignoreCase = true)) {
                sampledBitmap = PsdPreview.decode(file) ?: return null to null
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val origW = bounds.outWidth
                val origH = bounds.outHeight
                if (origW <= 0 || origH <= 0) return null to null
                val maxDim = maxOf(origW, origH)
                var sampleSize = 1
                while (maxDim / sampleSize > 128) sampleSize *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                sampledBitmap = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null to null
            }
            val aspectRatio = sampledBitmap!!.width.toFloat() / sampledBitmap!!.height.toFloat()
            scaledBitmap = Bitmap.createScaledBitmap(sampledBitmap!!, 9, 8, true)

            var hash = 0L
            var minLuma = 255
            var maxLuma = 0
            val lumaGrid = IntArray(9 * 8)

            for (y in 0 until 8) {
                for (x in 0 until 9) {
                    val pixel = scaledBitmap.getPixel(x, y)
                    val a = Color.alpha(pixel)
                    val invA = 255 - a
                    val r = (Color.red(pixel) * a + 255 * invA) / 255
                    val g = (Color.green(pixel) * a + 255 * invA) / 255
                    val b = (Color.blue(pixel) * a + 255 * invA) / 255
                    val luma = (r * 299 + g * 587 + b * 114) / 1000
                    lumaGrid[y * 9 + x] = luma
                    if (luma < minLuma) minLuma = luma
                    if (luma > maxLuma) maxLuma = luma
                }
            }

            // Skip nearly-blank images from perceptual collisions
            if (maxLuma - minLuma < 8) {
                return null to aspectRatio
            }

            var bit = 0
            for (y in 0 until 8) {
                for (x in 0 until 8) {
                    val left = lumaGrid[y * 9 + x]
                    val right = lumaGrid[y * 9 + x + 1]
                    if (left > right) {
                        hash = hash or (1L shl bit)
                    }
                    bit++
                }
            }

            hash to aspectRatio
        } catch (_: Exception) {
            null to null
        } finally {
            if (scaledBitmap != null && scaledBitmap !== sampledBitmap) {
                scaledBitmap.recycle()
            }
            sampledBitmap?.recycle()
        }
    }

    internal fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)
}
