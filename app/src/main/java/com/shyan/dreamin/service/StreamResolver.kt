package com.shyan.dreamin.service

import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.local.UnusableFileException
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.StreamInfo
import com.shyan.dreamin.data.network.MusicApi
import com.shyan.dreamin.data.service.AudioStreamResolver
import com.shyan.dreamin.data.service.YtMusicFallbackResolver
import java.util.concurrent.ConcurrentHashMap

class StreamResolver(
    private val downloadRepo: DownloadRepository,
    private val api: MusicApi
) {

    /**
     * Resolves [song] and hands the link to [use], moving on to the next version (320, then 160, then
     * YouTube) while the file turns out not to be there. Any other failure is returned as it is.
     */
    suspend fun <T> withPlayableFile(song: Song, use: suspend (String) -> Result<T>): Result<T> {
        while (true) {
            val url = resolve(song)
            val result = use(url)
            val isMissing = result.exceptionOrNull() is UnusableFileException
            // Each file is given up only once, so this ends.
            if (!isMissing || !AudioStreamResolver.giveUpOnFile(song.id, url)) return result
        }
    }

    suspend fun resolve(song: Song): String =
        findStream(song).also { url -> resolvedStreams[song.id] = StreamInfo.fromUrl(url) }

    private suspend fun findStream(song: Song): String {
        try {
            return AudioStreamResolver.resolveStreamUrl(song = song, downloadRepo = downloadRepo, apiService = api)
        } catch (e: IllegalStateException) {
            android.util.Log.w(TAG, "JioSaavn stream unavailable for '${song.title}', trying YouTube fallback")
        }

        val ytUrl = YtMusicFallbackResolver.resolveStreamUrl(song)
        if (!ytUrl.isNullOrBlank()) {
            AudioStreamResolver.putCachedStreamUrl(song.id, ytUrl)
            android.util.Log.d(TAG, "YouTube fallback stream resolved for '${song.title}'")
            return ytUrl
        }

        throw IllegalStateException("Track unavailable: '${song.title}' could not be streamed from JioSaavn or YouTube.")
    }

    companion object {
        private const val TAG = "StreamResolver"
        private val resolvedStreams = ConcurrentHashMap<String, StreamInfo>()

        /** Where the last link resolved for [songId] came from, or null when it wasn't resolved yet. */
        fun streamInfo(songId: String): StreamInfo? = resolvedStreams[songId]
    }
}
