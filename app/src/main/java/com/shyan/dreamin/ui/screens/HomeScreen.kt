@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.shyan.dreamin.ui.screens

import com.shyan.dreamin.util.logIgnored
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics

import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes

import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.ui.components.AppLight
import com.shyan.dreamin.ui.components.UpdatePill
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke






@Composable
fun HomeScreen(
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    trendingCharts: List<Song>,
    recommendations: List<Song>,
    recentlyPlayed: List<Song>,
    topSongs: List<Song>,
    currentSong: Song?,
    light: AppLight? = null,
    litHeader: LitHeader = remember { LitHeader() },
    isShown: Boolean = true,
    isSearchActive: Boolean,
    searchQuery: String,
    searchResults: List<Song>,
    albums: List<AlbumItem> = emptyList(),
    isSearching: Boolean = false,
    isLoadingChart: Boolean,
    isLoadingMoreSearch: Boolean,
    hasMoreSearchResults: Boolean,
    recommendationSeedTitle: String?,
    userName: String,
    playlists: List<com.shyan.dreamin.data.local.Playlist>,
    recentSearches: List<String>,
    lastSession: com.shyan.dreamin.data.local.UserPreferencesDataStore.LastSession?,
    onSongClick: (Song) -> Unit,
    onSongClickFromList: (Song, List<Song>) -> Unit = { song, _ -> onSongClick(song) },
    onAlbumClick: (AlbumItem) -> Unit = {},
    onShuffleFab: () -> Unit = {},
    onAddToQueue: (Song) -> Unit,
    onSearchChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onActivateSearch: () -> Unit = {},
    onRefresh: () -> Unit,
    onLoadMoreSearch: () -> Unit = {},
    onOpenPlaylist: (Long) -> Unit = {},
    onEditName: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {},
    onResumeLastSession: () -> Unit = {},
    searchError: String? = null,
    onRetrySearch: () -> Unit = {},
    didYouMeanQuery: String? = null,
    onApplyDidYouMean: (String) -> Unit = onSearchChange,
    detectedYouTubeTrack: Song? = null,
    detectedYouTubeUrl: String? = null,
    onPlayDetectedYouTubeTrack: () -> Unit = {},
    onDismissDetectedYouTubeLink: () -> Unit = {},
    onCheckClipboard: () -> Unit = {},
    onOpenRecognizeMusic: () -> Unit = {},
    homeLayout: HomeLayout = HomeLayout(),
    onHomeLayoutChange: (HomeLayout) -> Unit = {},
    updateVersion: String? = null
) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val listState = remember { LazyListState(0, 0) }
    var userHasScrolled by remember { mutableStateOf(false) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            userHasScrolled = true
        }
    }

    // Keep pinned to top (index 0, offset 0) as initial Room/network data populates
    LaunchedEffect(playlists.size, lastSession != null, recentlyPlayed.size, topSongs.size, trendingCharts.size) {
        if (!userHasScrolled) {
            listState.scrollToItem(0, 0)
        }
    }

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) {
        userHasScrolled = false
        try {
            listState.requestScrollToItem(0, 0)
        } catch (e: Exception) { e.logIgnored("HomeScreen") }
        onCheckClipboard()
    }

    LaunchedEffect(Unit) {
        listState.scrollToItem(0, 0)
    }
    val scrollOffset by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) {
                listState.firstVisibleItemScrollOffset.toFloat()
            } else {
                300f
            }
        }
    }
    var showEditNameDialog by remember { mutableStateOf(false) }
    var showHomeLayout by rememberSaveable { mutableStateOf(false) }
    val timeOfDay = remember {
        when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..20 -> "Good evening"
            else -> "Good night"
        }
    }

    val handleCloseSearch = remember(keyboard, focusManager, onClearSearch) {
        {
            keyboard?.hide()
            focusManager.clearFocus()
            onClearSearch()
        }
    }

    BackHandler(enabled = isSearchActive || searchQuery.isNotEmpty()) { handleCloseSearch() }

    val onSongClickWithKeyboardDismiss = remember(onSongClick, keyboard) {
        { song: Song -> keyboard?.hide(); onSongClick(song) }
    }

    val hiddenBySearch by animateFloatAsState(if (isSearchActive) 1f else 0f, tween(DreaminMotion.DurationMedium), label = "home_header_light")
    LitHeaderPage(litHeader, isShown, isScrolling = { listState.isScrollInProgress }) {
        maxOf((scrollOffset / HEADER_FOLD_PX).coerceIn(0f, 1f), hiddenBySearch)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // 👑 DREAMIN Top Header & Greeting (smoothly fades and collapses 1:1 with scroll)
            val scrollFraction = if (isSearchActive) 1f else (scrollOffset / HEADER_FOLD_PX).coerceIn(0f, 1f)
            val headerAlpha = (1f - scrollFraction * 1.3f).coerceIn(0f, 1f)
            val headerHeightDp = 76.dp * (1f - scrollFraction)

            if (headerHeightDp > 0.5.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(headerHeightDp)
                        .graphicsLayer {
                            alpha = headerAlpha
                            translationY = -scrollFraction * 18f * density / com.shyan.dreamin.ui.components.DESIGN_DENSITY
                        }
                        .clipToBounds()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "DREAMIN",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 2.5.sp,
                            modifier = Modifier.weight(1f)
                        )

                        IconButton(
                            onClick = onOpenRecognizeMusic,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Filled.GraphicEq,
                                contentDescription = "Recognize music",
                                tint = colors.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        var showInfoSheet by remember { mutableStateOf(false) }
                        IconButton(
                            onClick = { showInfoSheet = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Outlined.Info,
                                contentDescription = "App info",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (showInfoSheet) {
                            DreaminInfoSheet(onDismiss = { showInfoSheet = false }, onEditHome = { showHomeLayout = true })
                        }
                    }

                    // Greeting
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f)) {
                            Text(
                                greeting(timeOfDay, userName),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = if (updateVersion != null) 1 else Int.MAX_VALUE,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClickLabel = if (userName.isBlank()) "Add your name" else "Change your name",
                                        onLongClick = { showEditNameDialog = true }
                                    )
                            )
                        }
                        // Higher than the greeting, which must not move when this turns up.
                        UpdatePill(updateVersion, Modifier.offset(y = (-4).dp))
                    }
                }
            }

            // 🔍 Unified Docking SearchBar (smoothly moves UP to top when active, DOWN to feed when idle)
            Column(
                Modifier.onGloballyPositioned { place ->
                    val screenWidth = place.findRootCoordinates().size.width
                    val isAtRest = !isSearchActive && scrollOffset == 0f
                    if (isAtRest && screenWidth > 0) light?.headerEnd = place.boundsInRoot().bottom / screenWidth
                }
            ) {
                DreaminSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchChange,
                    onClear = handleCloseSearch,
                    onActivate = onActivateSearch,
                    autoFocus = isSearchActive,
                    showBackButton = isSearchActive,
                    onBack = handleCloseSearch,
                    recentSearches = recentSearches,
                    onRecentSearchClick = onSearchChange,
                    onClearRecentSearches = onClearRecentSearches
                )
            }

            // 🔴 YouTube Clipboard Detection Banner
            if (detectedYouTubeUrl != null || detectedYouTubeTrack != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = DreaminShapes.medium,
                    color = LocalDreaminColors.current.brandYoutube.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, LocalDreaminColors.current.brandYoutube.copy(alpha = 0.40f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(DreaminShapes.medium)
                        .combinedClickable(
                            onLongClickLabel = "More options",
                            onLongClick = detectedYouTubeTrack?.let { track -> { haptic.longPress(); menu.openSong(track) } },
                            onClick = onPlayDetectedYouTubeTrack
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(LocalDreaminColors.current.brandYoutube.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = null,
                                tint = LocalDreaminColors.current.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detectedYouTubeTrack?.displayTitle ?: "YouTube track detected",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (detectedYouTubeTrack != null) "Tap to stream in 160k Opus" else "Tap to resolve & play",
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalDreaminColors.current.onErrorContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (detectedYouTubeTrack != null) {
                            MoreOptionsButton(onClick = { menu.openSong(detectedYouTubeTrack) }, size = 32.dp, iconSize = 18.dp)
                        }
                        IconButton(
                            onClick = onDismissDetectedYouTubeLink,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Dismiss",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 📄 Body: Live Search Results vs Home Feed Content
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = isSearchActive,
                    enter = fadeIn(tween(DreaminMotion.DurationMedium)) + slideInVertically(DreaminMotion.standard()) { 50 },
                    exit = fadeOut(tween(DreaminMotion.DurationShort)) + slideOutVertically(tween(DreaminMotion.DurationShort)) { 50 },
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (searchQuery.isNotEmpty()) {
                        SearchResults(
                            bottomPadding = bottomPadding,
                            songs = searchResults,
                            albums = albums,
                            currentSong = currentSong,
                            onSongClick = { song ->
                                keyboard?.hide()
                                onSongClick(song)
                            },
                            onAlbumClick = { album ->
                                keyboard?.hide()
                                onAlbumClick(album)
                            },
                            onAddToQueue = onAddToQueue,
                            isSearching = isSearching,
                            hasMore = hasMoreSearchResults,
                            isLoadingMore = isLoadingMoreSearch,
                            onLoadMore = onLoadMoreSearch,
                            errorMessage = searchError,
                            onRetry = onRetrySearch,
                            didYouMeanQuery = didYouMeanQuery,
                            onApplyDidYouMean = onApplyDidYouMean
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isSearchActive,
                    enter = fadeIn(tween(DreaminMotion.DurationMedium)) + scaleIn(initialScale = 0.97f, animationSpec = DreaminMotion.standard()),
                    exit = fadeOut(tween(DreaminMotion.DurationShort)) + scaleOut(targetScale = 0.97f, animationSpec = tween(DreaminMotion.DurationShort)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val pullRefreshState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
                    PullToRefreshBox(
                        isRefreshing = isLoadingChart,
                        onRefresh = onRefresh,
                        state = pullRefreshState,
                        modifier = Modifier.fillMaxSize(),
                        indicator = {
                            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                                state = pullRefreshState,
                                isRefreshing = isLoadingChart,
                                containerColor = colors.surfaceHighest,
                                color = colors.primary,
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                    ) {
                        if (isLoadingChart && trendingCharts.isEmpty() && recommendations.isEmpty() && homeLayout.showsCharts) {
                            ShimmerFeedSkeleton()
                        } else {
                            HomeFeedOnlyContent(
                                bottomPadding = bottomPadding,
                                trending = trendingCharts,
                                recommendations = recommendations,
                                recentlyPlayed = recentlyPlayed,
                                topSongs = topSongs,
                                recommendationSeedTitle = recommendationSeedTitle,
                                currentSong = currentSong,
                                onSongClick = onSongClick,
                                onSongClickFromList = onSongClickFromList,
                                onAddToQueue = onAddToQueue,
                                onRefresh = onRefresh,
                                listState = listState,
                                isLoading = isLoadingChart,
                                playlists = playlists,
                                onOpenPlaylist = onOpenPlaylist,
                                lastSession = lastSession,
                                onResumeLastSession = onResumeLastSession,
                                layout = homeLayout,
                                onEditHome = { showHomeLayout = true }
                            )
                        }
                    }
                }
            }
        }

        if (trendingCharts.isNotEmpty() && !isSearchActive) {
            FloatingActionButton(
                onClick = onShuffleFab,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = bottomPadding + 16.dp),
                containerColor = colors.primary,
                contentColor = colors.background,
                shape = DreaminShapes.medium
            ) {
                Icon(
                    imageVector = Icons.Filled.Shuffle,
                    contentDescription = "Play random",
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }

    if (showHomeLayout) {
        val looks = remember(playlists, lastSession, recentlyPlayed, topSongs, recommendations, trendingCharts, recommendationSeedTitle) {
            fun songs(title: String, songs: List<Song>) = HomeSectionLook(title, songs.map { it.displayArtworkUrl })
            mapOf(
                HomeSection.Playlists to HomeSectionLook("Playlists", playlists.map { it.coverUrl }),
                HomeSection.JumpBackIn to songs("Jump back in", listOfNotNull(lastSession?.song)),
                HomeSection.RecentlyPlayed to songs("Recently played", recentlyPlayed),
                HomeSection.TopSongs to songs("Your top songs", topSongs),
                HomeSection.ForYou to songs(forYouTitle(recommendationSeedTitle), recommendations),
                HomeSection.Trending to songs("Trending now", trendingCharts)
            )
        }
        HomeLayoutSheet(homeLayout, looks, onHomeLayoutChange, onDismiss = { showHomeLayout = false })
    }

    if (showEditNameDialog) {
        EditNameDialog(
            currentName = userName,
            onDismiss = { showEditNameDialog = false },
            onSave = { newName ->
                onEditName(newName)
                showEditNameDialog = false
            }
        )
    }
}

/** How long Home waits for songs in the parts that are shown before it shows the hidden ones. */
private const val EMPTY_HOME_WAIT_MS = 1_500L

private fun forYouTitle(seed: String?): String = if (seed != null) "More like $seed" else "Recommended for you"

/** "Good evening, Maya", or just "Good evening" for someone who gave no name. */
internal fun greeting(timeOfDay: String, name: String): String =
    if (name.isBlank()) timeOfDay else "$timeOfDay, ${name.trim()}"

@Composable
fun DreaminSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onActivate: () -> Unit = {},
    autoFocus: Boolean = false,
    showBackButton: Boolean = false,
    onBack: () -> Unit = {},
    recentSearches: List<String> = emptyList(),
    onRecentSearchClick: (String) -> Unit = {},
    onClearRecentSearches: () -> Unit = {}
) {
    val colors = LocalDreaminColors.current
    val focusManager = LocalFocusManager.current
    var isFocused by remember { mutableStateOf(false) }
    // The field edits its own copy of the text so every key shows up on the same frame. The
    // ViewModel (which also computes spelling suggestions and starts the search) hears about it
    // a few milliseconds later, once typing pauses.
    var text by remember { mutableStateOf(query) }
    var lastPushed by remember { mutableStateOf(query) }
    LaunchedEffect(query) {
        // Changed from outside (a recent search was tapped, search was cleared elsewhere).
        if (query != lastPushed) {
            text = query
            lastPushed = query
        }
    }
    LaunchedEffect(text) {
        if (text != lastPushed) {
            if (text.isNotEmpty()) kotlinx.coroutines.delay(80)
            lastPushed = text
            onQueryChange(text)
        }
    }
    val showRecents = showBackButton && isFocused && text.isEmpty() && recentSearches.isNotEmpty()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val interactionSource = remember { MutableInteractionSource() }

    LaunchedEffect(showBackButton) {
        if (!showBackButton) {
            isFocused = false
            focusManager.clearFocus()
            keyboard?.hide()
        }
    }

    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            kotlinx.coroutines.delay(60)
            try {
                focusRequester.requestFocus()
                keyboard?.show()
            } catch (e: Exception) { e.logIgnored("HomeScreen") }
        }
    }

    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            if (interaction is androidx.compose.foundation.interaction.PressInteraction.Release) {
                onActivate()
                try {
                    focusRequester.requestFocus()
                    keyboard?.show()
                } catch (e: Exception) { e.logIgnored("HomeScreen") }
            }
        }
    }

    val composerHints = remember {
        listOf(
            "Search AR Rahman...",
            "Search Anirudh...",
            "Search Yuvan Shankar Raja...",
            "Search Harris Jayaraj...",
            "Search Sid Sriram...",
            "Search Ilaiyaraaja...",
            "Search songs, artists..."
        )
    }
    var hintIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(3000)
            hintIndex = (hintIndex + 1) % composerHints.size
        }
    }

    Column {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxWidth()
                .clip(DreaminShapes.large)
                .border(
                    width = 1.2.dp,
                    brush = Brush.verticalGradient(
                        colors = if (isFocused) listOf(
                            colors.primary.copy(alpha = 0.90f),
                            colors.secondary.copy(alpha = 0.65f),
                            colors.primary.copy(alpha = 0.40f)
                        ) else listOf(
                            Color.White.copy(alpha = 0.22f),
                            colors.outlineVariant.copy(alpha = 0.25f),
                            Color.White.copy(alpha = 0.05f)
                        )
                    ),
                    shape = DreaminShapes.large
                )
                .focusRequester(focusRequester)
                .onFocusChanged {
                    isFocused = it.isFocused
                    if (it.isFocused) {
                        onActivate()
                        try {
                            keyboard?.show()
                        } catch (e: Exception) { e.logIgnored("HomeScreen") }
                    }
                },
            placeholder = {
                AnimatedContent(
                    targetState = composerHints[hintIndex],
                    transitionSpec = {
                        (slideInVertically { height -> height / 2 } + fadeIn(tween(DreaminMotion.DurationMedium))) togetherWith
                                (slideOutVertically { height -> -height / 2 } + fadeOut(tween(DreaminMotion.DurationMedium)))
                    },
                    label = "search_hint_anim"
                ) { hint ->
                    Text(hint, color = colors.onSurfaceVariant.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium)
                }
            },
            leadingIcon = {
                AnimatedContent(
                    targetState = showBackButton,
                    transitionSpec = {
                        (fadeIn(tween(DreaminMotion.DurationMedium)) + scaleIn(initialScale = 0.75f)) togetherWith
                        (fadeOut(tween(DreaminMotion.DurationShort)) + scaleOut(targetScale = 0.75f))
                    },
                    label = "search_icon_anim"
                ) { isBack ->
                    if (isBack) {
                        IconButton(
                            onClick = {
                                isFocused = false
                                keyboard?.hide()
                                focusManager.clearFocus()
                                onBack()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = null,
                            tint = if (isFocused) colors.primary else colors.onSurfaceVariant
                        )
                    }
                }
            },
            trailingIcon = {
                AnimatedVisibility(
                    visible = showBackButton || isFocused || text.isNotEmpty(),
                    enter = scaleIn(DreaminMotion.bouncy()) + fadeIn(tween(DreaminMotion.DurationShort)),
                    exit = scaleOut(tween(DreaminMotion.DurationShort)) + fadeOut(tween(DreaminMotion.DurationShort))
                ) {
                    val haptic = rememberDreaminHaptics()
                    IconButton(
                        onClick = {
                            haptic.tap()
                            isFocused = false
                            keyboard?.hide()
                            focusManager.clearFocus()
                            text = ""
                            lastPushed = ""
                            onQueryChange("")
                            onClear()
                            onBack()
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Close search",
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            // The results are there while typing, so the key only has to make room for them.
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            shape = DreaminShapes.large,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.surfaceContainer.copy(alpha = 0.65f),
                unfocusedContainerColor = colors.surfaceContainer.copy(alpha = 0.52f),
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                cursorColor = colors.primary,
                focusedTextColor = colors.onSurface,
                unfocusedTextColor = colors.onSurface
            )
        )

        AnimatedVisibility(visible = showRecents && recentSearches.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp))
                    .background(colors.surfaceHigh)
                    .padding(vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onClearRecentSearches) {
                        Text("Clear", color = colors.primary, style = MaterialTheme.typography.bodySmall)
                    }
                }
                recentSearches.forEach { term ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = ripple(bounded = true, color = colors.primary)
                            ) { onRecentSearchClick(term) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.History, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Text(term, color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
fun SearchResults(
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    songs: List<Song>,
    albums: List<AlbumItem> = emptyList(),
    currentSong: Song?,
    onSongClick: (Song) -> Unit,
    onAlbumClick: (AlbumItem) -> Unit = {},
    onAddToQueue: (Song) -> Unit,
    isSearching: Boolean = false,
    hasMore: Boolean = false,
    isLoadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    errorMessage: String? = null,
    onRetry: () -> Unit = {},
    didYouMeanQuery: String? = null,
    onApplyDidYouMean: (String) -> Unit = {}
) {
    val colors = LocalDreaminColors.current
    if (isSearching && songs.isEmpty() && albums.isEmpty()) {
        ShimmerSearchList()
        return
    }
    if (songs.isEmpty() && albums.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(errorMessage ?: "No results found", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Surface(
                        shape = DreaminShapes.large,
                        color = colors.primary.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                            .clickable { onRetry() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = "Retry search",
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Retry",
                                color = colors.primary,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                if (!didYouMeanQuery.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = DreaminShapes.large,
                        color = colors.primary.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.clickable { onApplyDidYouMean(didYouMeanQuery) }
                    ) {
                        Text(
                            text = "Did you mean: $didYouMeanQuery?",
                            color = colors.primary,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
        return
    }

    val listState = rememberLazyListState()

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 3
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && hasMore && !isLoadingMore) {
            onLoadMore()
        }
    }

    LazyColumn(
        state = listState,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!didYouMeanQuery.isNullOrBlank()) {
            item(key = "did_you_mean_chip", contentType = "SuggestionChip") {
                Surface(
                    shape = DreaminShapes.large,
                    color = colors.primary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .clickable { onApplyDidYouMean(didYouMeanQuery) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Did you mean: $didYouMeanQuery?",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                            color = colors.primary
                        )
                    }
                }
            }
        }

        // Movie Albums section
        if (albums.isNotEmpty()) {
            item(key = "search_albums_section", contentType = "AlbumsSection") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Album,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Movie albums",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "${albums.size} albums",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }

                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
                    ) {
                        itemsIndexed(
                            items = albums,
                            key = { _, album -> "search_album_${album.id}" },
                            contentType = { _, _ -> "SearchAlbumCard" }
                        ) { index, album ->
                            Box(modifier = Modifier.staggeredHorizontalEntry(index)) {
                                SearchAlbumCard(
                                    album = album,
                                    onClick = { onAlbumClick(album) }
                                )
                            }
                        }
                    }

                    if (songs.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.MusicNote,
                                contentDescription = null,
                                tint = colors.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Songs",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        itemsIndexed(
            items = songs,
            key = { idx, song -> "${song.id}_$idx" },
            contentType = { _, _ -> "SongRow" }
        ) { index, song ->
            Box(modifier = Modifier.staggeredEntry(index)) {
                SongRow(
                    song = song,
                    isPlaying = currentSong?.id == song.id,
                    onClick = { onSongClick(song) },
                    onAddToQueue = { onAddToQueue(song) }
                )
            }
        }
        if (isLoadingMore) {
            item(contentType = "ShimmerRow") { ShimmerSongRow() }
        }
        item(key = "search_bottom_spacer", contentType = "Spacer") {
            Spacer(modifier = Modifier.height(bottomPadding + 16.dp))
        }
    }
}

/**
 * Compact movie album card rendered in search results carousel.
 * Displays high-res cover, "ALBUM" pill badge, song count, and release metadata.
 */
@Composable
fun SearchAlbumCard(
    album: AlbumItem,
    onClick: () -> Unit
) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    val cardInteraction = remember { MutableInteractionSource() }
    val isPressed by cardInteraction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = DreaminMotion.standard(),
        label = "album_press_scale"
    )

    Column(
        modifier = Modifier
            .width(135.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(DreaminShapes.large)
            .combinedClickable(
                interactionSource = cardInteraction,
                indication = ripple(bounded = true, color = colors.primary),
                onLongClickLabel = "More options",
                onLongClick = {
                    haptic.longPress()
                    menu.openAlbum(album)
                },
                onClick = onClick
            )
            .padding(bottom = 8.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(135.dp)
                .clip(DreaminShapes.large)
                .background(colors.surfaceHighest)
                .border(
                    width = 1.dp,
                    color = Color.White.copy(alpha = 0.10f),
                    shape = DreaminShapes.large
                )
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(album.displayArtworkUrl)
                    .size(coil.size.Size(240, 240))
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            // Subtle bottom gradient for contrast
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                        )
                    )
            )

            // Movie Album badge at top left
            Surface(
                shape = DreaminShapes.small,
                color = Color.Black.copy(alpha = 0.65f),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.2f)),
                modifier = Modifier
                    .padding(6.dp)
                    .align(Alignment.TopStart)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Album,
                        contentDescription = null,
                        tint = colors.secondary,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "ALBUM",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            // Song count badge at bottom right if available
            if (album.songCount > 0) {
                Text(
                    text = "${album.songCount} songs",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Subtitle (Year & Artist or Language)
        val subtitle = buildString {
            if (album.year.isNotBlank()) append(album.year)
            if (album.artist.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(album.artist)
            } else if (album.language.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(album.language)
            }
        }.ifBlank { "Movie soundtrack" }

        Row(modifier = Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = album.title,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            MoreOptionsButton(onClick = { menu.openAlbum(album) }, size = 28.dp, iconSize = 18.dp)
        }
    }
}

private val shimmerColors = listOf(
    Color.White.copy(alpha = 0.04f),
    Color.White.copy(alpha = 0.16f),
    Color.White.copy(alpha = 0.04f),
)

@Composable
fun shimmerBrush(): Brush {
    // Sweep distances were tuned in pixels on a 440 dpi phone; scale them to this screen.
    val k = LocalDensity.current.density / com.shyan.dreamin.ui.components.DESIGN_DENSITY
    val transition = rememberInfiniteTransition(label = "diagonal_shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = -500f * k,
        targetValue = 1800f * k,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_diag"
    )
    return Brush.linearGradient(
        colors = shimmerColors,
        start = Offset(translateAnim, translateAnim * 0.4f),
        end = Offset(translateAnim + 500f * k, (translateAnim + 500f * k) * 0.4f)
    )
}

@Composable
fun ShimmerSearchList() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(7) { index ->
            Box(modifier = Modifier.staggeredEntry(index, baseDelayMs = 30)) {
                ShimmerSongRow()
            }
        }
    }
}

@Composable
fun ShimmerFeedSkeleton() {
    val brush = shimmerBrush()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp)
    ) {
        // Horizontal cards skeleton row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            repeat(3) {
                Column(
                    modifier = Modifier.width(140.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(140.dp)
                            .clip(DreaminShapes.large)
                            .background(brush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.85f)
                            .height(13.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(brush)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.5f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(brush)
                    )
                }
            }
        }

        // Vertical song rows skeleton
        repeat(5) {
            ShimmerSongRow()
        }
    }
}

@Composable
fun ShimmerSongRow() {
    val brush = shimmerBrush()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(DreaminShapes.medium)
                .background(brush)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(brush)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.40f)
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(brush)
            )
        }
    }
}

@Composable
fun ShimmerSongList(count: Int) {
    // Single InfiniteTransition shared across all rows — one animation loop, not N
    val brush = shimmerBrush()
    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        repeat(count) {
            ShimmerSongRowWithBrush(brush)
        }
    }
}

@Composable
fun ShimmerSongRowWithBrush(brush: Brush) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.size(56.dp).clip(DreaminShapes.medium).background(brush))
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Box(modifier = Modifier.fillMaxWidth(0.65f).height(14.dp).clip(RoundedCornerShape(4.dp)).background(brush))
            Spacer(modifier = Modifier.height(8.dp))
            Box(modifier = Modifier.fillMaxWidth(0.4f).height(11.dp).clip(RoundedCornerShape(4.dp)).background(brush))
        }
        Box(modifier = Modifier.size(24.dp).clip(DreaminShapes.medium).background(brush))
    }
}

@Composable
fun HorizontalSongCardsRow(
    songs: List<Song>,
    currentSongId: String?,
    onSongClick: (Song) -> Unit
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(vertical = 6.dp)
    ) {
        itemsIndexed(
            items = songs,
            key = { idx, song -> "${song.id}_$idx" },
            contentType = { _, _ -> "HorizontalSongCard" }
        ) { index, song ->
            Box(modifier = Modifier.staggeredHorizontalEntry(index)) {
                HorizontalSongCard(
                    song = song,
                    isPlaying = currentSongId == song.id,
                    onClick = { onSongClick(song) }
                )
            }
        }
    }
}

@Composable
fun HorizontalSongCard(
    song: Song,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    val cardInteraction = remember { MutableInteractionSource() }
    val isPressed by cardInteraction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = DreaminMotion.standard(),
        label = "card_press_scale"
    )

    Column(
        modifier = Modifier
            .width(135.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(DreaminShapes.large)
            .combinedClickable(
                interactionSource = cardInteraction,
                indication = ripple(bounded = true, color = colors.primary),
                onClick = onClick,
                onLongClickLabel = "More options",
                onLongClick = {
                    haptic.longPress()
                    menu.openSong(song)
                }
            )
            .padding(bottom = 8.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(135.dp)
                .clip(DreaminShapes.large)
                .border(
                    width = if (isPlaying) 1.5.dp else 1.dp,
                    color = if (isPlaying) colors.primary else Color.White.copy(alpha = 0.08f),
                    shape = DreaminShapes.large
                )
        ) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(song.displayArtworkUrl)
                    .size(coil.size.Size(200, 200))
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
                        .background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    // Same pause-aware equalizer as everywhere else in the app: it settles when
                    // playback pauses and stops while Home is covered.
                    com.shyan.dreamin.ui.components.NowPlayingIndicator(
                        color = colors.primary,
                        width = 22.dp,
                        height = 20.dp
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    song.displayTitle,
                    color = if (isPlaying) colors.primary else colors.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    song.artist,
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            MoreOptionsButton(onClick = { menu.openSong(song) }, size = 28.dp, iconSize = 18.dp)
        }
    }
}

@Composable
fun FeaturedHeroCarousel(
    songs: List<Song>,
    currentSongId: String?,
    onSongClick: (Song) -> Unit
) {
    val colors = LocalDreaminColors.current
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(vertical = 4.dp)
    ) {
        itemsIndexed(
            items = songs,
            key = { index, song -> "${song.id}_$index" },
            contentType = { _, _ -> "FeaturedHeroCard" }
        ) { index, song ->
            val isPlaying = currentSongId == song.id
            val heroInteraction = remember { MutableInteractionSource() }
            val isPressed by heroInteraction.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                targetValue = if (isPressed) 0.96f else 1f,
                animationSpec = DreaminMotion.standard(),
                label = "hero_press_scale"
            )
            Box(
                modifier = Modifier
                    .width(220.dp)
                    .height(130.dp)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(DreaminShapes.large)
                    .border(1.dp, if (isPlaying) colors.primary else colors.outlineVariant, DreaminShapes.large)
                    .background(colors.surfaceHighest)
                    .clickable(
                        interactionSource = heroInteraction,
                        indication = ripple(bounded = true, color = colors.primary)
                    ) { onSongClick(song) }
            ) {
                // Background artwork
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(song.displayArtworkUrl)
                        .size(coil.size.Size(400, 400))
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )

                // Dark gradient overlay
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                            )
                        )
                )

                // Content
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(DreaminShapes.small)
                                .background(colors.primary.copy(alpha = 0.85f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text("#${index + 1} TOP", color = Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }

                        if (isPlaying) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Column {
                        Text(
                            song.displayTitle,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            song.artist,
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun JumpBackInCard(
    session: com.shyan.dreamin.data.local.UserPreferencesDataStore.LastSession,
    onClick: () -> Unit
) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    val progress = if (session.song.duration > 0)
        (session.positionMs.toFloat() / session.song.duration).coerceIn(0f, 1f)
    else 0f

    val cardShape = DreaminShapes.large
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.22f),
                        colors.primary.copy(alpha = 0.20f),
                        Color.White.copy(alpha = 0.04f)
                    )
                ),
                shape = cardShape
            )
            .background(
                Brush.horizontalGradient(
                    listOf(
                        colors.primary.copy(alpha = 0.22f),
                        colors.surfaceHigh.copy(alpha = 0.65f)
                    )
                )
            )
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = colors.primary),
                onLongClickLabel = "More options",
                onLongClick = {
                    haptic.longPress()
                    menu.openSong(session.song)
                },
                onClick = onClick
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(session.song.displayArtworkUrl)
                    .size(coil.size.Size(160, 160))
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                modifier = Modifier
                    .size(56.dp)
                    .clip(DreaminShapes.medium),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(DreaminShapes.medium)
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Jump back in",
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.5.sp
            )
            Text(
                session.song.displayTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                session.song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (progress > 0f) {
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.surfaceHighest)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .background(colors.primary)
                    )
                }
            }
        }

        MoreOptionsButton(onClick = { menu.openSong(session.song) })
    }
}

@Composable
fun SpotifyQuickPlaylistGrid(
    playlists: List<com.shyan.dreamin.data.local.Playlist>,
    onPlaylistClick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (playlists.isEmpty()) return

    val displayPlaylists = remember(playlists) { playlists.take(6) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val rows = displayPlaylists.chunked(2)
        rows.forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { playlist ->
                    SpotifyPlaylistPill(
                        playlist = playlist,
                        onClick = { onPlaylistClick(playlist.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun SpotifyPlaylistPill(
    playlist: com.shyan.dreamin.data.local.Playlist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = DreaminMotion.standard(),
        label = "pill_scale"
    )

    Row(
        modifier = modifier
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(DreaminShapes.small)
            .background(colors.surfaceContainer)
            .border(0.6.dp, Color.White.copy(alpha = 0.08f), DreaminShapes.small)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = colors.primary),
                onLongClickLabel = "More options",
                onLongClick = {
                    haptic.longPress()
                    menu.openPlaylist(playlist)
                },
                onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!playlist.coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(playlist.coverUrl)
                    .size(coil.size.Size(160, 160))
                    .crossfade(150)
                    .build(),
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                colors.primary.copy(alpha = 0.6f),
                                colors.secondary.copy(alpha = 0.4f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.QueueMusic,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${playlist.songCount} songs",
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant.copy(alpha = 0.75f),
                maxLines = 1
            )
        }

        MoreOptionsButton(
            onClick = { menu.openPlaylist(playlist) },
            modifier = Modifier.width(28.dp).fillMaxHeight(),
            size = 28.dp,
            iconSize = 18.dp
        )
    }
}

@Composable
fun HomeFeedOnlyContent(
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    trending: List<Song>,
    recommendations: List<Song>,
    recentlyPlayed: List<Song>,
    topSongs: List<Song>,
    recommendationSeedTitle: String?,
    currentSong: Song?,
    onSongClick: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onRefresh: () -> Unit,
    listState: LazyListState,
    isLoading: Boolean = false,
    playlists: List<com.shyan.dreamin.data.local.Playlist> = emptyList(),
    onOpenPlaylist: (Long) -> Unit = {},
    onSongClickFromList: (Song, List<Song>) -> Unit = { song, _ -> onSongClick(song) },
    lastSession: com.shyan.dreamin.data.local.UserPreferencesDataStore.LastSession?,
    onResumeLastSession: () -> Unit = {},
    layout: HomeLayout = HomeLayout(),
    onEditHome: () -> Unit = {}
) {
    val colors = LocalDreaminColors.current
    val trendingTop = remember(trending) { trending.take(10) }
    val recsTop = remember(recommendations) { recommendations.take(8) }

    val filled = remember(playlists.isEmpty(), lastSession == null, currentSong == null, recentlyPlayed.isEmpty(), topSongs.isEmpty(), recommendations.isEmpty(), trending.isEmpty()) {
        buildSet {
            if (playlists.isNotEmpty()) add(HomeSection.Playlists)
            if (lastSession != null && currentSong == null) add(HomeSection.JumpBackIn)
            if (recentlyPlayed.isNotEmpty()) add(HomeSection.RecentlyPlayed)
            if (topSongs.isNotEmpty()) add(HomeSection.TopSongs)
            if (recommendations.isNotEmpty()) add(HomeSection.ForYou)
            if (trending.isNotEmpty()) add(HomeSection.Trending)
        }
    }
    val chosen = layout.shown.filter { it in filled }
    // When nothing that is shown has songs in it, Home shows the rest instead of an empty page. It
    // waits a moment first, because the parts fill up one after the other when the app opens.
    val showRest by produceState(false, chosen.isEmpty()) {
        value = false
        if (chosen.isEmpty()) {
            kotlinx.coroutines.delay(EMPTY_HOME_WAIT_MS)
            value = true
        }
    }
    val sections = if (chosen.isEmpty() && showRest) layout.order.filter { it in filled } else chosen

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(
            start = 0.dp,
            end = 0.dp,
            top = 4.dp,
            bottom = 16.dp
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        sections.forEach { section ->
            when (section) {
                HomeSection.Playlists -> item(key = "quick_playlists") {
                    SpotifyQuickPlaylistGrid(
                        playlists = playlists,
                        onPlaylistClick = onOpenPlaylist
                    )
                }

                HomeSection.JumpBackIn -> if (lastSession != null) {
                    item(key = "jump_back_in") {
                        JumpBackInCard(
                            session = lastSession,
                            onClick = onResumeLastSession
                        )
                    }
                }

                HomeSection.RecentlyPlayed -> {
                    item(key = "section_recent") { SectionTitle("Recently played") }
                    item(key = "row_recent") {
                        HorizontalSongCardsRow(
                            songs = recentlyPlayed,
                            currentSongId = currentSong?.id,
                            onSongClick = { song -> onSongClickFromList(song, recentlyPlayed) }
                        )
                    }
                }

                HomeSection.TopSongs -> {
                    item(key = "section_top") { SectionTitle("Your top songs") }
                    item(key = "row_top") {
                        HorizontalSongCardsRow(
                            songs = topSongs,
                            currentSongId = currentSong?.id,
                            onSongClick = { song -> onSongClickFromList(song, topSongs) }
                        )
                    }
                }

                HomeSection.ForYou -> {
                    item(key = "section_recs", contentType = "SectionHeader") {
                        SectionTitle(forYouTitle(recommendationSeedTitle))
                    }
                    itemsIndexed(
                        items = recsTop,
                        key = { index, it -> "rec_${it.id}_$index" },
                        contentType = { _, _ -> "SongRow" }
                    ) { index, song ->
                        Box(modifier = Modifier.staggeredEntry(index)) {
                            SongRow(
                                song = song,
                                rank = null,
                                isPlaying = currentSong?.id == song.id,
                                onClick = { onSongClick(song) },
                                onAddToQueue = { onAddToQueue(song) }
                            )
                        }
                    }
                }

                HomeSection.Trending -> {
                    item(key = "section_trending", contentType = "SectionHeader") {
                        SectionTitle("Trending now")
                    }
                    itemsIndexed(
                        items = trendingTop,
                        key = { index, it -> "${it.id}_$index" },
                        contentType = { _, _ -> "SongRow" }
                    ) { index, song ->
                        Box(modifier = Modifier.staggeredEntry(index)) {
                            SongRow(
                                song = song,
                                rank = index + 1,
                                isPlaying = currentSong?.id == song.id,
                                onClick = { onSongClick(song) },
                                onAddToQueue = { onAddToQueue(song) }
                            )
                        }
                    }
                }
            }
        }

        if (trending.isEmpty() && recommendations.isEmpty() && (layout.showsCharts || filled.isEmpty())) {
            if (isLoading) {
                // Hoist shimmer brush so all 7 rows share one InfiniteTransition
                item(key = "shimmer_list", contentType = "ShimmerList") {
                    ShimmerSongList(count = 7)
                }
            } else {
                
                item(key = "home_empty_state", contentType = "EmptyState") {
                    val colors = LocalDreaminColors.current
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                "Couldn't load songs",
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            TextButton(
                                onClick = onRefresh,
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = colors.primary
                                )
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }

        if (sections.isNotEmpty()) {
            item(key = "edit_home", contentType = "EditHome") { EditHomeButton(onEditHome) }
        }

        item(key = "home_bottom_spacer", contentType = "Spacer") { Spacer(modifier = Modifier.height(bottomPadding + 16.dp)) }
    }
}

@Composable
fun HomeHeader(
    titleProgress: () -> Float,
    timeOfDay: String,
    userName: String,
    onLongPressName: () -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onActivateSearch: () -> Unit,
    recentSearches: List<String>,
    onClearRecentSearches: () -> Unit
) {
    val colors = LocalDreaminColors.current
    var showInfoSheet by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "DREAMIN",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                letterSpacing = 2.5.sp,
                modifier = Modifier.weight(1f)
            )

            IconButton(
                onClick = { showInfoSheet = true },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Outlined.Info,
                    contentDescription = "App info",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (showInfoSheet) {
            DreaminInfoSheet(onDismiss = { showInfoSheet = false })
        }

        // Greeting (clean text without emojis, long click to edit name)
        Text(
            greeting(timeOfDay, userName),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier
                .graphicsLayer { alpha = (1f - titleProgress() * 2.5f).coerceIn(0f, 1f) }
                .combinedClickable(onClick = {}, onLongClick = onLongPressName)
        )
        Spacer(modifier = Modifier.height(10.dp))
        DreaminSearchBar(
            query = searchQuery,
            onQueryChange = onSearchChange,
            onClear = onClearSearch,
            onActivate = onActivateSearch,
            recentSearches = recentSearches,
            onRecentSearchClick = onSearchChange,
            onClearRecentSearches = onClearRecentSearches
        )
    }
}
