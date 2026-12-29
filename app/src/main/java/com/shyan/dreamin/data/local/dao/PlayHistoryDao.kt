package com.shyan.dreamin.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.shyan.dreamin.data.local.entity.PlayHistoryEntity
import kotlinx.coroutines.flow.Flow

/** Lightweight result type for queries that don't return all PlayHistoryEntity fields. */
data class SongSummary(
    @ColumnInfo(name = "songId") val songId: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "artworkUrl") val artworkUrl: String
)

/** How often a song was played. */
data class PlayCount(val songId: String, val plays: Int)

@Dao
interface PlayHistoryDao {

    @Insert
    suspend fun insert(entry: PlayHistoryEntity): Long

    @Query("SELECT * FROM play_history ORDER BY playedAt, id")
    fun getAll(): Flow<List<PlayHistoryEntity>>

    @Query("UPDATE play_history SET artworkUrl = :artworkUrl WHERE songId = :songId")
    suspend fun updateArtwork(songId: String, artworkUrl: String)

    /** The last play of each song, so one song on repeat doesn't push out all the others. */
    @Query(
        "SELECT * FROM play_history WHERE id IN (SELECT id FROM (SELECT id, MAX(playedAt) FROM play_history GROUP BY songId)) " +
            "ORDER BY playedAt DESC LIMIT :limit"
    )
    fun getRecent(limit: Int = 20): Flow<List<PlayHistoryEntity>>

    @Query("""
        SELECT songId, title, artist, artworkUrl
        FROM play_history
        GROUP BY songId
        ORDER BY COUNT(*) DESC
        LIMIT :limit
    """)
    fun getMostPlayed(limit: Int = 20): Flow<List<SongSummary>>

    @Query("SELECT songId, COUNT(*) AS plays FROM play_history GROUP BY songId")
    suspend fun countPlays(): List<PlayCount>

    @Query("SELECT COUNT(*) FROM play_history WHERE playedAt >= :since")
    fun countSinceFlow(since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM play_history WHERE playedAt >= :since")
    suspend fun countSince(since: Long): Int

    @Query("SELECT SUM(durationMs) FROM play_history WHERE playedAt >= :since")
    suspend fun totalDurationMsSince(since: Long): Long?

    @Query("""
        SELECT songId, title, artist, artworkUrl
        FROM play_history
        WHERE playedAt >= :since
        GROUP BY songId
        ORDER BY COUNT(*) DESC
        LIMIT 1
    """)
    suspend fun topSongSince(since: Long): SongSummary?

    @Query("""
        SELECT artist
        FROM play_history
        WHERE playedAt >= :since
        GROUP BY artist
        ORDER BY COUNT(*) DESC
        LIMIT 1
    """)
    suspend fun topArtistSince(since: Long): String?
}
