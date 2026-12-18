package com.colornest.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.colornest.app.data.export.PsdPreview
import com.colornest.app.ui.theme.PreviewDarkBackground
import com.colornest.app.ui.theme.PreviewLightBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders any ColorNest illustration preview (PSD, PNG, JPEG, WebP) with theme-aware lines
 * and paper surface: white lines on a dark background in dark mode, and black lines on a
 * white background in light mode. Decodes off the main thread and caches scaled previews,
 * falling back to cached Drive thumbnails when the local file has been deleted from phone.
 */
@Composable
fun ArtworkPreviewImage(
    localImagePath: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    maxDimensionPx: Int = 720,
    fileVersion: Long = 0L,
    showBackground: Boolean = true,
    matchParentContainer: Boolean = true,
    isDark: Boolean = isSystemInDarkTheme(),
    driveImageId: String? = null
) {
    val context = LocalContext.current
    val file = remember(localImagePath, driveImageId, fileVersion) {
        val local = if (localImagePath.isNotBlank()) File(localImagePath) else null
        if (local != null && local.exists() && local.isFile) {
            local
        } else if (!driveImageId.isNullOrBlank()) {
            File(context.filesDir, "drive_thumbs/thumb_${driveImageId}.png")
        } else {
            File(localImagePath)
        }
    }
    val resolvedPath = file.absolutePath

    var displayBitmap by remember(resolvedPath, fileVersion, isDark, maxDimensionPx) {
        mutableStateOf(
            PsdPreview.getCachedDisplayBitmap(
                file = file,
                isDarkTheme = isDark,
                maxDimensionPx = maxDimensionPx
            )
        )
    }

    LaunchedEffect(resolvedPath, fileVersion, isDark, maxDimensionPx) {
        val current = displayBitmap
        if (current == null || current.isRecycled) {
            displayBitmap = withContext(Dispatchers.IO) {
                PsdPreview.bitmapForDisplay(
                    file = file,
                    isDarkTheme = isDark,
                    maxDimensionPx = maxDimensionPx
                )
            }
        }
    }

    val backgroundColor = if (isDark) PreviewDarkBackground else PreviewLightBackground
    val containerModifier = if (showBackground) {
        modifier.background(backgroundColor)
    } else {
        modifier
    }

    Box(modifier = containerModifier) {
        val bitmap = displayBitmap?.takeUnless { it.isRecycled }
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = if (matchParentContainer) Modifier.matchParentSize() else Modifier.fillMaxWidth()
            )
        } else if (!matchParentContainer) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            ) {
                if (!driveImageId.isNullOrBlank()) {
                    CloudPlaceholderBadge()
                }
            }
        } else if (!driveImageId.isNullOrBlank() && !file.isFile) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.matchParentSize()
            ) {
                CloudPlaceholderBadge()
            }
        }
    }
}

@Composable
private fun CloudPlaceholderBadge() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(12.dp)
    ) {
        Icon(
            imageVector = Icons.Default.CloudDone,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "In Drive Originals",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
