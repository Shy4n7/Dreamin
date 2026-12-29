package com.shyan.dreamin.data.search

import android.util.Log
import android.util.LruCache
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.data.network.awaitSuccessBodyOrNull
import com.shyan.dreamin.data.repository.CatalogRepository
import com.shyan.dreamin.data.service.YouTubeTrackResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Finds the song that a remembered line of lyrics comes from. The normal search only knows titles,
 * albums and artists. The full YouTube searches know lines too, and the lyrics library that the app
 * already uses confirms the song. See [LyricLineMatch] for how the answer is chosen.
 */
class LyricLineSearch(private val catalog: CatalogRepository) {

    /** [isFinal] is false when a request failed, so "no song" may only mean that nobody answered. */
    private class Answer(val song: Song?, val isFinal: Boolean)

    private val answers = LruCache<String, Answer>(30)

    /** Whether [find] would ask anyone about [line], so the page can keep room for the answer. */
    fun isWorthLookingUp(line: String, results: List<Song>): Boolean =
        LyricLineMatch.couldBeLyrics(line) && !LyricLineMatch.asksForMany(line) && !LyricLineMatch.isExplainedBy(line, results)

    /**
     * The song [line] comes from, or null when there is no sure answer. [results] is what the normal
     * search found; a query that they already explain is not looked up at all.
     */
    suspend fun find(line: String, results: List<Song>): Song? = withContext(Dispatchers.Default) {
        val key = line.trim().lowercase()
        answers.get(key)?.let { return@withContext it.song }
        if (!isWorthLookingUp(line, results)) return@withContext null
        try {
            // A lookup that ran out of time says nothing about the line, so it is not remembered.
            withTimeoutOrNull(TIMEOUT_MS) { lookUp(line.trim()) }?.also { if (it.isFinal) answers.put(key, it) }?.song
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Lyric line lookup failed: ${e.message}")
            null
        }
    }

    private suspend fun lookUp(line: String): Answer = withContext(Dispatchers.IO) {
        coroutineScope {
            val answered = listOf(
                async { searchYouTubeMusic(line) },
                async { searchYouTube(line) },
                // Without this, a line full of English words brings up anything but songs.
                async { searchYouTube("$line song") }
            ).awaitAll()
            val searches = answered.filterNotNull()
            val entries = mutableListOf<LyricsEntry>()
            var isComplete = searches.size == answered.size
            var found: LyricLineMatch.Found? = null
            // The right name is nearly always among the first few, so ask for the rest only if it is not.
            for (names in LyricLineMatch.names(line, searches).chunked(NAMES_AT_ONCE)) {
                val lyrics = names.map { async { searchLyrics(it.text) } }.awaitAll()
                if (lyrics.any { it == null }) isComplete = false
                entries += lyrics.filterNotNull().flatten()
                found = LyricLineMatch.best(line, searches, entries)
                if (found?.isCertain == true) break
            }
            val song = found?.let { playable(it, searches) }
            Answer(song, isFinal = song != null || isComplete)
        }
    }

    private suspend fun playable(found: LyricLineMatch.Found, searches: List<List<VideoHit>>): Song? = coroutineScope {
        val queries = LyricLineMatch.recordingQueries(found, searches)
        val inCatalog = (listOf(found.title) + queries.take(1)).map { async { catalog.searchOnDevice(it, limit = 20) } }
        val onYouTubeMusic = async {
            val query = queries.firstOrNull() ?: found.title
            // YouTube Music now and then answers with an empty page and has the songs a moment later.
            YouTubeTrackResolver.searchYouTubeMusic(query).ifEmpty { YouTubeTrackResolver.searchYouTubeMusic(query) }
        }
        val uploads = searches.flatten().filter { it.id.isNotBlank() }.map {
            Song(
                id = "yt_${it.id}", title = it.title, artist = it.artist.ifBlank { "YouTube" }, artworkUrl = it.artworkUrl,
                duration = it.durationMs, language = "YouTube", album = if (it.isSong) "" else LyricLineMatch.UPLOAD
            )
        }
        LyricLineMatch.pickSong(found, searches, inCatalog.awaitAll().flatten() + onYouTubeMusic.await() + uploads)
    }

    /** The titles that YouTube Music finds for [name], which it also understands in Tamil script. Empty when it can't be asked. */
    suspend fun titlesFor(name: String): List<String> = try {
        withTimeoutOrNull(TITLES_TIMEOUT_MS) { withContext(Dispatchers.IO) { searchYouTubeMusic(name) } }.orEmpty().map { it.title }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.d(TAG, "Title lookup failed: ${e.message}")
        emptyList()
    }

    private suspend fun searchYouTubeMusic(query: String): List<VideoHit>? {
        val json = youTubeSearch("music.youtube.com", "WEB_REMIX", "1.20250101.01.00", query) ?: return null
        val hits = mutableListOf<VideoHit>()
        json.each("musicCardShelfRenderer") { card ->
            hits += videoHit(card, text(card.optJSONObject("title")), text(card.optJSONObject("subtitle")))
        }
        json.each("musicResponsiveListItemRenderer") { row ->
            val columns = row.optJSONArray("flexColumns") ?: return@each
            fun column(index: Int) = text(
                columns.optJSONObject(index)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")
            )
            hits += videoHit(row, column(0), column(1))
        }
        return hits.filter { it.id.isNotBlank() && it.title.isNotBlank() }
    }

    /** [details] reads "Song • Artist • 3:40"; artists, albums and playlists have another first word and no video. */
    private fun videoHit(row: JSONObject, title: String, details: String): VideoHit {
        val parts = details.split(" • ")
        val isPlayable = parts.first() == "Song" || parts.first() == "Video"
        var id = ""
        if (isPlayable) row.each("watchEndpoint") { if (id.isEmpty()) id = it.optString("videoId") }
        return VideoHit(
            id = id,
            title = title,
            artist = parts.getOrElse(1) { "" },
            isSong = parts.first() == "Song",
            artworkUrl = lastThumbnail(row.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")),
            durationMs = durationMs(parts.last())
        )
    }

    private suspend fun searchYouTube(query: String): List<VideoHit>? {
        val json = youTubeSearch("www.youtube.com", "WEB", "2.20250101.00.00", query) ?: return null
        val hits = mutableListOf<VideoHit>()
        json.each("videoRenderer") { video ->
            hits += VideoHit(
                id = video.optString("videoId"),
                title = text(video.optJSONObject("title")),
                artist = text(video.optJSONObject("ownerText")),
                artworkUrl = lastThumbnail(video.optJSONObject("thumbnail")),
                durationMs = durationMs(video.optJSONObject("lengthText")?.optString("simpleText").orEmpty())
            )
        }
        return hits
    }

    private suspend fun youTubeSearch(host: String, client: String, version: String, query: String): JSONObject? {
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", client).put("clientVersion", version).put("hl", "en").put("gl", "IN")))
            .put("query", query)
        val request = Request.Builder()
            .url("https://$host/youtubei/v1/search?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        return NetworkService.lookupClient.newCall(request).awaitSuccessBodyOrNull()?.let(::JSONObject)
    }

    private suspend fun searchLyrics(name: String): List<LyricsEntry>? {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder().addQueryParameter("q", name).build()
        val body = NetworkService.lookupClient.newCall(Request.Builder().url(url).build()).awaitSuccessBodyOrNull()
            ?: return null
        val array = JSONArray(body)
        return (0 until array.length()).map { array.getJSONObject(it) }.map {
            LyricsEntry(
                title = it.optString("trackName"),
                artist = it.optString("artistName"),
                album = it.optString("albumName"),
                durationMs = (it.optDouble("duration", 0.0) * 1000).toLong(),
                lyrics = if (it.isNull("plainLyrics")) "" else it.optString("plainLyrics")
            )
        }.filter { it.lyrics.isNotBlank() }
    }

    private companion object {
        const val TAG = "LyricLineSearch"
        const val TIMEOUT_MS = 8_000L
        const val TITLES_TIMEOUT_MS = 2_500L
        const val NAMES_AT_ONCE = 4
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        fun text(node: JSONObject?): String {
            val runs = node?.optJSONArray("runs") ?: return ""
            return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }.trim()
        }

        fun lastThumbnail(node: JSONObject?): String {
            val all = node?.optJSONArray("thumbnails") ?: return ""
            return all.optJSONObject(all.length() - 1)?.optString("url").orEmpty()
        }

        fun durationMs(clock: String): Long {
            val parts = clock.trim().split(":").map { it.toLongOrNull() ?: return 0L }
            return if (parts.size < 2) 0L else parts.fold(0L) { sum, part -> sum * 60 + part } * 1000L
        }

        /** Calls [block] for every object stored under [name], wherever it sits: the page layout around them changes often. */
        fun Any?.each(name: String, block: (JSONObject) -> Unit) {
            when (this) {
                is JSONObject -> keys().forEach { key ->
                    val value = opt(key)
                    if (key == name && value is JSONObject) block(value) else value.each(name, block)
                }
                is JSONArray -> for (i in 0 until length()) opt(i).each(name, block)
            }
        }
    }
}
