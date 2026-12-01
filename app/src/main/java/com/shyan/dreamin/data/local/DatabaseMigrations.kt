package com.shyan.dreamin.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Schema migrations for [AppDatabase]. Every version bump needs one here: without it Room now
 * stops with an error instead of silently deleting playlists, favourites and history.
 *
 * The SQL must match what Room generates for the entities exactly (see app/schemas), which
 * DatabaseMigrationsTest checks against the exported schema on every CI run.
 */
object DatabaseMigrations {

    const val POSTER_CACHE_CREATE_SQL =
        "CREATE TABLE IF NOT EXISTS `poster_cache` (`cacheKey` TEXT NOT NULL, `posterUrl` TEXT NOT NULL, " +
            "`algoVersion` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`cacheKey`))"

    const val PLAY_HISTORY_SONG_ID_INDEX_SQL =
        "CREATE INDEX IF NOT EXISTS `index_play_history_songId` ON `play_history` (`songId`)"

    /** 7 to 8: persisted cover cache, and an index for the per-song history queries. */
    val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(POSTER_CACHE_CREATE_SQL)
            db.execSQL(PLAY_HISTORY_SONG_ID_INDEX_SQL)
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_7_8)

    /**
     * Versions older than any migration above. Phones still on one of these are rebuilt from
     * scratch, as before; every later version migrates and keeps its data.
     */
    val DESTRUCTIVE_FROM: IntArray = intArrayOf(1, 2, 3, 4, 5, 6)
}
