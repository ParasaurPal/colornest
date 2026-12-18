package com.colornest.app

import android.content.Context
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import com.colornest.app.data.provider.ColorNestDocumentsProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("ColorNest", appName)
  }

  @Test
  fun `documents provider queries roots and child folders`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val provider = ColorNestDocumentsProvider()
    val providerInfo = ProviderInfo().apply {
      authority = "${context.packageName}.documents"
      readPermission = android.Manifest.permission.MANAGE_DOCUMENTS
      writePermission = android.Manifest.permission.MANAGE_DOCUMENTS
      grantUriPermissions = true
      exported = true
    }
    provider.attachInfo(context, providerInfo)

    val rootsCursor = provider.queryRoots(null)
    assertNotNull(rootsCursor)
    assertTrue(rootsCursor.moveToFirst())
    val rootId = rootsCursor.getString(rootsCursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_ROOT_ID))
    assertEquals("colornest_root", rootId)
    val rootTitle = rootsCursor.getString(rootsCursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_TITLE))
    assertEquals("ColorNest", rootTitle)
    val rootMimes = rootsCursor.getString(rootsCursor.getColumnIndexOrThrow(DocumentsContract.Root.COLUMN_MIME_TYPES))
    assertTrue(rootMimes.contains("image/*"))
    assertTrue(rootMimes.contains("image/png"))
    assertTrue(rootMimes.contains("image/vnd.adobe.photoshop"))
    rootsCursor.close()

    val sortOrder: String? = null
    val childCursor = provider.queryChildDocuments("root", null, sortOrder)
    assertNotNull(childCursor)
    val folderTitles = mutableListOf<String>()
    while (childCursor.moveToNext()) {
      folderTitles.add(
        childCursor.getString(
          childCursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        )
      )
    }
    childCursor.close()

    assertTrue(folderTitles.contains("Line Art & Copies (PNG)"))
    assertTrue(folderTitles.contains("Original Line Art (PSD)"))
    assertTrue(folderTitles.contains("User Gallery Copies (PSD)"))
    assertTrue(folderTitles.contains("All Artworks (PSD)"))
    assertTrue(provider.isChildDocument("root", ColorNestDocumentsProvider.DOC_ID_FOLDER_PNG))
    assertTrue(provider.isChildDocument(ColorNestDocumentsProvider.DOC_ID_FOLDER_PNG, "png_1"))
  }

  @Test
  fun `psdPreview renders white lines in dark mode and black lines in light mode`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempPsd = java.io.File(context.cacheDir, "test_preview_theme.psd")
    // Pixel 0: white background, Pixel 1: black line, Pixel 2: colored red fill
    val pixels = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFE04040.toInt())
    tempPsd.outputStream().use { out ->
      com.colornest.app.data.repository.PsdExporter.writePsdFromPixels(3, 1, pixels, out)
    }
    try {
      val lightBitmap = com.colornest.app.data.export.PsdPreview.decode(tempPsd, isDarkTheme = false)
      val darkBitmap = com.colornest.app.data.export.PsdPreview.decode(tempPsd, isDarkTheme = true)
      assertNotNull(lightBitmap)
      assertNotNull(darkBitmap)

      // Paper pixel should be transparent
      assertEquals(android.graphics.Color.TRANSPARENT, lightBitmap!!.getPixel(0, 0))
      assertEquals(android.graphics.Color.TRANSPARENT, darkBitmap!!.getPixel(0, 0))

      // Line pixel should be opaque black in light mode and opaque white in dark mode
      assertEquals(android.graphics.Color.BLACK, lightBitmap.getPixel(1, 0))
      assertEquals(android.graphics.Color.WHITE, darkBitmap.getPixel(1, 0))

      // Colored fill pixel should stay red in both modes
      assertEquals(0xFFE04040.toInt(), lightBitmap.getPixel(2, 0))
      assertEquals(0xFFE04040.toInt(), darkBitmap.getPixel(2, 0))

      lightBitmap.recycle()
      darkBitmap.recycle()
    } finally {
      tempPsd.delete()
    }
  }

  @Test
  fun `pngPreview adapts black lines on white paper to white lines in dark mode and black lines in light mode`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempPng = java.io.File(context.cacheDir, "test_png_preview_theme.png")
    val source = android.graphics.Bitmap.createBitmap(3, 1, android.graphics.Bitmap.Config.ARGB_8888)
    source.setPixel(0, 0, android.graphics.Color.WHITE)
    source.setPixel(1, 0, android.graphics.Color.BLACK)
    source.setPixel(2, 0, 0xFF33AA55.toInt())
    tempPng.outputStream().use { out ->
      assertTrue(source.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out))
    }
    source.recycle()

    try {
      val lightBitmap = com.colornest.app.data.export.PsdPreview.bitmapForDisplay(tempPng, isDarkTheme = false)
      val darkBitmap = com.colornest.app.data.export.PsdPreview.bitmapForDisplay(tempPng, isDarkTheme = true)
      assertNotNull(lightBitmap)
      assertNotNull(darkBitmap)

      assertEquals(android.graphics.Color.TRANSPARENT, lightBitmap!!.getPixel(0, 0))
      assertEquals(android.graphics.Color.TRANSPARENT, darkBitmap!!.getPixel(0, 0))

      assertEquals(android.graphics.Color.BLACK, lightBitmap.getPixel(1, 0))
      assertEquals(android.graphics.Color.WHITE, darkBitmap.getPixel(1, 0))

      assertEquals(0xFF33AA55.toInt(), lightBitmap.getPixel(2, 0))
      assertEquals(0xFF33AA55.toInt(), darkBitmap.getPixel(2, 0))

      lightBitmap.recycle()
      darkBitmap.recycle()
    } finally {
      tempPng.delete()
    }
  }

  @Test
  fun `rleGrayscalePsd decodes white lines in dark mode and black lines in light mode`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val tempPsd = java.io.File(context.cacheDir, "test_rle_gray.psd")
    java.io.DataOutputStream(tempPsd.outputStream()).use { dos ->
      dos.writeBytes("8BPS")
      dos.writeShort(1) // version
      dos.write(ByteArray(6))
      dos.writeShort(1) // 1 grayscale channel
      dos.writeInt(1) // height
      dos.writeInt(2) // width
      dos.writeShort(8) // depth
      dos.writeShort(1) // Grayscale mode
      dos.writeInt(0) // Color mode data
      dos.writeInt(0) // Image resources
      dos.writeInt(0) // Layer & mask
      dos.writeShort(1) // PackBits RLE compression
      // 1 scanline byte count = 3 bytes: literal header (1) followed by [255 (white), 0 (black)]
      dos.writeShort(3)
      dos.writeByte(1)
      dos.writeByte(255)
      dos.writeByte(0)
    }

    try {
      val lightBitmap = com.colornest.app.data.export.PsdPreview.decode(tempPsd, isDarkTheme = false)
      val darkBitmap = com.colornest.app.data.export.PsdPreview.decode(tempPsd, isDarkTheme = true)
      assertNotNull(lightBitmap)
      assertNotNull(darkBitmap)

      assertEquals(android.graphics.Color.TRANSPARENT, lightBitmap!!.getPixel(0, 0))
      assertEquals(android.graphics.Color.TRANSPARENT, darkBitmap!!.getPixel(0, 0))

      assertEquals(android.graphics.Color.BLACK, lightBitmap.getPixel(1, 0))
      assertEquals(android.graphics.Color.WHITE, darkBitmap.getPixel(1, 0))

      lightBitmap.recycle()
      darkBitmap.recycle()
    } finally {
      tempPsd.delete()
    }
  }

  @Test
  fun `batchUpdateClassification updates multiple selected illustrations simultaneously`() =
    kotlinx.coroutines.test.runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val db = androidx.room.Room.inMemoryDatabaseBuilder(
        context,
        com.colornest.app.data.local.AppDatabase::class.java
      ).allowMainThreadQueries().build()

      try {
        val dao = db.illustrationDao()
        val id1 = dao.insert(
          com.colornest.app.data.local.IllustrationEntity(
            title = "Page 1",
            subject = "Old",
            difficulty = "Easy",
            theme = "Old",
            description = "Desc 1",
            localImagePath = "/tmp/p1.psd",
            driveImageId = null,
            pdfName = "book.pdf",
            category = "Uncategorized & Miscellaneous",
            subcategory = "Unsorted Artwork",
            topic = "Needs Sorting"
          )
        )
        val id2 = dao.insert(
          com.colornest.app.data.local.IllustrationEntity(
            title = "Page 2",
            subject = "Old",
            difficulty = "Medium",
            theme = "Old",
            description = "Desc 2",
            localImagePath = "/tmp/p2.psd",
            driveImageId = null,
            pdfName = "book.pdf",
            category = "Uncategorized & Miscellaneous",
            subcategory = "Unsorted Artwork",
            topic = "Needs Sorting"
          )
        )
        val id3 = dao.insert(
          com.colornest.app.data.local.IllustrationEntity(
            title = "Page 3 (Unselected)",
            subject = "Roses",
            difficulty = "Intricate",
            theme = "Garden",
            description = "Desc 3",
            localImagePath = "/tmp/p3.psd",
            driveImageId = null,
            pdfName = "book.pdf",
            category = "Botanical & Nature",
            subcategory = "Flowers",
            topic = "Roses"
          )
        )

        val updatedRows = dao.updateBatchClassification(
          ids = listOf(id1, id2),
          category = "Animals & Wildlife",
          subcategory = "Birds",
          topic = "Owls",
          subject = "Owls"
        )
        assertEquals(2, updatedRows)

        val updated1 = dao.getById(id1)!!
        val updated2 = dao.getById(id2)!!
        val untouched3 = dao.getById(id3)!!

        assertEquals("Animals & Wildlife", updated1.category)
        assertEquals("Birds", updated1.subcategory)
        assertEquals("Owls", updated1.topic)
        assertEquals("Owls", updated1.subject)

        assertEquals("Animals & Wildlife", updated2.category)
        assertEquals("Birds", updated2.subcategory)
        assertEquals("Owls", updated2.topic)
        assertEquals("Owls", updated2.subject)

        assertEquals("Botanical & Nature", untouched3.category)
        assertEquals("Flowers", untouched3.subcategory)
        assertEquals("Roses", untouched3.topic)
      } finally {
        db.close()
      }
    }

  @Test
  fun `drive metadata builders include thumbnail contentHints and shortcut targetId`() {
    val pngSignatureBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
    val fileJson = com.colornest.app.data.drive.GoogleDriveService.buildFileMetadataJson(
      name = "owl.psd",
      parentFolderId = "originals_folder_id",
      mimeType = com.colornest.app.data.drive.DriveFileItem.PSD_MIME_TYPE,
      thumbnailPngBytes = pngSignatureBytes
    )
    assertEquals("owl.psd", fileJson.getString("name"))
    assertEquals("originals_folder_id", fileJson.getJSONArray("parents").getString(0))
    val thumbnailObj = fileJson.getJSONObject("contentHints").getJSONObject("thumbnail")
    assertEquals("image/png", thumbnailObj.getString("mimeType"))
    assertEquals(
      com.colornest.app.data.drive.GoogleDriveService.encodeUrlSafeBase64(pngSignatureBytes),
      thumbnailObj.getString("image")
    )

    val shortcutJson = com.colornest.app.data.drive.GoogleDriveService.buildShortcutMetadataJson(
      name = "Barn Owl",
      targetFileId = "drive_orig_123",
      parentFolderId = "owls_tag_folder"
    )
    assertEquals("Barn Owl", shortcutJson.getString("name"))
    assertEquals(
      com.colornest.app.data.drive.DriveFileItem.SHORTCUT_MIME_TYPE,
      shortcutJson.getString("mimeType")
    )
    assertEquals("owls_tag_folder", shortcutJson.getJSONArray("parents").getString(0))
    assertEquals("drive_orig_123", shortcutJson.getJSONObject("shortcutDetails").getString("targetId"))
  }

  @Test
  fun `deleteUploadedOriginalsFromPhone removes only uploaded originals and preserves cached previews`() =
    kotlinx.coroutines.test.runTest {
      val context = ApplicationProvider.getApplicationContext<Context>()
      val db = androidx.room.Room.inMemoryDatabaseBuilder(
        context,
        com.colornest.app.data.local.AppDatabase::class.java
      ).allowMainThreadQueries().build()

      val uploadedOrigFile = java.io.File(context.filesDir, "test_uploaded_orig.psd")
      val unsyncedOrigFile = java.io.File(context.filesDir, "test_unsynced_orig.psd")
      val pixels = intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt())
      uploadedOrigFile.outputStream().use { out ->
        com.colornest.app.data.repository.PsdExporter.writePsdFromPixels(2, 1, pixels, out)
      }
      unsyncedOrigFile.outputStream().use { out ->
        com.colornest.app.data.repository.PsdExporter.writePsdFromPixels(2, 1, pixels, out)
      }

      try {
        val dao = db.illustrationDao()
        val uploadedId = dao.insert(
          com.colornest.app.data.local.IllustrationEntity(
            title = "Uploaded Owl",
            subject = "Owls",
            difficulty = "Medium",
            theme = "Forest",
            description = "Synced",
            localImagePath = uploadedOrigFile.absolutePath,
            driveImageId = "drive_orig_abc",
            pdfName = "book.pdf",
            category = "Animals & Wildlife",
            subcategory = "Birds",
            topic = "Owls"
          )
        )
        val unsyncedId = dao.insert(
          com.colornest.app.data.local.IllustrationEntity(
            title = "Local Only Rose",
            subject = "Roses",
            difficulty = "Easy",
            theme = "Garden",
            description = "Local",
            localImagePath = unsyncedOrigFile.absolutePath,
            driveImageId = null,
            pdfName = "rose.png",
            category = "Botanical & Nature",
            subcategory = "Flowers",
            topic = "Roses"
          )
        )

        val repo = com.colornest.app.data.repository.ColorNestRepository(
          context = context,
          dao = dao,
          driveService = com.colornest.app.data.drive.GoogleDriveService(context),
          taggingService = com.colornest.app.data.ai.GeminiTaggingService(context)
        )

        val summaryBefore = repo.getPhoneOriginalsSummary()
        assertEquals(2, summaryBefore.totalLocalOriginals)
        assertEquals(1, summaryBefore.uploadedLocalOriginals)
        assertEquals(1, summaryBefore.unsyncedLocalOriginals)

        val result = repo.deleteUploadedOriginalsFromPhone(
          oauthToken = null,
          uploadUnsyncedFirst = false
        )
        assertEquals(1, result.deletedCount)
        assertTrue(result.freedBytes > 0L)

        // Uploaded original PSD is deleted from phone, localImagePath cleared, cached thumb exists
        assertTrue(!uploadedOrigFile.exists())
        val updatedUploaded = dao.getById(uploadedId)!!
        assertEquals("", updatedUploaded.localImagePath)
        assertEquals("drive_orig_abc", updatedUploaded.driveImageId)

        val cachedThumb = java.io.File(context.filesDir, "drive_thumbs/thumb_drive_orig_abc.png")
        assertTrue(cachedThumb.isFile && cachedThumb.length() > 0L)

        // Cached thumbnail still adapts cleanly to light and dark modes
        val darkThumb = com.colornest.app.data.export.PsdPreview.bitmapForDisplay(cachedThumb, isDarkTheme = true)
        assertNotNull(darkThumb)
        assertEquals(android.graphics.Color.TRANSPARENT, darkThumb!!.getPixel(0, 0))
        assertEquals(android.graphics.Color.WHITE, darkThumb.getPixel(1, 0))
        darkThumb.recycle()

        // Unsynced original stays safely on phone
        assertTrue(unsyncedOrigFile.exists())
        assertEquals(unsyncedOrigFile.absolutePath, dao.getById(unsyncedId)!!.localImagePath)
      } finally {
        uploadedOrigFile.delete()
        unsyncedOrigFile.delete()
        java.io.File(context.filesDir, "drive_thumbs/thumb_drive_orig_abc.png").delete()
        db.close()
      }
    }
}

