package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.model.Song
import java.text.Normalizer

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

    /**
     * The candidate that can stand in for [song] when its own ID gives no stream, or null when none
     * is clearly the same recording. Stricter than [pick], because the result plays under the
     * name of [song]: a remix, another language's version or a very different length is refused.
     */
    fun pickSameRecording(song: Song, candidates: List<Song>): Song? {
        val wantedLanguage = languageTag(song.title) ?: song.language.lowercase().trim()
        val possible = candidates.filter { candidate ->
            val tag = languageTag(candidate.title)
            val isSameLanguage = when {
                tag != null -> tag == wantedLanguage
                languageTag(song.title) != null -> candidate.language.lowercase().trim() == wantedLanguage
                else -> true
            }
            val gapMs = lengthGapMs(song, candidate)
            isSameLanguage && versionWords(candidate.title) == versionWords(song.title) &&
                (gapMs == null || gapMs <= SAME_RECORDING_GAP_MS) &&
                isSameTitle(song.title, candidate.title, isSameLength = gapMs != null && gapMs <= SAME_LENGTH_GAP_MS)
        }
        pick(song.title, song.artist, possible, song.duration, wantedLanguage.ifBlank { ORIGINAL_LANGUAGE })
            ?.let { return it }
        // Film songs are credited to the composer in one catalog and the singer in another. The same
        // title at practically the same length is still the same song.
        return possible.firstOrNull { candidate ->
            lengthGapMs(song, candidate).let { it != null && it <= SAME_LENGTH_GAP_MS }
        }
    }

    /**
     * The candidate that is the recording [title] by [artist], or null. Stricter than
     * [pickSameRecording]: an artist has to be the same too, because titles of well-known songs are
     * full of covers and karaoke versions of the same length.
     */
    fun pickRecording(title: String, artist: String, durationMs: Long, candidates: List<Song>): Song? {
        val wanted = Song(id = "", title = withoutRemaster(title), artist = artist, duration = durationMs)
        val artists = artistKeys(artist)
        val byArtist = candidates.filter { candidate ->
            val credited = artistKeys(candidate.artist)
            // A name in Tamil or another script leaves no key, and then the length has to be the same.
            if (artists.isEmpty() || credited.isEmpty()) lengthGapMs(wanted, candidate).let { it != null && it <= SAME_LENGTH_GAP_MS }
            else artists.any { a -> credited.any { b -> a == b || IntelliMatchEngine.jaroWinkler(a, b) >= SAME_ARTIST_SIMILARITY } }
        }
        val picked = pickSameRecording(wanted, byArtist.map { it.copy(title = withoutRemaster(it.title)) }) ?: return null
        return candidates.first { it.id == picked.id }
    }

    /** False when one of the titles is a remix, a cover, a live take or the like and the other isn't. */
    fun isSameVersion(a: String, b: String): Boolean = versionWords(a) == versionWords(b)

    /** A remaster is the same recording, and its year is not part of the title. */
    fun withoutRemaster(title: String): String = REMASTER.replace(title, "").trim().ifBlank { title }

    private fun artistKeys(artist: String): Set<String> = Normalizer.normalize(artist.lowercase(), Normalizer.Form.NFD)
        .replace(ACCENTS, "")
        .split(",", "&", "feat.", "ft.", "/", ";", " x ", " and ", "•")
        .map { it.replace(NOT_LETTERS, "") }
        .filter { it.length >= 2 && it != "unknownartist" }
        .toSet()

    /**
     * Whether two titles name the same song, allowing for spelling ("Kuthu", "Koothu") and a subtitle
     * after a dash. [pick] alone is looser: a shared artist can carry a quite different title. A title
     * that only starts the same counts when the songs are also the same length.
     */
    private fun isSameTitle(a: String, b: String, isSameLength: Boolean): Boolean {
        if (a.filter { it.isDigit() } != b.filter { it.isDigit() }) return false
        val keysA = titleKeys(a)
        val keysB = titleKeys(b)
        // A title in Tamil or another script can't be compared with one in English letters.
        if (keysA.isEmpty() || keysB.isEmpty()) return isSameLength
        return keysA.any { x ->
            keysB.any { y ->
                x == y || IntelliMatchEngine.jaroWinkler(x, y) >= SAME_TITLE_SIMILARITY ||
                    (isSameLength && (x.startsWith(y) || y.startsWith(x)))
            }
        }
    }

    private fun titleKeys(title: String): Set<String> {
        val (base, full) = IntelliMatchEngine.decomposeTitle(title)
        return setOf(base, full).map { IntelliMatchEngine.normalizePhonetics(it) }.filter { it.isNotBlank() }.toSet()
    }

    private const val SAME_TITLE_SIMILARITY = 0.92
    private const val SAME_RECORDING_GAP_MS = 35_000L
    private const val SAME_LENGTH_GAP_MS = 3_000L
    private const val SAME_ARTIST_SIMILARITY = 0.92
    private val NOT_LETTERS = Regex("[^a-z0-9]")
    private val ACCENTS = Regex("\\p{Mn}+")
    private val REMASTER = Regex("""(?i)\s*(?:[-–(\[]\s*)(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+\d{4})?(?:\s+version)?\s*[)\]]?\s*$""")

    private val LANGUAGE_TAG = Regex(
        """(?i)[(\[\-]\s*(tamil|telugu|hindi|malayalam|kannada|punjabi|bengali|marathi|bhojpuri|english)\b"""
    )
    private val VERSION_WORDS = Regex(
        """(?i)\b(remix|slowed|reverb|lofi|lo-fi|8d|sped up|karaoke|instrumental|cover|unplugged|reprise|live|mashup|acoustic|nightcore|hardstyle|bass boosted|tribute|originally performed|in the style of|made famous by)\b"""
    )

    private fun languageTag(title: String): String? = LANGUAGE_TAG.find(title)?.groupValues?.get(1)?.lowercase()

    private fun versionWords(title: String): Set<String> =
        VERSION_WORDS.findAll(title).map { it.value.lowercase().replace("-", "") }.toSet()

    /** How far apart two songs are in length, or null when either length is unknown. */
    private fun lengthGapMs(a: Song, b: Song): Long? =
        if (a.duration > 0L && b.duration > 0L) kotlin.math.abs(a.duration - b.duration) else null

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
