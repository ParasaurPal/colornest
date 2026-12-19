package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val entityJson = Json { ignoreUnknownKeys = true }

@Entity(tableName = "artworks")
data class ArtEntity(
    @PrimaryKey val id: String,
    val title: String,
    val imagePath: String,
    val mime: String,
    val sourceName: String,
    val category: String,
    val subcategory: String,
    val topic: String,
    val difficulty: String,
    val theme: String,
    val description: String,
    val favorite: Boolean,
    val isCompleted: Boolean,
    val copy: Boolean,
    val originalId: String?,
    val shareCount: Int,
    val lastSharedAt: Long?,
    val created: Long,
    val hash: String,
    val paletteJson: String?,
    val aiSuggestedTagsJson: String?
)

fun ArtEntity.toDomain(): Art = Art(
    id = id,
    title = title,
    imagePath = imagePath,
    mime = mime,
    sourceName = sourceName,
    category = category,
    subcategory = subcategory,
    topic = topic,
    difficulty = difficulty,
    theme = theme,
    description = description,
    favorite = favorite,
    isCompleted = isCompleted,
    copy = copy,
    originalId = originalId,
    shareCount = shareCount,
    lastSharedAt = lastSharedAt,
    created = created,
    hash = hash,
    palette = paletteJson?.let {
        runCatching { entityJson.decodeFromString<PaletteData>(it) }.getOrNull()
    },
    aiSuggestedTags = aiSuggestedTagsJson?.let {
        runCatching { entityJson.decodeFromString<AiTags>(it) }.getOrNull()
    }
)

fun Art.toEntity(): ArtEntity = ArtEntity(
    id = id,
    title = title,
    imagePath = imagePath,
    mime = mime,
    sourceName = sourceName,
    category = category,
    subcategory = subcategory,
    topic = topic,
    difficulty = difficulty,
    theme = theme,
    description = description,
    favorite = favorite,
    isCompleted = isCompleted,
    copy = copy,
    originalId = originalId,
    shareCount = shareCount,
    lastSharedAt = lastSharedAt,
    created = created,
    hash = hash,
    paletteJson = palette?.let { entityJson.encodeToString(it) },
    aiSuggestedTagsJson = aiSuggestedTags?.let { entityJson.encodeToString(it) }
)
