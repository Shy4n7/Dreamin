@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.shyan.dreamin.ui.screens

import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes

import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import kotlin.math.sin
import kotlin.math.cos
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.LazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.draw.blur
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.HazeMaterials
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.ui.components.AmbientSoundwaveHeader
import com.shyan.dreamin.ui.components.CatCard
import com.shyan.dreamin.ui.components.CatCardButton
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.components.FluidMeshGradientBackground
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke

/** The parts of the Library that also open as a full list. */
enum class LibraryList { Rewind, Playlists, Favourites, Downloads, PickFavourites }

/** What the Library shows: its page, a full list, or a night of Rewind on top of either. */
private data class LibraryPlace(val list: LibraryList?, val night: java.time.LocalDate?) {
    val depth: Int get() = when (list) {
        null -> 0
        LibraryList.PickFavourites -> 2
        else -> 1
    } + (if (night != null) 1 else 0)
}

internal val PAGE_PADDING = 16.dp
/** As high as Home's header, so nothing moves when the pages change. */
internal val HEADER_HEIGHT = 76.dp
private val CARD_SIZE = 135.dp
/** How many cards fit next to each other. With more, a link opens the full list. */
private const val CARDS_IN_VIEW = 2
private const val CARDS_ON_PAGE = 10
private const val DOWNLOADS_ON_PAGE = 5

/** What can be done with favourites and downloads, apart from playing them. */
@Immutable
class LibraryActions(
    val loadOwnSongs: suspend () -> OwnSongs = { OwnSongs() },
    val toggleFavourite: (Song) -> Unit = {},
    val loadDownloadOffer: (suspend (Long) -> DownloadOffer)? = null,
    val download: (songs: List<Song>, onlyOnWifi: Boolean) -> Unit = { _, _ -> },
    val downloadAll: (List<Song>) -> Unit = {},
    val downloadPlanNow: () -> Unit = {},
    val cancelDownloadPlan: () -> Unit = {},
    val removeDownloads: (List<Song>) -> Unit = {}
)

/**
 * Everything the person keeps, on one page: playlists, favourites and downloads. [openList] shows one of
 * them in full, in place of the page. [isOnTop] is false while something else covers the Library.
 */
@Composable
fun LibraryScreen(
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    openList: LibraryList? = null,
    onOpenList: (LibraryList?) -> Unit = {},
    rewind: RewindState = RewindState(emptyList(), emptyMap()) {},
    openNight: java.time.LocalDate? = null,
    onOpenNight: (java.time.LocalDate?) -> Unit = {},
    onPlaySongs: (List<Song>, Boolean) -> Unit = { _, _ -> },
    litHeader: LitHeader = remember { LitHeader() },
    isShown: Boolean = true,
    isOnTop: Boolean = isShown,
    state: PlayerUiState,
    onCreatePlaylist: (String, android.net.Uri?) -> Unit = { _, _ -> },
    onPlayPlaylist: (Long) -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    onSongClickInList: (Song, List<Song>) -> Unit,
    onDownloadPlaylist: (List<Song>) -> Unit = {},
    onImportSpotifyPlaylist: (String) -> Unit = {},
    onResetSpotifyImportState: () -> Unit = {},
    onSearchOnline: (String) -> Unit = {},
    onAddSuggestedTrack: (Long, Song, String) -> Unit = { _, _, _ -> },
    onFindMissingAgain: (SpotifyImportState.Success) -> Unit = {},
    onCheckClipboard: () -> Unit = {},
    onDismissDetectedSpotifyLink: () -> Unit = {},
    onSyncSpotifyPlaylist: (Long) -> Unit = {},
    onDismissSpotifySyncAlert: (Long) -> Unit = {},
    onUnlinkSpotifyPlaylist: (Long) -> Unit = {},
    onAddToQueue: (Song) -> Unit = {},
    downloadSizes: Map<String, Long> = emptyMap(),
    downloadPlan: DownloadPlan? = null,
    isDownloadingPlan: Boolean = false,
    actions: LibraryActions = LibraryActions(),
    onBottomAction: (BottomAction?) -> Unit = {}
) {
    val colors = LocalDreaminColors.current
    // Kept here, so the page is where the person left it when they come back from a full list.
    val pageState = rememberLazyListState()
    val nightsState = rememberLazyListState()
    var showCreateDialog by remember { mutableStateOf(false) }
    val onNewPlaylist = { showCreateDialog = true }
    val playColor by animateColorAsState(Color(state.dominantColor), DreaminMotion.ambient(), label = "library_play")
    var isDownloadSheetOpen by remember { mutableStateOf(false) }
    var favouritesSort by rememberSaveable { mutableStateOf(SongSort.Newest) }
    var downloadsSort by rememberSaveable { mutableStateOf(SongSort.Newest) }
    // Picking songs can start on the page and in the full list, and Back leads there again.
    var pickedFrom by rememberSaveable { mutableStateOf<LibraryList?>(null) }
    val openPicker = {
        pickedFrom = openList
        onOpenList(LibraryList.PickFavourites)
    }
    val fullPlaylists = remember(state.playlists) { state.playlists.filter { it.songCount > 0 } }
    val hasSongs = fullPlaylists.isNotEmpty() || state.recentlyPlayed.isNotEmpty() || state.downloadedSongs.isNotEmpty()
    val noFavourites: @Composable () -> Unit = {
        val pick = CatCardButton("Pick songs", Icons.Filled.Favorite, playColor, readableOn(playColor), openPicker)
        CatCard(if (hasSongs) "Tap the heart on songs you like, or pick some." else "Tap the heart on songs you like.", pick.takeIf { hasSongs }, Modifier.padding(vertical = 6.dp))
    }
    val downloadCard: (@Composable () -> Unit)? = when {
        downloadPlan != null -> {
            { DownloadPlanCard(downloadPlan, isDownloadingPlan, playColor, actions.downloadPlanNow, actions.cancelDownloadPlan) }
        }
        state.downloadedSongs.isNotEmpty() -> null
        fullPlaylists.isEmpty() || actions.loadDownloadOffer == null -> {
            { Hint(Icons.Outlined.Download, "No downloads yet", "Tap the download icon on any song to listen without internet") }
        }
        else -> {
            {
                Hint(Icons.Outlined.Download, "No downloads yet", "Songs you download play without internet") {
                    HintButton(Icons.Outlined.Download, "Download a playlist", playColor) { isDownloadSheetOpen = true }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        onCheckClipboard()
    }
    LaunchedEffect(state.spotifyImportState) {
        if (state.spotifyImportState !is SpotifyImportState.Idle) {
            showCreateDialog = true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // The pages have no background, so the light behind the header stays still while they change.
        AnimatedContent(
            targetState = LibraryPlace(openList, openNight),
            transitionSpec = {
                val side = if (targetState.depth > initialState.depth) 1 else -1
                (slideInHorizontally(DreaminMotion.standard()) { side * it / 4 } + fadeIn(tween(DreaminMotion.DurationMedium))) togetherWith
                    (slideOutHorizontally(DreaminMotion.standard()) { -side * it / 4 } + fadeOut(tween(DreaminMotion.DurationShort)))
            },
            label = "library_list"
        ) { place ->
            val isListShown = isShown && place.list == openList && place.night == openNight
            val night = remember(place, rewind.nights) { place.night?.let { date -> rewind.nights?.firstOrNull { it.date == date } } }
            if (night != null) {
                NightPage(
                    night = night,
                    rewind = rewind,
                    currentSong = state.currentSong,
                    playColor = Color(state.dominantColor),
                    litHeader = litHeader,
                    isShown = isListShown,
                    bottomPadding = bottomPadding,
                    onBack = { onOpenNight(null) },
                    onSongClick = { song -> onSongClickInList(song, night.songs) },
                    onPlay = { isShuffled -> onPlaySongs(night.songs, isShuffled) }
                )
                return@AnimatedContent
            }
            when (place.list) {
                null -> LibraryPage(
                    state = state,
                    playColor = playColor,
                    listState = pageState,
                    litHeader = litHeader,
                    isShown = isListShown,
                    bottomPadding = bottomPadding,
                    onNewPlaylist = onNewPlaylist,
                    onOpenList = onOpenList,
                    rewind = rewind,
                    onOpenNight = onOpenNight,
                    onOpenPlaylist = onOpenPlaylist,
                    onPlayPlaylist = onPlayPlaylist,
                    onSongClickInList = onSongClickInList,
                    onAddToQueue = onAddToQueue,
                    onSyncSpotifyPlaylist = onSyncSpotifyPlaylist,
                    onDismissSpotifySyncAlert = onDismissSpotifySyncAlert,
                    onUnlinkSpotifyPlaylist = onUnlinkSpotifyPlaylist,
                    noFavourites = noFavourites,
                    downloadCard = downloadCard
                )
                LibraryList.PickFavourites -> PickSongsPage(
                    favourites = state.favorites,
                    load = actions.loadOwnSongs,
                    playColor = playColor,
                    litHeader = litHeader,
                    isShown = isListShown,
                    isOnTop = isListShown && isOnTop,
                    bottomPadding = bottomPadding,
                    onBack = { onOpenList(pickedFrom) },
                    onToggle = actions.toggleFavourite
                )
                LibraryList.Rewind -> RewindPage(
                    rewind = rewind,
                    listState = nightsState,
                    litHeader = litHeader,
                    isShown = isListShown,
                    bottomPadding = bottomPadding,
                    onBack = { onOpenList(null) },
                    onOpenNight = onOpenNight
                )
                LibraryList.Playlists -> PlaylistsPage(
                    playlists = state.playlists,
                    playlistArtworks = state.playlistArtworks,
                    playColor = playColor,
                    litHeader = litHeader,
                    isShown = isListShown,
                    bottomPadding = bottomPadding,
                    onBack = { onOpenList(null) },
                    onNewPlaylist = onNewPlaylist,
                    onOpenPlaylist = onOpenPlaylist,
                    onPlayPlaylist = onPlayPlaylist
                )
                LibraryList.Favourites -> SongsPage(
                    title = "FAVOURITES",
                    searchHint = "Search favourites",
                    line = when (favouritesSort) {
                        SongSort.Newest -> "${songCount(state.favorites.size)}, newest first"
                        else -> "${songCount(state.favorites.size)}, by ${favouritesSort.label.lowercase()}"
                    }.takeIf { state.favorites.isNotEmpty() } ?: songCount(0),
                    songs = state.favorites,
                    currentSong = state.currentSong,
                    playColor = playColor,
                    litHeader = litHeader,
                    isShown = isListShown,
                    isOnTop = isListShown && isOnTop,
                    bottomPadding = bottomPadding,
                    onBack = { onOpenList(null) },
                    sort = favouritesSort,
                    sorts = FAVOURITE_SORTS,
                    onSort = { favouritesSort = it },
                    onSongClick = onSongClickInList,
                    onPlay = onPlaySongs,
                    onAddToQueue = onAddToQueue,
                    actions = {
                        if (hasSongs) HeaderAction(Icons.Filled.Add, "Pick songs", onClick = openPicker)
                        if (state.favorites.isNotEmpty()) {
                            val missing = remember(state.favorites, state.downloads) { state.favorites.filterNot(state.downloads::contains) }
                            val isOnTheWay = missing.isNotEmpty() && missing.all { it.id in state.downloadingSongIds }
                            when {
                                missing.isEmpty() -> HeaderAction(Icons.Outlined.DownloadDone, "All favourites are downloaded", colors.secondary) { actions.downloadAll(state.favorites) }
                                isOnTheWay -> HeaderAction(Icons.Outlined.Downloading, "Downloading favourites", colors.secondary) {}
                                else -> HeaderAction(Icons.Outlined.Download, "Download all favourites") { actions.downloadAll(missing) }
                            }
                        }
                    }
                ) { noFavourites() }
                LibraryList.Downloads -> SongsPage(
                    title = "DOWNLOADS",
                    searchHint = "Search downloads",
                    line = if (state.downloadedSongs.isEmpty()) songCount(0) else remember(state.downloadedSongs, downloadSizes) {
                        val bytes = state.downloadedSongs.sumOf { downloadSizes[it.id] ?: 0L }
                        songCount(state.downloadedSongs.size) + if (bytes > 0L) ", ${fileSize(bytes)}" else ""
                    },
                    songs = state.downloadedSongs,
                    currentSong = state.currentSong,
                    playColor = playColor,
                    litHeader = litHeader,
                    isShown = isListShown,
                    isOnTop = isListShown && isOnTop,
                    bottomPadding = bottomPadding,
                    onBack = { onOpenList(null) },
                    sort = downloadsSort,
                    sorts = SongSort.entries,
                    onSort = { downloadsSort = it },
                    onSongClick = onSongClickInList,
                    onPlay = onPlaySongs,
                    onAddToQueue = onAddToQueue,
                    sizes = downloadSizes,
                    onRemove = actions.removeDownloads,
                    onBottomAction = onBottomAction
                ) { downloadCard?.invoke() }
            }
        }

        // Floating Spotify Clipboard Detection Banner
        androidx.compose.animation.AnimatedVisibility(
            visible = state.detectedSpotifyClipboardUrl != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = (bottomPadding + 8.dp).coerceAtLeast(16.dp), start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = DreaminShapes.medium,
                color = colors.surfaceHigh,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val url = state.detectedSpotifyClipboardUrl ?: ""
                        onImportSpotifyPlaylist(url)
                        onDismissDetectedSpotifyLink()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.primary.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Spotify playlist detected", color = colors.onSurface, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        Text("Tap to import into your library", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                    }
                    IconButton(
                        onClick = onDismissDetectedSpotifyLink,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = colors.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }

    if (isDownloadSheetOpen && fullPlaylists.isNotEmpty() && actions.loadDownloadOffer != null) {
        DownloadPlaylistSheet(
            playlists = fullPlaylists,
            playlistArtworks = state.playlistArtworks,
            playColor = playColor,
            load = actions.loadDownloadOffer,
            onDownload = actions.download,
            onClosed = { isDownloadSheetOpen = false }
        )
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreateDialog = false },
            onCreate = { name, coverUri ->
                onCreatePlaylist(name, coverUri)
                showCreateDialog = false
            },
            spotifyImportState = state.spotifyImportState,
            onImportSpotify = onImportSpotifyPlaylist,
            onResetSpotifyImport = onResetSpotifyImportState,
            onSearchOnline = onSearchOnline,
            onAddSuggestedTrack = onAddSuggestedTrack,
            onFindMissingAgain = onFindMissingAgain,
            onDownloadAllOffline = onDownloadPlaylist,
            initialSpotifyUrl = state.detectedSpotifyClipboardUrl
        )
    }
}

@Composable
private fun LibraryPage(
    state: PlayerUiState,
    playColor: Color,
    listState: LazyListState,
    litHeader: LitHeader,
    isShown: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onNewPlaylist: () -> Unit,
    onOpenList: (LibraryList) -> Unit,
    rewind: RewindState,
    onOpenNight: (java.time.LocalDate) -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onPlayPlaylist: (Long) -> Unit,
    onSongClickInList: (Song, List<Song>) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onSyncSpotifyPlaylist: (Long) -> Unit,
    onDismissSpotifySyncAlert: (Long) -> Unit,
    onUnlinkSpotifyPlaylist: (Long) -> Unit,
    noFavourites: @Composable () -> Unit,
    downloadCard: (@Composable () -> Unit)?
) {
    val playlists = state.playlists
    val favourites = state.favorites
    val downloads = state.downloadedSongs
    val favouritesOnPage = remember(favourites) { favourites.take(CARDS_ON_PAGE) }
    val downloadsOnPage = remember(downloads) { downloads.take(DOWNLOADS_ON_PAGE) }
    val playlistRow = rememberLazyListState()

    LitHeaderPage(litHeader, isShown) { listState.headerFold() }

    // A row stays with the card it showed first, which would hide playlists that turn up in front of it.
    LaunchedEffect(playlists.firstOrNull()?.id) { playlistRow.scrollToItem(0) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = PAGE_PADDING)
    ) {
        item(key = "header", contentType = "Header") {
            PageHeader("LIBRARY", savedLine(playlists.size, favourites.size, downloads.size)) { NewPlaylistButton(onNewPlaylist) }
        }

        items(state.spotifySyncAlerts, key = { "alert_${it.playlistId}" }, contentType = { "SpotifySyncAlert" }) { alert ->
            SpotifySyncAlertBanner(
                alert = alert,
                onSync = { onSyncSpotifyPlaylist(alert.playlistId) },
                onDismiss = { onDismissSpotifySyncAlert(alert.playlistId) },
                onUnlink = { onUnlinkSpotifyPlaylist(alert.playlistId) },
                isSyncing = state.isSyncingSpotifyPlaylist
            )
        }

        val nights = rewind.nights
        item(key = "rewind_title", contentType = "SectionHeader") {
            LibrarySection("Rewind", nights?.size ?: 0, hasMore = (nights?.size ?: 0) > 1, link = "All nights") { onOpenList(LibraryList.Rewind) }
        }
        item(key = "rewind", contentType = "Rewind") {
            val newest = nights?.firstOrNull()
            when {
                newest != null -> LastNight(newest, rewind) { onOpenNight(newest.date) }
                nights != null -> NoNights()
                // Holds the place while the history is being read, so the page does not jump.
                else -> Spacer(modifier = Modifier.height(LAST_NIGHT_HEIGHT))
            }
        }

        item(key = "playlists_title", contentType = "SectionHeader") {
            LibrarySection("Playlists", playlists.size, hasMore = playlists.size > CARDS_IN_VIEW) { onOpenList(LibraryList.Playlists) }
        }
        item(key = "playlists", contentType = "PlaylistCards") {
            LazyRow(
                state = playlistRow,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 6.dp)
            ) {
                items(playlists, key = { it.id }, contentType = { "PlaylistCard" }) { playlist ->
                    PlaylistCard(
                        playlist = playlist,
                        artworkUrls = state.playlistArtworks[playlist.id] ?: emptyList(),
                        playColor = playColor,
                        modifier = Modifier.width(CARD_SIZE),
                        onOpen = { onOpenPlaylist(playlist.id) },
                        onPlay = { onPlayPlaylist(playlist.id) }
                    )
                }
                item(contentType = "NewPlaylistCard") { NewPlaylistCard(Modifier.width(CARD_SIZE), onNewPlaylist) }
            }
        }

        item(key = "favourites_title", contentType = "SectionHeader") {
            LibrarySection("Favourites", favourites.size, hasMore = favourites.size > 1) { onOpenList(LibraryList.Favourites) }
        }
        item(key = "favourites", contentType = "FavouriteCards") {
            if (favourites.isEmpty()) {
                noFavourites()
            } else {
                HorizontalSongCardsRow(
                    songs = favouritesOnPage,
                    currentSongId = state.currentSong?.id,
                    onSongClick = { song -> onSongClickInList(song, favourites) }
                )
            }
        }

        item(key = "downloads_title", contentType = "SectionHeader") {
            LibrarySection("Downloads", downloads.size, hasMore = downloads.size > 1) { onOpenList(LibraryList.Downloads) }
        }
        if (downloadCard != null) item(key = "download_card", contentType = "Hint") { downloadCard() }
        songRows(downloadsOnPage, state.currentSong, { song -> onSongClickInList(song, downloads) }, onAddToQueue)

        item(key = "bottom", contentType = "Spacer") { Spacer(modifier = Modifier.height(bottomPadding + 16.dp)) }
    }
}

/** All playlists, two next to each other. */
@Composable
private fun PlaylistsPage(
    playlists: List<com.shyan.dreamin.data.local.Playlist>,
    playlistArtworks: Map<Long, List<String>>,
    playColor: Color,
    litHeader: LitHeader,
    isShown: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onBack: () -> Unit,
    onNewPlaylist: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onPlayPlaylist: (Long) -> Unit
) {
    val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    LitHeaderPage(litHeader, isShown) {
        if (gridState.firstVisibleItemIndex == 0) (gridState.firstVisibleItemScrollOffset / HEADER_FOLD_PX).coerceIn(0f, 1f) else 1f
    }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = PAGE_PADDING),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }, contentType = "Header") {
            PageHeader("PLAYLISTS", counted(playlists.size, "playlist"), onBack) { NewPlaylistButton(onNewPlaylist) }
        }
        items(playlists, key = { it.id }, contentType = { "PlaylistCard" }) { playlist ->
            PlaylistCard(
                playlist = playlist,
                artworkUrls = playlistArtworks[playlist.id] ?: emptyList(),
                playColor = playColor,
                modifier = Modifier.fillMaxWidth(),
                onOpen = { onOpenPlaylist(playlist.id) },
                onPlay = { onPlayPlaylist(playlist.id) }
            )
        }
        item(key = "bottom", span = { GridItemSpan(maxLineSpan) }, contentType = "Spacer") {
            Spacer(modifier = Modifier.height(bottomPadding + 16.dp))
        }
    }
}

/** A page's name in the style of Home, with one line below it. */
@Composable
internal fun PageHeader(title: String, line: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) =
    PageHeader(title, onBack, actions) {
        Text(line, style = MaterialTheme.typography.bodyMedium, color = LocalDreaminColors.current.onSurfaceVariant)
    }

@Composable
internal fun PageHeader(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}, line: @Composable () -> Unit) {
    val colors = LocalDreaminColors.current
    Column(Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = HEADER_HEIGHT)) {
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack, modifier = Modifier.offset(x = (-8).dp).size(36.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.onSurface, modifier = Modifier.size(24.dp))
                }
            }
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 2.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            actions()
        }
        line()
    }
}

@Composable
private fun NewPlaylistButton(onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(Icons.Filled.Add, contentDescription = "New playlist", tint = LocalDreaminColors.current.onSurface, modifier = Modifier.size(24.dp))
    }
}

/** The title of a part of the page. With [hasMore], all of it is a link to the full list. */
@Composable
private fun LibrarySection(title: String, count: Int, hasMore: Boolean, link: String = "All $count", onShowAll: () -> Unit) {
    val colors = LocalDreaminColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 2.dp)
            .clip(DreaminShapes.small)
            .then(if (hasMore) Modifier.clickable(onClickLabel = "Show all", onClick = onShowAll) else Modifier)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (hasMore) {
            Text(link, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PlaylistCard(
    playlist: com.shyan.dreamin.data.local.Playlist,
    artworkUrls: List<String>,
    playColor: Color,
    modifier: Modifier,
    onOpen: () -> Unit,
    onPlay: () -> Unit
) {
    val menu = LocalItemMenu.current
    val haptic = com.shyan.dreamin.ui.theme.rememberDreaminHaptics()
    LibraryCard(
        title = playlist.name,
        line = playlistSongCount(playlist, artworkUrls),
        onClick = onOpen,
        onLongClick = { haptic.longPress(); menu.openPlaylist(playlist) },
        onMore = { menu.openPlaylist(playlist) },
        modifier = modifier
    ) {
        PlaylistCoverArt(
            artworkUrls = artworkUrls,
            coverUrl = playlist.coverUrl,
            shape = DreaminShapes.large,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .size(38.dp)
                .clip(CircleShape)
                .background(playColor)
                .clickable(onClick = onPlay),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = "Play ${playlist.name}",
                tint = readableOn(playColor),
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun NewPlaylistCard(modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    LibraryCard(title = "New playlist", line = "Create or import", onClick = onClick, modifier = modifier) {
        Box(Modifier.fillMaxSize().background(colors.surfaceHighest.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Add, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(34.dp))
        }
    }
}

/** A picture with two lines below it, in the look of Home's song cards. */
@Composable
private fun LibraryCard(
    title: String,
    line: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onMore: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    picture: @Composable BoxScope.() -> Unit
) {
    val colors = LocalDreaminColors.current
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(if (isPressed) 0.94f else 1f, DreaminMotion.standard(), label = "library_card_press")
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(DreaminShapes.large)
            .combinedClickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = colors.primary),
                onLongClickLabel = if (onLongClick != null) "More options" else null,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .padding(bottom = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(DreaminShapes.large)
                .border(1.dp, Color.White.copy(alpha = 0.08f), DreaminShapes.large),
            content = picture
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    color = colors.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    line,
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onMore != null) MoreOptionsButton(onClick = onMore, size = 28.dp, iconSize = 18.dp)
        }
    }
}

private val FAVOURITE_SORTS = listOf(SongSort.Newest, SongSort.Title, SongSort.Artist)

/** Says how to fill a part of the Library that is still empty, with a [button] that does it. */
@Composable
internal fun Hint(icon: ImageVector, title: String, text: String, button: (@Composable () -> Unit)? = null) {
    val colors = LocalDreaminColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(DreaminShapes.large)
            .background(colors.surfaceHighest.copy(alpha = 0.35f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = if (button == null) Alignment.CenterVertically else Alignment.Top
    ) {
        Box(Modifier.size(52.dp).clip(DreaminShapes.medium).background(colors.surfaceHighest.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.padding(start = 14.dp)) {
            Text(title, color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            if (button != null) Box(Modifier.padding(top = 10.dp, bottom = 2.dp)) { button() }
        }
    }
}

internal fun counted(count: Int, word: String): String = if (count == 1) "1 $word" else "$count ${word}s"

internal fun songCount(count: Int): String = counted(count, "song")

private fun playlistSongCount(playlist: com.shyan.dreamin.data.local.Playlist, artworkUrls: List<String>): String =
    songCount(if (playlist.songCount > 0) playlist.songCount else artworkUrls.size)

/** The line below the Library's name, which leaves out what there is none of. */
internal fun savedLine(playlists: Int, favourites: Int, downloads: Int): String =
    listOf(playlists to "playlist", favourites to "favourite", downloads to "download")
        .filter { (count, _) -> count > 0 }
        .joinToString { (count, word) -> counted(count, word) }
        .ifEmpty { "Nothing saved yet" }

@Composable
fun PlaylistCoverArt(
    artworkUrls: List<String>,
    coverUrl: String? = null,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    shape: androidx.compose.ui.graphics.Shape = DreaminShapes.medium,
    modifier: Modifier = Modifier
) {
    val colors = LocalDreaminColors.current
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(colors.surfaceHighest),
        contentAlignment = Alignment.Center
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            val urls = artworkUrls.filter { it.isNotBlank() }.distinct().take(4)
            when {
                urls.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        colors.primary.copy(alpha = 0.25f),
                                        colors.secondary.copy(alpha = 0.15f),
                                        colors.surfaceHighest
                                    )
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(size * 0.45f)
                        )
                    }
                }
                urls.size == 1 -> {
                    AsyncImage(
                        model = urls[0],
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
                urls.size == 2 -> {
                    Row(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(model = urls[0], contentDescription = null, modifier = Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                        Spacer(modifier = Modifier.width(1.dp).background(colors.background))
                        AsyncImage(model = urls[1], contentDescription = null, modifier = Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                    }
                }
                urls.size == 3 -> {
                    Row(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(model = urls[0], contentDescription = null, modifier = Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                        Spacer(modifier = Modifier.width(1.dp).background(colors.background))
                        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            AsyncImage(model = urls[1], contentDescription = null, modifier = Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Crop)
                            Spacer(modifier = Modifier.height(1.dp).background(colors.background))
                            AsyncImage(model = urls[2], contentDescription = null, modifier = Modifier.weight(1f).fillMaxWidth(), contentScale = ContentScale.Crop)
                        }
                    }
                }
                else -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            AsyncImage(model = urls[0], contentDescription = null, modifier = Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                            Spacer(modifier = Modifier.width(1.dp).background(colors.background))
                            AsyncImage(model = urls[1], contentDescription = null, modifier = Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                        }
                        Spacer(modifier = Modifier.height(1.dp).background(colors.background))
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            AsyncImage(model = urls[2], contentDescription = null, modifier = Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                            Spacer(modifier = Modifier.width(1.dp).background(colors.background))
                            AsyncImage(model = urls[3], contentDescription = null, modifier = Modifier.weight(1f).fillMaxHeight(), contentScale = ContentScale.Crop)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StatsTab(stats: com.shyan.dreamin.data.model.ListeningStats) {
    val colors = LocalDreaminColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "stats_this_week_header", contentType = "StatsHeader") {
            Text("This week", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.onSurface)
        }
        item(key = "stats_cards_row", contentType = "StatsCardsRow") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatsCard(
                    modifier = Modifier.weight(1f),
                    label = "Songs played",
                    value = "${stats.songsThisWeek}"
                )
                StatsCard(
                    modifier = Modifier.weight(1f),
                    label = "Minutes listened",
                    value = "${stats.minutesThisWeek}"
                )
            }
        }
        stats.topSongThisWeek?.let { song ->
            item(key = "stats_top_song_header", contentType = "StatsSubHeader") { Text("Top song", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface) }
            item(key = "stats_top_song_card", contentType = "StatsTopSongCard") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceHigh, DreaminShapes.medium)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = song.displayArtworkUrl,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp).clip(DreaminShapes.small),
                        contentScale = ContentScale.Crop
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(song.displayTitle, color = colors.onSurface, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    }
                }
            }
        }
        stats.topArtistThisWeek?.let { artist ->
            item(key = "stats_top_artist_header", contentType = "StatsSubHeader") { Text("Top artist", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface) }
            item(key = "stats_top_artist_card", contentType = "StatsTopArtistCard") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceHigh, DreaminShapes.medium)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Person, contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(artist, color = colors.onSurface, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        if (stats.songsThisWeek == 0) {
            item(key = "stats_empty_card", contentType = "StatsEmptyCard") {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Text("Play some songs to see your stats here", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        item(key = "stats_bottom_spacer", contentType = "StatsSpacer") { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
fun StatsCard(modifier: Modifier = Modifier, label: String, value: String) {
    val colors = LocalDreaminColors.current
    Column(
        modifier = modifier
            .background(colors.surfaceHigh, DreaminShapes.medium)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold, color = colors.primary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
fun SpotifySyncAlertBanner(
    alert: com.shyan.dreamin.data.model.SpotifySyncAlert,
    onSync: () -> Unit,
    onDismiss: () -> Unit,
    onUnlink: () -> Unit,
    isSyncing: Boolean = false
) {
    val colors = LocalDreaminColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        shape = DreaminShapes.medium,
        color = colors.surfaceHigh,
        border = BorderStroke(1.dp, if (alert.isUnavailable) colors.surfaceHighest else colors.primary.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(DreaminShapes.small)
                    .background(if (alert.isUnavailable) colors.surfaceHigh else colors.primary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (alert.isUnavailable) Icons.Filled.LinkOff else Icons.Filled.Sync,
                    contentDescription = null,
                    tint = if (alert.isUnavailable) colors.onSurfaceVariant else colors.primary,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (alert.isUnavailable) {
                        "${alert.playlistName} is unavailable"
                    } else {
                        "${alert.newTrackCount} new ${if (alert.newTrackCount == 1) "song" else "songs"} in ${alert.playlistName}"
                    },
                    color = colors.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (alert.isUnavailable) "Spotify playlist is no longer public" else "Spotify playlist updated — tap to sync",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (alert.isUnavailable) {
                Button(
                    onClick = onUnlink,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.surfaceHighest,
                        contentColor = colors.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = DreaminShapes.small,
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("Keep local", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Button(
                    onClick = onSync,
                    enabled = !isSyncing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = DreaminShapes.small,
                    modifier = Modifier.height(30.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            color = Color.Black,
                            strokeWidth = 1.5.dp
                        )
                    } else {
                        Text("Sync now", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(24.dp)
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
        }
    }
}

