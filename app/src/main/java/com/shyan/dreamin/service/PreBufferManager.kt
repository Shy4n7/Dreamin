package com.shyan.dreamin.service

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheWriter
import com.shyan.dreamin.data.service.JioSaavnStreams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * Loads the first 512 KB of the next songs into the Media3 cache, so that a skip starts at once. That is
 * about 13 seconds at 320 kbps. The bytes are used when the song plays, so only songs that never get
 * their turn cost extra data.
 *
 * This also happens on mobile data, unless the listener turned [preBufferOnMetered] off.
 */
@OptIn(UnstableApi::class)
object PreBufferManager {

    const val PRE_BUFFER_BYTES = 512L * 1024L

    enum class Result { READY, SKIPPED, FILE_MISSING }

    private const val PREFS = "dreamin_playback_prefs"
    private const val KEY_PRE_BUFFER_ON_METERED = "pre_buffer_on_metered"
    private val _preBufferOnMetered = MutableStateFlow(true)
    @Volatile private var settingLoaded = false

    /** Whether the next songs are also pre-buffered on mobile data (on by default). */
    val preBufferOnMetered: StateFlow<Boolean> = _preBufferOnMetered.asStateFlow()

    fun loadSettings(context: Context) {
        if (settingLoaded) return
        _preBufferOnMetered.value = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRE_BUFFER_ON_METERED, true)
        settingLoaded = true
    }

    fun setPreBufferOnMetered(context: Context, enabled: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PRE_BUFFER_ON_METERED, enabled).apply()
        _preBufferOnMetered.value = enabled
        settingLoaded = true
    }

    /**
     * Loads the start of [streamUrl] and stops as soon as the calling job is cancelled. It is also the
     * first to find out that a song's file is missing, while there is still time to pick another one.
     */
    suspend fun loadStart(context: Context, songId: String, streamUrl: String): Result = withContext(Dispatchers.IO) {
        if (!streamUrl.startsWith("http")) return@withContext Result.READY
        loadSettings(context)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        if (cm?.isActiveNetworkMetered == true && !_preBufferOnMetered.value) return@withContext Result.SKIPPED
        try {
            // Same URI and cache key the player will use (see MediaItemFactory), so the
            // pre-buffered bytes are actually found on the transition.
            val url = MediaCacheKeys.normalizeHttpUrl(streamUrl)
            val cacheKey = MediaCacheKeys.forStream(songId, url) ?: url
            if (ExoPlayerCacheManager.isPartiallyCached(context, cacheKey, PRE_BUFFER_BYTES)) return@withContext Result.READY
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
            Result.READY
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.d("PreBufferManager", "Pre-buffer skipped for $songId: ${e.message}")
            if (e.httpStatus() in JioSaavnStreams.MISSING_FILE_STATUSES) Result.FILE_MISSING else Result.SKIPPED
        }
    }
}
