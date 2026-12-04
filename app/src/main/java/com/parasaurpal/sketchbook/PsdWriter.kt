package com.parasaurpal.sketchbook

import android.graphics.Bitmap
import java.io.File
import java.io.RandomAccessFile

/**
 * Writes a three-layer, 8-bit RGB PSD without buffering the whole document in RAM.
 * Pixel rows are read and written one at a time, keeping peak extra memory small.
 */
object PsdWriter {
    private data class LayerSpec(val name: String, val kind: Int, val bitmap: Bitmap? = null)

    fun write(source: Bitmap, output: File) {
        val width = source.width
        val height = source.height
        require(width in 1..30000 && height in 1..30000) { "Artwork dimensions are not supported." }

        val pixelCount = width.toLong() * height.toLong()
        val channelLength = 2L + pixelCount
        require(channelLength <= Int.MAX_VALUE) { "Artwork is too large for the PSD format." }

        val layers = listOf(
            LayerSpec("Lines", 0, source),
            LayerSpec("Coloring", 1),
            LayerSpec("Background", 2)
        )
        val temporary = File(output.parentFile ?: File("."), output.name + ".tmp")
        output.parentFile?.mkdirs()

        try {
            RandomAccessFile(temporary, "rw").use { out ->
                out.setLength(0)

                // PSD header: version 1, four composite channels, RGB, 8 bits.
                out.writeBytes("8BPS")
                out.writeShort(1)
                out.write(ByteArray(6))
                out.writeShort(4)
                out.writeInt(height)
                out.writeInt(width)
                out.writeShort(8)
                out.writeShort(3)
                out.writeInt(0) // Color mode data
                out.writeInt(0) // Image resources

                val layerMaskLengthPosition = out.filePointer
                out.writeInt(0) // Patched after layer data is streamed.
                val layerInfoLengthPosition = out.filePointer
                out.writeInt(0) // Patched after layer records and channels.

                out.writeShort(layers.size)

                // Layer records.
                for (layer in layers) {
                    out.writeInt(0)
                    out.writeInt(0)
                    out.writeInt(height)
                    out.writeInt(width)
                    out.writeShort(4)
                    for (channelId in intArrayOf(-1, 0, 1, 2)) {
                        out.writeShort(channelId)
                        out.writeInt(channelLength.toInt())
                    }
                    out.writeBytes("8BIM")
                    out.writeBytes("norm")
                    out.writeByte(255)
                    out.writeByte(0)
                    out.writeByte(0)
                    out.writeByte(0)

                    val name = layer.name.toByteArray(Charsets.ISO_8859_1)
                    val extraLength = 8 + 1 + name.size + ((4 - (1 + name.size) % 4) % 4)
                    out.writeInt(extraLength)
                    out.writeInt(0) // Layer mask data
                    out.writeInt(0) // Blending ranges
                    out.writeByte(name.size)
                    out.write(name)
                    repeat((4 - (1 + name.size) % 4) % 4) { out.writeByte(0) }
                }

                // Channel data in the same order as the layer records.
                for (layer in layers) {
                    for (shift in intArrayOf(24, 16, 8, 0)) {
                        out.writeShort(0) // Raw channel compression
                        when (layer.kind) {
                            0 -> writeBitmapChannel(out, layer.bitmap!!, width, height, shift)
                            1 -> writeConstantChannel(out, width, height, 0)
                            else -> writeConstantChannel(out, width, height, 255)
                        }
                    }
                }

                if ((out.filePointer - layerInfoLengthPosition - 4) % 2L != 0L) {
                    out.writeByte(0)
                }

                val layerInfoLength = out.filePointer - layerInfoLengthPosition - 4
                val layerMaskLength = 4L + layerInfoLength + 4L
                require(layerInfoLength <= Int.MAX_VALUE && layerMaskLength <= Int.MAX_VALUE) {
                    "PSD layer data is too large."
                }

                val afterLayerInfo = out.filePointer
                out.seek(layerInfoLengthPosition)
                out.writeInt(layerInfoLength.toInt())
                out.seek(afterLayerInfo)
                out.writeInt(0) // Global layer mask information length

                // Composite image, written row-by-row as alpha, red, green, blue.
                out.writeShort(0)
                for (shift in intArrayOf(24, 16, 8, 0)) {
                    writeBitmapChannel(out, source, width, height, shift)
                }

                val end = out.filePointer
                out.seek(layerMaskLengthPosition)
                out.writeInt(layerMaskLength.toInt())
                out.seek(end)
                out.fd.sync()
            }

            if (output.exists() && !output.delete()) {
                throw IllegalStateException("Could not replace the previous PSD.")
            }
            if (!temporary.renameTo(output)) {
                throw IllegalStateException("Could not save the PSD file.")
            }
        } catch (t: Throwable) {
            temporary.delete()
            throw t
        }
    }

    private fun writeBitmapChannel(
        out: RandomAccessFile,
        bitmap: Bitmap,
        width: Int,
        height: Int,
        shift: Int
    ) {
        val row = IntArray(width)
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            for (pixel in row) out.writeByte((pixel ushr shift) and 0xFF)
        }
    }

    private fun writeConstantChannel(
        out: RandomAccessFile,
        width: Int,
        height: Int,
        value: Int
    ) {
        val row = ByteArray(width) { value.toByte() }
        repeat(height) { out.write(row) }
    }
}
