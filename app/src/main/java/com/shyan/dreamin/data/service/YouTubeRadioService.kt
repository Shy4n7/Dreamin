package com.shyan.dreamin.data.service

import com.shyan.dreamin.data.model.primaryArtistOf
import com.shyan.dreamin.util.logIgnored
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.data.recommendation.OfficialSongFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class YouTubeRadioTrack(
    val title: String,
    val artist: String,
    val videoId: String = "",
    val artworkUrl: String = "",
    val album: String = ""
)

object YouTubeRadioService {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    // WEB_REMIX client version sent to Innertube. Taken from yt-dlp's client table (July 2026);
    // a very old version risks YouTube returning a reduced or empty response.
    private const val CLIENT_VERSION = "1.20260707.12.00"

    // Byline runs that only join artist names ("A & B", "A, B", "A and B").
    private val ARTIST_SEPARATORS = setOf("&", ",", "and", "x", "with", "feat.", "ft.")

    /**
     * Fetches real-time official YouTube Music Trending Tamil Songs.
     * 100% Free, untrackable, anonymous Innertube request.
     */
    suspend fun fetchTrendingTamilSongs(): List<YouTubeRadioTrack> = withContext(Dispatchers.IO) {
        val results = mutableListOf<YouTubeRadioTrack>()
        try {
            val body = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", CLIENT_VERSION)
                        put("hl", "en")
                        put("gl", "IN")
                    })
                })
                put("query", "Trending Tamil songs")
            }

            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/search")
                .header("Content-Type", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", CLIENT_VERSION)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val text = NetworkService.httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }

            if (text.isNotBlank()) {
                val root = JSONObject(text)
                extractWebRemixSongs(root, results)
            }
        } catch (e: Exception) {
            android.util.Log.d("YouTubeRadioService", "fetchTrendingTamilSongs error: ${e.message}")
        }
        return@withContext results.filter { (title, _) ->
            title.isNotBlank() && !title.contains("Playlist", ignoreCase = true) && !title.contains("Album", ignoreCase = true)
        }
    }

    /**
     * Fetches the official YouTube Music Radio Queue for a given seed track.
     * Not cached here: callers go through CatalogRepository.resolveRadioCandidates, which
     * shares and caches one fetch per seed song.
     * Returns a list of [YouTubeRadioTrack] with authentic studio high-res artwork, videoId, and artist.
     */
    suspend fun fetchRadioRecommendations(song: Song): List<YouTubeRadioTrack> = withContext(Dispatchers.IO) {
        val primaryArtist = primaryArtistOf(song.artist)
        val cleanTitle = song.displayTitle.replace(Regex("""\s*[\(\[].*?[\)\]]\s*$"""), "").trim()

        val queries = listOfNotNull(
            if (primaryArtist.isNotBlank()) "$cleanTitle $primaryArtist" else null,
            cleanTitle
        ).distinct()

        for (q in queries) {
            try {
                // 1. Search YouTube Music to obtain seed videoId
                val videoId = searchVideoId(q)
                if (videoId != null) {
                    // 2. Fetch official Next / Radio Queue from Innertube
                    val rawTracks = fetchNextRadioQueue(videoId)
                    val filtered = rawTracks.filter { track ->
                        val dummy = Song(id = track.videoId, title = track.title, artist = track.artist)
                        OfficialSongFilter.isOfficial(dummy, rejectHindi = false)
                    }

                    if (filtered.isNotEmpty()) {
                        return@withContext filtered
                    }
                }
            } catch (e: Exception) { e.logIgnored("YouTubeRadioService") }
        }

        emptyList()
    }

    fun searchVideoId(query: String): String? {
        try {
            val body = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", CLIENT_VERSION)
                        put("hl", "en")
                        put("gl", "IN")
                    })
                })
                put("query", query)
            }

            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/search")
                .header("Content-Type", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", CLIENT_VERSION)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val text = NetworkService.httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }

            if (text.isNotBlank()) {
                val root = JSONObject(text)
                return findVideoId(root)
            }
        } catch (e: Exception) {
            android.util.Log.d("YouTubeRadioService", "searchVideoId error: ${e.message}")
        }
        return null
    }

    private fun fetchNextRadioQueue(videoId: String): List<YouTubeRadioTrack> {
        val results = mutableListOf<YouTubeRadioTrack>()
        try {
            val body = JSONObject().apply {
                put("context", JSONObject().apply {
                    put("client", JSONObject().apply {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", CLIENT_VERSION)
                        put("hl", "en")
                        put("gl", "IN")
                    })
                })
                put("videoId", videoId)
                put("playlistId", "RDAMVM$videoId")
                put("isAudioOnly", true)
            }

            val req = Request.Builder()
                .url("https://music.youtube.com/youtubei/v1/next")
                .header("Content-Type", "application/json")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .header("X-YouTube-Client-Name", "67")
                .header("X-YouTube-Client-Version", CLIENT_VERSION)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val text = NetworkService.httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }

            if (text.isNotBlank()) {
                results.addAll(radioTracksFrom(JSONObject(text), videoId))
            }
        } catch (e: Exception) {
            android.util.Log.d("YouTubeRadioService", "fetchNextRadioQueue error: ${e.message}")
        }
        return results
    }

    /** Radio queue tracks from a /next response, without the seed song that is already playing. */
    internal fun radioTracksFrom(root: JSONObject, seedVideoId: String): List<YouTubeRadioTrack> {
        val out = mutableListOf<YouTubeRadioTrack>()
        extractPlaylistPanelTracks(root, out)
        return out.filter { it.videoId != seedVideoId }
    }

    /**
     * Seed videoId from a search response. Prefers the first item of the "Songs" shelf, because the
     * first videoId anywhere in the response is often the top-result card (an artist, a music video
     * or a live version) rather than the song itself.
     */
    private fun findVideoId(json: Any): String? = findSongsShelfVideoId(json) ?: findAnyVideoId(json)

    private fun findSongsShelfVideoId(json: Any): String? {
        when (json) {
            is JSONObject -> {
                val shelf = json.optJSONObject("musicShelfRenderer")
                if (shelf != null) {
                    val shelfTitle = shelf.optJSONObject("title")?.optJSONArray("runs")
                        ?.optJSONObject(0)?.optString("text").orEmpty()
                    if (shelfTitle.equals("Songs", ignoreCase = true)) {
                        val id = shelf.optJSONArray("contents")?.let { findAnyVideoId(it) }
                        if (id != null) return id
                    }
                }
                val keys = json.keys()
                while (keys.hasNext()) {
                    val res = findSongsShelfVideoId(json.get(keys.next()))
                    if (res != null) return res
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val res = findSongsShelfVideoId(json.get(i))
                    if (res != null) return res
                }
            }
        }
        return null
    }

    private fun findAnyVideoId(json: Any): String? {
        when (json) {
            is JSONObject -> {
                val optId = json.optString("videoId")
                if (optId.length == 11) return optId
                val keys = json.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val res = findAnyVideoId(json.get(k))
                    if (res != null) return res
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    val res = findAnyVideoId(json.get(i))
                    if (res != null) return res
                }
            }
        }
        return null
    }

    private fun extractPlaylistPanelTracks(json: Any, out: MutableList<YouTubeRadioTrack>) {
        when (json) {
            is JSONObject -> {
                val panel = json.optJSONObject("playlistPanelVideoRenderer")
                if (panel != null) {
                    val videoId = panel.optString("videoId")
                    val titleRuns = panel.optJSONObject("title")?.optJSONArray("runs")
                    val title = titleRuns?.optJSONObject(0)?.optString("text") ?: ""

                    val bylineRuns = panel.optJSONObject("longBylineText")?.optJSONArray("runs")
                        ?: panel.optJSONObject("shortBylineText")?.optJSONArray("runs")
                    val artistList = mutableListOf<String>()
                    var albumName = ""
                    if (bylineRuns != null) {
                        var foundBullet = false
                        for (i in 0 until bylineRuns.length()) {
                            val txt = bylineRuns.optJSONObject(i)?.optString("text")?.trim() ?: ""
                            if (txt == "•") {
                                foundBullet = true
                                continue
                            }
                            if (txt.contains("views", ignoreCase = true) || txt.matches(Regex("""\d+:\d+"""))) {
                                continue
                            }
                            if (!foundBullet) {
                                if (txt.isNotBlank() && txt.lowercase() !in ARTIST_SEPARATORS) artistList.add(txt)
                            } else if (albumName.isBlank()) {
                                albumName = txt
                            }
                        }
                    }
                    // Keep every credited artist; callers take the first one where they need a single name.
                    val artist = artistList.distinct().joinToString(", ")

                    // Extract authentic high-res artwork
                    var rawThumb = ""
                    val thumbArr = panel.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                    if (thumbArr != null && thumbArr.length() > 0) {
                        rawThumb = thumbArr.optJSONObject(thumbArr.length() - 1)?.optString("url") ?: ""
                    }
                    if (rawThumb.isBlank() && videoId.isNotBlank()) {
                        rawThumb = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                    }
                    val highResArtwork = Song.resolvePoster(title, rawThumb)

                    // Every item in a radio panel is a track, so a title containing "Playlist" is still a song.
                    if (title.isNotBlank() && videoId.isNotBlank()) {
                        out.add(
                            YouTubeRadioTrack(
                                title = title,
                                artist = artist,
                                videoId = videoId,
                                artworkUrl = highResArtwork,
                                album = albumName
                            )
                        )
                    }
                    return
                }
                val keys = json.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    extractPlaylistPanelTracks(json.get(k), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    extractPlaylistPanelTracks(json.get(i), out)
                }
            }
        }
    }

    private fun extractWebRemixSongs(json: Any, out: MutableList<YouTubeRadioTrack>) {
        when (json) {
            is JSONObject -> {
                val item = json.optJSONObject("musicResponsiveListItemRenderer")
                if (item != null) {
                    val flex = item.optJSONArray("flexColumns")
                    if (flex != null && flex.length() >= 2) {
                        val col1 = flex.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                        val col2 = flex.optJSONObject(1)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")

                        val title = col1?.optJSONObject("text")?.optJSONArray("runs")?.optJSONObject(0)?.optString("text") ?: ""
                        val artistRuns = col2?.optJSONObject("text")?.optJSONArray("runs")
                        val artistList = mutableListOf<String>()
                        var albumName = ""
                        if (artistRuns != null) {
                            var foundBullet = false
                            for (i in 0 until artistRuns.length()) {
                                val txt = artistRuns.optJSONObject(i)?.optString("text")?.trim() ?: ""
                                if (txt == "•") {
                                    foundBullet = true
                                    continue
                                }
                                if (txt != "Song" && txt != "Album" && txt != "Video" && txt != "Artist") {
                                    if (!foundBullet) {
                                        artistList.add(txt)
                                    } else if (albumName.isBlank()) {
                                        albumName = txt
                                    }
                                }
                            }
                        }
                        val artist = artistList.joinToString(" ").trim()

                        var rawThumb = ""
                        val thumbObj = item.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")
                            ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                        if (thumbObj != null && thumbObj.length() > 0) {
                            rawThumb = thumbObj.optJSONObject(thumbObj.length() - 1)?.optString("url") ?: ""
                        }
                        val highResArtwork = Song.resolvePoster("", rawThumb)

                        if (title.isNotBlank() && !title.contains("Top Hits", ignoreCase = true) && !title.contains("Tamil New Songs", ignoreCase = true)) {
                            out.add(
                                YouTubeRadioTrack(
                                    title = title,
                                    artist = artist,
                                    artworkUrl = highResArtwork,
                                    album = albumName
                                )
                            )
                        }
                    }
                }
                val keys = json.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    extractWebRemixSongs(json.get(k), out)
                }
            }
            is JSONArray -> {
                for (i in 0 until json.length()) {
                    extractWebRemixSongs(json.get(i), out)
                }
            }
        }
    }
}
