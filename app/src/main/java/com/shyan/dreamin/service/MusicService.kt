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
import androidx.media3.common.MediaItem
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.shyan.dreamin.MainActivity
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.local.PlayDetailsDatabase
import com.shyan.dreamin.data.local.PlayHistoryRepository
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
                    .allowRgb565(false)
                    // Kept out of the memory cache, where this copy would replace the full cover.
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
                val result = (Coil.imageLoader(context).execute(request) as? SuccessResult)?.drawable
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

class MusicService : MediaLibraryService() {
    private var mediaSession: MediaLibrarySession? = null
    private var carLibrary: CarLibrary? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var sleepTimer: SleepTimerController? = null
    private var isShuffleOn: Boolean = false
    private var favoriteJob: Job? = null
    private var isCurrentFavorite: Boolean = false
    private var queueController: QueueController? = null
    private var queuePersistence: QueuePersistence? = null
    private var streamResolver: StreamResolver? = null
    private var playRecorder: PlayRecorder? = null

    companion object {

        const val CUSTOM_COMMAND_FAVORITE = "com.shyan.dreamin.COMMAND_FAVORITE"
        const val CUSTOM_COMMAND_SHUFFLE = "com.shyan.dreamin.COMMAND_SHUFFLE"
        const val CUSTOM_COMMAND_SET_SLEEP_TIMER = "com.shyan.dreamin.COMMAND_SET_SLEEP_TIMER"
        const val CUSTOM_COMMAND_CANCEL_SLEEP_TIMER = "com.shyan.dreamin.COMMAND_CANCEL_SLEEP_TIMER"
        const val CUSTOM_COMMAND_SLEEP_END_OF_SONG = "com.shyan.dreamin.COMMAND_SLEEP_END_OF_SONG"
        /**
         * The app's own skips. The player's next command is refused while the song after this one
         * isn't lined up yet, so a second quick skip did nothing.
         */
        const val CUSTOM_COMMAND_NEXT = "com.shyan.dreamin.COMMAND_NEXT"
        const val CUSTOM_COMMAND_PREVIOUS = "com.shyan.dreamin.COMMAND_PREVIOUS"
        const val EXTRA_SLEEP_TIMER_END_MS = "sleep_timer_end_ms"
        const val EXTRA_SLEEP_TIMER_END_OF_SONG = "sleep_timer_end_of_song"
        const val EXTRA_SLEEP_TIMER_START_MS = "sleep_timer_start_ms"
        const val EXTRA_SLEEP_TIMER_DONE_MS = "sleep_timer_done_ms"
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
        val catalog = CatalogRepository(NetworkService.api)
        carLibrary = CarLibrary(applicationContext, catalog, downloadRepo)
        queueController = QueueController(
            context = applicationContext,
            player = player,
            scope = serviceScope,
            streamResolver = resolver,
            catalog = catalog,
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

        playRecorder = PlayRecorder(
            player = player,
            queuedSong = { PlaybackQueueStore.state.value.currentSong },
            log = PlayHistoryRepository(
                AppDatabase.getInstance(applicationContext).playHistoryDao(),
                PlayDetailsDatabase.getInstance(applicationContext).dao()
            ),
            // Not the scope of the service: the last song is still being saved while the service goes away.
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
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

        val sessionCallback = object : MediaLibrarySession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                // Library commands let car screens (Android Auto) browse and search the library.
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                    .add(SessionCommand(CUSTOM_COMMAND_FAVORITE, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_SHUFFLE, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_SET_SLEEP_TIMER, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_CANCEL_SLEEP_TIMER, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_SLEEP_END_OF_SONG, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_NEXT, Bundle.EMPTY))
                    .add(SessionCommand(CUSTOM_COMMAND_PREVIOUS, Bundle.EMPTY))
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
                    CUSTOM_COMMAND_NEXT -> queueController?.skipToNext()
                    CUSTOM_COMMAND_PREVIOUS -> queueController?.skipToPrevious()
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }

            override fun onPlaybackResumption(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = resumePlayback()

            override fun onGetLibraryRoot(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<MediaItem>> {
                val library = carLibrary
                    ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_UNKNOWN))
                val rootParams = LibraryParams.Builder().setExtras(library.rootExtras()).build()
                return Futures.immediateFuture(LibraryResult.ofItem(library.root(), rootParams))
            }

            override fun onGetChildren(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                parentId: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryFuture<ImmutableList<MediaItem>> {
                val items = it.children(parentId)
                if (items == null) LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                else LibraryResult.ofItemList(ImmutableList.copyOf(CarMediaIds.page(items, page, pageSize)), params)
            }

            override fun onGetItem(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                mediaId: String
            ): ListenableFuture<LibraryResult<MediaItem>> = libraryFuture<MediaItem> {
                val item = it.item(mediaId)
                if (item == null) LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                else LibraryResult.ofItem(item, null)
            }

            override fun onSearch(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<Void>> {
                val library = carLibrary
                    ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_UNKNOWN))
                serviceScope.launch {
                    val count = runCatching { library.search(query).size }
                        .onFailure { e -> android.util.Log.w("MusicService", "Car search failed: ${e.message}") }
                        .getOrDefault(0)
                    session.notifySearchResultChanged(browser, query, count, params)
                }
                return Futures.immediateFuture(LibraryResult.ofVoid())
            }

            override fun onGetSearchResult(
                session: MediaLibrarySession,
                browser: MediaSession.ControllerInfo,
                query: String,
                page: Int,
                pageSize: Int,
                params: LibraryParams?
            ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = libraryFuture<ImmutableList<MediaItem>> {
                val items = it.search(query)
                LibraryResult.ofItemList(ImmutableList.copyOf(CarMediaIds.page(items, page, pageSize)), params)
            }

            override fun onSetMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
                startIndex: Int,
                startPositionMs: Long
            ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                // The app itself sends songs it has already resolved to a stream: play them as sent.
                if (mediaItems.all { it.localConfiguration != null }) {
                    return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
                }
                val picked = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
                    ?: return Futures.immediateFailedFuture(IllegalArgumentException("Nothing to play"))
                return playFromCar(picked, startPositionMs)
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>
            ): ListenableFuture<MutableList<MediaItem>> {
                if (mediaItems.all { it.localConfiguration != null }) {
                    return Futures.immediateFuture(mediaItems)
                }
                // A car or watch adding a song to the queue: put it next in the app's queue.
                val future = SettableFuture.create<MutableList<MediaItem>>()
                serviceScope.launch {
                    try {
                        val library = carLibrary
                        mediaItems.filter { it.localConfiguration == null }.forEach { item ->
                            val song = library?.selectionFor(item.mediaId)?.start ?: return@forEach
                            PlaybackQueueStore.update { QueueTransitions.playAfterCurrent(it, song) }
                        }
                        future.set(mediaItems.filter { it.localConfiguration != null }.toMutableList())
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        future.cancel(false)
                        throw e
                    } catch (e: Exception) {
                        future.setException(e)
                    }
                }
                return future
            }
        }

        val sessionActivity = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaLibrarySession.Builder(this, forwardingPlayer, sessionCallback)
            .setBitmapLoader(CacheBitmapLoader(CoilBitmapLoader(this)))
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

    /** Runs a library lookup off the binder call and hands its answer back as a future. */
    private fun <T : Any> libraryFuture(
        block: suspend (CarLibrary) -> LibraryResult<T>
    ): ListenableFuture<LibraryResult<T>> {
        val library = carLibrary
            ?: return Futures.immediateFuture(LibraryResult.ofError<T>(LibraryResult.RESULT_ERROR_UNKNOWN))
        val future = SettableFuture.create<LibraryResult<T>>()
        serviceScope.launch {
            try {
                future.set(block(library))
            } catch (e: kotlinx.coroutines.CancellationException) {
                future.cancel(false)
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicService", "Car library request failed: ${e.message}")
                future.set(LibraryResult.ofError<T>(LibraryResult.RESULT_ERROR_IO))
            }
        }
        return future
    }

    /**
     * A car screen or voice request picked [item]. Queue the list it came from, the way tapping a
     * song in the app does, and start the picked song.
     */
    private fun playFromCar(
        item: MediaItem,
        startPositionMs: Long
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
        serviceScope.launch {
            try {
                val library = carLibrary
                val resolver = streamResolver
                if (library == null || resolver == null) {
                    future.setException(IllegalStateException("Player is not ready"))
                    return@launch
                }
                val voiceQuery = item.requestMetadata.searchQuery
                val selection = if (item.mediaId.isBlank() || voiceQuery != null) {
                    library.selectionForVoice(voiceQuery)
                } else {
                    library.selectionFor(item.mediaId)
                }
                if (selection == null) {
                    future.setException(IllegalArgumentException("Nothing found to play"))
                    return@launch
                }
                val song = selection.start
                PlaybackQueueStore.clearHalt()
                PlaybackQueueStore.update {
                    QueueTransitions.replaceQueue(it, selection.songs, selection.fixedList, song)
                }
                val url = resolver.resolve(song)
                if (PlaybackQueueStore.state.value.currentSong?.id != song.id) {
                    future.setException(IllegalStateException("Queue changed while starting"))
                    return@launch
                }
                val position = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs.coerceAtLeast(0L)
                future.set(
                    MediaSession.MediaItemsWithStartPosition(
                        listOf(MediaItemFactory.build(song, url)),
                        0,
                        position
                    )
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                future.cancel(false)
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicService", "Car playback failed: ${e.message}")
                future.setException(e)
            }
        }
        return future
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
            .setDisplayName(if (isFavorite) "Favourited" else "Favourite")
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
        playRecorder?.release()
        playRecorder = null
        sleepTimer?.release()
        sleepTimer = null
        queueController?.release()
        queueController = null
        carLibrary = null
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
