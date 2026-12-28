package com.shyan.dreamin.data.local

import com.shyan.dreamin.data.model.SAVED_SIGNS

/**
 * Takes the signs out of credits that versions up to 1.5 saved as "A, &, B". Runs each time the database
 * opens, before anything reads it, and writes nothing once they are gone.
 */
object SavedArtists {
    private val COLUMNS = listOf(
        "favorites" to "artist",
        "playlist_songs" to "artist",
        "downloaded_songs" to "artist",
        "play_history" to "artist",
        "import_matches" to "songArtist"
    )

    val CLEAN_UP_SQL: List<String> = COLUMNS.flatMap { (table, column) ->
        SAVED_SIGNS.map { sign ->
            "UPDATE $table SET $column = REPLACE($column, '$sign', ', ') WHERE instr($column, '$sign') > 0"
        }
    }
}
