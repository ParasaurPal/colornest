package com.parasaurpal.sketchbook

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream

object PsdWriter {

    private data class Layer(
        val name: String,
        val bitmap: Bitmap
    )

    fun write(source: Bitmap, output: File) {
        val width = source.width
        val height = source.height

        require(width > 0 && height > 0)
        require(width <= 30000 && height <= 30000)

        val pixelCount = width.toLong() * height.toLong()
        val channelSize = 2L + pixelCount

        require(channelSize <= Int.MAX_VALUE) {
            "Artwork is too large for this PSD writer."
        }

        val blank = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        val white = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        try {
            blank.eraseColor(Color.TRANSPARENT)
            white.eraseColor(Color.WHITE)

            val layers = listOf(
                Layer("Lines", source),
                Layer("Coloring", blank),
                Layer("Background", white)
            )

            val layerInfoBuffer = ByteArrayOutputStream()

            DataOutputStream(layerInfoBuffer).use { info ->

                // Number of layers
                info.writeShort(layers.size)

                // Layer records
                for (layer in layers) {
                    info.writeInt(0)          // Top
                    info.writeInt(0)          // Left
                    info.writeInt(height)     // Bottom
                    info.writeInt(width)      // Right

                    // Four channels: alpha, red, green, blue
                    info.writeShort(4)

                    for (channelId in intArrayOf(-1, 0, 1, 2)) {
                        info.writeShort(channelId)
                        info.writeInt(channelSize.toInt())
                    }

                    info.writeBytes("8BIM")
                    info.writeBytes("norm")
                    info.writeByte(255)       // Opacity
                    info.writeByte(0)         // Clipping
                    info.writeByte(0)         // Flags
                    info.writeByte(0)         // Filler

                    val extraBuffer = ByteArrayOutputStream()

                    DataOutputStream(extraBuffer).use { extra ->
                        extra.writeInt(0) // Layer mask data
                        extra.writeInt(0) // Blending ranges

                        val nameBytes = layer.name.toByteArray(Charsets.ISO_8859_1)
                        extra.writeByte(nameBytes.size)
                        extra.write(nameBytes)

                        val nameLength = 1 + nameBytes.size
                        val padding = (4 - nameLength % 4) % 4

                        repeat(padding) {
                            extra.writeByte(0)
                        }
                    }

                    val extraBytes = extraBuffer.toByteArray()
                    info.writeInt(extraBytes.size)
                    info.write(extraBytes)
                }

                // Layer channel image data.
                // Order must match each layer record:
                // alpha (-1), red (0), green (1), blue (2).

                for (layer in layers) {
                    val pixels = IntArray(width * height)

                    layer.bitmap.getPixels(
                        pixels,
                        0,
                        width,
                        0,
                        0,
                        width,
                        height
                    )

                    val shifts = intArrayOf(24, 16, 8, 0)

                    for (shift in shifts) {
                        info.writeShort(0) // Raw compression

                        for (pixel in pixels) {
                            info.writeByte(
                                (pixel ushr shift) and 0xFF
                            )
                        }
                    }
                }

                // PSD layer-info sections must have an even byte length.
                if (layerInfoBuffer.size() % 2 != 0) {
                    info.writeByte(0)
                }
            }

            val layerInfo = layerInfoBuffer.toByteArray()

            val layerMaskLength =
                4L + layerInfo.size.toLong() + 4L

            require(layerMaskLength <= Int.MAX_VALUE) {
                "PSD layer data is too large."
            }

            val temporary = File(
                output.parentFile ?: File("."),
                output.name + ".tmp"
            )

            output.parentFile?.mkdirs()

            DataOutputStream(FileOutputStream(temporary)).use { out ->

                // PSD file header
                out.writeBytes("8BPS")
                out.writeShort(1)
                out.write(ByteArray(6))

                out.writeShort(4)       // RGBA channels
                out.writeInt(height)
                out.writeInt(width)
                out.writeShort(8)       // 8 bits per channel
                out.writeShort(3)       // RGB color mode

                // Color mode data
                out.writeInt(0)

                // Image resources
                out.writeInt(0)

                // Layer and mask information
                out.writeInt(layerMaskLength.toInt())

                // Layer info section
                out.writeInt(layerInfo.size)
                out.write(layerInfo)

                // Global layer mask information
                out.writeInt(0)

                // Composite image
                out.writeShort(0) // Raw compression

                val pixels = IntArray(width * height)

                source.getPixels(
                    pixels,
                    0,
                    width,
                    0,
                    0,
                    width,
                    height
                )

                // Composite channel order: alpha, red, green, blue
                for (shift in intArrayOf(24, 16, 8, 0)) {
                    for (pixel in pixels) {
                        out.writeByte(
                            (pixel ushr shift) and 0xFF
                        )
                    }
                }
            }

            if (output.exists() && !output.delete()) {
                temporary.delete()
                throw IllegalStateException("Could not replace the old PSD.")
            }

            if (!temporary.renameTo(output)) {
                temporary.delete()
                throw IllegalStateException("Could not save the new PSD.")
            }

        } finally {
            blank.recycle()
            white.recycle()
        }
    }
}
