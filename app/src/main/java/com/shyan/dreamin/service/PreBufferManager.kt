package com.shyan.dreamin.service

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import com.shyan.dreamin.data.service.JioSaavnStreams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/**
 * Pre-seeds the first 512 KB (~30-40 seconds of audio) of the upcoming track into the
 * Media3 cache so the next transition starts instantly.
 *
 * Jobs are keyed by song id and only the song the service is about to play next is kept:
 * starting a pre-buffer cancels every other one. On a metered network nothing is
 * pre-buffered unless the listener turned on [preBufferOnMetered], so by default mobile
 * data is only spent on songs that actually play.
 *
 * It is also the first to find out that the next song's file is missing, while there is still time
 * to pick another one before the current song ends.
 */
@OptIn(UnstableApi::class)
object PreBufferManager {

    const val PRE_BUFFER_BYTES = 512L * 1024L

    private val jobs = mutableMapOf<String, Job>()

    private const val PREFS = "dreamin_playback_prefs"
    private const val KEY_PRE_BUFFER_ON_METERED = "pre_buffer_on_metered"
    private val _preBufferOnMetered = MutableStateFlow(false)
    @Volatile private var settingLoaded = false

    /** Whether the next song is also pre-buffered on mobile data (off by default). */
    val preBufferOnMetered: StateFlow<Boolean> = _preBufferOnMetered.asStateFlow()

    fun loadSettings(context: Context) {
        if (settingLoaded) return
        _preBufferOnMetered.value = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRE_BUFFER_ON_METERED, false)
        settingLoaded = true
    }

    fun setPreBufferOnMetered(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PRE_BUFFER_ON_METERED, enabled).apply()
        _preBufferOnMetered.value = enabled
        settingLoaded = true
    }

    fun preBufferUpcomingStream(
        context: Context,
        songId: String,
        streamUrl: String,
        scope: CoroutineScope,
        onFileMissing: () -> Unit = {}
    ) {
        if (streamUrl.isBlank() || streamUrl.startsWith("file://") || streamUrl.startsWith("/")) return
        synchronized(jobs) {
            if (jobs[songId]?.isActive == true) return
            jobs.values.forEach { it.cancel() }
            jobs.clear()
        }
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        loadSettings(context)
        if (cm?.isActiveNetworkMetered == true && !_preBufferOnMetered.value) return

        val job = scope.launch(Dispatchers.IO) {
            try {
                // Same URI and cache key the player will use (see MediaItemFactory), so the
                // pre-buffered bytes are actually found on the transition.
                val url = MediaCacheKeys.normalizeHttpUrl(streamUrl)
                val cacheKey = MediaCacheKeys.forStream(songId, url) ?: url
                if (ExoPlayerCacheManager.isPartiallyCached(context, cacheKey, PRE_BUFFER_BYTES)) {
                    return@launch
                }
                val dataSpec = DataSpec.Builder()
                    .setUri(Uri.parse(url))
                    .setPosition(0)
                    .setLength(PRE_BUFFER_BYTES)
                    .setKey(cacheKey)
                    .build()
                val writer = CacheWriter(ExoPlayerCacheManager.createCacheDataSource(context), dataSpec, null, null)
                // cache() is blocking; runInterruptible interrupts it when the job is cancelled,
                // so a skipped song stops downloading right away.
                runInterruptible { writer.cache() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.d("PreBufferManager", "Pre-buffer skipped for $songId: ${e.message}")
                if (e.httpStatus() in JioSaavnStreams.MISSING_FILE_STATUSES) onFileMissing()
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
