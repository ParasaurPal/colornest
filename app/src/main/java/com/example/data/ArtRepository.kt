package com.example.data

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class ArtRepository(
    private val context: Context,
    private val dao: ArtDao,
    private val prefs: PreferencesStore
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val artworksDir: File
        get() = File(context.filesDir, "artworks").apply { mkdirs() }
    private val exportsDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    val allArts: Flow<List<Art>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getAllArts(): List<Art> = dao.getAll().map { it.toDomain() }

    suspend fun saveArt(art: Art, rememberCorrectionFrom: AiTags? = null) {
        dao.upsert(art.toEntity())
        if (rememberCorrectionFrom != null) {
            prefs.rememberTagCorrection(rememberCorrectionFrom, art)
        }
    }

    suspend fun saveAll(arts: List<Art>) {
        dao.upsertAll(arts.map { it.toEntity() })
    }

    suspend fun deleteArt(art: Art) = withContext(Dispatchers.IO) {
        dao.deleteById(art.id)
        if (art.imagePath.isNotBlank()) {
            // Only delete file if no other artwork shares the same imagePath (e.g., User Gallery copy)
            val remaining = dao.getAll().count { it.imagePath == art.imagePath }
            if (remaining == 0) {
                File(art.imagePath).delete()
            }
        }
    }

    suspend fun deleteArts(arts: List<Art>) = withContext(Dispatchers.IO) {
        dao.deleteByIds(arts.map { it.id })
        val allPaths = dao.getAll().map { it.imagePath }.toSet()
        arts.map { it.imagePath }.distinct().forEach { path ->
            if (path.isNotBlank() && path !in allPaths) {
                File(path).delete()
            }
        }
    }

    suspend fun importUris(
        uris: List<Uri>,
        onProgress: (String) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        var added = 0
        uris.forEachIndexed { index, uri ->
            val displayName = resolveDisplayName(uri)
            val mimeType = context.contentResolver.getType(uri).orEmpty()
            val isPdf = mimeType.equals("application/pdf", ignoreCase = true) ||
                displayName.endsWith(".pdf", ignoreCase = true)
            onProgress("Processing ${index + 1} of ${uris.size}: $displayName")

            if (isPdf) {
                val baseName = displayName.replace(Regex("\\.pdf$", RegexOption.IGNORE_CASE), "")
                ImageProcessor.renderPdfPages(context, uri) { pageNum, pageCount, bitmap ->
                    onProgress("$baseName · page $pageNum of $pageCount")
                    val art = persistBitmapAsArt(bitmap, "$baseName - Page $pageNum", isColoredCopy = false)
                    dao.upsert(art.toEntity())
                    added++
                }
            } else {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Could not read $displayName.")
                val bitmap = ImageProcessor.decodeBitmapSafe(bytes)
                    ?: throw IllegalStateException("Unsupported image format: $displayName")
                try {
                    val art = persistBitmapAsArt(bitmap, displayName, isColoredCopy = false)
                    dao.upsert(art.toEntity())
                    added++
                } finally {
                    bitmap.recycle()
                }
            }
        }
        added
    }

    suspend fun updateCopyImageFromUri(art: Art, uri: Uri): Art = withContext(Dispatchers.IO) {
        val name = resolveDisplayName(uri)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not open selected image.")
        val bitmap = ImageProcessor.decodeBitmapSafe(bytes)
            ?: throw IllegalStateException("Unsupported image format.")
        try {
            val transparent = if (ImageProcessor.hasOpaqueWhiteBackground(bitmap)) {
                ImageProcessor.stripPaperToTransparent(bitmap)
            } else bitmap
            val pngBytes = ImageProcessor.encodePngBytes(transparent)
            if (transparent !== bitmap) transparent.recycle()

            val file = File(artworksDir, "${art.id}_${System.currentTimeMillis()}.png")
            file.writeBytes(pngBytes)
            val updated = art.copy(
                imagePath = file.absolutePath,
                mime = "image/png",
                sourceName = name,
                hash = ImageProcessor.sha256Hex(pngBytes)
            )
            dao.upsert(updated.toEntity())
            updated
        } finally {
            bitmap.recycle()
        }
    }

    private fun persistBitmapAsArt(bitmap: Bitmap, sourceName: String, isColoredCopy: Boolean): Art {
        val processed = if (ImageProcessor.hasOpaqueWhiteBackground(bitmap)) {
            ImageProcessor.stripPaperToTransparent(bitmap)
        } else bitmap
        val pngBytes = ImageProcessor.encodePngBytes(processed)
        if (processed !== bitmap) processed.recycle()

        val id = UUID.randomUUID().toString()
        val file = File(artworksDir, "$id.png")
        file.writeBytes(pngBytes)
        val title = sourceName
            .replace(Regex("\\.[^.]+$"), "")
            .replace(Regex("[_-]+"), " ")
            .trim()
            .ifEmpty { "Untitled Page" }

        return Art(
            id = id,
            title = title,
            imagePath = file.absolutePath,
            mime = "image/png",
            sourceName = sourceName,
            category = if (isColoredCopy) "User Gallery" else "Abstract, Artistic & Experimental",
            subcategory = "",
            topic = "",
            difficulty = "Medium",
            theme = "Creative",
            description = "Imported coloring page.",
            favorite = false,
            isCompleted = false,
            copy = isColoredCopy,
            created = System.currentTimeMillis(),
            hash = ImageProcessor.sha256Hex(pngBytes)
        )
    }

    suspend fun createUserGalleryCopy(source: Art, incrementShare: Boolean = false): Art =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val copy = if (source.copy && incrementShare) {
                source.copy(shareCount = source.shareCount + 1, lastSharedAt = now)
            } else {
                val newId = UUID.randomUUID().toString()
                val srcFile = File(source.imagePath)
                val dstFile = File(artworksDir, "$newId.png")
                if (srcFile.exists()) {
                    srcFile.copyTo(dstFile, overwrite = true)
                }
                source.copy(
                    id = newId,
                    imagePath = dstFile.absolutePath,
                    title = "${source.title} — Copy",
                    isCompleted = false,
                    copy = true,
                    category = "User Gallery",
                    originalId = source.id,
                    created = now,
                    favorite = false,
                    shareCount = if (incrementShare) 1 else 0,
                    lastSharedAt = if (incrementShare) now else null
                )
            }
            dao.upsert(copy.toEntity())
            copy
        }

    suspend fun processAsTransparentPng(
        targets: List<Art>,
        onProgress: (String) -> Unit
    ): Triple<Int, Int, Int> = withContext(Dispatchers.IO) {
        var converted = 0
        var alreadyTransparent = 0
        var failed = 0
        targets.forEachIndexed { i, item ->
            onProgress("Processing ${i + 1} of ${targets.size}: ${item.title}")
            try {
                val bmp = ImageProcessor.decodeFileSafe(item.imagePath)
                if (bmp == null) {
                    failed++
                    return@forEachIndexed
                }
                try {
                    if (!ImageProcessor.hasOpaqueWhiteBackground(bmp) && item.mime == "image/png") {
                        alreadyTransparent++
                        return@forEachIndexed
                    }
                    val stripped = ImageProcessor.stripPaperToTransparent(bmp)
                    val bytes = ImageProcessor.encodePngBytes(stripped)
                    stripped.recycle()
                    val file = File(artworksDir, "${item.id}.png")
                    file.writeBytes(bytes)
                    dao.upsert(
                        item.copy(
                            imagePath = file.absolutePath,
                            mime = "image/png",
                            hash = ImageProcessor.sha256Hex(bytes)
                        ).toEntity()
                    )
                    converted++
                } finally {
                    bmp.recycle()
                }
            } catch (_: Exception) {
                failed++
            }
        }
        Triple(converted, alreadyTransparent, failed)
    }

    suspend fun scanDuplicates(items: List<Art>): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val fingerprints = items.associate { it.id to ImageProcessor.computeFingerprint(it.imagePath) }
        ImageProcessor.buildDuplicateGroups(items, fingerprints)
    }

    suspend fun buildBackupJson(items: List<Art>): ByteArray = withContext(Dispatchers.IO) {
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val payload = BackupPayload(
            version = 4,
            storageFormat = "transparent-png",
            exportedAt = isoFormat.format(Date()),
            artworks = items.map { art ->
                val rawBytes = File(art.imagePath).takeIf { it.exists() }?.readBytes() ?: ByteArray(0)
                val b64 = Base64.encodeToString(rawBytes, Base64.NO_WRAP)
                BackupArtwork(
                    id = art.id,
                    title = art.title,
                    mime = "image/png",
                    sourceName = art.sourceName,
                    category = art.category,
                    subcategory = art.subcategory,
                    topic = art.topic,
                    difficulty = art.difficulty,
                    theme = art.theme,
                    description = art.description,
                    favorite = art.favorite,
                    isCompleted = art.isCompleted,
                    completed = art.isCompleted,
                    copy = art.copy,
                    originalId = art.originalId,
                    shareCount = art.shareCount,
                    lastSharedAt = art.lastSharedAt,
                    created = art.created,
                    hash = art.hash,
                    palette = art.palette,
                    aiSuggestedTags = art.aiSuggestedTags,
                    imageData = "data:image/png;base64,$b64"
                )
            }
        )
        json.encodeToString(payload).toByteArray(Charsets.UTF_8)
    }

    suspend fun restoreBackupFromUri(uri: Uri): Int = withContext(Dispatchers.IO) {
        val raw = context.contentResolver.openInputStream(uri)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        } ?: throw IllegalStateException("Could not open backup file.")
        val payload = json.decodeFromString<BackupPayload>(raw)
        var restored = 0
        for (meta in payload.artworks) {
            val dataUrl = meta.imageData ?: continue
            val b64 = if (dataUrl.contains(",")) dataUrl.substringAfter(",") else dataUrl
            val decodedBytes = runCatching { Base64.decode(b64, Base64.DEFAULT) }.getOrNull() ?: continue
            val bmp = ImageProcessor.decodeBitmapSafe(decodedBytes) ?: continue
            try {
                val stripped = if (ImageProcessor.hasOpaqueWhiteBackground(bmp)) {
                    ImageProcessor.stripPaperToTransparent(bmp)
                } else bmp
                val pngBytes = ImageProcessor.encodePngBytes(stripped)
                if (stripped !== bmp) stripped.recycle()

                val file = File(artworksDir, "${meta.id}.png")
                file.writeBytes(pngBytes)
                val art = Art(
                    id = meta.id,
                    title = meta.title.ifBlank { "Untitled Page" },
                    imagePath = file.absolutePath,
                    mime = "image/png",
                    sourceName = meta.sourceName,
                    category = meta.category.ifBlank { "Abstract, Artistic & Experimental" },
                    subcategory = meta.subcategory,
                    topic = meta.topic,
                    difficulty = meta.difficulty.ifBlank { "Medium" },
                    theme = meta.theme.ifBlank { "Creative" },
                    description = meta.description.ifBlank { "Imported coloring page." },
                    favorite = meta.favorite,
                    isCompleted = meta.isCompleted || (meta.completed == true),
                    copy = meta.copy,
                    originalId = meta.originalId,
                    shareCount = meta.shareCount,
                    lastSharedAt = meta.lastSharedAt,
                    created = meta.created,
                    hash = meta.hash.ifBlank { ImageProcessor.sha256Hex(pngBytes) },
                    palette = meta.palette,
                    aiSuggestedTags = meta.aiSuggestedTags
                )
                dao.upsert(art.toEntity())
                restored++
            } finally {
                bmp.recycle()
            }
        }
        restored
    }

    suspend fun exportPngToUri(art: Art, uri: Uri) = withContext(Dispatchers.IO) {
        val bytes = File(art.imagePath).readBytes()
        writeBytesToUri(uri, bytes, "Could not write PNG file.")
    }

    suspend fun exportPsdToUri(art: Art, uri: Uri) = withContext(Dispatchers.IO) {
        val bytes = buildPsdBytes(art)
        writeBytesToUri(uri, bytes, "Could not write PSD file.")
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun savePngToDownloads(art: Art): String = withContext(Dispatchers.IO) {
        val fileName = "${sanitizeFilename(art.title)}.png"
        val bytes = File(art.imagePath).readBytes()
        writeBytesToDownloads(fileName, "image/png", bytes)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun savePsdToDownloads(art: Art): String = withContext(Dispatchers.IO) {
        val fileName = "${sanitizeFilename(art.title)}.psd"
        val bytes = buildPsdBytes(art)
        // Use application/octet-stream so MediaStore preserves the exact .psd extension across OEMs
        writeBytesToDownloads(fileName, "application/octet-stream", bytes)
    }

    suspend fun createSharePngIntent(art: Art): Intent = withContext(Dispatchers.IO) {
        val safeName = sanitizeFilename(art.title) + ".png"
        val outFile = writeExportFile(safeName, File(art.imagePath).readBytes())
        buildShareIntent(outFile, "image/png", art.title)
    }

    suspend fun createSharePsdIntent(art: Art): Intent = withContext(Dispatchers.IO) {
        val safeName = sanitizeFilename(art.title) + ".psd"
        val outFile = writeExportFile(safeName, buildPsdBytes(art))
        // Broad MIME type ensures art apps like Clip Studio Paint and file managers always appear
        buildShareIntent(outFile, "*/*", "${sanitizeFilename(art.title)}.psd")
    }

    suspend fun createOpenPsdIntent(art: Art): Intent = withContext(Dispatchers.IO) {
        val safeName = sanitizeFilename(art.title) + ".psd"
        val outFile = writeExportFile(safeName, buildPsdBytes(art))
        buildOpenIntent(outFile, "image/vnd.adobe.photoshop", safeName)
    }

    suspend fun createShareBackupIntent(items: List<Art>): Intent = withContext(Dispatchers.IO) {
        val bytes = buildBackupJson(items)
        val outFile = writeExportFile("colornest-backup.json", bytes)
        buildShareIntent(outFile, "application/json", "ColorNest library backup")
    }

    private fun buildPsdBytes(art: Art): ByteArray {
        val bmp = ImageProcessor.decodeFileSafe(art.imagePath)
            ?: throw IllegalStateException("Could not load artwork image.")
        return try {
            PsdWriter.writeColoringPsd(bmp, isColoredCopy = art.copy)
        } finally {
            bmp.recycle()
        }
    }

    private fun writeBytesToUri(uri: Uri, bytes: ByteArray, errorMessage: String) {
        val resolver = context.contentResolver
        val stream = runCatching { resolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: runCatching { resolver.openOutputStream(uri, "w") }.getOrNull()
            ?: resolver.openOutputStream(uri)
            ?: throw IllegalStateException(errorMessage)
        stream.use {
            it.write(bytes)
            it.flush()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeBytesToDownloads(fileName: String, mimeType: String, bytes: ByteArray): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ColorNest")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val itemUri = resolver.insert(collection, values)
            ?: throw IllegalStateException("Could not save to Downloads/ColorNest.")
        try {
            writeBytesToUri(itemUri, bytes, "Could not write file to Downloads/ColorNest.")
            val published = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(itemUri, published, null, null)
            return resolveDisplayName(itemUri)
        } catch (e: Exception) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw e
        }
    }

    private fun writeExportFile(fileName: String, bytes: ByteArray): File {
        cleanupStaleExports()
        val outFile = File(exportsDir, fileName)
        val tempFile = File(exportsDir, "$fileName.tmp")
        tempFile.outputStream().use {
            it.write(bytes)
            it.flush()
        }
        if (outFile.exists()) outFile.delete()
        if (!tempFile.renameTo(outFile)) {
            tempFile.copyTo(outFile, overwrite = true)
            tempFile.delete()
        }
        return outFile
    }

    private fun cleanupStaleExports() {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        exportsDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.name.endsWith(".tmp") || file.lastModified() < cutoff)) {
                runCatching { file.delete() }
            }
        }
    }

    private fun buildShareIntent(file: File, mimeType: String, title: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val clip = runCatching { ClipData.newUri(context.contentResolver, title, uri) }
            .getOrElse { ClipData.newRawUri(title, uri) }
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun buildOpenIntent(file: File, mimeType: String, title: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val clip = runCatching { ClipData.newUri(context.contentResolver, title, uri) }
            .getOrElse { ClipData.newRawUri(title, uri) }
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addCategory(Intent.CATEGORY_DEFAULT)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun sanitizeFilename(name: String): String =
        name
            .replace('—', '-')
            .replace('–', '-')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .replace(Regex("\\s+"), " ")
            .replace(Regex("[_ ]{2,}"), " ")
            .trim(' ', '.', '_')
            .ifEmpty { "colornest_page" }

    private fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "imported_page"
    }
}
