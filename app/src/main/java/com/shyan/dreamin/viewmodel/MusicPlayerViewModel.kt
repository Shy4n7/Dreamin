package com.shyan.dreamin.viewmodel

import com.shyan.dreamin.data.model.primaryArtistOf
import com.shyan.dreamin.util.isOffline
import com.shyan.dreamin.util.isOnMeteredNetwork
import com.shyan.dreamin.util.logIgnored
import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.BackupException
import com.shyan.dreamin.data.local.BackupProblem
import com.shyan.dreamin.data.local.BackupRepository
import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.local.FavoritesRepository
import com.shyan.dreamin.data.local.PlayHistoryRepository
import com.shyan.dreamin.data.local.StatsRepository
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.network.LyricsService
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.data.queue.QueueOps
import com.shyan.dreamin.data.queue.QueuePosition
import com.shyan.dreamin.data.queue.PlaybackQueueStore
import com.shyan.dreamin.data.queue.QueueTransitions
import com.shyan.dreamin.data.queue.toQueueSnapshot
import com.shyan.dreamin.data.queue.withQueue
import com.shyan.dreamin.data.service.UpdateCheck
import com.shyan.dreamin.service.MediaItemFactory
import kotlinx.coroutines.flow.updateAndGet
import com.shyan.dreamin.service.MusicService
import androidx.media3.common.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import com.shyan.dreamin.data.recommendation.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

private val VM_RE_3 = Regex("""\s*[\(\[].*?[\)\]]""")

/** Returns this same list when no song needs the new poster, so callers can skip rebuilding state. */
private fun List<Song>.withPoster(songId: String, poster: String): List<Song> {
    if (none { it.id == songId && it.artworkUrl != poster }) return this
    return map { if (it.id == songId && it.artworkUrl != poster) it.copy(artworkUrl = poster) else it }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MusicPlayerViewModel(application: Application) : AndroidViewModel(application) {

    private companion object {
        const val SERVICE_CONNECT_DELAY_MS = 250L
        const val PAUSED_POLL_EXTRA_DELAY_MS = 400L
        const val COVERS_AHEAD = 4
        const val COVERS_BEHIND = 2
        const val LYRIC_LOOKUP_PAUSE_MS = 400L
        const val SEARCH_PAUSE_MS = 220L
        /** A filter waits a little longer than the search, so it never competes with typing. */
        const val FILTER_PAUSE_MS = 450L
        const val MOVIES_LISTED = 30
        const val SMALLEST_MOVIE = 2
        const val MOST_SEARCH_PAGES = 8
        const val POSTER_WAIT_MS = 150L
        const val MESSAGE_BUFFER = 4
        const val NIGHTS_KEPT_MS = 5_000L
        /** Leaves the start of the app to the songs and covers. */
        const val UPDATE_CHECK_DELAY_MS = 6_000L
        const val MATCHES_AT_ONCE = 5
        const val OFFLINE_TO_BRING = "You're offline. Connect to the internet, then"
        const val REMOVED_SETTLE_MS = 600L
        const val OWN_SONGS_LISTED = 100
    }

    private val appVisible = MutableStateFlow(true)
    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    // Position/duration update every 100ms — kept separate so HomeScreen never recomposes for it
    private val _progress = MutableStateFlow(PlaybackProgress())
    val progressFlow: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val api = NetworkService.api
    private val catalog = com.shyan.dreamin.data.repository.CatalogRepository(api)
    private val userPrefs = com.shyan.dreamin.data.local.UserPreferencesDataStore(getApplication<Application>())
    private val db = AppDatabase.getInstance(getApplication<Application>())
    private val historyRepo = PlayHistoryRepository(db.playHistoryDao())
    private val rewindRepo = com.shyan.dreamin.data.rewind.RewindRepository(
        db.playHistoryDao(), com.shyan.dreamin.data.local.PlayDetailsDatabase.getInstance(getApplication<Application>()).dao()
    )

    /** The nights with music, the newest first. Read only while the Library shows them. */
    val nights: StateFlow<List<com.shyan.dreamin.data.rewind.Night>?> =
        rewindRepo.nights.stateIn(viewModelScope, SharingStarted.WhileSubscribed(NIGHTS_KEPT_MS), null)
    val coverColors: StateFlow<Map<String, Int>> =
        rewindRepo.coverColors.stateIn(viewModelScope, SharingStarted.WhileSubscribed(NIGHTS_KEPT_MS), emptyMap())
    private val colorSearch = Mutex()
    private val favoritesRepo = FavoritesRepository(db.favoriteDao())
    private val statsRepo = StatsRepository(db.playHistoryDao())
    private val playlistRepo = com.shyan.dreamin.data.local.PlaylistRepository(db.playlistDao())
    val downloadRepo = DownloadRepository(getApplication(), db.downloadDao())
    private val streamResolver = com.shyan.dreamin.service.StreamResolver(downloadRepo, api)
    private val songDownloader = com.shyan.dreamin.data.local.SongDownloader(downloadRepo, streamResolver)
    private val downloadQueue = com.shyan.dreamin.service.DownloadQueue.get(getApplication())

    /** Many downloads at once, which go on without the app. Null while there are none. */
    val downloadPlan: StateFlow<DownloadPlan?> = downloadQueue.plan
    val isDownloadingPlan: StateFlow<Boolean> = downloadQueue.isDownloading
    val downloadSizes: StateFlow<Map<String, Long>> =
        downloadRepo.observeSizes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(NIGHTS_KEPT_MS), emptyMap())
    /** Downloads that were just removed. Their files stay until it is too late for Undo. */
    private val removedDownloads = MutableStateFlow<Set<String>>(emptySet())
    private val importMatchDao = db.importMatchDao()
    private val trackMatcher = com.shyan.dreamin.data.recommendation.TrackMatcher(
        importMatchDao,
        catalog = { query, language -> catalog.searchOnDevice(query, limit = 15, targetLanguage = language, rejectHindi = false) }
    )
    private val backupRepo = BackupRepository(getApplication(), db)

    private var isListenerAttached = false
    private var currentPlayJob: Job? = null
    private var pendingPause = false
    private val _messages = kotlinx.coroutines.flow.MutableSharedFlow<UiMessage>(
        extraBufferCapacity = MESSAGE_BUFFER,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
    )
    val messages: kotlinx.coroutines.flow.SharedFlow<UiMessage> = _messages
    private var searchJob: Job? = null
    /** The link from the first opening. Library doesn't offer the same one again. */
    private var broughtLink: String? = null
    private var bringJob: Job? = null
    /** Each import since the app was opened, by its playlist, to look for what is missing again. */
    private val imports = java.util.concurrent.ConcurrentHashMap<Long, Import>()

    /** [songs] are in the order of [tracks], with a null for each one that wasn't found. */
    private class Import(
        val tracks: List<com.shyan.dreamin.data.service.SpotifyImportedTrack>,
        val songs: Array<Song?>,
        val language: String
    )

    private var openPlaylistJob: Job? = null
    private var colorExtractJob: Job? = null
    private var artworkJob: Job? = null
    private var artworkSongId: String? = null
    private var lastColorUrl: String? = null
    private var lyricsSongId: String? = null
    private var lyricsJob: Job? = null
    private var artistJob: Job? = null
    private var albumJob: Job? = null
    private val dismissedSyncAlertPlaylists = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    private val unmatchableTrackSignatures = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Spotify artist of each unmatched import row, by its title, for the learning memory key. */
    private val unmatchedTrackArtists = java.util.concurrent.ConcurrentHashMap<String, String>()
    data class SearchCacheEntry(
        val songs: List<Song>,
        val albums: List<AlbumItem>,
        val hasMore: Boolean,
        val top: SearchTop,
        /** The film at the top, or the one that the song at the top is from. */
        val film: AlbumItem? = null
    )
    private val searchCache = android.util.LruCache<String, SearchCacheEntry>(30)
    private val lyricLines = com.shyan.dreamin.data.search.LyricLineSearch(catalog)
    private val latinNames = com.shyan.dreamin.data.search.LatinNames(lyricLines::titlesFor)
    private val artists = com.shyan.dreamin.data.repository.ArtistCatalog(catalog)
    private val heardLanguages = com.shyan.dreamin.data.local.HeardLanguages(getApplication<Application>())
    private val movieLists = android.util.LruCache<String, List<AlbumItem>>(20)
    private val artistLists = android.util.LruCache<String, List<ArtistItem>>(20)
    private var filterJob: Job? = null

    private fun PlayerUiState.resolvedCurrentIndex(): Int =
        QueueOps.resolveCurrentIndex(queue, currentSong?.id, currentQueueIndex)

    private fun updateQueueState(
        keepOriginalOrder: Boolean = true,
        transform: (PlayerUiState) -> PlayerUiState
    ) {
        val stored = PlaybackQueueStore.state.value
        val updated = _uiState.updateAndGet { transform(it.withQueue(stored)) }
        val originalOrder = if (keepOriginalOrder) stored.originalOrder else emptyList()
        PlaybackQueueStore.publish(updated.toQueueSnapshot().copy(originalOrder = originalOrder))
    }

    private fun playWithQueue(song: Song, items: List<Song>, playlistActive: Boolean) {
        PlaybackQueueStore.update { QueueTransitions.replaceQueue(it, items, playlistActive, song) }
        val snapshot = PlaybackQueueStore.state.value
        playSong(song, fromPlaylist = playlistActive, preserveQueue = true, queueIndex = snapshot.currentIndex)
    }

    fun isFavorite(favorites: List<Song>, song: Song?): Boolean {
        if (song == null) return false
        return favorites.any { f ->
            f.id == song.id || (f.title.isNotBlank() && f.title.equals(song.title, ignoreCase = true) && f.artist.equals(song.artist, ignoreCase = true))
        }
    }

    init {
        // Fire-and-forget warmup so the server is awake before the first search
        viewModelScope.launch(Dispatchers.IO) { runCatching { api.health() } }
        // Full-file prefetch was removed; drop files an older build left behind.
        viewModelScope.launch(Dispatchers.IO) { downloadRepo.purgePrefetchCache() }

        // Critical path: userName + theme must resolve before the app shows content.
        // Read both with first() on IO so the gate clears in <100ms, then keep collecting.
        viewModelScope.launch(Dispatchers.IO) {
            val name = userPrefs.userName.first()
            val session = userPrefs.lastSession.first()
            val searches = userPrefs.recentSearches.first()
            val lightBackground = userPrefs.lightBackground.first()
            val homeLayout = userPrefs.homeLayout.first()
            val isFirstOpening = isFirstOpening(hasUsedApp = name.isNotBlank() || session != null || searches.isNotEmpty())
            _uiState.update {
                it.copy(
                    userName = name,
                    lastSession = session,
                    recentSearches = searches,
                    lightBackgroundEnabled = lightBackground,
                    homeLayout = homeLayout,
                    isFirstOpening = isFirstOpening
                )
            }
            userPrefs.linkToBring()?.let { bring(it, isCarryingOn = true) }
            // Continue collecting for changes
            launch { userPrefs.userName.distinctUntilChanged().collect { n -> _uiState.update { it.copy(userName = n) } } }
            launch { userPrefs.lastSession.distinctUntilChanged().collect { s -> if (_uiState.value.currentSong == null) _uiState.update { it.copy(lastSession = s) } } }
            launch { userPrefs.recentSearches.distinctUntilChanged().collect { r -> _uiState.update { it.copy(recentSearches = r) } } }
            launch { userPrefs.seenNeeds.distinctUntilChanged().collect { seen -> _uiState.update { it.copy(seenNeeds = seen) } } }
            launch { userPrefs.lastBackupAt.distinctUntilChanged().collect { at -> _uiState.update { it.copy(lastBackupAt = at) } } }
            launch { userPrefs.lightBackground.distinctUntilChanged().collect { on -> _uiState.update { it.copy(lightBackgroundEnabled = on) } } }
        }

        viewModelScope.launch {
            PlaybackQueueStore.state.collect { snapshot ->
                _uiState.update { state ->
                    val synced = state.withQueue(snapshot)
                    if (synced.currentSong?.id == state.currentSong?.id) synced
                    else synced.copy(currentSongIsFavorite = isFavorite(state.favorites, synced.currentSong))
                }
            }
        }
        viewModelScope.launch { keepNearbyCoversLoaded() }
        viewModelScope.launch {
            PlaybackQueueStore.haltMessage.collect { message ->
                if (message != null) _uiState.update { it.copy(playbackState = PlaybackState.Error(message)) }
            }
        }
        viewModelScope.launch {
            PlaybackQueueStore.isExtending.collect { extending ->
                _uiState.update { it.copy(isFetchingUpNext = extending) }
            }
        }

        // Connecting binds MusicService, which builds ExoPlayer and the session. Doing that in the
        // same frames as the first screen made startup stutter, so it starts a moment later
        // (playing a song before then connects immediately).
        viewModelScope.launch {
            delay(SERVICE_CONNECT_DELAY_MS)
            connectToService()
        }
        loadChart()

        // Priority 2: Run all database warmups in parallel child coroutines on IO
        viewModelScope.launch(Dispatchers.IO) {
            delay(120) // Brief delay to yield main thread for 120 FPS first frame render
            launch { loadRecentlyPlayed() }
            launch { loadTopSongs() }
            launch { loadFavorites() }
            launch { loadStats() }
            launch { loadPlaylists() }
            launch { loadDownloads() }
        }
    }

    /** Switches Now Playing between the glass light background and the colour mesh. */
    fun toggleLightBackground() {
        val enabled = !_uiState.value.lightBackgroundEnabled
        viewModelScope.launch { userPrefs.saveLightBackground(enabled) }
    }

    /** What the person has just seen on the page behind Home's cat. */
    fun saveSeenNeeds(needs: List<Need>) {
        val keys = needs.map { it.key }.toSet()
        if (keys != _uiState.value.seenNeeds) viewModelScope.launch { userPrefs.saveSeenNeeds(keys) }
    }

    /** Moves, hides or brings back the parts of Home. */
    fun setHomeLayout(layout: HomeLayout) {
        _uiState.update { it.copy(homeLayout = layout) }
        viewModelScope.launch { userPrefs.saveHomeLayout(layout) }
    }

    /** Saves the name for Home's greeting. An empty one takes it away. */
    fun saveUserName(name: String) {
        val trimmed = name.trim()
        viewModelScope.launch {
            userPrefs.saveUserName(trimmed)
            if (trimmed.isEmpty()) return@launch
            runCatching {
                val deviceId = android.provider.Settings.Secure.getString(
                    getApplication<android.app.Application>().contentResolver,
                    android.provider.Settings.Secure.ANDROID_ID
                ) ?: ""
                api.registerUser(com.shyan.dreamin.data.model.RegisterRequest(name = trimmed, device_id = deviceId))
            }
        }
    }

    private fun loadRecentlyPlayed() {
        viewModelScope.launch {
            historyRepo.getRecentlyPlayed().distinctUntilChanged().collect { songs ->
                _uiState.update { it.copy(recentlyPlayed = songs) }
                // Throttle background poster resolution for top 5 recently played after initial render settles
                delay(3000L)
                songs.take(5).forEach { song ->
                    launch(Dispatchers.IO) { applyOfficialPoster(song, persistToHistory = true) }
                }
            }
        }
    }

    private fun loadTopSongs() {
        viewModelScope.launch {
            historyRepo.getTopSongs().distinctUntilChanged().collect { songs ->
                _uiState.update { it.copy(topSongs = songs) }
                // Throttle background poster resolution for top 5 top songs after initial render settles
                delay(4000L)
                songs.take(5).forEach { song ->
                    launch(Dispatchers.IO) { applyOfficialPoster(song, persistToHistory = true) }
                }
            }
        }
    }

    private var favoritesArtworkJob: Job? = null

    private fun loadFavorites() {
        viewModelScope.launch {
            favoritesRepo.observeAll().collect { songs ->
                _uiState.update { state ->
                    state.copy(
                        favorites = songs,
                        currentSongIsFavorite = state.currentSong?.let { curr ->
                            songs.any { s ->
                                s.id == curr.id || (s.title.isNotBlank() && s.title.equals(curr.title, ignoreCase = true) && s.artist.equals(curr.artist, ignoreCase = true))
                            }
                        } ?: false
                    )
                }
                // The artwork prefetch waits in its own job. Waiting here held back every later
                // favorites change for 5 seconds, so the list and the heart lagged behind taps.
                favoritesArtworkJob?.cancel()
                favoritesArtworkJob = launch {
                    delay(5000L)
                    com.shyan.dreamin.data.service.OfficialArtworkService.prefetchSongListArtworks(songs.take(8), viewModelScope) { id, poster ->
                        updateSongArtworkAcrossApp(id, poster)
                    }
                }
            }
        }
    }

    fun toggleFavorite() {
        val song = _uiState.value.currentSong ?: return
        toggleFavoriteFor(song)
    }

    fun toggleFavoriteFor(song: Song) {
        val matchingFav = _uiState.value.favorites.find {
            it.id == song.id || (it.title.isNotBlank() && it.title.equals(song.title, ignoreCase = true) && it.artist.equals(song.artist, ignoreCase = true))
        }
        val isFav = matchingFav != null || (_uiState.value.currentSong?.id == song.id && _uiState.value.currentSongIsFavorite)

        // Optimistically update currentSongIsFavorite immediately for instant UI feedback
        if (_uiState.value.currentSong?.id == song.id) {
            _uiState.update { it.copy(currentSongIsFavorite = !isFav) }
        }

        viewModelScope.launch {
            if (isFav) {
                if (matchingFav != null) {
                    favoritesRepo.removeFavorite(matchingFav.id)
                }
                favoritesRepo.removeFavorite(song.id)
            } else {
                favoritesRepo.addFavorite(song)
            }
        }
    }

    private fun loadStats() {
        // Throttle: only recompute stats when the count actually changes, not on every row insert
        viewModelScope.launch {
            statsRepo.weeklyStatsFlow()
                .distinctUntilChanged()
                .collect { stats -> _uiState.update { it.copy(listeningStats = stats) } }
        }
    }

    private var checkedSpotifyPlaylists: List<Triple<Long, String?, Int>> = emptyList()
    private var spotifyCheckJob: Job? = null

    private fun loadPlaylists() {
        viewModelScope.launch {
            playlistRepo.observePlaylists().collect { lists ->
                // Load artworks from DB without CPU-heavy synchronous palette extraction on startup
                val artworks = withContext(Dispatchers.IO) {
                    lists.associate { playlist ->
                        val arts = playlistRepo.getFirstFourArtworks(playlist.id)
                        playlist.id to arts
                    }
                }
                _uiState.update { it.copy(playlists = lists, playlistArtworks = artworks) }
                // This runs for every change to any playlist, also for a new cover. Asking Spotify again
                // only makes sense when a linked playlist was added or got other songs.
                val linked = lists.filter { !it.spotifyPlaylistId.isNullOrBlank() }
                    .map { Triple(it.id, it.spotifyPlaylistId, it.songCount) }
                if (linked != checkedSpotifyPlaylists) {
                    checkedSpotifyPlaylists = linked
                    checkSpotifyPlaylistsForUpdates(lists)
                }
            }
        }
    }

    private suspend fun saveImageToInternalStorage(uri: android.net.Uri): String = withContext(Dispatchers.IO) {
        try {
            val app = getApplication<Application>()
            val coversDir = java.io.File(app.filesDir, "playlist_covers")
            if (!coversDir.exists()) coversDir.mkdirs()
            val file = java.io.File(coversDir, "cover_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}.jpg")
            app.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            file.absolutePath
        } catch (e: Exception) {
            android.util.Log.e("MusicVM", "Failed to save cover image: ${e.message}")
            uri.toString()
        }
    }

    fun createPlaylist(name: String, coverUri: android.net.Uri? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val savedCover = if (coverUri != null) saveImageToInternalStorage(coverUri) else null
            playlistRepo.createPlaylist(name.trim(), coverUrl = savedCover)
        }
    }

    fun updatePlaylistCover(playlistId: Long, coverUri: android.net.Uri?) {
        viewModelScope.launch {
            val savedCover = if (coverUri != null) saveImageToInternalStorage(coverUri) else null
            playlistRepo.updatePlaylistCover(playlistId, savedCover)
        }
    }

    fun saveQueueAsPlaylist(name: String) {
        val songs = _uiState.value.queue
        if (songs.isEmpty()) return
        viewModelScope.launch {
            val playlistId = playlistRepo.createPlaylist(name.trim())
            playlistRepo.addSongs(playlistId, songs)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepo.deletePlaylist(playlistId)
            if (_uiState.value.openPlaylistId == playlistId) {
                _uiState.update { it.copy(openPlaylistId = null, openPlaylistSongs = emptyList()) }
            }
        }
    }

    fun renamePlaylist(playlistId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { playlistRepo.renamePlaylist(playlistId, name.trim()) }
    }

    /** The song ids of the open playlist as the person dragged them, until that order is saved. */
    private var unsavedOrder: List<String>? = null

    fun openPlaylist(playlistId: Long) {
        val coverArt = _uiState.value.playlists.find { it.id == playlistId }?.coverUrl
            ?: _uiState.value.playlistArtworks[playlistId]?.firstOrNull()
        if (!coverArt.isNullOrBlank()) {
            val cached = com.shyan.dreamin.data.service.PaletteMemoryCache.getCachedTriad(coverArt)
            if (cached != null) {
                com.shyan.dreamin.data.service.PaletteMemoryCache.putTriad("playlist_$playlistId", cached)
            }
        }
        _uiState.update { it.copy(openPlaylistId = playlistId) }
        openPlaylistJob?.cancel()
        unsavedOrder = null
        openPlaylistJob = viewModelScope.launch {
            playlistRepo.observeSongs(playlistId).collect { saved ->
                // A cover that arrives during a drag sends the list again, still in the old order.
                val songs = unsavedOrder?.let(saved::inOrderOf) ?: saved
                _uiState.update { it.copy(openPlaylistSongs = songs) }
                com.shyan.dreamin.data.service.OfficialArtworkService.prefetchSongListArtworks(songs, viewModelScope) { id, poster ->
                    updateSongArtworkAcrossApp(id, poster)
                }
            }
        }
    }

    fun closePlaylist() {
        _uiState.update { it.copy(openPlaylistId = null, openPlaylistSongs = emptyList()) }
    }

    fun resetSpotifyImportState() {
        _uiState.update { it.copy(spotifyImportState = SpotifyImportState.Idle) }
    }

    fun checkClipboardForSpotifyLink(context: Context) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
            val clip = clipboard.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val text = clip.getItemAt(0)?.text?.toString()?.trim()
                if (!text.isNullOrBlank() && com.shyan.dreamin.data.service.SpotifyImportService.looksLikePlaylistLink(text)) {
                    if (text != _uiState.value.detectedSpotifyClipboardUrl) {
                        viewModelScope.launch {
                            val service = com.shyan.dreamin.data.service.SpotifyImportService
                            val link = service.linkIn(text)
                            if (link == broughtLink) return@launch
                            val id = if (service.isShortLink(link)) null else service.resolvePlaylistId(link)
                            if (id == null || !playlistRepo.hasSpotifyPlaylist(id)) _uiState.update { it.copy(detectedSpotifyClipboardUrl = text) }
                        }
                    }
                }
            }
        } catch (e: Exception) { e.logIgnored("MusicPlayerViewModel") }
    }

    fun dismissDetectedSpotifyLink() {
        _uiState.update { it.copy(detectedSpotifyClipboardUrl = null) }
    }

    fun checkClipboardForYouTubeLink(context: Context) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager ?: return
            val clip = clipboard.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val text = clip.getItemAt(0)?.text?.toString()?.trim()
                if (!text.isNullOrBlank()) {
                    val videoId = com.shyan.dreamin.data.service.YouTubeTrackResolver.extractVideoId(text)
                    if (videoId != null && text != _uiState.value.detectedYouTubeClipboardUrl) {
                        _uiState.update { it.copy(detectedYouTubeClipboardUrl = text) }
                        viewModelScope.launch {
                            val track = com.shyan.dreamin.data.service.YouTubeTrackResolver.resolveTrackFromVideoId(videoId)
                            if (track != null) {
                                _uiState.update { it.copy(detectedYouTubeTrack = track) }
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) { e.logIgnored("MusicPlayerViewModel") }
    }

    fun dismissDetectedYouTubeLink() {
        _uiState.update { it.copy(detectedYouTubeClipboardUrl = null, detectedYouTubeTrack = null) }
    }

    fun playDetectedYouTubeTrack() {
        val track = _uiState.value.detectedYouTubeTrack
        val url = _uiState.value.detectedYouTubeClipboardUrl
        dismissDetectedYouTubeLink()
        if (track != null) {
            playSong(track)
        } else if (!url.isNullOrBlank()) {
            val videoId = com.shyan.dreamin.data.service.YouTubeTrackResolver.extractVideoId(url)
            if (videoId != null) {
                viewModelScope.launch {
                    val resolved = com.shyan.dreamin.data.service.YouTubeTrackResolver.resolveTrackFromVideoId(videoId)
                    if (resolved != null) {
                        playSong(resolved)
                    }
                }
            }
        }
    }

    fun checkClipboard(context: Context) {
        checkClipboardForSpotifyLink(context)
        checkClipboardForYouTubeLink(context)
    }

    fun importSpotifyPlaylist(url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(detectedSpotifyClipboardUrl = null) }
            importFromSpotify(url) { state -> _uiState.update { it.copy(spotifyImportState = state) } }
        }
    }

    /** Runs until the playlist is there or can't be, and tells [publish] how it goes. */
    private suspend fun importFromSpotify(url: String, publish: (SpotifyImportState) -> Unit) {
        withContext(Dispatchers.IO) {
            publish(SpotifyImportState.FetchingMetadata(url))

            val playlistId = com.shyan.dreamin.data.service.SpotifyImportService.resolvePlaylistId(url)
            if (playlistId == null) {
                // A short link needs the network to open; when that fails the link itself may be fine.
                val message = if (com.shyan.dreamin.data.service.SpotifyImportService.isShortLink(url)) {
                    "Couldn't open that Spotify link. Check your connection and try again."
                } else {
                    "Invalid Spotify playlist URL. Please check the link."
                }
                publish(SpotifyImportState.Error(message))
                return@withContext
            }

            val details = com.shyan.dreamin.data.service.SpotifyImportService.fetchPlaylistDetails(playlistId, getApplication())
            if (details == null || details.tracks.isEmpty()) {
                publish(SpotifyImportState.Error("Could not fetch playlist tracks. Make sure the Spotify playlist is public."))
                return@withContext
            }

            processTrackMatching(details.title, details.coverUrl, details.tracks, spotifyPlaylistId = playlistId, publish = publish)
        }
    }

    /** True on a new install. Whoever updates, or has music here already, never sees the first opening. */
    private suspend fun isFirstOpening(hasUsedApp: Boolean): Boolean = try {
        if (userPrefs.isFirstOpeningDone()) {
            false
        } else {
            val app = getApplication<Application>()
            val installed = app.packageManager.getPackageInfo(app.packageName, 0)
            val isNew = isNewInstall(installed.firstInstallTime, installed.lastUpdateTime, hasUsedApp) {
                db.playlistDao().getPlaylists().isNotEmpty() || db.favoriteDao().getAll().isNotEmpty()
            }
            if (!isNew) userPrefs.saveFirstOpeningDone()
            isNew
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.logIgnored("FirstOpening")
        false
    }

    fun finishFirstOpening() {
        val isStillComing = bringJob?.isActive == true
        _uiState.update { it.copy(isFirstOpening = false, bringing = if (isStillComing) it.bringing else SpotifyImportState.Idle, bringProblem = null, backupProblem = null) }
        viewModelScope.launch {
            userPrefs.saveFirstOpeningDone()
            // A link that failed for want of internet is kept, but not for someone who starts without it.
            if (isStillComing) notifyOnceShown("Your playlist shows up here when it's ready") else userPrefs.saveLinkToBring(null)
        }
    }

    /** Messages need a page that shows them, and Home comes a moment after the first opening goes. */
    private suspend fun waitForMessages() {
        _messages.subscriptionCount.first { it > 0 }
    }

    private suspend fun notifyOnceShown(text: String) {
        waitForMessages()
        notify(text)
    }

    private fun showBringProblem(problem: String) = _uiState.update { it.copy(bringProblem = problem) }

    fun showBackupProblem(problem: String) = _uiState.update { it.copy(backupProblem = problem) }

    /** Brings the playlist behind a copied link, or says what is wrong with it. */
    fun bringPlaylist(copied: String) {
        val service = com.shyan.dreamin.data.service.SpotifyImportService
        val link = service.linkIn(copied)
        val problem = when {
            copied.isBlank() -> "Nothing is copied yet. Copy a playlist's link in Spotify, then"
            service.linkProblem(link) != null -> service.linkProblem(link)
            getApplication<Application>().isOffline() -> OFFLINE_TO_BRING
            else -> null
        }
        if (problem != null) return showBringProblem(problem)
        bring(link, isCarryingOn = false)
    }

    /**
     * Keeps the [link] until its playlist is there, so an app that was closed midway carries on the next
     * time. The import goes on behind Home when someone doesn't wait for it.
     */
    private fun bring(link: String, isCarryingOn: Boolean) {
        if (bringJob?.isActive == true) return
        broughtLink = link
        bringJob = viewModelScope.launch {
            val app = getApplication<Application>()
            if (isCarryingOn) {
                if (app.isOffline()) return@launch
                val id = com.shyan.dreamin.data.service.SpotifyImportService.resolvePlaylistId(link)
                if (id != null && playlistRepo.hasSpotifyPlaylist(id)) return@launch userPrefs.saveLinkToBring(null)
            }
            userPrefs.saveLinkToBring(link)
            _uiState.update { it.copy(bringProblem = null) }
            var last: SpotifyImportState = SpotifyImportState.Idle
            importFromSpotify(link) { state ->
                last = state
                _uiState.update { it.copy(bringing = state) }
            }
            val result = last
            val isOffline = app.isOffline()
            if (result is SpotifyImportState.Success || !isOffline) userPrefs.saveLinkToBring(null)
            val isOnFirstPage = _uiState.value.isFirstOpening
            if (result is SpotifyImportState.Success) {
                if (!isOnFirstPage) {
                    waitForMessages()
                    notifyHowMany(result)
                }
            } else {
                val problem = if (isOffline) OFFLINE_TO_BRING else (result as? SpotifyImportState.Error)?.message ?: "Couldn't bring this playlist"
                if (isOnFirstPage) showBringProblem(problem)
                else notifyOnceShown(if (isOffline) "You're offline. Your playlist comes the next time you open Dreamin online." else problem)
            }
            if (result !is SpotifyImportState.Success || !isOnFirstPage) _uiState.update { it.copy(bringing = SpotifyImportState.Idle) }
        }
    }

    /** Adds what is in a backup file and goes on to Home, or says why the file doesn't work. */
    fun bringBackup(file: android.net.Uri) {
        viewModelScope.launch {
            val (text, isRestored) = restoredFrom(file)
            if (isRestored) {
                finishFirstOpening()
                notifyOnceShown(text)
            } else {
                showBackupProblem(text)
            }
        }
    }

    private fun unmatchableSignature(playlistId: Long, track: com.shyan.dreamin.data.service.SpotifyImportedTrack): String {
        val (baseTitle, _) = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.decomposeTitle(track.title)
        val primaryArtist = track.artist.split(",", "&", "feat.", "ft.", "/", ";").firstOrNull()?.trim() ?: ""
        return "$playlistId|${baseTitle.lowercase().trim()}|${primaryArtist.lowercase().trim()}"
    }

    private suspend fun processTrackMatching(
        title: String,
        coverUrl: String,
        tracks: List<com.shyan.dreamin.data.service.SpotifyImportedTrack>,
        spotifyPlaylistId: String? = null,
        publish: (SpotifyImportState) -> Unit
    ) {
        val playlistLang = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.detectDominantPlaylistLanguage(tracks, title)
        android.util.Log.d("MusicVM", "Inferred dominant playlist language for '$title': $playlistLang")

        val total = tracks.size
        val matchedArray = arrayOfNulls<Song>(total)
        val suggestedArray = arrayOfNulls<Song>(total)
        val progressCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val matchedCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val semaphore = Semaphore(MATCHES_AT_ONCE)
        val queryCache = java.util.concurrent.ConcurrentHashMap<String, List<Song>>()

        kotlinx.coroutines.coroutineScope {
            tracks.forEachIndexed { index, track ->
                launch(Dispatchers.IO) {
                    try {
                        semaphore.withPermit {
                            val (matched, suggestion) = trackMatcher.match(track, playlistLang, queryCache)
                            if (matched != null) {
                                val finalArtwork = when {
                                    track.artworkUrl.isNotBlank() -> track.artworkUrl
                                    matched.artworkUrl.isNotBlank() -> matched.artworkUrl
                                    else -> ""
                                }
                                val songWithArt = matched.copy(artworkUrl = finalArtwork)
                                matchedArray[index] = songWithArt
                                matchedCounter.incrementAndGet()
                            } else if (suggestion != null) {
                                suggestedArray[index] = suggestion
                            }
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("MusicVM", "Failed to match track: ${track.title} - ${e.message}")
                    } finally {
                        val currDone = progressCounter.incrementAndGet()
                        val currMatched = matchedCounter.get()
                        if (currDone % 3 == 0 || currDone == total) {
                            publish(
                                SpotifyImportState.MatchingTracks(
                                    playlistTitle = title,
                                    coverUrl = coverUrl,
                                    currentTrackIndex = currDone,
                                    totalTracks = total,
                                    matchedCount = currMatched,
                                    currentTrackName = track.title,
                                    currentTrackArtist = track.artist,
                                    currentArtworkUrl = track.artworkUrl
                                )
                            )
                        }
                    }
                }
            }
        }

        // Two Spotify rows (the same track twice, or an original and a remaster) can match one catalog
        // song; insert it once.
        val matchedSongs = matchedArray.filterNotNull().distinctBy { it.id }
        val unmatchedTracks = tracks.mapIndexedNotNull { index, originalTrack ->
            if (matchedArray[index] == null) {
                originalTrack.copy(suggestedCandidate = suggestedArray[index])
            } else null
        }
        unmatchedTracks.forEach { unmatchedTrackArtists[it.title] = it.artist }

        if (matchedSongs.isEmpty()) {
            publish(SpotifyImportState.Error(
                if (trackMatcher.needsRest) "That's too many songs in a row for now. Try again in a few minutes." else "None of its songs were found. Try again, or paste another playlist."
            ))
            return
        }

        val newPlaylistId = playlistRepo.createPlaylist(
            name = title,
            coverUrl = coverUrl.takeIf { it.isNotBlank() },
            spotifyPlaylistId = spotifyPlaylistId
        )
        // Songs that just weren't found are not news from Spotify.
        unmatchedTracks.forEach { unmatchableTrackSignatures.add(unmatchableSignature(newPlaylistId, it)) }
        playlistRepo.addSongs(newPlaylistId, matchedSongs)
        imports[newPlaylistId] = Import(tracks, matchedArray, playlistLang)

        // Preload first batch of high-resolution cinematic covers in background
        val appCtx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            matchedSongs.take(30).forEach { s ->
                if (s.displayArtworkUrl.isNotBlank()) {
                    try {
                        val req = coil.request.ImageRequest.Builder(appCtx)
                            .data(s.displayArtworkUrl)
                            .build()
                        coil.Coil.imageLoader(appCtx).enqueue(req)
                    } catch (e: Exception) { e.logIgnored("MusicPlayerViewModel") }
                }
            }
        }

        publish(
            SpotifyImportState.Success(
                playlistId = newPlaylistId,
                playlistTitle = title,
                matchedCount = matchedSongs.size,
                totalTracks = total,
                coverUrl = coverUrl,
                matchedSongs = matchedSongs,
                unmatchedTracks = unmatchedTracks,
                spotifyPlaylistId = spotifyPlaylistId,
                secondLook = laterText(unmatchedTracks.size)
            )
        )
    }

    /** Null, unless songs are missing only because too many were asked for in a row. */
    private fun laterText(missing: Int): String? = when {
        missing == 0 || !trackMatcher.needsRest -> null
        missing == 1 -> "1 song is left. Try it again in a few minutes."
        else -> "$missing songs are left. Try them again in a few minutes."
    }

    /** Looks for the missing songs of an import once more, and puts what turns up in its own place. */
    fun findMissingAgain(before: SpotifyImportState.Success) {
        val imported = imports[before.playlistId]
        if (before.isLookingAgain || imported == null) return
        viewModelScope.launch {
            if (getApplication<Application>().isOffline()) return@launch showImport(before.copy(secondLook = "You're offline. Connect to the internet, then try again."))
            showImport(before.copy(isLookingAgain = true, secondLook = null))
            showImport(lookAgain(before, imported))
        }
    }

    private suspend fun lookAgain(before: SpotifyImportState.Success, imported: Import): SpotifyImportState.Success = withContext(Dispatchers.IO) {
        val permits = Semaphore(MATCHES_AT_ONCE)
        kotlinx.coroutines.coroutineScope {
            imported.tracks.forEachIndexed { index, track ->
                if (imported.songs[index] == null) launch { permits.withPermit { imported.songs[index] = trackMatcher.match(track, imported.language).song } }
            }
        }
        val known = playlistRepo.getSongs(before.playlistId).map { it.id }
        val wanted = imported.songs.filterNotNull().distinctBy { it.id }
        val found = wanted.filterNot { song -> before.matchedSongs.any { it.id == song.id } || song.id in known }
        if (found.isNotEmpty()) {
            playlistRepo.addSongs(before.playlistId, found, startPosition = playlistRepo.nextPosition(before.playlistId))
            // Someone who changed the playlist meanwhile keeps their own order.
            if (known == before.matchedSongs.map { it.id }) playlistRepo.updateSongPositions(before.playlistId, wanted.map { it.id })
        }
        val missing = before.unmatchedTracks.filter { track -> imported.tracks.indices.any { imported.songs[it] == null && imported.tracks[it].title == track.title && imported.tracks[it].artist == track.artist } }
        before.copy(
            matchedCount = wanted.size,
            matchedSongs = wanted,
            unmatchedTracks = missing,
            isLookingAgain = false,
            secondLook = laterText(missing.size) ?: if (found.isEmpty()) "Still not found. Sync the playlist later to try again." else null
        )
    }

    /** Shows [imported] wherever it is on screen now, or says how it went when it isn't. */
    private fun showImport(imported: SpotifyImportState.Success) {
        val state = _uiState.value
        when {
            (state.bringing as? SpotifyImportState.Success)?.playlistId == imported.playlistId -> _uiState.update { it.copy(bringing = imported) }
            (state.spotifyImportState as? SpotifyImportState.Success)?.playlistId == imported.playlistId -> _uiState.update { it.copy(spotifyImportState = imported) }
            !imported.isLookingAgain -> notifyHowMany(imported)
        }
    }

    private fun notifyHowMany(imported: SpotifyImportState.Success) {
        val text = "${imported.playlistTitle} is here, ${imported.matchedCount} of ${imported.totalTracks} songs found"
        if (imported.unmatchedTracks.isEmpty()) notify(text) else notify(imported.secondLook ?: text, "Try again") { findMissingAgain(imported) }
    }

    fun resolveAndAddUnmatchedTrack(
        playlistId: Long,
        unmatchedTrack: com.shyan.dreamin.data.service.SpotifyImportedTrack,
        replacementSong: Song
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            playlistRepo.addSong(playlistId, replacementSong, playlistRepo.nextPosition(playlistId))

            _uiState.update { state ->
                val success = state.spotifyImportState as? SpotifyImportState.Success ?: return@update state
                val updatedUnmatched = success.unmatchedTracks.filterNot { it.title == unmatchedTrack.title && it.artist == unmatchedTrack.artist }
                val updatedMatched = success.matchedSongs + replacementSong
                state.copy(
                    spotifyImportState = success.copy(
                        matchedCount = success.matchedCount + 1,
                        matchedSongs = updatedMatched,
                        unmatchedTracks = updatedUnmatched
                    ),
                    openPlaylistSongs = if (state.openPlaylistId == playlistId) updatedMatched else state.openPlaylistSongs
                )
            }
        }
    }

    fun dismissSpotifySyncAlert(playlistId: Long) {
        dismissedSyncAlertPlaylists.add(playlistId)
        _uiState.update { state ->
            state.copy(spotifySyncAlerts = state.spotifySyncAlerts.filterNot { it.playlistId == playlistId })
        }
    }

    fun unlinkSpotifyPlaylist(playlistId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            playlistRepo.updateSpotifyPlaylistId(playlistId, null)
            dismissedSyncAlertPlaylists.add(playlistId)
            dismissSpotifySyncAlert(playlistId)
        }
    }

    private suspend fun isTrackAlreadyInPlaylist(
        track: com.shyan.dreamin.data.service.SpotifyImportedTrack,
        existingSongs: List<Song>,
        knownSongs: com.shyan.dreamin.data.recommendation.IntelliMatchEngine.KnownSongs
    ): Boolean {
        // 1, 2 and 4. Title keys and close titles with an overlapping artist
        if (knownSongs.contains(track.title, track.artist)) {
            return true
        }

        // 3. Learning memory cache hit: if this track was previously matched to a song that is in existingSongs
        val signature = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.learnedMatchSignature(track.title, track.artist)
        try {
            val cached = importMatchDao.getMatch(signature)
            if (cached != null && existingSongs.any { it.id == cached.songId }) {
                return true
            }
        } catch (e: Exception) { e.logIgnored("MusicPlayerViewModel") }

        return false
    }

    /** One check at a time: a newer one replaces a check that is still running. */
    fun checkSpotifyPlaylistsForUpdates(playlists: List<com.shyan.dreamin.data.local.Playlist>? = null) {
        val previous = spotifyCheckJob
        spotifyCheckJob = viewModelScope.launch(Dispatchers.IO) {
            previous?.cancelAndJoin()
            try {
                val targetPlaylists = playlists ?: _uiState.value.playlists
                val spotifyPlaylists = targetPlaylists.filter { !it.spotifyPlaylistId.isNullOrBlank() }
                if (spotifyPlaylists.isEmpty()) return@launch

                val alerts = mutableListOf<SpotifySyncAlert>()
                for (pl in spotifyPlaylists) {
                    val spotifyId = pl.spotifyPlaylistId ?: continue
                    if (dismissedSyncAlertPlaylists.contains(pl.id)) continue

                    try {
                        val details = com.shyan.dreamin.data.service.SpotifyImportService.fetchPlaylistDetails(spotifyId, getApplication())
                        ensureActive()
                        if (details == null) {
                            alerts.add(SpotifySyncAlert(playlistId = pl.id, playlistName = pl.name, newTrackCount = 0, isUnavailable = true))
                        } else {
                            val existingSongs = playlistRepo.getSongs(pl.id)
                            val knownSongs = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.KnownSongs(existingSongs)
                            val newTracks = details.tracks.filterNot { t ->
                                if (unmatchableTrackSignatures.contains(unmatchableSignature(pl.id, t))) return@filterNot true

                                isTrackAlreadyInPlaylist(t, existingSongs, knownSongs)
                            }
                            if (newTracks.isNotEmpty()) {
                                alerts.add(SpotifySyncAlert(playlistId = pl.id, playlistName = pl.name, newTrackCount = newTracks.size, isUnavailable = false))
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("MusicVM", "checkSpotifyPlaylistsForUpdates error on ${pl.name}: ${e.message}")
                    }
                }
                _uiState.update { state ->
                    state.copy(spotifySyncAlerts = alerts)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicVM", "checkSpotifyPlaylistsForUpdates failed: ${e.message}")
            }
        }
    }

    fun syncSpotifyPlaylist(playlistId: Long) {
        if (_uiState.value.isSyncingSpotifyPlaylist) return
        dismissedSyncAlertPlaylists.remove(playlistId)
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(isSyncingSpotifyPlaylist = true) }
            // Reported back to the playlist page so the sync button can say how it went.
            var added = 0
            var missing = 0
            var failed = false
            try {
                val spotifyId = playlistRepo.getSpotifyPlaylistId(playlistId)
                if (spotifyId.isNullOrBlank()) {
                    failed = true
                    return@launch
                }
                val details = com.shyan.dreamin.data.service.SpotifyImportService.fetchPlaylistDetails(spotifyId, getApplication())
                if (details == null || details.tracks.isEmpty()) {
                    failed = true
                    return@launch
                }
                val existingSongs = playlistRepo.getSongs(playlistId)
                val knownSongs = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.KnownSongs(existingSongs)

                val newTracks = details.tracks.filterNot { t ->
                    isTrackAlreadyInPlaylist(t, existingSongs, knownSongs)
                }

                if (newTracks.isNotEmpty()) {
                    val playlistLang = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.detectDominantPlaylistLanguage(details.tracks, details.title)
                    val newlyMatched = mutableListOf<Song>()
                    for (track in newTracks) {
                        val (matched, _) = trackMatcher.match(track, playlistLang)
                        if (matched != null) {
                            if (existingSongs.none { it.id == matched.id } && newlyMatched.none { it.id == matched.id }) {
                                val art = if (track.artworkUrl.isNotBlank()) track.artworkUrl else matched.artworkUrl
                                newlyMatched.add(matched.copy(artworkUrl = art))
                            }
                        } else {
                            missing++
                            unmatchableTrackSignatures.add(unmatchableSignature(playlistId, track))
                        }
                    }
                    if (newlyMatched.isNotEmpty()) {
                        playlistRepo.addSongs(playlistId, newlyMatched, startPosition = playlistRepo.nextPosition(playlistId))
                        added = newlyMatched.size
                        val updatedAll = existingSongs + newlyMatched
                        if (_uiState.value.openPlaylistId == playlistId) {
                            _uiState.update { it.copy(openPlaylistSongs = updatedAll) }
                        }
                    }
                }
                _uiState.update { state ->
                    state.copy(spotifySyncAlerts = state.spotifySyncAlerts.filterNot { it.playlistId == playlistId })
                }
            } catch (e: Exception) {
                failed = true
                android.util.Log.w("MusicVM", "syncSpotifyPlaylist failed: ${e.message}")
            } finally {
                val result = SpotifySyncResult(
                    id = System.nanoTime(),
                    playlistId = playlistId,
                    added = added,
                    failed = failed,
                    missing = missing
                )
                _uiState.update { it.copy(isSyncingSpotifyPlaylist = false, spotifySyncResult = result) }
            }
        }
    }

    fun addSuggestedTrackToPlaylist(playlistId: Long, song: Song, originalTrackTitle: String) {
        viewModelScope.launch(Dispatchers.IO) {
            addSongToPlaylist(playlistId, song)
            // Save under the same key the matcher looks up: the Spotify title and the Spotify artist,
            // not the catalog song's artist, so the pick is reused on the next import or sync.
            val spotifyArtist = unmatchedTrackArtists[originalTrackTitle] ?: song.artist
            val signature = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.learnedMatchSignature(originalTrackTitle, spotifyArtist)
            try {
                importMatchDao.insertMatch(
                    com.shyan.dreamin.data.local.entity.ImportMatchEntity(
                        spotifySignature = signature,
                        songId = song.id,
                        songTitle = song.title,
                        songArtist = song.artist,
                        artworkUrl = song.artworkUrl,
                        duration = song.duration,
                        confidenceScore = com.shyan.dreamin.data.recommendation.TrackMatcher.PICKED_BY_HAND
                    )
                )
            } catch (e: Exception) { e.logIgnored("MusicPlayerViewModel") }
        }
    }


    fun downloadAllSongsInPlaylist(songs: List<Song>) {
        downloadMany(songs, onlyOnWifi = false)
    }

    /** Downloads the [songs] that are not on the phone yet. With [onlyOnWifi] they wait for a free connection. */
    fun downloadMany(songs: List<Song>, onlyOnWifi: Boolean) {
        // A playlist can list the same song more than once; download each song once.
        val missing = songs.distinctBy { it.id }.filterNot(_uiState.value.downloads::contains)
        viewModelScope.launch { downloadQueue.add(missing, onlyOnWifi) }
    }

    fun downloadPlanNow() {
        viewModelScope.launch { downloadQueue.useAnyConnection() }
    }

    fun cancelDownloadPlan() {
        viewModelScope.launch { downloadQueue.cancel() }
    }

    /** What it takes to download a playlist, and which of its songs were played most. */
    suspend fun downloadOffer(playlistId: Long): DownloadOffer = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val songs = playlistRepo.getSongs(playlistId).distinctBy { it.id }.filterNot(_uiState.value.downloads::contains)
        val plays = historyRepo.countPlays()
        DownloadOffer(
            songs = songs,
            mostPlayed = DownloadOffer.mostPlayed(songs, plays),
            hasPlays = songs.any { it.id in plays },
            bytesPerSong = DownloadOffer.bytesPerSong(downloadRepo.observeSizes().first().values.filter { it > 0L }),
            connection = when {
                app.isOffline() -> DownloadOffer.Connection.Offline
                app.isOnMeteredNetwork() -> DownloadOffer.Connection.Mobile
                else -> DownloadOffer.Connection.Wifi
            },
            freeBytes = downloadRepo.freeBytes()
        )
    }

    /** Takes [songs] out of Downloads. Their files are deleted once the message with Undo has gone. */
    fun removeDownloads(songs: List<Song>) {
        val ids = songs.mapTo(HashSet()) { it.id }
        if (ids.isEmpty()) return
        removedDownloads.update { it + ids }
        showMessage(
            UiMessage(
                text = if (ids.size == 1) "Removed 1 download" else "Removed ${ids.size} downloads",
                actionLabel = "Undo",
                onAction = { removedDownloads.update { it - ids } },
                onGone = {
                    viewModelScope.launch(Dispatchers.IO) {
                        ids.forEach { downloadRepo.removeFromPhone(it) }
                        // Hidden until the list has noticed, so that they do not turn up again for a moment.
                        delay(REMOVED_SETTLE_MS)
                        removedDownloads.update { it - ids }
                    }
                }
            )
        )
    }

    /** Everything the person saved or played, to pick favourites from. */
    suspend fun ownSongs(): OwnSongs = withContext(Dispatchers.IO) {
        val songs = playlistRepo.getAllSongs()
        val state = _uiState.value
        OwnSongs(
            mostPlayed = historyRepo.getTopSongs(OWN_SONGS_LISTED).first(),
            playlists = state.playlists.mapNotNull { playlist -> songs[playlist.id]?.let { playlist.name to eachSongOnce(it) } },
            recentlyPlayed = historyRepo.getRecentlyPlayed(OWN_SONGS_LISTED).first(),
            downloads = state.downloadedSongs
        )
    }

    /** Plays favourites, playlists and downloads as one shuffled queue. Without any, one of the charts' songs. */
    fun shuffleMySongs(onStarted: () -> Unit) {
        viewModelScope.launch {
            val state = _uiState.value
            val isOffline = getApplication<Application>().isOffline()
            val songs = withContext(Dispatchers.Default) {
                shuffleOwnSongs(state.downloadedSongs, state.favorites + playlistRepo.getAllSongs().values.flatten(), isOffline)
            }
            if (songs.isEmpty()) return@launch playRandomChartSong(onStarted)
            playWithQueue(songs.first(), songs, playlistActive = false)
            onStarted()
        }
    }

    fun playRandomChartSong(onStarted: () -> Unit) {
        val song = _uiState.value.trendingCharts.randomOrNull() ?: return
        playSong(song)
        onStarted()
    }

    fun addSongToPlaylist(playlistId: Long, song: Song) = addToPlaylist(playlistId, SongSource.One(song))

    fun createPlaylistWithSong(name: String, coverUri: android.net.Uri?, song: Song) =
        createPlaylistWith(name, coverUri, SongSource.One(song))

    // One menu serves every row and card in the app. Its options work on a song, an album or a playlist alike.

    suspend fun playlistPicks(songId: String?): com.shyan.dreamin.data.local.PlaylistPicks = playlistRepo.playlistPicks(songId)

    fun addToPlaylist(playlistId: Long, source: SongSource) {
        viewModelScope.launch {
            val name = _uiState.value.playlists.firstOrNull { it.id == playlistId }?.name ?: "playlist"
            val songs = songsOrNotify(source)?.distinctBy { it.id } ?: return@launch
            val added = playlistRepo.addMissingSongs(playlistId, songs)
            notify(addedToPlaylistText(name, songs.size, added))
        }
    }

    fun createPlaylistWith(name: String, coverUri: android.net.Uri?, source: SongSource) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        viewModelScope.launch {
            val songs = songsOrNotify(source) ?: return@launch
            val savedCover = if (coverUri != null) saveImageToInternalStorage(coverUri) else null
            val playlistId = playlistRepo.createPlaylist(cleanName, coverUrl = savedCover)
            val added = playlistRepo.addMissingSongs(playlistId, songs)
            notify(addedToPlaylistText(cleanName, added, added))
        }
    }

    /** [onStarted] runs once the songs are known, so the player never opens for an album that failed to load. */
    fun play(source: SongSource, shuffle: Boolean, onStarted: () -> Unit) {
        viewModelScope.launch {
            val songs = songsOrNotify(source)?.let { if (shuffle) it.shuffled() else it } ?: return@launch
            playWithQueue(songs.first(), songs, playlistActive = source is SongSource.OfPlaylist)
            onStarted()
        }
    }

    fun addToQueue(source: SongSource) {
        if (source is SongSource.One) return addToQueue(source.song)
        viewModelScope.launch {
            val currentId = PlaybackQueueStore.state.value.currentSong?.id
            val songs = songsOrNotify(source)?.distinctBy { it.id }?.filter { it.id != currentId } ?: return@launch
            queueSongs(songs)
            notify(if (songs.isEmpty()) "Already playing" else "Added ${songsLabel(songs.size)} to queue")
        }
    }

    fun download(source: SongSource) {
        viewModelScope.launch {
            val songs = songsOrNotify(source)?.distinctBy { it.id }?.filterNot { _uiState.value.downloads.contains(it) } ?: return@launch
            when {
                songs.isEmpty() -> notify("Already downloaded")
                source is SongSource.One -> notify("Downloading ${source.song.displayTitle}")
                else -> notify("Downloading ${songsLabel(songs.size)}")
            }
            if (songs.size == 1) downloadSong(songs.first()) else downloadQueue.add(songs, onlyOnWifi = false)
        }
    }

    /** The songs of [source], or null after telling the person why there are none. */
    private suspend fun songsOrNotify(source: SongSource): List<Song>? {
        val songs = when (source) {
            is SongSource.One -> listOf(source.song)
            is SongSource.Many -> source.songs
            is SongSource.OfPlaylist -> playlistRepo.getSongs(source.playlistId)
            is SongSource.OfAlbum -> _uiState.value.selectedAlbum
                ?.takeIf { it.id == source.album.id && it.songs.isNotEmpty() }?.songs
                ?: withContext(Dispatchers.IO) { fetchAlbumOrNull(source.album) }?.songs
                ?: emptyList()
        }
        if (songs.isEmpty()) {
            notify(if (source is SongSource.OfAlbum) "Couldn't load this album. Try again." else "There are no songs in here yet")
        }
        return songs.takeIf { it.isNotEmpty() }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: String) {
        viewModelScope.launch { playlistRepo.removeSong(playlistId, songId) }
    }

    fun removeSongsFromPlaylist(playlistId: Long, songIds: Collection<String>) {
        if (songIds.isEmpty()) return
        val currentSongs = _uiState.value.openPlaylistSongs.filterNot { songIds.contains(it.id) }
        _uiState.update { it.copy(openPlaylistSongs = currentSongs) }

        viewModelScope.launch {
            playlistRepo.removeSongs(playlistId, songIds.toList())
        }
    }

    fun reorderPlaylistSongs(playlistId: Long, fromIndex: Int, toIndex: Int) {
        val currentSongs = _uiState.value.openPlaylistSongs.toMutableList()
        if (fromIndex !in currentSongs.indices || toIndex !in currentSongs.indices || fromIndex == toIndex) return

        val movedSong = currentSongs.removeAt(fromIndex)
        currentSongs.add(toIndex, movedSong)
        unsavedOrder = currentSongs.map { it.id }
        _uiState.update { it.copy(openPlaylistSongs = currentSongs) }
    }

    /** Writes the on-screen order of the open playlist to the database once a drag ends. */
    fun commitPlaylistOrder(playlistId: Long) {
        val state = _uiState.value
        if (state.openPlaylistId != playlistId) return
        val songIds = state.openPlaylistSongs.map { it.id }
        viewModelScope.launch {
            playlistRepo.updateSongPositions(playlistId, songIds)
            // A new drag may have started while this one was saved.
            if (unsavedOrder == songIds) unsavedOrder = null
        }
    }

    fun playSongsFromPlaylist(playlistId: Long) {
        viewModelScope.launch {
            val songs = playlistRepo.getSongs(playlistId)
            if (songs.isEmpty()) return@launch
            playWithQueue(songs.first(), songs, playlistActive = true)
        }
    }

    fun playSongFromPlaylist(song: Song, playlistSongs: List<Song>) {
        playWithQueue(song, playlistSongs, playlistActive = true)
    }

    fun shuffleAndPlayPlaylist(playlistSongs: List<Song>) {
        if (playlistSongs.isEmpty()) return
        val shuffled = playlistSongs.shuffled()
        playWithQueue(shuffled.first(), shuffled, playlistActive = true)
    }

    fun playSongFromList(song: Song, songs: List<Song>) {
        if (songs.isNotEmpty()) {
            playWithQueue(song, songs, playlistActive = false)
        } else {
            playSong(song)
        }
    }

    /** Finds the colours of these covers, so the nights in Rewind can be drawn. */
    fun findCoverColors(covers: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            colorSearch.withLock { runCatching { rewindRepo.findColors(getApplication(), covers) }.onFailure { it.logIgnored("Rewind") } }
        }
    }

    fun shuffleAndPlayList(songs: List<Song>) {
        if (songs.isEmpty()) return
        val shuffled = songs.shuffled()
        playWithQueue(shuffled.first(), shuffled, playlistActive = false)
    }

    fun setSleepTimerEndOfSong() {
        _uiState.update { it.copy(sleepTimerEndMs = null, sleepTimerEndOfSong = true, sleepTimerDoneMs = null) }
        controller?.sendCustomCommand(
            androidx.media3.session.SessionCommand(MusicService.CUSTOM_COMMAND_SLEEP_END_OF_SONG, android.os.Bundle.EMPTY),
            android.os.Bundle.EMPTY
        )
    }

    fun setSleepTimer(minutes: Int) {
        val totalMs = minutes * 60_000L
        val endMs = System.currentTimeMillis() + totalMs
        _uiState.update { it.copy(
            sleepTimerEndMs = endMs, sleepTimerEndOfSong = false, sleepTimerDoneMs = null,
            sleepTimerStartMs = it.sleepTimerStartMs?.takeIf { _ -> it.sleepTimerEndMs != null } ?: System.currentTimeMillis()
        ) }
        val args = android.os.Bundle().apply {
            putLong(MusicService.EXTRA_SLEEP_TIMER_END_MS, endMs)
        }
        controller?.sendCustomCommand(
            androidx.media3.session.SessionCommand(MusicService.CUSTOM_COMMAND_SET_SLEEP_TIMER, android.os.Bundle.EMPTY),
            args
        )
    }

    fun cancelSleepTimer() {
        _uiState.update { it.copy(sleepTimerEndMs = null, sleepTimerEndOfSong = false, sleepTimerDoneMs = null) }
        controller?.sendCustomCommand(
            androidx.media3.session.SessionCommand(MusicService.CUSTOM_COMMAND_CANCEL_SLEEP_TIMER, android.os.Bundle.EMPTY),
            android.os.Bundle.EMPTY
        )
    }

    private fun connectToService() {
        if (controller?.isConnected == true) return
        // A connection is already on its way; starting another would cancel it.
        if (controllerFuture?.isDone == false) return
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null

        val context = getApplication<Application>()
        val sessionToken = SessionToken(context, ComponentName(context, MusicService::class.java))
        val future = MediaController.Builder(context, sessionToken)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    android.util.Log.w("MusicVM", "MediaController disconnected from MusicService")
                    this@MusicPlayerViewModel.controller = null
                    isListenerAttached = false
                }

                override fun onExtrasChanged(controller: MediaController, extras: android.os.Bundle) {
                    applySleepTimerExtras(extras)
                }
            })
            .buildAsync()
        controllerFuture = future
        // Use main-thread executor so listener body safely touches UI state and starts coroutines
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            if (!isListenerAttached) {
                c.addListener(playerListener)
                isListenerAttached = true
            }
            applyPlayerModes(c)
            syncStateFromController(c)
            applySleepTimerExtras(c.sessionExtras)
            startPositionPoller()
        }, ContextCompat.getMainExecutor(context))
    }

    private fun applySleepTimerExtras(extras: android.os.Bundle) {
        val endMs = extras.getLong(MusicService.EXTRA_SLEEP_TIMER_END_MS, 0L).takeIf { it > 0L }
        val endOfSong = extras.getBoolean(MusicService.EXTRA_SLEEP_TIMER_END_OF_SONG, false)
        val startMs = extras.getLong(MusicService.EXTRA_SLEEP_TIMER_START_MS, 0L).takeIf { it > 0L }
        val doneMs = extras.getLong(MusicService.EXTRA_SLEEP_TIMER_DONE_MS, 0L).takeIf { it > 0L }
        _uiState.update {
            it.copy(sleepTimerEndMs = endMs, sleepTimerEndOfSong = endOfSong, sleepTimerStartMs = startMs ?: it.sleepTimerStartMs, sleepTimerDoneMs = doneMs)
        }
    }

    private fun notify(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        showMessage(UiMessage(text, actionLabel, onAction))
    }

    fun showMessage(message: UiMessage) {
        _messages.tryEmit(message)
    }

    fun onAppForegrounded() {
        if (controller == null || controller?.isConnected == false) {
            connectToService()
        } else {
            controller?.let { syncStateFromController(it) }
        }
        NetworkService.evictStaleConnections()
        if (_uiState.value.trendingCharts.isEmpty() && !_uiState.value.isLoadingChart) {
            loadChart()
        }
        lookForUpdate()
    }

    fun saveBackup(file: android.net.Uri) {
        viewModelScope.launch {
            val text = try {
                backupRepo.saveTo(file).let {
                    if (!it.isEmpty) userPrefs.saveLastBackup(System.currentTimeMillis())
                    savedToFileText(it.playlists.size, it.favourites.size)
                }
            } catch (e: Exception) {
                e.logIgnored("Backup")
                "Couldn't save the backup. Try another place."
            }
            notify(text)
        }
    }

    fun restoreBackup(file: android.net.Uri) {
        viewModelScope.launch { notify(restoredFrom(file).first) }
    }

    /** What to say about the backup in [file], and whether it was read. */
    private suspend fun restoredFrom(file: android.net.Uri): Pair<String, Boolean> = try {
        backupRepo.restoreFrom(file).let { restoredText(it.playlists, it.songsInOtherPlaylists, it.favourites) } to true
    } catch (e: BackupException) {
        when (e.problem) {
            BackupProblem.NotABackup -> "This file isn't a Dreamin backup"
            BackupProblem.FromNewerApp -> "This backup is from a newer Dreamin. Update the app first."
        } to false
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e.logIgnored("Backup")
        "Couldn't read the backup. Nothing was changed." to false
    }

    private var updateJob: Job? = null

    /** Runs each time the app comes to the front, asks GitHub once a day at most, and stays silent when it can't. */
    private fun lookForUpdate() {
        if (updateJob?.isActive == true) return
        updateJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val last = userPrefs.lastUpdateCheck()
                showUpdate(last.newestVersion)
                val now = System.currentTimeMillis()
                if (!UpdateCheck.isDue(last.checkedAt, now)) return@launch
                delay(UPDATE_CHECK_DELAY_MS)
                if (getApplication<Application>().isOffline()) return@launch
                val newest = UpdateCheck.newestVersion() ?: return@launch
                showUpdate(newest)
                userPrefs.saveUpdateCheck(com.shyan.dreamin.data.local.UserPreferencesDataStore.LastUpdateCheck(newest, now))
            } catch (e: Exception) { e.logIgnored("UpdateCheck") }
        }
    }

    private fun showUpdate(newest: String) = _uiState.update { it.copy(updateVersion = UpdateCheck.updateFor(newest)) }

    private fun applyPlayerModes(c: MediaController) {
        c.shuffleModeEnabled = false
        c.repeatMode = if (PlaybackQueueStore.state.value.repeatMode == TrackRepeatMode.ONE) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    private fun syncStateFromController(c: MediaController) {
        val mediaItem = c.currentMediaItem ?: return
        val meta = mediaItem.mediaMetadata
        val id = mediaItem.mediaId.takeIf { it.isNotBlank() } ?: return
        val title = meta.title?.toString()?.takeIf { it.isNotBlank() } ?: return
        // Prefer the full Song we already know (queue store, then UI state) over one rebuilt
        // from MediaMetadata, which lacks album, duration, language and official artwork.
        val song = PlaybackQueueStore.state.value.currentSong?.takeIf { it.id == id }
            ?: _uiState.value.currentSong?.takeIf { it.id == id }
            ?: Song(
            id = id,
            title = title,
            artist = meta.artist?.toString() ?: "",
            artworkUrl = meta.artworkUri?.toString() ?: ""
        )
        val playbackState = when {
            c.isPlaying -> PlaybackState.Playing
            c.playbackState == Player.STATE_BUFFERING -> PlaybackState.Loading
            c.playbackState == Player.STATE_READY -> PlaybackState.Paused
            else -> return // Not playing anything meaningful
        }
        val pos = c.currentPosition.coerceAtLeast(0L)
        val duration = c.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        _uiState.update { it.copy(currentSong = song, playbackState = playbackState) }
        _progress.value = PlaybackProgress(pos, duration)
        publishStreamSource(song.id)
    }

    /**
     * True while a skip is loading the next song: the queue already shows it, but the player
     * still holds the old one, paused so it isn't heard. Shown as loading, not paused.
     */
    private fun isSwitchingSong(c: MediaController?): Boolean {
        val loadedId = c?.currentMediaItem?.mediaId ?: return false
        val queuedId = PlaybackQueueStore.state.value.currentSong?.id ?: return false
        return loadedId != queuedId
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            val c = controller
            val isPlaying = c?.isPlaying == true
            val playWhenReady = c?.playWhenReady == true
            val playbackState = when {
                state == Player.STATE_BUFFERING -> PlaybackState.Loading
                state == Player.STATE_READY -> when {
                    playWhenReady || isPlaying -> PlaybackState.Playing
                    isSwitchingSong(c) -> PlaybackState.Loading
                    else -> PlaybackState.Paused
                }
                state == Player.STATE_ENDED -> {
                    if (QueueTransitions.onAutoEnd(PlaybackQueueStore.state.value) == com.shyan.dreamin.data.queue.AutoEndAction.Stop) PlaybackState.Paused
                    else PlaybackState.Loading
                }
                else -> PlaybackState.Idle
            }
            _uiState.update { it.copy(playbackState = playbackState) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val c = controller
            val playWhenReady = c?.playWhenReady == true
            val pState = c?.playbackState
            _uiState.update {
                it.copy(
                    playbackState = when {
                        isPlaying -> PlaybackState.Playing
                        pState == Player.STATE_BUFFERING -> PlaybackState.Loading
                        playWhenReady -> PlaybackState.Playing
                        isSwitchingSong(c) -> PlaybackState.Loading
                        else -> PlaybackState.Paused
                    }
                )
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            _uiState.value.currentSong?.let { publishStreamSource(it.id) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val meta = mediaItem?.mediaMetadata
            val id = mediaItem?.mediaId?.takeIf { it.isNotBlank() }
            val duration = controller?.duration?.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L

            if (id != null) {
                val snapshot = QueueTransitions.onItemTransition(PlaybackQueueStore.state.value, id)
                val fromQueue = snapshot.currentSong?.takeIf { it.id == id }
                val title = meta?.title?.toString()?.takeIf { it.isNotBlank() }
                val song = fromQueue ?: title?.let {
                    Song(id = id, title = it, artist = meta.artist?.toString() ?: "", artworkUrl = meta.artworkUri?.toString() ?: "")
                }
                if (song != null) {
                    _uiState.update { state ->
                        state.withQueue(snapshot).copy(
                            currentSong = song,
                            currentSongIsFavorite = isFavorite(state.favorites, song)
                        )
                    }
                }
            }
            _progress.value = PlaybackProgress(0L, duration)
            _uiState.value.currentSong?.let { activeSong ->
                publishStreamSource(activeSong.id)
                refreshArtworkAndColor(activeSong)
                refreshLyricsForCurrentSong()
                prefetchQueueArtworks(_uiState.value.queue, activeSong.id)
            }
        }
    }

    /** Shows where [songId] really streams from and what the player found in the file. */
    private fun publishStreamSource(songId: String) {
        val stream = com.shyan.dreamin.service.StreamResolver.streamInfo(songId)
        val track = controller?.takeIf { it.currentMediaItem?.mediaId == songId }?.currentTracks?.playingAudioFormat()
        val format = AudioFormatInfo.of(
            stream = stream,
            mimeType = track?.sampleMimeType,
            averageBitrateBps = track?.averageBitrate ?: 0,
            sampleRateHz = track?.sampleRate ?: 0,
            channelCount = track?.channelCount ?: 0
        )
        _uiState.update {
            if (it.currentSong?.id != songId) it
            else it.copy(
                currentSongStreamSource = if (stream?.source == StreamSource.YOUTUBE) "youtube" else null,
                currentAudioFormat = format
            )
        }
    }

    private fun Tracks.playingAudioFormat(): androidx.media3.common.Format? {
        for (group in groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (i in 0 until group.length) if (group.isTrackSelected(i)) return group.getTrackFormat(i)
        }
        return null
    }

    private val backgroundSyncDispatcher = Dispatchers.IO.limitedParallelism(2)
    private var lastPrefetchedTrackId: String? = null

    private var positionPollerJob: Job? = null

    /** Called from the activity: the progress bar only needs fast updates while it can be seen. */
    fun setAppVisible(visible: Boolean) {
        if (appVisible.value == visible) return
        appVisible.value = visible
        if (visible) prefetchQueueArtworks(_uiState.value.queue, _uiState.value.currentSong?.id)
    }

    private fun startPositionPoller() {
        // Reconnecting used to start another poller on top of the old one.
        positionPollerJob?.cancel()
        val powerManager = getApplication<Application>().getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
        positionPollerJob = viewModelScope.launch {
            while (isActive) {
                val isScreenOn = powerManager?.isInteractive ?: true
                val pollDelay = when {
                    !isScreenOn -> 2500L
                    !appVisible.value -> 1000L
                    else -> 100L
                }
                delay(pollDelay)
                val c = controller ?: continue
                if (!c.isPlaying) {
                    delay(PAUSED_POLL_EXTRA_DELAY_MS)
                    publishPosition(c)
                    continue
                }
                val pos = c.currentPosition.coerceAtLeast(0L)
                val dur = c.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
                val current = _progress.value
                if (pos != current.currentPositionMs || dur != current.durationMs) {
                    _progress.value = PlaybackProgress(pos, dur)
                }

                // Predictive stream resolution for the upcoming track at 75% progress or 25s remaining
                if (dur > 0 && (pos.toFloat() / dur.toFloat() > 0.75f || dur - pos < 25_000L)) {
                    val currentSongId = _uiState.value.currentSong?.id
                    if (currentSongId != null && lastPrefetchedTrackId != currentSongId) {
                        lastPrefetchedTrackId = currentSongId
                        prefetchQueueArtworks(_uiState.value.queue, currentSongId)
                    }
                }
            }
        }
    }

    /**
     * Keeps the full covers around the playing song decoded, so a swipe either way shows its cover at
     * once. Only a few at a time, and none while the app is hidden.
     */
    private suspend fun keepNearbyCoversLoaded() {
        val context = getApplication<Application>()
        val width = context.resources.displayMetrics.widthPixels
        combine(_uiState, appVisible) { state, visible ->
            if (visible) QueueOps.around(state.queue, state.resolvedCurrentIndex(), COVERS_BEHIND, COVERS_AHEAD).map { it.displayArtworkUrl }
            else emptyList()
        }.distinctUntilChanged().collect { urls ->
            urls.filter { it.isNotBlank() }.forEach { url ->
                coil.Coil.imageLoader(context).enqueue(
                    coil.request.ImageRequest.Builder(context)
                        .data(url)
                        .size(width)
                        .scale(coil.size.Scale.FILL)
                        .precision(coil.size.Precision.INEXACT)
                        .build()
                )
            }
        }
    }

    /** Finds the official posters of the next songs. Their covers load in [keepNearbyCoversLoaded]. */
    fun prefetchQueueArtworks(queue: List<Song>, currentSongId: String?) {
        if (!appVisible.value) return
        viewModelScope.launch(Dispatchers.IO) {
            val currentIndex = queue.indexOfFirst { it.id == currentSongId }
            val nextSongs = if (currentIndex >= 0) {
                queue.drop(currentIndex + 1).take(5)
            } else {
                queue.take(5)
            }
            nextSongs.forEach { song ->
                if (song.id.startsWith("yt_")) return@forEach
                launch(Dispatchers.IO) {
                    try {
                        val official = com.shyan.dreamin.data.service.OfficialArtworkService.resolveOfficialMoviePoster(song, background = true)
                        if (!official.isNullOrBlank() && official != song.artworkUrl) {
                            updateSongArtworkAcrossApp(song.id, official)
                        }
                    } catch (e: Exception) { e.logIgnored("MusicPlayerViewModel") }
                }
            }
        }
    }

    fun prefetchTopTrendingArtworks(songs: List<Song>) {
        viewModelScope.launch(Dispatchers.IO) {
            val context = getApplication<Application>()
            songs.take(5).forEach { song ->
                val url = song.displayArtworkUrl
                if (url.isNotBlank()) {
                    val req = coil.request.ImageRequest.Builder(context)
                        .data(url)
                        .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                        .build()
                    coil.Coil.imageLoader(context).enqueue(req)
                }
            }
        }
    }

    suspend fun searchSongsDirect(query: String): List<Song> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        try {
            catalog.searchOnDevice(query.trim(), limit = 20)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun withCachedPoster(song: Song): Song {
        if (song.id.startsWith("yt_")) return song
        val cached = com.shyan.dreamin.data.service.OfficialArtworkService.getCachedPoster(song)
        return if (!cached.isNullOrBlank() && cached != song.artworkUrl) song.copy(artworkUrl = cached) else song
    }

    private fun refreshArtworkAndColor(song: Song) {
        if (artworkSongId == song.id) return
        artworkSongId = song.id
        artworkJob?.cancel()
        if (song.id.startsWith("yt_")) {
            extractDominantColor(song.displayArtworkUrl)
            return
        }
        artworkJob = viewModelScope.launch {
            val poster = async(Dispatchers.IO) { resolveOfficialPosterOrNull(song) }
            val quick = kotlinx.coroutines.withTimeoutOrNull(POSTER_WAIT_MS) { poster.await() }
            if (quick != null) {
                updateSongArtworkAcrossApp(song.id, quick)
                return@launch
            }
            extractDominantColor(song.displayArtworkUrl)
            poster.await()?.let { updateSongArtworkAcrossApp(song.id, it) }
        }
    }

    private suspend fun resolveOfficialPosterOrNull(song: Song): String? = try {
        com.shyan.dreamin.data.service.OfficialArtworkService.resolveOfficialMoviePoster(song)
            ?.takeIf { it.isNotBlank() && it != song.artworkUrl }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun extractDominantColor(artworkUrl: String) {
        if (artworkUrl.isBlank() || artworkUrl == lastColorUrl) return
        lastColorUrl = artworkUrl
        colorExtractJob?.cancel()

        // 1. Instant 0ms RAM cache hit
        com.shyan.dreamin.data.service.PaletteMemoryCache.getCachedTriad(artworkUrl)?.let { triad ->
            _uiState.update {
                it.copy(
                    dominantColor = triad.dominant,
                    secondaryColor = triad.secondary,
                    accentColor = triad.accent
                )
            }
            return
        }

        colorExtractJob?.cancel()
        colorExtractJob = viewModelScope.launch(Dispatchers.IO) {
            val triad = com.shyan.dreamin.data.service.PaletteMemoryCache.extractPaletteTriad(getApplication(), artworkUrl)
            _uiState.update {
                it.copy(
                    dominantColor = triad.dominant,
                    secondaryColor = triad.secondary,
                    accentColor = triad.accent
                )
            }
        }
    }

    private suspend fun isOnThisPhone(song: Song): Boolean =
        downloadRepo.getPrefetchedOrDownloadedPath(song) != null ||
            com.shyan.dreamin.data.service.AudioStreamResolver.getCachedStreamUrl(song.id) != null

    private suspend fun resolveStreamUrl(song: Song): String {
        return streamResolver.resolve(song)
    }

    fun playSong(
        requestedSong: Song,
        fromPlaylist: Boolean = false,
        preserveQueue: Boolean = false,
        queueIndex: Int? = null,
        startPositionMs: Long = 0L
    ) {
        val song = withCachedPoster(requestedSong)
        pendingPause = false
        currentPlayJob?.cancel()
        controller?.let { c ->
            if (c.isPlaying || c.playWhenReady) {
                c.playWhenReady = false
                c.pause()
            }
        }
        PlaybackQueueStore.clearHalt()
        val queueState = PlaybackQueueStore.state.value
        val isPlaylistActive = fromPlaylist || (preserveQueue && queueState.playlistActive)
        val isAlreadyInQueue = queueState.items.any { it.id == song.id }
        val replacesQueue = !(preserveQueue || (isAlreadyInQueue && isPlaylistActive) || fromPlaylist)

        updateQueueState(keepOriginalOrder = !replacesQueue) {
            val currentIdx = it.resolvedCurrentIndex()
            val position = when {
                preserveQueue || (isAlreadyInQueue && isPlaylistActive) ->
                    QueueOps.positionForPlay(it.queue, currentIdx, song, queueIndex)
                fromPlaylist && it.queue.none { s -> s.id == song.id } ->
                    QueuePosition(listOf(song) + it.queue, 0)
                fromPlaylist -> QueueOps.positionForPlay(it.queue, currentIdx, song, queueIndex)
                else -> QueuePosition(listOf(song), 0)
            }
            it.copy(
                currentSong = song,
                queue = position.items,
                currentQueueIndex = position.currentIndex,
                playbackState = PlaybackState.Loading,
                currentSongIsFavorite = isFavorite(it.favorites, song),
                playlistQueueActive = isPlaylistActive,
                userQueuedSongIds = it.userQueuedSongIds.filter { qId -> qId != song.id },
                currentSongStreamSource = null,
                currentAudioFormat = null
            )
        }
        _progress.value = PlaybackProgress(0L, 0L)
        heardLanguages.add(song.language)
        refreshArtworkAndColor(song)
        refreshLyricsForCurrentSong()

        currentPlayJob = viewModelScope.launch {
            try {
                // Without a connection the lookup can take a minute to fail.
                if (getApplication<Application>().isOffline() && !isOnThisPhone(song)) error("No connection")
                val streamUrl = resolveStreamUrl(song)
                publishStreamSource(song.id)
                val mediaItem = MediaItemFactory.build(song, streamUrl)

                var activeController = controller
                if (activeController == null || !activeController.isConnected) {
                    connectToService()
                    kotlinx.coroutines.withTimeoutOrNull(3000L) {
                        while (isActive && (controller == null || controller?.isConnected == false)) {
                            // get() blocks the calling thread (the main thread here) until the
                            // service answers, so only read the future once it has finished.
                            val pending = controllerFuture
                            val futureVal = if (pending != null && pending.isDone) {
                                runCatching { pending.get() }.getOrNull()
                            } else null
                            if (futureVal != null && futureVal.isConnected) {
                                controller = futureVal
                                if (!isListenerAttached) {
                                    futureVal.addListener(playerListener)
                                    isListenerAttached = true
                                }
                                break
                            }
                            delay(50)
                        }
                    }
                    activeController = controller
                }

                // A skip during the lookup moved the queue on; loading this song now would play
                // it under the next song's title.
                if (PlaybackQueueStore.state.value.currentSong?.id != song.id) return@launch

                activeController?.apply {
                    // Clear any stale preloaded items (index 1+) before loading a new song.
                    // Without this, jumping to a distant queue item leaves the old preloaded
                    // track in ExoPlayer's internal playlist, causing it to buffer indefinitely
                    // instead of playing the newly requested song.
                    if (mediaItemCount > 1) {
                        removeMediaItems(1, mediaItemCount)
                    }
                    val startPaused = pendingPause
                    pendingPause = false
                    playWhenReady = !startPaused
                    setMediaItem(mediaItem, startPositionMs)
                    prepare()
                    if (!startPaused) play()
                } ?: run {
                    pendingPause = false
                    android.util.Log.e("MusicVM", "MediaController not ready after timeout for ${song.title}")
                    _uiState.update { it.copy(playbackState = PlaybackState.Error("Player connecting... Please tap again.")) }
                }

                fetchRecommendations(song.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                pendingPause = false
                android.util.Log.e("MusicVM", "playSong failed: ${e.message}")
                val message = if (getApplication<Application>().isOffline()) "You're offline, and this song isn't downloaded" else e.message
                _uiState.update { it.copy(playbackState = PlaybackState.Error(message ?: "Failed to load song")) }
            }
        }
    }

    fun updateSongArtworkAcrossApp(songId: String, officialPoster: String) {
        if (officialPoster.isBlank()) return

        viewModelScope.launch(Dispatchers.Main) {
            PlaybackQueueStore.update { snapshot ->
                if (snapshot.items.none { it.id == songId }) snapshot
                else snapshot.copy(items = snapshot.items.map { if (it.id == songId) it.copy(artworkUrl = officialPoster) else it })
            }
        }

        _uiState.update { state ->
            val newCurrentSong = state.currentSong?.takeIf { it.id == songId && it.artworkUrl != officialPoster }
                ?.copy(artworkUrl = officialPoster) ?: state.currentSong
            val newQueue = state.queue.withPoster(songId, officialPoster)
            val newTrending = state.trendingCharts.withPoster(songId, officialPoster)
            val newRecs = state.recommendations.withPoster(songId, officialPoster)
            val newSearchResults = state.searchResults.withPoster(songId, officialPoster)
            val newRecentlyPlayed = state.recentlyPlayed.withPoster(songId, officialPoster)
            val newTopSongs = state.topSongs.withPoster(songId, officialPoster)
            val newOpenPlaylistSongs = state.openPlaylistSongs.withPoster(songId, officialPoster)
            val newFavorites = state.favorites.withPoster(songId, officialPoster)

            // Most songs are in only one or two of these lists. When nothing changed, hand back
            // the same state so no new state object is built and nothing recomposes.
            if (newCurrentSong === state.currentSong && newQueue === state.queue &&
                newTrending === state.trendingCharts && newRecs === state.recommendations &&
                newSearchResults === state.searchResults && newRecentlyPlayed === state.recentlyPlayed &&
                newTopSongs === state.topSongs && newOpenPlaylistSongs === state.openPlaylistSongs &&
                newFavorites === state.favorites
            ) return@update state

            state.copy(
                currentSong = newCurrentSong,
                queue = newQueue,
                trendingCharts = newTrending,
                recommendations = newRecs,
                searchResults = newSearchResults,
                recentlyPlayed = newRecentlyPlayed,
                topSongs = newTopSongs,
                openPlaylistSongs = newOpenPlaylistSongs,
                favorites = newFavorites
            )
        }

        if (_uiState.value.currentSong?.id == songId) {
            extractDominantColor(officialPoster)
        }

        // Persist to Room database so playlists, favorites, history, and offline library reflect updated posters!
        viewModelScope.launch(Dispatchers.IO) {
            try {
                playlistRepo.updateSongArtwork(songId, officialPoster)
                downloadRepo.updateArtwork(songId, officialPoster)
                historyRepo.updateArtwork(songId, officialPoster)
                favoritesRepo.updateArtwork(songId, officialPoster)
            } catch (e: Exception) { e.logIgnored("MusicPlayerViewModel") }
        }
    }

    private fun loadDownloads() {
        viewModelScope.launch {
            combine(downloadRepo.observeAllDownloads(), removedDownloads) { songs, removed ->
                if (removed.isEmpty()) songs else songs.filterNot { it.id in removed }
            }.collect { list ->
                _uiState.update { it.copy(downloadedSongs = list) }
            }
        }
        viewModelScope.launch {
            var before = emptySet<String>()
            downloadQueue.plan.collect { plan ->
                // Songs that wait for Wi-Fi are not on their way yet.
                val now = plan?.takeUnless { it.onlyOnWifi }?.songs?.mapTo(HashSet()) { it.id }.orEmpty()
                _uiState.update { it.copy(downloadingSongIds = it.downloadingSongIds - before + now) }
                before = now
            }
        }
        viewModelScope.launch {
            downloadQueue.outcomes.collect { (saved, failed) ->
                when {
                    failed == 0 -> notify("Downloaded ${songsLabel(saved)}")
                    saved == 0 -> notify("Couldn't download ${songsLabel(failed)}")
                    else -> notify("Downloaded ${songsLabel(saved)}. $failed didn't work")
                }
            }
        }
        viewModelScope.launch { downloadQueue.resume() }
        viewModelScope.launch {
            downloadRepo.index.filterNotNull().collect { index -> _uiState.update { it.copy(downloads = index) } }
        }
        viewModelScope.launch { downloadRepo.learnMissingVersions() }
    }

    fun toggleLyricsView() {
        val willOpen = !_uiState.value.isLyricsViewOpen
        _uiState.update { it.copy(isLyricsViewOpen = willOpen) }
        if (willOpen) refreshLyricsForCurrentSong()
    }

    private fun refreshLyricsForCurrentSong() {
        val song = _uiState.value.currentSong ?: return
        if (!_uiState.value.isLyricsViewOpen) {
            if (lyricsSongId != song.id) {
                lyricsJob?.cancel()
                lyricsSongId = null
                _uiState.update { it.copy(lyricsState = LyricsState.Idle) }
            }
            return
        }
        if (lyricsSongId == song.id) return
        loadLyricsForCurrentSong()
    }

    fun loadLyricsForCurrentSong() {
        val song = _uiState.value.currentSong ?: return
        lyricsSongId = song.id
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(lyricsState = LyricsState.Loading) }
            val res = LyricsService.fetchLyrics(
                trackName = song.title,
                artistName = song.artist,
                durationSec = song.duration / 1000L
            )
            _uiState.update { it.copy(lyricsState = res) }
        }
    }

    fun downloadSong(song: Song) {
        if (_uiState.value.downloads.contains(song)) {
            notify("Already downloaded")
            return
        }
        // Claim the id before launching, so two quick taps cannot both start a download.
        var claimed = false
        _uiState.update {
            if (it.downloadingSongIds.contains(song.id)) {
                claimed = false
                it
            } else {
                claimed = true
                it.copy(downloadingSongIds = it.downloadingSongIds + song.id)
            }
        }
        if (!claimed) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!songDownloader.download(song)) notify("Couldn't download ${song.displayTitle}")
            } finally {
                _uiState.update { it.copy(downloadingSongIds = it.downloadingSongIds - song.id) }
            }
        }
    }

    fun deleteDownload(songId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadRepo.deleteDownload(_uiState.value.downloads.resolvedId(songId))
        }
    }

    fun openArtistProfile(artistName: String) {
        val cleanArtist = artistName.split(",").firstOrNull()?.trim() ?: artistName
        if (cleanArtist.isBlank()) return

        _uiState.update {
            it.copy(
                selectedArtistProfile = ArtistProfile(
                    name = cleanArtist,
                    isLoading = true
                )
            )
        }

        artistJob?.cancel()
        artistJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val songs = catalog.searchOnDevice("$cleanArtist hits", limit = 20)
                val artwork = songs.firstOrNull()?.artworkUrl ?: ""
                _uiState.update {
                    it.copy(
                        selectedArtistProfile = ArtistProfile(
                            name = cleanArtist,
                            artworkUrl = artwork,
                            topSongs = songs,
                            isLoading = false
                        )
                    )
                }
            } catch (e: Exception) {
                android.util.Log.w("MusicVM", "Error loading artist profile: ${e.message}")
                _uiState.update {
                    it.copy(
                        selectedArtistProfile = it.selectedArtistProfile?.copy(isLoading = false)
                    )
                }
            }
        }
    }

    fun closeArtistProfile() {
        _uiState.update { it.copy(selectedArtistProfile = null) }
    }

    fun openAlbum(album: AlbumItem) {
        _uiState.update {
            it.copy(
                selectedAlbum = AlbumDetail(
                    id = album.id,
                    title = album.title,
                    artist = album.artist,
                    artworkUrl = album.artworkUrl,
                    year = album.year,
                    songCount = album.songCount,
                    language = album.language,
                    isLoading = true
                )
            )
        }

        albumJob?.cancel()
        albumJob = viewModelScope.launch(Dispatchers.IO) {
            val loaded = fetchAlbumOrNull(album)
            _uiState.update {
                // Another album may have been opened while this one was loading.
                if (it.selectedAlbum?.id != album.id) it
                else it.copy(selectedAlbum = loaded ?: it.selectedAlbum.copy(isLoading = false))
            }
        }
    }

    /** Loads an album with its songs, or null when that didn't work. Call it on a background thread. */
    private fun fetchAlbumOrNull(album: AlbumItem): AlbumDetail? {
        try {
            val url = "https://www.jiosaavn.com/api.php?__call=content.getAlbumDetails&_format=json&_marker=0&api_version=4&ctx=web6dot0&albumid=${album.id}"
            val req = okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                .header("Accept", "application/json, text/plain, */*")
                .build()
            val resp = NetworkService.httpClient.newCall(req).execute()
            val text = resp.body?.string().orEmpty().trim()
            if (!text.startsWith("{")) return null
            val root = org.json.JSONObject(text)
            val songList = root.optJSONArray("list") ?: org.json.JSONArray()
            val songs = mutableListOf<Song>()
            val albumTitle = catalog.unescapeHtml(root.optString("title").ifBlank { album.title })
            // The catalog gives a film that was put up again the year of that day. Its songs know better.
            val firstYear = (0 until songList.length()).mapNotNull {
                songList.optJSONObject(it)?.optJSONObject("more_info")?.optString("release_date")?.take(4)?.toIntOrNull()
            }.minOrNull()
            val albumYear = firstYear?.toString() ?: root.optString("year").ifBlank { album.year }
            val albumImage = catalog.cleanArtworkUrl(root.optString("image").ifBlank { album.artworkUrl })

            for (i in 0 until songList.length()) {
                val it = songList.getJSONObject(i)
                val rawTitle = catalog.unescapeHtml(it.optString("title"))
                if (rawTitle.isBlank()) continue

                val more = it.optJSONObject("more_info") ?: org.json.JSONObject()
                val durationSec = more.optString("duration").toLongOrNull() ?: 0L
                val image = catalog.cleanArtworkUrl(it.optString("image").ifBlank { albumImage })
                val playCount = it.optString("play_count").toLongOrNull()
                    ?: (more.optString("play_count").toLongOrNull() ?: 0L)

                val artistMap = more.optJSONObject("artistMap")
                val primaryArr = artistMap?.optJSONArray("primary_artists")
                var artist = if (primaryArr != null && primaryArr.length() > 0) {
                    (0 until primaryArr.length()).joinToString(", ") { idx -> catalog.unescapeHtml(primaryArr.getJSONObject(idx).optString("name")) }
                } else catalog.unescapeHtml(more.optString("singers").ifBlank { it.optString("subtitle") })

                if (artist.isBlank()) {
                    val music = catalog.unescapeHtml(more.optString("music"))
                    artist = if (music.isNotBlank()) music else album.artist.ifBlank { "Original Soundtrack" }
                }

                val itemLanguage = it.optString("language").ifBlank { more.optString("language") }.lowercase().trim()

                val songItem = Song(
                    id = it.optString("id"),
                    title = rawTitle,
                    artist = artist,
                    artworkUrl = image,
                    duration = durationSec * 1000L,
                    playCount = playCount,
                    language = itemLanguage,
                    album = albumTitle
                )
                songs.add(songItem)
            }

            return AlbumDetail(
                id = album.id,
                title = albumTitle,
                artist = album.artist,
                artworkUrl = albumImage,
                year = albumYear,
                songCount = songs.size,
                language = album.language,
                songs = songs
            )
        } catch (e: Exception) {
            android.util.Log.w("MusicVM", "Failed to load album details: ${e.message}")
            return null
        }
    }

    fun closeAlbum() {
        albumJob?.cancel()
        _uiState.update { it.copy(selectedAlbum = null) }
    }

    /**
     * Resolves the album for a given song and loads the AlbumDetailScreen.
     * Checks in-memory searchAlbumResults first; falls back to querying JioSaavn.
     */
    fun openAlbumForSong(song: Song) {
        // Extract movie name from "(From "MovieName")" in either the album field or title.
        // song.album on JioSaavn singles is often "SongName (From "Movie")" — we want "Movie".
        val movieFromAlbum = song.album.substringAfter("(From \"", "").substringBefore("\")").trim()
        val movieFromTitle = song.title.substringAfter("(From \"", "").substringBefore("\")").trim()
        val targetName = when {
            movieFromAlbum.isNotBlank() -> movieFromAlbum             // "Magale (From "Baththa")" → "Baththa"
            song.album.isNotBlank() -> song.album.trim()              // plain album field
            movieFromTitle.isNotBlank() -> movieFromTitle             // title has "(From "X")"
            else -> song.title.trim()
        }

        val inMemory = _uiState.value.searchAlbumResults.firstOrNull {
            it.title.equals(targetName, ignoreCase = true) ||
            it.title.contains(targetName, ignoreCase = true) ||
            targetName.contains(it.title, ignoreCase = true)
        }

        if (inMemory != null) {
            openAlbum(inMemory)
            return
        }

        // Finding the album takes a moment, so its page opens right away and fills in.
        val placeholder = AlbumDetail(id = "", title = targetName, artworkUrl = song.artworkUrl, isLoading = true)
        _uiState.update { it.copy(selectedAlbum = placeholder) }
        albumJob?.cancel()
        albumJob = viewModelScope.launch {
            // Songs in playlists, favourites and downloads are saved without their album. The song's own
            // title is not an album name, so ask the catalog which album the song is on.
            val albumName = if (movieFromAlbum.isNotBlank() || song.album.isNotBlank() || movieFromTitle.isNotBlank()) targetName
                else catalog.searchOnDevice("${song.displayTitle} ${song.artist}", limit = 5)
                    .firstOrNull { it.album.isNotBlank() && (it.id == song.id || it.displayTitle.equals(song.displayTitle, ignoreCase = true)) }
                    ?.album
                    ?.let { it.substringAfter("(From \"", "").substringBefore("\")").trim().ifBlank { it } }
            val searchResults = if (albumName == null) emptyList() else catalog.searchAlbumsOnDevice(albumName, limit = 4)
            val bestMatch = searchResults.firstOrNull {
                it.title.contains(albumName.orEmpty(), ignoreCase = true) ||
                albumName.orEmpty().contains(it.title, ignoreCase = true)
            } ?: searchResults.firstOrNull()

            if (bestMatch != null) {
                openAlbum(bestMatch)
            } else {
                _uiState.update { if (it.selectedAlbum == placeholder) it.copy(selectedAlbum = null) else it }
                notify("Couldn't find the album for ${song.displayTitle}")
            }
        }
    }

    fun playAlbum(album: AlbumDetail, startSong: Song? = null) {
        if (album.songs.isNotEmpty()) {
            val songToPlay = startSong ?: album.songs.first()
            playWithQueue(songToPlay, album.songs, playlistActive = false)
        } else if (startSong != null) {
            playSong(startSong)
        }
    }

    fun togglePlayPause() {
        val state = _uiState.value
        if (state.playbackState is PlaybackState.Error) {
            retryCurrentSong()
            return
        }
        if (currentPlayJob?.isActive == true) {
            pendingPause = !pendingPause
            _uiState.update { it.copy(playbackState = if (pendingPause) PlaybackState.Paused else PlaybackState.Loading) }
            return
        }
        controller?.let {
            if (it.playWhenReady) it.pause()
            else it.play()
        }
    }

    fun retryCurrentSong() {
        val state = _uiState.value
        val song = state.currentSong ?: return
        playSong(song, preserveQueue = true, queueIndex = state.resolvedCurrentIndex())
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    private fun publishPosition(c: MediaController) {
        // While a skip loads the next song, the player still holds the old one. Show the new
        // song at its start, not the old song's time under the new title.
        val switching = isSwitchingSong(c)
        val pos = if (switching) 0L else c.currentPosition.coerceAtLeast(0L)
        val dur = if (switching) 0L else c.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val current = _progress.value
        if (pos != current.currentPositionMs || dur != current.durationMs) {
            _progress.value = PlaybackProgress(pos, dur)
        }
    }

    val skipEvents: kotlinx.coroutines.flow.SharedFlow<com.shyan.dreamin.data.queue.SkipEvent> = PlaybackQueueStore.skipEvents

    private fun MediaController.skip(command: String) {
        sendCustomCommand(androidx.media3.session.SessionCommand(command, android.os.Bundle.EMPTY), android.os.Bundle.EMPTY)
    }

    fun playNext() {
        val c = controller
        if (c == null) {
            PlaybackQueueStore.emitSkip(com.shyan.dreamin.data.queue.SkipEvent(com.shyan.dreamin.data.queue.SkipDirection.NEXT, changedTrack = false))
            connectToService()
            return
        }
        c.skip(MusicService.CUSTOM_COMMAND_NEXT)
    }

    fun playQueueRow(index: Int, songId: String) {
        val snapshot = PlaybackQueueStore.state.value
        val song = snapshot.items.getOrNull(index)?.takeIf { it.id == songId } ?: return
        val c = controller
        val preloadedNextId = c?.takeIf { it.currentMediaItemIndex + 1 < it.mediaItemCount }
            ?.getMediaItemAt(c.currentMediaItemIndex + 1)?.mediaId
        if (c != null && index == snapshot.currentIndex + 1 && preloadedNextId == song.id) {
            c.seekTo(c.currentMediaItemIndex + 1, 0L)
            c.play()
            return
        }
        playSong(song, fromPlaylist = snapshot.playlistActive, preserveQueue = true, queueIndex = index)
    }

    fun playPrevious() {
        val c = controller
        if (c == null) {
            PlaybackQueueStore.emitSkip(com.shyan.dreamin.data.queue.SkipEvent(com.shyan.dreamin.data.queue.SkipDirection.PREVIOUS, changedTrack = false))
            connectToService()
            return
        }
        c.skip(MusicService.CUSTOM_COMMAND_PREVIOUS)
    }

    fun addToQueue(song: Song) {
        if (song.id == PlaybackQueueStore.state.value.currentSong?.id) {
            notify("Already playing")
            return
        }
        notify("Added to queue")
        queueSongs(listOf(song))
    }

    /** From the menu of a row that a swipe also adds to the queue. The first time, the message says so. */
    fun addToQueueFromMenu(song: Song) {
        if (song.id == PlaybackQueueStore.state.value.currentSong?.id) return addToQueue(song)
        queueSongs(listOf(song))
        viewModelScope.launch {
            notify(if (userPrefs.isSwipeTipDue()) "Added to queue. Next time, swipe the song to the right." else "Added to queue")
        }
    }

    private fun queueSongs(songs: List<Song>) {
        updateQueueState { start -> songs.fold(start) { state, song -> state.withQueued(song) } }
    }

    private fun PlayerUiState.withQueued(song: Song): PlayerUiState {
        if (song.id == currentSong?.id) return this
        val position = QueueOps.addToQueue(queue, resolvedCurrentIndex(), currentSong, song, userQueuedSongIds)
        return copy(
            queue = position.items,
            currentQueueIndex = position.currentIndex,
            userQueuedSongIds = userQueuedSongIds.filter { it != song.id } + song.id
        )
    }

    fun playNext(song: Song) {
        if (song.id == PlaybackQueueStore.state.value.currentSong?.id) {
            notify("Already playing")
            return
        }
        notify("Will play next")
        updateQueueState { state ->
            if (song.id == state.currentSong?.id) return@updateQueueState state
            val position = QueueOps.playNext(state.queue, state.resolvedCurrentIndex(), state.currentSong, song)
            state.copy(
                queue = position.items,
                currentQueueIndex = position.currentIndex,
                userQueuedSongIds = listOf(song.id) + state.userQueuedSongIds.filter { it != song.id }
            )
        }
    }

    fun removeFromQueue(index: Int, songId: String, wasUserQueued: Boolean) {
        updateQueueState { state ->
            val currentIdx = state.resolvedCurrentIndex()
            if (index == currentIdx || state.queue.getOrNull(index)?.id != songId) return@updateQueueState state
            state.copy(
                queue = QueueOps.removeAt(state.queue, index),
                currentQueueIndex = if (index < currentIdx) currentIdx - 1 else currentIdx,
                userQueuedSongIds = if (wasUserQueued) state.userQueuedSongIds.filter { it != songId } else state.userQueuedSongIds
            )
        }
    }

    fun restoreToQueue(song: Song, index: Int, wasUserQueued: Boolean, wasUpcoming: Boolean) {
        updateQueueState { state ->
            val currentIdx = state.resolvedCurrentIndex()
            val floor = if (wasUpcoming && currentIdx >= 0) currentIdx + 1 else 0
            val insertIdx = index.coerceIn(floor, state.queue.size)
            state.copy(
                queue = state.queue.toMutableList().apply { add(insertIdx, song) }.toList(),
                currentQueueIndex = if (currentIdx >= 0 && insertIdx <= currentIdx) currentIdx + 1 else currentIdx,
                userQueuedSongIds = if (wasUserQueued) state.userQueuedSongIds + song.id else state.userQueuedSongIds
            )
        }
    }

    fun clearQueue() {
        updateQueueState { state ->
            val currentIdx = state.resolvedCurrentIndex()
            state.copy(
                queue = if (currentIdx >= 0) state.queue.take(currentIdx + 1) else emptyList(),
                currentQueueIndex = currentIdx,
                userQueuedSongIds = emptyList()
            )
        }
    }

    fun reorderQueue(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        updateQueueState { state ->
            val position = QueueOps.move(state.queue, state.resolvedCurrentIndex(), fromIndex, toIndex)
            state.copy(queue = position.items, currentQueueIndex = position.currentIndex)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { userPrefs.clearRecentSearches() }
    }

    fun resumeLastSession() {
        val session = _uiState.value.lastSession ?: return
        viewModelScope.launch {
            val saved = userPrefs.loadSavedQueue()
            val idx = saved?.resumeIndexFor(session.song.id) ?: -1
            if (saved != null && idx >= 0) {
                updateQueueState(keepOriginalOrder = false) {
                    it.copy(
                        currentSong = saved.items[idx],
                        queue = saved.items,
                        currentQueueIndex = idx,
                        playlistQueueActive = saved.playlistActive,
                        userQueuedSongIds = saved.userQueuedIds
                    )
                }
                playSong(saved.items[idx], fromPlaylist = saved.playlistActive, preserveQueue = true, queueIndex = idx, startPositionMs = session.positionMs)
            } else {
                playSong(session.song, startPositionMs = session.positionMs)
            }
        }
    }

    fun activateSearch() {
        _uiState.update { it.copy(isSearchActive = true) }
    }

    fun setSearchQuery(query: String) {
        val trimmed = query.trim()
        val didYouMean = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.generatePhoneticSuggestions(trimmed)
        _uiState.update {
            it.copy(
                searchQuery = query,
                isSearchActive = true,
                searchPage = 1,
                hasMoreSearchResults = false,
                searchError = null,
                didYouMeanQuery = didYouMean,
                isSearching = trimmed.isNotEmpty(),
                searchTop = if (trimmed.isEmpty()) SearchTop() else it.searchTop,
                searchResults = if (trimmed.isEmpty()) emptyList() else it.searchResults,
                searchAlbumResults = if (trimmed.isEmpty()) emptyList() else it.searchAlbumResults
            )
        }
        searchJob?.cancel()
        loadSearchFilter(FILTER_PAUSE_MS)
        if (trimmed.isNotEmpty()) {
            val cacheKey = trimmed.lowercase()
            val cached = searchCache.get(cacheKey)
            if (cached != null) {
                _uiState.update {
                    it.copy(
                        searchResults = cached.songs,
                        searchAlbumResults = cached.albums,
                        hasMoreSearchResults = cached.hasMore,
                        searchTop = cached.top,
                        isSearching = false
                    )
                }
                searchJob = viewModelScope.launch { completeSearch(cached) }
                return
            }

            // Direct YouTube Link or Video ID instant resolution
            if (com.shyan.dreamin.data.service.YouTubeTrackResolver.isYouTubeQuery(trimmed)) {
                val videoId = com.shyan.dreamin.data.service.YouTubeTrackResolver.extractVideoId(trimmed)
                if (videoId != null) {
                    searchJob = viewModelScope.launch {
                        try {
                            val ytTrack = com.shyan.dreamin.data.service.YouTubeTrackResolver.resolveTrackFromVideoId(videoId)
                            if (ytTrack != null) {
                                _uiState.update {
                                    it.copy(
                                        searchResults = listOf(ytTrack),
                                        searchAlbumResults = emptyList(),
                                        searchTop = SearchTop(trimmed),
                                        hasMoreSearchResults = false,
                                        isSearching = false
                                    )
                                }
                            } else {
                                _uiState.update {
                                    it.copy(
                                        searchResults = emptyList(),
                                        searchAlbumResults = emptyList(),
                                        searchTop = SearchTop(trimmed),
                                        isSearching = false,
                                        searchError = "Could not resolve YouTube track. Please check the video link."
                                    )
                                }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            _uiState.update {
                                it.copy(
                                    searchResults = emptyList(),
                                    searchTop = SearchTop(trimmed),
                                    isSearching = false,
                                    searchError = "Error loading YouTube video: ${e.message}"
                                )
                            }
                        }
                    }
                    return
                }
            }

            searchJob = viewModelScope.launch {
                delay(SEARCH_PAUSE_MS)
                try {
                    // The catalog's own name for something typed in Tamil script. Other searches don't wait for it.
                    val nameDeferred = async { latinNames.of(trimmed) }
                    val songsDeferred = async(Dispatchers.IO) {
                        var songs = searchBothNames(trimmed, nameDeferred) { catalog.searchOnDevice(it, page = 1) }.distinctBy { it.id }
                        if (songs.isEmpty() && didYouMean != null) {
                            val altSongs = catalog.searchOnDevice(didYouMean, page = 1)
                            if (altSongs.isNotEmpty()) {
                                songs = altSongs
                            }
                        }
                        // Fallback to YouTube Music search if JioSaavn returns 0 results
                        if (songs.isEmpty()) {
                            try {
                                val ytSongs = com.shyan.dreamin.data.service.YouTubeTrackResolver.searchYouTubeMusic(trimmed, limit = 15)
                                if (ytSongs.isNotEmpty()) {
                                    songs = ytSongs
                                }
                            } catch (e: Exception) {
                                android.util.Log.d("MusicVM", "YouTube search fallback error: ${e.message}")
                            }
                        }
                        songs
                    }
                    val albumsDeferred = async(Dispatchers.IO) {
                        searchBothNames(trimmed, nameDeferred) { catalog.searchAlbumsOnDevice(it, limit = 8) }.distinctBy { it.id }
                    }

                    val rawSongs = songsDeferred.await()
                    val albums = albumsDeferred.await()

                    val found = withContext(Dispatchers.Default) { sortSearch(trimmed, nameDeferred.await(), rawSongs, albums, didYouMean) }
                    if (trimmed.length >= 2) userPrefs.addRecentSearch(trimmed)
                    if (found.songs.isNotEmpty() || albums.isNotEmpty()) searchCache.put(cacheKey, found)
                    _uiState.update {
                        it.copy(
                            searchResults = found.songs,
                            searchAlbumResults = albums,
                            hasMoreSearchResults = found.hasMore,
                            searchTop = found.top,
                            isSearching = false
                        )
                    }
                    completeSearch(found)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.e("MusicVM", "Search failed: ${e.javaClass.simpleName}: ${e.message}")
                    _uiState.update {
                        it.copy(
                            searchResults = emptyList(),
                            searchAlbumResults = emptyList(),
                            searchTop = SearchTop(trimmed),
                            isSearching = false,
                            searchError = "Couldn't reach search. Check your connection."
                        )
                    }
                }
            }
        } else {
            _uiState.update {
                it.copy(
                    isSearching = false,
                    searchResults = emptyList(),
                    searchAlbumResults = emptyList(),
                    didYouMeanQuery = null
                )
            }
        }
    }

    /** What [search] finds for [query], after what it finds for the [name] in English letters if that is another one. */
    private suspend fun <T> searchBothNames(query: String, name: Deferred<String>, search: suspend (String) -> List<T>): List<T> = coroutineScope {
        val typed = async { search(query) }
        val latin = name.await()
        if (latin == query) typed.await() else search(latin) + typed.await()
    }

    /**
     * Puts the best result on top and takes out the songs that are there twice. [name] is the [query] in
     * English letters.
     */
    private fun sortSearch(query: String, name: String, answer: List<Song>, albums: List<AlbumItem>, didYouMean: String?): SearchCacheEntry {
        val ranked = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.fuzzyRankSearchResults(name, answer)
        val state = _uiState.value
        val saved = state.favorites + state.downloadedSongs
        val mine = (saved + state.recentlyPlayed + state.topSongs).mapTo(HashSet()) { it.id }
        val languages = com.shyan.dreamin.data.local.HeardLanguages.ranked(
            heard = heardLanguages.counts(),
            saved = saved.map { it.language },
            charts = state.trendingCharts.map { it.language }
        )
        val found = com.shyan.dreamin.data.search.BestMatch.of(name, ranked, albums, languages, mine)
        val track = (found as? BestResult.Track)?.let { com.shyan.dreamin.data.search.SameSongs.bestCopyOf(it.song, ranked, mine) }
        val film = track?.let { com.shyan.dreamin.data.search.BestMatch.filmOf(it, albums, catalog.albumIdOf(it.id)) }
        // Out of a collection, the song gets the cover and the name of its film back.
        val best = track?.let { BestResult.Track(if (film == null) it else it.copy(artworkUrl = film.artworkUrl, album = film.title)) } ?: found
        val songs = com.shyan.dreamin.data.search.SameSongs.merge(ranked, mine + listOfNotNull(track?.id))
        val top = SearchTop(
            query = query,
            best = best,
            isMovieLoading = when (best) {
                is BestResult.Movie -> true
                is BestResult.Track -> film != null
                null -> false
            },
            lyrics = if (best == null && lyricLines.isWorthLookingUp(query, songs)) LyricLookup.Looking else LyricLookup.None,
            didYouMean = didYouMean
        )
        return SearchCacheEntry(songs, albums, hasMore = songs.isNotEmpty(), top = top, film = film ?: (best as? BestResult.Movie)?.album)
    }

    /**
     * Gets what takes longer than the results: the songs of the movie at the top, and the song that the
     * typed line of lyrics is from. Part of the search job, so the next letter typed cancels it.
     */
    private suspend fun completeSearch(entry: SearchCacheEntry) {
        val top = entry.top
        if (top.isMovieLoading) {
            val loaded = entry.film?.let { withContext(Dispatchers.IO) { fetchAlbumOrNull(it) } }?.takeIf { it.songs.size > 1 || top.best is BestResult.Movie }
            val songs = com.shyan.dreamin.data.search.SameSongs.merge(loaded?.songs.orEmpty()).sortedByDescending { it.playCount }
            showSearchTop(entry, top.copy(movie = loaded?.takeIf { songs.isNotEmpty() }?.copy(songs = songs), isMovieLoading = false), isFinal = loaded != null)
        } else if (top.lyrics == LyricLookup.Looking) {
            delay(LYRIC_LOOKUP_PAUSE_MS)
            val match = lyricLines.find(top.query, entry.songs)
            val next = if (match == null) top.copy(lyrics = LyricLookup.NotFound) else top.copy(best = BestResult.Track(match, isByLyrics = true), lyrics = LyricLookup.None)
            showSearchTop(entry, next, isFinal = match != null)
        }
    }

    /** Only an [isFinal] answer is remembered. The others may be better the next time. */
    private fun showSearchTop(entry: SearchCacheEntry, top: SearchTop, isFinal: Boolean) {
        if (isFinal) searchCache.put(top.query.lowercase(), entry.copy(top = top))
        _uiState.update { if (it.searchQuery.trim() == top.query) it.copy(searchTop = top) else it }
    }

    fun setSearchFilter(filter: SearchFilter) {
        if (_uiState.value.searchFilter == filter) return
        _uiState.update { it.copy(searchFilter = filter) }
        loadSearchFilter(pauseMs = 0L)
    }

    /** Loads what the open filter shows. All and Songs come with every search, so there is nothing to load. */
    private fun loadSearchFilter(pauseMs: Long) {
        filterJob?.cancel()
        val query = _uiState.value.searchQuery.trim()
        when (_uiState.value.searchFilter) {
            SearchFilter.All, SearchFilter.Songs -> Unit
            SearchFilter.Movies -> filterJob = loadList(query, pauseMs, movieLists, _uiState.value.searchMovies, ::findMovies) { list ->
                _uiState.update { it.copy(searchMovies = list) }
            }
            SearchFilter.Artists -> filterJob = loadList(query, pauseMs, artistLists, _uiState.value.searchArtists, artists::search) { list ->
                _uiState.update { it.copy(searchArtists = list) }
            }
        }
    }

    private fun <T> loadList(
        query: String,
        pauseMs: Long,
        known: android.util.LruCache<String, List<T>>,
        shown: SearchList<T>,
        find: suspend (String) -> List<T>,
        show: (SearchList<T>) -> Unit
    ): Job? {
        val key = query.lowercase()
        known.get(key)?.let { items ->
            show(SearchList(query, items))
            return null
        }
        if (query.isEmpty()) {
            show(SearchList())
            return null
        }
        // While typing, the last answer stays until the next one is there. A tap on the filter starts empty.
        show(if (pauseMs > 0L) shown.copy(isLoading = true, hasFailed = false) else SearchList(isLoading = true))
        return viewModelScope.launch {
            delay(pauseMs)
            try {
                val items = find(query)
                if (items.isNotEmpty()) known.put(key, items)
                show(SearchList(query, items))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicVM", "Search filter failed: ${e.message}")
                show(SearchList(query, hasFailed = true))
            }
        }
    }

    /** Films and other albums. The catalog lists every single as an album too, and those are left out. */
    private suspend fun findMovies(query: String): List<AlbumItem> {
        val albums = catalog.searchAlbumsOnDevice(latinNames.of(query), limit = MOVIES_LISTED).distinctBy { it.id }
        if (albums.isEmpty() && getApplication<Application>().isOffline()) throw java.io.IOException("No connection")
        return albums.filter { it.songCount >= SMALLEST_MOVIE }.ifEmpty { albums }
    }

    fun retrySearchFilter() = loadSearchFilter(pauseMs = 0L)

    fun openArtist(artist: ArtistItem) {
        _uiState.update { it.copy(selectedArtistProfile = ArtistProfile(name = artist.name, artworkUrl = artist.artworkUrl, isLoading = true)) }
        artistJob?.cancel()
        artistJob = viewModelScope.launch {
            val page = try {
                artists.open(artist)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("MusicVM", "Artist page failed: ${e.message}")
                null
            }
            val songs = page?.topSongs ?: catalog.searchOnDevice("${artist.name} hits", limit = 20)
            _uiState.update {
                if (it.selectedArtistProfile?.name != artist.name) it
                else it.copy(selectedArtistProfile = it.selectedArtistProfile.copy(topSongs = songs, isLoading = false))
            }
        }
    }

    fun retrySearch() {
        val q = _uiState.value.searchQuery
        if (q.isNotBlank()) {
            searchCache.remove(q.trim().lowercase())
            setSearchQuery(q)
        }
    }

    fun loadMoreSearchResults() {
        val state = _uiState.value
        if (!state.hasMoreSearchResults || state.isLoadingMoreSearch || state.searchQuery.length < 2) return
        if (state.isSearching || state.searchResults.any { it.id.startsWith("yt_") }) return
        val nextPage = state.searchPage + 1
        _uiState.update { it.copy(isLoadingMoreSearch = true) }
        viewModelScope.launch {
            try {
                val name = latinNames.of(state.searchQuery.trim())
                val songs = catalog.searchOnDevice(name, page = nextPage)
                val all = withContext(Dispatchers.Default) {
                    val ranked = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.fuzzyRankSearchResults(name, songs)
                    com.shyan.dreamin.data.search.SameSongs.append(state.searchResults, ranked)
                }
                _uiState.update {
                    // Another search may have started while this page was loading.
                    if (it.searchQuery != state.searchQuery) it.copy(isLoadingMoreSearch = false)
                    else it.copy(
                        searchResults = all,
                        searchPage = nextPage,
                        isLoadingMoreSearch = false,
                        hasMoreSearchResults = all.size > state.searchResults.size && nextPage < MOST_SEARCH_PAGES
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("MusicVM", "loadMore failed: ${e.message}")
                _uiState.update { it.copy(isLoadingMoreSearch = false) }
            }
        }
    }

    fun closeSearch() {
        searchJob?.cancel()
        filterJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                isSearchActive = false,
                isSearching = false,
                searchResults = emptyList(),
                searchAlbumResults = emptyList(),
                searchTop = SearchTop(),
                searchFilter = SearchFilter.All,
                searchMovies = SearchList(),
                searchArtists = SearchList(),
                didYouMeanQuery = null
            )
        }
    }

    fun clearSearch() {
        closeSearch()
    }

    fun refreshData() {
        android.util.Log.d("MusicVM", "Refreshing all data...")
        refreshCaches()
        // The Room collectors (history, favorites, playlists, downloads) are live flows that
        // were started once in init. Starting them again here only stacked duplicate collectors.
        loadChart(forceRefresh = true)
        _uiState.value.currentSong?.let { fetchRecommendations(it.id) }
    }

    private suspend fun fetchTrendingChartOnDevice(): List<Song> = withContext(Dispatchers.IO) {
        val trendingQueries = listOf(
            "The GOAT Yuvan songs",
            "Amaran GV Prakash",
            "Vettaiyan Anirudh",
            "Dragon Leon James",
            "Sai Abhyankkar Aasa Kooda",
            "Nilavuku En Mel Ennadi Kobam Dhanush",
            "Love Insurance Kompany Dheema",
            "Devara Anirudh Tamil",
            "Leo Anirudh hits",
            "Jailer Anirudh songs",
            "Thalapathy 69 Anirudh"
        )

        val deferredResults = trendingQueries.map { q ->
            async {
                catalog.searchOnDevice(q, limit = 3, targetLanguage = "tamil")
            }
        }

        val allSongs = mutableListOf<Song>()
        deferredResults.forEach { def ->
            allSongs.addAll(def.await())
        }

        OfficialSongFilter.cleanOfficialList(allSongs)
    }

    private fun loadChart(forceRefresh: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val cached = userPrefs.loadCachedChart()
            val hasStaleJunk = cached.any { it.title.contains("Scooty", ignoreCase = true) || it.title.contains("Don'u", ignoreCase = true) }
            val hasValidCache = cached.isNotEmpty() && !hasStaleJunk && cached.any { it.artist.isNotBlank() }

            if (forceRefresh) {
                _uiState.update { it.copy(isLoadingChart = true) }
            } else if (hasValidCache) {
                _uiState.update { it.copy(trendingCharts = cached, isLoadingChart = false) }
                prefetchTopTrendingArtworks(cached)
                // Defer background Apple Music chart sync by 10s to ensure 120 FPS startup smoothness
                delay(10000L)
            } else {
                _uiState.update { it.copy(isLoadingChart = true) }
            }

            // 1. Fetch Real-Time Live Top 50 Chart from Apple Music Official Feed (bounded concurrency)
            val liveChartSongs = mutableListOf<Song>()
            try {
                val pairs = com.shyan.dreamin.data.service.AppleChartsService.fetchLiveAppleTopCharts()
                val chartSemaphore = Semaphore(2)
                val deferredSearches = pairs.take(20).map { (t, a) ->
                    async {
                        chartSemaphore.withPermit {
                            // Only keep a catalog song that really matches the chart entry; the
                            // top search hit alone is often a different song. No language filter:
                            // the India chart mixes Hindi, English, Punjabi and Tamil songs.
                            catalog.findMatchingSong(t.replace(VM_RE_3, "").trim(), a)
                        }
                    }
                }
                deferredSearches.forEach { def ->
                    def.await()?.let { liveChartSongs.add(it) }
                }
            } catch (e: Exception) {
                android.util.Log.w("MusicVM", "Apple Live Chart fetch error: ${e.message}")
            }

            val finalTrending = if (liveChartSongs.isNotEmpty()) {
                OfficialSongFilter.cleanOfficialList(liveChartSongs)
            } else {
                fetchTrendingChartOnDevice()
            }

            if (finalTrending.isNotEmpty()) {
                _uiState.update { it.copy(trendingCharts = finalTrending, isLoadingChart = false) }
                userPrefs.saveChartCache(finalTrending)
                // Proactively resolve official movie posters for top 6 charts throttled
                finalTrending.take(6).forEach { chartSong ->
                    launch(Dispatchers.IO) { applyOfficialPoster(chartSong) }
                }
            } else {
                _uiState.update { it.copy(isLoadingChart = false) }
            }
        }
    }

    /**
     * Pull to refresh only needs fresh radio results and stream links. Posters and palettes are
     * kept (they are expensive to rebuild and do not go stale); songs whose cover lookup failed
     * recently get another chance.
     */
    private fun refreshCaches() {
        com.shyan.dreamin.data.repository.CatalogRepository.clearRadioCache()
        com.shyan.dreamin.data.service.AudioStreamResolver.clearCache()
        com.shyan.dreamin.data.service.OfficialArtworkService.forgetMisses()
    }

    /**
     * Gives [song] its official poster: uses the saved one when there is one, otherwise looks it up
     * in the background. The result is pushed to every list that shows the song.
     */
    private suspend fun applyOfficialPoster(song: Song, persistToHistory: Boolean = false) {
        try {
            com.shyan.dreamin.data.service.OfficialArtworkService.awaitRestored()
            val cached = com.shyan.dreamin.data.service.OfficialArtworkService.getCachedPoster(song)
            val poster = when {
                !cached.isNullOrBlank() -> cached
                song.artworkUrl.isBlank() || song.artworkUrl.contains("default") || cached == null ->
                    com.shyan.dreamin.data.service.OfficialArtworkService.resolveOfficialMoviePoster(song, background = true)
                else -> null
            }
            if (!poster.isNullOrBlank() && poster != song.artworkUrl) {
                updateSongArtworkAcrossApp(song.id, poster)
                if (persistToHistory) historyRepo.updateArtwork(song.id, poster)
            }
        } catch (e: Exception) { e.logIgnored("MusicPlayerViewModel") }
    }

    private var recommendationsJob: Job? = null

    private fun fetchRecommendations(songId: String) {
        val seedTitle = _uiState.value.currentSong?.artist
        // A newer song makes the old lookup pointless, so stop it instead of letting it keep
        // the network busy while the next song starts.
        recommendationsJob?.cancel()
        recommendationsJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val currentSong = _uiState.value.currentSong ?: return@launch
                val primaryArtist = primaryArtistOf(currentSong.artist)
                val ytRecSongs = catalog.resolveRadioCandidates(currentSong, limit = 12)

                val finalRecs = if (ytRecSongs.isNotEmpty()) {
                    OfficialSongFilter.cleanOfficialList(ytRecSongs, rejectHindi = true)
                        .filter { it.id != songId }
                } else {
                val fallback = catalog.searchOnDevice("$primaryArtist hits", limit = 10, targetLanguage = currentSong.language.ifBlank { "" })
                    OfficialSongFilter.cleanOfficialList(fallback, rejectHindi = true)
                        .filter { it.id != songId }
                }

                _uiState.update { it.copy(recommendations = finalRecs, recommendationSeedTitle = seedTitle) }
                finalRecs.forEach { recSong ->
                    launch(Dispatchers.IO) { applyOfficialPoster(recSong) }
                }
            } catch (e: Exception) {
                android.util.Log.w("MusicVM", "fetchRecommendations failed: ${e.message}")
            }
        }
    }

    fun toggleShuffle() {
        PlaybackQueueStore.update { QueueTransitions.toggleShuffle(it) }
    }

    fun toggleRepeat() {
        val next = when (PlaybackQueueStore.state.value.repeatMode) {
            TrackRepeatMode.OFF -> TrackRepeatMode.ALL
            TrackRepeatMode.ALL -> TrackRepeatMode.ONE
            TrackRepeatMode.ONE -> TrackRepeatMode.OFF
        }
        updateQueueState { it.copy(repeatMode = next) }
        controller?.let { applyPlayerModes(it) }
    }

    fun extractColorsFromArtwork(artworkUrl: String) {
        extractDominantColor(artworkUrl)
    }

    override fun onCleared() {
        controller?.removeListener(playerListener)
        isListenerAttached = false
        openPlaylistJob?.cancel()
        colorExtractJob?.cancel()
        currentPlayJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
