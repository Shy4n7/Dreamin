package com.shyan.dreamin.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.shyan.dreamin.data.local.entity.FavoriteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE songId = :songId")
    suspend fun delete(songId: String)

    /** Removes the song and any favorite saved for the same title and artist under another id. */
    @Query("DELETE FROM favorites WHERE songId = :songId OR (LOWER(title) = LOWER(:title) AND LOWER(artist) = LOWER(:artist) AND :title != '')")
    suspend fun deleteMatching(songId: String, title: String, artist: String)

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    suspend fun getAll(): List<FavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :songId)")
    fun isFavorite(songId: String): Flow<Boolean>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :songId OR (LOWER(title) = LOWER(:title) AND LOWER(artist) = LOWER(:artist) AND :title != ''))")
    fun isFavorite(songId: String, title: String, artist: String): Flow<Boolean>

    @Query("UPDATE favorites SET artworkUrl = :artworkUrl WHERE songId = :songId")
    suspend fun updateArtwork(songId: String, artworkUrl: String)
}
