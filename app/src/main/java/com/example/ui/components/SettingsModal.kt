package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.Art
import com.example.data.DuplicateGroup
import com.example.data.PaletteStyles
import com.example.ui.theme.BorderInput
import com.example.ui.theme.BorderWarm
import com.example.ui.theme.BulkBarBg
import com.example.ui.theme.CardWhite
import com.example.ui.theme.CloudNoteBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.HeadingInk
import com.example.ui.theme.MutedInk
import com.example.ui.theme.ParchmentBg
import com.example.ui.theme.SageGreen
import com.example.ui.theme.Terracotta
import com.example.ui.theme.TerracottaOnSoft
import com.example.ui.theme.WarningBg

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsModal(
    arts: List<Art>,
    duplicateGroups: List<DuplicateGroup>,
    paletteStyle: String,
    aiError: String?,
    isBusy: Boolean,
    onClose: () -> Unit,
    onImportFromFiles: () -> Unit,
    onProcessAllTransparent: () -> Unit,
    onExportBackup: () -> Unit,
    onShareBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onResolveDuplicate: (DuplicateGroup) -> Unit,
    onPaletteStyleChange: (String) -> Unit,
    onSingleAiAction: (Art, Boolean) -> Unit,
    onBatchAiTag: (Set<String>, () -> Unit) -> Unit
) {
    BackHandler(onBack = onClose)

    var selectedAiArt by remember(arts) { mutableStateOf<Art?>(arts.firstOrNull()) }
    var batchSelectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = CardWhite,
        unfocusedContainerColor = CardWhite,
        focusedBorderColor = Terracotta,
        unfocusedBorderColor = BorderInput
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_eyebrow),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA36A55)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = HeadingInk
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("settings_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = MutedInk
                        )
                    }
                }

                HorizontalDivider(color = BorderWarm, modifier = Modifier.padding(vertical = 12.dp))

                // 1. Transparent PNG conversion
                SectionHeader(Icons.Outlined.Image, "Transparent PNG format", arts.size.toString())
                Text(
                    text = "All newly imported pages are saved as transparent PNGs with white paper backgrounds removed. Run this tool to convert every existing page in your library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedInk,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                Button(
                    onClick = onProcessAllTransparent,
                    enabled = arts.isNotEmpty() && !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_transparent_png_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Process all as transparent PNG")
                }

                HorizontalDivider(color = BorderWarm, modifier = Modifier.padding(vertical = 16.dp))

                // 2. Export backup
                SectionHeader(Icons.Default.Upload, "Export your library")
                Text(
                    text = "Save or share a JSON backup containing your transparent PNG artwork and organization details.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedInk,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onExportBackup,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_export_backup_button")
                    ) {
                        Icon(Icons.Default.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save backup", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onShareBackup,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderWarm),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = CardWhite),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("settings_share_backup_button")
                    ) {
                        Icon(Icons.Default.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share backup", fontSize = 12.sp)
                    }
                }

                HorizontalDivider(color = BorderWarm, modifier = Modifier.padding(vertical = 16.dp))

                // 3. Restore backup
                SectionHeader(Icons.Default.Download, "Restore a backup")
                Text(
                    text = "Restore a previously exported ColorNest JSON backup from your device or Google Drive.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedInk,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                OutlinedButton(
                    onClick = onRestoreBackup,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderWarm),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = CardWhite),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_restore_backup_button")
                ) {
                    Icon(Icons.Default.Upload, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Choose backup file")
                }

                HorizontalDivider(color = BorderWarm, modifier = Modifier.padding(vertical = 16.dp))

                // 4. Duplicate pages
                SectionHeader(Icons.Default.ContentCopy, "Duplicate pages", duplicateGroups.size.toString())
                Text(
                    text = "Finds exact file matches and visually similar artwork using perceptual image fingerprints. Originals and User Gallery copies are scanned separately.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedInk,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                if (duplicateGroups.isEmpty()) {
                    Text(
                        text = "No exact or visually similar duplicates found.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedInk
                    )
                } else {
                    duplicateGroups.forEach { group ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${group.items.size} similar: “${group.items.first().title}” · ${if (group.isExactOnly) "exact match" else "visual match"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = HeadingInk,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            TextButton(onClick = { onResolveDuplicate(group) }) {
                                Text("Keep first", color = TerracottaOnSoft, fontSize = 11.5.sp)
                            }
                        }
                    }
                }

                HorizontalDivider(color = BorderWarm, modifier = Modifier.padding(vertical = 16.dp))

                // 5. Gemini artwork tools
                SectionHeader(Icons.Default.AutoAwesome, "Gemini artwork tools")
                Text(
                    text = "Analyze one page, generate a color palette, or select multiple pages for sequential batch auto-tagging.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedInk,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )

                var artPickerExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = artPickerExpanded && arts.isNotEmpty(),
                    onExpandedChange = { if (arts.isNotEmpty()) artPickerExpanded = it }
                ) {
                    OutlinedTextField(
                        value = selectedAiArt?.title ?: "No pages imported yet",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Choose a page") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(artPickerExpanded) },
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    DropdownMenu(
                        modifier = Modifier.exposedDropdownSize(),
                        expanded = artPickerExpanded && arts.isNotEmpty(),
                        onDismissRequest = { artPickerExpanded = false }
                    ) {
                        arts.forEach { a ->
                            DropdownMenuItem(
                                text = { Text(a.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    selectedAiArt = a
                                    artPickerExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                var styleExpanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = styleExpanded,
                    onExpandedChange = { styleExpanded = it }
                ) {
                    OutlinedTextField(
                        value = paletteStyle,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Palette style") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(styleExpanded) },
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    DropdownMenu(
                        modifier = Modifier.exposedDropdownSize(),
                        expanded = styleExpanded,
                        onDismissRequest = { styleExpanded = false }
                    ) {
                        PaletteStyles.options.forEach { style ->
                            DropdownMenuItem(
                                text = { Text(style) },
                                onClick = {
                                    onPaletteStyleChange(style)
                                    styleExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { selectedAiArt?.let { onSingleAiAction(it, false) } },
                        enabled = selectedAiArt != null && !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderWarm),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = CardWhite),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Auto-tag page", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { selectedAiArt?.let { onSingleAiAction(it, true) } },
                        enabled = selectedAiArt != null && !isBusy,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderWarm),
                        colors = ButtonDefaults.outlinedButtonColors(containerColor = CardWhite),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Generate palette", fontSize = 12.sp)
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Batch scan pages",
                        style = MaterialTheme.typography.titleSmall,
                        color = HeadingInk
                    )
                    Row {
                        TextButton(
                            onClick = { batchSelectedIds = arts.map { it.id }.toSet() },
                            enabled = arts.isNotEmpty() && !isBusy
                        ) {
                            Text("All (${arts.size})", color = TerracottaOnSoft, fontSize = 11.5.sp)
                        }
                        TextButton(
                            onClick = { batchSelectedIds = emptySet() },
                            enabled = batchSelectedIds.isNotEmpty() && !isBusy
                        ) {
                            Text("Clear", color = MutedInk, fontSize = 11.5.sp)
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .border(1.dp, BorderWarm, RoundedCornerShape(10.dp))
                        .background(CardWhite, RoundedCornerShape(10.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(6.dp)
                ) {
                    if (arts.isEmpty()) {
                        Text(
                            text = "Import artwork to start scanning.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedInk,
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                        arts.forEach { a ->
                            val checked = a.id in batchSelectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !isBusy) {
                                        batchSelectedIds = if (checked) batchSelectedIds - a.id else batchSelectedIds + a.id
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    enabled = !isBusy,
                                    onCheckedChange = { isChecked ->
                                        batchSelectedIds = if (isChecked) batchSelectedIds + a.id else batchSelectedIds - a.id
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = Terracotta)
                                )
                                Text(
                                    text = a.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HeadingInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onBatchAiTag(batchSelectedIds) { batchSelectedIds = emptySet() } },
                    enabled = batchSelectedIds.isNotEmpty() && !isBusy,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Terracotta),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("settings_batch_ai_button")
                ) {
                    Icon(Icons.Default.AutoAwesome, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (batchSelectedIds.isNotEmpty()) {
                            "Batch auto-tag (${batchSelectedIds.size})"
                        } else "Batch auto-tag selected pages"
                    )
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

                Spacer(Modifier.height(16.dp))

                // 6. Google Drive & Cloud Files via Android Document Picker
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CloudNoteBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Cloud, null, tint = SageGreen, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Google Drive & cloud files",
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                color = Color(0xFF4C5E50)
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Browse and import PDFs or images directly from Google Drive using Android's system file picker—no extra account setup required. You can also save or restore ColorNest JSON backups directly to any Drive folder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF5E6E5F)
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                onClose()
                                onImportFromFiles()
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, SageGreen.copy(alpha = 0.5f)),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Default.FolderOpen, null, tint = SageGreen, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Browse Drive & device files", color = Color(0xFF3E5241), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: ImageVector,
    title: String,
    badge: String? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = HeadingInk,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
            color = HeadingInk,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Surface(
                color = BulkBarBg,
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelMedium,
                    color = HeadingInk,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}
