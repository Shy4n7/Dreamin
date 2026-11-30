package com.shyan.dreamin.service

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Pre-seeds the first 512 KB (~30-40 seconds of audio) of the upcoming track into the
 * Media3 cache so the next transition starts instantly.
 *
 * Jobs are keyed by song id and only the song the service is about to play next is kept:
 * starting a pre-buffer cancels every other one. On a metered network nothing is
 * pre-buffered, so mobile data is only spent on songs that actually play.
 */
@OptIn(UnstableApi::class)
object PreBufferManager {

    const val PRE_BUFFER_BYTES = 512L * 1024L

    private val jobs = mutableMapOf<String, Job>()

    fun preBufferUpcomingStream(
        context: Context,
        songId: String,
        streamUrl: String,
        scope: CoroutineScope
    ) {
        if (streamUrl.isBlank() || streamUrl.startsWith("file://") || streamUrl.startsWith("/")) return
        synchronized(jobs) {
            if (jobs[songId]?.isActive == true) return
            jobs.values.forEach { it.cancel() }
            jobs.clear()
        }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        if (cm?.isActiveNetworkMetered == true) return

        val job = scope.launch(Dispatchers.IO) {
            try {
                if (ExoPlayerCacheManager.isPartiallyCached(context, streamUrl, PRE_BUFFER_BYTES)) {
                    return@launch
                }
                val dataSpec = DataSpec.Builder()
                    .setUri(Uri.parse(streamUrl))
                    .setPosition(0)
                    .setLength(PRE_BUFFER_BYTES)
                    .setKey(streamUrl)
                    .build()
                CacheWriter(ExoPlayerCacheManager.createCacheDataSource(context), dataSpec, null, null).cache()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.d("PreBufferManager", "Pre-buffer skipped for $songId: ${e.message}")
            } finally {
                synchronized(jobs) {
                    if (jobs[songId] === coroutineContext[Job]) jobs.remove(songId)
                }
            }
        }
        synchronized(jobs) { jobs[songId] = job }
    }

    /** Cancels every active pre-buffer. */
    fun cancel() {
        synchronized(jobs) {
            jobs.values.forEach { it.cancel() }
            jobs.clear()
        }
    }
}
