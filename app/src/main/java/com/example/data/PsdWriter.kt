package com.example.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin writer for layered Adobe Photoshop (.psd) v1 8-bit RGB files.
 * Builds the exact 3-layer stack used by ColorNest:
 *   1. White Background (normal)
 *   2. Blank Coloring Layer (normal, transparent)
 *   3. Line Art / Colored Artwork (multiply, transparent paper)
 * Plus a flattened white-background RGB composite preview for broad app compatibility.
 */
object PsdWriter {
    fun writeColoringPsd(artwork: Bitmap, isColoredCopy: Boolean): ByteArray {
        val src = ImageProcessor.constrainSize(artwork, 2000)
        val w = src.width
        val h = src.height
        val count = w * h

        val pixels = IntArray(count)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val artA = ByteArray(count)
        val artR = ByteArray(count)
        val artG = ByteArray(count)
        val artB = ByteArray(count)
        for (i in 0 until count) {
            val px = pixels[i]
            artA[i] = Color.alpha(px).toByte()
            artR[i] = Color.red(px).toByte()
            artG[i] = Color.green(px).toByte()
            artB[i] = Color.blue(px).toByte()
        }

        val whiteChannel = ByteArray(count) { 0xFF.toByte() }
        val zeroChannel = ByteArray(count)

        val layers = listOf(
            PsdLayer(
                name = "White Background",
                blendMode = "norm",
                channels = listOf(-1 to whiteChannel, 0 to whiteChannel, 1 to whiteChannel, 2 to whiteChannel)
            ),
            PsdLayer(
                name = "Blank Coloring Layer",
                blendMode = "norm",
                channels = listOf(-1 to zeroChannel, 0 to zeroChannel, 1 to zeroChannel, 2 to zeroChannel)
            ),
            PsdLayer(
                name = if (isColoredCopy) "Colored Artwork" else "Line Art",
                blendMode = "mul ",
                channels = listOf(-1 to artA, 0 to artR, 1 to artG, 2 to artB)
            )
        )

        // Build flattened preview composited on white
        val composite = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(composite).apply {
            drawColor(Color.WHITE)
            drawBitmap(src, 0f, 0f, null)
        }
        val compPixels = IntArray(count)
        composite.getPixels(compPixels, 0, w, 0, 0, w, h)
        composite.recycle()
        if (src !== artwork) src.recycle()

        val compR = ByteArray(count)
        val compG = ByteArray(count)
        val compB = ByteArray(count)
        for (i in 0 until count) {
            val px = compPixels[i]
            compR[i] = Color.red(px).toByte()
            compG[i] = Color.green(px).toByte()
            compB[i] = Color.blue(px).toByte()
        }

        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        // 1. File Header (26 bytes)
        dos.writeBytes("8BPS")
        dos.writeShort(1)          // Version 1 (PSD)
        dos.write(ByteArray(6))    // Reserved
        dos.writeShort(3)          // Composite channels (RGB)
        dos.writeInt(h)            // Height
        dos.writeInt(w)            // Width
        dos.writeShort(8)          // Depth: 8 bits
        dos.writeShort(3)          // Color mode: RGB

        // 2. Color Mode Data Section (empty)
        dos.writeInt(0)

        // 3. Image Resources Section (empty)
        dos.writeInt(0)

        // 4. Layer and Mask Information Section
        val layerInfo = buildLayerInfo(w, h, layers)
        dos.writeInt(layerInfo.size + 8) // length of Layer Info block (4 + data) + Global Mask Info (4)
        dos.writeInt(layerInfo.size)     // length of Layer Info block
        dos.write(layerInfo)
        dos.writeInt(0)                  // Global layer mask info length (required by PSD spec)

        // 5. Image Data Section (flattened RGB composite, uncompressed raw = 0)
        dos.writeShort(0)
        dos.write(compR)
        dos.write(compG)
        dos.write(compB)
        dos.flush()
        return baos.toByteArray()
    }

    private data class PsdLayer(
        val name: String,
        val blendMode: String,
        val channels: List<Pair<Int, ByteArray>>
    )

    private fun buildLayerInfo(width: Int, height: Int, layers: List<PsdLayer>): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        dos.writeShort(layers.size)

        // Layer records
        for (layer in layers) {
            dos.writeInt(0)          // top
            dos.writeInt(0)          // left
            dos.writeInt(height)     // bottom
            dos.writeInt(width)      // right
            dos.writeShort(layer.channels.size)

            for ((channelId, data) in layer.channels) {
                dos.writeShort(channelId)
                dos.writeInt(data.size + 2) // 2-byte compression flag + raw bytes
            }

            dos.writeBytes("8BIM")
            dos.writeBytes(layer.blendMode)
            dos.writeByte(255)       // opacity
            dos.writeByte(0)         // clipping
            dos.writeByte(0)         // flags (visible)
            dos.writeByte(0)         // filler

            val extra = buildLayerExtraData(layer.name)
            dos.writeInt(extra.size)
            dos.write(extra)
        }

        // Channel image data (uncompressed = 0)
        for (layer in layers) {
            for ((_, data) in layer.channels) {
                dos.writeShort(0)
                dos.write(data)
            }
        }

        dos.flush()
        val bytes = baos.toByteArray()
        // Pad Layer Info length to even byte boundary
        return if (bytes.size % 2 != 0) bytes + byteArrayOf(0) else bytes
    }

    private fun buildLayerExtraData(name: String): ByteArray {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeInt(0) // Layer mask data length
        dos.writeInt(0) // Layer blending ranges length

        // Pascal string padded to multiple of 4 bytes
        val nameBytes = name.toByteArray(StandardCharsets.ISO_8859_1)
        val clampedLen = nameBytes.size.coerceAtMost(255)
        dos.writeByte(clampedLen)
        dos.write(nameBytes, 0, clampedLen)
        val total = 1 + clampedLen
        val pad = (4 - (total % 4)) % 4
        repeat(pad) { dos.writeByte(0) }

        dos.flush()
        return baos.toByteArray()
    }
}
