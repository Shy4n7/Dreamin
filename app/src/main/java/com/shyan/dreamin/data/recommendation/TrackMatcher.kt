package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.local.dao.ImportMatchDao
import com.shyan.dreamin.data.local.entity.ImportMatchEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.service.SpotifyImportedTrack
import com.shyan.dreamin.data.service.YouTubeTrackResolver
import com.shyan.dreamin.util.logIgnored
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** [song] can stand in for the Spotify track. [suggestion] is only close, so the person decides. */
data class TrackMatch(val song: Song? = null, val suggestion: Song? = null)

/**
 * Finds the songs of a Spotify playlist. [catalog] is asked first. It doesn't have every song in every
 * country, and then often lists covers instead, so what it misses is looked up in [secondSource].
 */
class TrackMatcher(
    private val matches: ImportMatchDao,
    private val catalog: suspend (query: String, language: String) -> List<Song>,
    private val secondSource: suspend (query: String) -> List<Song> = YouTubeTrackResolver::searchYouTubeMusic
) {

    suspend fun match(
        track: SpotifyImportedTrack,
        playlistLanguage: String,
        queryCache: ConcurrentHashMap<String, List<Song>> = ConcurrentHashMap()
    ): TrackMatch = withContext(Dispatchers.IO) {
        val language = LANGUAGE.find(track.title)?.value?.lowercase() ?: playlistLanguage.ifBlank { "tamil" }
        val wanted = RecordingMatch.wanted(track.title, track.artist, track.durationMs, language)
        val signature = IntelliMatchEngine.learnedMatchSignature(track.title, track.artist)
        remembered(signature, wanted)?.let { return@withContext TrackMatch(it) }

        val inCatalog = linkedMapOf<String, Song>()
        for (query in catalogQueries(wanted)) {
            queryCache.getOrPut(query) { catalog(query, language) }.forEach { inCatalog.putIfAbsent(it.id, it) }
            RecordingMatch.pick(wanted, inCatalog.values.toList())?.let {
                return@withContext TrackMatch(remember(signature, track, it, CATALOG_SCORE))
            }
        }

        val found = inSecondSource(wanted)
            ?: RecordingMatch.pick(wanted, inCatalog.values.toList(), anyLanguage = true, anyCut = true)
        if (found != null) return@withContext TrackMatch(remember(signature, track, found, SECOND_CHOICE_SCORE))
        val closest = IntelliMatchEngine.findBestMatch(wanted.title, track.artist, track.durationMs, inCatalog.values.toList(), language)
        TrackMatch(suggestion = closest?.song?.dressedAs(track))
    }

    private fun catalogQueries(wanted: WantedRecording): List<String> {
        val (base, full) = IntelliMatchEngine.decomposeTitle(wanted.title)
        val byFilm = if (wanted.film.isBlank()) base else "$base ${wanted.film}"
        return listOf("$base ${wanted.firstArtist}".trim(), byFilm, full).distinct()
    }

    private suspend fun inSecondSource(wanted: WantedRecording): Song? {
        val (base, _) = IntelliMatchEngine.decomposeTitle(wanted.title)
        val queries = listOf(
            "${wanted.title} ${wanted.firstArtist}".trim(),
            "$base ${wanted.artist}".trim(),
            // "Theanmearkku Paruva" is "Thenmerku Paruva" in most places.
            "${base.lowercase().replace("ea", "e").replace(DOUBLED, "$1")} ${wanted.film} ${wanted.firstArtist}".trim()
        ).distinctBy { it.lowercase() }
        for (query in queries) {
            // It now and then answers with an empty page and has the songs a moment later.
            val found = secondSource(query).ifEmpty { delay(EMPTY_ANSWER_WAIT_MS); secondSource(query) }
            RecordingMatch.pick(wanted, found, anyLanguage = true)?.let { return it }
        }
        return null
    }

    private suspend fun remembered(signature: String, wanted: WantedRecording): Song? = try {
        matches.getMatch(signature)?.takeIf {
            isStillThisTrack(it.songTitle, wanted.title) &&
                (it.confidenceScore == PICKED_BY_HAND || RecordingMatch.canStandIn(wanted, it.songTitle, it.duration))
        }?.let {
            Song(id = it.songId, title = it.songTitle, artist = it.songArtist, artworkUrl = it.artworkUrl, duration = it.duration)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.logIgnored("TrackMatcher")
        null
    }

    private fun isStillThisTrack(savedTitle: String, title: String): Boolean {
        val saved = IntelliMatchEngine.decomposeTitle(savedTitle).first.lowercase().replace(NOT_LETTERS, "")
        val wanted = IntelliMatchEngine.decomposeTitle(title).first.lowercase().replace(NOT_LETTERS, "")
        return IntelliMatchEngine.jaroWinkler(saved, wanted) >= 0.60 ||
            (saved.length >= 4 && wanted.contains(saved)) ||
            (wanted.length >= 4 && saved.contains(wanted))
    }

    private suspend fun remember(signature: String, track: SpotifyImportedTrack, song: Song, score: Int): Song {
        val dressed = song.dressedAs(track)
        try {
            matches.insertMatch(
                ImportMatchEntity(
                    spotifySignature = signature,
                    songId = dressed.id,
                    songTitle = dressed.title,
                    songArtist = dressed.artist,
                    artworkUrl = dressed.artworkUrl,
                    duration = dressed.duration,
                    confidenceScore = score
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.logIgnored("TrackMatcher")
        }
        return dressed
    }

    /** With the cover that Spotify shows for it. */
    private fun Song.dressedAs(track: SpotifyImportedTrack): Song =
        if (track.artworkUrl.isBlank()) this else copy(artworkUrl = track.artworkUrl)

    private val WantedRecording.firstArtist: String get() = artist.split(",", "&", "feat.", "ft.", "/", ";").first().trim()

    companion object {
        const val PICKED_BY_HAND = 2_000
        private const val CATALOG_SCORE = 1_900
        private const val SECOND_CHOICE_SCORE = 1_500
        private const val EMPTY_ANSWER_WAIT_MS = 300L
        private val DOUBLED = Regex("([a-z])\\1")
        private val NOT_LETTERS = Regex("[^a-z0-9]")
        private val LANGUAGE = Regex("(?i)\\b(tamil|telugu|hindi|malayalam|kannada|punjabi|english)\\b")
    }
}
