package com.colornest.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.colornest.app.data.drive.DriveFileItem
import com.colornest.app.ui.viewmodel.DriveBrowserUiState
import com.colornest.app.ui.viewmodel.DriveFolderBreadcrumb
import com.colornest.app.ui.viewmodel.SelectedImportSource
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleDriveBrowserSheet(
    breadcrumbs: List<DriveFolderBreadcrumb>,
    searchQuery: String,
    browserState: DriveBrowserUiState,
    oauthToken: String? = null,
    onSearchQueryChange: (String) -> Unit,
    onOpenFolder: (DriveFileItem) -> Unit,
    onNavigateBack: () -> Unit,
    onSelectBreadcrumb: (Int) -> Unit,
    onJumpToColorNest: () -> Unit,
    onRefresh: () -> Unit,
    onReconnect: () -> Unit,
    onConfirmSelection: (List<SelectedImportSource.DriveFile>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMap by remember { mutableStateOf<Map<String, DriveFileItem>>(emptyMap()) }
    var isThumbnailGridView by remember { mutableStateOf(true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (breadcrumbs.size > 1) {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("drive_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Up one folder"
                        )
                    }
                } else {
                    Icon(
                        imageVector = Icons.Default.Cloud,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Google Drive",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Select PDFs, images, or shortcuts to import",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                }

                AssistChip(
                    onClick = onJumpToColorNest,
                    label = { Text("ColorNest", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("drive_colornest_shortcut")
                )

                IconButton(
                    onClick = { isThumbnailGridView = !isThumbnailGridView },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("drive_view_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isThumbnailGridView) {
                            Icons.AutoMirrored.Filled.ViewList
                        } else {
                            Icons.Default.GridView
                        },
                        contentDescription = if (isThumbnailGridView) {
                            "Switch to list view"
                        } else {
                            "Switch to thumbnail view"
                        }
                    )
                }

                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(imageVector = Icons.Default.Refresh, contentDescription = "Refresh Drive")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Breadcrumbs
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                itemsIndexed(breadcrumbs) { index, crumb ->
                    if (index > 0) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }
                    TextButton(
                        onClick = { onSelectBreadcrumb(index) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = crumb.name,
                            fontWeight = if (index == breadcrumbs.lastIndex) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("Search PDFs, images & shortcuts in Drive...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear Drive search")
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
                    .testTag("drive_search_input")
            )

            val currentBrowserState = browserState
            if (currentBrowserState is DriveBrowserUiState.Loaded && currentBrowserState.files.isNotEmpty()) {
                val selectableFiles = currentBrowserState.files.filter { !it.isFolder }
                if (selectableFiles.isNotEmpty()) {
                    val allSelected = selectableFiles.all { selectedMap.containsKey(it.id) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${selectedMap.size} selected of ${selectableFiles.size} items",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                if (allSelected) {
                                    selectedMap = emptyMap()
                                } else {
                                    selectedMap = selectableFiles.associateBy { it.id }
                                }
                            },
                            modifier = Modifier.testTag("drive_select_all_button")
                        ) {
                            Text(if (allSelected) "Deselect All" else "Select All")
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 380.dp)
            ) {
                when (browserState) {
                    is DriveBrowserUiState.Idle,
                    is DriveBrowserUiState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    is DriveBrowserUiState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = browserState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = if (browserState.needsReauth) onReconnect else onRefresh,
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text(if (browserState.needsReauth) "Connect Google Drive" else "Retry")
                            }
                        }
                    }
                    is DriveBrowserUiState.Loaded -> {
                        if (browserState.files.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No folders, PDFs, images, or shortcuts found here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else if (isThumbnailGridView) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(browserState.files, key = { it.id }) { item ->
                                    val isChecked = selectedMap.containsKey(item.id)
                                    DriveFileThumbnailCard(
                                        item = item,
                                        oauthToken = oauthToken,
                                        isSelected = isChecked,
                                        onClick = {
                                            if (item.isFolder) {
                                                onOpenFolder(item)
                                            } else {
                                                selectedMap = if (isChecked) {
                                                    selectedMap - item.id
                                                } else {
                                                    selectedMap + (item.id to item)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(browserState.files, key = { it.id }) { item ->
                                    val isChecked = selectedMap.containsKey(item.id)
                                    DriveFileRow(
                                        item = item,
                                        oauthToken = oauthToken,
                                        isSelected = isChecked,
                                        onClick = {
                                            if (item.isFolder) {
                                                onOpenFolder(item)
                                            } else {
                                                selectedMap = if (isChecked) {
                                                    selectedMap - item.id
                                                } else {
                                                    selectedMap + (item.id to item)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    val chosen = selectedMap.values.map {
                        SelectedImportSource.DriveFile(
                            driveFileId = it.effectiveFileId,
                            displayName = it.name,
                            mimeType = it.effectiveMimeType,
                            sizeBytes = it.sizeBytes
                        )
                    }
                    onConfirmSelection(chosen)
                    onDismiss()
                },
                enabled = selectedMap.isNotEmpty(),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("drive_add_selected_button")
            ) {
                val count = selectedMap.size
                Text(
                    if (count == 0) {
                        "Select Files to Add"
                    } else {
                        "Add $count File${if (count == 1) "" else "s"} from Drive"
                    }
                )
            }
        }
    }
}

@Composable
private fun DriveFileThumbnailCard(
    item: DriveFileItem,
    oauthToken: String?,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        border = BorderStroke(
            width = if (isSelected) 2.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("drive_grid_item_${item.id}")
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
            ) {
                if (item.isFolder) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                } else {
                    DriveItemThumbnailVisual(
                        item = item,
                        oauthToken = oauthToken,
                        modifier = Modifier.fillMaxSize(),
                        fallbackIconSize = 38.dp
                    )
                }

                if (item.isShortcut) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Link,
                                contentDescription = "Shortcut",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = "Shortcut",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                if (!item.isFolder) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = if (isSelected) "Selected" else "Not selected",
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = item.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = driveItemSubtitle(item),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DriveFileRow(
    item: DriveFileItem,
    oauthToken: String?,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("drive_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (item.isFolder) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(32.dp)
                )
            } else {
                DriveItemThumbnailVisual(
                    item = item,
                    oauthToken = oauthToken,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White),
                    fallbackIconSize = 24.dp
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isShortcut) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Default.Link,
                            contentDescription = "Shortcut",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = driveItemSubtitle(item),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                )
            }
            if (item.isFolder) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Open folder"
                )
            } else {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() }
                )
            }
        }
    }
}

@Composable
private fun DriveItemThumbnailVisual(
    item: DriveFileItem,
    oauthToken: String?,
    modifier: Modifier,
    fallbackIconSize: androidx.compose.ui.unit.Dp
) {
    val thumbUrl = item.thumbnailLink?.takeIf { it.isNotBlank() }
    if (thumbUrl != null) {
        val context = LocalContext.current
        val request = remember(thumbUrl, oauthToken) {
            ImageRequest.Builder(context)
                .data(thumbUrl)
                .apply {
                    if (!oauthToken.isNullOrBlank()) {
                        addHeader("Authorization", "Bearer $oauthToken")
                    }
                }
                .crossfade(true)
                .build()
        }
        SubcomposeAsyncImage(
            model = request,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = modifier,
            loading = { DriveFallbackTypeIcon(item, fallbackIconSize) },
            error = { DriveFallbackTypeIcon(item, fallbackIconSize) }
        )
    } else {
        Box(contentAlignment = Alignment.Center, modifier = modifier) {
            DriveFallbackTypeIcon(item, fallbackIconSize)
        }
    }
}

@Composable
private fun DriveFallbackTypeIcon(
    item: DriveFileItem,
    size: androidx.compose.ui.unit.Dp
) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
        Icon(
            imageVector = when {
                item.isFolder -> Icons.Default.Folder
                item.isPdf -> Icons.Default.PictureAsPdf
                else -> Icons.Default.Image
            },
            contentDescription = null,
            tint = when {
                item.isFolder -> MaterialTheme.colorScheme.secondary
                item.isPdf -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.tertiary
            },
            modifier = Modifier.size(size)
        )
    }
}

private fun driveItemSubtitle(item: DriveFileItem): String {
    val base = when {
        item.isFolder -> "Folder"
        item.isShortcut -> if (item.isPdf) "Shortcut • PDF" else "Shortcut • Artwork"
        item.isPdf -> "PDF"
        item.isPsd -> "PSD"
        else -> "Image"
    }
    return if (!item.isFolder && item.sizeBytes != null) {
        "$base • ${formatBytes(item.sizeBytes)}"
    } else {
        base
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

