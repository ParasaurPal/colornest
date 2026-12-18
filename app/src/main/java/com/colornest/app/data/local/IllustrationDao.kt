package com.colornest.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface IllustrationDao {
    @Query("SELECT * FROM illustrations ORDER BY timestamp DESC")
    fun getAllIllustrations(): Flow<List<IllustrationEntity>>

    @Query("SELECT * FROM illustrations WHERE isFavorite = 1 ORDER BY timestamp DESC")
    fun getFavoriteIllustrations(): Flow<List<IllustrationEntity>>

    @Query("SELECT * FROM illustrations WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): IllustrationEntity?

    @Query("SELECT * FROM illustrations WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getByCloudId(cloudId: String): IllustrationEntity?

    @Query("SELECT * FROM illustrations WHERE originalId = :originalId ORDER BY timestamp DESC")
    fun getCopiesForOriginal(originalId: Long): Flow<List<IllustrationEntity>>

    @Query("SELECT COUNT(*) FROM illustrations WHERE originalId = :originalId")
    suspend fun countCopiesForOriginal(originalId: Long): Int

    @Query(
        "SELECT * FROM illustrations WHERE title LIKE '%' || :query || '%' " +
            "OR subject LIKE '%' || :query || '%' " +
            "OR category LIKE '%' || :query || '%' " +
            "OR subcategory LIKE '%' || :query || '%' " +
            "OR topic LIKE '%' || :query || '%' " +
            "OR theme LIKE '%' || :query || '%' " +
            "OR description LIKE '%' || :query || '%' " +
            "ORDER BY timestamp DESC"
    )
    fun searchIllustrations(query: String): Flow<List<IllustrationEntity>>

    @Query("SELECT * FROM illustrations WHERE subject = :subject ORDER BY timestamp DESC")
    fun getIllustrationsBySubject(subject: String): Flow<List<IllustrationEntity>>

    @Query("SELECT * FROM illustrations WHERE difficulty = :difficulty ORDER BY timestamp DESC")
    fun getIllustrationsByDifficulty(difficulty: String): Flow<List<IllustrationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(illustration: IllustrationEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(illustrations: List<IllustrationEntity>)

    @Update
    suspend fun update(illustration: IllustrationEntity)

    @Query(
        "UPDATE illustrations SET title = :title, category = :category, subcategory = :subcategory, " +
            "topic = :topic, subject = :subject, difficulty = :difficulty, theme = :theme, " +
            "description = :description WHERE id = :id"
    )
    suspend fun updateClassification(
        id: Long,
        title: String,
        category: String,
        subcategory: String,
        topic: String,
        subject: String,
        difficulty: String,
        theme: String,
        description: String
    )

    @Query(
        "UPDATE illustrations SET category = :category, subcategory = :subcategory, " +
            "topic = :topic, subject = :subject WHERE id IN (:ids)"
    )
    suspend fun updateBatchClassification(
        ids: List<Long>,
        category: String,
        subcategory: String,
        topic: String,
        subject: String
    ): Int

    @Query("UPDATE illustrations SET driveImageId = :driveImageId WHERE id = :id")
    suspend fun updateDriveImageId(id: Long, driveImageId: String)

    @Query("UPDATE illustrations SET colorPaletteJson = :colorPaletteJson WHERE id = :id")
    suspend fun updateColorPalette(id: Long, colorPaletteJson: String)

    @Query("UPDATE illustrations SET shareCount = :shareCount, lastSharedAt = :lastSharedAt, category = :category WHERE id = :id")
    suspend fun recordShare(id: Long, shareCount: Int, lastSharedAt: Long, category: String)

    @Query("UPDATE illustrations SET localImagePath = :localImagePath, timestamp = :timestamp, driveImageId = :driveImageId WHERE id = :id")
    suspend fun updateImageAndTimestamp(
        id: Long,
        localImagePath: String,
        timestamp: Long,
        driveImageId: String?
    )

    @Query("SELECT * FROM illustrations ORDER BY timestamp DESC")
    suspend fun getAllSnapshot(): List<IllustrationEntity>

    @Query("UPDATE illustrations SET localImagePath = :localImagePath WHERE id = :id")
    suspend fun updateLocalImagePath(id: Long, localImagePath: String)

    @Query("UPDATE illustrations SET originalId = :newOriginalId WHERE originalId = :oldOriginalId")
    suspend fun reassignOriginalId(oldOriginalId: Long, newOriginalId: Long)

    @Delete
    suspend fun delete(illustration: IllustrationEntity)

    @Query("DELETE FROM illustrations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM illustrations")
    suspend fun deleteAll()
}
