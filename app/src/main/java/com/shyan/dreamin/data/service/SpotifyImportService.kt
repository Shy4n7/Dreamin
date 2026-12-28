package com.shyan.dreamin.data.service

import com.shyan.dreamin.util.logIgnored
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern

import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.network.NetworkService
import okhttp3.Request

data class SpotifyImportedTrack(
    val title: String,
    val artist: String,
    val durationMs: Long = 0L,
    val artworkUrl: String = "",
    val suggestedCandidate: Song? = null
)

data class SpotifyPlaylistDetails(
    val id: String,
    val title: String,
    val coverUrl: String,
    val totalTracks: Int,
    val tracks: List<SpotifyImportedTrack>
)

/**
 * 🎵 High-Performance Spotify Playlist Import Service.
 *
 * Direct, zero-bloat pipeline:
 * 1. Resolves short & standard Spotify playlist URLs.
 * 2. Fetches playlist metadata & session token from public embed endpoint (tracks 1–100).
 * 3. Extracts complete playlist tracklist via spclient (tracks 101–5,000+).
 * 4. Resolves missing track metadata concurrently with OkHttp connection pooling & OEmbed fallback.
 */
object SpotifyImportService {

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private val PLAYLIST_ID_IN_TEXT = Regex("playlist[/:][a-zA-Z0-9]{22}")
    private val OTHER_SPOTIFY_KIND = Regex("""spotify(?:\.com/(?:intl-[a-z-]+/)?|:)(album|track|artist|show|episode)[/:]""", RegexOption.IGNORE_CASE)

    /**
     * Checks pasted text before any network call. Returns null when it can be imported (a playlist
     * link, or a spotify.link / spoti.fi short link that only resolves online), otherwise a short
     * message saying what's wrong.
     */
    fun linkProblem(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return "Paste a Spotify playlist link"
        if (PLAYLIST_ID_IN_TEXT.containsMatchIn(text)) return null
        if (text.contains("spotify.link", ignoreCase = true) || text.contains("spoti.fi", ignoreCase = true)) return null
        OTHER_SPOTIFY_KIND.find(text)?.let { m ->
            val kind = m.groupValues[1].lowercase()
            val article = if (kind == "album" || kind == "artist" || kind == "episode") "an" else "a"
            return "That's $article $kind link. Paste a playlist link instead."
        }
        return "That isn't a Spotify playlist link"
    }

    /**
     * Extracts the 22-character Spotify Playlist ID from any Spotify URL.
     * Supports open.spotify.com, spotify.link redirects, intl prefixes, and query parameters.
     */
    suspend fun resolvePlaylistId(inputUrl: String): String? = withContext(Dispatchers.IO) {
        try {
            var urlStr = inputUrl.trim()
            if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
                urlStr = "https://$urlStr"
            }

            // If it's a short link (spotify.link / spoti.fi), follow redirect
            if (urlStr.contains("spotify.link") || urlStr.contains("spoti.fi")) {
                val conn = URL(urlStr).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = false
                conn.requestMethod = "GET"
                conn.setRequestProperty("User-Agent", USER_AGENT)
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.connect()
                val redirectUrl = conn.getHeaderField("Location")
                conn.disconnect()
                if (!redirectUrl.isNullOrBlank()) {
                    urlStr = redirectUrl
                }
            }

            // Match playlist ID: /playlist/([a-zA-Z0-9]{22})
            val pattern = Pattern.compile("playlist[/:]([a-zA-Z0-9]{22})")
            val matcher = pattern.matcher(urlStr)
            if (matcher.find()) {
                return@withContext matcher.group(1)
            }
            null
        } catch (e: Exception) {
            android.util.Log.w("SpotifyImport", "resolvePlaylistId failed: ${e.message}")
            null
        }
    }

    private val PLAYLIST_LINK = Regex("""(?:open\.spotify\.com/(?:intl-[a-zA-Z-]+/)?playlist/|spotify:playlist:)[a-zA-Z0-9]{22}""")

    private val WEB_LINK = Regex("""https?://\S+""")

    /** The Spotify link in a copied text, which can have words around it. The text itself when it has none. */
    fun linkIn(text: String): String =
        WEB_LINK.findAll(text).map { it.value }.firstOrNull { it.contains("spotify", ignoreCase = true) || it.contains("spoti.fi", ignoreCase = true) }
            ?: text.trim()

    /** True for spotify.link and spoti.fi short links, which need the network to open. */
    fun isShortLink(text: String): Boolean = text.contains("spotify.link/") || text.contains("spoti.fi/")

    /** True for any text the importer can turn into a playlist, used by the clipboard banner. */
    fun looksLikePlaylistLink(text: String): Boolean = isShortLink(text) || PLAYLIST_LINK.containsMatchIn(text)

    /**
     * Track ids that the spclient list has beyond the rows the embed already covered. [embedItemCount]
     * is the embed's row count, not the number of tracks kept, so a skipped blank row does not shift
     * the start and import a song twice.
     */
    internal fun trackIdsBeyondEmbed(allUris: List<String>, embedItemCount: Int): List<String> =
        allUris.drop(embedItemCount)
            .filter { it.startsWith("spotify:track:") }
            .map { it.removePrefix("spotify:track:") }

    /**
     * Splits an oEmbed title like "Song - song and lyrics by Artist". A plain title such as
     * "Stand By Me" has no dash and stays whole; the word "by" alone is not a separator.
     */
    internal fun parseOembedTitle(rawTitle: String): Pair<String, String> {
        val matchDash = Regex("^(.*?)\\s*[-–—]\\s*(?:song and lyrics by|song by|track by|by\\b)\\s*(.*?)$", RegexOption.IGNORE_CASE).find(rawTitle)
        return if (matchDash != null) {
            matchDash.groupValues[1].trim() to matchDash.groupValues[2].trim()
        } else {
            rawTitle to "Unknown Artist"
        }
    }

    /**
     * Fetches complete playlist details and all tracks using session-token pagination.
     */
    suspend fun fetchPlaylistDetails(playlistId: String, context: Context? = null): SpotifyPlaylistDetails? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL("https://open.spotify.com/embed/playlist/$playlistId")
            conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            conn.connectTimeout = 10000
            conn.readTimeout = 10000

            if (conn.responseCode != 200) {
                android.util.Log.w("SpotifyImport", "Embed request failed with HTTP ${conn.responseCode}")
                return@withContext null
            }

            val html = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }

            // Extract <script id="__NEXT_DATA__" type="application/json">...</script>
            val marker = "<script id=\"__NEXT_DATA__\" type=\"application/json\">"
            val startIndex = html.indexOf(marker)
            if (startIndex == -1) return@withContext null

            val jsonStart = startIndex + marker.length
            val jsonEnd = html.indexOf("</script>", jsonStart)
            if (jsonEnd == -1) return@withContext null

            val jsonStr = html.substring(jsonStart, jsonEnd).trim()
            val root = JSONObject(jsonStr)

            val props = root.optJSONObject("props") ?: return@withContext null
            val pageProps = props.optJSONObject("pageProps") ?: return@withContext null
            val state = pageProps.optJSONObject("state") ?: return@withContext null
            val data = state.optJSONObject("data") ?: return@withContext null
            val entity = data.optJSONObject("entity") ?: return@withContext null

            val title = entity.optString("name", "Spotify Playlist")
            val coverSources = entity.optJSONObject("coverArt")?.optJSONArray("sources")
            val coverUrl = coverSources?.optJSONObject(0)?.optString("url") ?: ""

            val trackListArray = entity.optJSONArray("trackList") ?: return@withContext null
            // How many playlist rows the embed covered, including rows skipped below for a blank title.
            val embedItemCount = trackListArray.length()
            val tracks = mutableListOf<SpotifyImportedTrack>()
            val embedTrackIds = mutableListOf<String>()

            for (i in 0 until trackListArray.length()) {
                val item = trackListArray.getJSONObject(i)
                val trackTitle = item.optString("title", "").trim()
                var artistName = item.optString("subtitle", "").trim()

                if (artistName.isBlank()) {
                    val artistsArray = item.optJSONArray("artists")
                    if (artistsArray != null && artistsArray.length() > 0) {
                        val names = mutableListOf<String>()
                        for (a in 0 until artistsArray.length()) {
                            val artObj = artistsArray.optJSONObject(a)
                            val name = artObj?.optString("name")
                            if (!name.isNullOrBlank()) names.add(name)
                        }
                        artistName = names.joinToString(", ")
                    }
                }

                val duration = item.optLong("duration", 0L)
                val uri = item.optString("uri", "")
                val trackId = if (uri.startsWith("spotify:track:")) uri.removePrefix("spotify:track:") else ""
                val trackCover = item.optString("displayImageUri").ifBlank {
                    item.optJSONObject("coverArt")?.optJSONArray("sources")?.optJSONObject(0)?.optString("url")
                        ?: item.optJSONObject("album")?.optJSONObject("coverArt")?.optJSONArray("sources")?.optJSONObject(0)?.optString("url")
                        ?: ""
                }

                if (trackTitle.isNotBlank()) {
                    tracks.add(
                        SpotifyImportedTrack(
                            title = trackTitle,
                            artist = if (artistName.isNotBlank()) artistName else "Unknown Artist",
                            durationMs = duration,
                            artworkUrl = trackCover
                        )
                    )
                    embedTrackIds.add(trackId)
                }
            }

            // Extract dynamic session accessToken to paginate beyond 100 songs via spclient
            val tokenRegex = Regex(""""accessToken"\s*:\s*"([A-Za-z0-9_.\-]{30,})"""")
            val sessionToken = tokenRegex.find(html)?.groupValues?.getOrNull(1)
                ?: data.optJSONObject("session")?.optString("accessToken")
                ?: data.optString("accessToken").takeIf { it.isNotBlank() }

            // Concurrently resolve authentic Spotify covers for embed tracks missing artwork
            if (!sessionToken.isNullOrBlank()) {
                val missingIndices = tracks.indices.filter { tracks[it].artworkUrl.isBlank() && embedTrackIds.getOrNull(it)?.isNotBlank() == true }
                if (missingIndices.isNotEmpty()) {
                    val idsToFetch = missingIndices.map { embedTrackIds[it] }
                    val resolvedTracks = fetchTracksConcurrently(idsToFetch, sessionToken)
                    val resolvedMap = resolvedTracks.associateBy { it.title.lowercase().trim() }
                    for (idx in missingIndices) {
                        val current = tracks[idx]
                        val resolved = resolvedMap[current.title.lowercase().trim()]
                        val newArtwork = resolved?.artworkUrl?.takeIf { it.isNotBlank() } ?: coverUrl
                        tracks[idx] = current.copy(artworkUrl = newArtwork)
                    }
                }
            }

            // Fallback: any track still missing artwork adopts the official Spotify playlist cover
            if (coverUrl.isNotBlank()) {
                for (i in tracks.indices) {
                    if (tracks[i].artworkUrl.isBlank()) {
                        tracks[i] = tracks[i].copy(artworkUrl = coverUrl)
                    }
                }
            }

            var reportedTotal = tracks.size

            if (!sessionToken.isNullOrBlank()) {
                var spConn: HttpURLConnection? = null
                try {
                    val spUrl = URL("https://spclient.wg.spotify.com/playlist/v2/playlist/$playlistId")
                    spConn = spUrl.openConnection() as HttpURLConnection
                    spConn.requestMethod = "GET"
                    spConn.setRequestProperty("Authorization", "Bearer $sessionToken")
                    spConn.setRequestProperty("User-Agent", USER_AGENT)
                    spConn.setRequestProperty("Accept", "application/json")
                    spConn.setRequestProperty("Referer", "https://open.spotify.com/")
                    spConn.connectTimeout = 8000
                    spConn.readTimeout = 8000

                    if (spConn.responseCode == 200) {
                        val spText = BufferedReader(InputStreamReader(spConn.inputStream, Charsets.UTF_8)).use { it.readText() }
                        val spRoot = JSONObject(spText)
                        val spLength = spRoot.optInt("length", 0)
                        val items = spRoot.optJSONObject("contents")?.optJSONArray("items")
                        val actualItemCount = items?.length() ?: 0
                        reportedTotal = maxOf(tracks.size, spLength, actualItemCount)

                        if (items != null && items.length() > embedItemCount) {
                            val allUris = (0 until items.length()).map { items.optJSONObject(it)?.optString("uri", "") ?: "" }
                            val remainingUris = trackIdsBeyondEmbed(allUris, embedItemCount)

                            if (remainingUris.isNotEmpty()) {
                                android.util.Log.d("SpotifyImport", "Fetching ${remainingUris.size} tracks beyond 100 concurrently via spclient metadata...")
                                val fetchedTracks = fetchTracksConcurrently(remainingUris, sessionToken)
                                tracks.addAll(fetchedTracks)
                            }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.w("SpotifyImport", "spclient pagination error: ${e.message}")
                } finally {
                    spConn?.disconnect()
                }
            }

            val validTracks = tracks.filter { !isDummyTitle(it.title) }
            val finalTotal = maxOf(validTracks.size, reportedTotal)
            android.util.Log.d("SpotifyImport", "Total tracks fetched for '$title': ${validTracks.size} (total reported: $finalTotal)")

            return@withContext SpotifyPlaylistDetails(
                id = playlistId,
                title = title,
                coverUrl = coverUrl,
                totalTracks = finalTotal,
                tracks = validTracks
            )
        } catch (e: Exception) {
            android.util.Log.e("SpotifyImport", "fetchPlaylistDetails error: ${e.message}", e)
            return@withContext null
        } finally {
            conn?.disconnect()
        }
    }

    private fun base62ToHex(base62: String): String {
        val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        var num = java.math.BigInteger.ZERO
        val radix = java.math.BigInteger.valueOf(62)
        for (ch in base62) {
            val idx = alphabet.indexOf(ch)
            if (idx >= 0) {
                num = num.multiply(radix).add(java.math.BigInteger.valueOf(idx.toLong()))
            }
        }
        val hex = num.toString(16)
        return hex.padStart(32, '0')
    }

    private suspend fun fetchTracksConcurrently(
        trackIds: List<String>,
        sessionToken: String? = null
    ): List<SpotifyImportedTrack> = coroutineScope {
        val semaphore = kotlinx.coroutines.sync.Semaphore(12)
        trackIds.mapIndexed { index, tid ->
            async(Dispatchers.IO) {
                semaphore.acquire()
                try {
                    kotlinx.coroutines.delay((index % 6) * 20L)
                    fetchSingleTrackResilient(tid, sessionToken)
                } catch (e: Exception) {
                    android.util.Log.w("SpotifyImport", "Failed to fetch track $tid: ${e.message}")
                    null
                } finally {
                    semaphore.release()
                }
            }
        }.awaitAll().filterNotNull()
    }

    private fun fetchSingleTrackResilient(trackId: String, sessionToken: String? = null): SpotifyImportedTrack? {
        // Pass 1: Direct spclient metadata API with sessionToken (100% reliable, zero rate limit)
        if (!sessionToken.isNullOrBlank()) {
            try {
                val hexId = base62ToHex(trackId)
                val metaUrl = "https://spclient.wg.spotify.com/metadata/4/track/$hexId"
                val metaReq = Request.Builder()
                    .url(metaUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Authorization", "Bearer $sessionToken")
                    .header("Accept", "application/json")
                    .build()

                NetworkService.httpClient.newCall(metaReq).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string().orEmpty()
                        val mData = JSONObject(body)
                        val name = mData.optString("name", "").trim()
                        if (name.isNotBlank() && !isDummyTitle(name)) {
                            val artistsArr = mData.optJSONArray("artist")
                            val artists = mutableListOf<String>()
                            if (artistsArr != null) {
                                for (a in 0 until artistsArr.length()) {
                                    val aName = artistsArr.optJSONObject(a)?.optString("name")
                                    if (!aName.isNullOrBlank()) artists.add(aName)
                                }
                            }
                            val artistName = if (artists.isNotEmpty()) artists.joinToString(", ") else "Unknown Artist"
                            val duration = mData.optLong("duration", 0L)
                            val coverImages = mData.optJSONObject("album")?.optJSONObject("cover_group")?.optJSONArray("image")
                            var coverUrl = ""
                            if (coverImages != null && coverImages.length() > 0) {
                                val fileId = coverImages.optJSONObject(coverImages.length() - 1)?.optString("file_id")
                                    ?: coverImages.optJSONObject(0)?.optString("file_id") ?: ""
                                if (fileId.isNotBlank()) {
                                    coverUrl = "https://i.scdn.co/image/$fileId"
                                }
                            }

                            return SpotifyImportedTrack(
                                title = name,
                                artist = artistName,
                                durationMs = duration,
                                artworkUrl = coverUrl
                            )
                        }
                    }
                }
            } catch (_: Exception) {
                // Fall through to Pass 2
            }
        }

        // Pass 2: Spotify Embed Track page via connection-pooled HTTP client
        for (attempt in 0..1) {
            try {
                val request = Request.Builder()
                    .url("https://open.spotify.com/embed/track/$trackId")
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .build()

                NetworkService.httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val html = response.body?.string().orEmpty()
                        val marker = "<script id=\"__NEXT_DATA__\" type=\"application/json\">"
                        val startIndex = html.indexOf(marker)
                        if (startIndex != -1) {
                            val jsonStart = startIndex + marker.length
                            val jsonEnd = html.indexOf("</script>", jsonStart)
                            if (jsonEnd != -1) {
                                val root = JSONObject(html.substring(jsonStart, jsonEnd).trim())
                                val entity = root.optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("state")?.optJSONObject("data")?.optJSONObject("entity")
                                if (entity != null) {
                                    val title = entity.optString("name").ifBlank { entity.optString("title", "") }.trim()
                                    if (title.isNotBlank() && !isDummyTitle(title)) {
                                        val artistsArr = entity.optJSONArray("artists")
                                        val artists = mutableListOf<String>()
                                        if (artistsArr != null) {
                                            for (a in 0 until artistsArr.length()) {
                                                val aName = artistsArr.optJSONObject(a)?.optString("name")
                                                if (!aName.isNullOrBlank()) artists.add(aName)
                                            }
                                        }
                                        val artistName = if (artists.isNotEmpty()) artists.joinToString(", ") else entity.optString("subtitle", "Unknown Artist")
                                        val duration = entity.optLong("duration", 0L)
                                        val coverSources = entity.optJSONObject("coverArt")?.optJSONArray("sources")
                                        val coverUrl = coverSources?.optJSONObject(0)?.optString("url") ?: ""

                                        return SpotifyImportedTrack(
                                            title = title,
                                            artist = artistName,
                                            durationMs = duration,
                                            artworkUrl = coverUrl
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) { e.logIgnored("SpotifyImportService") }
        }

        // Pass 3: OEmbed Fallback with strict validation
        try {
            val oeRequest = Request.Builder()
                .url("https://open.spotify.com/oembed?url=https://open.spotify.com/track/$trackId")
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()

            NetworkService.httpClient.newCall(oeRequest).execute().use { response ->
                if (response.isSuccessful) {
                    val oeJson = JSONObject(response.body?.string().orEmpty())
                    val rawTitle = oeJson.optString("title", "").trim()
                    val thumbUrl = oeJson.optString("thumbnail_url", "")
                    if (rawTitle.isNotBlank() && !isDummyTitle(rawTitle)) {
                        val (parsedTitle, parsedArtist) = parseOembedTitle(rawTitle)

                        if (!isDummyTitle(parsedTitle)) {
                            return SpotifyImportedTrack(
                                title = parsedTitle,
                                artist = parsedArtist,
                                durationMs = 0L,
                                artworkUrl = thumbUrl
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) { e.logIgnored("SpotifyImportService") }

        return null
    }

    private fun isDummyTitle(title: String): Boolean {
        val trimmed = title.trim().lowercase()
        return trimmed == "spotify" ||
               trimmed.startsWith("spotify track") ||
               trimmed.startsWith("spotify playlist") ||
               trimmed == "unknown track"
    }
}
