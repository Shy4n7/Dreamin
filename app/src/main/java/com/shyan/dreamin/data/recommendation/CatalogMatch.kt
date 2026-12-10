package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.model.Song

/**
 * Decides whether a catalog search result is really the song we looked for.
 *
 * Radio tracks from YouTube and Apple chart entries are turned into JioSaavn songs by
 * searching for "title artist". The top search hit is often a different song that only
 * shares a word, so a hit is used only when its title and artist line up with the target.
 */
object CatalogMatch {

    /**
     * Pass as the target language when the caller wants the original song rather than a version in
     * a given language: it is not a real language, so every language-tagged dubbed version ranks lower.
     */
    const val ORIGINAL_LANGUAGE = "original"

    /**
     * The candidate that best matches [title] by [artist], or null when none is close enough.
     * A candidate counts when the match engine rates it MEDIUM or HIGH confidence.
     */
    fun pick(
        title: String,
        artist: String,
        candidates: List<Song>,
        durationMs: Long = 0L,
        targetLanguage: String = "tamil"
    ): Song? {
        if (title.isBlank() || candidates.isEmpty()) return null
        val best = IntelliMatchEngine.findBestMatch(title, artist, durationMs, candidates, targetLanguage)
            ?: return null
        return if (best.confidence == IntelliMatchEngine.MatchConfidence.LOW) null else best.song
    }

    // Words an album title adds around the movie name, normalized the same way as the names.
    private val ALBUM_EXTRA_WORDS: Set<String> by lazy {
        listOf(
            "original", "motion", "picture", "soundtrack", "ost", "music", "from", "the", "movie",
            "songs", "album", "ep", "deluxe", "edition", "version", "tamil", "telugu", "hindi",
            "malayalam", "kannada", "punjabi", "english"
        ).map { IntelliMatchEngine.normalizePhonetics(it) }.toSet()
    }

    /** Lowercase words of [name], each normalized the same way the match engine compares names. */
    private fun words(name: String): List<String> =
        name.lowercase().split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
            .map { IntelliMatchEngine.normalizePhonetics(it) }
            .filter { it.isNotBlank() }

    /**
     * Whether an album is the soundtrack of a movie, compared word by word. After dropping words like
     * "Original Motion Picture Soundtrack" or a language name, the album must be exactly the movie
     * name. The old substring check let "Ko" or "Vikram" match "Kolamaavu Kokila" or "Vikram Vedha".
     */
    fun movieNameMatches(albumName: String, movieName: String): Boolean {
        val movie = words(movieName)
        if (movie.isEmpty()) return false
        val album = words(albumName)
        if (album == movie) return true
        val movieCore = movie.filter { it !in ALBUM_EXTRA_WORDS }
        if (movieCore.isEmpty()) return false
        return album.filter { it !in ALBUM_EXTRA_WORDS } == movieCore
    }
}
