package com.colornest.app.data.repository

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

object PsdExporter {

    /**
     * Bottom-to-top order required by the Adobe PSD Layer Info specification so that
     * Photoshop, Procreate, Krita, Clip Studio Paint, and GIMP display the stack
     * top-to-bottom as:
     *   Top:    Lines (transparent background + black/dark line art)
     *   Middle: Color (empty transparent layer for coloring)
     *   Bottom: White Background (solid white paper)
     */
    internal val LAYER_NAMES_BOTTOM_TO_TOP = listOf("White Background", "Color", "Lines")

    fun exportPsd(sourceBitmap: Bitmap, outputFile: File): Boolean {
        return try {
            val width = sourceBitmap.width
            val height = sourceBitmap.height
            if (width <= 0 || height <= 0) return false

            val bitmap = if (sourceBitmap.config != Bitmap.Config.ARGB_8888) {
                sourceBitmap.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                sourceBitmap
            }

            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            if (bitmap !== sourceBitmap) {
                bitmap.recycle()
            }

            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { fos ->
                writePsdFromPixels(width, height, pixels, fos)
            }
            outputFile.exists() && outputFile.length() > 0L
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    /**
     * Pure-Kotlin binary PSD writer operating on ARGB pixel data.
     * Always strips white/near-white background from the Lines layer so that
     * Lines (Top), Color (Middle), and White Background (Bottom) work cleanly.
     */
    fun writePsdFromPixels(
        width: Int,
        height: Int,
        argbPixels: IntArray,
        outputStream: OutputStream
    ) {
        require(width > 0 && height > 0) { "PSD dimensions must be positive." }
        val pixelCount = width * height
        require(argbPixels.size >= pixelCount) { "Pixel buffer smaller than width * height." }

        val cleanedPixels = argbPixels.copyOf(pixelCount)
        ImageBackgroundCleaner.stripWhiteAndNearWhiteFromPixels(cleanedPixels)

        // Layer 3 (Top, written last): Lines (transparent background + dark line art)
        val rLines = ByteArray(pixelCount)
        val gLines = ByteArray(pixelCount)
        val bLines = ByteArray(pixelCount)
        val aLines = ByteArray(pixelCount)

        // Layer 2 (Middle): Color (blank / transparent for coloring)
        val rColor = ByteArray(pixelCount)
        val gColor = ByteArray(pixelCount)
        val bColor = ByteArray(pixelCount)
        val aColor = ByteArray(pixelCount)

        // Layer 1 (Bottom, written first): White Background (solid white)
        val rBg = ByteArray(pixelCount) { 255.toByte() }
        val gBg = ByteArray(pixelCount) { 255.toByte() }
        val bBg = ByteArray(pixelCount) { 255.toByte() }
        val aBg = ByteArray(pixelCount) { 255.toByte() }

        // Composite preview channels (Lines over White Background) for Section 5
        val rComposite = ByteArray(pixelCount)
        val gComposite = ByteArray(pixelCount)
        val bComposite = ByteArray(pixelCount)

        for (i in 0 until pixelCount) {
            val p = cleanedPixels[i]
            val a = (p ushr 24) and 0xFF
            if (a == 0) {
                rLines[i] = 0
                gLines[i] = 0
                bLines[i] = 0
                aLines[i] = 0
                rComposite[i] = 255.toByte()
                gComposite[i] = 255.toByte()
                bComposite[i] = 255.toByte()
            } else {
                val r = (p ushr 16) and 0xFF
                val g = (p ushr 8) and 0xFF
                val b = p and 0xFF
                rLines[i] = r.toByte()
                gLines[i] = g.toByte()
                bLines[i] = b.toByte()
                aLines[i] = a.toByte()

                val alphaF = a / 255f
                val cr = (r * alphaF + 255f * (1f - alphaF)).toInt().coerceIn(0, 255)
                val cg = (g * alphaF + 255f * (1f - alphaF)).toInt().coerceIn(0, 255)
                val cb = (b * alphaF + 255f * (1f - alphaF)).toInt().coerceIn(0, 255)
                rComposite[i] = cr.toByte()
                gComposite[i] = cg.toByte()
                bComposite[i] = cb.toByte()
            }
        }

        val dos = DataOutputStream(outputStream)

        // 1. File Header (26 bytes)
        dos.writeBytes("8BPS")
        dos.writeShort(1) // Version 1 (PSD)
        dos.write(ByteArray(6)) // Reserved 6 zero bytes
        dos.writeShort(3) // Channels: RGB = 3
        dos.writeInt(height)
        dos.writeInt(width)
        dos.writeShort(8) // Depth: 8 bits per channel
        dos.writeShort(3) // Color mode: RGB (3)

        // 2. Color Mode Data (4 bytes = 0)
        dos.writeInt(0)

        // 3. Image Resources Section (4 bytes = 0)
        dos.writeInt(0)

        // 4. Layer and Mask Information Section
        val layerAndMaskBytes = buildLayerAndMaskSectionBytes(
            width = width,
            height = height,
            rBg = rBg, gBg = gBg, bBg = bBg, aBg = aBg,
            rColor = rColor, gColor = gColor, bColor = bColor, aColor = aColor,
            rLines = rLines, gLines = gLines, bLines = bLines, aLines = aLines
        )
        dos.writeInt(layerAndMaskBytes.size)
        dos.write(layerAndMaskBytes)

        // 5. Image Data Section (Composite RGB preview, raw compression = 0)
        dos.writeShort(0)
        dos.write(rComposite)
        dos.write(gComposite)
        dos.write(bComposite)

        dos.flush()
    }

    private fun buildLayerAndMaskSectionBytes(
        width: Int,
        height: Int,
        rBg: ByteArray, gBg: ByteArray, bBg: ByteArray, aBg: ByteArray,
        rColor: ByteArray, gColor: ByteArray, bColor: ByteArray, aColor: ByteArray,
        rLines: ByteArray, gLines: ByteArray, bLines: ByteArray, aLines: ByteArray
    ): ByteArray {
        val layerInfoBaos = ByteArrayOutputStream()
        val layerInfoDos = DataOutputStream(layerInfoBaos)

        // PSD Layer Info stores layers bottom-to-top:
        // [0] White Background (bottom), [1] Color (middle), [2] Lines (top)
        val channelsDataList = listOf(
            listOf(rBg, gBg, bBg, aBg),
            listOf(rColor, gColor, bColor, aColor),
            listOf(rLines, gLines, bLines, aLines)
        )
        val channelIds = listOf(0, 1, 2, -1) // 0=Red, 1=Green, 2=Blue, -1=Alpha

        layerInfoDos.writeShort(LAYER_NAMES_BOTTOM_TO_TOP.size)

        for (idx in LAYER_NAMES_BOTTOM_TO_TOP.indices) {
            layerInfoDos.writeInt(0) // top
            layerInfoDos.writeInt(0) // left
            layerInfoDos.writeInt(height) // bottom
            layerInfoDos.writeInt(width) // right

            layerInfoDos.writeShort(channelIds.size) // 4 channels (R, G, B, A)

            for (cIdx in channelIds.indices) {
                layerInfoDos.writeShort(channelIds[cIdx])
                val channelDataLen = 2 + (width * height)
                layerInfoDos.writeInt(channelDataLen)
            }

            layerInfoDos.writeBytes("8BIM")
            layerInfoDos.writeBytes("norm")
            layerInfoDos.writeByte(255) // opacity (100%)
            layerInfoDos.writeByte(0) // clipping (base)
            layerInfoDos.writeByte(0) // flags (visible)
            layerInfoDos.writeByte(0) // filler

            val name = LAYER_NAMES_BOTTOM_TO_TOP[idx]
            val nameBytes = name.toByteArray(Charsets.US_ASCII)
            val pascalLen = 1 + nameBytes.size
            val padding = (4 - (pascalLen % 4)) % 4
            val extraDataLen = 4 + 4 + pascalLen + padding

            layerInfoDos.writeInt(extraDataLen)
            layerInfoDos.writeInt(0) // layer mask data length = 0
            layerInfoDos.writeInt(0) // layer blending ranges length = 0

            layerInfoDos.writeByte(nameBytes.size)
            layerInfoDos.write(nameBytes)
            if (padding > 0) {
                layerInfoDos.write(ByteArray(padding))
            }
        }

        // Channel Image Data in matching bottom-to-top layer order
        for (idx in LAYER_NAMES_BOTTOM_TO_TOP.indices) {
            val channels = channelsDataList[idx]
            for (cIdx in channelIds.indices) {
                layerInfoDos.writeShort(0) // compression: raw (0)
                layerInfoDos.write(channels[cIdx])
            }
        }

        layerInfoDos.flush()
        var layerInfoPayload = layerInfoBaos.toByteArray()
        // PSD spec: Layer Info section length must be rounded up to a multiple of 2
        if (layerInfoPayload.size % 2 != 0) {
            layerInfoPayload = layerInfoPayload + byteArrayOf(0)
        }

        val sectionBaos = ByteArrayOutputStream()
        val sectionDos = DataOutputStream(sectionBaos)
        sectionDos.writeInt(layerInfoPayload.size) // Length of Layer Info
        sectionDos.write(layerInfoPayload)
        sectionDos.writeInt(0) // Global Layer Mask Info length = 0
        sectionDos.flush()

        return sectionBaos.toByteArray()
    }
}
