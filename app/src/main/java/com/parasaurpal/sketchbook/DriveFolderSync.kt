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

    private fun copyIntoFolder(
        context: Context,
        folder: DocumentFile,
        source: File,
        mimeType: String
    ): Long {
        val data = source.readBytes()
        replaceFile(context, folder, source.name, mimeType, data)
        return data.size.toLong()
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
