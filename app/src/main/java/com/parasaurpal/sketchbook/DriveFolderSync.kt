package com.parasaurpal.sketchbook

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Manual, user-initiated backup to a folder selected through Android's Storage Access Framework.
 * When the user chooses Google Drive in the system picker, Drive handles account authorization.
 * No Drive access is requested at app startup.
 */
object DriveFolderSync {
    data class Result(val filesUploaded: Int, val bytesUploaded: Long)

    fun backup(context: Context, treeUri: Uri, artwork: List<Artwork>): Result {
        val folder = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("The selected Drive folder is no longer available.")

        if (!folder.canWrite()) {
            throw IOException("ColorNest cannot write to the selected folder. Reconnect it and grant access.")
        }

        var count = 0
        var bytes = 0L
        val manifest = JSONArray()

        artwork.forEach { item ->
            manifest.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("category", item.category)
                put("preview", item.preview.substringAfterLast('/'))
                put("psd", item.psd.substringAfterLast('/'))
                put("favorite", item.favorite)
                put("completed", item.completed)
            })

            val preview = File(context.filesDir, item.preview)
            val psd = File(context.filesDir, item.psd)

            if (preview.isFile) {
                bytes += copyIntoFolder(context, folder, preview, "image/png")
                count++
            }
            if (psd.isFile) {
                bytes += copyIntoFolder(context, folder, psd, "application/octet-stream")
                count++
            }
        }

        val library = JSONObject().apply {
            put("format", "ColorNestLibrary")
            put("version", 1)
            put("artwork", manifest)
        }.toString(2).toByteArray(Charsets.UTF_8)

        replaceFile(context, folder, "colornest-library.json", "application/json", library)
        bytes += library.size
        count++

        return Result(count, bytes)
    }

    fun restore(context: Context, treeUri: Uri): List<Artwork> {
        val folder = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("The selected Drive folder is no longer available.")
        val manifestFile = folder.findFile("colornest-library.json")
            ?: throw IOException("No ColorNest backup was found in this folder.")
        val manifestText = context.contentResolver.openInputStream(manifestFile.uri)?.use {
            it.bufferedReader().readText()
        } ?: throw IOException("Could not read the ColorNest backup manifest.")

        val root = JSONObject(manifestText)
        if (root.optString("format") != "ColorNestLibrary") {
            throw IOException("This folder does not contain a valid ColorNest backup.")
        }

        val entries = root.optJSONArray("artwork") ?: JSONArray()
        val localFolder = File(context.filesDir, "artwork").apply { mkdirs() }
        val restored = mutableListOf<Artwork>()

        for (index in 0 until entries.length()) {
            val entry = entries.getJSONObject(index)
            val id = entry.getString("id")
            val previewName = entry.getString("preview")
            val psdName = entry.getString("psd")
            val previewRemote = folder.findFile(previewName)
                ?: throw IOException("Backup is missing $previewName.")
            val psdRemote = folder.findFile(psdName)
                ?: throw IOException("Backup is missing $psdName.")

            val previewLocal = File(localFolder, "$id.png")
            val psdLocal = File(localFolder, "$id.psd")
            copyFromFolder(context, previewRemote, previewLocal)
            copyFromFolder(context, psdRemote, psdLocal)

            restored += Artwork(
                id = id,
                title = entry.optString("title", "Artwork"),
                category = entry.optString("category", "UNCATEGORIZED"),
                preview = "artwork/$id.png",
                psd = "artwork/$id.psd",
                favorite = entry.optBoolean("favorite"),
                completed = entry.optBoolean("completed")
            )
        }
        return restored
    }

    private fun copyFromFolder(context: Context, source: DocumentFile, destination: File) {
        context.contentResolver.openInputStream(source.uri)?.use { input ->
            destination.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IOException("Could not download ${source.name ?: "a backup file"} from Drive.")
    }

    private fun copyIntoFolder(
        context: Context,
        folder: DocumentFile,
        source: File,
        mimeType: String
    ): Long {
        val name = source.name
        folder.findFile(name)?.let { existing ->
            if (!existing.delete()) {
                throw IOException("Could not replace $name in the selected folder.")
            }
        }
        val destination = folder.createFile(mimeType, name)
            ?: throw IOException("Could not create $name in the selected folder.")
        context.contentResolver.openOutputStream(destination.uri, "w")?.use { output ->
            source.inputStream().use { input -> input.copyTo(output) }
            output.flush()
        } ?: throw IOException("Could not write $name to the selected folder.")
        return source.length()
    }

    private fun replaceFile(
        context: Context,
        folder: DocumentFile,
        name: String,
        mimeType: String,
        data: ByteArray
    ) {
        folder.findFile(name)?.let { existing ->
            if (!existing.delete()) {
                throw IOException("Could not replace $name in the selected folder.")
            }
        }

        val destination = folder.createFile(mimeType, name)
            ?: throw IOException("Could not create $name in the selected folder.")

        context.contentResolver.openOutputStream(destination.uri, "w")?.use { output ->
            output.write(data)
            output.flush()
        } ?: throw IOException("Could not write $name to the selected folder.")
    }
}
