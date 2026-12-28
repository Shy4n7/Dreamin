package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.local.dao.ImportMatchDao
import com.shyan.dreamin.data.local.entity.ImportMatchEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.recommendation.IntelliMatchEngine.MatchConfidence
import com.shyan.dreamin.data.service.SpotifyImportedTrack
import com.shyan.dreamin.data.service.YouTubeTrackResolver
import com.shyan.dreamin.util.logIgnored
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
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
        val signature = IntelliMatchEngine.learnedMatchSignature(track.title, track.artist)
        remembered(signature, track)?.let { return@withContext TrackMatch(it) }

        val language = LANGUAGE.find(track.title)?.value?.lowercase() ?: playlistLanguage.ifBlank { "tamil" }
        val candidates = inCatalog(track, language, queryCache)
        val best = IntelliMatchEngine.findBestMatch(track.title, track.artist, track.durationMs, candidates, language)
        val isLikely = best != null && best.confidence != MatchConfidence.LOW
        val isRightVersion = best != null && CatalogMatch.isSameVersion(track.title, best.song.title)
        if (best != null && isLikely && isRightVersion && hasSameLength(track, best.song)) {
            return@withContext TrackMatch(remember(signature, track, best.song, best.score))
        }

        val recording = inSecondSource(track)
        when {
            recording != null -> TrackMatch(remember(signature, track, recording, SECOND_SOURCE_SCORE))
            // Film songs come in longer and shorter cuts, so another length alone is no reason to leave it out.
            best != null && isLikely && isRightVersion -> TrackMatch(remember(signature, track, best.song, best.score))
            best != null -> TrackMatch(suggestion = best.song.dressedAs(track))
            else -> TrackMatch()
        }
    }

    private suspend fun inCatalog(track: SpotifyImportedTrack, language: String, queryCache: ConcurrentHashMap<String, List<Song>>): List<Song> {
        val (base, full) = IntelliMatchEngine.decomposeTitle(track.title)
        val queries = listOfNotNull("$base ${track.firstArtist}".trim(), base, full.takeIf { it.length > base.length }).distinct()
        for (query in queries) {
            val found = queryCache.getOrPut(query) { catalog(query, language) }
            if (found.isNotEmpty()) return found.distinctBy { it.id }
        }
        return emptyList()
    }

    private suspend fun inSecondSource(track: SpotifyImportedTrack): Song? {
        val (base, _) = IntelliMatchEngine.decomposeTitle(track.title)
        val title = CatalogMatch.withoutRemaster(track.title)
        for (query in listOf("$title ${track.firstArtist}".trim(), "$base ${track.artist}".trim()).distinct()) {
            // It now and then answers with an empty page and has the songs a moment later.
            val found = secondSource(query).ifEmpty { delay(EMPTY_ANSWER_WAIT_MS); secondSource(query) }
            CatalogMatch.pickRecording(track.title, track.artist, track.durationMs, found)?.let { return it }
        }
        return null
    }

    private suspend fun remembered(signature: String, track: SpotifyImportedTrack): Song? = try {
        matches.getMatch(signature)?.takeIf { isStillThisTrack(it.songTitle, track.title) }?.let {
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

    private fun hasSameLength(track: SpotifyImportedTrack, song: Song): Boolean =
        track.durationMs <= 0L || song.duration <= 0L || abs(track.durationMs - song.duration) <= SAME_CUT_MS

    private val SpotifyImportedTrack.firstArtist: String get() = artist.split(",", "&", "feat.", "ft.", "/", ";").first().trim()

    private companion object {
        const val SAME_CUT_MS = 35_000L
        const val SECOND_SOURCE_SCORE = 1_500
        const val EMPTY_ANSWER_WAIT_MS = 300L
        val NOT_LETTERS = Regex("[^a-z0-9]")
        val LANGUAGE = Regex("(?i)\\b(tamil|telugu|hindi|malayalam|kannada|punjabi|english)\\b")
    }
}
