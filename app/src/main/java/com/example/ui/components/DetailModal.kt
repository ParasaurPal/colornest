package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import com.example.data.Art
import com.example.data.CategoryTaxonomy
import com.example.data.DifficultyOptions
import com.example.ui.theme.BorderInput
import com.example.ui.theme.BorderWarm
import com.example.ui.theme.BulkBarBg
import com.example.ui.theme.CardWhite
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HeadingInk
import com.example.ui.theme.ImageWellBg
import com.example.ui.theme.MutedInk
import com.example.ui.theme.PalettePanelBg
import com.example.ui.theme.ParchmentBg
import com.example.ui.theme.Terracotta
import com.example.ui.theme.TerracottaOnSoft
import com.example.ui.theme.WarningBg
import java.io.File
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailModal(
    art: Art,
    aiBusy: String?,
    aiError: String?,
    onClose: () -> Unit,
    onSave: (Art) -> Unit,
    onDelete: () -> Unit,
    onCopyToGallery: () -> Unit,
    onSharePng: () -> Unit,
    onSharePsd: () -> Unit,
    onOpenPsd: () -> Unit,
    onShareCopyPsd: () -> Unit,
    onDownloadPng: () -> Unit,
    onDownloadPsd: () -> Unit,
    onPickUpdatedCopyImage: ((Art) -> Unit) -> Unit,
    onAiTag: (Art, (Art) -> Unit) -> Unit,
    onAiPalette: (Art, (Art) -> Unit) -> Unit
) {
    BackHandler(onBack = onClose)

    var draft by remember(art.id) { mutableStateOf(art) }
    LaunchedEffect(art.imagePath) {
        if (draft.imagePath != art.imagePath) {
            draft = draft.copy(imagePath = art.imagePath, sourceName = art.sourceName, hash = art.hash)
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = CardWhite,
        unfocusedContainerColor = CardWhite,
        focusedBorderColor = Terracotta,
        unfocusedBorderColor = BorderInput,
        focusedLabelColor = Terracotta,
        unfocusedLabelColor = MutedInk
    )

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = ParchmentBg,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 20.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PAGE DETAILS",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA36A55)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = art.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = HeadingInk
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("detail_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = MutedInk
                        )
                    }
                }

                HorizontalDivider(color = BorderWarm, modifier = Modifier.padding(vertical = 12.dp))

                // Artwork preview well
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(ImageWellBg)
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = File(draft.imagePath),
                        contentDescription = draft.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(Modifier.height(14.dp))

                // Title
                OutlinedTextField(
                    value = draft.title,
                    onValueChange = { draft = draft.copy(title = it) },
                    label = { Text("Title") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("detail_title_input")
                )

                Spacer(Modifier.height(10.dp))

                // Category dropdown
                var catExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = catExpanded,
                    onExpandedChange = { catExpanded = it }
                ) {
                    OutlinedTextField(
                        value = draft.category,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Category") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(catExpanded) },
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    DropdownMenu(
                        modifier = Modifier.exposedDropdownSize(),
                        expanded = catExpanded,
                        onDismissRequest = { catExpanded = false }
                    ) {
                        CategoryTaxonomy.categoryNames.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat) },
                                onClick = {
                                    draft = draft.copy(category = cat, subcategory = "", topic = "")
                                    catExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Subcategory dropdown
                val subcategories = CategoryTaxonomy.subcategoriesFor(draft.category)
                var subExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = subExpanded,
                    onExpandedChange = { subExpanded = it }
                ) {
                    OutlinedTextField(
                        value = draft.subcategory.ifEmpty { "Choose subcategory" },
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Subcategory") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(subExpanded) },
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    DropdownMenu(
                        modifier = Modifier.exposedDropdownSize(),
                        expanded = subExpanded,
                        onDismissRequest = { subExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("None") },
                            onClick = {
                                draft = draft.copy(subcategory = "", topic = "")
                                subExpanded = false
                            }
                        )
                        subcategories.forEach { sub ->
                            DropdownMenuItem(
                                text = { Text(sub) },
                                onClick = {
                                    draft = draft.copy(subcategory = sub)
                                    subExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Topic free-text with optional preset picker
                val topicOptions = CategoryTaxonomy.topicsFor(draft.category, draft.subcategory)
                var topicExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = topicExpanded && topicOptions.isNotEmpty(),
                    onExpandedChange = { if (topicOptions.isNotEmpty()) topicExpanded = it }
                ) {
                    OutlinedTextField(
                        value = draft.topic,
                        onValueChange = { draft = draft.copy(topic = it) },
                        label = { Text("Topic") },
                        placeholder = { Text("Choose or type a topic") },
                        trailingIcon = if (topicOptions.isNotEmpty()) {
                            { ExposedDropdownMenuDefaults.TrailingIcon(topicExpanded) }
                        } else null,
                        singleLine = true,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                    )
                    DropdownMenu(
                        modifier = Modifier.exposedDropdownSize(),
                        expanded = topicExpanded && topicOptions.isNotEmpty(),
                        onDismissRequest = { topicExpanded = false }
                    ) {
                        topicOptions.forEach { topic ->
                            DropdownMenuItem(
                                text = { Text(topic) },
                                onClick = {
                                    draft = draft.copy(topic = topic)
                                    topicExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Difficulty dropdown
                var diffExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = diffExpanded,
                    onExpandedChange = { diffExpanded = it }
                ) {
                    OutlinedTextField(
                        value = draft.difficulty,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Difficulty") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(diffExpanded) },
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    DropdownMenu(
                        modifier = Modifier.exposedDropdownSize(),
                        expanded = diffExpanded,
                        onDismissRequest = { diffExpanded = false }
                    ) {
                        DifficultyOptions.options.forEach { diff ->
                            DropdownMenuItem(
                                text = { Text(diff) },
                                onClick = {
                                    draft = draft.copy(difficulty = diff)
                                    diffExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // Notes
                OutlinedTextField(
                    value = draft.description,
                    onValueChange = { draft = draft.copy(description = it) },
                    label = { Text("Illustration Notes") },
                    minLines = 2,
                    maxLines = 4,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(12.dp))

                // Gemini Color Inspiration Panel
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PalettePanelBg,
                    border = BorderStroke(1.dp, BorderWarm),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = null,
                                tint = MutedInk,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Color inspiration",
                                style = MaterialTheme.typography.titleSmall,
                                color = HeadingInk,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onAiTag(draft) { draft = it } },
                                enabled = aiBusy == null,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, BorderWarm),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("detail_ai_tag_button")
                            ) {
                                if (aiBusy == "tag") {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = Terracotta,
                                        modifier = Modifier.size(14.dp)
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = TerracottaOnSoft,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (aiBusy == "tag") "Tagging…" else "Auto-tag",
                                    color = TerracottaOnSoft,
                                    fontSize = 11.5.sp
                                )
                            }

                            OutlinedButton(
                                onClick = { onAiPalette(draft) { draft = it } },
                                enabled = aiBusy == null,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, BorderWarm),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("detail_ai_palette_button")
                            ) {
                                if (aiBusy == "palette") {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        color = Terracotta,
                                        modifier = Modifier.size(14.dp)
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = TerracottaOnSoft,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (aiBusy == "palette") "Generating…" else "Suggest palette",
                                    color = TerracottaOnSoft,
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        if (!aiError.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                color = WarningBg,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = aiError,
                                    color = DangerRed,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(9.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        val palette = draft.palette
                        if (palette != null) {
                            Text(
                                text = palette.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                                color = HeadingInk
                            )
                            Text(
                                text = palette.mood,
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedInk
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                palette.colors.forEach { swatch ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(CircleShape)
                                                .background(parseColorSafe(swatch.hex))
                                                .border(2.dp, Color.White, CircleShape)
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = swatch.hex,
                                            fontSize = 8.sp,
                                            color = MutedInk,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = palette.tip,
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedInk
                            )
                        } else {
                            Text(
                                text = "Generate a simple five-color direction for this page.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedInk
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Primary action buttons
                if (art.copy) {
                    OutlinedButton(
                        onClick = {
                            onPickUpdatedCopyImage { updated -> draft = updated }
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderWarm),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Update Copy from Exported Image", fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { draft = draft.copy(isCompleted = !draft.isCompleted) },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (draft.isCompleted) BulkBarBg else BorderWarm),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (draft.isCompleted) BulkBarBg else CardWhite,
                            contentColor = HeadingInk
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("detail_complete_toggle")
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (draft.isCompleted) "In progress" else "Completed", fontSize = 12.sp)
                    }

                    OutlinedButton(
                        onClick = onCopyToGallery,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderWarm),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = CardWhite),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("detail_copy_gallery_button")
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Add copy", fontSize = 12.sp)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Button(
                    onClick = { onSave(draft) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("detail_save_button")
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_save_changes))
                }

                if (art.shareCount > 0) {
                    Spacer(Modifier.height(8.dp))
                    val last = art.lastSharedAt?.let {
                        " · Last shared ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))}"
                    }.orEmpty()
                    Text(
                        text = "Shared ${art.shareCount} time${if (art.shareCount == 1) "" else "s"}$last",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF6E796D)
                    )
                }

                HorizontalDivider(color = BorderWarm, modifier = Modifier.padding(vertical = 12.dp))

                // Export / Share / Delete actions
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(onClick = onShareCopyPsd) {
                        Icon(Icons.Default.Share, null, modifier = Modifier.size(15.dp), tint = TerracottaOnSoft)
                        Spacer(Modifier.width(4.dp))
                        Text("Share Copy (PSD)", color = TerracottaOnSoft, fontSize = 11.5.sp)
                    }
                    TextButton(onClick = onSharePsd) {
                        Icon(Icons.Default.Layers, null, modifier = Modifier.size(15.dp), tint = TerracottaOnSoft)
                        Spacer(Modifier.width(4.dp))
                        Text("Share PSD", color = TerracottaOnSoft, fontSize = 11.5.sp)
                    }
                    TextButton(
                        onClick = onOpenPsd,
                        modifier = Modifier.testTag("detail_open_psd_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(15.dp), tint = TerracottaOnSoft)
                        Spacer(Modifier.width(4.dp))
                        Text("Open PSD", color = TerracottaOnSoft, fontSize = 11.5.sp)
                    }
                    TextButton(onClick = onDownloadPsd) {
                        Icon(Icons.Default.Download, null, modifier = Modifier.size(15.dp), tint = TerracottaOnSoft)
                        Spacer(Modifier.width(4.dp))
                        Text("Save PSD", color = TerracottaOnSoft, fontSize = 11.5.sp)
                    }
                    TextButton(onClick = onSharePng) {
                        Icon(Icons.Default.Share, null, modifier = Modifier.size(15.dp), tint = TerracottaOnSoft)
                        Spacer(Modifier.width(4.dp))
                        Text("Share PNG", color = TerracottaOnSoft, fontSize = 11.5.sp)
                    }
                    TextButton(onClick = onDownloadPng) {
                        Icon(Icons.Default.Download, null, modifier = Modifier.size(15.dp), tint = TerracottaOnSoft)
                        Spacer(Modifier.width(4.dp))
                        Text("Save PNG", color = TerracottaOnSoft, fontSize = 11.5.sp)
                    }
                    TextButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("detail_delete_button")
                    ) {
                        Icon(Icons.Default.DeleteOutline, null, modifier = Modifier.size(15.dp), tint = DangerRed)
                        Spacer(Modifier.width(4.dp))
                        Text("Delete page", color = DangerRed, fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

private fun parseColorSafe(hex: String): Color {
    return runCatching {
        Color(android.graphics.Color.parseColor(hex))
    }.getOrDefault(Color.Gray)
}
