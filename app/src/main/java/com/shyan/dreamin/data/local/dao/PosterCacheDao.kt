package com.shyan.dreamin.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.shyan.dreamin.data.local.entity.PosterCacheEntity

@Dao
interface PosterCacheDao {

    /** The most recently resolved covers for the current matching algorithm, newest first. */
    @Query("SELECT * FROM poster_cache WHERE algoVersion = :algoVersion ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recent(algoVersion: Int, limit: Int): List<PosterCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entries: List<PosterCacheEntity>)

    /** Keeps only the newest [keep] rows of the current algorithm and drops everything older. */
    @Query(
        """
        DELETE FROM poster_cache
        WHERE algoVersion != :algoVersion
           OR cacheKey NOT IN (
               SELECT cacheKey FROM poster_cache
               WHERE algoVersion = :algoVersion
               ORDER BY updatedAt DESC
               LIMIT :keep
           )
        """
    )
    suspend fun trim(algoVersion: Int, keep: Int)
}
