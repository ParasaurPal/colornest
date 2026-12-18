package com.colornest.app.data.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.colornest.app.data.repository.ImageBackgroundCleaner
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Writes a standards-based RGB PSD with three editable layers:
 * Line Art (transparent black ink), Blank Coloring Layer (transparent),
 * and White Background (opaque).
 */
object PsdExporter {
    // Preserve standard 300-DPI Letter/A4 PDF pages (~8.5–8.7 MP) at full resolution.
    // Larger scans are sampled down only when needed to keep Android memory bounded.
    private const val MAX_PIXELS = 9_000_000L

    private enum class LayerKind { LINE_ART, BLANK, WHITE }

    private data class Layer(
        val name: String,
        val kind: LayerKind,
        val blendMode: String,
        val channels: IntArray
    )

    fun exportLayeredPsd(source: File, output: File): File {
        require(source.isFile) { "The original artwork file could not be found." }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "The artwork image could not be opened." }

        var sample = 1
        while ((bounds.outWidth.toLong() / sample) * (bounds.outHeight.toLong() / sample) > MAX_PIXELS) {
            sample *= 2
        }
        val bitmap = BitmapFactory.decodeFile(
            source.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        ) ?: error("The artwork image could not be decoded.")

        try {
            val width = bitmap.width
            val height = bitmap.height
            val pixelCount = width.toLong() * height.toLong()
            require(pixelCount in 1..MAX_PIXELS) { "The artwork is too large to export as a layered PSD." }
            val pixels = IntArray(pixelCount.toInt())
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            ImageBackgroundCleaner.stripWhiteAndNearWhiteFromPixels(pixels)

            // PSD layer records are serialized top-to-bottom. Keep Line Art at
            // the top, the transparent coloring layer in the middle, and the
            // opaque white background at the bottom so it cannot cover the art.
            val layers = listOf(
                Layer("Line Art", LayerKind.LINE_ART, "mul ", intArrayOf(0, 1, 2, -1)),
                Layer("Blank Coloring Layer", LayerKind.BLANK, "norm", intArrayOf(0, 1, 2, -1)),
                Layer("White Background", LayerKind.WHITE, "norm", intArrayOf(0, 1, 2))
            )

            val recordsBuffer = ByteArrayOutputStream()
            DataOutputStream(recordsBuffer).use { records ->
                records.writeShort(layers.size)
                for (layer in layers) {
                    records.writeInt(0)
                    records.writeInt(0)
                    records.writeInt(height)
                    records.writeInt(width)
                    records.writeShort(layer.channels.size)
                    for (channel in layer.channels) {
                        records.writeShort(channel)
                        records.writeInt(2 + pixelCount.toInt())
                    }
                    records.writeBytes("8BIM")
                    records.writeBytes(layer.blendMode)
                    records.writeByte(255)
                    records.writeByte(0)
                    records.writeByte(0)
                    records.writeByte(0)
                    val extra = ByteArrayOutputStream()
                    DataOutputStream(extra).use { metadata ->
                        metadata.writeInt(0) // layer mask data
                        metadata.writeInt(0) // blending ranges
                        val name = layer.name.toByteArray(Charsets.ISO_8859_1).take(255).toByteArray()
                        metadata.writeByte(name.size)
                        metadata.write(name)
                        val padding = (4 - ((name.size + 1) % 4)) % 4
                        repeat(padding) { metadata.writeByte(0) }
                    }
                    val extraBytes = extra.toByteArray()
                    records.writeInt(extraBytes.size)
                    records.write(extraBytes)
                }
            }

            val layerRecords = recordsBuffer.toByteArray()
            val channelDataLength = layers.sumOf { it.channels.size.toLong() * (2L + pixelCount) }
            val layerInfoLength = layerRecords.size.toLong() + channelDataLength
            val layerAndMaskLength = 4L + layerInfoLength + 4L
            require(layerAndMaskLength <= Int.MAX_VALUE) { "The layered PSD is too large to export." }

            output.parentFile?.mkdirs()
            DataOutputStream(BufferedOutputStream(FileOutputStream(output))).use { out ->
                out.writeBytes("8BPS")
                out.writeShort(1)
                out.write(ByteArray(6))
                out.writeShort(3)
                out.writeInt(height)
                out.writeInt(width)
                out.writeShort(8)
                out.writeShort(3)
                out.writeInt(0) // color mode data
                out.writeInt(0) // image resources
                out.writeInt(layerAndMaskLength.toInt())
                out.writeInt(layerInfoLength.toInt())
                out.write(layerRecords)

                for (layer in layers) {
                    for (channel in layer.channels) {
                        out.writeShort(0) // raw channel compression
                        writeChannel(out, pixels, channel, layer.kind)
                    }
                }
                out.writeInt(0) // global layer mask information

                out.writeShort(0) // merged image raw compression
                repeat(3) {
                    for (pixel in pixels) out.writeByte(compositeValue(pixel))
                }
            }
            return output
        } finally {
            bitmap.recycle()
        }
    }

    private fun writeChannel(out: DataOutputStream, pixels: IntArray, channel: Int, kind: LayerKind) {
        for (pixel in pixels) {
            val value = when (kind) {
                LayerKind.BLANK -> 0
                LayerKind.WHITE -> 255
                LayerKind.LINE_ART -> when (channel) {
                    -1 -> Color.alpha(pixel)
                    0 -> Color.red(pixel)
                    1 -> Color.green(pixel)
                    else -> Color.blue(pixel)
                }
            }
            out.writeByte(value)
        }
    }

    private fun compositeValue(pixel: Int): Int {
        val alpha = Color.alpha(pixel)
        if (alpha == 0) return 255
        val invAlpha = 255 - alpha
        val lum = (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
        return ((lum * alpha + 255 * invAlpha) / 255).coerceIn(0, 255)
    }
}
