package com.colornest.app.data.provider

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Point
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import android.util.Log
import com.colornest.app.R
import com.colornest.app.data.export.PsdPreview
import com.colornest.app.data.local.AppDatabase
import com.colornest.app.data.local.IllustrationEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream

/**
 * Storage Access Framework DocumentsProvider exposing ColorNest's coloring books,
 * line art, transparent PNGs, and User Gallery copies to other Android applications.
 *
 * When any Android app opens a file picker (e.g., Krita, ibisPaint, Sketchbook, HiPaint,
 * Infinite Painter, or Files), ColorNest appears as a selectable root under "Open from".
 */
class ColorNestDocumentsProvider : DocumentsProvider() {

    private val TAG = "ColorNestDocProvider"

    private var database: AppDatabase? = null

    companion object {
        const val ROOT_ID = "colornest_root"
        const val DOC_ID_ROOT = "root"
        const val DOC_ID_FOLDER_GALLERY = "folder_gallery"
        const val DOC_ID_FOLDER_ORIGINALS = "folder_originals"
        const val DOC_ID_FOLDER_PNG = "folder_png"
        const val DOC_ID_FOLDER_ALL = "folder_all"

        private const val DOC_PREFIX_RAW = "doc_"
        private const val DOC_PREFIX_PNG = "png_"

        private val SUPPORTED_ROOT_MIME_TYPES = listOf(
            "image/*",
            "image/png",
            "image/jpeg",
            "image/webp",
            "image/vnd.adobe.photoshop",
            "application/x-photoshop",
            "application/photoshop",
            "application/pdf",
            "application/octet-stream",
            "*/*"
        ).joinToString("\n")

        private val DEFAULT_ROOT_PROJECTION: Array<String> = arrayOf(
            DocumentsContract.Root.COLUMN_ROOT_ID,
            DocumentsContract.Root.COLUMN_MIME_TYPES,
            DocumentsContract.Root.COLUMN_FLAGS,
            DocumentsContract.Root.COLUMN_ICON,
            DocumentsContract.Root.COLUMN_TITLE,
            DocumentsContract.Root.COLUMN_SUMMARY,
            DocumentsContract.Root.COLUMN_DOCUMENT_ID,
            DocumentsContract.Root.COLUMN_AVAILABLE_BYTES
        )

        private val DEFAULT_DOCUMENT_PROJECTION: Array<String> = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
            DocumentsContract.Document.COLUMN_SIZE
        )

        fun notifyRootsChanged(context: Context) {
            try {
                val rootsUri = DocumentsContract.buildRootsUri("${context.packageName}.documents")
                context.contentResolver.notifyChange(rootsUri, null)
            } catch (e: Exception) {
                Log.w("ColorNestDocProvider", "Failed notifying DocumentsProvider roots: ${e.message}")
            }
        }
    }

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        database = AppDatabase.getDatabase(ctx)
        return true
    }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val proj = resolveRootProjection(projection)
        val cursor = MatrixCursor(proj)
        val ctx = context ?: return cursor

        val freeBytes = try {
            ctx.filesDir.freeSpace
        } catch (_: Exception) {
            0L
        }

        val row = cursor.newRow()
        for (col in proj) {
            when (col) {
                DocumentsContract.Root.COLUMN_ROOT_ID -> row.add(ROOT_ID)
                DocumentsContract.Root.COLUMN_DOCUMENT_ID -> row.add(DOC_ID_ROOT)
                DocumentsContract.Root.COLUMN_TITLE -> row.add(ctx.getString(R.string.app_name))
                DocumentsContract.Root.COLUMN_SUMMARY -> row.add("Coloring pages, line art & copies")
                DocumentsContract.Root.COLUMN_ICON -> row.add(R.mipmap.ic_launcher)
                DocumentsContract.Root.COLUMN_FLAGS -> row.add(
                    DocumentsContract.Root.FLAG_SUPPORTS_SEARCH or
                        DocumentsContract.Root.FLAG_SUPPORTS_RECENTS or
                        DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD or
                        DocumentsContract.Root.FLAG_LOCAL_ONLY
                )
                DocumentsContract.Root.COLUMN_MIME_TYPES -> row.add(SUPPORTED_ROOT_MIME_TYPES)
                DocumentsContract.Root.COLUMN_AVAILABLE_BYTES -> row.add(freeBytes)
                else -> row.add(null)
            }
        }

        return cursor
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        if (parentDocumentId == documentId) return false
        return when (parentDocumentId) {
            DOC_ID_ROOT -> documentId in setOf(
                DOC_ID_FOLDER_GALLERY,
                DOC_ID_FOLDER_ORIGINALS,
                DOC_ID_FOLDER_PNG,
                DOC_ID_FOLDER_ALL
            ) || parseEntityId(documentId) != null
            DOC_ID_FOLDER_ALL -> documentId.startsWith(DOC_PREFIX_RAW)
            DOC_ID_FOLDER_PNG -> documentId.startsWith(DOC_PREFIX_PNG)
            DOC_ID_FOLDER_GALLERY -> {
                val id = documentId.removePrefix(DOC_PREFIX_RAW).toLongOrNull() ?: return false
                loadEntity(id)?.isCopy == true
            }
            DOC_ID_FOLDER_ORIGINALS -> {
                val id = documentId.removePrefix(DOC_PREFIX_RAW).toLongOrNull() ?: return false
                loadEntity(id)?.isCopy == false
            }
            else -> false
        }
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val proj = resolveDocumentProjection(projection)
        val cursor = MatrixCursor(proj)

        when (parentDocumentId) {
            DOC_ID_ROOT -> {
                addFolderRow(cursor, proj, DOC_ID_FOLDER_PNG, "Line Art & Copies (PNG)")
                addFolderRow(cursor, proj, DOC_ID_FOLDER_ORIGINALS, "Original Line Art (PSD)")
                addFolderRow(cursor, proj, DOC_ID_FOLDER_GALLERY, "User Gallery Copies (PSD)")
                addFolderRow(cursor, proj, DOC_ID_FOLDER_ALL, "All Artworks (PSD)")
            }
            DOC_ID_FOLDER_PNG -> {
                loadLocalEntities().forEach { addPngRow(cursor, proj, it) }
            }
            DOC_ID_FOLDER_GALLERY -> {
                loadLocalEntities().filter { it.isCopy }.forEach { addArtworkRow(cursor, proj, it) }
            }
            DOC_ID_FOLDER_ORIGINALS -> {
                loadLocalEntities().filter { !it.isCopy }.forEach { addArtworkRow(cursor, proj, it) }
            }
            DOC_ID_FOLDER_ALL -> {
                loadLocalEntities().forEach { addArtworkRow(cursor, proj, it) }
            }
            else -> {
                Log.w(TAG, "Unknown parent document id: $parentDocumentId")
            }
        }

        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val proj = resolveDocumentProjection(projection)
        val cursor = MatrixCursor(proj)

        when (documentId) {
            DOC_ID_ROOT -> {
                val title = context?.getString(R.string.app_name) ?: "ColorNest"
                addFolderRow(cursor, proj, DOC_ID_ROOT, title)
            }
            DOC_ID_FOLDER_PNG -> {
                addFolderRow(cursor, proj, DOC_ID_FOLDER_PNG, "Line Art & Copies (PNG)")
            }
            DOC_ID_FOLDER_GALLERY -> {
                addFolderRow(cursor, proj, DOC_ID_FOLDER_GALLERY, "User Gallery Copies (PSD)")
            }
            DOC_ID_FOLDER_ORIGINALS -> {
                addFolderRow(cursor, proj, DOC_ID_FOLDER_ORIGINALS, "Original Line Art (PSD)")
            }
            DOC_ID_FOLDER_ALL -> {
                addFolderRow(cursor, proj, DOC_ID_FOLDER_ALL, "All Artworks (PSD)")
            }
            else -> {
                val id = parseEntityId(documentId)
                    ?: throw FileNotFoundException("Invalid document ID: $documentId")
                val entity = loadEntity(id)
                    ?: throw FileNotFoundException("Artwork $id not found")
                if (documentId.startsWith(DOC_PREFIX_PNG)) {
                    addPngRow(cursor, proj, entity)
                } else {
                    addArtworkRow(cursor, proj, entity)
                }
            }
        }

        return cursor
    }

    override fun queryRecentDocuments(rootId: String, projection: Array<out String>?): Cursor {
        val proj = resolveDocumentProjection(projection)
        val cursor = MatrixCursor(proj)
        val recents = loadLocalEntities().take(20)
        recents.forEach { addArtworkRow(cursor, proj, it) }
        return cursor
    }

    override fun querySearchDocuments(
        rootId: String,
        query: String,
        projection: Array<out String>?
    ): Cursor {
        val proj = resolveDocumentProjection(projection)
        val cursor = MatrixCursor(proj)
        val trimmed = query.trim()
        val results = loadLocalEntities().filter {
            it.title.contains(trimmed, ignoreCase = true) ||
                it.category.contains(trimmed, ignoreCase = true) ||
                it.subcategory.contains(trimmed, ignoreCase = true) ||
                it.topic.contains(trimmed, ignoreCase = true) ||
                it.subject.contains(trimmed, ignoreCase = true) ||
                it.pdfName.contains(trimmed, ignoreCase = true)
        }
        results.forEach {
            addArtworkRow(cursor, proj, it)
            addPngRow(cursor, proj, it)
        }
        return cursor
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val id = parseEntityId(documentId)
            ?: throw FileNotFoundException("Invalid document ID: $documentId")
        val entity = loadEntity(id)
            ?: throw FileNotFoundException("Artwork $id not found")
        val sourceFile = File(entity.localImagePath)
        if (!sourceFile.exists()) {
            throw FileNotFoundException("File not found on device: ${sourceFile.name}")
        }

        if (documentId.startsWith(DOC_PREFIX_PNG)) {
            val pngFile = ensureCachedPngFile(entity, sourceFile)
                ?: throw FileNotFoundException("Unable to export PNG for ${entity.title}")
            return ParcelFileDescriptor.open(pngFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }

        val accessMode = ParcelFileDescriptor.parseMode(mode)
        return ParcelFileDescriptor.open(sourceFile, accessMode)
    }

    override fun openDocumentThumbnail(
        documentId: String,
        sizeHint: Point,
        signal: CancellationSignal?
    ): AssetFileDescriptor? {
        val ctx = context ?: return null
        val id = parseEntityId(documentId) ?: return null
        val entity = loadEntity(id) ?: return null
        val sourceFile = File(entity.localImagePath)
        if (!sourceFile.exists()) return null

        val thumbsDir = File(ctx.cacheDir, "doc_thumbnails").apply { mkdirs() }
        val thumbFile = File(thumbsDir, "thumb_${entity.id}_${sourceFile.lastModified()}.png")

        if (!thumbFile.exists() || thumbFile.length() == 0L) {
            val bitmap = decodePreviewBitmap(sourceFile) ?: return null
            try {
                val maxDim = maxOf(sizeHint.x, sizeHint.y).coerceIn(128, 512)
                val largest = maxOf(bitmap.width, bitmap.height)
                val scaled = if (largest > maxDim && largest > 0) {
                    val scale = maxDim.toFloat() / largest.toFloat()
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * scale).toInt().coerceAtLeast(1),
                        (bitmap.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else bitmap

                FileOutputStream(thumbFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.PNG, 85, out)
                }
                if (scaled !== bitmap && !scaled.isRecycled) {
                    scaled.recycle()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Thumbnail generation failed for ${sourceFile.name}: ${e.message}")
                return null
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }

        return try {
            val pfd = ParcelFileDescriptor.open(thumbFile, ParcelFileDescriptor.MODE_READ_ONLY)
            AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
        } catch (_: Exception) {
            null
        }
    }

    override fun getDocumentType(documentId: String): String {
        return when (documentId) {
            DOC_ID_ROOT,
            DOC_ID_FOLDER_GALLERY,
            DOC_ID_FOLDER_ORIGINALS,
            DOC_ID_FOLDER_PNG,
            DOC_ID_FOLDER_ALL -> DocumentsContract.Document.MIME_TYPE_DIR
            else -> {
                if (documentId.startsWith(DOC_PREFIX_PNG)) return "image/png"
                val id = parseEntityId(documentId) ?: return "application/octet-stream"
                val entity = loadEntity(id) ?: return "application/octet-stream"
                mimeTypeForPath(entity.localImagePath)
            }
        }
    }

    override fun getDocumentStreamTypes(documentId: String, mimeTypeFilter: String): Array<String> {
        // PNG compatibility entries are ordinary, directly readable documents.
        // PSD entries are ordinary PSD files, not virtual documents; advertising
        // alternate typed streams here violates the SAF virtual-document contract.
        val filter = mimeTypeFilter.trim().lowercase()
        return if (documentId.startsWith(DOC_PREFIX_PNG) &&
            (filter == "*/*" || filter == "image/*" || filter == "image/png")
        ) arrayOf("image/png") else emptyArray()
    }

    override fun openTypedDocument(
        documentId: String,
        mimeTypeFilter: String,
        opts: Bundle?,
        signal: CancellationSignal?
    ): AssetFileDescriptor? {
        // Only the explicit PNG compatibility documents expose a typed PNG
        // stream. PSD rows remain normal PSD files and are opened via openDocument.
        if (!documentId.startsWith(DOC_PREFIX_PNG)) return null
        val id = parseEntityId(documentId) ?: return null
        val entity = loadEntity(id) ?: return null
        val sourceFile = File(entity.localImagePath)
        if (!sourceFile.exists()) return null
        val pngFile = ensureCachedPngFile(entity, sourceFile) ?: return null
        val pfd = ParcelFileDescriptor.open(pngFile, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    private fun ensureCachedPngFile(entity: IllustrationEntity, sourceFile: File): File? {
        if (sourceFile.extension.equals("png", ignoreCase = true)) {
            return sourceFile
        }
        val ctx = context ?: return null
        val pngDir = File(ctx.cacheDir, "provider_png").apply { mkdirs() }
        // Include both size and modification time so a replaced PSD never serves
        // an obsolete compatibility export.
        val cacheKey = "${entity.id}_${sourceFile.length()}_${sourceFile.lastModified()}"
        val cachedPng = File(pngDir, "export_${cacheKey}.png")
        if (cachedPng.exists() && cachedPng.length() > 0L) return cachedPng

        // Export the PSD's real merged composite at its stored resolution. The
        // theme-adapted display preview intentionally recolors/removes paper and
        // must never be used as the source for files sent to other art programs.
        val bitmap = PsdPreview.decodeMergedComposite(sourceFile) ?: return null
        val temporaryPng = File(pngDir, "export_${cacheKey}.tmp")
        return try {
            FileOutputStream(temporaryPng).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    "PNG encoder returned false for ${entity.title}"
                }
                out.fd.sync()
            }
            if (!temporaryPng.renameTo(cachedPng)) {
                temporaryPng.copyTo(cachedPng, overwrite = true)
                temporaryPng.delete()
            }
            cachedPng.takeIf { it.isFile && it.length() > 0L }
        } catch (e: Exception) {
            temporaryPng.delete()
            Log.e(TAG, "Failed exporting PNG for ${entity.title}", e)
            null
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun decodePreviewBitmap(sourceFile: File): Bitmap? {
        return if (sourceFile.extension.equals("psd", ignoreCase = true)) {
            PsdPreview.decode(sourceFile, isDarkTheme = false)
        } else {
            BitmapFactory.decodeFile(sourceFile.absolutePath)
        }
    }

    private fun addFolderRow(
        cursor: MatrixCursor,
        proj: Array<String>,
        folderId: String,
        title: String
    ) {
        val row = cursor.newRow()
        for (col in proj) {
            when (col) {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID -> row.add(folderId)
                DocumentsContract.Document.COLUMN_DISPLAY_NAME -> row.add(title)
                DocumentsContract.Document.COLUMN_MIME_TYPE -> row.add(DocumentsContract.Document.MIME_TYPE_DIR)
                DocumentsContract.Document.COLUMN_LAST_MODIFIED -> row.add(System.currentTimeMillis())
                DocumentsContract.Document.COLUMN_FLAGS -> row.add(
                    DocumentsContract.Document.FLAG_DIR_PREFERS_GRID
                )
                DocumentsContract.Document.COLUMN_SIZE -> row.add(0L)
                else -> row.add(null)
            }
        }
    }

    private fun addArtworkRow(
        cursor: MatrixCursor,
        proj: Array<String>,
        entity: IllustrationEntity
    ) {
        val file = File(entity.localImagePath)
        val ext = file.extension.ifBlank { "psd" }
        val displayName = if (entity.title.endsWith(".$ext", ignoreCase = true)) {
            entity.title
        } else {
            "${entity.title}.$ext"
        }
        val mime = mimeTypeForPath(entity.localImagePath)
        val size = if (file.exists()) file.length() else 0L

        val row = cursor.newRow()
        for (col in proj) {
            when (col) {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID -> row.add("$DOC_PREFIX_RAW${entity.id}")
                DocumentsContract.Document.COLUMN_DISPLAY_NAME -> row.add(displayName)
                DocumentsContract.Document.COLUMN_MIME_TYPE -> row.add(mime)
                DocumentsContract.Document.COLUMN_LAST_MODIFIED -> row.add(entity.timestamp)
                DocumentsContract.Document.COLUMN_FLAGS -> row.add(
                    DocumentsContract.Document.FLAG_SUPPORTS_THUMBNAIL
                )
                DocumentsContract.Document.COLUMN_SIZE -> row.add(size)
                else -> row.add(null)
            }
        }
    }

    private fun addPngRow(
        cursor: MatrixCursor,
        proj: Array<String>,
        entity: IllustrationEntity
    ) {
        val baseTitle = entity.title.substringBeforeLast('.').ifBlank { entity.title }
        val displayName = "$baseTitle.png"
        val sourceFile = File(entity.localImagePath)
        if (!sourceFile.isFile) return
        // Materialize the compatibility file before advertising it. This gives
        // SAF clients a real readable file and a concrete byte size in the row.
        val pngFile = ensureCachedPngFile(entity, sourceFile) ?: return
        val size = pngFile.length().takeIf { it > 0L } ?: return

        val row = cursor.newRow()
        for (col in proj) {
            when (col) {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID -> row.add("$DOC_PREFIX_PNG${entity.id}")
                DocumentsContract.Document.COLUMN_DISPLAY_NAME -> row.add(displayName)
                DocumentsContract.Document.COLUMN_MIME_TYPE -> row.add("image/png")
                DocumentsContract.Document.COLUMN_LAST_MODIFIED -> row.add(entity.timestamp)
                DocumentsContract.Document.COLUMN_FLAGS -> row.add(
                    DocumentsContract.Document.FLAG_SUPPORTS_THUMBNAIL
                )
                DocumentsContract.Document.COLUMN_SIZE -> row.add(size)
                else -> row.add(null)
            }
        }
    }

    private fun parseEntityId(documentId: String): Long? {
        return when {
            documentId.startsWith(DOC_PREFIX_RAW) -> documentId.removePrefix(DOC_PREFIX_RAW).toLongOrNull()
            documentId.startsWith(DOC_PREFIX_PNG) -> documentId.removePrefix(DOC_PREFIX_PNG).toLongOrNull()
            else -> null
        }
    }

    private fun mimeTypeForPath(path: String): String {
        return when (File(path).extension.lowercase()) {
            "psd" -> "image/vnd.adobe.photoshop"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "pdf" -> "application/pdf"
            "webp" -> "image/webp"
            else -> "image/vnd.adobe.photoshop"
        }
    }

    private fun loadAllEntities(): List<IllustrationEntity> {
        val db = database ?: return emptyList()
        return runBlocking(Dispatchers.IO) {
            try {
                db.illustrationDao().getAllSnapshot()
            } catch (e: Exception) {
                Log.e(TAG, "Failed loading illustrations snapshot", e)
                emptyList()
            }
        }
    }

    private fun loadLocalEntities(): List<IllustrationEntity> =
        loadAllEntities().filter { it.localImagePath.isNotBlank() && File(it.localImagePath).isFile }

    private fun loadEntity(id: Long): IllustrationEntity? {
        val db = database ?: return null
        return runBlocking(Dispatchers.IO) {
            try {
                db.illustrationDao().getById(id)
            } catch (e: Exception) {
                Log.e(TAG, "Failed loading illustration $id", e)
                null
            }
        }
    }

    private fun resolveRootProjection(projection: Array<out String>?): Array<String> {
        return projection?.map { it }?.toTypedArray() ?: DEFAULT_ROOT_PROJECTION
    }

    private fun resolveDocumentProjection(projection: Array<out String>?): Array<String> {
        return projection?.map { it }?.toTypedArray() ?: DEFAULT_DOCUMENT_PROJECTION
    }
}
