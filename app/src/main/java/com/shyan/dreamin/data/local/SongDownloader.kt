package com.shyan.dreamin.data.local

import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.recommendation.IntelliMatchEngine
import com.shyan.dreamin.service.StreamResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Finds a song's file and saves it. However many songs are asked for, only a few are fetched at once. */
class SongDownloader(private val downloads: DownloadRepository, private val streams: StreamResolver) {

    /** Returns whether the song is on the phone afterwards. */
    suspend fun download(song: Song): Boolean = places.withPermit {
        val (title, artist) = IntelliMatchEngine.cleanTrackMetadata(song.title, song.artist)
        try {
            // Looked up under the original title, which still says which version it is.
            val result = streams.withPlayableFile(song) { url -> downloads.downloadSong(song.copy(title = title, artist = artist), url, original = song) }
            result.exceptionOrNull()?.let { android.util.Log.e(TAG, "Download failed for ${song.title}: ${it.message}") }
            result.isSuccess
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Download failed for ${song.title}: ${e.message}")
            false
        }
    }

    companion object {
        private const val TAG = "SongDownloader"
        /** More at once would leave too little of the connection for the song that is playing. */
        const val AT_ONCE = 3
        private val places = Semaphore(AT_ONCE)
    }
}
