package com.colornest.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.content.FileProvider
import com.colornest.app.data.ai.GeminiPaletteService
import com.colornest.app.data.ai.GeminiTaggingService
import com.colornest.app.data.ai.IllustrationTags
import com.colornest.app.data.export.PsdExporter as LayeredPsdExporter
import com.colornest.app.data.export.PsdPreview
import com.colornest.app.data.drive.DriveFileItem
import com.colornest.app.data.drive.DriveMoveStatus
import com.colornest.app.data.drive.DriveUnauthorizedException
import com.colornest.app.data.drive.GoogleDriveService
import com.colornest.app.data.local.IllustrationDao
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.data.model.CategoryTaxonomy
import com.colornest.app.data.model.ColorPalette
import com.colornest.app.data.model.DeleteCopiesResult
import com.colornest.app.data.model.DeleteCopiesSummary
import com.colornest.app.data.model.DeleteOriginalsResult
import com.colornest.app.data.model.DeleteOriginalsSummary
import com.colornest.app.data.model.DriveOrganizeResult
import com.colornest.app.data.model.DuplicateGroup
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ColorNestRepository(
    private val context: Context,
    private val dao: IllustrationDao,
    private val driveService: GoogleDriveService,
    private val taggingService: GeminiTaggingService,
    private val paletteService: GeminiPaletteService = GeminiPaletteService()
) {
    private val TAG = "ColorNestRepository"

    val allIllustrations: Flow<List<IllustrationEntity>> = dao.getAllIllustrations()
    val favoriteIllustrations: Flow<List<IllustrationEntity>> = dao.getFavoriteIllustrations()

    fun getCopiesForOriginal(originalId: Long): Flow<List<IllustrationEntity>> =
        dao.getCopiesForOriginal(originalId)

    fun searchIllustrations(query: String): Flow<List<IllustrationEntity>> = dao.searchIllustrations(query)

    suspend fun toggleFavorite(illustration: IllustrationEntity) = withContext(Dispatchers.IO) {
        dao.update(illustration.copy(isFavorite = !illustration.isFavorite))
    }

    suspend fun toggleCompleted(illustration: IllustrationEntity) = withContext(Dispatchers.IO) {
        dao.update(illustration.copy(isCompleted = !illustration.isCompleted))
    }

    suspend fun renameIllustration(illustration: IllustrationEntity, newTitle: String): IllustrationEntity = withContext(Dispatchers.IO) {
        val normalizedTitle = newTitle.trim()
        require(normalizedTitle.isNotEmpty()) { "Artwork title cannot be blank." }
        val updated = illustration.copy(title = normalizedTitle)
        dao.update(updated)
        syncDriveTagShortcutSafely(updated, driveService.oauthToken)
        updated
    }

    suspend fun deleteIllustration(illustration: IllustrationEntity) = withContext(Dispatchers.IO) {
        try {
            if (illustration.localImagePath.isNotBlank()) {
                val file = File(illustration.localImagePath)
                if (file.exists()) file.delete()
            }
            val driveId = illustration.driveImageId
            if (!driveId.isNullOrBlank()) {
                val stillReferenced = dao.getAllSnapshot()
                    .any { it.id != illustration.id && it.driveImageId == driveId }
                if (!stillReferenced) {
                    val thumb = driveThumbFile(driveId)
                    if (thumb.exists()) thumb.delete()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting local image", e)
        }
        dao.delete(illustration)
    }

    /**
     * Clears local artwork and its Drive library. Local deletion is restricted to
     * this app's private files directory, and PDF files are always excluded.
     */
    suspend fun clearLibraryPreservingOriginalPdfs(oauthToken: String): Pair<Int, Int> =
        withContext(Dispatchers.IO) {
            require(oauthToken.isNotBlank()) { "Connect Google Drive before clearing both libraries." }
            // Do Drive first: a permission/network failure must not clear only the phone.
            val driveDeletedCount = driveService.deleteColorNestLibraryPreservingOriginalPdfs(oauthToken)
            val items = dao.getAllSnapshot()
            val rootPath = context.filesDir.canonicalPath + File.separator
            val rootCanonicalPath = context.filesDir.canonicalPath
            var localFilesDeleted = 0

            fun deleteArtwork(file: File) {
                if (!file.exists()) return
                if (file.isDirectory) {
                    file.listFiles()?.forEach(::deleteArtwork)
                    file.delete()
                    return
                }
                if (file.extension.equals("pdf", ignoreCase = true)) return
                val canonicalPath = runCatching { file.canonicalPath }.getOrNull() ?: return
                if (canonicalPath != rootCanonicalPath && !canonicalPath.startsWith(rootPath)) return
                if (file.delete()) localFilesDeleted++
            }

            items.forEach { item ->
                if (item.localImagePath.isNotBlank()) deleteArtwork(File(item.localImagePath))
            }
            listOf("coloring_copies", "converted_pdfs", "library_psd", "drive_thumbs")
                .forEach { deleteArtwork(File(context.filesDir, it)) }
            context.filesDir.listFiles()
                ?.filter { it.isFile && it.name.startsWith("img_") && !it.extension.equals("pdf", true) }
                ?.forEach(::deleteArtwork)

            dao.deleteAll()
            items.size to driveDeletedCount
        }

    suspend fun listDriveFiles(
        token: String,
        folderId: String = "root",
        searchQuery: String = ""
    ): List<DriveFileItem> = driveService.listFiles(token, folderId, searchQuery)

    suspend fun findColorNestDriveFolderId(token: String): String? =
        driveService.getOrCreateColorNestFolder(token)

    suspend fun downloadDriveFile(token: String, fileId: String, displayName: String): File? = withContext(Dispatchers.IO) {
        val pendingDir = File(context.filesDir, "pending_imports/${UUID.randomUUID()}").apply { mkdirs() }
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "drive_file_${System.currentTimeMillis()}" }
        val targetFile = File(pendingDir, safeName)
        val ok = driveService.downloadFile(token, fileId, targetFile)
        if (ok) targetFile else null
    }

    suspend fun updateManualClassification(
        illustration: IllustrationEntity,
        category: String,
        subcategory: String,
        topic: String,
        oauthToken: String? = driveService.oauthToken
    ): IllustrationEntity = withContext(Dispatchers.IO) {
        val normalized = CategoryTaxonomy.normalizeClassification(
            rawCategory = category,
            rawSubcategory = subcategory,
            rawTopic = topic,
            allowBlankSubcategory = true,
            allowBlankTopic = true
        )
        val updatedSubject = normalized.topic.ifBlank { normalized.subcategory }.ifBlank { normalized.category }
        dao.updateClassification(
            id = illustration.id,
            title = illustration.title,
            category = normalized.category,
            subcategory = normalized.subcategory,
            topic = normalized.topic,
            subject = updatedSubject,
            difficulty = illustration.difficulty,
            theme = illustration.theme,
            description = illustration.description
        )
        val updated = illustration.copy(
            category = normalized.category,
            subcategory = normalized.subcategory,
            topic = normalized.topic,
            subject = updatedSubject
        )
        if (!illustration.isCopy) taggingService.rememberCorrection(illustration, updated)
        syncDriveTagShortcutSafely(updated, oauthToken)
        updated
    }

    suspend fun batchUpdateClassification(
        illustrationIds: List<Long>,
        category: String,
        subcategory: String,
        topic: String,
        oauthToken: String? = driveService.oauthToken
    ): Pair<Int, com.colornest.app.data.model.NormalizedClassification> = withContext(Dispatchers.IO) {
        val normalized = CategoryTaxonomy.normalizeClassification(
            rawCategory = category,
            rawSubcategory = subcategory,
            rawTopic = topic,
            allowBlankSubcategory = true,
            allowBlankTopic = true
        )
        val distinctIds = illustrationIds.distinct()
        if (distinctIds.isEmpty()) {
            return@withContext 0 to normalized
        }
        val updatedSubject = normalized.topic.ifBlank { normalized.subcategory }.ifBlank { normalized.category }
        val beforeItems = dao.getAllSnapshot().filter { it.id in distinctIds && !it.isCopy }
        var totalUpdated = 0
        distinctIds.chunked(500).forEach { chunk ->
            totalUpdated += dao.updateBatchClassification(
                ids = chunk,
                category = normalized.category,
                subcategory = normalized.subcategory,
                topic = normalized.topic,
                subject = updatedSubject
            )
        }
        beforeItems.forEach { before ->
            taggingService.rememberCorrection(
                before,
                before.copy(
                    category = normalized.category,
                    subcategory = normalized.subcategory,
                    topic = normalized.topic,
                    subject = updatedSubject
                )
            )
        }
        if (!oauthToken.isNullOrBlank()) {
            try {
                val colorNestId = driveService.getOrCreateColorNestFolder(oauthToken)
                if (colorNestId != null) {
                    val allShortcuts = driveService.listAllShortcuts(oauthToken)
                    val targetIdsSet = distinctIds.toSet()
                    dao.getAllSnapshot()
                        .filter { it.id in targetIdsSet && !it.isCopy && !it.driveImageId.isNullOrBlank() }
                        .forEach { item ->
                            val driveId = item.driveImageId ?: return@forEach
                            driveService.syncShortcutForArtwork(
                                token = oauthToken,
                                targetFileId = driveId,
                                targetTitle = item.title,
                                colorNestFolderId = colorNestId,
                                category = normalized.category,
                                subcategory = normalized.subcategory,
                                topic = normalized.topic,
                                existingShortcutsForTarget = allShortcuts.filter { it.shortcutTargetId == driveId }
                            )
                        }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed updating Drive tag shortcuts after batch classification: ${e.message}")
            }
        }
        totalUpdated to normalized
    }

    suspend fun retagIllustrationWithAi(
        illustration: IllustrationEntity,
        oauthToken: String? = driveService.oauthToken
    ): IllustrationEntity = withContext(Dispatchers.IO) {
        val workingFile = resolveBitmapSourceFile(illustration, oauthToken)
            ?: throw IllegalStateException("Illustration image file not found.")
        val bitmap = decodeSampledBitmap(workingFile, maxDim = 1600)
            ?: throw IllegalStateException("Unable to decode illustration image.")

        val whiteBacked = ImageBackgroundCleaner.compositeOnWhite(bitmap)
        val tags = try {
            taggingService.tagIllustration(whiteBacked)
        } finally {
            whiteBacked.recycle()
            bitmap.recycle()
        }

        val updatedTitle = if (illustration.isCopy) illustration.title else tags.title
        val finalCategory = if (illustration.isCopy) CategoryTaxonomy.USER_GALLERY_CATEGORY else tags.category
        val finalSubcategory = if (illustration.isCopy) tags.category else tags.subcategory
        dao.updateClassification(
            id = illustration.id,
            title = updatedTitle,
            category = finalCategory,
            subcategory = finalSubcategory,
            topic = tags.topic,
            subject = tags.subject,
            difficulty = tags.difficulty,
            theme = tags.theme,
            description = tags.description
        )
        val updated = illustration.copy(
            title = updatedTitle,
            category = finalCategory,
            subcategory = finalSubcategory,
            topic = tags.topic,
            subject = tags.subject,
            difficulty = tags.difficulty,
            theme = tags.theme,
            description = tags.description
        )
        syncDriveTagShortcutSafely(updated, oauthToken)
        updated
    }

    suspend fun generateColorPalette(
        illustration: IllustrationEntity,
        stylePreference: String
    ): ColorPalette = withContext(Dispatchers.IO) {
        val file = resolveBitmapSourceFile(illustration, driveService.oauthToken)
        val bitmap = if (file != null && file.exists()) decodeSampledBitmap(file, maxDim = 1024) else null
        val whiteBacked = bitmap?.let { ImageBackgroundCleaner.compositeOnWhite(it) }
        val palette = try {
            paletteService.generatePalette(
                illustration = illustration,
                stylePreference = stylePreference,
                bitmap = whiteBacked
            )
        } finally {
            whiteBacked?.recycle()
            bitmap?.recycle()
        }
        dao.updateColorPalette(illustration.id, palette.toJson())
        palette
    }

    suspend fun createColoringCopy(
        source: IllustrationEntity,
        initialShareCount: Int = 1,
        initialSharedAt: Long? = System.currentTimeMillis()
    ): IllustrationEntity = withContext(Dispatchers.IO) {
        val sourceFile = ensureReadableArtworkFile(source, driveService.oauthToken)
            ?: throw IllegalStateException("Original illustration file could not be found on phone or Drive.")

        val rootOriginalId = if (source.isCopy && source.originalId != null) {
            source.originalId
        } else {
            source.id
        }
        val originalEntity = if (source.isCopy && source.originalId != null) {
            dao.getById(rootOriginalId)
        } else {
            source
        }
        val baseTitle = originalEntity?.title ?: source.title
        val copyNumber = dao.countCopiesForOriginal(rootOriginalId) + 1

        val copiesDir = File(context.filesDir, "coloring_copies").apply { mkdirs() }
        val safeBase = baseTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(32).ifBlank { "page" }
        val copyFile = File(copiesDir, "${safeBase}_copy${copyNumber}_${System.currentTimeMillis()}.psd")

        if (sourceFile.extension.equals("psd", ignoreCase = true)) {
            sourceFile.copyTo(copyFile, overwrite = false)
        } else {
            LayeredPsdExporter.exportLayeredPsd(sourceFile, copyFile)
        }

        val userGallerySubcategory = source.category
            .takeIf { it.isNotBlank() && !it.equals(CategoryTaxonomy.USER_GALLERY_CATEGORY, ignoreCase = true) }
            ?: source.subcategory.ifBlank { "Shared Copies" }
        val userGalleryTopic = source.topic.ifBlank { source.subject }

        val now = System.currentTimeMillis()
        val copyEntity = IllustrationEntity(
            title = "$baseTitle — Copy $copyNumber",
            subject = source.subject,
            difficulty = source.difficulty,
            theme = source.theme,
            description = source.description,
            localImagePath = copyFile.absolutePath,
            driveImageId = null,
            pdfName = source.pdfName,
            isFavorite = false,
            timestamp = now,
            isCopy = true,
            originalId = rootOriginalId,
            category = CategoryTaxonomy.USER_GALLERY_CATEGORY,
            subcategory = userGallerySubcategory,
            topic = userGalleryTopic,
            colorPaletteJson = source.colorPaletteJson,
            shareCount = initialShareCount,
            lastSharedAt = initialSharedAt
        )
        val newId = dao.insert(copyEntity)
        copyEntity.copy(id = newId)
    }

    suspend fun prepareCopyForSharing(illustration: IllustrationEntity): Pair<IllustrationEntity, Boolean> =
        withContext(Dispatchers.IO) {
            if (!illustration.isCopy) {
                val createdCopy = createColoringCopy(
                    source = illustration,
                    initialShareCount = 1,
                    initialSharedAt = System.currentTimeMillis()
                )
                createdCopy to true
            } else {
                val now = System.currentTimeMillis()
                val updatedCount = illustration.shareCount + 1
                dao.recordShare(
                    id = illustration.id,
                    shareCount = updatedCount,
                    lastSharedAt = now,
                    category = CategoryTaxonomy.USER_GALLERY_CATEGORY
                )
                illustration.copy(
                    shareCount = updatedCount,
                    lastSharedAt = now,
                    category = CategoryTaxonomy.USER_GALLERY_CATEGORY
                ) to false
            }
        }

    suspend fun replaceCopyImageFromUri(
        copy: IllustrationEntity,
        pickedImageUri: Uri
    ): IllustrationEntity = withContext(Dispatchers.IO) {
        if (!copy.isCopy) {
            throw IllegalArgumentException("Only coloring copies can be updated; originals cannot be overwritten.")
        }

        val copiesDir = File(context.filesDir, "coloring_copies").apply { mkdirs() }
        val newCopyFile = File(copiesDir, "copy_${copy.id}_${System.currentTimeMillis()}.psd")

        val decoded = context.contentResolver.openInputStream(pickedImageUri)?.use { input ->
            BitmapFactory.decodeStream(input)
        } ?: throw IllegalStateException("Unable to read selected artwork image.")
        val decodedBitmap = ensureArgbBitmap(decoded)

        try {
            ImageBackgroundCleaner.removeWhiteAndMakeTransparent(decodedBitmap)
            writeLayeredPsdFromBitmap(decodedBitmap, newCopyFile)
        } finally {
            decodedBitmap.recycle()
        }

        val oldFile = File(copy.localImagePath)
        if (oldFile.exists() && oldFile.absolutePath != newCopyFile.absolutePath) {
            oldFile.delete()
        }

        val updatedTimestamp = System.currentTimeMillis()
        dao.updateImageAndTimestamp(
            id = copy.id,
            localImagePath = newCopyFile.absolutePath,
            timestamp = updatedTimestamp,
            driveImageId = null
        )

        copy.copy(
            localImagePath = newCopyFile.absolutePath,
            timestamp = updatedTimestamp,
            driveImageId = null
        )
    }

    fun getShareableUri(illustration: IllustrationEntity): Uri {
        val file = File(illustration.localImagePath)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun getShareableUriForCopy(copy: IllustrationEntity): Uri = getShareableUri(copy)

    suspend fun uploadCopyToDrive(copyId: Long, oauthToken: String): Boolean = withContext(Dispatchers.IO) {
        val copy = dao.getById(copyId) ?: return@withContext false
        val copyFile = File(copy.localImagePath)
        if (!copyFile.exists()) return@withContext false

        val colorNestId = driveService.getOrCreateColorNestFolder(oauthToken) ?: return@withContext false
        val coloredCopiesFolderId = driveService.getOrCreateSubfolder(
            token = oauthToken,
            parentId = colorNestId,
            subfolderName = DriveFileItem.COLORED_COPIES_FOLDER_NAME
        ) ?: return@withContext false

        val thumbBytes = driveService.createDriveThumbnailPngBytesFromFile(copyFile)
        val driveId = driveService.uploadFile(
            token = oauthToken,
            file = copyFile,
            parentFolderId = coloredCopiesFolderId,
            mimeType = DriveFileItem.PSD_MIME_TYPE,
            thumbnailPngBytes = thumbBytes
        )

        if (!driveId.isNullOrBlank()) {
            dao.updateDriveImageId(copyId, driveId)
            true
        } else {
            false
        }
    }

    suspend fun stageUriToLocalFile(uri: Uri, displayName: String): File? = withContext(Dispatchers.IO) {
        try {
            val pendingDir = File(context.filesDir, "pending_imports/${UUID.randomUUID()}").apply { mkdirs() }
            val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .ifBlank { "imported_file_${System.currentTimeMillis()}" }
            val targetFile = File(pendingDir, safeName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            targetFile
        } catch (e: Exception) {
            Log.e(TAG, "Error staging URI to local file: $displayName", e)
            null
        }
    }

    suspend fun processImageFile(
        imageFile: File,
        displayName: String,
        oauthToken: String?,
        existingDriveFileId: String? = null,
        deleteOriginalAfterUpload: Boolean = false,
        categoryOverride: String? = null
    ): Int = withContext(Dispatchers.IO) {
        if (!imageFile.exists()) {
            throw IllegalStateException("Staged image file not found: $displayName")
        }

        val decoded = decodeSampledBitmap(imageFile, maxDim = 2000)
            ?: throw IllegalStateException("Unable to decode image file: $displayName")
        val bitmap = ensureArgbBitmap(decoded)

        ImageBackgroundCleaner.removeWhiteAndMakeTransparent(bitmap)

        try {
            currentCoroutineContext().ensureActive()
            val imgFile = File(
                context.filesDir,
                "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.psd"
            )
            if (imageFile.extension.equals("psd", ignoreCase = true)) {
                imageFile.copyTo(imgFile, overwrite = false)
            } else {
                writeLayeredPsdFromBitmap(bitmap, imgFile)
            }

            val importedTitle = displayName.substringBeforeLast('.').ifBlank { "Imported Image" }
            val finalCategory = categoryOverride?.takeIf { it.isNotBlank() }
                ?: CategoryTaxonomy.UNCATEGORIZED_CATEGORY
            val finalSubcategory = ""
            val finalTopic = ""

            val sourceWasPsd = imageFile.extension.equals("psd", ignoreCase = true)
            var driveImageId: String? = existingDriveFileId.takeIf { sourceWasPsd }
            if (!oauthToken.isNullOrEmpty()) {
                val colorNestId = driveService.getOrCreateColorNestFolder(oauthToken)
                val originalsId = colorNestId?.let {
                    driveService.getOrCreateSubfolder(oauthToken, it, DriveFileItem.ORIGINALS_FOLDER_NAME)
                }
                val targetDriveFolderId = originalsId ?: colorNestId
                val thumbBytes = driveService.createDriveThumbnailPngBytesFromBitmap(bitmap)

                if (targetDriveFolderId != null) {
                    if (sourceWasPsd && !existingDriveFileId.isNullOrBlank()) {
                        val moveStatus = driveService.moveFileToFolder(
                            token = oauthToken,
                            fileId = existingDriveFileId,
                            targetFolderId = targetDriveFolderId,
                            newName = imgFile.name,
                            thumbnailPngBytes = thumbBytes
                        )
                        if (moveStatus == DriveMoveStatus.SUCCESS) {
                            driveImageId = existingDriveFileId
                        } else {
                            driveImageId = driveService.uploadFile(
                                token = oauthToken,
                                file = imgFile,
                                parentFolderId = targetDriveFolderId,
                                mimeType = DriveFileItem.PSD_MIME_TYPE,
                                thumbnailPngBytes = thumbBytes
                            )
                        }
                    } else {
                        val uploadedId = driveService.uploadFile(
                            token = oauthToken,
                            file = imgFile,
                            parentFolderId = targetDriveFolderId,
                            mimeType = DriveFileItem.PSD_MIME_TYPE,
                            thumbnailPngBytes = thumbBytes
                        )
                        if (!uploadedId.isNullOrBlank()) {
                            driveImageId = uploadedId
                            if (!existingDriveFileId.isNullOrBlank() && colorNestId != null) {
                                val existingMeta = runCatching {
                                    driveService.getFileMetadata(oauthToken, existingDriveFileId)
                                }.getOrNull()
                                if (existingMeta != null && colorNestId in existingMeta.parents) {
                                    runCatching { driveService.deleteFile(oauthToken, existingDriveFileId) }
                                }
                            }
                        }
                    }

                    if (!driveImageId.isNullOrBlank() && colorNestId != null) {
                        runCatching {
                            driveService.syncShortcutForArtwork(
                                token = oauthToken,
                                targetFileId = driveImageId!!,
                                targetTitle = importedTitle,
                                colorNestFolderId = colorNestId,
                                category = finalCategory,
                                subcategory = finalSubcategory,
                                topic = finalTopic
                            )
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            Log.w(TAG, "Failed creating Drive shortcut for $importedTitle: ${err.message}")
                        }
                    }
                }
            }

            var finalLocalPath = imgFile.absolutePath
            if (deleteOriginalAfterUpload && !driveImageId.isNullOrBlank()) {
                cachePreviewThumbnailFromBitmap(bitmap, driveImageId!!)
                if (imgFile.delete()) {
                    finalLocalPath = ""
                }
            }

            val entity = IllustrationEntity(
                title = importedTitle,
                subject = "",
                difficulty = "Medium",
                theme = "",
                description = "",
                localImagePath = finalLocalPath,
                driveImageId = driveImageId,
                pdfName = displayName,
                isCopy = false,
                originalId = null,
                category = finalCategory,
                subcategory = finalSubcategory,
                topic = finalTopic
            )
            dao.insert(entity)
            1
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun processPdfFile(
        pdfFile: File,
        pdfName: String,
        oauthToken: String?,
        uploadOriginalPdfToDrive: Boolean = true,
        deleteOriginalAfterUpload: Boolean = false,
        onProgress: suspend (Int, Int) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        var processedCount = 0
        var parcelFileDescriptor: ParcelFileDescriptor? = null
        var pdfRenderer: PdfRenderer? = null

        try {
            if (!pdfFile.exists()) {
                throw IllegalStateException("Staged PDF file not found: $pdfName")
            }

            parcelFileDescriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
            pdfRenderer = PdfRenderer(parcelFileDescriptor)
            val pageCount = pdfRenderer.pageCount
            if (pageCount == 0) {
                throw IllegalStateException("PDF has no pages: $pdfName")
            }

            var colorNestId: String? = null
            var originalsFolderId: String? = null
            if (!oauthToken.isNullOrEmpty()) {
                colorNestId = driveService.getOrCreateColorNestFolder(oauthToken)
                if (colorNestId != null) {
                    originalsFolderId = driveService.getOrCreateSubfolder(
                        oauthToken,
                        colorNestId,
                        DriveFileItem.ORIGINALS_FOLDER_NAME
                    ) ?: colorNestId
                    if (uploadOriginalPdfToDrive) {
                        val pdfSubfolderId = driveService.getOrCreateSubfolder(
                            oauthToken,
                            colorNestId,
                            DriveFileItem.ORIGINAL_PDFS_FOLDER_NAME
                        ) ?: colorNestId
                        if (pdfSubfolderId != null) {
                            try {
                                driveService.uploadFile(oauthToken, pdfFile, pdfSubfolderId, "application/pdf")
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to upload original PDF to Drive", e)
                            }
                        }
                    }
                }
            }

            val convertedPdfDir = File(context.filesDir, "converted_pdfs").apply { mkdirs() }

            for (i in 0 until pageCount) {
                currentCoroutineContext().ensureActive()
                onProgress(i + 1, pageCount)
                val page = pdfRenderer.openPage(i)

                // Render PDF pages at print quality instead of shrinking every page
                // to a small fixed preview size. PdfRenderer page dimensions are in
                // points (1/72 inch), so 300 DPI preserves fine line art and text.
                // Keep a generous safety ceiling for unusually large/custom PDF pages;
                // normal Letter/A4 pages render at their full 300-DPI dimensions.
                val printScale = 300f / 72f
                val maxDimension = 12_000
                val safetyScale = minOf(
                    maxDimension.toFloat() / page.width.toFloat(),
                    maxDimension.toFloat() / page.height.toFloat()
                ).coerceAtMost(1f)
                val scale = minOf(printScale, safetyScale)
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                    ImageBackgroundCleaner.removeWhiteAndMakeTransparent(bitmap)
                } finally {
                    page.close()
                }

                try {
                    val imgFile = File(
                        convertedPdfDir,
                        "page_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}_$i.psd"
                    )
                    writeLayeredPsdFromBitmap(bitmap, imgFile)

                    val fallbackTitle = "${pdfName.removeSuffix(".pdf")} - Page ${i + 1}"
                    val finalCategory = CategoryTaxonomy.UNCATEGORIZED_CATEGORY

                    var driveImageId: String? = null
                    val targetDriveFolderId = originalsFolderId ?: colorNestId
                    if (!oauthToken.isNullOrEmpty() && targetDriveFolderId != null) {
                        val thumbBytes = driveService.createDriveThumbnailPngBytesFromBitmap(bitmap)
                        driveImageId = driveService.uploadFile(
                            token = oauthToken,
                            file = imgFile,
                            parentFolderId = targetDriveFolderId,
                            mimeType = DriveFileItem.PSD_MIME_TYPE,
                            thumbnailPngBytes = thumbBytes
                        )
                        if (!driveImageId.isNullOrBlank() && colorNestId != null) {
                            runCatching {
                                driveService.syncShortcutForArtwork(
                                    token = oauthToken,
                                    targetFileId = driveImageId!!,
                                    targetTitle = fallbackTitle,
                                    colorNestFolderId = colorNestId!!,
                                    category = finalCategory,
                                    subcategory = "",
                                    topic = ""
                                )
                            }.onFailure { err ->
                                if (err is CancellationException) throw err
                                Log.w(TAG, "Failed creating Drive shortcut for $fallbackTitle: ${err.message}")
                            }
                        }
                    }

                    var finalLocalPath = imgFile.absolutePath
                    if (deleteOriginalAfterUpload && !driveImageId.isNullOrBlank()) {
                        cachePreviewThumbnailFromBitmap(bitmap, driveImageId!!)
                        if (imgFile.delete()) {
                            finalLocalPath = ""
                        }
                    }

                    val entity = IllustrationEntity(
                        title = fallbackTitle,
                        subject = "",
                        difficulty = "Medium",
                        theme = "",
                        description = "",
                        localImagePath = finalLocalPath,
                        driveImageId = driveImageId,
                        pdfName = pdfName,
                        isCopy = false,
                        originalId = null,
                        category = finalCategory,
                        subcategory = "",
                        topic = ""
                    )
                    dao.insert(entity)
                    processedCount++
                } finally {
                    bitmap.recycle()
                }
            }
        } finally {
            try {
                pdfRenderer?.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing PdfRenderer", e)
            }
            try {
                parcelFileDescriptor?.close()
            } catch (e: Exception) {
                Log.w(TAG, "Error closing ParcelFileDescriptor", e)
            }
        }
        processedCount
    }

    /** Writes a layered PSD directly to the library; the temporary PNG exists only in cache. */
    private fun writeLayeredPsdFromBitmap(bitmap: Bitmap, destination: File) {
        val temporaryPng = File(context.cacheDir, "psd_source_${UUID.randomUUID()}.png")
        try {
            FileOutputStream(temporaryPng).use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                    "Unable to encode temporary PSD source image."
                }
            }
            LayeredPsdExporter.exportLayeredPsd(temporaryPng, destination)
        } finally {
            temporaryPng.delete()
        }
    }

    private fun ensureArgbBitmap(source: Bitmap): Bitmap {
        if (source.config == Bitmap.Config.ARGB_8888 && source.isMutable) {
            source.setHasAlpha(true)
            return source
        }
        val argbBitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        argbBitmap.setHasAlpha(true)
        val canvas = android.graphics.Canvas(argbBitmap)
        canvas.drawBitmap(source, 0f, 0f, null)
        if (source !== argbBitmap && !source.isRecycled) {
            source.recycle()
        }
        return argbBitmap
    }

    private fun decodeSampledBitmap(file: File, maxDim: Int): Bitmap? {
        return try {
            if (file.extension.equals("psd", ignoreCase = true)) {
                val fullSize = PsdPreview.decode(file) ?: return null
                val largest = maxOf(fullSize.width, fullSize.height)
                if (largest <= maxDim) return fullSize
                val scale = maxDim.toFloat() / largest.toFloat()
                val sampled = Bitmap.createScaledBitmap(
                    fullSize,
                    (fullSize.width * scale).toInt().coerceAtLeast(1),
                    (fullSize.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (sampled !== fullSize) fullSize.recycle()
                return sampled
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val largest = maxOf(w, h)
                    if (largest > maxDim && largest > 0) {
                        val scale = maxDim.toFloat() / largest.toFloat()
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sampleSize = 1
                val largest = maxOf(bounds.outWidth, bounds.outHeight)
                while (largest / sampleSize > maxDim * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error decoding bitmap ${file.name}", e)
            null
        }
    }

    suspend fun migrateExistingConvertedPdfsToDedicatedFolder() = withContext(Dispatchers.IO) {
        try {
            val convertedPdfDir = File(context.filesDir, "converted_pdfs").apply { mkdirs() }
            val allItems = dao.getAllSnapshot()
            for (item in allItems) {
                if (item.isCopy) continue
                val isPdfSource = item.pdfName.endsWith(".pdf", ignoreCase = true) ||
                    File(item.localImagePath).name.startsWith("page_")
                if (!isPdfSource) continue

                val currentFile = File(item.localImagePath)
                if (!currentFile.exists()) continue
                if (currentFile.parentFile?.absolutePath == convertedPdfDir.absolutePath) continue

                val destFile = File(convertedPdfDir, currentFile.name)
                if (!destFile.exists()) {
                    currentFile.copyTo(destFile, overwrite = false)
                }
                if (destFile.exists() && destFile.length() > 0L) {
                    if (currentFile.absolutePath != destFile.absolutePath) {
                        currentFile.delete()
                    }
                    dao.updateLocalImagePath(item.id, destFile.absolutePath)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed migrating converted PDFs into converted_pdfs folder", e)
        }
    }

    suspend fun scanForDuplicates(
        onProgress: suspend (Int, Int) -> Unit
    ): Pair<Int, List<DuplicateGroup>> = withContext(Dispatchers.IO) {
        val all = dao.getAllSnapshot()
        val groups = DuplicateScanner.findDuplicateGroups(all, onProgress)
        all.size to groups
    }

    suspend fun deleteDuplicateIllustrations(
        deleteIds: Set<Long>,
        groups: List<DuplicateGroup>
    ): Pair<Int, Long> = withContext(Dispatchers.IO) {
        if (deleteIds.isEmpty()) return@withContext 0 to 0L

        // Preserve originalId links for any User Gallery copies whose original is being deleted
        for (group in groups) {
            val keptOriginal = group.entries
                .firstOrNull { !it.illustration.isCopy && it.illustration.id !in deleteIds }
                ?.illustration
            if (keptOriginal != null) {
                group.entries
                    .filter { !it.illustration.isCopy && it.illustration.id in deleteIds }
                    .forEach { deletedEntry ->
                        dao.reassignOriginalId(deletedEntry.illustration.id, keptOriginal.id)
                    }
            }
        }

        val allBeforeDelete = dao.getAllSnapshot()
        val byId = allBeforeDelete.associateBy { it.id }
        val remainingPaths = allBeforeDelete
            .filter { it.id !in deleteIds }
            .map { it.localImagePath }
            .toSet()

        var deletedCount = 0
        var freedBytes = 0L

        for (id in deleteIds) {
            val item = byId[id] ?: continue
            val path = item.localImagePath
            if (path !in remainingPaths) {
                try {
                    val file = File(path)
                    if (file.exists() && file.isFile) {
                        val size = file.length()
                        if (file.delete()) {
                            freedBytes += size
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed deleting duplicate file $path", e)
                }
            }
            dao.deleteById(id)
            deletedCount++
        }

        deletedCount to freedBytes
    }

    suspend fun getPhoneCopiesSummary(): DeleteCopiesSummary = withContext(Dispatchers.IO) {
        val copies = dao.getAllSnapshot().filter { it.isCopy }
        var totalBytes = 0L
        var syncedCopies = 0
        var syncedBytes = 0L

        for (copy in copies) {
            val file = File(copy.localImagePath)
            val size = if (file.exists() && file.isFile) file.length() else 0L
            totalBytes += size
            if (!copy.driveImageId.isNullOrBlank()) {
                syncedCopies++
                syncedBytes += size
            }
        }

        DeleteCopiesSummary(
            totalCopies = copies.size,
            syncedCopies = syncedCopies,
            totalBytes = totalBytes,
            syncedBytes = syncedBytes
        )
    }

    suspend fun deleteCopiesFromPhone(onlySyncedToDrive: Boolean = false): DeleteCopiesResult =
        withContext(Dispatchers.IO) {
            val allItems = dao.getAllSnapshot()
            val targets = allItems.filter { item ->
                item.isCopy && (!onlySyncedToDrive || !item.driveImageId.isNullOrBlank())
            }
            val targetIds = targets.map { it.id }.toSet()
            val remainingPaths = allItems
                .filter { it.id !in targetIds }
                .map { it.localImagePath }
                .toSet()

            var deletedCount = 0
            var freedBytes = 0L

            for (copy in targets) {
                val path = copy.localImagePath
                if (path !in remainingPaths) {
                    try {
                        val file = File(path)
                        if (file.exists() && file.isFile) {
                            val size = file.length()
                            if (file.delete()) {
                                freedBytes += size
                            }
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed deleting local copy file $path", e)
                    }
                }
                dao.deleteById(copy.id)
                deletedCount++
            }

            if (!onlySyncedToDrive) {
                val copiesDir = File(context.filesDir, "coloring_copies")
                if (copiesDir.exists() && copiesDir.isDirectory) {
                    copiesDir.listFiles()?.forEach { orphan ->
                        if (orphan.isFile && orphan.absolutePath !in remainingPaths) {
                            val size = orphan.length()
                            if (orphan.delete()) {
                                freedBytes += size
                            }
                        }
                    }
                }
            }

            DeleteCopiesResult(deletedCount = deletedCount, freedBytes = freedBytes)
        }

    suspend fun getPhoneOriginalsSummary(): DeleteOriginalsSummary = withContext(Dispatchers.IO) {
        val originals = dao.getAllSnapshot().filter { !it.isCopy }
        var totalLocalOriginals = 0
        var uploadedLocalOriginals = 0
        var unsyncedLocalOriginals = 0
        var uploadedBytes = 0L
        var unsyncedBytes = 0L

        for (item in originals) {
            if (item.localImagePath.isBlank()) continue
            val file = File(item.localImagePath)
            if (!file.exists() || !file.isFile) continue
            val size = file.length()
            totalLocalOriginals++
            if (!item.driveImageId.isNullOrBlank()) {
                uploadedLocalOriginals++
                uploadedBytes += size
            } else {
                unsyncedLocalOriginals++
                unsyncedBytes += size
            }
        }

        DeleteOriginalsSummary(
            totalLocalOriginals = totalLocalOriginals,
            uploadedLocalOriginals = uploadedLocalOriginals,
            unsyncedLocalOriginals = unsyncedLocalOriginals,
            uploadedBytes = uploadedBytes,
            unsyncedBytes = unsyncedBytes
        )
    }

    suspend fun deleteUploadedOriginalsFromPhone(
        oauthToken: String? = null,
        uploadUnsyncedFirst: Boolean = false,
        onProgress: suspend (String) -> Unit = {}
    ): DeleteOriginalsResult = withContext(Dispatchers.IO) {
        var uploadedBeforeDelete = 0

        if (uploadUnsyncedFirst && !oauthToken.isNullOrBlank()) {
            val allItems = dao.getAllSnapshot()
            val unsynced = allItems.filter {
                !it.isCopy && it.driveImageId.isNullOrBlank() &&
                    it.localImagePath.isNotBlank() && File(it.localImagePath).isFile
            }
            if (unsynced.isNotEmpty()) {
                val colorNestId = driveService.getOrCreateColorNestFolder(oauthToken)
                    ?: error("Could not access ColorNest folder on Google Drive.")
                val originalsId = driveService.getOrCreateSubfolder(
                    oauthToken,
                    colorNestId,
                    DriveFileItem.ORIGINALS_FOLDER_NAME
                ) ?: error("Could not create ColorNest/Originals folder on Google Drive.")
                val existingShortcuts = driveService.listAllShortcuts(oauthToken)

                unsynced.forEachIndexed { index, item ->
                    currentCoroutineContext().ensureActive()
                    onProgress("Uploading ${index + 1} of ${unsynced.size}: ${item.title}")
                    val file = File(item.localImagePath)
                    val thumbBytes = driveService.createDriveThumbnailPngBytesFromFile(file)
                    val driveId = driveService.uploadFile(
                        token = oauthToken,
                        file = file,
                        parentFolderId = originalsId,
                        mimeType = DriveFileItem.PSD_MIME_TYPE,
                        thumbnailPngBytes = thumbBytes
                    )
                    if (!driveId.isNullOrBlank()) {
                        dao.updateDriveImageId(item.id, driveId)
                        runCatching {
                            driveService.syncShortcutForArtwork(
                                token = oauthToken,
                                targetFileId = driveId,
                                targetTitle = item.title,
                                colorNestFolderId = colorNestId,
                                category = item.category,
                                subcategory = item.subcategory,
                                topic = item.topic,
                                existingShortcutsForTarget = existingShortcuts.filter { it.shortcutTargetId == driveId }
                            )
                        }
                        uploadedBeforeDelete++
                    }
                }
            }
        }

        val allAfterUpload = dao.getAllSnapshot()
        val deletableTargets = allAfterUpload.filter { item ->
            !item.isCopy &&
                !item.driveImageId.isNullOrBlank() &&
                item.localImagePath.isNotBlank() &&
                File(item.localImagePath).isFile
        }
        val targetIds = deletableTargets.map { it.id }.toSet()
        val pathsKeptByOtherRows = allAfterUpload
            .filter { it.id !in targetIds && it.localImagePath.isNotBlank() }
            .map { it.localImagePath }
            .toSet()

        var deletedCount = 0
        var freedBytes = 0L

        for (item in deletableTargets) {
            currentCoroutineContext().ensureActive()
            val file = File(item.localImagePath)
            val driveId = item.driveImageId ?: continue
            cachePreviewThumbnailFromFile(file, driveId)

            if (item.localImagePath !in pathsKeptByOtherRows && file.exists() && file.isFile) {
                val size = file.length()
                if (file.delete()) {
                    freedBytes += size
                }
            }
            dao.updateLocalImagePath(item.id, "")
            deletedCount++
        }

        DeleteOriginalsResult(
            deletedCount = deletedCount,
            uploadedBeforeDeleteCount = uploadedBeforeDelete,
            freedBytes = freedBytes
        )
    }

    suspend fun deleteSingleOriginalFromPhone(illustration: IllustrationEntity): Long =
        withContext(Dispatchers.IO) {
            if (illustration.isCopy) {
                throw IllegalArgumentException("Use Delete Copy for User Gallery copies.")
            }
            val driveId = illustration.driveImageId?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Upload this original to Google Drive first before removing it from your phone.")

            val path = illustration.localImagePath
            if (path.isBlank()) return@withContext 0L
            val file = File(path)
            if (!file.exists() || !file.isFile) {
                dao.updateLocalImagePath(illustration.id, "")
                return@withContext 0L
            }

            cachePreviewThumbnailFromFile(file, driveId)

            val sharedByOther = dao.getAllSnapshot()
                .any { it.id != illustration.id && it.localImagePath == path }

            var freedBytes = 0L
            if (!sharedByOther) {
                val size = file.length()
                if (file.delete()) {
                    freedBytes = size
                }
            }
            dao.updateLocalImagePath(illustration.id, "")
            freedBytes
        }

    suspend fun uploadSingleOriginalToDrive(
        illustration: IllustrationEntity,
        oauthToken: String
    ): IllustrationEntity = withContext(Dispatchers.IO) {
        if (illustration.isCopy) return@withContext illustration
        val colorNestId = driveService.getOrCreateColorNestFolder(oauthToken)
            ?: error("Could not access ColorNest folder on Google Drive.")
        val originalsId = driveService.getOrCreateSubfolder(
            oauthToken,
            colorNestId,
            DriveFileItem.ORIGINALS_FOLDER_NAME
        ) ?: error("Could not create ColorNest/Originals folder on Google Drive.")

        val localFile = File(illustration.localImagePath)
        val thumbBytes = if (localFile.isFile) {
            driveService.createDriveThumbnailPngBytesFromFile(localFile)
        } else null

        var finalDriveId = illustration.driveImageId
        if (!finalDriveId.isNullOrBlank()) {
            val status = driveService.moveFileToFolder(
                token = oauthToken,
                fileId = finalDriveId,
                targetFolderId = originalsId,
                thumbnailPngBytes = thumbBytes
            )
            if ((status == DriveMoveStatus.NOT_FOUND || status == DriveMoveStatus.PERMISSION_DENIED) && localFile.isFile) {
                finalDriveId = driveService.uploadFile(
                    token = oauthToken,
                    file = localFile,
                    parentFolderId = originalsId,
                    mimeType = DriveFileItem.PSD_MIME_TYPE,
                    thumbnailPngBytes = thumbBytes
                )
            }
        } else {
            if (!localFile.isFile) {
                throw IllegalStateException("Local original file not found for '${illustration.title}'.")
            }
            finalDriveId = driveService.uploadFile(
                token = oauthToken,
                file = localFile,
                parentFolderId = originalsId,
                mimeType = DriveFileItem.PSD_MIME_TYPE,
                thumbnailPngBytes = thumbBytes
            )
        }

        if (finalDriveId.isNullOrBlank()) {
            throw IllegalStateException("Failed uploading '${illustration.title}' to Google Drive Originals.")
        }

        dao.updateDriveImageId(illustration.id, finalDriveId)
        driveService.syncShortcutForArtwork(
            token = oauthToken,
            targetFileId = finalDriveId,
            targetTitle = illustration.title,
            colorNestFolderId = colorNestId,
            category = illustration.category,
            subcategory = illustration.subcategory,
            topic = illustration.topic
        )
        illustration.copy(driveImageId = finalDriveId)
    }

    suspend fun restoreOriginalFromDriveToPhone(
        illustration: IllustrationEntity,
        oauthToken: String
    ): IllustrationEntity = withContext(Dispatchers.IO) {
        val driveId = illustration.driveImageId?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("No Google Drive file ID is linked to '${illustration.title}'.")
        val targetDir = if (illustration.pdfName.endsWith(".pdf", ignoreCase = true)) {
            File(context.filesDir, "converted_pdfs")
        } else {
            context.filesDir
        }.apply { mkdirs() }
        val targetFile = File(targetDir, "restored_${illustration.id}_${System.currentTimeMillis()}.psd")
        if (!driveService.downloadFile(oauthToken, driveId, targetFile)) {
            targetFile.delete()
            throw IllegalStateException("Could not download '${illustration.title}' from Google Drive.")
        }
        dao.updateLocalImagePath(illustration.id, targetFile.absolutePath)
        illustration.copy(localImagePath = targetFile.absolutePath)
    }

    suspend fun syncAndOrganizeOriginalsWithDrive(
        oauthToken: String,
        onProgress: suspend (String) -> Unit = {}
    ): DriveOrganizeResult = withContext(Dispatchers.IO) {
        val colorNestId = driveService.getOrCreateColorNestFolder(oauthToken)
            ?: error("Could not access ColorNest folder on Google Drive.")
        val originalsId = driveService.getOrCreateSubfolder(
            oauthToken,
            colorNestId,
            DriveFileItem.ORIGINALS_FOLDER_NAME
        ) ?: error("Could not create ColorNest/Originals folder on Google Drive.")

        var movedCount = 0
        var uploadedCount = 0
        var shortcutsSyncedCount = 0

        val allItems = dao.getAllSnapshot()
        val copyCloudIds = allItems.filter { it.isCopy }
            .mapNotNull { it.cloudId?.takeIf(String::isNotBlank) }
            .toSet()

        // 1. Move any loose image/PSD files sitting in ColorNest root or legacy Converted PDFs into Originals
        val rootItems = driveService.listFolderContents(oauthToken, colorNestId)
        val legacyConvertedFolderId = driveService.findSubfolder(
            oauthToken,
            colorNestId,
            DriveFileItem.LEGACY_CONVERTED_PDFS_FOLDER_NAME
        )
        val legacyConvertedItems = legacyConvertedFolderId?.let {
            driveService.listFolderContents(oauthToken, it)
        }.orEmpty()

        val looseOriginalDriveFiles = (rootItems + legacyConvertedItems).filter { item ->
            !item.isFolder &&
                !item.isShortcut &&
                item.name != "library-manifest.json" &&
                !item.isPdf &&
                (item.isImage || item.isPsd) &&
                item.name.substringBeforeLast('.') !in copyCloudIds
        }
        for (looseFile in looseOriginalDriveFiles) {
            currentCoroutineContext().ensureActive()
            val status = driveService.moveFileToFolder(
                token = oauthToken,
                fileId = looseFile.id,
                targetFolderId = originalsId
            )
            if (status == DriveMoveStatus.SUCCESS) {
                movedCount++
            }
        }

        // 2. Ensure every original in Room lives in ColorNest/Originals with thumbnail & tag shortcut
        val originals = allItems.filter { !it.isCopy }
        val existingShortcuts = driveService.listAllShortcuts(oauthToken)
        originals.forEachIndexed { index, item ->
            currentCoroutineContext().ensureActive()
            onProgress("Organizing ${index + 1} of ${originals.size}: ${item.title}")
            val localFile = if (item.localImagePath.isNotBlank()) File(item.localImagePath) else null
            val thumbBytes = when {
                localFile != null && localFile.isFile -> driveService.createDriveThumbnailPngBytesFromFile(localFile)
                !item.driveImageId.isNullOrBlank() -> {
                    val cachedThumb = driveThumbFile(item.driveImageId)
                    if (cachedThumb.isFile) driveService.createDriveThumbnailPngBytesFromFile(cachedThumb) else null
                }
                else -> null
            }

            var effectiveDriveId = item.driveImageId
            if (!effectiveDriveId.isNullOrBlank()) {
                val moveStatus = driveService.moveFileToFolder(
                    token = oauthToken,
                    fileId = effectiveDriveId,
                    targetFolderId = originalsId,
                    thumbnailPngBytes = thumbBytes
                )
                if (moveStatus == DriveMoveStatus.SUCCESS) {
                    movedCount++
                } else if ((moveStatus == DriveMoveStatus.NOT_FOUND || moveStatus == DriveMoveStatus.PERMISSION_DENIED) &&
                    localFile != null && localFile.isFile
                ) {
                    effectiveDriveId = driveService.uploadFile(
                        token = oauthToken,
                        file = localFile,
                        parentFolderId = originalsId,
                        mimeType = DriveFileItem.PSD_MIME_TYPE,
                        thumbnailPngBytes = thumbBytes
                    )
                    if (!effectiveDriveId.isNullOrBlank()) {
                        dao.updateDriveImageId(item.id, effectiveDriveId)
                        uploadedCount++
                    }
                }
            } else if (localFile != null && localFile.isFile) {
                effectiveDriveId = driveService.uploadFile(
                    token = oauthToken,
                    file = localFile,
                    parentFolderId = originalsId,
                    mimeType = DriveFileItem.PSD_MIME_TYPE,
                    thumbnailPngBytes = thumbBytes
                )
                if (!effectiveDriveId.isNullOrBlank()) {
                    dao.updateDriveImageId(item.id, effectiveDriveId)
                    uploadedCount++
                }
            }

            if (!effectiveDriveId.isNullOrBlank()) {
                val shortcutId = driveService.syncShortcutForArtwork(
                    token = oauthToken,
                    targetFileId = effectiveDriveId,
                    targetTitle = item.title,
                    colorNestFolderId = colorNestId,
                    category = item.category,
                    subcategory = item.subcategory,
                    topic = item.topic,
                    existingShortcutsForTarget = existingShortcuts.filter { it.shortcutTargetId == effectiveDriveId }
                )
                if (!shortcutId.isNullOrBlank()) {
                    shortcutsSyncedCount++
                }
            }
        }

        DriveOrganizeResult(
            movedCount = movedCount,
            uploadedCount = uploadedCount,
            shortcutsSyncedCount = shortcutsSyncedCount
        )
    }

    private fun driveThumbFile(driveImageId: String?): File =
        File(context.filesDir, "drive_thumbs/thumb_${driveImageId.orEmpty()}.png")

    private fun cachePreviewThumbnailFromBitmap(source: Bitmap, driveImageId: String): Boolean {
        if (source.isRecycled || source.width <= 0 || source.height <= 0 || driveImageId.isBlank()) {
            return false
        }
        val dest = driveThumbFile(driveImageId).apply { parentFile?.mkdirs() }
        val maxDim = 512
        val largest = maxOf(source.width, source.height)
        val scaled = if (largest > maxDim) {
            val scale = maxDim.toFloat() / largest.toFloat()
            Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            source
        }
        val adapted = PsdPreview.adaptBitmapForTheme(scaled, isDarkTheme = false)
        return try {
            FileOutputStream(dest).use { out ->
                adapted.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            dest.isFile && dest.length() > 0L
        } catch (e: Exception) {
            Log.w(TAG, "Failed caching preview thumbnail for $driveImageId", e)
            false
        } finally {
            if (!adapted.isRecycled) adapted.recycle()
            if (scaled !== source && !scaled.isRecycled) scaled.recycle()
        }
    }

    private fun cachePreviewThumbnailFromFile(sourceFile: File, driveImageId: String): Boolean {
        if (driveImageId.isBlank() || !sourceFile.isFile) return false
        val dest = driveThumbFile(driveImageId).apply { parentFile?.mkdirs() }
        if (dest.isFile && dest.length() > 0L) return true
        val decoded = PsdPreview.decode(sourceFile, isDarkTheme = false, maxDimensionPx = 512) ?: return false
        return try {
            FileOutputStream(dest).use { out ->
                decoded.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            dest.isFile && dest.length() > 0L
        } catch (e: Exception) {
            Log.w(TAG, "Failed caching preview thumbnail from ${sourceFile.name}", e)
            false
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    private suspend fun syncDriveTagShortcutSafely(
        illustration: IllustrationEntity,
        oauthToken: String?
    ) {
        if (illustration.isCopy) return
        val driveId = illustration.driveImageId?.takeIf { it.isNotBlank() } ?: return
        if (oauthToken.isNullOrBlank()) return
        try {
            val colorNestId = driveService.getOrCreateColorNestFolder(oauthToken) ?: return
            driveService.syncShortcutForArtwork(
                token = oauthToken,
                targetFileId = driveId,
                targetTitle = illustration.title,
                colorNestFolderId = colorNestId,
                category = illustration.category,
                subcategory = illustration.subcategory,
                topic = illustration.topic
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not sync Drive shortcut for '${illustration.title}': ${e.message}")
        }
    }

    private suspend fun ensureReadableArtworkFile(
        illustration: IllustrationEntity,
        oauthToken: String?
    ): File? {
        if (illustration.localImagePath.isNotBlank()) {
            val local = File(illustration.localImagePath)
            if (local.exists() && local.isFile) return local
        }
        val driveId = illustration.driveImageId?.takeIf { it.isNotBlank() } ?: return null
        if (oauthToken.isNullOrBlank()) return null
        val tempDir = File(context.cacheDir, "drive_working").apply { mkdirs() }
        val tempFile = File(tempDir, "artwork_${illustration.id}.psd")
        if (tempFile.isFile && tempFile.length() > 0L) return tempFile
        return if (driveService.downloadFile(oauthToken, driveId, tempFile)) tempFile else null
    }

    private suspend fun resolveBitmapSourceFile(
        illustration: IllustrationEntity,
        oauthToken: String?
    ): File? {
        if (illustration.localImagePath.isNotBlank()) {
            val local = File(illustration.localImagePath)
            if (local.exists() && local.isFile) return local
        }
        if (!illustration.driveImageId.isNullOrBlank()) {
            val cachedThumb = driveThumbFile(illustration.driveImageId)
            if (cachedThumb.isFile && cachedThumb.length() > 0L) return cachedThumb
        }
        return ensureReadableArtworkFile(illustration, oauthToken)
    }

    /**
     * Converts legacy original-library PNG/JPEG files into canonical layered PSD files.
     * Colored User Gallery copies are intentionally left untouched to avoid flattening or
     * stripping user-applied color from older copy files.
     */
    suspend fun migrateLegacyArtworkToPsd(): Int = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("colornest_migrations", Context.MODE_PRIVATE)
        val migrationKey = "legacy_artwork_to_psd_v1"
        if (prefs.getBoolean(migrationKey, false)) return@withContext 0

        val items = dao.getAllSnapshot()
        val remainingReferences = items.groupingBy { it.localImagePath }.eachCount().toMutableMap()
        val outputDir = File(context.filesDir, "library_psd").apply { mkdirs() }
        var migrated = 0
        var complete = true

        for (item in items) {
            currentCoroutineContext().ensureActive()
            val source = File(item.localImagePath)
            if (item.isCopy || source.extension.equals("psd", ignoreCase = true)) {
                continue
            }
            if (!source.isFile) {
                remainingReferences[item.localImagePath] =
                    (remainingReferences[item.localImagePath] ?: 1) - 1
                continue
            }

            val destination = File(outputDir, "artwork_${item.id}_${UUID.randomUUID()}.psd")
            try {
                LayeredPsdExporter.exportLayeredPsd(source, destination)
                dao.updateLocalImagePath(item.id, destination.absolutePath)
                migrated++

                val left = (remainingReferences[item.localImagePath] ?: 1) - 1
                remainingReferences[item.localImagePath] = left
                if (left <= 0) source.delete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                complete = false
                destination.delete()
                Log.e(TAG, "Could not migrate legacy artwork ${item.id} to PSD", e)
            }
        }

        if (complete) prefs.edit().putBoolean(migrationKey, true).apply()
        migrated
    }

    suspend fun migrateExistingImagesToTransparentBackground(): Int = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("colornest_migrations", Context.MODE_PRIVATE)
        val migrationKey = "transparent_bg_migration_v2"
        if (prefs.getBoolean(migrationKey, false)) {
            return@withContext 0
        }

        var cleanedCount = 0
        try {
            val allItems = dao.getAllSnapshot()
            for (item in allItems) {
                currentCoroutineContext().ensureActive()
                val file = File(item.localImagePath)
                if (!file.exists() || !file.isFile) continue
                // PSDs already contain a transparent line-art layer; never rewrite them as PNG bytes.
                if (file.extension.equals("psd", ignoreCase = true)) continue
                val wasCleaned = cleanPngFileInPlace(file, onlyIfUncolored = item.isCopy)
                if (wasCleaned) {
                    cleanedCount++
                }
            }
            prefs.edit().putBoolean(migrationKey, true).apply()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed migrating existing images to transparent background", e)
        }
        cleanedCount
    }

    private fun cleanPngFileInPlace(file: File, onlyIfUncolored: Boolean): Boolean {
        val decoded = decodeSampledBitmap(file, maxDim = 2000) ?: return false
        val bitmap = ensureArgbBitmap(decoded)
        return try {
            if (!ImageBackgroundCleaner.needsWhiteRemoval(bitmap)) {
                return false
            }
            if (onlyIfUncolored && !ImageBackgroundCleaner.isMostlyUncoloredLineArt(bitmap)) {
                return false
            }
            ImageBackgroundCleaner.removeWhiteAndMakeTransparent(bitmap)
            val tempFile = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(tempFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (tempFile.exists() && tempFile.length() > 0L) {
                if (file.exists()) file.delete()
                tempFile.renameTo(file)
                true
            } else {
                tempFile.delete()
                false
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to clean white background in ${file.name}", e)
            false
        } finally {
            bitmap.recycle()
        }
    }

    suspend fun exportIllustrationAsPsd(illustration: IllustrationEntity, outputFile: File): Boolean =
        withContext(Dispatchers.IO) {
            val file = ensureReadableArtworkFile(illustration, driveService.oauthToken) ?: return@withContext false
            if (!file.isFile) return@withContext false
            try {
                outputFile.parentFile?.mkdirs()
                if (file.extension.equals("psd", ignoreCase = true)) {
                    if (file.absolutePath != outputFile.absolutePath) {
                        file.copyTo(outputFile, overwrite = true)
                    }
                } else {
                    LayeredPsdExporter.exportLayeredPsd(file, outputFile)
                }
                outputFile.isFile && outputFile.length() > 0L
            } catch (e: Exception) {
                Log.e(TAG, "Failed exporting ${illustration.title} as layered PSD", e)
                false
            }
        }
}
