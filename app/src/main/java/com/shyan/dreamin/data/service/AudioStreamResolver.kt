package com.shyan.dreamin.data.service

import android.util.Log
import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.network.MusicApi
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.data.recommendation.CatalogMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 🎵 Universal Audio Stream Resolver Module.
 *
 * Provides a unified, high-reliability stream resolution pipeline for any song request across Dreamin:
 * 1. Offline / Smart-Prefetch Local Storage (0ms offline playback).
 * 2. In-Memory LRU Stream Cache (0ms instant return).
 * 3. Direct JioSaavn PID Lookup: 320 kbps, or 160 when the song has no working 320 file.
 * 4. Multi-Query Search Fallback, only for a result that really is the same song.
 * 5. Cloud Backend Server Fallback.
 */
object AudioStreamResolver {

    private const val TAG = "AudioStreamResolver"
    private const val USER_AGENT_MOBILE =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    private class CachedStream(val url: String, val expiresAtMs: Long)

    private val streamUrlCache = object : java.util.LinkedHashMap<String, CachedStream>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedStream>?): Boolean {
            return size > 256
        }
    }

    /** Fallback lifetime for a YouTube stream URL that carries no `expire` parameter. */
    internal const val YOUTUBE_DEFAULT_TTL_MS = 60 * 60_000L
    /** Upper bound for any YouTube stream URL lifetime. */
    internal const val YOUTUBE_MAX_TTL_MS = 5 * 60 * 60_000L
    /** Stop using a YouTube URL this long before it actually expires. */
    internal const val YOUTUBE_EXPIRY_MARGIN_MS = 5 * 60_000L

    /**
     * When a cached [url] must no longer be used. YouTube (googlevideo) stream URLs are
     * signed and stop working after the time in their `expire` parameter, so they get a
     * TTL; local files and other sources stay valid until evicted ([Long.MAX_VALUE]).
     */
    internal fun cacheExpiryMs(url: String, nowMs: Long): Long {
        val isYoutube = url.contains("googlevideo.com") || url.contains("youtube.com")
        if (!isYoutube) return Long.MAX_VALUE
        val expireSec = Regex("""[?&/]expire[=/](\d+)""").find(url)?.groupValues?.get(1)?.toLongOrNull()
        val maxExpiry = nowMs + YOUTUBE_MAX_TTL_MS
        return if (expireSec != null) {
            minOf(expireSec * 1000L - YOUTUBE_EXPIRY_MARGIN_MS, maxExpiry)
        } else {
            nowMs + YOUTUBE_DEFAULT_TTL_MS
        }
    }

    /**
     * Retrieves the cached stream URL if available and not expired.
     */
    fun getCachedStreamUrl(songId: String, nowMs: Long = System.currentTimeMillis()): String? = synchronized(streamUrlCache) {
        val entry = streamUrlCache[songId] ?: return@synchronized null
        if (nowMs >= entry.expiresAtMs) {
            streamUrlCache.remove(songId)
            null
        } else {
            entry.url
        }
    }

    /**
     * Manually stores a resolved stream URL into the cache.
     */
    fun putCachedStreamUrl(songId: String, url: String, nowMs: Long = System.currentTimeMillis()): Unit = synchronized(streamUrlCache) {
        if (songId.isNotBlank() && url.isNotBlank()) {
            streamUrlCache[songId] = CachedStream(url, cacheExpiryMs(url, nowMs))
        }
    }

    /**
     * Removes a cached stream URL.
     */
    fun removeCachedStreamUrl(songId: String): Unit = synchronized(streamUrlCache) {
        if (songId.isNotBlank()) {
            streamUrlCache.remove(songId)
        }
    }

    /**
     * Clears in-memory stream cache.
     */
    fun clearCache() {
        synchronized(streamUrlCache) { streamUrlCache.clear() }
        JioSaavnStreams.clearBroken()
    }

    /**
     * Gives up on [url] for [songId], so the next [resolveStreamUrl] returns a lower bitrate or none.
     * Returns true when another version is worth trying (see [JioSaavnStreams.markBroken]).
     */
    fun giveUpOnFile(songId: String, url: String): Boolean {
        val isNews = JioSaavnStreams.markBroken(songId, url)
        if (isNews) removeCachedStreamUrl(songId)
        return isNews
    }

    /**
     * Resolves the best JioSaavn (or, for `yt_` songs, YouTube) stream URL for any [Song].
     * Throws [IllegalStateException] when there is none, so the caller can try YouTube.
     */
    suspend fun resolveStreamUrl(
        song: Song,
        downloadRepo: DownloadRepository? = null,
        apiService: MusicApi? = null
    ): String = withContext(Dispatchers.IO) {
        val songId = song.id.trim()
        if (songId.isBlank()) {
            throw IllegalArgumentException("Cannot resolve stream for song with blank ID: ${song.title}")
        }

        // 1. Local Download / Prefetch Cache. Checked before the in-memory cache so a song that
        // was streamed earlier and downloaded since plays from the file, not the old stream URL.
        if (downloadRepo != null) {
            val localPath = downloadRepo.getPrefetchedOrDownloadedPath(songId)
            if (!localPath.isNullOrBlank()) {
                putCachedStreamUrl(songId, localPath)
                return@withContext localPath
            }
        }

        // 2. In-Memory Cache (0ms hit). A cached local path whose file was deleted is dropped.
        getCachedStreamUrl(songId)?.let { cached ->
            val isLocalFile = cached.startsWith("/")
            if (isLocalFile && !java.io.File(cached).exists()) {
                removeCachedStreamUrl(songId)
            } else {
                return@withContext cached
            }
        }

        // 2.5 Direct YouTube Resolution (0ms JioSaavn bypass)
        if (songId.startsWith("yt_")) {
            val videoId = songId.removePrefix("yt_")
            val ytStreamUrl = YtMusicFallbackResolver.fetchAudioStreamUrl(videoId)
            if (!ytStreamUrl.isNullOrBlank()) {
                Log.d(TAG, "Direct YouTube stream resolved for $songId: $ytStreamUrl")
                putCachedStreamUrl(songId, ytStreamUrl)
                return@withContext ytStreamUrl
            }
            throw IllegalStateException("Track unavailable: YouTube stream could not be resolved for $songId")
        }

        // 3. Direct On-Device JioSaavn API by PID with 320kbps CDN Token Signing
        val endpoints = listOf(
            "https://www.jiosaavn.com/api.php?__call=song.getDetails&cc=in&_marker=0&_format=json&ctx=android&pids=$songId",
            "https://www.jiosaavn.com/api.php?__call=song.getDetails&cc=in&_marker=0&_format=json&ctx=web6dot0&pids=$songId"
        )
        for (detailsUrl in endpoints) {
            try {
                val req1 = Request.Builder()
                    .url(detailsUrl)
                    .header("User-Agent", USER_AGENT_MOBILE)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Origin", "https://www.jiosaavn.com")
                    .header("Referer", "https://www.jiosaavn.com/")
                    .build()
                val text1 = NetworkService.httpClient.newCall(req1).execute().use { it.body?.string().orEmpty().trim() }
                if (text1.startsWith("{")) {
                    val details = JSONObject(text1)
                    val songObj = details.optJSONObject(songId)
                        ?: if (details.length() == 1) details.optJSONObject(details.keys().next()) else null

                    if (songObj != null) {
                        val stream = streamFor(songId, songObj)
                        if (stream.url != null) {
                            Log.d(TAG, "Resolved direct stream for $songId: ${stream.url}")
                            putCachedStreamUrl(songId, stream.url)
                            return@withContext stream.url
                        }
                        // JioSaavn has the song but none of its files play. Searching would only
                        // find the same files again, so let the caller move on to YouTube.
                        if (stream.allBroken) throw noPlayableFile(song)
                    }
                } else {
                    Log.w(TAG, "Direct PID lookup response for $songId did not start with JSON: ${text1.take(120)}")
                }
            } catch (e: NoPlayableFileException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Direct PID lookup for $songId on $detailsUrl failed: ${e.message}")
            }
        }

        // 4. Multi-Query Search Fallback with CDN Token Signing
        var hasOnlyOtherSongs = false
        try {
            val queries = mutableListOf(
                "${song.displayTitle} ${song.artist}".trim(),
                song.displayTitle.trim(),
                "${song.displayTitle.replace(Regex("(?i)eeshu|eshu"), "eesu").replace(Regex("(?i)sh"), "s")} ${song.artist}".trim(),
                song.displayTitle.replace(Regex("[^a-zA-Z0-9 ]"), "").trim()
            ).distinct().filter { it.length >= 2 }

            for (qText in queries) {
                val encodedQuery = URLEncoder.encode(qText, "UTF-8")
                val searchUrl = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&ctx=android&api_version=4&p=1&n=8&q=$encodedQuery"
                val reqSearch = Request.Builder()
                    .url(searchUrl)
                    .header("User-Agent", USER_AGENT_MOBILE)
                    .header("Accept", "application/json, text/plain, */*")
                    .header("Origin", "https://www.jiosaavn.com")
                    .header("Referer", "https://www.jiosaavn.com/")
                    .build()
                val textSearch = NetworkService.httpClient.newCall(reqSearch).execute().use { it.body?.string().orEmpty().trim() }
                if (textSearch.startsWith("{")) {
                    val searchResp = JSONObject(textSearch)
                    val results = searchResp.optJSONArray("results")
                    if (results != null && results.length() > 0) {
                        // The top hit is often another song that shares a word, so only a result
                        // that really is this song may play under its name.
                        val hits = (0 until results.length()).mapNotNull { results.optJSONObject(it) }
                        val match = hits.firstOrNull { it.optString("id") == songId }
                            ?: CatalogMatch.pickSameRecording(song, hits.map { searchHitToSong(it) })
                                ?.let { picked -> hits.firstOrNull { it.optString("id") == picked.id } }
                        if (match != null) {
                            val stream = streamFor(songId, match)
                            if (stream.url != null) {
                                Log.d(TAG, "Search fallback resolved stream for ${song.title}: ${stream.url}")
                                putCachedStreamUrl(songId, stream.url)
                                return@withContext stream.url
                            }
                            if (stream.allBroken) throw noPlayableFile(song)
                        } else {
                            hasOnlyOtherSongs = true
                        }
                    }
                }
            }
        } catch (e: NoPlayableFileException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Search fallback stream resolution failed for ${song.title}: ${e.message}")
        }

        // 5. Backend Server Resolution Fallback. Skipped when the search answered without this song:
        // the server runs the same search and would hand back its first result, whatever it is.
        if (apiService != null && !hasOnlyOtherSongs) {
            try {
                val playResp = apiService.recordPlay(id = songId, artist = song.artist, title = song.title)
                val streamUrl = playResp.streamUrl
                if (!streamUrl.isNullOrBlank()) {
                    Log.d(TAG, "Resolved stream for $songId via backend server: $streamUrl")
                    putCachedStreamUrl(songId, streamUrl)
                    return@withContext streamUrl
                }
            } catch (e: Exception) {
                Log.e(TAG, "Backend server stream fallback failed for $songId: ${e.message}")
            }
        }

        throw IllegalStateException("Unable to resolve audio stream for song '${song.title}' ($songId) after all JioSaavn fallbacks")
    }

    /** JioSaavn knows the song, but every file it has for it failed. */
    private class NoPlayableFileException(message: String) : IllegalStateException(message)

    private fun noPlayableFile(song: Song) =
        NoPlayableFileException("No playable JioSaavn file for '${song.title}' (${song.id})")

    /** [url] is the best file that hasn't failed. [allBroken] means there were files, but all failed. */
    private class FoundStream(val url: String?, val allBroken: Boolean)

    /**
     * The best stream JioSaavn has for the song in [json]: 320 kbps unless JioSaavn says there is
     * none or it already failed, then 160. No extra request is made to check that a file exists,
     * since that would delay every song; a missing file is noticed when it fails to load.
     */
    private fun streamFor(songId: String, json: JSONObject): FoundStream {
        val bitrates = JioSaavnStreams.bitratesFor(JioSaavnStreams.has320(json))
        var foundAny = false
        fun firstWorking(urlAt: (Int) -> String?): String? {
            for (kbps in bitrates) {
                val url = urlAt(kbps)?.takeIf { it.isNotBlank() } ?: continue
                foundAny = true
                if (!JioSaavnStreams.isBroken(songId, url)) return url
            }
            return null
        }

        val encUrl = JioSaavnStreams.field(json, "encrypted_media_url")
        if (encUrl.isNotBlank()) {
            val url = firstWorking { decryptJioSaavnMediaUrl(encUrl, it) }
                ?: if (foundAny) null else firstWorking { fetchStreamAuthUrl(encUrl, it) }
            if (url != null) return FoundStream(url, allBroken = false)
        }
        if (!foundAny) {
            // The preview is a 96 kbps clip; the same file name without "_p" is the whole song.
            val preview = JioSaavnStreams.field(json, "media_preview_url")
            if (preview.startsWith("http")) {
                val full = preview.replace("preview.saavncdn.com", "aac.saavncdn.com")
                val url = firstWorking { JioSaavnStreams.atBitrate(full, it) }
                if (url != null) return FoundStream(url, allBroken = false)
            }
        }
        return FoundStream(null, allBroken = foundAny)
    }

    private fun searchHitToSong(json: JSONObject): Song {
        val more = json.optJSONObject("more_info")
        val artists = more?.optJSONObject("artistMap")?.optJSONArray("primary_artists")
        val artist = if (artists != null && artists.length() > 0) {
            (0 until artists.length()).joinToString(", ") { artists.optJSONObject(it)?.optString("name").orEmpty() }
        } else {
            listOf("primary_artists", "singers", "music").map { JioSaavnStreams.field(json, it) }
                .firstOrNull { it.isNotBlank() } ?: json.optString("subtitle", "")
        }
        return Song(
            id = json.optString("id", ""),
            title = unescapeHtml(json.optString("title", "").ifBlank { json.optString("song", "") }),
            artist = unescapeHtml(artist),
            duration = (JioSaavnStreams.field(json, "duration").toLongOrNull() ?: 0L) * 1000L,
            language = JioSaavnStreams.field(json, "language")
        )
    }

    private fun unescapeHtml(text: String): String = text.replace("&quot;", "\"")
        .replace("&#039;", "'").replace("&#39;", "'").replace("&amp;", "&")

    /**
     * Requests a signed CDN streaming URL at [kbps] from JioSaavn.
     */
    private fun fetchStreamAuthUrl(encUrl: String, kbps: Int): String? {
        val trimmed = encUrl.trim()
        if (trimmed.isBlank()) return null
        return try {
            val enc = URLEncoder.encode(trimmed, "UTF-8")
            val authUrl = "https://www.jiosaavn.com/api.php?__call=song.generateAuthToken&url=$enc&bitrate=$kbps&api_version=4&_format=json&ctx=android&_marker=0"
            val req = Request.Builder()
                .url(authUrl)
                .header("User-Agent", USER_AGENT_MOBILE)
                .header("Accept", "application/json, text/plain, */*")
                .header("Origin", "https://www.jiosaavn.com")
                .header("Referer", "https://www.jiosaavn.com/")
                .build()
            val text = NetworkService.httpClient.newCall(req).execute().use { it.body?.string().orEmpty().trim() }
            if (text.startsWith("{")) {
                val authResp = JSONObject(text)
                val streamUrl = authResp.optString("auth_url", "")
                if (streamUrl.isNotBlank() && streamUrl != "false") streamUrl else null
            } else {
                Log.w(TAG, "generateAuthToken response was not JSON: ${text.take(80)}")
                null
            }
        } catch (e: Exception) {
            Log.w(TAG, "fetchStreamAuthUrl failed: ${e.message}")
            null
        }
    }

    /**
     * Native 0ms DES-ECB Decryption helper using the JioSaavn key. The link comes back pointing at
     * the [kbps] version, which may not exist for every song (see [JioSaavnStreams]).
     */
    fun decryptJioSaavnMediaUrl(encryptedUrl: String, kbps: Int = 320): String? {
        val trimmed = encryptedUrl.trim()
        if (trimmed.isBlank()) return null
        return try {
            val keyBytes = "38346591".toByteArray(Charsets.UTF_8)
            val keySpec = SecretKeySpec(keyBytes, "DES")
            val cipher = try {
                Cipher.getInstance("DES/ECB/PKCS5Padding")
            } catch (_: Exception) {
                Cipher.getInstance("DES")
            }
            cipher.init(Cipher.DECRYPT_MODE, keySpec)
            val decodedBytes = try {
                java.util.Base64.getDecoder().decode(trimmed)
            } catch (_: Throwable) {
                try {
                    java.util.Base64.getUrlDecoder().decode(trimmed)
                } catch (_: Throwable) {
                    try {
                        val sanitized = trimmed.replace("-", "+").replace("_", "/")
                        val padLen = (4 - (sanitized.length % 4)) % 4
                        val padded = sanitized + "=".repeat(padLen)
                        java.util.Base64.getDecoder().decode(padded)
                    } catch (_: Throwable) {
                        try {
                            android.util.Base64.decode(trimmed, android.util.Base64.DEFAULT)
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }
            } ?: return null
            val decryptedBytes = cipher.doFinal(decodedBytes)
            val directUrl = String(decryptedBytes, Charsets.UTF_8).trim()
            if (directUrl.startsWith("http://") || directUrl.startsWith("https://")) {
                JioSaavnStreams.atBitrate(directUrl, kbps)
            } else null
        } catch (e: Exception) {
            Log.w(TAG, "decryptJioSaavnMediaUrl failed: ${e.message}")
            null
        }
    }
}
