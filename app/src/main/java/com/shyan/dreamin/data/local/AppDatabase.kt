package com.shyan.dreamin.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.shyan.dreamin.data.local.dao.DownloadDao
import com.shyan.dreamin.data.local.dao.FavoriteDao
import com.shyan.dreamin.data.local.dao.PlayHistoryDao
import com.shyan.dreamin.data.local.dao.PlaylistDao
import com.shyan.dreamin.data.local.entity.DownloadedSongEntity
import com.shyan.dreamin.data.local.entity.FavoriteEntity
import com.shyan.dreamin.data.local.entity.PlayHistoryEntity
import com.shyan.dreamin.data.local.entity.PlaylistEntity
import com.shyan.dreamin.data.local.dao.ImportMatchDao
import com.shyan.dreamin.data.local.entity.ImportMatchEntity
import com.shyan.dreamin.data.local.entity.PlaylistSongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import androidx.sqlite.db.SupportSQLiteDatabase

import com.shyan.dreamin.data.local.dao.RecognizedSongDao
import com.shyan.dreamin.data.local.entity.RecognizedSongEntity
import com.shyan.dreamin.data.local.dao.PosterCacheDao
import com.shyan.dreamin.data.local.entity.PosterCacheEntity

@Database(
    entities = [
        PlayHistoryEntity::class,
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        DownloadedSongEntity::class,
        ImportMatchEntity::class,
        RecognizedSongEntity::class,
        PosterCacheEntity::class
    ],
    version = 8,
    // Exported to app/schemas so migrations can be checked against the real schema.
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun playHistoryDao(): PlayHistoryDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun downloadDao(): DownloadDao
    abstract fun importMatchDao(): ImportMatchDao
    abstract fun recognizedSongDao(): RecognizedSongDao
    abstract fun posterCacheDao(): PosterCacheDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext).also { instance = it }
            }

        private fun buildDatabase(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "dreamin_db")
                // Real migrations keep user data across schema changes. Only phones still on a
                // version older than the first migration (or going back to an older build) start
                // over, which is what happened on every upgrade before.
                .addMigrations(*DatabaseMigrations.ALL)
                .fallbackToDestructiveMigrationFrom(*DatabaseMigrations.DESTRUCTIVE_FROM)
                .fallbackToDestructiveMigrationOnDowngrade()
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        try {
                            db.execSQL("PRAGMA synchronous = NORMAL;")
                            db.query("PRAGMA temp_store = MEMORY;").close()
                            db.query("PRAGMA cache_size = -4000;").close()
                            db.query("PRAGMA mmap_size = 268435456;").close() // 256MB kernel mmap
                        } catch (e: Exception) {
                            android.util.Log.w("AppDatabase", "Failed to apply PRAGMA optimization: ${e.message}")
                        }
                        try {
                            SavedArtists.CLEAN_UP_SQL.forEach(db::execSQL)
                        } catch (e: Exception) {
                            android.util.Log.w("AppDatabase", "Failed to clean up artist names: ${e.message}")
                        }
                    }
                })
                .build()

        private val dbScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /**
         * Warm up the database connection on a background thread so the first
         * Room query doesn't pay the connection-open cost on the main thread.
         */
        fun warmUp(context: Context) {
            dbScope.launch {
                try {
                    getInstance(context).openHelper.readableDatabase
                } catch (e: Exception) {
                    android.util.Log.w("AppDatabase", "DB warmup error: ${e.message}")
                }
            }
        }
    }
}
