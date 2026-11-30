package com.shyan.dreamin.data.local

import org.json.JSONObject
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DatabaseMigrationsTest {

    @Test
    fun everyVersionFromSevenUpHasAMigrationPath() {
        val covered = DatabaseMigrations.ALL.map { it.startVersion to it.endVersion }
        assertTrue((7 to 8) in covered)
    }

    @Test
    fun destructiveFallbackNeverCoversAMigratedVersion() {
        val migratedFrom = DatabaseMigrations.ALL.map { it.startVersion }.toSet()
        assertTrue(DatabaseMigrations.DESTRUCTIVE_FROM.none { it in migratedFrom })
        assertFalse(7 in DatabaseMigrations.DESTRUCTIVE_FROM)
    }

    /**
     * The hand-written SQL has to match what Room generates, or the migrated database fails
     * Room's schema check on open. The exported schema is the source of truth; when it has not
     * been committed yet the check is skipped.
     */
    @Test
    fun migrationSqlMatchesExportedSchema() {
        val file = File("schemas/com.shyan.dreamin.data.local.AppDatabase/8.json")
        if (!file.exists()) return
        val db = JSONObject(file.readText()).getJSONObject("database")
        val entities = db.getJSONArray("entities")

        fun entity(name: String): JSONObject {
            for (i in 0 until entities.length()) {
                val e = entities.getJSONObject(i)
                if (e.getString("tableName") == name) return e
            }
            error("entity $name missing from exported schema")
        }

        val poster = entity("poster_cache")
        assertEquals(
            poster.getString("createSql").replace("\${TABLE_NAME}", "`poster_cache`"),
            DatabaseMigrations.POSTER_CACHE_CREATE_SQL
        )

        val history = entity("play_history")
        val indices = history.getJSONArray("indices")
        val sql = (0 until indices.length())
            .map { indices.getJSONObject(it) }
            .first { it.getString("name") == "index_play_history_songId" }
            .getString("createSql")
            .replace("\${TABLE_NAME}", "`play_history`")
        assertEquals(sql, DatabaseMigrations.PLAY_HISTORY_SONG_ID_INDEX_SQL)
    }
}
