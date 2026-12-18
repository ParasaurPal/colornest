package com.colornest.app.data.worker

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.colornest.app.data.ai.GeminiTaggingService
import com.colornest.app.data.drive.GoogleDriveService
import com.colornest.app.data.local.AppDatabase
import com.colornest.app.data.repository.ColorNestRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

data class QueuedImportItem(
    val sourceType: String,   // "LOCAL" or "DRIVE"
    val filePath: String = "",
    val driveFileId: String? = null,
    val sourceUri: String? = null,
    val displayName: String,
    val mimeType: String,
    val categoryOverride: String? = null
) {
    val isPdf: Boolean
        get() = mimeType.equals("application/pdf", ignoreCase = true) ||
            displayName.endsWith(".pdf", ignoreCase = true)
}

class PdfImportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val manifestPath = inputData.getString(KEY_MANIFEST_PATH)
        val oauthToken = inputData.getString(KEY_OAUTH_TOKEN)
        val deleteOriginalAfterUpload = inputData.getBoolean(KEY_DELETE_ORIGINAL_AFTER_UPLOAD, false)

        if (manifestPath.isNullOrBlank()) {
            return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "Missing import job manifest."))
        }

        val manifestFile = File(manifestPath)
        if (!manifestFile.exists()) {
            return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "Import manifest file not found."))
        }

        val queuedItems = try {
            val jsonArray = JSONArray(manifestFile.readText())
            (0 until jsonArray.length()).map { idx ->
                val obj = jsonArray.getJSONObject(idx)
                QueuedImportItem(
                    sourceType = obj.optString("sourceType", SOURCE_LOCAL),
                    filePath = obj.optString("filePath", ""),
                    driveFileId = obj.optString("driveFileId", "").takeIf { it.isNotBlank() },
                    sourceUri = obj.optString("sourceUri", "").takeIf { it.isNotBlank() },
                    displayName = obj.getString("displayName"),
                    mimeType = obj.optString("mimeType", "application/pdf"),
                    categoryOverride = obj.optString("categoryOverride", "").takeIf { it.isNotBlank() }
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse import manifest", e)
            manifestFile.delete()
            return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "Invalid import manifest."))
        }

        if (queuedItems.isEmpty()) {
            manifestFile.delete()
            return Result.failure(workDataOf(KEY_ERROR_MESSAGE to "No files queued for processing."))
        }

        val driveService = GoogleDriveService(applicationContext)
        val database = AppDatabase.getDatabase(applicationContext)
        val repository = ColorNestRepository(
            context = applicationContext,
            dao = database.illustrationDao(),
            driveService = driveService,
            taggingService = GeminiTaggingService(applicationContext)
        )

        val existingIllustrationIds = database.illustrationDao().getAllSnapshot().mapTo(HashSet()) { it.id }
        val totalPagesProcessed = AtomicInteger(0)
        val succeededFiles = AtomicInteger(0)
        val failedFiles = Collections.synchronizedList(mutableListOf<String>())

        try {
            // Process one source at a time. PDF rasterization and image decoding can
            // allocate large native bitmaps; parallel workers caused memory pressure
            // and process death on phones when several files were queued together.
            for ((index, item) in queuedItems.withIndex()) {
                setProgress(
                    workDataOf(
                        KEY_CURRENT_FILE_INDEX to (index + 1),
                        KEY_TOTAL_FILES to queuedItems.size,
                        KEY_CURRENT_FILE_NAME to item.displayName,
                        KEY_CURRENT_PAGE to 0,
                        KEY_TOTAL_PAGES to 0,
                        KEY_PROCESSED_PAGES to totalPagesProcessed.get()
                    )
                )

                var workingFile: File? = null
                try {
                    workingFile = if (item.sourceType == SOURCE_DRIVE) {
                        val driveId = item.driveFileId
                        if (oauthToken.isNullOrBlank() || driveId.isNullOrBlank()) {
                            throw IllegalStateException("Google Drive token missing for ${item.displayName}")
                        }
                        repository.downloadDriveFile(oauthToken, driveId, item.displayName)
                            ?: throw IllegalStateException("Failed to download ${item.displayName} from Google Drive")
                    } else {
                        File(item.filePath)
                    }

                    val pagesInFile = if (item.isPdf) {
                        repository.processPdfFile(
                            pdfFile = workingFile,
                            pdfName = item.displayName,
                            oauthToken = oauthToken,
                            uploadOriginalPdfToDrive = item.sourceType != SOURCE_DRIVE && !deleteOriginalAfterUpload,
                            deleteOriginalAfterUpload = false
                        ) { currentPage, totalPages ->
                            setProgress(
                                workDataOf(
                                    KEY_CURRENT_FILE_INDEX to (index + 1),
                                    KEY_TOTAL_FILES to queuedItems.size,
                                    KEY_CURRENT_FILE_NAME to item.displayName,
                                    KEY_CURRENT_PAGE to currentPage,
                                    KEY_TOTAL_PAGES to totalPages,
                                    KEY_PROCESSED_PAGES to (totalPagesProcessed.get() + (currentPage - 1).coerceAtLeast(0))
                                )
                            )
                        }
                    } else {
                        setProgress(
                            workDataOf(
                                KEY_CURRENT_FILE_INDEX to (index + 1),
                                KEY_TOTAL_FILES to queuedItems.size,
                                KEY_CURRENT_FILE_NAME to item.displayName,
                                KEY_CURRENT_PAGE to 1,
                                KEY_TOTAL_PAGES to 1,
                                KEY_PROCESSED_PAGES to totalPagesProcessed.get()
                            )
                        )
                        repository.processImageFile(
                            imageFile = workingFile,
                            displayName = item.displayName,
                            oauthToken = oauthToken,
                            existingDriveFileId = item.driveFileId,
                            deleteOriginalAfterUpload = false,
                            categoryOverride = item.categoryOverride
                        )
                    }

                    totalPagesProcessed.addAndGet(pagesInFile)
                    if (pagesInFile > 0) {
                        succeededFiles.incrementAndGet()

                        // A PDF selected directly from Google Drive is already stored
                        // in Drive. Move that original file (do not download/re-upload
                        // it as a second copy) into ColorNest/Originals after import.
                        if (item.sourceType == SOURCE_DRIVE && item.isPdf) {
                            val driveId = item.driveFileId
                            if (driveId.isNullOrBlank() || oauthToken.isNullOrBlank()) {
                                failedFiles.add("${item.displayName} (imported, but its Drive original could not be moved: missing Drive access)")
                            } else {
                                val originalsId = driveService.getOrCreateOriginalsFolder(oauthToken)
                                val moveStatus = if (originalsId != null) {
                                    driveService.moveFileToFolder(
                                        token = oauthToken,
                                        fileId = driveId,
                                        targetFolderId = originalsId
                                    )
                                } else {
                                    com.colornest.app.data.drive.DriveMoveStatus.FAILED
                                }
                                val verified = if (moveStatus == com.colornest.app.data.drive.DriveMoveStatus.SUCCESS &&
                                    originalsId != null
                                ) {
                                    driveService.getFileMetadata(oauthToken, driveId)
                                        ?.let { it.id == driveId && originalsId in it.parents } == true
                                } else false

                                if (!verified) {
                                    failedFiles.add(
                                        "${item.displayName} (imported, but the original PDF could not be moved to ColorNest/Originals)"
                                    )
                                }
                            }
                        }

                        if (deleteOriginalAfterUpload && item.sourceType == SOURCE_LOCAL &&
                            !item.sourceUri.isNullOrBlank() && !oauthToken.isNullOrBlank()
                        ) {
                            val colorNestId = driveService.getOrCreateColorNestFolder(oauthToken)
                            val originalsId = colorNestId?.let {
                                driveService.getOrCreateSubfolder(
                                    oauthToken, it, com.colornest.app.data.drive.DriveFileItem.ORIGINALS_FOLDER_NAME
                                )
                            }
                            val sourceBackupFile = workingFile
                            val backupId = if (originalsId != null && sourceBackupFile?.isFile == true) {
                                driveService.uploadFile(
                                    token = oauthToken,
                                    file = sourceBackupFile,
                                    parentFolderId = originalsId,
                                    mimeType = item.mimeType.takeUnless { it.endsWith("/*") }
                                        ?: java.net.URLConnection.guessContentTypeFromName(item.displayName)
                                        ?: "application/octet-stream",
                                    displayName = item.displayName
                                )
                            } else null
                            val verified = if (!backupId.isNullOrBlank() && originalsId != null) {
                                driveService.getFileMetadata(oauthToken, backupId)
                                    ?.let { it.id == backupId && originalsId in it.parents } == true
                            } else false
                            if (verified) {
                                val deleted = runCatching {
                                    DocumentsContract.deleteDocument(
                                        applicationContext.contentResolver,
                                        Uri.parse(item.sourceUri)
                                    )
                                }.getOrDefault(false)
                                if (!deleted) {
                                    failedFiles.add("${item.displayName} (backed up, but Android would not allow source deletion)")
                                }
                            } else {
                                failedFiles.add("${item.displayName} (source kept: Drive backup could not be verified)")
                            }
                        }
                    } else {
                        failedFiles.add(item.displayName)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Background processing failed for ${item.displayName}", e)
                    failedFiles.add(item.displayName)
                } finally {
                    workingFile?.parentFile?.deleteRecursively()
                }
            }
        } finally {
            queuedItems.filter { it.filePath.isNotBlank() }
                .forEach { File(it.filePath).parentFile?.deleteRecursively() }
            manifestFile.delete()
        }

        val totalPages = totalPagesProcessed.get()
        return if (totalPages > 0) {
            Result.success(
                workDataOf(
                    KEY_PROCESSED_PAGES to totalPages,
                    KEY_SUCCEEDED_FILES to succeededFiles.get(),
                    KEY_FAILED_FILES to failedFiles.toTypedArray(),
                    KEY_IMPORTED_ILLUSTRATION_IDS to database.illustrationDao().getAllSnapshot()
                        .asSequence().filter { it.id !in existingIllustrationIds }.map { it.id.toString() }.toList().toTypedArray()
                )
            )
        } else {
            val errorMsg = if (failedFiles.isNotEmpty()) {
                "Failed to process selected file(s): ${failedFiles.joinToString(", ")}"
            } else {
                "No pages or images could be imported from the selected file(s)."
            }
            Result.failure(workDataOf(KEY_ERROR_MESSAGE to errorMsg))
        }
    }

    companion object {
        private const val TAG = "PdfImportWorker"
        const val UNIQUE_WORK_NAME = "colornest_pdf_import"
        const val WORK_TAG = "pdf_import_work"

        const val SOURCE_LOCAL = "LOCAL"
        const val SOURCE_DRIVE = "DRIVE"

        const val KEY_MANIFEST_PATH = "manifest_path"
        const val KEY_OAUTH_TOKEN = "oauth_token"
        const val KEY_DELETE_ORIGINAL_AFTER_UPLOAD = "delete_original_after_upload"

        const val KEY_CURRENT_FILE_INDEX = "current_file_index"
        const val KEY_TOTAL_FILES = "total_files"
        const val KEY_CURRENT_FILE_NAME = "current_file_name"
        const val KEY_CURRENT_PAGE = "current_page"
        const val KEY_TOTAL_PAGES = "total_pages"
        const val KEY_PROCESSED_PAGES = "processed_pages"
        const val KEY_SUCCEEDED_FILES = "succeeded_files"
        const val KEY_FAILED_FILES = "failed_files"
        const val KEY_IMPORTED_ILLUSTRATION_IDS = "imported_illustration_ids"
        const val KEY_ERROR_MESSAGE = "error_message"

        fun writeManifest(context: Context, items: List<QueuedImportItem>): File {
            val manifestDir = File(context.filesDir, "pending_imports").apply { mkdirs() }
            val manifestFile = File(manifestDir, "manifest_${System.currentTimeMillis()}.json")
            val jsonArray = JSONArray()
            items.forEach { item ->
                jsonArray.put(
                    JSONObject().apply {
                        put("sourceType", item.sourceType)
                        put("filePath", item.filePath)
                        put("driveFileId", item.driveFileId ?: "")
                        put("sourceUri", item.sourceUri ?: "")
                        put("displayName", item.displayName)
                        put("mimeType", item.mimeType)
                        put("categoryOverride", item.categoryOverride ?: "")
                    }
                )
            }
            manifestFile.writeText(jsonArray.toString())
            return manifestFile
        }
    }
}
