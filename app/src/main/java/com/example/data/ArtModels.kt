package com.example.data

import kotlinx.serialization.Serializable

@Serializable
data class PaletteColor(
    val name: String,
    val hex: String,
    val role: String
)

@Serializable
data class PaletteData(
    val name: String,
    val mood: String,
    val tip: String,
    val style: String? = null,
    val colors: List<PaletteColor> = emptyList()
)

@Serializable
data class AiTags(
    val title: String,
    val category: String,
    val subcategory: String,
    val topic: String,
    val difficulty: String,
    val theme: String,
    val description: String
)

@Serializable
data class TagCorrection(
    val beforeCategory: String,
    val beforeSubcategory: String,
    val beforeTopic: String,
    val beforeDifficulty: String,
    val afterCategory: String,
    val afterSubcategory: String,
    val afterTopic: String,
    val afterDifficulty: String,
    val updatedAt: Long = System.currentTimeMillis()
)

data class Art(
    val id: String,
    val title: String,
    val imagePath: String,
    val mime: String = "image/png",
    val sourceName: String,
    val category: String,
    val subcategory: String,
    val topic: String,
    val difficulty: String,
    val theme: String,
    val description: String,
    val favorite: Boolean = false,
    val isCompleted: Boolean = false,
    val copy: Boolean = false,
    val originalId: String? = null,
    val shareCount: Int = 0,
    val lastSharedAt: Long? = null,
    val created: Long = System.currentTimeMillis(),
    val hash: String,
    val palette: PaletteData? = null,
    val aiSuggestedTags: AiTags? = null
)

@Serializable
data class BackupPayload(
    val version: Int = 4,
    val storageFormat: String = "transparent-png",
    val exportedAt: String,
    val artworks: List<BackupArtwork>
)

@Serializable
data class BackupArtwork(
    val id: String,
    val title: String,
    val mime: String = "image/png",
    val sourceName: String = "",
    val category: String = "Abstract, Artistic & Experimental",
    val subcategory: String = "",
    val topic: String = "",
    val difficulty: String = "Medium",
    val theme: String = "Creative",
    val description: String = "Imported coloring page.",
    val favorite: Boolean = false,
    val isCompleted: Boolean = false,
    val completed: Boolean? = null,
    val copy: Boolean = false,
    val originalId: String? = null,
    val shareCount: Int = 0,
    val lastSharedAt: Long? = null,
    val created: Long = System.currentTimeMillis(),
    val hash: String = "",
    val palette: PaletteData? = null,
    val aiSuggestedTags: AiTags? = null,
    val imageData: String? = null
)

data class DuplicateGroup(
    val items: List<Art>,
    val isExactOnly: Boolean
)

enum class LibraryFilter(val label: String) {
    ALL("All"),
    USER_GALLERY("User Gallery"),
    ORIGINALS("Originals"),
    FAVORITES("Favorites"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    EASY("Easy"),
    MEDIUM("Medium"),
    INTRICATE("Intricate")
}

enum class SortOption(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    A_TO_Z("A–Z"),
    Z_TO_A("Z–A")
}

object PaletteStyles {
    val options = listOf(
        "Auto Match",
        "Cozy Pastel",
        "Vibrant Pop",
        "Earthy Natural",
        "Moody Jewel",
        "Warm Sunset"
    )
}

object DifficultyOptions {
    val options = listOf("Easy", "Medium", "Intricate")
}
