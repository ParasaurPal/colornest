package com.colornest.app

import com.colornest.app.data.drive.DriveFileItem
import com.colornest.app.data.drive.GoogleDriveService
import com.colornest.app.data.export.PsdPreview
import com.colornest.app.data.model.CategoryTaxonomy
import com.colornest.app.data.model.ColorPalette
import com.colornest.app.data.model.DeleteCopiesSummary
import com.colornest.app.data.model.DeleteOriginalsSummary
import com.colornest.app.data.repository.DuplicateScanner
import com.colornest.app.data.repository.ImageBackgroundCleaner
import com.colornest.app.data.repository.PsdExporter
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun colorPaletteNormalizeHex_handlesValidAndInvalidInputs() {
    assertEquals("#D96B27", ColorPalette.normalizeHex("#d96b27"))
    assertEquals("#4A7C59", ColorPalette.normalizeHex(" 4a7c59 "))
    assertEquals("#FFAA00", ColorPalette.normalizeHex("#fa0"))
    assertEquals("#112233", ColorPalette.normalizeHex("123"))
    assertNull(ColorPalette.normalizeHex("not-a-color"))
    assertNull(ColorPalette.normalizeHex("#12345"))
  }

  @Test
  fun duplicateScannerHammingDistance_computesExpectedBitDifferences() {
    assertEquals(0, DuplicateScanner.hammingDistance(0L, 0L))
    assertEquals(0, DuplicateScanner.hammingDistance(0b101010L, 0b101010L))
    assertEquals(1, DuplicateScanner.hammingDistance(0b101010L, 0b101011L))
    assertEquals(4, DuplicateScanner.hammingDistance(0x0L, 0xFL))
    assertEquals(64, DuplicateScanner.hammingDistance(0L, -1L))
  }

  @Test
  fun deleteCopiesSummary_calculatesTargetCountAndBytes() {
    val summary = DeleteCopiesSummary(
      totalCopies = 5,
      syncedCopies = 3,
      totalBytes = 250_000L,
      syncedBytes = 150_000L
    )
    assertEquals(5, summary.targetCount(onlySyncedToDrive = false))
    assertEquals(250_000L, summary.targetBytes(onlySyncedToDrive = false))
    assertEquals(3, summary.targetCount(onlySyncedToDrive = true))
    assertEquals(150_000L, summary.targetBytes(onlySyncedToDrive = true))
  }

  @Test
  fun stripWhiteAndNearWhite_keepsBlackAndClearsWhiteAndNearWhite() {
    val pureWhite = 0xFFFFFFFF.toInt()
    val warmCreamPaper = 0xFFF5EFE3.toInt()
    val nearWhiteShadow = 0xFFC8C6C2.toInt()
    val antiAliasedEdge = 0xFF8C8C8C.toInt()
    val darkCharcoal = 0xFF222222.toInt()
    val pureBlack = 0xFF000000.toInt()
    val redAccent = 0xFFD9534F.toInt()

    val pixels = intArrayOf(
      pureWhite,
      warmCreamPaper,
      nearWhiteShadow,
      antiAliasedEdge,
      darkCharcoal,
      pureBlack,
      redAccent
    )

    ImageBackgroundCleaner.stripWhiteAndNearWhiteFromPixels(pixels)

    assertEquals(0, pixels[0])
    assertEquals(0, pixels[1])
    assertEquals(0, pixels[2])

    val edgeAlpha = (pixels[3] ushr 24) and 0xFF
    val edgeRed = (pixels[3] ushr 16) and 0xFF
    assertTrue("Edge alpha should be partial (was $edgeAlpha)", edgeAlpha in 1..254)
    assertTrue("Edge RGB should be de-haloed dark ink (was $edgeRed)", edgeRed < 60)

    assertEquals(255, (pixels[4] ushr 24) and 0xFF)
    assertEquals(pureBlack, pixels[5])
    assertEquals(redAccent, pixels[6])
  }

  @Test
  fun writePsdFromPixels_writesBottomToTopThreeLayersWithCleanLines() {
    val width = 2
    val height = 1
    // Pixel 0: near-white paper (should become transparent on Lines layer)
    // Pixel 1: pure black line (should remain opaque black on Lines layer)
    val pixels = intArrayOf(0xFFF2EFEA.toInt(), 0xFF000000.toInt())

    val out = ByteArrayOutputStream()
    PsdExporter.writePsdFromPixels(width, height, pixels, out)
    val bytes = out.toByteArray()

    val dis = DataInputStream(ByteArrayInputStream(bytes))
    val sig = ByteArray(4)
    dis.readFully(sig)
    assertEquals("8BPS", String(sig, Charsets.US_ASCII))
    assertEquals(1, dis.readShort().toInt()) // version
    dis.skipBytes(6) // reserved
    assertEquals(3, dis.readShort().toInt()) // channels RGB
    assertEquals(height, dis.readInt())
    assertEquals(width, dis.readInt())
    assertEquals(8, dis.readShort().toInt()) // depth
    assertEquals(3, dis.readShort().toInt()) // RGB mode

    assertEquals(0, dis.readInt()) // Color Mode Data length
    assertEquals(0, dis.readInt()) // Image Resources length

    val layerAndMaskLen = dis.readInt()
    assertTrue(layerAndMaskLen > 0)
    val layerInfoLen = dis.readInt()
    assertEquals(0, layerInfoLen % 2)
    val layerCount = dis.readShort().toInt()
    assertEquals(3, layerCount)

    val parsedNames = mutableListOf<String>()
    repeat(layerCount) {
      dis.readInt() // top
      dis.readInt() // left
      dis.readInt() // bottom
      dis.readInt() // right
      assertEquals(4, dis.readShort().toInt()) // 4 channels
      dis.skipBytes(4 * 6) // 4 * (2-byte channel ID + 4-byte length)
      val blendSig = ByteArray(4)
      dis.readFully(blendSig)
      assertEquals("8BIM", String(blendSig, Charsets.US_ASCII))
      dis.skipBytes(8) // blend key + opacity/clipping/flags/filler
      val extraLen = dis.readInt()
      val maskLen = dis.readInt()
      val blendRangesLen = dis.readInt()
      assertEquals(0, maskLen)
      assertEquals(0, blendRangesLen)
      val nameLen = dis.readUnsignedByte()
      val nameBytes = ByteArray(nameLen)
      dis.readFully(nameBytes)
      parsedNames.add(String(nameBytes, Charsets.US_ASCII))
      val remainingExtra = extraLen - 4 - 4 - 1 - nameLen
      if (remainingExtra > 0) dis.skipBytes(remainingExtra)
    }

    assertEquals(listOf("White Background", "Color", "Lines"), parsedNames)

    // Channel data per layer (R, G, B, A), each: 2-byte compression (0) + 2 pixels
    fun readLayerChannelAlphas(): ByteArray {
      repeat(3) { // skip R, G, B
        assertEquals(0, dis.readShort().toInt())
        dis.skipBytes(width * height)
      }
      assertEquals(0, dis.readShort().toInt()) // Alpha channel compression
      val alphas = ByteArray(width * height)
      dis.readFully(alphas)
      return alphas
    }

    val bgAlphas = readLayerChannelAlphas()
    val colorAlphas = readLayerChannelAlphas()
    val linesAlphas = readLayerChannelAlphas()

    // Bottom layer: White Background (fully opaque)
    assertEquals(255, bgAlphas[0].toInt() and 0xFF)
    assertEquals(255, bgAlphas[1].toInt() and 0xFF)

    // Middle layer: Color (fully transparent)
    assertEquals(0, colorAlphas[0].toInt() and 0xFF)
    assertEquals(0, colorAlphas[1].toInt() and 0xFF)

    // Top layer: Lines (pixel 0 near-white -> 0 alpha, pixel 1 black -> 255 alpha)
    assertEquals(0, linesAlphas[0].toInt() and 0xFF)
    assertEquals(255, linesAlphas[1].toInt() and 0xFF)
  }

  @Test
  fun categoryTaxonomyNormalize_preservesSpecificOrBlankSubcategoryAndTopicWhenRequested() {
    val fullMatch = CategoryTaxonomy.normalizeClassification(
      rawCategory = "Animals & Wildlife",
      rawSubcategory = "Birds",
      rawTopic = "Owls",
      allowBlankSubcategory = true,
      allowBlankTopic = true
    )
    assertEquals("Animals & Wildlife", fullMatch.category)
    assertEquals("Birds", fullMatch.subcategory)
    assertEquals("Owls", fullMatch.topic)

    val subcategoryOnly = CategoryTaxonomy.normalizeClassification(
      rawCategory = "Animals & Wildlife",
      rawSubcategory = "Birds",
      rawTopic = "",
      allowBlankSubcategory = true,
      allowBlankTopic = true
    )
    assertEquals("Animals & Wildlife", subcategoryOnly.category)
    assertEquals("Birds", subcategoryOnly.subcategory)
    assertEquals("", subcategoryOnly.topic)

    val categoryOnly = CategoryTaxonomy.normalizeClassification(
      rawCategory = "Botanical & Nature",
      rawSubcategory = "",
      rawTopic = "",
      allowBlankSubcategory = true,
      allowBlankTopic = true
    )
    assertEquals("Botanical & Nature", categoryOnly.category)
    assertEquals("", categoryOnly.subcategory)
    assertEquals("", categoryOnly.topic)
  }

  @Test
  fun adaptPixelsForTheme_handlesTransparentPngOpaqueLinesAndColors() {
    val transparentBg = 0x00000000
    val opaqueWhite = 0xFFFFFFFF.toInt()
    val opaqueBlack = 0xFF000000.toInt()
    val partialBlackInk = 0x80000000.toInt()
    val coloredBlue = 0xFF2E6FD8.toInt()

    val darkPixels = intArrayOf(transparentBg, opaqueWhite, opaqueBlack, partialBlackInk, coloredBlue)
    PsdPreview.adaptPixelsForTheme(darkPixels, isDarkTheme = true)

    assertEquals(0, darkPixels[0])
    assertEquals(0, darkPixels[1])
    assertEquals(0xFFFFFFFF.toInt(), darkPixels[2])
    assertEquals(0x80FFFFFF.toInt(), darkPixels[3])
    assertEquals(coloredBlue, darkPixels[4])

    val lightPixels = intArrayOf(transparentBg, opaqueWhite, opaqueBlack, partialBlackInk, coloredBlue)
    PsdPreview.adaptPixelsForTheme(lightPixels, isDarkTheme = false)

    assertEquals(0, lightPixels[0])
    assertEquals(0, lightPixels[1])
    assertEquals(0xFF000000.toInt(), lightPixels[2])
    assertEquals(0x80000000.toInt(), lightPixels[3])
    assertEquals(coloredBlue, lightPixels[4])
  }

  @Test
  fun decodePackBitsRow_decompressesLiteralAndRepeatRuns() {
    // [1] => copy next 2 bytes (10, 20); [-2] => repeat next byte (99) 3 times
    val src = byteArrayOf(1, 10, 20, (-2).toByte(), 99)
    val dst = ByteArray(5)
    PsdPreview.decodePackBitsRow(src, dst, dstOffset = 0, expectedWidth = 5)
    assertArrayEquals(byteArrayOf(10, 20, 99, 99, 99), dst)
  }

  @Test
  fun buildTagFolderSegments_buildsCleanHierarchyAndFiltersReservedFolders() {
    assertEquals(
      listOf("Animals & Wildlife", "Birds", "Owls"),
      DriveFileItem.buildTagFolderSegments("Animals & Wildlife", "Birds", "Owls")
    )
    assertEquals(
      listOf("Botanical & Nature", "Flowers"),
      DriveFileItem.buildTagFolderSegments("Botanical & Nature", "Flowers", "")
    )
    assertEquals(
      listOf("Animals", "Foxes"),
      DriveFileItem.buildTagFolderSegments("Originals", "Animals", "Foxes")
    )
    assertEquals(
      listOf("Uncategorized"),
      DriveFileItem.buildTagFolderSegments("Originals", "Colored Copies", "")
    )
  }

  @Test
  fun encodeUrlSafeBase64_producesUnpaddedUrlSafeOutput() {
    assertEquals("", GoogleDriveService.encodeUrlSafeBase64(byteArrayOf()))
    assertEquals("Zg", GoogleDriveService.encodeUrlSafeBase64("f".toByteArray()))
    assertEquals("Zm8", GoogleDriveService.encodeUrlSafeBase64("fo".toByteArray()))
    assertEquals("Zm9v", GoogleDriveService.encodeUrlSafeBase64("foo".toByteArray()))
    assertEquals("Zm9vYg", GoogleDriveService.encodeUrlSafeBase64("foob".toByteArray()))
    assertEquals("Zm9vYmE", GoogleDriveService.encodeUrlSafeBase64("fooba".toByteArray()))
    assertEquals("Zm9vYmFy", GoogleDriveService.encodeUrlSafeBase64("foobar".toByteArray()))
    // Bytes 0xFB, 0xFF contain '+' and '/' in standard base64 -> '-' and '_' in URL-safe base64
    assertEquals("-_8", GoogleDriveService.encodeUrlSafeBase64(byteArrayOf(0xFB.toByte(), 0xFF.toByte())))
  }

  @Test
  fun deleteOriginalsSummary_calculatesTotalBytes() {
    val summary = DeleteOriginalsSummary(
      totalLocalOriginals = 4,
      uploadedLocalOriginals = 3,
      unsyncedLocalOriginals = 1,
      uploadedBytes = 300_000L,
      unsyncedBytes = 100_000L
    )
    assertEquals(400_000L, summary.totalBytes)
  }
}
