package com.colornest.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import com.colornest.app.data.model.DeleteCopiesUiState
import java.util.Locale

@Composable
fun DeleteCopiesDialog(
    state: DeleteCopiesUiState,
    onToggleOnlySynced: (Boolean) -> Unit,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    when (state) {
        DeleteCopiesUiState.Idle -> Unit

        is DeleteCopiesUiState.Confirming -> {
            val summary = state.summary
            val targetCount = summary.targetCount(state.onlySyncedToDrive)
            val targetBytes = summary.targetBytes(state.onlySyncedToDrive)

            AlertDialog(
                onDismissRequest = { if (!state.isDeleting) onDismiss() },
                containerColor = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(24.dp),
                icon = {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                },
                title = {
                    Text(
                        text = "Delete Copies from Phone?",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (summary.totalCopies == 0) {
                            Text(
                                text = "There are no User Gallery copies stored on your phone right now.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = "Removes $targetCount ${if (targetCount == 1) "copy" else "copies"} (${formatCopyByteCount(targetBytes)}) from local phone storage. Blank originals stay untouched, and any copies already synced to Google Drive remain in your Drive.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (summary.syncedCopies in 1 until summary.totalCopies) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !state.isDeleting) {
                                            onToggleOnlySynced(!state.onlySyncedToDrive)
                                        }
                                ) {
                                    Checkbox(
                                        checked = state.onlySyncedToDrive,
                                        onCheckedChange = if (!state.isDeleting) {
                                            { onToggleOnlySynced(it) }
                                        } else null,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("only_synced_copies_checkbox")
                                    )
                                    Text(
                                        text = "Only delete copies already synced to Drive (${summary.syncedCopies})",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    if (summary.totalCopies > 0) {
                        Button(
                            onClick = onConfirmDelete,
                            enabled = targetCount > 0 && !state.isDeleting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("confirm_delete_copies_button")
                        ) {
                            if (state.isDeleting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onError
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Deleting...")
                            } else {
                                Text("Delete $targetCount ${if (targetCount == 1) "Copy" else "Copies"}")
                            }
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !state.isDeleting,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text(if (summary.totalCopies == 0) "Close" else "Cancel")
                    }
                },
                modifier = Modifier.testTag("delete_copies_dialog")
            )
        }

        is DeleteCopiesUiState.Completed -> {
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
                        text = "Copies Removed from Phone",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "Deleted ${state.deletedCount} ${if (state.deletedCount == 1) "copy" else "copies"} from your phone and freed ${formatCopyByteCount(state.freedBytes)}.",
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

        is DeleteCopiesUiState.Error -> {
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
                        text = "Could Not Delete Copies",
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

private fun formatCopyByteCount(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) {
        return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    }
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
