package com.colornest.app.data.drive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import com.colornest.app.data.export.PsdPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class DriveFileItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long? = null,
    val modifiedTime: String? = null,
    val thumbnailLink: String? = null,
    val shortcutTargetId: String? = null,
    val shortcutTargetMimeType: String? = null,
    val parents: List<String> = emptyList(),
    val isFolder: Boolean = mimeType == FOLDER_MIME_TYPE
) {
    val isShortcut: Boolean
        get() = mimeType == SHORTCUT_MIME_TYPE

    val effectiveFileId: String
        get() = if (isShortcut && !shortcutTargetId.isNullOrBlank()) shortcutTargetId else id

    val effectiveMimeType: String
        get() = if (isShortcut && !shortcutTargetMimeType.isNullOrBlank()) shortcutTargetMimeType else mimeType

    val isPdf: Boolean
        get() = effectiveMimeType.equals("application/pdf", ignoreCase = true) ||
            name.endsWith(".pdf", ignoreCase = true)

    val isPsd: Boolean
        get() = effectiveMimeType.equals(PSD_MIME_TYPE, ignoreCase = true) ||
            effectiveMimeType.equals("application/x-photoshop", ignoreCase = true) ||
            effectiveMimeType.equals("application/photoshop", ignoreCase = true) ||
            name.endsWith(".psd", ignoreCase = true)

    val isImage: Boolean
        get() = effectiveMimeType.startsWith("image/", ignoreCase = true) || isPsd

    companion object {
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        const val SHORTCUT_MIME_TYPE = "application/vnd.google-apps.shortcut"
        const val PSD_MIME_TYPE = "image/vnd.adobe.photoshop"

        const val COLOR_NEST_FOLDER_NAME = "ColorNest"
        const val ORIGINALS_FOLDER_NAME = "Originals"
        const val COLORING_PAGES_FOLDER_NAME = "Coloring Pages"
        const val COLORED_COPIES_FOLDER_NAME = "Colored Copies"
        const val ORIGINAL_PDFS_FOLDER_NAME = "Original PDFs"
        const val LEGACY_CONVERTED_PDFS_FOLDER_NAME = "Converted PDFs"

        private val RESERVED_TAG_FOLDER_NAMES = setOf(
            ORIGINALS_FOLDER_NAME.lowercase(),
            COLORED_COPIES_FOLDER_NAME.lowercase(),
            ORIGINAL_PDFS_FOLDER_NAME.lowercase(),
            LEGACY_CONVERTED_PDFS_FOLDER_NAME.lowercase(),
            "user gallery"
        )

        fun sanitizeFolderSegment(raw: String): String {
            return raw.trim()
                .replace('/', '-')
                .replace('\\', '-')
                .replace(Regex("\\s+"), " ")
        }

        fun buildTagFolderSegments(
            category: String,
            subcategory: String,
            topic: String
        ): List<String> {
            val segments = listOf(category, subcategory, topic)
                .map(::sanitizeFolderSegment)
                .filter { it.isNotBlank() && it.lowercase() !in RESERVED_TAG_FOLDER_NAMES }
            return segments.ifEmpty { listOf("Uncategorized") }
        }
    }
}

enum class DriveMoveStatus {
    SUCCESS,
    NOT_FOUND,
    PERMISSION_DENIED,
    FAILED
}

class DriveUnauthorizedException(message: String) : Exception(message)

class GoogleDriveService(private val context: Context) {
    private val TAG = "GoogleDriveService"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    var oauthToken: String? = null

    suspend fun listFiles(
        token: String,
        folderId: String = "root",
        searchQuery: String = ""
    ): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val escapedFolderId = folderId.replace("'", "\\'")
        val escapedSearch = searchQuery.trim().replace("'", "\\'")

        val typeFilter =
            "(mimeType='${DriveFileItem.FOLDER_MIME_TYPE}' " +
                "or mimeType='${DriveFileItem.SHORTCUT_MIME_TYPE}' " +
                "or mimeType='application/pdf' " +
                "or mimeType contains 'image/' " +
                "or mimeType='application/x-photoshop' " +
                "or mimeType='application/photoshop')"
        val query = if (escapedSearch.isNotEmpty()) {
            "name contains '$escapedSearch' and trashed=false and $typeFilter"
        } else {
            "'$escapedFolderId' in parents and trashed=false and $typeFilter"
        }

        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=${URLEncoder.encode(query, "UTF-8")}" +
            "&fields=${URLEncoder.encode("files(id,name,mimeType,size,modifiedTime,thumbnailLink,parents,shortcutDetails)", "UTF-8")}" +
            "&orderBy=${URLEncoder.encode("folder,name", "UTF-8")}" +
            "&pageSize=100" +
            "&includeItemsFromAllDrives=true&supportsAllDrives=true"

        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()

        val sortedResults = client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 401 || (response.code == 403 && !isPerFilePermissionError(body))) {
                throw DriveUnauthorizedException("Google Drive access expired or missing permission (${response.code}). Please reconnect Google Drive.")
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("Google Drive error (${response.code}): ${response.message}")
            }

            val json = JSONObject(body)
            val filesArray = json.optJSONArray("files") ?: return@withContext emptyList()
            val results = mutableListOf<DriveFileItem>()
            for (i in 0 until filesArray.length()) {
                parseDriveFileItem(filesArray.getJSONObject(i))?.let { results.add(it) }
            }
            results.sortedWith(compareByDescending<DriveFileItem> { it.isFolder }.thenBy { it.name.lowercase() })
        }
        resolveShortcutThumbnails(token, sortedResults)
    }

    suspend fun getAccountEmail(token: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://www.googleapis.com/oauth2/v3/userinfo")
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 401 || response.code == 403) {
                throw DriveUnauthorizedException("Google Drive authorization expired (${response.code}).")
            }
            if (!response.isSuccessful) error("Google account details could not be read (${response.code}).")
            JSONObject(body).optString("email").takeIf { it.isNotBlank() }
                ?: error("Google did not return an email address for this Drive account.")
        }
    }

    suspend fun listFolderContents(token: String, folderId: String): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val query = "'${folderId.replace("'", "\\'")}' in parents and trashed=false"
        listByQuery(token, query)
    }

    suspend fun findSubfolder(token: String, parentId: String, subfolderName: String): String? = withContext(Dispatchers.IO) {
        try {
            val escapedName = subfolderName.replace("'", "\\'")
            val query = "name='$escapedName' and '$parentId' in parents and mimeType='${DriveFileItem.FOLDER_MIME_TYPE}' and trashed=false"
            val searchUrl = "https://www.googleapis.com/drive/v3/files?q=${URLEncoder.encode(query, "UTF-8")}" +
                "&fields=files(id)&pageSize=10&includeItemsFromAllDrives=true&supportsAllDrives=true"
            val request = Request.Builder()
                .url(searchUrl)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                if (response.isSuccessful) {
                    val files = JSONObject(body).optJSONArray("files")
                    if (files != null && files.length() > 0) {
                        return@withContext files.getJSONObject(0).optString("id").takeIf { it.isNotBlank() }
                    }
                }
            }
        } catch (e: DriveUnauthorizedException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error finding subfolder $subfolderName", e)
        }
        null
    }

    suspend fun listAllShortcuts(token: String): List<DriveFileItem> = withContext(Dispatchers.IO) {
        val query = "mimeType='${DriveFileItem.SHORTCUT_MIME_TYPE}' and trashed=false"
        listByQuery(token, query)
    }

    private suspend fun listByQuery(token: String, query: String): List<DriveFileItem> {
        val results = mutableListOf<DriveFileItem>()
        var pageToken: String? = null
        do {
            val urlBuilder = StringBuilder(
                "https://www.googleapis.com/drive/v3/files?q=${URLEncoder.encode(query, "UTF-8")}" +
                    "&fields=${URLEncoder.encode("nextPageToken,files(id,name,mimeType,size,modifiedTime,thumbnailLink,parents,shortcutDetails)", "UTF-8")}" +
                    "&pageSize=1000&orderBy=name&includeItemsFromAllDrives=true&supportsAllDrives=true"
            )
            if (!pageToken.isNullOrBlank()) {
                urlBuilder.append("&pageToken=${URLEncoder.encode(pageToken, "UTF-8")}")
            }
            val request = Request.Builder()
                .url(urlBuilder.toString())
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401 || (response.code == 403 && !isPerFilePermissionError(body))) {
                    throw DriveUnauthorizedException("Google Drive access expired or missing permission (${response.code}). Please reconnect Google Drive.")
                }
                if (!response.isSuccessful) error("Google Drive error (${response.code}): ${response.message}")
                val json = JSONObject(body)
                val files = json.optJSONArray("files")
                if (files != null) {
                    for (i in 0 until files.length()) {
                        parseDriveFileItem(files.optJSONObject(i))?.let { results.add(it) }
                    }
                }
                pageToken = json.optString("nextPageToken", "").takeIf { it.isNotBlank() }
            }
        } while (pageToken != null)
        return resolveShortcutThumbnails(token, results)
    }

    private suspend fun resolveShortcutThumbnails(
        token: String,
        items: List<DriveFileItem>
    ): List<DriveFileItem> = coroutineScope {
        val thumbnailLookupLimit = Semaphore(6)
        // Google Drive does not reliably populate thumbnailLink on shortcut resources.
        // Read the target's metadata so folder views can render the artwork preview.
        items.map { item ->
            async(Dispatchers.IO) {
                if (!item.isShortcut || item.thumbnailLink != null || item.shortcutTargetId.isNullOrBlank()) {
                    item
                } else {
                    val target = thumbnailLookupLimit.withPermit {
                        runCatching { getFileMetadata(token, item.shortcutTargetId) }.getOrNull()
                    }
                    item.copy(thumbnailLink = target?.thumbnailLink)
                }
            }
        }.awaitAll()
    }

    suspend fun uploadOrUpdateFile(
        token: String,
        file: File,
        parentFolderId: String,
        mimeType: String,
        thumbnailPngBytes: ByteArray? = null,
        displayName: String = file.name
    ): String = withContext(Dispatchers.IO) {
        val escapedName = displayName.replace("'", "\\'")
        val query = "name='$escapedName' and '$parentFolderId' in parents and trashed=false"
        val searchUrl = "https://www.googleapis.com/drive/v3/files?q=${URLEncoder.encode(query, "UTF-8")}" +
            "&fields=files(id)&pageSize=10&supportsAllDrives=true&includeItemsFromAllDrives=true"
        val searchRequest = Request.Builder().url(searchUrl).addHeader("Authorization", "Bearer $token").get().build()
        val existingId = client.newCall(searchRequest).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (${response.code}).")
            if (!response.isSuccessful) error("Google Drive lookup failed (${response.code}).")
            JSONObject(body).optJSONArray("files")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
        }
        if (existingId == null) {
            return@withContext uploadFile(
                token = token,
                file = file,
                parentFolderId = parentFolderId,
                mimeType = mimeType,
                thumbnailPngBytes = thumbnailPngBytes,
                displayName = displayName
            ) ?: error("Google Drive could not upload $displayName.")
        }

        val encodedId = URLEncoder.encode(existingId, "UTF-8")
        if (thumbnailPngBytes != null) {
            val metadata = buildFileMetadataJson(
                name = displayName,
                parentFolderId = null,
                mimeType = mimeType,
                thumbnailPngBytes = thumbnailPngBytes
            )
            val request = buildMultipartUploadRequest(
                url = "https://www.googleapis.com/upload/drive/v3/files/$encodedId?uploadType=multipart&supportsAllDrives=true",
                token = token,
                metadata = metadata,
                file = file,
                mimeType = mimeType,
                isPatch = true
            )
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401 || (response.code == 403 && !isPerFilePermissionError(body))) {
                    throw DriveUnauthorizedException("Google Drive authorization expired (${response.code}).")
                }
                if (!response.isSuccessful) error("Google Drive update failed (${response.code}): ${response.message}")
                existingId
            }
        } else {
            val request = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files/$encodedId?uploadType=media&supportsAllDrives=true")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", mimeType)
                .patch(file.readBytes().toRequestBody(mimeType.toMediaTypeOrNull()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401 || (response.code == 403 && !isPerFilePermissionError(body))) {
                    throw DriveUnauthorizedException("Google Drive authorization expired (${response.code}).")
                }
                if (!response.isSuccessful) error("Google Drive update failed (${response.code}): ${response.message}")
                existingId
            }
        }
    }

    suspend fun getFileMetadata(token: String, fileId: String): DriveFileItem? = withContext(Dispatchers.IO) {
        val encodedId = URLEncoder.encode(fileId, "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files/$encodedId" +
            "?fields=${URLEncoder.encode("id,name,mimeType,size,modifiedTime,thumbnailLink,parents,shortcutDetails", "UTF-8")}" +
            "&supportsAllDrives=true"
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) return@withContext null
            parseDriveFileItem(JSONObject(body))
        }
    }

    suspend fun moveFileToFolder(
        token: String,
        fileId: String,
        targetFolderId: String,
        newName: String? = null,
        thumbnailPngBytes: ByteArray? = null
    ): DriveMoveStatus = withContext(Dispatchers.IO) {
        try {
            val encodedId = URLEncoder.encode(fileId, "UTF-8")
            val getUrl = "https://www.googleapis.com/drive/v3/files/$encodedId" +
                "?fields=${URLEncoder.encode("id,name,parents", "UTF-8")}&supportsAllDrives=true"
            val getRequest = Request.Builder()
                .url(getUrl)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            var currentName = ""
            val currentParents = mutableListOf<String>()
            client.newCall(getRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) {
                    throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                }
                if (response.code == 404) return@withContext DriveMoveStatus.NOT_FOUND
                if (response.code == 403) {
                    if (isPerFilePermissionError(body)) return@withContext DriveMoveStatus.PERMISSION_DENIED
                    throw DriveUnauthorizedException("Google Drive permission missing (403).")
                }
                if (!response.isSuccessful) return@withContext DriveMoveStatus.FAILED

                val json = JSONObject(body)
                currentName = json.optString("name")
                val parentsArr = json.optJSONArray("parents")
                if (parentsArr != null) {
                    for (i in 0 until parentsArr.length()) {
                        parentsArr.optString(i).takeIf { it.isNotBlank() }?.let { currentParents.add(it) }
                    }
                }
            }

            val needsMove = currentParents != listOf(targetFolderId)
            val needsRename = !newName.isNullOrBlank() && newName != currentName
            val needsThumb = thumbnailPngBytes != null

            if (!needsMove && !needsRename && !needsThumb) {
                return@withContext DriveMoveStatus.SUCCESS
            }

            val queryParams = mutableListOf("supportsAllDrives=true", "fields=id,name,parents")
            if (targetFolderId !in currentParents) {
                queryParams.add("addParents=${URLEncoder.encode(targetFolderId, "UTF-8")}")
            }
            val removeParents = currentParents.filter { it != targetFolderId }
            if (removeParents.isNotEmpty()) {
                queryParams.add("removeParents=${URLEncoder.encode(removeParents.joinToString(","), "UTF-8")}")
            }

            val metadata = JSONObject().apply {
                if (needsRename) put("name", newName)
                if (thumbnailPngBytes != null) {
                    put("contentHints", buildThumbnailContentHintsJson(thumbnailPngBytes))
                }
            }

            val patchRequest = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$encodedId?${queryParams.joinToString("&")}")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json; charset=UTF-8")
                .patch(metadata.toString().toRequestBody("application/json; charset=UTF-8".toMediaTypeOrNull()))
                .build()

            client.newCall(patchRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                if (response.code == 404) return@withContext DriveMoveStatus.NOT_FOUND
                if (response.code == 403) {
                    if (isPerFilePermissionError(body)) return@withContext DriveMoveStatus.PERMISSION_DENIED
                    throw DriveUnauthorizedException("Google Drive permission missing (403).")
                }
                if (response.isSuccessful) DriveMoveStatus.SUCCESS else {
                    Log.e(TAG, "Move file $fileId failed: ${response.code} $body")
                    DriveMoveStatus.FAILED
                }
            }
        } catch (e: DriveUnauthorizedException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error moving Drive file $fileId to $targetFolderId", e)
            DriveMoveStatus.FAILED
        }
    }

    suspend fun updateFileThumbnail(
        token: String,
        fileId: String,
        thumbnailPngBytes: ByteArray
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val encodedId = URLEncoder.encode(fileId, "UTF-8")
            val metadata = JSONObject().apply {
                put("contentHints", buildThumbnailContentHintsJson(thumbnailPngBytes))
            }
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$encodedId?supportsAllDrives=true&fields=id,thumbnailLink")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json; charset=UTF-8")
                .patch(metadata.toString().toRequestBody("application/json; charset=UTF-8".toMediaTypeOrNull()))
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                response.isSuccessful
            }
        } catch (e: DriveUnauthorizedException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed updating Drive thumbnail for $fileId", e)
            false
        }
    }

    suspend fun createShortcut(
        token: String,
        name: String,
        targetFileId: String,
        parentFolderId: String
    ): String? = withContext(Dispatchers.IO) {
        try {
            val payload = buildShortcutMetadataJson(
                name = name,
                targetFileId = targetFileId,
                parentFolderId = parentFolderId
            )
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?supportsAllDrives=true&fields=id,name,parents,shortcutDetails,thumbnailLink")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json; charset=UTF-8")
                .post(payload.toString().toRequestBody("application/json; charset=UTF-8".toMediaTypeOrNull()))
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                if (response.isSuccessful) {
                    JSONObject(body).optString("id").takeIf { it.isNotBlank() }
                } else {
                    Log.e(TAG, "Failed creating shortcut '$name' -> $targetFileId: ${response.code} $body")
                    null
                }
            }
        } catch (e: DriveUnauthorizedException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error creating Drive shortcut '$name'", e)
            null
        }
    }

    suspend fun syncShortcutForArtwork(
        token: String,
        targetFileId: String,
        targetTitle: String,
        colorNestFolderId: String,
        category: String,
        subcategory: String,
        topic: String,
        existingShortcutsForTarget: List<DriveFileItem>? = null
    ): String? = withContext(Dispatchers.IO) {
        val tagSegments = DriveFileItem.buildTagFolderSegments(category, subcategory, topic)
        val coloringPagesFolderId = getOrCreateSubfolder(
            token,
            colorNestFolderId,
            DriveFileItem.COLORING_PAGES_FOLDER_NAME
        ) ?: return@withContext null
        val tagFolderId = getOrCreateFolderPath(token, coloringPagesFolderId, tagSegments)
            ?: return@withContext null

        val shortcutName = targetTitle.trim()
            .replace('/', '-')
            .replace('\\', '-')
            .ifBlank { "Artwork" }

        val existingForTarget = existingShortcutsForTarget
            ?: listAllShortcuts(token).filter { it.shortcutTargetId == targetFileId }

        val exactExisting = existingForTarget.firstOrNull { tagFolderId in it.parents }
        val reusable = exactExisting ?: existingForTarget.firstOrNull()

        if (reusable != null) {
            val moveStatus = moveFileToFolder(
                token = token,
                fileId = reusable.id,
                targetFolderId = tagFolderId,
                newName = shortcutName
            )
            // Remove duplicate shortcuts pointing to the same target file so tag folders stay clean.
            existingForTarget.filter { it.id != reusable.id }.forEach { duplicate ->
                runCatching { deleteFile(token, duplicate.id) }
            }
            if (moveStatus == DriveMoveStatus.SUCCESS) {
                return@withContext reusable.id
            }
        }

        createShortcut(
            token = token,
            name = shortcutName,
            targetFileId = targetFileId,
            parentFolderId = tagFolderId
        )
    }

    suspend fun deleteFile(token: String, fileId: String): Boolean = withContext(Dispatchers.IO) {
        val encodedId = URLEncoder.encode(fileId, "UTF-8")
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$encodedId?supportsAllDrives=true")
            .addHeader("Authorization", "Bearer $token")
            .delete()
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (response.code == 401 || (response.code == 403 && !isPerFilePermissionError(body))) {
                throw DriveUnauthorizedException("Google Drive authorization expired (${response.code}).")
            }
            response.isSuccessful || response.code == 404
        }
    }

    /**
     * Deletes library content in ColorNest while preserving the Original PDFs folder
     * and all PDF files, including PDF shortcuts.
     */
    suspend fun deleteColorNestLibraryPreservingOriginalPdfs(token: String): Int =
        withContext(Dispatchers.IO) {
            val colorNestId = getOrCreateColorNestFolder(token)
                ?: throw IllegalStateException("Could not access the ColorNest Drive folder.")

            suspend fun clearFolder(folderId: String): Int {
                var deleted = 0
                for (child in listFolderContents(token, folderId)) {
                    if (child.isFolder) {
                        if (child.name.equals(DriveFileItem.ORIGINAL_PDFS_FOLDER_NAME, ignoreCase = true)) continue
                        deleted += clearFolder(child.id)
                        if (!deleteFile(token, child.id)) {
                            throw IllegalStateException("Could not remove Drive folder '${child.name}'.")
                        }
                        deleted++
                    } else {
                        if (child.isPdf) continue
                        if (!deleteFile(token, child.id)) {
                            throw IllegalStateException("Could not remove Drive item '${child.name}'.")
                        }
                        deleted++
                    }
                }
                return deleted
            }
            clearFolder(colorNestId)
        }

    suspend fun downloadFile(
        token: String,
        fileId: String,
        destinationFile: File
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            destinationFile.parentFile?.mkdirs()
            val encodedId = URLEncoder.encode(fileId, "UTF-8")
            val url = "https://www.googleapis.com/drive/v3/files/$encodedId?alt=media&supportsAllDrives=true"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    throw DriveUnauthorizedException("Google Drive authorization expired (${response.code}).")
                }
                if (!response.isSuccessful) {
                    Log.e(TAG, "Failed downloading Drive file $fileId: ${response.code} ${response.message}")
                    return@withContext false
                }
                val bodyStream = response.body?.byteStream() ?: return@withContext false
                bodyStream.use { input ->
                    FileOutputStream(destinationFile).use { output ->
                        input.copyTo(output, bufferSize = 16 * 1024)
                    }
                }
                destinationFile.exists() && destinationFile.length() > 0L
            }
        } catch (e: DriveUnauthorizedException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading file $fileId from Drive", e)
            false
        }
    }

    suspend fun getOrCreateColorNestFolder(token: String): String? = withContext(Dispatchers.IO) {
        try {
            val query = "name='${DriveFileItem.COLOR_NEST_FOLDER_NAME}' and mimeType='${DriveFileItem.FOLDER_MIME_TYPE}' and trashed=false"
            val searchUrl = "https://www.googleapis.com/drive/v3/files?q=${URLEncoder.encode(query, "UTF-8")}" +
                "&supportsAllDrives=true&includeItemsFromAllDrives=true"
            val request = Request.Builder()
                .url(searchUrl)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                if (response.isSuccessful) {
                    val json = JSONObject(body)
                    val files = json.optJSONArray("files")
                    if (files != null && files.length() > 0) {
                        return@withContext files.getJSONObject(0).getString("id")
                    }
                }
            }

            val createUrl = "https://www.googleapis.com/drive/v3/files?supportsAllDrives=true"
            val jsonBody = JSONObject().apply {
                put("name", DriveFileItem.COLOR_NEST_FOLDER_NAME)
                put("mimeType", DriveFileItem.FOLDER_MIME_TYPE)
            }
            val postRequest = Request.Builder()
                .url(createUrl)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaTypeOrNull()))
                .build()

            client.newCall(postRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                if (response.isSuccessful) {
                    val json = JSONObject(body)
                    return@withContext json.optString("id").takeIf { it.isNotBlank() }
                }
            }
        } catch (e: DriveUnauthorizedException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error creating/finding ColorNest folder", e)
        }
        null
    }

    suspend fun getOrCreateOriginalsFolder(token: String): String? = withContext(Dispatchers.IO) {
        val colorNestId = getOrCreateColorNestFolder(token) ?: return@withContext null
        getOrCreateSubfolder(token, colorNestId, DriveFileItem.ORIGINALS_FOLDER_NAME)
    }

    suspend fun getOrCreateFolderPath(
        token: String,
        rootFolderId: String,
        pathSegments: List<String>
    ): String? = withContext(Dispatchers.IO) {
        var currentParentId = rootFolderId
        for (rawSegment in pathSegments) {
            val segment = DriveFileItem.sanitizeFolderSegment(rawSegment)
            if (segment.isBlank()) continue
            currentParentId = getOrCreateSubfolder(token, currentParentId, segment) ?: return@withContext null
        }
        currentParentId
    }

    suspend fun getOrCreateSubfolder(token: String, parentId: String, subfolderName: String): String? = withContext(Dispatchers.IO) {
        try {
            val cleanName = DriveFileItem.sanitizeFolderSegment(subfolderName).ifBlank { "Folder" }
            val escapedName = cleanName.replace("'", "\\'")
            val query = "name='$escapedName' and '$parentId' in parents and mimeType='${DriveFileItem.FOLDER_MIME_TYPE}' and trashed=false"
            val searchUrl = "https://www.googleapis.com/drive/v3/files?q=${URLEncoder.encode(query, "UTF-8")}" +
                "&supportsAllDrives=true&includeItemsFromAllDrives=true"
            val request = Request.Builder()
                .url(searchUrl)
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                if (response.isSuccessful) {
                    val json = JSONObject(body)
                    val files = json.optJSONArray("files")
                    if (files != null && files.length() > 0) {
                        return@withContext files.getJSONObject(0).getString("id")
                    }
                }
            }

            val createUrl = "https://www.googleapis.com/drive/v3/files?supportsAllDrives=true"
            val jsonBody = JSONObject().apply {
                put("name", cleanName)
                put("mimeType", DriveFileItem.FOLDER_MIME_TYPE)
                put("parents", JSONArray().put(parentId))
            }
            val postRequest = Request.Builder()
                .url(createUrl)
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .post(jsonBody.toString().toRequestBody("application/json".toMediaTypeOrNull()))
                .build()

            client.newCall(postRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                if (response.isSuccessful) {
                    val json = JSONObject(body)
                    return@withContext json.optString("id").takeIf { it.isNotBlank() }
                }
            }
        } catch (e: DriveUnauthorizedException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error creating subfolder $subfolderName", e)
        }
        null
    }

    suspend fun uploadFile(
        token: String,
        file: File,
        parentFolderId: String,
        mimeType: String,
        thumbnailPngBytes: ByteArray? = null,
        displayName: String = file.name
    ): String? = withContext(Dispatchers.IO) {
        try {
            val metadata = buildFileMetadataJson(
                name = displayName,
                parentFolderId = parentFolderId,
                mimeType = mimeType,
                thumbnailPngBytes = thumbnailPngBytes
            )
            val multipartRequest = buildMultipartUploadRequest(
                url = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true",
                token = token,
                metadata = metadata,
                file = file,
                mimeType = mimeType,
                isPatch = false
            )

            client.newCall(multipartRequest).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 401) {
                    throw DriveUnauthorizedException("Google Drive authorization expired (401).")
                }
                if (response.isSuccessful) {
                    val json = JSONObject(body)
                    return@withContext json.optString("id").takeIf { it.isNotBlank() }
                } else {
                    Log.e(TAG, "Upload failed: ${response.code} ${response.message} $body")
                }
            }
        } catch (e: DriveUnauthorizedException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error uploading file ${file.name}", e)
        }
        null
    }

    fun createDriveThumbnailPngBytesFromFile(
        sourceFile: File,
        maxDimensionPx: Int = 400
    ): ByteArray? {
        if (!sourceFile.isFile) return null
        val decoded = PsdPreview.decode(sourceFile, isDarkTheme = false, maxDimensionPx = maxDimensionPx)
            ?: return null
        return try {
            createDriveThumbnailPngBytesFromBitmap(decoded, maxDimensionPx)
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    fun createDriveThumbnailPngBytesFromBitmap(
        source: Bitmap,
        maxDimensionPx: Int = 2400
    ): ByteArray? {
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
        val largest = maxOf(source.width, source.height)
        val initialScale = if (largest > maxDimensionPx && maxDimensionPx > 0) {
            maxDimensionPx.toFloat() / largest.toFloat()
        } else 1f
        var width = (source.width * initialScale).toInt().coerceAtLeast(1)
        var height = (source.height * initialScale).toInt().coerceAtLeast(1)
        var preview: Bitmap? = null
        var result: ByteArray? = null
        return try {
            // Keep shortcut previews crisp: encode as lossless PNG and only reduce
            // dimensions when needed to fit Drive's custom-thumbnail payload limit.
            while (true) {
                preview?.recycle()
                preview = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(preview!!)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(source, null, android.graphics.Rect(0, 0, width, height), null)
                val out = ByteArrayOutputStream()
                preview!!.compress(Bitmap.CompressFormat.PNG, 100, out)
                val bytes = out.toByteArray()
                if (bytes.size <= 1_500_000 || (width <= 320 && height <= 320)) {
                    result = bytes
                    break
                } else {
                    width = (width * 0.85f).toInt().coerceAtLeast(1)
                    height = (height * 0.85f).toInt().coerceAtLeast(1)
                }
            }
            result
        } catch (e: Exception) {
            Log.w(TAG, "Failed encoding Drive thumbnail", e)
            null
        } finally {
            preview?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun buildMultipartUploadRequest(
        url: String,
        token: String,
        metadata: JSONObject,
        file: File,
        mimeType: String,
        isPatch: Boolean
    ): Request {
        val boundary = "colornest_upload_boundary_${System.currentTimeMillis()}"
        val metadataPart = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n"
        val filePart = "--$boundary\r\nContent-Type: $mimeType\r\n\r\n"
        val endPart = "\r\n--$boundary--"

        val fileBytes = file.readBytes()
        val multipartBodyBytes = metadataPart.toByteArray() + filePart.toByteArray() + fileBytes + endPart.toByteArray()
        val requestBody = multipartBodyBytes.toRequestBody("multipart/related; boundary=$boundary".toMediaTypeOrNull())

        val builder = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Content-Type", "multipart/related; boundary=$boundary")
        return if (isPatch) builder.patch(requestBody).build() else builder.post(requestBody).build()
    }

    private fun parseDriveFileItem(obj: JSONObject?): DriveFileItem? {
        if (obj == null) return null
        val id = obj.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = obj.optString("name").takeIf { it.isNotBlank() } ?: return null
        val mimeType = obj.optString("mimeType")
        val sizeBytes = obj.optString("size", "").toLongOrNull()
        val modifiedTime = obj.optString("modifiedTime", "").takeIf { it.isNotBlank() }
        val thumbnailLink = obj.optString("thumbnailLink", "").takeIf { it.isNotBlank() }
        val shortcutDetails = obj.optJSONObject("shortcutDetails")
        val shortcutTargetId = shortcutDetails?.optString("targetId", "")?.takeIf { it.isNotBlank() }
        val shortcutTargetMime = shortcutDetails?.optString("targetMimeType", "")?.takeIf { it.isNotBlank() }
        val parents = mutableListOf<String>()
        val parentsArr = obj.optJSONArray("parents")
        if (parentsArr != null) {
            for (i in 0 until parentsArr.length()) {
                parentsArr.optString(i).takeIf { it.isNotBlank() }?.let { parents.add(it) }
            }
        }
        return DriveFileItem(
            id = id,
            name = name,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            modifiedTime = modifiedTime,
            thumbnailLink = thumbnailLink,
            shortcutTargetId = shortcutTargetId,
            shortcutTargetMimeType = shortcutTargetMime,
            parents = parents
        )
    }

    private fun isPerFilePermissionError(responseBody: String): Boolean {
        return responseBody.contains("insufficientFilePermissions", ignoreCase = true) ||
            responseBody.contains("appNotAuthorizedToFile", ignoreCase = true) ||
            responseBody.contains("cannotModifyInheritedPermission", ignoreCase = true)
    }

    companion object {
        private const val URL_SAFE_BASE64_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

        internal fun encodeUrlSafeBase64(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            val out = StringBuilder(((bytes.size + 2) / 3) * 4)
            var i = 0
            while (i < bytes.size) {
                val b0 = bytes[i].toInt() and 0xFF
                val hasB1 = i + 1 < bytes.size
                val hasB2 = i + 2 < bytes.size
                val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
                val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0

                out.append(URL_SAFE_BASE64_ALPHABET[b0 ushr 2])
                out.append(URL_SAFE_BASE64_ALPHABET[((b0 and 0x03) shl 4) or (b1 ushr 4)])
                if (hasB1) {
                    out.append(URL_SAFE_BASE64_ALPHABET[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
                }
                if (hasB2) {
                    out.append(URL_SAFE_BASE64_ALPHABET[b2 and 0x3F])
                }
                i += 3
            }
            return out.toString()
        }

        internal fun buildThumbnailContentHintsJson(thumbnailBytes: ByteArray): JSONObject {
            val isJpeg = thumbnailBytes.size >= 2 &&
                (thumbnailBytes[0].toInt() and 0xFF) == 0xFF &&
                (thumbnailBytes[1].toInt() and 0xFF) == 0xD8
            val thumbMime = if (isJpeg) "image/jpeg" else "image/png"
            return JSONObject().apply {
                put("thumbnail", JSONObject().apply {
                    put("image", encodeUrlSafeBase64(thumbnailBytes))
                    put("mimeType", thumbMime)
                })
            }
        }

        internal fun buildFileMetadataJson(
            name: String,
            parentFolderId: String? = null,
            mimeType: String? = null,
            thumbnailPngBytes: ByteArray? = null
        ): JSONObject {
            return JSONObject().apply {
                put("name", name)
                if (!parentFolderId.isNullOrBlank()) {
                    put("parents", JSONArray().put(parentFolderId))
                }
                if (!mimeType.isNullOrBlank()) {
                    put("mimeType", mimeType)
                }
                if (thumbnailPngBytes != null && thumbnailPngBytes.isNotEmpty()) {
                    put("contentHints", buildThumbnailContentHintsJson(thumbnailPngBytes))
                }
            }
        }

        internal fun buildShortcutMetadataJson(
            name: String,
            targetFileId: String,
            parentFolderId: String? = null
        ): JSONObject {
            return JSONObject().apply {
                put("name", name)
                put("mimeType", DriveFileItem.SHORTCUT_MIME_TYPE)
                if (!parentFolderId.isNullOrBlank()) {
                    put("parents", JSONArray().put(parentFolderId))
                }
                put("shortcutDetails", JSONObject().apply {
                    put("targetId", targetFileId)
                })
            }
        }
    }
}
