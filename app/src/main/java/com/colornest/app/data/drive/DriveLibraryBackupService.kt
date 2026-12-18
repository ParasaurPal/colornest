package com.colornest.app.data.drive

import android.content.Context
import com.colornest.app.data.export.PsdExporter
import com.colornest.app.data.local.IllustrationDao
import com.colornest.app.data.local.IllustrationEntity
import com.colornest.app.data.model.ColorPalette
import com.colornest.app.data.model.ColorSwatch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * ColorNest Google Drive backup & restore:
 * - ColorNest/library-manifest.json
 * - ColorNest/Originals/{cloudId}.psd (with embedded Drive PNG thumbnail)
 * - ColorNest/Colored Copies/{cloudId}.psd (with embedded Drive PNG thumbnail)
 * - ColorNest/<Category>/<Subcategory>/<Topic>/<Title> (Drive shortcuts with thumbnail view)
 */
class DriveLibraryBackupService(
    private val context: Context,
    private val dao: IllustrationDao,
    private val drive: GoogleDriveService
) {
    suspend fun backup(token: String, onProgress: (String) -> Unit = {}): Int {
        val items = dao.getAllSnapshot()
        val folderId = drive.getOrCreateColorNestFolder(token)
            ?: error("Could not find or create the ColorNest folder in Google Drive.")
        val originalsFolderId = drive.getOrCreateSubfolder(token, folderId, DriveFileItem.ORIGINALS_FOLDER_NAME)
            ?: error("Could not create the ColorNest Originals folder.")
        val coloredCopiesFolderId = drive.getOrCreateSubfolder(token, folderId, DriveFileItem.COLORED_COPIES_FOLDER_NAME)
            ?: error("Could not create the ColorNest Colored Copies folder.")

        val byId = items.associateBy { it.id }
        val existingRootFiles = drive.listFolderContents(token, folderId).associateBy { it.name }
        val existingShortcuts = drive.listAllShortcuts(token)
        val temp = File(context.cacheDir, "colornest_drive_backup").apply { mkdirs() }
        val manifest = JSONObject().apply {
            put("schemaVersion", 2)
            put("exportedAt", System.currentTimeMillis())
            put("artworks", JSONArray())
        }
        val artworks = manifest.getJSONArray("artworks")

        items.forEachIndexed { index, item ->
            val image = File(item.localImagePath)
            val cloudId = item.cloudId?.takeIf { it.isNotBlank() } ?: "android-${item.id}"
            val targetFolderId = if (item.isCopy) coloredCopiesFolderId else originalsFolderId
            var driveId: String? = item.driveImageId

            if (image.isFile) {
                onProgress("Backing up ${index + 1} of ${items.size}: ${item.title}")
                val psd = File(temp, "$cloudId.psd")
                if (image.extension.equals("psd", ignoreCase = true)) {
                    image.copyTo(psd, overwrite = true)
                } else {
                    PsdExporter.exportLayeredPsd(image, psd)
                }
                val thumbBytes = drive.createDriveThumbnailPngBytesFromFile(psd)

                // Move any legacy root-level backup for this item into Originals / Colored Copies
                val legacyRootFile = existingRootFiles["$cloudId.psd"]
                if (legacyRootFile != null) {
                    drive.moveFileToFolder(
                        token = token,
                        fileId = legacyRootFile.id,
                        targetFolderId = targetFolderId,
                        thumbnailPngBytes = thumbBytes
                    )
                } else if (!driveId.isNullOrBlank()) {
                    drive.moveFileToFolder(
                        token = token,
                        fileId = driveId,
                        targetFolderId = targetFolderId,
                        thumbnailPngBytes = thumbBytes
                    )
                }

                driveId = drive.uploadOrUpdateFile(
                    token = token,
                    file = psd,
                    parentFolderId = targetFolderId,
                    mimeType = DriveFileItem.PSD_MIME_TYPE,
                    thumbnailPngBytes = thumbBytes
                )

                existingRootFiles["$cloudId.png"]?.let { legacy ->
                    drive.deleteFile(token, legacy.id)
                }
            } else if (!driveId.isNullOrBlank()) {
                // Cloud-only original whose local PSD was removed from phone: ensure it's in Originals
                onProgress("Organizing ${index + 1} of ${items.size}: ${item.title}")
                val thumbFile = File(context.filesDir, "drive_thumbs/thumb_$driveId.png")
                val thumbBytes = if (thumbFile.isFile) {
                    drive.createDriveThumbnailPngBytesFromFile(thumbFile)
                } else null
                drive.moveFileToFolder(
                    token = token,
                    fileId = driveId,
                    targetFolderId = targetFolderId,
                    thumbnailPngBytes = thumbBytes
                )
            } else {
                return@forEachIndexed
            }

            if (!item.isCopy && !driveId.isNullOrBlank()) {
                drive.syncShortcutForArtwork(
                    token = token,
                    targetFileId = driveId,
                    targetTitle = item.title,
                    colorNestFolderId = folderId,
                    category = item.category,
                    subcategory = item.subcategory,
                    topic = item.topic,
                    existingShortcutsForTarget = existingShortcuts.filter { it.shortcutTargetId == driveId }
                )
            }

            val originalCloudId = item.originalId?.let { originalId ->
                byId[originalId]?.let { it.cloudId?.takeIf(String::isNotBlank) ?: "android-${it.id}" }
            }
            val palette = paletteForWeb(item.colorPaletteJson)
            artworks.put(JSONObject().apply {
                put("id", cloudId)
                put("title", item.title)
                put("category", item.category)
                put("subcategory", item.subcategory)
                put("topic", item.topic)
                put("difficulty", item.difficulty)
                put("theme", item.theme)
                put("description", item.description)
                put("favorite", item.isFavorite)
                put("completed", item.isCompleted)
                put("copy", item.isCopy)
                if (originalCloudId != null) put("originalId", originalCloudId)
                put("created", item.timestamp)
                put("mime", DriveFileItem.PSD_MIME_TYPE)
                put("sourceName", item.pdfName)
                put("palette", palette ?: JSONObject.NULL)
                put("paletteJson", item.colorPaletteJson.takeIf { ColorPalette.fromJson(it) != null } ?: JSONObject.NULL)
                put("shareCount", item.shareCount)
                put("lastSharedAt", item.lastSharedAt ?: JSONObject.NULL)
                if (!driveId.isNullOrBlank()) put("driveFileId", driveId)
            })

            if (item.cloudId != cloudId || (!driveId.isNullOrBlank() && item.driveImageId != driveId)) {
                dao.update(
                    item.copy(
                        cloudId = cloudId,
                        driveImageId = driveId ?: item.driveImageId
                    )
                )
            }
        }

        onProgress("Saving ColorNest library manifest…")
        val manifestFile = File(temp, "library-manifest.json")
        manifestFile.writeText(manifest.toString(), Charsets.UTF_8)
        drive.uploadOrUpdateFile(token, manifestFile, folderId, "application/json")
        temp.deleteRecursively()
        return artworks.length()
    }

    suspend fun transfer(
        sourceToken: String,
        targetToken: String,
        onProgress: (String) -> Unit = {}
    ): Int {
        val sourceFolder = drive.getOrCreateColorNestFolder(sourceToken)
            ?: error("Could not open the source ColorNest Drive folder.")
        val sourceRootFiles = drive.listFolderContents(sourceToken, sourceFolder)
        if (sourceRootFiles.none { it.name == "library-manifest.json" }) {
            error("The source Google account does not contain a ColorNest library backup.")
        }
        val targetFolder = drive.getOrCreateColorNestFolder(targetToken)
            ?: error("Could not create the destination ColorNest Drive folder.")
        val targetOriginals = drive.getOrCreateSubfolder(targetToken, targetFolder, DriveFileItem.ORIGINALS_FOLDER_NAME)
            ?: error("Could not create destination Originals folder.")
        val targetCopies = drive.getOrCreateSubfolder(targetToken, targetFolder, DriveFileItem.COLORED_COPIES_FOLDER_NAME)
            ?: error("Could not create destination Colored Copies folder.")

        val sourceOriginalsFolder = drive.findSubfolder(sourceToken, sourceFolder, DriveFileItem.ORIGINALS_FOLDER_NAME)
        val sourceCopiesFolder = drive.findSubfolder(sourceToken, sourceFolder, DriveFileItem.COLORED_COPIES_FOLDER_NAME)

        val temp = File(context.cacheDir, "colornest_drive_transfer").apply { mkdirs() }
        var transferredCount = 0

        suspend fun copyFiles(files: List<DriveFileItem>, destFolderId: String) {
            files.filter { !it.isFolder && !it.isShortcut }.forEachIndexed { index, item ->
                onProgress("Copying ${index + 1} of ${files.size}: ${item.name}")
                val local = File(temp, item.name)
                if (!drive.downloadFile(sourceToken, item.id, local)) {
                    error("Could not download ${item.name} from the source Google account.")
                }
                val thumb = if (item.isImage) drive.createDriveThumbnailPngBytesFromFile(local) else null
                drive.uploadOrUpdateFile(
                    token = targetToken,
                    file = local,
                    parentFolderId = destFolderId,
                    mimeType = item.mimeType.ifBlank { "application/octet-stream" },
                    thumbnailPngBytes = thumb
                )
                local.delete()
                transferredCount++
            }
        }

        copyFiles(sourceRootFiles, targetFolder)
        sourceOriginalsFolder?.let { copyFiles(drive.listFolderContents(sourceToken, it), targetOriginals) }
        sourceCopiesFolder?.let { copyFiles(drive.listFolderContents(sourceToken, it), targetCopies) }

        // Recreate tag shortcuts in the destination account. Drive shortcut targets
        // cannot be carried across accounts because their target IDs belong to source Drive.
        val sourceManifest = sourceRootFiles.first { it.name == "library-manifest.json" }
        val manifestLocal = File(temp, "library-manifest.json")
        if (!drive.downloadFile(sourceToken, sourceManifest.id, manifestLocal)) {
            error("Could not read the source ColorNest manifest to rebuild subject shortcuts.")
        }
        val artworks = JSONObject(manifestLocal.readText(Charsets.UTF_8)).optJSONArray("artworks") ?: JSONArray()
        val targetOriginalFiles = drive.listFolderContents(targetToken, targetOriginals).associateBy { it.name }
        val targetLegacyRootFiles = drive.listFolderContents(targetToken, targetFolder).associateBy { it.name }
        for (index in 0 until artworks.length()) {
            val artwork = artworks.optJSONObject(index) ?: continue
            if (artwork.optBoolean("copy", false)) continue
            val cloudId = artwork.optString("id").takeIf { it.isNotBlank() } ?: continue
            val target = targetOriginalFiles["$cloudId.psd"] ?: targetLegacyRootFiles["$cloudId.psd"] ?: continue
            onProgress("Creating subject shortcut ${index + 1} of ${artworks.length()}: ${artwork.optString("title")}")
            drive.syncShortcutForArtwork(
                token = targetToken,
                targetFileId = target.id,
                targetTitle = artwork.optString("title", "Artwork"),
                colorNestFolderId = targetFolder,
                category = artwork.optString("category"),
                subcategory = artwork.optString("subcategory"),
                topic = artwork.optString("topic")
            )
        }

        temp.deleteRecursively()
        return transferredCount
    }

    suspend fun restore(token: String, onProgress: (String) -> Unit = {}): Int {
        val folderId = drive.getOrCreateColorNestFolder(token)
            ?: error("No ColorNest folder was found in this Google Drive account.")
        val rootFiles = drive.listFolderContents(token, folderId)
        val originalsFolderId = drive.findSubfolder(token, folderId, DriveFileItem.ORIGINALS_FOLDER_NAME)
        val copiesFolderId = drive.findSubfolder(token, folderId, DriveFileItem.COLORED_COPIES_FOLDER_NAME)
        val legacyConvertedId = drive.findSubfolder(token, folderId, DriveFileItem.LEGACY_CONVERTED_PDFS_FOLDER_NAME)

        val originalsFiles = originalsFolderId?.let { drive.listFolderContents(token, it) }.orEmpty()
        val copiesFiles = copiesFolderId?.let { drive.listFolderContents(token, it) }.orEmpty()
        val legacyConvertedFiles = legacyConvertedId?.let { drive.listFolderContents(token, it) }.orEmpty()

        val manifestFile = rootFiles.filter { it.name == "library-manifest.json" }
            .maxByOrNull { it.modifiedTime.orEmpty() }
            ?: error("No ColorNest library manifest was found in this Drive account.")
        val temp = File(context.cacheDir, "colornest_drive_restore").apply { mkdirs() }
        val manifestPath = File(temp, "library-manifest.json")
        if (!drive.downloadFile(token, manifestFile.id, manifestPath)) {
            error("Could not download the ColorNest library manifest.")
        }
        val manifest = JSONObject(manifestPath.readText(Charsets.UTF_8))
        val artworks = manifest.optJSONArray("artworks") ?: JSONArray()

        // Prefer Originals / Colored Copies first, then fallback to Converted PDFs / ColorNest root
        val allLookupFiles = originalsFiles + copiesFiles + legacyConvertedFiles + rootFiles
        val fileById = allLookupFiles.associateBy { it.id }
        val fileByName = allLookupFiles.associateBy { it.name }
        var restored = 0

        val entries = (0 until artworks.length())
            .mapNotNull { artworks.optJSONObject(it) }
            .sortedBy { it.optBoolean("copy", false) }

        entries.forEachIndexed { index, meta ->
            val cloudId = meta.optString("id").takeIf { it.isNotBlank() } ?: return@forEachIndexed
            val driveFileIdMeta = meta.optString("driveFileId").takeIf { it.isNotBlank() && it != "null" }
            val byIdEntry = driveFileIdMeta?.let { fileById[it] }
            val psdEntry = byIdEntry ?: fileByName["$cloudId.psd"]
            val legacyPngEntry = fileByName["$cloudId.png"]
            val imageEntry = psdEntry ?: legacyPngEntry ?: return@forEachIndexed
            onProgress("Restoring ${index + 1} of ${entries.size}: ${meta.optString("title", "Artwork")}")
            val isPsd = psdEntry != null
            val downloaded = File(temp, if (isPsd) "$cloudId.psd" else "$cloudId.png")
            if (!drive.downloadFile(token, imageEntry.id, downloaded)) return@forEachIndexed
            val existing = dao.getByCloudId(cloudId)
            val destination = File(context.filesDir, "cloud_restore/$cloudId.psd").apply {
                parentFile?.mkdirs()
            }
            if (isPsd) {
                downloaded.copyTo(destination, overwrite = true)
            } else {
                PsdExporter.exportLayeredPsd(downloaded, destination)
            }

            val originalCloudId = meta.optString("originalId").takeIf { it.isNotBlank() && it != "null" }
            val originalId = originalCloudId?.let { dao.getByCloudId(it)?.id }
            val paletteJson = meta.optString("paletteJson").takeIf { ColorPalette.fromJson(it) != null }
                ?: paletteFromWeb(meta.optJSONObject("palette"))
            val entity = IllustrationEntity(
                id = existing?.id ?: 0L,
                title = meta.optString("title", "Untitled"),
                subject = meta.optString("topic").ifBlank { meta.optString("subcategory") },
                difficulty = meta.optString("difficulty", "Medium"),
                theme = meta.optString("theme"),
                description = meta.optString("description"),
                localImagePath = destination.absolutePath,
                driveImageId = imageEntry.id,
                pdfName = meta.optString("sourceName", "Cloud artwork"),
                isFavorite = meta.optBoolean("favorite", false),
                isCompleted = meta.optBoolean("completed", false),
                timestamp = meta.optLong("created", System.currentTimeMillis()),
                isCopy = meta.optBoolean("copy", false),
                originalId = originalId,
                category = meta.optString("category"),
                subcategory = meta.optString("subcategory"),
                topic = meta.optString("topic"),
                colorPaletteJson = paletteJson,
                shareCount = meta.optInt("shareCount", 0),
                lastSharedAt = if (meta.isNull("lastSharedAt")) null else meta.optLong("lastSharedAt"),
                cloudId = cloudId
            )
            dao.insert(entity)
            restored++
        }
        temp.deleteRecursively()
        return restored
    }

    private fun paletteForWeb(json: String): JSONObject? {
        val palette = ColorPalette.fromJson(json) ?: return null
        val colors = JSONArray().apply {
            palette.swatches.forEach { swatch ->
                put(JSONObject().apply {
                    put("name", swatch.name)
                    put("hex", swatch.hex)
                    put("role", swatch.role)
                })
            }
        }
        return JSONObject().apply {
            put("name", palette.paletteName)
            put("mood", palette.mood)
            put("style", palette.style)
            put("tip", palette.coloringTip)
            put("colors", colors)
        }
    }

    private fun paletteFromWeb(value: JSONObject?): String {
        if (value == null) return ""
        val colors = value.optJSONArray("colors") ?: return ""
        val swatches = (0 until colors.length()).mapNotNull { index ->
            val color = colors.optJSONObject(index) ?: return@mapNotNull null
            val hex = ColorPalette.normalizeHex(color.optString("hex")) ?: return@mapNotNull null
            ColorSwatch(
                name = color.optString("name", "Color"),
                hex = hex,
                role = color.optString("role", "Accent")
            )
        }
        if (swatches.isEmpty()) return ""
        return ColorPalette(
            paletteName = value.optString("name", "ColorNest palette"),
            mood = value.optString("mood", "Balanced"),
            style = value.optString("style", "Auto Match"),
            coloringTip = value.optString("tip", "Layer lighter tones first, then deepen shadows."),
            swatches = swatches
        ).toJson()
    }
}
