package com.parasaurpal.sketchbook

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.content.FileProvider
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREFS = "colornest_library"
private const val ITEMS_KEY = "artwork_items"
private const val CATEGORIES_KEY = "custom_categories"

data class Artwork(
    val id: String,
    val title: String,
    val category: String,
    val preview: String,
    val psd: String,
    val favorite: Boolean = false,
    val completed: Boolean = false
)

class MainActivity : ComponentActivity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )

        setContent {
            ColorNestApp()
        }
    }
}

@Composable
fun ColorNestApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Activity.MODE_PRIVATE) }
    val importScope = rememberCoroutineScope()
    var isImporting by remember { mutableStateOf(false) }

    var artwork by remember { mutableStateOf(loadArtwork(prefs)) }
    var customCategories by remember {
        mutableStateOf(
            prefs.getString(CATEGORIES_KEY, "")
                ?.split("\n")
                ?.filter { it.isNotBlank() }
                ?: emptyList()
        )
    }
    var selectedCategory by remember { mutableStateOf("ALL PAGES") }
    var selectedTab by remember { mutableStateOf("ALL PAGES") }
    var searchQuery by remember { mutableStateOf("") }
    var alphabetical by remember { mutableStateOf(true) }
    var showAddCategory by remember { mutableStateOf(false) }
    var newCategory by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var driveFolderUri by remember {
        mutableStateOf(prefs.getString("drive_folder_uri", null)?.let { Uri.parse(it) })
    }
    var isBackingUp by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }

    val driveFolderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                driveFolderUri = uri
                prefs.edit().putString("drive_folder_uri", uri.toString()).apply()
                message = "Drive folder connected. Backups only run when you tap BACK UP TO DRIVE."
            } catch (e: Exception) {
                message = "Could not save access to that folder: ${e.message ?: "permission denied"}"
            }
        }
    }
    var selectedItem by remember { mutableStateOf<Artwork?>(null) }
    var showEditItem by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var editTitle by remember { mutableStateOf("") }
    var editCategory by remember { mutableStateOf("") }

    val defaultCategories = listOf(
        "ANIMALS",
        "BOTANICAL & NATURE",
        "MANDALAS & PATTERNS",
        "FANTASY & MYTHICAL",
        "ARCHITECTURE & PLACES",
        "SCENIC & LANDSCAPES",
        "UNCATEGORIZED"
    )

    val categories = (defaultCategories + customCategories.map { it.uppercase() })
        .distinct()

    fun saveItems(updated: List<Artwork>) {
        artwork = updated
        val json = JSONArray()
        updated.forEach { item ->
            json.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("category", item.category)
                    put("preview", item.preview)
                    put("psd", item.psd)
                    put("favorite", item.favorite)
                    put("completed", item.completed)
                }
            )
        }
        prefs.edit().putString(ITEMS_KEY, json.toString()).apply()
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !isImporting) {
            isImporting = true
            importScope.launch {
                try {
                    // PDF rendering and PSD encoding are CPU- and memory-intensive.
                    // Keep them off the UI thread so the app remains responsive.
                    val imported = withContext(Dispatchers.IO) {
                        importDocument(context, uri)
                    }
                    if (imported.isEmpty()) {
                        message = "No artwork could be imported."
                    } else {
                        saveItems(artwork + imported)
                        message = "${imported.size} item(s) imported."
                    }
                } catch (e: OutOfMemoryError) {
                    message = "This file is too large for the available memory. Try a smaller PDF or image."
                } catch (e: Exception) {
                    message = "Import failed: ${e.message ?: "Unable to read file"}"
                } finally {
                    isImporting = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = androidx.compose.ui.graphics.Color(0xFF8B78B8),
            secondary = androidx.compose.ui.graphics.Color(0xFFB7A6D7),
            background = androidx.compose.ui.graphics.Color(0xFFF8F6FB),
            surface = androidx.compose.ui.graphics.Color.White
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            "ColorNest",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "${artwork.size} PAGES",
                            fontSize = 11.sp,
                            letterSpacing = 2.sp
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Button(onClick = {
                            importLauncher.launch(
                                arrayOf("image/*", "application/pdf")
                            )
                        }) {
                            Text("＋ IMPORT")
                        }
                        TextButton(onClick = {
                            var processed = 0
                            var failed = 0

                            artwork.forEach { item ->
                                try {
                                    val previewFile = File(context.filesDir, item.preview)
                                    val bitmap = BitmapFactory.decodeFile(previewFile.absolutePath)
                                        ?: throw IllegalStateException("Preview unavailable")

                                    val psdFile = File(context.filesDir, item.psd)
                                    psdFile.parentFile?.mkdirs()
                                    PsdWriter.write(workingBitmap, psdFile)
                                    bitmap.recycle()
                                    processed++
                                } catch (_: Exception) {
                                    failed++
                                }
                            }

                            message = "PSD reprocessing finished. $processed updated; $failed failed."
                        }) {
                            Text("REPROCESS ALL PSDs", fontSize = 10.sp)
                        }

                        OutlinedButton(
                            onClick = { driveFolderPicker.launch(driveFolderUri) }
                        ) {
                            Text(
                                if (driveFolderUri == null) "CONNECT DRIVE FOLDER"
                                else "CHANGE DRIVE FOLDER",
                                fontSize = 10.sp
                            )
                        }
                        Button(
                            enabled = driveFolderUri != null && !isBackingUp,
                            onClick = {
                                val target = driveFolderUri
                                if (target != null) {
                                    val snapshot = artwork.toList()
                                    isBackingUp = true
                                    Thread {
                                        val resultText = try {
                                            val result = DriveFolderSync.backup(context, target, snapshot)
                                            "Drive backup complete: ${result.filesUploaded} files, ${result.bytesUploaded / 1024} KB uploaded."
                                        } catch (e: Exception) {
                                            "Drive backup failed: ${e.message ?: "unknown error"}"
                                        }
                                        (context as? Activity)?.runOnUiThread {
                                            isBackingUp = false
                                            message = resultText
                                        }
                                    }.start()
                                }
                            }
                        ) {
                            Text(if (isBackingUp) "BACKING UP…" else "BACK UP TO DRIVE", fontSize = 10.sp)
                        }
                        OutlinedButton(
                            enabled = driveFolderUri != null && !isBackingUp,
                            onClick = { showRestoreConfirm = true }
                        ) {
                            Text("RESTORE FROM DRIVE", fontSize = 10.sp)
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("ALL PAGES", "IN PROGRESS", "COMPLETED", "FAVORITES")
                        .forEach { tab ->
                            val active = selectedTab == tab
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedTab = tab },
                                color = if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    tab,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 3.dp),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) androidx.compose.ui.graphics.Color.White
                                    else MaterialTheme.colorScheme.onSurface,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search artwork and categories") }
                )

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "CATEGORIES",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.5.sp
                    )
                    TextButton(onClick = { showAddCategory = true }) {
                        Text("+ CATEGORY")
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 170.dp)
                ) {
                    categories.forEach { category ->
                        val count = artwork.count { it.category == category }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedCategory = category }
                                .background(
                                    if (selectedCategory == category)
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                    else androidx.compose.ui.graphics.Color.Transparent,
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                category,
                                fontSize = 11.sp,
                                fontWeight = if (selectedCategory == category)
                                    FontWeight.Bold else FontWeight.Normal
                            )
                            Text("$count", fontSize = 11.sp)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (selectedCategory == "ALL PAGES") "YOUR LIBRARY"
                        else selectedCategory,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { alphabetical = !alphabetical }) {
                            Text(if (alphabetical) "A–Z" else "Z–A")
                        }
                        Text("${visibleArtwork(artwork, selectedCategory, selectedTab, searchQuery, alphabetical).size} ITEMS",
                            fontSize = 10.sp)
                    }
                }

                Spacer(Modifier.height(8.dp))

                val visible = visibleArtwork(artwork, selectedCategory, selectedTab, searchQuery, alphabetical)

                if (visible.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Your library is waiting", fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            Text("Import an image or PDF to get started.",
                                fontSize = 13.sp)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = {
                                importLauncher.launch(arrayOf("image/*", "application/pdf"))
                            }) {
                                Text("IMPORT ARTWORK")
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 145.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(visible, key = { it.id }) { item ->
                            ArtworkCard(
                                item = item,
                                onClick = { selectedItem = item }
                            )
                        }
                    }
                }
            }
        }
    }

    if (isImporting) {
        AlertDialog(
            onDismissRequest = { /* Import continues until the current PDF is fully saved. */ },
            title = { Text("Importing artwork") },
            text = {
                Column {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text("Rendering PDF pages and creating layered PSD files. Keep ColorNest open; large PDFs may take a little while.")
                }
            },
            confirmButton = {}
        )
    }

    if (showAddCategory) {
        AlertDialog(
            onDismissRequest = { showAddCategory = false },
            title = { Text("New category") },
            text = {
                OutlinedTextField(
                    value = newCategory,
                    onValueChange = { newCategory = it },
                    label = { Text("Category name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newCategory.trim().uppercase()
                    if (name.isNotBlank() && name !in categories) {
                        customCategories = customCategories + name
                        prefs.edit().putString(
                            CATEGORIES_KEY,
                            customCategories.joinToString("\n")
                        ).apply()
                        selectedCategory = name
                    }
                    newCategory = ""
                    showAddCategory = false
                }) { Text("ADD") }
            },
            dismissButton = {
                TextButton(onClick = { showAddCategory = false }) {
                    Text("CANCEL")
                }
            }
        )
    }

    selectedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedItem = null },
            title = { Text(item.title) },
            text = {
                Column {
                    Text("Category: ${item.category}")
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            val psdFile = File(context.filesDir, item.psd)
                            if (psdFile.exists()) {
                                try {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        psdFile
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/octet-stream"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share PSD")
                                    )
                                } catch (e: Exception) {
                                    message = "Could not share PSD: ${e.message}"
                                }
                            } else {
                                message = "PSD file not found. Reprocess the artwork first."
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("EXPORT / SHARE PSD")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("Saved as a layered PSD with Lines, Coloring, and Background layers.")
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = {
                        editTitle = item.title
                        editCategory = item.category
                        showEditItem = true
                    }) {
                        Text("EDIT TITLE / CATEGORY")
                    }
                    TextButton(onClick = {
                        showDeleteConfirm = true
                    }) {
                        Text("DELETE ARTWORK")
                    }
                    TextButton(onClick = {
                        val updated = artwork.map {
                            if (it.id == item.id) it.copy(favorite = !item.favorite) else it
                        }
                        saveItems(updated)
                        selectedItem = updated.firstOrNull { it.id == item.id }
                    }) {
                        Text(if (item.favorite) "REMOVE FAVORITE" else "ADD TO FAVORITES")
                    }
                    TextButton(onClick = {
                        val updated = artwork.map {
                            if (it.id == item.id) it.copy(completed = !it.completed) else it
                        }
                        saveItems(updated)
                        selectedItem = updated.firstOrNull { it.id == item.id }
                    }) {
                        Text(if (item.completed) "MARK IN PROGRESS" else "MARK COMPLETED")
                    }
                    TextButton(onClick = {
                        val updated = artwork.map {
                            if (it.id == item.id) it.copy(category = "UNCATEGORIZED") else it
                        }
                        saveItems(updated)
                        selectedItem = null
                    }) {
                        Text("MOVE TO UNCATEGORIZED")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedItem = null }) { Text("CLOSE") }
            }
        )
    }

    if (showEditItem && selectedItem != null) {
        AlertDialog(
            onDismissRequest = { showEditItem = false },
            title = { Text("Edit artwork") },
            text = {
                Column {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Artwork title") },
                        singleLine = true
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = editCategory,
                        onValueChange = { editCategory = it },
                        label = { Text("Category") },
                        singleLine = true
                    )
                    Text(
                        "Category names are saved in uppercase.",
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val current = selectedItem
                    if (current != null) {
                        val updated = artwork.map {
                            if (it.id == current.id) {
                                it.copy(
                                    title = editTitle.trim().ifBlank { it.title },
                                    category = editCategory.trim()
                                        .uppercase()
                                        .ifBlank { "UNCATEGORIZED" }
                                )
                            } else it
                        }
                        saveItems(updated)
                        selectedItem = updated.firstOrNull { it.id == current.id }
                    }
                    showEditItem = false
                }) {
                    Text("SAVE")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditItem = false }) {
                    Text("CANCEL")
                }
            }
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("Restore from Google Drive?") },
            text = {
                Text("Artwork in the selected Drive folder will be copied into this device's library. Matching artwork IDs will be replaced; other local artwork will be kept.")
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = driveFolderUri
                    showRestoreConfirm = false
                    if (target != null && !isBackingUp) {
                        isBackingUp = true
                        Thread {
                            val restored = try {
                                DriveFolderSync.restore(context, target)
                            } catch (e: Exception) {
                                null
                            }
                            (context as? Activity)?.runOnUiThread {
                                if (restored != null) {
                                    val restoredIds = restored.map { it.id }.toSet()
                                    saveItems(artwork.filterNot { it.id in restoredIds } + restored)
                                    message = "${restored.size} artwork item(s) restored from Drive."
                                } else {
                                    message = "Drive restore failed. Check that the selected folder contains a complete ColorNest backup."
                                }
                                isBackingUp = false
                            }
                        }.start()
                    }
                }) { Text("RESTORE") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) { Text("CANCEL") }
            }
        )
    }

    if (showDeleteConfirm && selectedItem != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete artwork?") },
            text = {
                Text(
                    "This permanently deletes the artwork entry, its PSD, and its preview from this device."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val item = selectedItem
                    if (item != null) {
                        File(context.filesDir, item.psd).delete()
                        File(context.filesDir, item.preview).delete()
                        saveItems(artwork.filterNot { it.id == item.id })
                    }
                    showDeleteConfirm = false
                    selectedItem = null
                }) {
                    Text("DELETE")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("CANCEL")
                }
            }
        )
    }

    if (message.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { message = "" },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { message = "" }) { Text("OK") }
            }
        )
    }
}

@Composable
private fun ArtworkCard(item: Artwork, onClick: () -> Unit) {
    val context = LocalContext.current
    val bitmap = remember(item.preview) {
        BitmapFactory.decodeFile(File(context.filesDir, item.preview).absolutePath)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = item.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .padding(8.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .background(androidx.compose.ui.graphics.Color(0xFFF0EDF4)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Preview unavailable", fontSize = 11.sp)
                }
            }

            Text(
                item.title,
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 4.dp),
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                maxLines = 1
            )
            Text(
                item.category,
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun visibleArtwork(
    items: List<Artwork>,
    category: String,
    tab: String,
    query: String,
    alphabetical: Boolean
): List<Artwork> {
    val filtered = items.filter { item ->
        val categoryMatches = category == "ALL PAGES" || item.category == category
        val tabMatches = when (tab) {
            "COMPLETED" -> item.completed
            "IN PROGRESS" -> !item.completed
            "FAVORITES" -> item.favorite
            else -> true
        }
        val queryMatches = query.isBlank() ||
            item.title.contains(query, ignoreCase = true) ||
            item.category.contains(query, ignoreCase = true)
        categoryMatches && tabMatches && queryMatches
    }
    return if (alphabetical) filtered.sortedBy { it.title.lowercase() }
    else filtered.sortedByDescending { it.title.lowercase() }
}

private fun loadArtwork(
    prefs: android.content.SharedPreferences
): List<Artwork> {
    return try {
        val json = JSONArray(prefs.getString(ITEMS_KEY, "[]"))
        buildList {
            for (i in 0 until json.length()) {
                val obj = json.getJSONObject(i)
                add(
                    Artwork(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        category = obj.getString("category"),
                        preview = obj.getString("preview"),
                        psd = obj.getString("psd"),
                        favorite = obj.optBoolean("favorite"),
                        completed = obj.optBoolean("completed")
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

private fun importDocument(
    context: android.content.Context,
    uri: android.net.Uri
): List<Artwork> {
    val output = mutableListOf<Artwork>()
    val folder = File(context.filesDir, "artwork").apply { mkdirs() }
    val mimeType = context.contentResolver.getType(uri)
    val isPdf = mimeType == "application/pdf" ||
        uri.lastPathSegment?.substringAfterLast('.', "")?.equals("pdf", ignoreCase = true) == true

    fun saveBitmap(bitmap: Bitmap, title: String) {
        // Keep both PDF and image imports within a predictable memory budget.
        val maxDimension = 2048
        val longestSide = maxOf(bitmap.width, bitmap.height)
        val workingBitmap = if (longestSide > maxDimension) {
            val ratio = maxDimension.toFloat() / longestSide.toFloat()
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            ).also { bitmap.recycle() }
        } else bitmap

        val id = UUID.randomUUID().toString()
        val previewName = "$id.png"
        val psdName = "$id.psd"
        val previewFile = File(folder, previewName)
        val psdFile = File(folder, psdName)

        try {
            previewFile.outputStream().use { stream ->
                if (!workingBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    throw IllegalStateException("Could not save the PNG preview.")
                }
            }
            PsdWriter.write(bitmap, psdFile)
            output.add(
                Artwork(
                    id = id,
                    title = title,
                    category = "UNCATEGORIZED",
                    preview = "artwork/$previewName",
                    psd = "artwork/$psdName"
                )
            )
        } catch (e: Exception) {
            previewFile.delete()
            psdFile.delete()
            throw e
        } finally {
            workingBitmap.recycle()
        }
    }

    try {
        if (isPdf) {
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw IllegalStateException("Could not open PDF")
            descriptor.use { fd ->
                PdfRenderer(fd).use { renderer ->
                    if (renderer.pageCount == 0) {
                        throw IllegalStateException("The selected PDF has no pages.")
                    }
                    for (pageIndex in 0 until renderer.pageCount) {
                        renderer.openPage(pageIndex).use { page ->
                            // Render one page at a time. This prevents multi-page PDFs
                            // from keeping every full-resolution bitmap in memory.
                            val scale = minOf(
                                1f,
                                2048f / maxOf(page.width, page.height).toFloat()
                            )
                            val bitmapWidth = (page.width * scale).toInt().coerceAtLeast(1)
                            val bitmapHeight = (page.height * scale).toInt().coerceAtLeast(1)
                            val bitmap = Bitmap.createBitmap(
                                bitmapWidth,
                                bitmapHeight,
                                Bitmap.Config.ARGB_8888
                            )
                            bitmap.eraseColor(Color.WHITE)
                            page.render(
                                bitmap,
                                null,
                                null,
                                PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
                            )
                            saveBitmap(bitmap, "PDF page ${pageIndex + 1}")
                        }
                    }
                }
            }
        } else {
            // Read image dimensions first, then decode at a safe size instead of
            // allocating the original full-resolution image in memory.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalStateException("Unsupported or unreadable image")
            }
            var sampleSize = 1
            while (
                maxOf(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > 2048 &&
                sampleSize < 64
            ) {
                sampleSize *= 2
            }
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            } ?: throw IllegalStateException("Could not decode the selected image")
            saveBitmap(bitmap, "Artwork")
        }
        return output
    } catch (e: Exception) {
        output.forEach { item ->
            File(context.filesDir, item.preview).delete()
            File(context.filesDir, item.psd).delete()
        }
        throw e
    } catch (e: OutOfMemoryError) {
        output.forEach { item ->
            File(context.filesDir, item.preview).delete()
            File(context.filesDir, item.psd).delete()
        }
        throw e
    }
}
