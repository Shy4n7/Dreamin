package com.shyan.dreamin.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * How long a play in the history was heard. [startedAt] is the same as the play's own time, which tells
 * a play that was saved with its real start from an older one that only has the time it was written.
 */
@Entity(tableName = "play_details")
data class PlayDetailEntity(@PrimaryKey val historyId: Long, val startedAt: Long, val heardMs: Long)

/** The colour of a cover, so a night can be drawn without loading all its covers again. */
@Entity(tableName = "cover_colors")
data class CoverColorEntity(@PrimaryKey val artworkUrl: String, val color: Int)

@Dao
interface PlayDetailsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveDetail(detail: PlayDetailEntity)

    @Query("SELECT * FROM play_details")
    fun details(): Flow<List<PlayDetailEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveColor(color: CoverColorEntity)

    @Query("SELECT * FROM cover_colors")
    fun colors(): Flow<List<CoverColorEntity>>
}

/**
 * What Rewind knows on top of the play history. It has a file of its own because the main database
 * starts over when an older build of the app opens a newer version of it, and this must never cost
 * anyone their playlists, favourites or history.
 */
@Database(entities = [PlayDetailEntity::class, CoverColorEntity::class], version = 1, exportSchema = true)
abstract class PlayDetailsDatabase : RoomDatabase() {
    abstract fun dao(): PlayDetailsDao

    companion object {
        @Volatile
        private var instance: PlayDetailsDatabase? = null

        fun getInstance(context: Context): PlayDetailsDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, PlayDetailsDatabase::class.java, "dreamin_play_details")
                .build().also { instance = it }
        }
    }
}
