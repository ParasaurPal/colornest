package com.colornest.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "illustrations")
data class IllustrationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val subject: String,        // e.g., Foxes, Floral Mandalas (displays most specific topic/subcategory)
    val difficulty: String,     // e.g., Easy, Medium, Intricate
    val theme: String,          // e.g., Nature, Adventure, Holiday
    val description: String,
    val localImagePath: String,
    val driveImageId: String?,  // Google Drive file ID for PNG in ColorNest (or ColorNest/Colored Copies)
    val pdfName: String,
    val isFavorite: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val isCopy: Boolean = false,
    val originalId: Long? = null,
    val category: String = "",
    val subcategory: String = "",
    val topic: String = "",
    val colorPaletteJson: String = "",
    val shareCount: Int = 0,
    val lastSharedAt: Long? = null,
    val cloudId: String? = null,
    val isCompleted: Boolean = false
)
