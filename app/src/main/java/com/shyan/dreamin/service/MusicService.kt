package com.shyan.dreamin.service

import com.shyan.dreamin.util.logIgnored
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.shyan.dreamin.MainActivity
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.local.UserPreferencesDataStore
import com.shyan.dreamin.data.queue.PlaybackQueueStore
import com.shyan.dreamin.data.queue.QueueTransitions
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.data.repository.CatalogRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

@UnstableApi
class CoilBitmapLoader(private val context: android.content.Context) : BitmapLoader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val imageLoader = ImageLoader(context)

    override fun supportsMimeType(mimeType: String): Boolean = true

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size)
        if (bitmap != null) {
            future.set(bitmap)
        } else {
            future.setException(IllegalArgumentException("Could not decode bitmap"))
        }
        return future
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val future = SettableFuture.create<Bitmap>()
        scope.launch {
            try {
                val request = ImageRequest.Builder(context)
                    .data(uri.toString())
                    .allowHardware(false) // Software bitmap required for RemoteViews/Notification
                    .size(512) // Notification and lock screen art never need the full-size image
                    .build()
                val result = (imageLoader.execute(request) as? SuccessResult)?.drawable
                val bitmap = (result as? BitmapDrawable)?.bitmap
                if (bitmap != null) {
                    future.set(bitmap)
                } else {
                    future.setException(IllegalStateException("Could not load bitmap from uri: $uri"))
                }
            } catch (e: Exception) {
                future.setException(e)
            }
        }
        return future
    }
}

class MusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var sleepTimer: SleepTimerController? = null
    private var isShuffleOn: Boolean = false
    private var favoriteJob: Job? = null
    private var isCurrentFavorite: Boolean = false
    private var queueController: QueueController? = null
    private var queuePersistence: QueuePersistence? = null
    private var streamResolver: StreamResolver? = null

    companion object {

        const val CUSTOM_COMMAND_FAVORITE = "com.shyan.dreamin.COMMAND_FAVORITE"
        const val CUSTOM_COMMAND_SHUFFLE = "com.shyan.dreamin.COMMAND_SHUFFLE"
        const val CUSTOM_COMMAND_SET_SLEEP_TIMER = "com.shyan.dreamin.COMMAND_SET_SLEEP_TIMER"
        const val CUSTOM_COMMAND_CANCEL_SLEEP_TIMER = "com.shyan.dreamin.COMMAND_CANCEL_SLEEP_TIMER"
        const val CUSTOM_COMMAND_SLEEP_END_OF_SONG = "com.shyan.dreamin.COMMAND_SLEEP_END_OF_SONG"
        const val EXTRA_SLEEP_TIMER_END_MS = "sleep_timer_end_ms"
        const val EXTRA_SLEEP_TIMER_END_OF_SONG = "sleep_timer_end_of_song"
    }

    private var wifiLock: android.net.wifi.WifiManager.WifiLock? = null

    @androidx.annotation.OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        // No thread priority change here: this is the main thread, and ExoPlayer already runs its
        // playback on its own audio-priority threads. Raising the main thread only made it
        // compete with the UI.

        AudioFxManager.init(applicationContext)
        AutoEqManager.init(applicationContext)

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

        // ⚡ ExoPlayer LRU Disk Cache: 512 MB disk cache for instant offline replay
        val universalDataSourceFactory = ExoPlayerCacheManager.createCacheDataSourceFactory(this)

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(true) // 32-bit float audio: dynamic headroom prevents DSP clipping
                    .setAudioOffloadSupportProvider(androidx.media3.exoplayer.audio.DefaultAudioOffloadSupportProvider(context))
                    .build()
            }
        }.apply {
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        }

        // High-stability buffer: 1000ms start, 2000ms rebuffer, 30s-120s buffer window + 30s back-buffer
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                30_000,  // Min buffer (30s)
                120_000, // Max buffer (120s)
                1_000,   // Buffer for playback start (1.0s)
                2_000    // Buffer for playback after rebuffer/seek (2.0s)
            )
            .setBackBuffer(30_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val trackSelectionParameters = androidx.media3.common.TrackSelectionParameters.Builder(this)
            .setAudioOffloadPreferences(
                androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.Builder()
                    .setAudioOffloadMode(androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED)
                    .build()
            )
            .build()

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(universalDataSourceFactory)
            )
            .build()

        player.trackSelectionParameters = trackSelectionParameters

        // Attach Hardware AudioFX Equalizer & BassBoost to ExoPlayer session
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFxManager.attachAudioSession(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateWifiLock(isPlaying)
            }

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                observeSongFavorite(
                    mediaItem?.mediaId,
                    mediaItem?.mediaMetadata?.title?.toString(),
                    mediaItem?.mediaMetadata?.artist?.toString()
                )
            }
        })
        AudioFxManager.attachAudioSession(player.audioSessionId)

        val downloadRepo = DownloadRepository(applicationContext, AppDatabase.getInstance(applicationContext).downloadDao())
        val resolver = StreamResolver(downloadRepo, NetworkService.api)
        streamResolver = resolver
        queueController = QueueController(
            context = applicationContext,
            player = player,
            scope = serviceScope,
            streamResolver = resolver,
            catalog = CatalogRepository(NetworkService.api),
            downloadRepo = downloadRepo
        ).also { it.start() }
        sleepTimer = SleepTimerController(
            player = player,
            scope = serviceScope,
            queueController = { queueController },
            publishExtras = { extras -> mediaSession?.setSessionExtras(extras) }
        ).also { it.start() }
        serviceScope.launch {
            PlaybackQueueStore.state
                .map { it.isShuffle }
                .distinctUntilChanged()
                .collect { shuffle ->
                    isShuffleOn = shuffle
                    updateCustomLayout()
                }
        }
        queuePersistence = QueuePersistence(
            player = player,
            prefs = UserPreferencesDataStore(applicationContext),
            scope = serviceScope
        ).also { it.start() }

        val forwardingPlayer = object : ForwardingPlayer(player) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun seekToNext() {
                queueController?.skipToNext()
            }

            override fun seekToNextMediaItem() {
                queueController?.skipToNext()
            }

            override fun seekToPrevious() {
                queueController?.skipToPrevious()
            }

            override fun seekToPreviousMediaItem() {
                queueController?.skipToPrevious()
            }
        }

        val sessionCallback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                    .add(SessionCommand(CUSTOM_COMMAND_FAVORITE, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_SHUFFLE, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_SET_SLEEP_TIMER, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_SLEEP_END_OF_SONG, Bundle.EMPTY))
                    .build()

                val availablePlayerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                    .add(Player.COMMAND_SEEK_TO_NEXT)
                    .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                    .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()

                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(availablePlayerCommands)
                    .setCustomLayout(listOf(buildFavoriteButton(isCurrentFavorite), buildShuffleButton(isShuffleOn)))
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                when (customCommand.customAction) {
                    CUSTOM_COMMAND_FAVORITE -> toggleCurrentFavorite()
                    CUSTOM_COMMAND_SHUFFLE -> PlaybackQueueStore.update { QueueTransitions.toggleShuffle(it) }
                    CUSTOM_COMMAND_SET_SLEEP_TIMER -> sleepTimer?.setEndTime(args.getLong(EXTRA_SLEEP_TIMER_END_MS, 0L))
                    CUSTOM_COMMAND_CANCEL_SLEEP_TIMER -> sleepTimer?.cancel()
                    CUSTOM_COMMAND_SLEEP_END_OF_SONG -> sleepTimer?.setEndOfSong()
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onPlaybackResumption(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = resumePlayback()
        }

        val sessionActivity = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaSession.Builder(this, forwardingPlayer)
            .setCallback(sessionCallback)
            .setBitmapLoader(CoilBitmapLoader(this))
            .setSessionActivity(sessionActivity)
            .build()

        player.currentMediaItem?.let { item ->
            observeSongFavorite(
                item.mediaId,
                item.mediaMetadata.title?.toString(),
                item.mediaMetadata.artist?.toString()
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    /**
     * 🛡️ Foreground Service Continuity Guard:
     * On Android 12+ (API 31+), if the system or Media3 attempts to startForeground from background
     * during edge-case state changes, catch and suppress ForegroundServiceStartNotAllowedException
     * to prevent fatal app crashes.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        try {
            super.onUpdateNotification(session, startInForegroundRequired)
        } catch (e: Exception) {
            android.util.Log.w("MusicService", "Suppressed foreground start notification exception in background: ${e.message}")
        }
    }

    private fun resumePlayback(): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        serviceScope.launch {
            try {
                val target = queuePersistence?.loadResumeTarget()
                val song = target?.song
                val resolver = streamResolver
                if (target == null || song == null || resolver == null) {
                    future.setException(IllegalStateException("No playback session to resume"))
                    return@launch
                }
                PlaybackQueueStore.publish(target.snapshot)
                val url = resolver.resolve(song)
                if (PlaybackQueueStore.state.value.currentSong?.id != song.id) {
                    future.setException(IllegalStateException("Queue changed while resuming"))
                    return@launch
                }
                future.set(
                    MediaSession.MediaItemsWithStartPosition(
                        listOf(MediaItemFactory.build(song, url)),
                        0,
                        target.positionMs
                    )
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                future.cancel(false)
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicService", "Playback resumption failed: ${e.message}")
                future.setException(e)
            }
        }
        return future
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        queuePersistence?.saveNow()
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    private fun updateWifiLock(isPlaying: Boolean) {
        try {
            if (isPlaying) {
                if (wifiLock == null) {
                    val wm = applicationContext.getSystemService(android.content.Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
                    val mode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        @Suppress("DEPRECATION")
                        android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    wifiLock = wm?.createWifiLock(mode, "Dreamin:StreamingWifiLock")?.apply { setReferenceCounted(false) }
                }
                wifiLock?.acquire()
            } else {
                if (wifiLock?.isHeld == true) {
                    wifiLock?.release()
                }
            }
        } catch (e: Exception) { e.logIgnored("MusicService") }
    }

    private fun buildFavoriteButton(isFavorite: Boolean): CommandButton {
        return CommandButton.Builder()
            .setDisplayName(if (isFavorite) "Favorited" else "Favorite")
            .setIconResId(
                if (isFavorite) com.shyan.dreamin.R.drawable.ic_heart
                else com.shyan.dreamin.R.drawable.ic_heart_outline
            )
            .setSessionCommand(SessionCommand(CUSTOM_COMMAND_FAVORITE, Bundle.EMPTY))
            .build()
    }

    private fun buildShuffleButton(isOn: Boolean): CommandButton {
        return CommandButton.Builder()
            .setDisplayName(if (isOn) "Shuffle on" else "Shuffle off")
            .setIconResId(
                if (isOn) com.shyan.dreamin.R.drawable.ic_shuffle_on
                else com.shyan.dreamin.R.drawable.ic_shuffle
            )
            .setSessionCommand(SessionCommand(CUSTOM_COMMAND_SHUFFLE, Bundle.EMPTY))
            .build()
    }

    private fun updateCustomLayout(isFavorite: Boolean = isCurrentFavorite) {
        isCurrentFavorite = isFavorite
        val session = mediaSession ?: return
        val layout = listOf(buildFavoriteButton(isFavorite), buildShuffleButton(isShuffleOn))
        for (controller in session.connectedControllers) {
            session.setCustomLayout(controller, layout)
        }
    }

    /**
     * The notification's heart. Handled here, not in the app's screen code, so it still works after
     * the app is swiped away while music keeps playing.
     */
    private fun toggleCurrentFavorite() {
        val song = PlaybackQueueStore.state.value.currentSong ?: return
        val wasFavorite = isCurrentFavorite
        updateCustomLayout(!wasFavorite)
        serviceScope.launch(Dispatchers.IO) {
            val repo = com.shyan.dreamin.data.local.FavoritesRepository(
                AppDatabase.getInstance(applicationContext).favoriteDao()
            )
            runCatching {
                if (wasFavorite) repo.removeFavoriteMatching(song) else repo.addFavorite(song)
            }.onFailure { android.util.Log.w("MusicService", "Favorite toggle failed: ${it.message}") }
        }
    }

    private fun observeSongFavorite(songId: String?, title: String?, artist: String?) {
        favoriteJob?.cancel()
        val sId = songId.orEmpty()
        val sTitle = title.orEmpty()
        val sArtist = artist.orEmpty()

        if (sId.isBlank() && sTitle.isBlank()) {
            updateCustomLayout(false)
            return
        }

        favoriteJob = serviceScope.launch {
            try {
                val dao = AppDatabase.getInstance(applicationContext).favoriteDao()
                dao.isFavorite(sId, sTitle, sArtist)
                    .flowOn(Dispatchers.IO)
                    .collect { isFav ->
                        updateCustomLayout(isFav)
                    }
            } catch (e: Exception) {
                android.util.Log.w("MusicService", "Error observing favorite status: ${e.message}")
            }
        }
    }

    override fun onDestroy() {
        favoriteJob?.cancel()
        favoriteJob = null
        queuePersistence?.saveBlocking()
        queuePersistence?.release()
        queuePersistence = null
        sleepTimer?.release()
        sleepTimer = null
        queueController?.release()
        queueController = null
        serviceScope.cancel()
        try {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
            wifiLock = null
        } catch (e: Exception) { e.logIgnored("MusicService") }
        AudioFxManager.release()
        mediaSession?.run { player.release(); release(); mediaSession = null }
        super.onDestroy()
    }
}
