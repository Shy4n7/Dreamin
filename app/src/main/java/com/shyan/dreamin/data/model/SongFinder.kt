package com.shyan.dreamin.data.model

/** Finds songs in a list by what their title and artist say. */
class SongFinder(private val songs: List<Song>) {

    // Shown titles are cleaned up with several patterns, so that is done once for a list and not for every letter.
    private val texts: List<String> by lazy { songs.map { "${it.displayTitle} ${it.title} ${it.artist}".lowercase() } }

    /** The songs that have every word of [query] somewhere in their title or artist, in the order of the list. */
    fun find(query: String): List<Song> {
        val words = wordsOf(query)
        if (words.isEmpty()) return songs
        return songs.filterIndexed { i, _ -> words.all { it in texts[i] } }
    }

    companion object {
        /** The words that a song has to have to be found with [query]. */
        fun wordsOf(query: String): List<String> = query.lowercase().split(' ', ',').filter { it.isNotBlank() }
    }
}
