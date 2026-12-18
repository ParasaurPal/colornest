package com.colornest.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.colornest.app.data.model.DeleteOriginalsUiState
import java.util.Locale

@Composable
fun DeleteOriginalsDialog(
    state: DeleteOriginalsUiState,
    onToggleUploadUnsyncedFirst: (Boolean) -> Unit,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        DeleteOriginalsUiState.Idle -> Unit

        is DeleteOriginalsUiState.Confirming -> {
            val summary = state.summary
            val canUploadUnsynced = state.isDriveConnected && summary.unsyncedLocalOriginals > 0
            val uploadFirst = state.uploadUnsyncedFirst && canUploadUnsynced
            val targetCount = if (uploadFirst) summary.totalLocalOriginals else summary.uploadedLocalOriginals
            val targetBytes = if (uploadFirst) summary.totalBytes else summary.uploadedBytes

            AlertDialog(
                onDismissRequest = { if (!state.isProcessing) onDismiss() },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                icon = {
                    Icon(
                        imageVector = if (uploadFirst) Icons.Default.CloudDone else Icons.Default.DeleteSweep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text(
                        text = "Remove Originals from Phone?",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        when {
                            summary.totalLocalOriginals == 0 -> {
                                Text(
                                    text = "All of your original artwork files have already been removed from local phone storage (or none are stored locally right now).",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            !state.isDriveConnected && summary.uploadedLocalOriginals == 0 -> {
                                Text(
                                    text = "You have ${summary.unsyncedLocalOriginals} local original(s) (${formatOriginalByteCount(summary.unsyncedBytes)}) not yet uploaded to Google Drive. Connect Google Drive first so they are safely backed up in ColorNest/Originals before removing them from your phone.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            else -> {
                                val actionLine = if (uploadFirst && summary.unsyncedLocalOriginals > 0) {
                                    "Uploads ${summary.unsyncedLocalOriginals} unsynced original(s) to ColorNest/Originals with tag shortcuts, then removes $targetCount local PSD file(s) (${formatOriginalByteCount(targetBytes)}) from phone storage."
                                } else {
                                    "Removes $targetCount uploaded original PSD file(s) (${formatOriginalByteCount(targetBytes)}) from phone storage."
                                }
                                Text(
                                    text = "$actionLine Lightweight gallery previews, tags, palettes, and your full originals in Google Drive / ColorNest / Originals remain intact.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                if (canUploadUnsynced) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !state.isProcessing) {
                                                onToggleUploadUnsyncedFirst(!state.uploadUnsyncedFirst)
                                            }
                                    ) {
                                        Checkbox(
                                            checked = state.uploadUnsyncedFirst,
                                            onCheckedChange = if (!state.isProcessing) {
                                                { onToggleUploadUnsyncedFirst(it) }
                                            } else null,
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("upload_unsynced_before_delete_checkbox")
                                        )
                                        Text(
                                            text = "Upload ${summary.unsyncedLocalOriginals} unsynced original(s) to Drive/Originals first",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                } else if (!state.isDriveConnected && summary.unsyncedLocalOriginals > 0) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "${summary.unsyncedLocalOriginals} unsynced local original(s) will be kept safely on your phone until uploaded.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                if (state.isProcessing && state.progressMessage.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = state.progressMessage,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    if (targetCount > 0) {
                        Button(
                            onClick = onConfirmDelete,
                            enabled = !state.isProcessing,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("confirm_delete_originals_button")
                        ) {
                            if (state.isProcessing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onError
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Processing...")
                            } else {
                                Text("Remove $targetCount from Phone")
                            }
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !state.isProcessing,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(if (targetCount == 0) "Close" else "Cancel")
                    }
                },
                modifier = Modifier.testTag("delete_originals_dialog")
            )
        }

        is DeleteOriginalsUiState.Completed -> {
            val uploadPart = if (state.uploadedBeforeDeleteCount > 0) {
                "Uploaded ${state.uploadedBeforeDeleteCount} to Drive/Originals and removed "
            } else {
                "Removed "
            }
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                },
                title = {
                    Text(
                        text = "Phone Originals Cleaned Up",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "$uploadPart${state.deletedCount} ${if (state.deletedCount == 1) "original" else "originals"} from phone storage, freeing ${formatOriginalByteCount(state.freedBytes)}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Done")
                    }
                }
            )
        }

        is DeleteOriginalsUiState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text(
                        text = "Could Not Remove Originals",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Close")
                    }
                }
            )
        }
    }
}

private fun formatOriginalByteCount(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) {
        return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
