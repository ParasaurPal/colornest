package com.colornest.app.data.model

import com.colornest.app.data.local.IllustrationEntity

enum class DuplicateMatchType(val label: String) {
    EXACT("Exact Duplicate"),
    VISUAL("Visual Match")
}

data class DuplicateEntry(
    val illustration: IllustrationEntity,
    val fileSizeBytes: Long,
    val matchType: DuplicateMatchType,
    val isRecommendedKeep: Boolean
)

data class DuplicateGroup(
    val groupId: String,
    val matchType: DuplicateMatchType,
    val entries: List<DuplicateEntry>
)

sealed interface DuplicateScanUiState {
    data object Idle : DuplicateScanUiState
    data class Scanning(val scannedCount: Int, val totalCount: Int) : DuplicateScanUiState
    data class Results(
        val totalScanned: Int,
        val groups: List<DuplicateGroup>,
        val selectedDeleteIds: Set<Long>,
        val isDeleting: Boolean = false
    ) : DuplicateScanUiState
    data class Completed(val deletedCount: Int, val freedBytes: Long) : DuplicateScanUiState
    data class Error(val message: String) : DuplicateScanUiState
}
