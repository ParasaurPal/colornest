package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtDao {
    @Query("SELECT * FROM artworks ORDER BY created DESC")
    fun observeAll(): Flow<List<ArtEntity>>

    @Query("SELECT * FROM artworks ORDER BY created DESC")
    suspend fun getAll(): List<ArtEntity>

    @Query("SELECT * FROM artworks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ArtEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(art: ArtEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(arts: List<ArtEntity>)

    @Query("DELETE FROM artworks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM artworks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}
