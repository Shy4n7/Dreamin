package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.local.dao.ImportMatchDao
import com.shyan.dreamin.data.local.entity.ImportMatchEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.service.SpotifyImportedTrack
import com.shyan.dreamin.data.service.TooManyQuestionsException
import com.shyan.dreamin.data.service.YouTubeTrackResolver
import com.shyan.dreamin.util.logIgnored
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    private val secondSource: suspend (query: String) -> List<Song> = YouTubeTrackResolver::findSongs,
    private val shortRestMs: Long = 12_000L
) {
    /** Until then the second source is left alone, because it turned a question away. */
    @Volatile private var restsUntil = 0L

    /** True while the second source answers nothing because it was asked for too many songs in a row. */
    val needsRest: Boolean get() = restsUntil - System.currentTimeMillis() > shortRestMs

    private val secondSourceGate = Semaphore(SECOND_SOURCE_AT_ONCE)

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

        val elsewhere = linkedMapOf<String, Song>()
        val found = inSecondSource(wanted, elsewhere)
            ?: RecordingMatch.pick(wanted, inCatalog.values.toList(), anyLanguage = true, anyCut = true)
            ?: RecordingMatch.pick(wanted, elsewhere.values.toList(), anyLanguage = true, anyCut = true)
        if (found != null) {
            // A better one may turn up once the second source answers again.
            return@withContext TrackMatch(if (needsRest) found.dressedAs(track) else remember(signature, track, found, SECOND_CHOICE_SCORE))
        }
        val closest = IntelliMatchEngine.findBestMatch(wanted.title, track.artist, track.durationMs, inCatalog.values.toList(), language)
        TrackMatch(suggestion = closest?.song?.dressedAs(track))
    }

    private fun catalogQueries(wanted: WantedRecording): List<String> {
        val (base, full) = IntelliMatchEngine.decomposeTitle(wanted.title)
        val byFilm = if (wanted.film.isBlank()) base else "$base ${wanted.film}"
        return listOf("$base ${wanted.firstArtist}".trim(), byFilm, full).distinct()
    }

    /** What it answers is also put in [answers]. */
    private suspend fun inSecondSource(wanted: WantedRecording, answers: MutableMap<String, Song>): Song? {
        val (base, _) = IntelliMatchEngine.decomposeTitle(wanted.title)
        val queries = listOf(
            "${wanted.title} ${wanted.firstArtist}".trim(),
            "$base ${wanted.artist}".trim(),
            // "Theanmearkku Paruva" is "Thenmerku Paruva" in most places.
            "${base.lowercase().replace("ea", "e").replace(DOUBLED, "$1")} ${wanted.film} ${wanted.firstArtist}".trim()
        ).distinctBy { it.lowercase() }
        for (query in queries) {
            // It now and then answers with an empty page and has the songs a moment later.
            val found = askSecondSource(query).ifEmpty { delay(EMPTY_ANSWER_WAIT_MS); askSecondSource(query) }
            found.forEach { answers.putIfAbsent(it.id, it) }
            RecordingMatch.pick(wanted, found, anyLanguage = true)?.let { return it }
        }
        return null
    }

    /**
     * After many questions in a row it turns them away for a while. It then gets a short rest, and when
     * that isn't enough the songs that are left count as not found, so the person can try them again later.
     */
    private suspend fun askSecondSource(query: String): List<Song> = secondSourceGate.withPermit {
        repeat(QUESTIONS_BEFORE_GIVING_UP) {
            val rest = restsUntil - System.currentTimeMillis()
            if (needsRest) return@withPermit emptyList()
            if (rest > 0) delay(rest)
            try {
                return@withPermit secondSource(query)
            } catch (e: TooManyQuestionsException) {
                if (restsUntil - System.currentTimeMillis() <= 0) restsUntil = System.currentTimeMillis() + if (it == 0) shortRestMs else LONG_REST_MS
            }
        }
        emptyList()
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
        private const val SECOND_SOURCE_AT_ONCE = 3
        private const val QUESTIONS_BEFORE_GIVING_UP = 2
        private const val LONG_REST_MS = 180_000L
        private const val EMPTY_ANSWER_WAIT_MS = 300L
        private val DOUBLED = Regex("([a-z])\\1")
        private val NOT_LETTERS = Regex("[^a-z0-9]")
        private val LANGUAGE = Regex("(?i)\\b(tamil|telugu|hindi|malayalam|kannada|punjabi|english)\\b")
    }
}
