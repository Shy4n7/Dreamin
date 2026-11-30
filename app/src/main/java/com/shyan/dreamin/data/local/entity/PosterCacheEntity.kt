package com.shyan.dreamin.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One resolved official cover, saved so it survives app restarts instead of being looked up
 * again over the network. [cacheKey] is one of the keys OfficialArtworkService uses (song id,
 * full title and artist, or the normalised title and artist).
 *
 * Column order matters: it must match DatabaseMigrations.POSTER_CACHE_CREATE_SQL.
 */
@Entity(tableName = "poster_cache")
data class PosterCacheEntity(
    @PrimaryKey val cacheKey: String,
    val posterUrl: String,
    /** Rows written by an older matching algorithm are ignored and trimmed. */
    val algoVersion: Int,
    val updatedAt: Long
)
