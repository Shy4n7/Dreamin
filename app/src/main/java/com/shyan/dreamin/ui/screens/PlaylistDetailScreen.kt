@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.shyan.dreamin.ui.screens

import com.shyan.dreamin.ui.theme.rememberDreaminHaptics

import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.DreaminColors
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.LazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.platform.LocalContext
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
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.components.FluidMeshGradientBackground
import com.shyan.dreamin.ui.components.LightPage
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics






private fun formatTotalPlaylistDuration(songs: List<Song>): String {
    val totalSecs = songs.sumOf {
        val d = it.duration.toLong()
        if (d > 10_000L) d / 1000L else d
    }
    if (totalSecs <= 0) return ""
    val hours = totalSecs / 3600
    val minutes = (totalSecs % 3600) / 60
    return if (hours > 0) {
        "${hours} hr ${minutes} min"
    } else {
        "${minutes} min"
    }
}

enum class PlaylistSortOrder(val label: String) {
    Custom("Custom"),
    Title("Title"),
    Artist("Artist"),
    Duration("Duration")
}


private val ROW_SWIPE_REVEAL = 4.dp
private val ROW_SWIPE_ACTION = 42.dp
private val ROW_SWIPE_MAX = 56.dp
/** Shadow under a row being dragged (was 24 px on a 440 dpi screen). */
private val ROW_DRAG_ELEVATION = 8.7.dp
/** A list this long gets a handle for moving through it quickly. */
private const val QUICK_SCROLL_FROM = 20

private enum class PlaylistBarState { Browsing, Searching, Editing }

// Header scroll effects (were raw pixels tuned on a ~3x screen).
private val HEADER_ROW_STEP = 73.dp

@Composable
fun PlaylistDetailScreen(
    playlist: com.shyan.dreamin.data.local.Playlist,
    songs: List<Song>,
    currentSong: Song?,
    playbackState: PlaybackState = PlaybackState.Idle,
    onPlayPause: () -> Unit = {},
    downloadedSongIds: Set<String> = emptySet(),
    downloadingSongIds: Set<String> = emptySet(),
    onBack: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onPlaySongs: (songs: List<Song>, isShuffled: Boolean) -> Unit,
    onDownloadAll: () -> Unit = {},
    onDownloadSong: (Song) -> Unit = {},
    onRemoveSong: (String) -> Unit,
    onRemoveSongs: (Set<String>) -> Unit = {},
    onReorderSong: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    onReorderFinished: () -> Unit = {},
    onRename: (String) -> Unit,
    onUpdateCover: (android.net.Uri?) -> Unit = {},
    onAddSong: (Song) -> Unit = {},
    onSearchOnline: suspend (String) -> List<Song> = { emptyList() },
    onAddToQueue: (Song) -> Unit = {},
    onUpdateSongArtwork: ((Song, String) -> Unit)? = null,
    onSyncSpotify: () -> Unit = {},
    isSyncingSpotify: Boolean = false,
    spotifySyncResult: SpotifySyncResult? = null,
    quickPickSongs: List<Song> = emptyList(),
    initialArtworkUrl: String? = null,
    ambientDominantColor: Color = Color.Unspecified,
    isShown: Boolean = true,
    isLit: Boolean = false,
    litHeader: LitHeader = remember { LitHeader() },
    onLight: (LightPage) -> Unit = {},
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp
) {
    val colors = LocalDreaminColors.current
    val context = LocalContext.current
    val haptic = rememberDreaminHaptics()
    val menu = LocalItemMenu.current
    var showAddSongsSheet by remember { mutableStateOf(false) }
    var selectedSongForPosterPicker by remember { mutableStateOf<Song?>(null) }
    var isSearchActive by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val playingId = remember(currentSong?.id) { currentSong?.id }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val syncResult = spotifySyncResult?.takeIf { it.playlistId == playlist.id }
    val syncPhase = com.shyan.dreamin.ui.components.rememberActionPhase(
        busy = isSyncingSpotify,
        resultId = syncResult?.id ?: 0L,
        succeeded = syncResult?.let { !it.failed },
        haptics = haptic,
        onResult = { ok ->
            val added = syncResult?.added ?: 0
            val message = when {
                !ok -> "Couldn't sync with Spotify. Try again."
                added == 1 -> "Added 1 song from Spotify"
                added > 1 -> "Added $added songs from Spotify"
                (syncResult?.missing ?: 0) > 0 -> "Nothing new. ${syncResult?.missing} still not found."
                else -> "Already up to date with Spotify"
            }
            scope.launch { snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short) }
        }
    )
    val removeWithUndo: (Song) -> Unit = { song ->
        onRemoveSong(song.id)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "\"${song.displayTitle}\" removed from playlist",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) onAddSong(song)
        }
    }
    val durationLabel = remember(songs) { formatTotalPlaylistDuration(songs) }

    var sortOrder by remember { mutableStateOf(PlaylistSortOrder.Custom) }
    var sortAscending by remember { mutableStateOf(true) }
    // Selecting songs, moving them, and changing the name and the cover are one mode, behind the pencil.
    var isEditing by remember { mutableStateOf(false) }
    var editedName by remember { mutableStateOf("") }
    var placeBeforeSearch by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val selectedSongIds = remember { mutableStateListOf<String>() }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val defaultRowHeightPx = with(LocalDensity.current) { 70.dp.toPx() }
    val itemHeightPx = remember { mutableFloatStateOf(defaultRowHeightPx) }
    val headerDensity = LocalDensity.current
    val headerRowStepPx = with(headerDensity) { HEADER_ROW_STEP.toPx() }
    val focus = LocalFocusManager.current

    val startEditing = {
        editedName = playlist.name
        isEditing = true
    }
    val stopEditing = {
        focus.clearFocus()
        isEditing = false
        selectedSongIds.clear()
    }
    val closeSearch = {
        focus.clearFocus()
        isSearchActive = false
        searchQuery = ""
    }
    BackHandler(enabled = isShown) {
        when {
            isEditing -> stopEditing()
            isSearchActive -> closeSearch()
            else -> onBack()
        }
    }

    // Guard against flash of empty-state while DB flow delivers first emission
    var isInitialLoad by remember(playlist.id) { mutableStateOf(true) }
    LaunchedEffect(playlist.id, songs.size) {
        if (songs.isNotEmpty()) {
            isInitialLoad = false
        } else {
            // Safety timeout: if songs stay empty after 700ms, it really is an empty playlist
            kotlinx.coroutines.delay(700)
            isInitialLoad = false
        }
    }

    val detailCoverPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri: android.net.Uri? ->
        if (uri != null) onUpdateCover(uri)
    }

    val allDownloaded = remember(songs, downloadedSongIds) {
        songs.isNotEmpty() && songs.all { downloadedSongIds.contains(it.id) }
    }

    val heroArt = remember(playlist.coverUrl, songs, initialArtworkUrl) {
        playlist.coverUrl?.takeIf { it.isNotBlank() }
            ?: songs.firstOrNull()?.displayArtworkUrl
            ?: initialArtworkUrl
    }

    // 🎨 1. Dynamic Tri-Tone Background Mesh extracted from Cover Art / First Song
    // Zero-Flash Immediate Triad: Check memory cache synchronously before first composition
    val cachedImmediateTriad = remember(playlist.id, heroArt) {
        com.shyan.dreamin.data.service.PaletteMemoryCache.getCachedTriad("playlist_${playlist.id}")
            ?: (heroArt?.let { com.shyan.dreamin.data.service.PaletteMemoryCache.getCachedTriad(it) })
            ?: (heroArt?.let { com.shyan.dreamin.data.service.PaletteMemoryCache.getCachedColor(it) }?.let { dom ->
                com.shyan.dreamin.data.service.PaletteTriad(
                    dominant = dom.toArgb(),
                    secondary = colors.surfaceHigh.toArgb(),
                    accent = colors.surfaceHighest.toArgb()
                )
            })
    }

    val fallbackDominant = remember(ambientDominantColor, colors.primary) {
        if (ambientDominantColor != Color.Unspecified) ambientDominantColor.toArgb() else colors.primary.toArgb()
    }

    var extractedTriad by remember(playlist.id) {
        mutableStateOf(
            cachedImmediateTriad ?: com.shyan.dreamin.data.service.PaletteTriad(
                dominant = fallbackDominant,
                secondary = colors.surfaceHigh.toArgb(),
                accent = colors.surfaceHighest.toArgb()
            )
        )
    }

    LaunchedEffect(heroArt) {
        if (!heroArt.isNullOrBlank()) {
            val cached = com.shyan.dreamin.data.service.PaletteMemoryCache.getCachedTriad(heroArt)
                ?: com.shyan.dreamin.data.service.PaletteMemoryCache.getCachedTriad("playlist_${playlist.id}")
            if (cached != null) {
                extractedTriad = cached
                com.shyan.dreamin.data.service.PaletteMemoryCache.putTriad("playlist_${playlist.id}", cached)
            } else {
                val triad = com.shyan.dreamin.data.service.PaletteMemoryCache.extractPaletteTriad(context, heroArt)
                extractedTriad = triad
                com.shyan.dreamin.data.service.PaletteMemoryCache.putTriad("playlist_${playlist.id}", triad)
            }
        }
    }
    val animatedDominant by animateColorAsState(
        targetValue = Color(extractedTriad.dominant),
        animationSpec = tween(DreaminMotion.DurationAmbient, easing = FastOutSlowInEasing),
        label = "playlist_ambient_dominant"
    )

    // 🔍 2. In-Playlist Sorting & Instant Search
    val listState = rememberLazyListState()
    val isListDragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isListDragged) { if (isListDragged) focus.clearFocus() }
    // What was found starts at the top. After the search the list is back where it was.
    LaunchedEffect(isSearchActive, searchQuery) {
        if (isSearchActive) {
            listState.scrollToItem(0)
        } else {
            placeBeforeSearch?.let { (item, offset) -> listState.scrollToItem(item, offset) }
            placeBeforeSearch = null
        }
    }
    val sortedSongs = remember(songs, sortOrder, sortAscending) {
        when (sortOrder) {
            PlaylistSortOrder.Custom -> songs
            PlaylistSortOrder.Title -> sortByPrecomputedKey(songs, sortAscending) { it.displayTitle.lowercase() }
            PlaylistSortOrder.Artist -> sortByPrecomputedKey(songs, sortAscending) { it.artist.lowercase() }
            PlaylistSortOrder.Duration -> if (sortAscending) songs.sortedBy { it.duration } else songs.sortedByDescending { it.duration }
        }
    }
    val finder = remember(sortedSongs) { SongFinder(sortedSongs) }
    val filteredSongs = remember(finder, searchQuery) { finder.find(searchQuery) }
    val searchWords = remember(searchQuery) { SongFinder.wordsOf(searchQuery) }
    // A song that was found keeps the number it has in the whole list.
    val numbers = remember(sortedSongs) { HashMap<String, Int>(sortedSongs.size).also { all -> sortedSongs.forEachIndexed { i, song -> all.putIfAbsent(song.id, i + 1) } } }

    val playlistSongKeys = remember(filteredSongs) {
        val countMap = HashMap<String, Int>(filteredSongs.size)
        filteredSongs.map { song ->
            val count = countMap[song.id] ?: 0
            countMap[song.id] = count + 1
            if (count == 0) song.id else "${song.id}#$count"
        }
    }

    // Moves the dragged row by [delta] and swaps it with a neighbour once it has travelled a full
    // row height. Used by both the finger and the edge auto scroll.
    val applyReorderDrag: (Float) -> Unit = { delta ->
        val from = draggingIndex
        if (from != null) {
            dragOffsetY += delta
            val targetIdx = (from + (dragOffsetY / itemHeightPx.floatValue).toInt())
                .coerceIn(0, filteredSongs.lastIndex)
            if (targetIdx != from) {
                onReorderSong(from, targetIdx)
                dragOffsetY -= (targetIdx - from) * itemHeightPx.floatValue
                draggingIndex = targetIdx
                haptic.tick()
            }
        }
    }
    com.shyan.dreamin.ui.components.ReorderEdgeAutoScroll(
        draggingKey = draggingKey,
        listState = listState,
        dragOffsetY = { dragOffsetY },
        onScrolled = { consumed -> applyReorderDrag(consumed) }
    )

    val isPlayingThisPlaylist = remember(currentSong?.id, songs, playbackState) {
        currentSong != null && songs.any { it.id == currentSong.id } && playbackState == PlaybackState.Playing
    }

    val artworkUrls = remember(songs) { songs.take(4).map { it.displayArtworkUrl } }
    val countLine = if (durationLabel.isBlank()) songCount(songs.size) else "${songCount(songs.size)}, $durationLabel"
    val showsPause = isPlayingThisPlaylist && searchQuery.isBlank()
    val play: (Boolean) -> Unit = { isShuffled ->
        if (showsPause && !isShuffled) onPlayPause() else onPlaySongs(filteredSongs, isShuffled)
    }
    val pickCover = {
        detailCoverPickerLauncher.launch(
            androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }
    val openSearch = {
        placeBeforeSearch = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        isSearchActive = true
    }
    // The title moves into the bar once the header has scrolled away, and the buttons once theirs have.
    val isTitleGone by remember { derivedStateOf { listState.firstVisibleItemIndex >= 1 } }
    val areButtonsGone by remember { derivedStateOf { listState.firstVisibleItemIndex >= 2 } }

    if (isLit) LitHeaderPage(litHeader, isShown) { listState.headerFold() }
    LaunchedEffect(playlist.id, heroArt, extractedTriad) {
        onLight(LightPage(playlist.id, heroArt, Color(extractedTriad.dominant), Color(extractedTriad.secondary)))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // With the app's light behind it the page has no background of its own.
            .then(if (isLit) Modifier else Modifier.background(colors.background))
            // Keeps taps between the songs from reaching the page below.
            .pointerInput(Unit) {}
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!isLit) {
                FluidMeshGradientBackground(
                    dominantColor = Color(extractedTriad.dominant),
                    secondaryColor = Color(extractedTriad.secondary),
                    accentColor = Color(extractedTriad.accent),
                    backgroundColor = colors.background,
                    isPlaying = isPlayingThisPlaylist,
                    isHeaderMode = true,
                    scrollOffsetProvider = {
                        listState.firstVisibleItemScrollOffset.toFloat() + (listState.firstVisibleItemIndex * headerRowStepPx)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 4.dp)
            ) {
                AnimatedContent(
                    targetState = when {
                        isEditing -> PlaylistBarState.Editing
                        isSearchActive -> PlaylistBarState.Searching
                        else -> PlaylistBarState.Browsing
                    },
                    transitionSpec = {
                        fadeIn(tween(DreaminMotion.DurationMedium)) togetherWith fadeOut(tween(DreaminMotion.DurationShort))
                    },
                    label = "playlist_bar"
                ) { bar ->
                    PlaylistBar {
                        when (bar) {
                            PlaylistBarState.Editing -> {
                                BarButton(Icons.Filled.Close, "Stop editing", onClick = stopEditing)
                                Text(
                                    if (isTitleGone && selectedSongIds.isNotEmpty()) "${selectedSongIds.size} selected" else "Edit playlist",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f).padding(start = 4.dp)
                                )
                                Button(
                                    onClick = {
                                        val name = editedName.trim()
                                        if (name.isNotEmpty() && name != playlist.name) onRename(name)
                                        stopEditing()
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = animatedDominant, contentColor = readableOn(animatedDominant)),
                                    contentPadding = PaddingValues(horizontal = 20.dp),
                                    modifier = Modifier.height(44.dp)
                                ) { Text("Done", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold) }
                            }
                            PlaylistBarState.Searching -> {
                                val field = remember { FocusRequester() }
                                LaunchedEffect(Unit) { if (searchQuery.isEmpty()) runCatching { field.requestFocus() } }
                                BarButton(Icons.AutoMirrored.Filled.ArrowBack, "Close search", onClick = closeSearch)
                                SongSearchRow(
                                    query = searchQuery,
                                    onQueryChange = { searchQuery = it },
                                    hint = "Search ${songCount(songs.size)}",
                                    playColor = animatedDominant,
                                    canPlay = filteredSongs.isNotEmpty(),
                                    onPlay = play,
                                    isPlaying = showsPause,
                                    focusRequester = field
                                )
                            }
                            PlaylistBarState.Browsing -> {
                                BarButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", onClick = onBack)
                                if (isTitleGone) SmallPlaylistTitle(playlist, artworkUrls, songCount(songs.size)) else Spacer(Modifier.weight(1f))
                                if (areButtonsGone) {
                                    BarButton(Icons.Outlined.Search, "Search in playlist", onClick = openSearch)
                                    PlayControls(animatedDominant, canPlay = filteredSongs.isNotEmpty(), isPlaying = showsPause, onPlay = play)
                                } else {
                                    if (playlist.spotifyPlaylistId != null) {
                                        IconButton(onClick = onSyncSpotify, enabled = !isSyncingSpotify, modifier = Modifier.size(44.dp)) {
                                            com.shyan.dreamin.ui.components.ActionPhaseIcon(phase = syncPhase, tint = colors.primary, errorTint = colors.error) {
                                                Icon(Icons.Filled.Sync, contentDescription = "Sync with Spotify", tint = colors.primary, modifier = Modifier.size(22.dp))
                                            }
                                        }
                                    }
                                    BarButton(Icons.Filled.Add, "Add songs to playlist") { showAddSongsSheet = true }
                                    BarButton(Icons.Outlined.Edit, "Edit playlist", onClick = startEditing)
                                }
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = PAGE_PADDING),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                    if (!isSearchActive) {
                        item(key = "playlist_header", contentType = "PlaylistHeader") {
                            if (isEditing) {
                                PlaylistEditHeader(
                                    playlist = playlist,
                                    artworkUrls = artworkUrls,
                                    name = editedName,
                                    onNameChange = { editedName = it },
                                    hint = when {
                                        songs.isEmpty() -> "Tap the cover to change it"
                                        sortOrder == PlaylistSortOrder.Custom -> "Drag to move, tap to select"
                                        else -> "Tap to select. Songs move only in the custom order"
                                    },
                                    onPickCover = pickCover,
                                    onRemoveCover = { onUpdateCover(null) }
                                )
                            } else {
                                PlaylistHeader(playlist, artworkUrls, countLine) {
                                    if (songs.isEmpty()) {
                                        if (!isInitialLoad) HeaderChip(Icons.Filled.Add, "Add songs") { showAddSongsSheet = true }
                                    } else {
                                        DownloadAllChip(allDownloaded) {
                                            onDownloadAll()
                                            scope.launch { snackbarHostState.showSnackbar("Downloading all songs", duration = SnackbarDuration.Short) }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isInitialLoad && songs.isNotEmpty()) {
                        item(key = "playlist_controls", contentType = "PlaylistControls") {
                            when {
                                isEditing -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (selectedSongIds.isEmpty()) songCount(filteredSongs.size) else "${selectedSongIds.size} of ${filteredSongs.size} selected",
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface, modifier = Modifier.weight(1f)
                                    )
                                    val isAllSelected = selectedSongIds.size == filteredSongs.size
                                    TextButton(onClick = {
                                        selectedSongIds.clear()
                                        if (!isAllSelected) selectedSongIds.addAll(filteredSongs.map { it.id })
                                    }) {
                                        Text(if (isAllSelected) "Deselect" else "Select all", color = colors.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                                isSearchActive -> Text(
                                    if (searchQuery.isBlank()) songCount(songs.size) else "${songCount(filteredSongs.size)} found",
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                                )
                                else -> SongSearchRow(
                                    query = "",
                                    onQueryChange = {},
                                    hint = "Search ${songCount(songs.size)}",
                                    playColor = animatedDominant,
                                    canPlay = true,
                                    onPlay = play,
                                    modifier = Modifier.padding(bottom = 4.dp),
                                    isPlaying = showsPause,
                                    onOpenSearch = openSearch,
                                    trailing = {
                                        SortButton(
                                            PlaylistSortOrder.entries.map { order ->
                                                SortChoice(
                                                    label = order.label,
                                                    icon = when (order) {
                                                        PlaylistSortOrder.Custom -> Icons.Outlined.Reorder
                                                        PlaylistSortOrder.Title -> Icons.Outlined.SortByAlpha
                                                        PlaylistSortOrder.Artist -> Icons.Outlined.Person
                                                        PlaylistSortOrder.Duration -> Icons.Outlined.Schedule
                                                    },
                                                    isChosen = sortOrder == order,
                                                    direction = if (order == PlaylistSortOrder.Custom) null else if (sortAscending) "Asc" else "Desc"
                                                ) {
                                                    sortAscending = if (sortOrder == order) !sortAscending else true
                                                    sortOrder = order
                                                }
                                            },
                                            accent = colors.primary
                                        )
                                    }
                                )
                            }
                        }
                    }

                    if (isInitialLoad) {
                        // Skeleton shimmer while songs are loading from DB
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                repeat(5) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(DreaminShapes.medium)
                                            .background(colors.surfaceHighest.copy(alpha = 0.45f))
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(DreaminShapes.medium)
                                                .background(colors.surfaceHigh)
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.62f)
                                                    .height(14.dp)
                                                    .clip(DreaminShapes.small)
                                                    .background(colors.surfaceHigh)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.40f)
                                                    .height(11.dp)
                                                    .clip(DreaminShapes.small)
                                                    .background(colors.surfaceHigh.copy(alpha = 0.6f))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else if (songs.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(DreaminShapes.medium)
                                    .background(colors.surfaceHighest.copy(alpha = 0.55f))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Quick add recommendations",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.onSurface
                                    )
                                    TextButton(onClick = { showAddSongsSheet = true }) {
                                        Text("Search all", color = animatedDominant, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    }
                                }

                                val suggested = remember(quickPickSongs, songs) {
                                    val existingIds = songs.map { it.id }.toSet()
                                    quickPickSongs.filterNot { existingIds.contains(it.id) }.take(6)
                                }
                                if (suggested.isNotEmpty()) {
                                    suggested.forEach { s ->
                                        val isAdded = songs.any { it.id == s.id }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(DreaminShapes.medium)
                                                .background(colors.surfaceHigh.copy(alpha = 0.4f))
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            AsyncImage(
                                                model = s.displayArtworkUrl,
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(DreaminShapes.small),
                                                contentScale = ContentScale.Crop
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    s.displayTitle,
                                                    color = colors.onSurface,
                                                    fontWeight = FontWeight.SemiBold,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    s.artist,
                                                    color = colors.onSurfaceVariant,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    if (!isAdded) {
                                                        onAddSong(s)
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar(
                                                                "Added \"${s.displayTitle}\"",
                                                                duration = SnackbarDuration.Short
                                                            )
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isAdded) Icons.Filled.Check else Icons.Filled.Add,
                                                    contentDescription = "Add",
                                                    tint = if (isAdded) colors.secondary else animatedDominant,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Text(
                                        "No songs in playlist yet. Tap below to search and add tracks from the catalog.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { showAddSongsSheet = true },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = animatedDominant),
                                        shape = DreaminShapes.medium
                                    ) {
                                        Text("Search Songs to Add", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    } else if (filteredSongs.isEmpty() && searchQuery.isNotBlank()) {
                        item {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth().padding(32.dp)
                            ) {
                                Text(
                                    "No tracks found for \"$searchQuery\"",
                                    color = colors.onSurface,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                TextButton(onClick = { searchQuery = "" }) {
                                    Text("Clear filter", color = animatedDominant, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = filteredSongs,
                            key = { idx, song -> playlistSongKeys.getOrNull(idx) ?: "${song.id}_$idx" },
                            contentType = { _, _ -> "PlaylistSongRow" }
                        ) { idx, song ->
                            val isDownloaded = downloadedSongIds.contains(song.id)
                            val isDownloading = downloadingSongIds.contains(song.id)
                            val isSelected = selectedSongIds.contains(song.id)
                            val rowKey = playlistSongKeys.getOrNull(idx) ?: "${song.id}_$idx"
                            val isDragging = draggingKey != null && draggingKey == rowKey
                            val isReorderable = sortOrder == PlaylistSortOrder.Custom && searchQuery.isBlank() && isEditing

                            PlaylistSongRow(
                                song = song,
                                index = if (searchWords.isEmpty()) idx + 1 else numbers[song.id] ?: (idx + 1),
                                searchWords = searchWords,
                                accent = animatedDominant,
                                isPlaying = playingId == song.id,
                                // Neighbours glide into place while a row is dragged past them.
                                modifier = if (isDragging) Modifier else Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null),
                                isDownloaded = isDownloaded,
                                isDownloading = isDownloading,
                                isMultiSelectMode = isEditing,
                                isSelected = isSelected,
                                isReorderable = isReorderable,
                                isDragging = isDragging,
                                dragOffsetY = { if (isDragging) dragOffsetY else 0f },
                                onToggleSelect = {
                                    if (isSelected) selectedSongIds.remove(song.id)
                                    else selectedSongIds.add(song.id)
                                },
                                onLongClick = {
                                    if (!isEditing) {
                                        haptic.longPress()
                                        startEditing()
                                        selectedSongIds.add(song.id)
                                    }
                                },
                                onClick = {
                                    if (isEditing) {
                                        if (isSelected) selectedSongIds.remove(song.id)
                                        else selectedSongIds.add(song.id)
                                    } else {
                                        focus.clearFocus()
                                        onSongClick(song, sortedSongs)
                                    }
                                },
                                onDragStart = {
                                    draggingIndex = idx
                                    draggingKey = rowKey
                                    dragOffsetY = 0f
                                    haptic.longPress()
                                },
                                onDrag = applyReorderDrag,
                                onDragEnd = {
                                    if (draggingIndex != null) onReorderFinished()
                                    draggingIndex = null
                                    draggingKey = null
                                    dragOffsetY = 0f
                                },
                                onHeightMeasured = { h -> itemHeightPx.floatValue = h },
                                onSwipeAddToQueue = {
                                    onAddToQueue(song)
                                    haptic.confirm()
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Added \"${song.displayTitle}\" to queue", duration = SnackbarDuration.Short)
                                    }
                                },
                                onSwipeRemove = {
                                    haptic.confirm()
                                    removeWithUndo(song)
                                },
                                onOpenMenu = {
                                    menu.openSong(
                                        song,
                                        extras = listOf(
                                            SongMenuActions.changePoster { selectedSongForPosterPicker = song },
                                            SongMenuActions.removeFromPlaylist { removeWithUndo(song) }
                                        )
                                    )
                                }
                            )
                        }

                        // Sparse Playlist Smart Recommendations (when playlist has 1-4 songs)
                        if (songs.size in 1..4 && searchQuery.isBlank()) {
                            item(key = "sparse_recommendations", contentType = "SparseRecommendations") {
                                val unaddedSuggestions = remember(quickPickSongs, songs) {
                                    val existingIds = songs.map { it.id }.toSet()
                                    quickPickSongs.filterNot { existingIds.contains(it.id) }.take(4)
                                }
                                if (unaddedSuggestions.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp, bottom = 6.dp)
                                            .clip(DreaminShapes.medium)
                                            .background(colors.surfaceHighest.copy(alpha = 0.45f))
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "Recommended for this playlist",
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.onSurface
                                            )
                                            TextButton(
                                                onClick = { showAddSongsSheet = true },
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("More", color = animatedDominant, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                            }
                                        }

                                        unaddedSuggestions.forEach { s ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(DreaminShapes.medium)
                                                    .background(colors.surfaceHigh.copy(alpha = 0.35f))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                AsyncImage(
                                                    model = s.displayArtworkUrl,
                                                    contentDescription = null,
                                                    modifier = Modifier
                                                        .size(42.dp)
                                                        .clip(DreaminShapes.small),
                                                    contentScale = ContentScale.Crop
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(s.displayTitle, color = colors.onSurface, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(s.artist, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                IconButton(
                                                    onClick = {
                                                        onAddSong(s)
                                                        haptic.confirm()
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar("Added \"${s.displayTitle}\"", duration = SnackbarDuration.Short)
                                                        }
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(Icons.Filled.Add, contentDescription = "Add", tint = animatedDominant, modifier = Modifier.size(20.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item { Spacer(modifier = Modifier.height(bottomPadding + 16.dp)) }
                    }
                }
                if (filteredSongs.size >= QUICK_SCROLL_FROM && draggingKey == null) {
                    QuickScrollHandle(
                        listState = listState,
                        songs = filteredSongs,
                        songItemsStart = if (isSearchActive) 1 else 2,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(top = 8.dp, bottom = bottomPadding + 16.dp)
                    )
                }
            }
        }
    }

        // Multi-select floating bottom action bar
        AnimatedVisibility(
            visible = isEditing && selectedSongIds.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(tween(DreaminMotion.DurationMedium)),
            exit = slideOutVertically { it } + fadeOut(tween(DreaminMotion.DurationShort)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPadding + 8.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                shape = DreaminShapes.large,
                color = colors.surfaceHighest.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, animatedDominant.copy(alpha = 0.5f)),
                shadowElevation = 18.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "${selectedSongIds.size} selected",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Text(
                            text = if (selectedSongIds.size == filteredSongs.size) "All tracks" else "of ${filteredSongs.size} tracks",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Add Selected to another playlist
                        IconButton(
                            onClick = {
                                val chosen = filteredSongs.filter { selectedSongIds.contains(it.id) }
                                menu.addToPlaylist(
                                    com.shyan.dreamin.viewmodel.songsLabel(chosen.size),
                                    com.shyan.dreamin.data.model.SongSource.Many(chosen)
                                )
                                isEditing = false
                                selectedSongIds.clear()
                            },
                            enabled = selectedSongIds.isNotEmpty(),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceHigh)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.PlaylistAdd,
                                contentDescription = "Add selected to playlist",
                                tint = if (selectedSongIds.isNotEmpty()) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Queue Selected
                        IconButton(
                            onClick = {
                                val toQueue = filteredSongs.filter { selectedSongIds.contains(it.id) }
                                toQueue.forEach { onAddToQueue(it) }
                                val count = toQueue.size
                                isEditing = false
                                selectedSongIds.clear()
                                scope.launch {
                                    snackbarHostState.showSnackbar("Added $count tracks to queue", duration = SnackbarDuration.Short)
                                }
                            },
                            enabled = selectedSongIds.isNotEmpty(),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceHigh)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.QueueMusic,
                                contentDescription = "Queue selected",
                                tint = if (selectedSongIds.isNotEmpty()) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Download Selected
                        IconButton(
                            onClick = {
                                val toDownload = filteredSongs.filter { selectedSongIds.contains(it.id) }
                                toDownload.forEach { onDownloadSong(it) }
                                val count = toDownload.size
                                isEditing = false
                                selectedSongIds.clear()
                                scope.launch {
                                    snackbarHostState.showSnackbar("Downloading $count tracks...", duration = SnackbarDuration.Short)
                                }
                            },
                            enabled = selectedSongIds.isNotEmpty(),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surfaceHigh)
                        ) {
                            Icon(
                                Icons.Outlined.Download,
                                contentDescription = "Download selected",
                                tint = if (selectedSongIds.isNotEmpty()) colors.secondary else colors.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Delete Selected
                        IconButton(
                            onClick = {
                                val idsToDelete = selectedSongIds.toSet()
                                val count = idsToDelete.size
                                onRemoveSongs(idsToDelete)
                                isEditing = false
                                selectedSongIds.clear()
                                scope.launch {
                                    snackbarHostState.showSnackbar("Removed $count tracks from playlist", duration = SnackbarDuration.Short)
                                }
                            },
                            enabled = selectedSongIds.isNotEmpty(),
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.error.copy(alpha = 0.15f))
                        ) {
                            Icon(
                                Icons.Outlined.DeleteOutline,
                                contentDescription = "Remove selected",
                                tint = if (selectedSongIds.isNotEmpty()) colors.error else colors.error.copy(alpha = 0.4f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        if (selectedSongForPosterPicker != null) {
            com.shyan.dreamin.ui.components.PosterPickerBottomSheet(
                song = selectedSongForPosterPicker!!,
                onDismiss = { selectedSongForPosterPicker = null },
                onPosterSelected = { newPoster ->
                    onUpdateSongArtwork?.invoke(selectedSongForPosterPicker!!, newPoster)
                }
            )
        }

        // Messages show above the bottom bar.
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomPadding)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = colors.surfaceHighest,
                contentColor = colors.onSurface,
                actionColor = colors.primary,
                shape = DreaminShapes.medium
            )
        }
    }

    if (showAddSongsSheet) {
        AddSongsToPlaylistDialog(
            playlistName = playlist.name,
            existingSongIds = remember(songs) { songs.map { it.id }.toSet() },
            quickPickSongs = quickPickSongs,
            accentColor = animatedDominant,
            onSearchOnline = onSearchOnline,
            onAddSong = onAddSong,
            onDismiss = { showAddSongsSheet = false }
        )
    }
}

@Composable
fun AddSongsToPlaylistDialog(
    playlistName: String,
    existingSongIds: Set<String>,
    quickPickSongs: List<Song>,
    accentColor: Color,
    onSearchOnline: suspend (String) -> List<Song>,
    onAddSong: (Song) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalDreaminColors.current
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<Song>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    val addedSongIds = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(query) {
        if (query.trim().length >= 2) {
            isSearching = true
            kotlinx.coroutines.delay(250)
            try {
                val res = onSearchOnline(query.trim())
                searchResults = res
            } catch (_: Exception) {
                searchResults = emptyList()
            } finally {
                isSearching = false
            }
        } else {
            searchResults = emptyList()
            isSearching = false
        }
    }

    val displayList = remember(query, searchResults, quickPickSongs, existingSongIds) {
        val raw = if (query.trim().length >= 2) searchResults else quickPickSongs
        raw.filterNot { existingSongIds.contains(it.id) }
    }
    val addSongKeys = remember(displayList) {
        val countMap = HashMap<String, Int>(displayList.size)
        displayList.map { song ->
            val count = countMap[song.id] ?: 0
            countMap[song.id] = count + 1
            if (count == 0) song.id else "${song.id}#$count"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.65f))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.85f)
                    .clip(DreaminShapes.sheet)
                    .background(colors.surfaceHighest)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = {} // Consume click
                    )
                    .padding(top = 16.dp, start = 16.dp, end = 16.dp, bottom = 8.dp)
            ) {
                // Drag handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.onSurfaceVariant.copy(alpha = 0.4f))
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "Add songs",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurface
                        )
                        Text(
                            "To \"$playlistName\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = colors.onSurfaceVariant)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Search Bar
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search songs, artists, albums...", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) },
                    singleLine = true,
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear", tint = colors.onSurfaceVariant)
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = colors.onSurfaceVariant.copy(alpha = 0.3f),
                        focusedContainerColor = colors.surfaceHigh,
                        unfocusedContainerColor = colors.surfaceHigh,
                        cursorColor = accentColor
                    ),
                    shape = DreaminShapes.medium,
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))

                if (isSearching) {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = accentColor, modifier = Modifier.size(32.dp))
                    }
                }

                if (query.isBlank()) {
                    Text(
                        "Suggestions from Favorites & Trending",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    if (displayList.isEmpty() && !isSearching) {
                        item(key = "empty_state", contentType = "EmptyState") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    if (query.isNotBlank()) "No songs found for \"$query\"" else "No suggestions available",
                                    color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = displayList,
                        key = { idx, song -> addSongKeys.getOrNull(idx) ?: "${song.id}_$idx" },
                        contentType = { _, _ -> "AddSongRow" }
                    ) { _, song ->
                        val isAlreadyInPlaylist = existingSongIds.contains(song.id) || addedSongIds.contains(song.id)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(DreaminShapes.medium)
                                .background(colors.surfaceHigh.copy(alpha = 0.6f))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AsyncImage(
                                model = song.displayArtworkUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(DreaminShapes.small),
                                contentScale = ContentScale.Crop
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song.displayTitle,
                                    color = colors.onSurface,
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = song.artist,
                                    color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (isAlreadyInPlaylist) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier
                                        .clip(DreaminShapes.small)
                                        .background(colors.secondary.copy(alpha = 0.2f))
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = colors.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        "Added",
                                        color = colors.secondary,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            } else {
                                Button(
                                    onClick = {
                                        addedSongIds.add(song.id)
                                        onAddSong(song)
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = accentColor),
                                    shape = DreaminShapes.medium,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistSongRow(
    song: Song,
    index: Int,
    isPlaying: Boolean,
    searchWords: List<String> = emptyList(),
    accent: Color = LocalDreaminColors.current.primary,
    modifier: Modifier = Modifier,
    isDownloaded: Boolean = false,
    isDownloading: Boolean = false,
    isMultiSelectMode: Boolean = false,
    isSelected: Boolean = false,
    isReorderable: Boolean = false,
    isDragging: Boolean = false,
    dragOffsetY: () -> Float = { 0f },
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onToggleSelect: () -> Unit = {},
    onDragStart: () -> Unit = {},
    onDrag: (Float) -> Unit = {},
    onDragEnd: () -> Unit = {},
    onHeightMeasured: (Float) -> Unit = {},
    onSwipeAddToQueue: () -> Unit = {},
    onSwipeRemove: () -> Unit = {},
    onOpenMenu: () -> Unit = {}
) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    val coroutineScope = rememberCoroutineScope()
    val rowInteractionSource = remember { MutableInteractionSource() }
    val isPressed by rowInteractionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = DreaminMotion.emphasized(),
        label = "playlist_row_press"
    )

    // The dragged row lifts and settles smoothly instead of snapping.
    val liftScale by animateFloatAsState(
        targetValue = if (isDragging) 1.03f else 1f,
        animationSpec = DreaminMotion.standard(),
        label = "playlist_row_lift"
    )
    val liftElevation by animateDpAsState(
        targetValue = if (isDragging) ROW_DRAG_ELEVATION else 0.dp,
        animationSpec = DreaminMotion.standard(),
        label = "playlist_row_lift_shadow"
    )

    val animatedBgAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 0.14f else 0f,
        animationSpec = tween(DreaminMotion.DurationLong),
        label = "playlist_row_bg"
    )
    val bgColor = if (animatedBgAlpha > 0f) colors.primary.copy(alpha = animatedBgAlpha) else Color.Transparent
    val textColor = if (isPlaying) colors.primary else colors.onSurface
    val textWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold

    val swipeOffsetX = remember { Animatable(0f) }
    val swipeRevealPx = with(LocalDensity.current) { ROW_SWIPE_REVEAL.toPx() }
    val swipeActionPx = with(LocalDensity.current) { ROW_SWIPE_ACTION.toPx() }
    val swipeMaxPx = with(LocalDensity.current) { ROW_SWIPE_MAX.toPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isDragging) Modifier.onGloballyPositioned { onHeightMeasured(it.size.height.toFloat()) } else Modifier)
            .graphicsLayer {
                translationY = dragOffsetY()
                val scale = liftScale * pressScale
                scaleX = scale
                scaleY = scale
                shadowElevation = liftElevation.toPx()
            }
            .zIndex(if (isDragging) 10f else 0f)
            .clip(DreaminShapes.large)
    ) {
        // Swipe action background indicators
        if (swipeOffsetX.value > swipeRevealPx) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(DreaminShapes.large)
                    .background(colors.primary.copy(alpha = 0.22f))
                    .padding(start = 18.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text("Queue", color = colors.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else if (swipeOffsetX.value < -swipeRevealPx) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(DreaminShapes.large)
                    .background(colors.error.copy(alpha = 0.22f))
                    .padding(end = 18.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Remove", color = colors.error, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = null,
                        tint = colors.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Foreground Song Row (Glassmorphic Bar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = swipeOffsetX.value
                }
                .clip(DreaminShapes.large)
                .border(
                    width = 1.dp,
                    brush = if (isPlaying) {
                        Brush.horizontalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.35f),
                                colors.primary.copy(alpha = 0.60f),
                                Color.White.copy(alpha = 0.08f)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.08f),
                                Color.Transparent
                            )
                        )
                    },
                    shape = DreaminShapes.large
                )
                .background(
                    if (isSelected) {
                        androidx.compose.ui.graphics.SolidColor(accent.copy(alpha = 0.25f))
                    } else if (isPlaying) {
                        Brush.horizontalGradient(
                            listOf(
                                colors.primary.copy(alpha = 0.22f),
                                colors.surfaceHighest.copy(alpha = 0.65f),
                                colors.primary.copy(alpha = 0.08f)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                colors.surfaceHighest.copy(alpha = 0.40f),
                                colors.surfaceHigh.copy(alpha = 0.25f)
                            )
                        )
                    }
                )
                .combinedClickable(
                    interactionSource = rowInteractionSource,
                    indication = ripple(bounded = true, color = colors.primary),
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .pointerInput(isMultiSelectMode, isDragging) {
                    if (!isMultiSelectMode && !isDragging) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                coroutineScope.launch {
                                    if (swipeOffsetX.value > swipeActionPx) {
                                        onSwipeAddToQueue()
                                    } else if (swipeOffsetX.value < -swipeActionPx) {
                                        onSwipeRemove()
                                    }
                                    swipeOffsetX.animateTo(
                                        0f,
                                        DreaminMotion.emphasized()
                                    )
                                }
                            },
                            onDragCancel = {
                                coroutineScope.launch {
                                    swipeOffsetX.animateTo(
                                        0f,
                                        DreaminMotion.emphasized()
                                    )
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                coroutineScope.launch {
                                    val current = swipeOffsetX.value
                                    swipeOffsetX.snapTo((current + dragAmount * 0.75f).coerceIn(-swipeMaxPx, swipeMaxPx))
                                }
                            }
                        )
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Checkbox in MultiSelect mode OR Index/Equalizer
            if (isMultiSelectMode) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .toggleable(
                            value = isSelected,
                            role = androidx.compose.ui.semantics.Role.Checkbox,
                            onValueChange = { onToggleSelect() }
                        )
                        .semantics { contentDescription = "Select ${song.displayTitle}" },
                    contentAlignment = Alignment.Center
                ) {
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(accent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Check, contentDescription = null, tint = readableOn(accent), modifier = Modifier.size(13.dp))
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, colors.onSurfaceVariant.copy(alpha = 0.5f), CircleShape)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
            } else {
                Box(
                    modifier = Modifier.width(28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isPlaying) {
                        com.shyan.dreamin.ui.components.NowPlayingIndicator()
                    } else {
                        Text(
                            text = String.format("%02d", index),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
            }

            // Artwork
            ArtworkBox(song.displayArtworkUrl, isPlaying, colors)

            Spacer(modifier = Modifier.width(14.dp))

            // Song Info
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = highlighted(song.displayTitle, searchWords),
                    color = textColor,
                    fontWeight = textWeight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = highlighted(song.artist, searchWords),
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Reorder handle, while the playlist is being edited in its custom order
            if (isReorderable) {
                com.shyan.dreamin.ui.components.ReorderHandle(
                    dragKey = song.id,
                    isDragging = isDragging,
                    onDragStart = onDragStart,
                    onDrag = onDrag,
                    onDragEnd = onDragEnd
                )
            }

            // 3 Dots
            if (!isMultiSelectMode) {
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(onClick = onOpenMenu, modifier = Modifier.size(40.dp)) {
                    if (isDownloading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = colors.secondary, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = "More options",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ArtworkBox(
    artworkUrl: String,
    isPlaying: Boolean,
    colors: DreaminColors
) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(DreaminShapes.medium)
            .border(1.dp, colors.outlineVariant, DreaminShapes.medium)
    ) {
        AsyncImage(
            model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                .data(artworkUrl)
                .size(coil.size.Size(160, 160))
                .crossfade(false)
                .build(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        if (isPlaying) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.50f)),
                contentAlignment = Alignment.Center
            ) {
                com.shyan.dreamin.ui.components.NowPlayingIndicator()
            }
        }
    }
}

@Composable
fun RenamePlaylistDialog(currentName: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    val colors = LocalDreaminColors.current
    var name by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = colors.onSurfaceVariant.copy(alpha = 0.4f),
                    cursorColor = colors.primary,
                    focusedTextColor = colors.onSurface,
                    unfocusedTextColor = colors.onSurface,
                    focusedContainerColor = colors.surfaceHigh,
                    unfocusedContainerColor = colors.surfaceHigh
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank()) onRename(name) }, enabled = name.isNotBlank()) {
                Text("Save", color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.onSurfaceVariant) }
        },
        containerColor = colors.surfaceHigh,
        titleContentColor = colors.onSurface
    )
}

/**
 * Sorts by a string key computed once per song. sortedBy re-evaluates its selector on every
 * comparison, and displayTitle runs regexes, which made large playlists sort slowly.
 */
internal fun sortByPrecomputedKey(
    songs: List<com.shyan.dreamin.data.model.Song>,
    ascending: Boolean,
    key: (com.shyan.dreamin.data.model.Song) -> String
): List<com.shyan.dreamin.data.model.Song> {
    val keyed = songs.map { key(it) to it }
    val sorted = if (ascending) keyed.sortedBy { it.first } else keyed.sortedByDescending { it.first }
    return sorted.map { it.second }
}
