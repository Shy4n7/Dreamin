package com.shyan.dreamin.data.search

import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.service.OfficialArtworkService
import kotlin.math.abs

/**
 * The catalog often has one recording several times: on the film's album, as a single and on collections.
 * This keeps one of them. Two versions of a song, such as "Version 1" and "Version 2", stay apart.
 */
object SameSongs {
    private const val SAME_LENGTH_MS = 2_000L

    private val BRACKETS = Regex("""[(\[]([^()\[\]]*)[)\]]?""")
    private val FROM = Regex("""(?i)\bfrom\b""")
    private val AFTER_DASH = Regex("""(?i)\s+[-–|]\s+from\b.*$""")
    private val VERSION = Regex(
        """(?i)\b(versions?|ver|remix|mix|cover|unplugged|reprise|acoustic|lo-?fi|slowed|sad|happy|female|male|duet|solo|live|instrumental|karaoke|theme|bgm|part|pt|extended|edit|climax|\d+)\b"""
    )
    private const val SHORTEST_NAME = 5
    private val NOT_IN_A_WORD = Regex("""[^\p{L}\p{M}\p{N}]+""")
    private val NOT_IN_A_NAME = Regex("""[^\p{L}\p{M}\p{N}]""")

    /** What sets this version of a song apart, like "Version 2", or null for the plain song. */
    fun versionOf(title: String): String? = BRACKETS.findAll(title)
        .map { it.groupValues[1].trim() }
        .firstOrNull { !FROM.containsMatchIn(it) && VERSION.containsMatchIn(it) }

    /** Each song once, in the order of [songs]. Prefers a copy in [mine], then the film's own album. */
    fun merge(songs: List<Song>, mine: Set<String> = emptySet()): List<Song> {
        val kept = LinkedHashMap<String, MutableList<Song>>()
        val order = mutableListOf<Pair<String, Int>>()
        songs.distinctBy { it.id }.forEach { song ->
            val name = nameOf(song.title)
            val sameName = kept.getOrPut(name) { mutableListOf() }
            val at = sameName.indexOfFirst { isSame(it, song) }
            when {
                at < 0 -> { sameName += song; order += name to sameName.lastIndex }
                isBetter(song, sameName[at], mine) -> sameName[at] = song
            }
        }
        return order.map { (name, at) -> kept.getValue(name)[at] }
    }

    /** The copy of [song] in [songs] that [merge] would keep. */
    fun bestCopyOf(song: Song, songs: List<Song>, mine: Set<String> = emptySet()): Song = merge(listOf(song) + songs, mine).first()

    /** Puts the songs of the next page behind [songs], which stay as they are. */
    fun append(songs: List<Song>, next: List<Song>): List<Song> {
        val names = songs.groupBy { nameOf(it.title) }
        return songs + merge(next).filter { new -> names[nameOf(new.title)].orEmpty().none { it.id == new.id || isSame(it, new) } }
    }

    private fun nameOf(title: String): String {
        val plain = title.replace(AFTER_DASH, "").replace(BRACKETS, " ").ifBlank { title }
        return (plain + versionOf(title).orEmpty()).lowercase().replace(NOT_IN_A_NAME, "").ifEmpty { title }
    }

    /** For two songs with the same name. */
    private fun isSame(a: Song, b: Song): Boolean =
        (a.language.isBlank() || b.language.isBlank() || a.language == b.language) &&
            (a.duration == 0L || b.duration == 0L || abs(a.duration - b.duration) <= SAME_LENGTH_MS)

    private fun isBetter(song: Song, other: Song, mine: Set<String>): Boolean {
        val isMine = song.id in mine
        if (isMine != (other.id in mine)) return isMine
        val isOnMix = isOnCollection(song)
        if (isOnMix != isOnCollection(other)) return !isOnMix
        // Only a copy outside the film's own album says which film it is from.
        val saysFrom = FROM.containsMatchIn(song.title)
        if (saysFrom != FROM.containsMatchIn(other.title)) return !saysFrom
        return song.playCount > other.playCount
    }

    /** Whether [song] was found on a collection or as a single, and not on the album that it was made for. */
    fun isOnCollection(song: Song): Boolean =
        FROM.containsMatchIn(song.album) || OfficialArtworkService.COMPILATION_REGEX.containsMatchIn(song.album) || isNamedAfterArtist(song)

    /** "Anirudh Love Anthems" or "Celebrating Thalapathy Vijay", for a song by one of them. */
    private fun isNamedAfterArtist(song: Song): Boolean {
        val names = song.artist.lowercase().split(NOT_IN_A_WORD).filter { it.length >= SHORTEST_NAME }.toSet()
        val words = song.album.lowercase().split(NOT_IN_A_WORD).filter { it.isNotEmpty() }
        return words.size > 1 && words.any { it in names }
    }
}
