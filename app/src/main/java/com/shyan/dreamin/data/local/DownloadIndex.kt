package com.shyan.dreamin.data.local

import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.recommendation.CatalogMatch
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Finds the download that belongs to a song. The catalog lists many songs more than once (the single,
 * the film album, a playlist copy), each under its own id, so the id alone misses downloads.
 *
 * [songs] carry their original title and language. A song in [unsure] is one whose version isn't known
 * yet, so it only counts for its own id. [asked] remembers the songs that were looked up and goes on to
 * the next index, so that an id alone is enough to find the download later.
 */
class DownloadIndex(
    songs: List<Song>,
    unsure: Set<String> = emptySet(),
    val asked: MutableMap<String, Song> = ConcurrentHashMap()
) {

    private val ids = songs.mapTo(HashSet()) { it.id }
    private val comparable = songs.filter { it.duration > 0L && it.id !in unsure }
    private val answers = ConcurrentHashMap<String, String>()

    fun contains(song: Song): Boolean = idFor(song) != null

    /** The id under which [song] is downloaded, or null when it isn't. */
    fun idFor(song: Song): String? = when {
        song.id in ids -> song.id
        song.id.isBlank() || song.duration <= 0L || comparable.isEmpty() -> null
        else -> answers.getOrPut(song.id) {
            asked[song.id] = song
            sameSong(song)?.id.orEmpty()
        }.ifEmpty { null }
    }

    /** The id under which a song that was looked up before is downloaded, or [songId] itself. */
    fun resolvedId(songId: String): String = if (songId in ids) songId else asked[songId]?.let(::idFor) ?: songId

    /**
     * Stricter than a search for a replacement: a wrong song from the phone would play without a word.
     * Title and version have to match, the length within seconds, and one artist has to be the same.
     */
    private fun sameSong(song: Song): Song? {
        val close = comparable.filter {
            abs(it.duration - song.duration) <= MAX_LENGTH_GAP_MS && !hasOtherLanguage(it, song) && sharesArtist(it, song)
        }
        return if (close.isEmpty()) null else CatalogMatch.pickSameRecording(song, close)
    }

    private fun hasOtherLanguage(a: Song, b: Song): Boolean =
        a.language.isNotBlank() && b.language.isNotBlank() && !a.language.trim().equals(b.language.trim(), ignoreCase = true)

    private fun sharesArtist(a: Song, b: Song): Boolean {
        val names = artists(a.artist)
        return artists(b.artist).any { it in names }
    }

    private fun artists(credit: String): Set<String> =
        credit.lowercase().split(ARTIST_SEPARATOR).map { name -> name.filter { it.isLetterOrDigit() } }
            .filterTo(HashSet()) { it.length >= 2 }

    companion object {
        val EMPTY = DownloadIndex(emptyList())
        private const val MAX_LENGTH_GAP_MS = 3_000L
        private val ARTIST_SEPARATOR = Regex("""\s*(?:,|&|/|;|\bfeat\.?|\bft\.?|\band\b)\s*""")
    }
}
