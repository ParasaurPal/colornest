package com.colornest.app.data.model

data class DeleteCopiesSummary(
    val totalCopies: Int,
    val syncedCopies: Int,
    val totalBytes: Long,
    val syncedBytes: Long
) {
    fun targetCount(onlySyncedToDrive: Boolean): Int =
        if (onlySyncedToDrive) syncedCopies else totalCopies

    fun targetBytes(onlySyncedToDrive: Boolean): Long =
        if (onlySyncedToDrive) syncedBytes else totalBytes
}

data class DeleteCopiesResult(
    val deletedCount: Int,
    val freedBytes: Long
)

sealed interface DeleteCopiesUiState {
    data object Idle : DeleteCopiesUiState
    data class Confirming(
        val summary: DeleteCopiesSummary,
        val onlySyncedToDrive: Boolean = false,
        val isDeleting: Boolean = false
    ) : DeleteCopiesUiState
    data class Completed(
        val deletedCount: Int,
        val freedBytes: Long
    ) : DeleteCopiesUiState
    data class Error(val message: String) : DeleteCopiesUiState
}

data class DeleteOriginalsSummary(
    val totalLocalOriginals: Int,
    val uploadedLocalOriginals: Int,
    val unsyncedLocalOriginals: Int,
    val uploadedBytes: Long,
    val unsyncedBytes: Long
) {
    val totalBytes: Long get() = uploadedBytes + unsyncedBytes
}

data class DeleteOriginalsResult(
    val deletedCount: Int,
    val uploadedBeforeDeleteCount: Int,
    val freedBytes: Long
)

sealed interface DeleteOriginalsUiState {
    data object Idle : DeleteOriginalsUiState
    data class Confirming(
        val summary: DeleteOriginalsSummary,
        val uploadUnsyncedFirst: Boolean = false,
        val isDriveConnected: Boolean = false,
        val isProcessing: Boolean = false,
        val progressMessage: String = ""
    ) : DeleteOriginalsUiState
    data class Completed(
        val deletedCount: Int,
        val uploadedBeforeDeleteCount: Int,
        val freedBytes: Long
    ) : DeleteOriginalsUiState
    data class Error(val message: String) : DeleteOriginalsUiState
}

data class DriveOrganizeResult(
    val movedCount: Int,
    val uploadedCount: Int,
    val shortcutsSyncedCount: Int
)
