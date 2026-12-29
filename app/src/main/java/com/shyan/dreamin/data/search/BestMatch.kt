package com.shyan.dreamin.data.search

import com.shyan.dreamin.data.model.AlbumItem
import com.shyan.dreamin.data.model.BestResult
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.recommendation.IntelliMatchEngine
import com.shyan.dreamin.data.service.OfficialArtworkService
import kotlin.math.abs

/**
 * Decides whether one movie or song is what a search was surely for, so it can be shown on its own.
 * Most searches are a name typed a little wrong, so spelling counts by sound. Without a sure answer
 * there is none, and the page is a plain list.
 */
object BestMatch {
    /** A song that few people play is not what most people mean, unless it is one of their own. */
    private const val MIN_PLAYS = 250_000L
    /** One word is the name of many songs, so it takes a well known one. */
    private const val MIN_PLAYS_ONE_WORD = 1_000_000L
    /** A song played this much is meant even when a film in the person's own language has its name. */
    private const val A_HIT = 30_000_000L
    /** How alike two spellings are that sound the same, from 0 to 1. */
    private const val SAME_WORD = 0.93
    private const val CLOSE_SPELLING = 0.95
    /** With this many sounds in a row alike, two spellings are one name, as "kaakka kaakka" and "Kaakha Kaakha". */
    private const val LONG_NAME = 7
    /** A longer title that starts with the search beats the exact one only when it is played this much more. */
    private const val MUCH_MORE = 20
    private const val SMALLEST_FILM = 3

    private val AFTER_NAME = Regex("""\s*[(\[].*$|\s*[-–—:|]\s+.*$""")
    private val ASIDE = Regex("(?i)background score|bgm|instrumental|karaoke|dialogue|remix|lofi|cover|unplugged")
    private val SEARCH_WORDS = Regex("(?i)\\s+(songs?|movie|film|album)$")
    private val ARTICLE = Regex("(?i)^the\\s+")
    private val FILM_NAME = Regex("""(?i)\(\s*from\s+["'“”‘](.+?)["'“”’]\s*\)""")
    private val FROM = Regex("(?i)\\(\\s*from\\b")
    private val PLAIN = Regex("[^\\p{L}\\p{N}]")

    private class Name(text: String) {
        private val core = text.replace(ARTICLE, "")
        val plain = core.lowercase().replace(PLAIN, "")
        private val sound = IntelliMatchEngine.normalizePhonetics(core).replace("ae", "e")
        private val roughSound = LatinNames.soundsOf(core)
        val words = core.trim().split(' ').filter { it.isNotBlank() }

        fun matches(other: Name) = isSameAs(other) || isCloseTo(other)

        fun isSameAs(other: Name) = plain == other.plain ||
            (roughSound.length >= LONG_NAME && roughSound == other.roughSound) ||
            (sound.length >= 4 && sound == other.sound && IntelliMatchEngine.jaroWinkler(plain, other.plain) >= SAME_WORD)

        private fun isCloseTo(other: Name) =
            sound.length >= 8 && other.sound.length >= 8 && IntelliMatchEngine.jaroWinkler(sound, other.sound) >= CLOSE_SPELLING

        fun startsWith(other: Name) = other.words.size >= 2 && other.sound.length >= 5 && words.size > other.words.size &&
            Name(words.take(other.words.size).joinToString(" ")).isSameAs(other)
    }

    /** The name without what is in brackets or after a dash. */
    private fun nameOf(title: String) = Name(title.replace(AFTER_NAME, "").ifBlank { title })

    /**
     * [songs] and [albums] are what was found for [query]. [languages] are the ones this person listens to,
     * the most played first, and [mine] the ids of songs that they already have or play.
     */
    fun of(query: String, songs: List<Song>, albums: List<AlbumItem>, languages: List<String> = emptyList(), mine: Set<String> = emptySet()): BestResult? {
        val short = query.trim().replace(SEARCH_WORDS, "")
        val asked = Name(short)
        if (asked.plain.isEmpty() || (asked.plain.length == 1 && !asked.plain[0].isDigit())) return null

        fun rank(language: String) = languages.indexOf(language).let { if (it < 0) languages.size else it }

        val films = albums.filter { a ->
            a.songCount >= SMALLEST_FILM && a.language != "instrumental" && !ASIDE.containsMatchIn(a.title) &&
                !isMix(a, songs) && nameOf(a.title).matches(asked)
        }
        fun playsOf(a: AlbumItem) = songs.filter { it.album == a.title && !FROM.containsMatchIn(it.title) }.maxOfOrNull { it.playCount } ?: 0L
        // The film in the person's own language, else one whose songs were found too, else the only one there is.
        val film = films.firstOrNull { rank(it.language) == 0 && languages.isNotEmpty() }
            ?: films.filter { playsOf(it) > 0 }.minByOrNull { rank(it.language) }
            ?: films.minByOrNull { rank(it.language) }?.takeIf { f ->
                asked.plain.length > 4 && films.all { sameYears(it, f) } &&
                    // Someone who hears Tamil may mean the Tamil song of that name.
                    songs.none { rank(it.language) < rank(f.language) && nameOf(it.title).isSameAs(asked) }
            }
        val filmPlays = songs.filter { s -> s.language == film?.language && nameOf(s.album).matches(asked) && !FROM.containsMatchIn(s.title) }.maxOfOrNull { it.playCount } ?: 0L

        val playsNeeded = if (asked.words.size == 1) MIN_PLAYS_ONE_WORD else MIN_PLAYS
        val known = songs.filter {
            (it.playCount >= playsNeeded || it.id in mine) && it.language != "instrumental" && !ASIDE.containsMatchIn(it.title)
        }
        val exact = known.filter { nameOf(it.title).matches(asked) }.best(::rank)
        val longer = known.filter { nameOf(it.title).startsWith(asked) }.best(::rank)
        val song = if (exact != null && (longer == null || longer.playCount < exact.playCount * MUCH_MORE)) exact else longer

        val isWordAdded = short.length != query.trim().length
        return when {
            film == null -> song?.takeUnless { isWordAdded }?.let { BestResult.Track(it) }
            isWordAdded && filmPlays == 0L -> null
            // "raja rani" is the Tamil film for someone who hears Tamil, not a Bengali song that some people play.
            song != null && song === exact && rank(film.language) < rank(song.language) && song.playCount < A_HIT -> BestResult.Movie(film)
            // The very name of a film beats a song whose name is only close to it.
            song != null && song === exact && !nameOf(song.title).isSameAs(asked) && nameOf(film.title).isSameAs(asked) -> BestResult.Movie(film)
            song == null || song === longer || song.playCount <= filmPlays || (song.language == film.language && nameOf(song.album).isSameAs(asked)) -> BestResult.Movie(film)
            else -> BestResult.Track(song)
        }
    }

    /**
     * The film that [song] is from. [albums] are what else was found, and [albumId] is the album that the song
     * was found on. Null for a single, and for a song from a collection whose film was not found.
     */
    fun filmOf(song: Song, albums: List<AlbumItem>, albumId: String?): AlbumItem? {
        val named = FILM_NAME.find("${song.title} ${song.album}")?.groupValues?.get(1)?.let(::nameOf)
        if (named != null) return albums.firstOrNull {
            it.songCount >= SMALLEST_FILM && it.language == song.language && !ASIDE.containsMatchIn(it.title) && nameOf(it.title).isSameAs(named)
        }
        val isSingle = song.album.isBlank() || song.album.equals(song.title, ignoreCase = true) || song.album.contains("single", ignoreCase = true)
        if (albumId == null || isSingle || SameSongs.isOnCollection(song)) return null
        return AlbumItem(id = albumId, title = song.album, artworkUrl = song.artworkUrl, language = song.language)
    }

    private fun sameYears(a: AlbumItem, b: AlbumItem): Boolean {
        val first = a.year.toIntOrNull() ?: return false
        val second = b.year.toIntOrNull() ?: return false
        return abs(first - second) <= 2
    }

    /** The most played, unless one in the person's own language is played nearly as much. */
    private fun List<Song>.best(rank: (String) -> Int): Song? {
        val top = maxByOrNull { it.playCount } ?: return null
        return filter { it.playCount * 10 >= top.playCount }.minWithOrNull(compareBy<Song> { rank(it.language) }.thenByDescending { it.playCount })
    }

    /** True for a collection of songs from many films, which is not what a title stands for. */
    private fun isMix(album: AlbumItem, songs: List<Song>): Boolean {
        if (OfficialArtworkService.COMPILATION_REGEX.containsMatchIn(album.title)) return true
        val own = songs.filter { it.album == album.title }
        return if (own.isEmpty()) album.artist.equals("Various Artists", true) else own.count { FROM.containsMatchIn(it.title) } * 2 > own.size
    }
}
