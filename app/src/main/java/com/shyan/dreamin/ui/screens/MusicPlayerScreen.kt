package com.shyan.dreamin.ui.screens

import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.SonicNocturneColors
import com.shyan.dreamin.ui.theme.DreaminMotion

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shyan.dreamin.data.model.AlbumItem
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.data.model.PlayerUiState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.SongSource
import com.shyan.dreamin.data.model.hasNews
import com.shyan.dreamin.data.model.needsOf
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import com.shyan.dreamin.ui.components.LightPage
import com.shyan.dreamin.ui.components.LightPlace
import com.shyan.dreamin.ui.components.designPx
import com.shyan.dreamin.ui.components.rememberAppLight
import kotlin.math.roundToInt

enum class Screen(val title: String, val icon: ImageVector) {
    Home("Home", Icons.Outlined.Home),
    Library("Library", Icons.Outlined.LibraryMusic)
}

@Composable
fun MusicPlayerScreen(vm: MusicPlayerViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var currentScreen by remember { mutableStateOf(Screen.Home) }
    // Kept when the phone is turned, so Sleep stays open on a phone that is put down sideways.
    var isNowPlayingOpen by rememberSaveable { mutableStateOf(false) }

    // What is highlighted takes the playing song's colour, and stays Dreamin's purple while there is none.
    val colors = remember(state.currentSong == null, state.dominantColor) {
        if (state.currentSong == null) SonicNocturneColors
        else SonicNocturneColors.copy(primary = Color(state.dominantColor).readableOnDark())
    }
    val reducedMotion by com.shyan.dreamin.ui.components.rememberSystemReducedMotion()

    CompositionLocalProvider(
        LocalDreaminColors provides colors,
        com.shyan.dreamin.ui.components.LocalPlaybackActive provides (state.playbackState is PlaybackState.Playing),
        com.shyan.dreamin.ui.components.LocalReducedMotion provides reducedMotion,
        com.shyan.dreamin.ui.components.LocalAmbientMotionEnabled provides !reducedMotion
    ) {
        DreaminRippleTheme {
            when {
                state.userName == null -> Box(Modifier.fillMaxSize().background(colors.background))
                state.isFirstOpening -> FirstOpeningScreen(state, vm)
                else -> MainAppScaffold(
                    state            = state,
                    vm               = vm,
                    currentScreen    = currentScreen,
                    isNowPlayingOpen = isNowPlayingOpen,
                    onScreenChange   = { currentScreen = it },
                    onOpenNowPlaying = { isNowPlayingOpen = true },
                    onCloseNowPlaying = { isNowPlayingOpen = false }
                )
            }
        }
    }
}

@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
private fun MainAppScaffold(
    state: PlayerUiState,
    vm: MusicPlayerViewModel,
    currentScreen: Screen,
    isNowPlayingOpen: Boolean,
    onScreenChange: (Screen) -> Unit,
    onOpenNowPlaying: () -> Unit,
    onCloseNowPlaying: () -> Unit
) {
    var isRecognizeMusicOpen by remember { mutableStateOf(false) }
    val isOnline by com.shyan.dreamin.ui.components.rememberIsOnline()
    var openLibraryList by remember { mutableStateOf<LibraryList?>(null) }
    var openNight by remember { mutableStateOf<java.time.LocalDate?>(null) }
    var isYourDreaminOpen by remember { mutableStateOf(false) }
    var isHomeNotLoadedShown by remember { mutableStateOf(false) }
    val homeLayoutOpen = rememberSaveable { mutableStateOf(false) }
    val litHeader = remember { LitHeader() }
    val colors = LocalDreaminColors.current

    // Visibility of each full-screen overlay. A screen underneath an overlay that has finished
    // opening is invisible, so its ambient animations are paused until the overlay starts leaving.
    val openPlaylistVisible = state.openPlaylistId?.let { id -> state.playlists.any { it.id == id } } == true
    val nowPlayingVisibility = remember { MutableTransitionState(false) }.apply { targetState = isNowPlayingOpen }
    val playlistVisibility = remember { MutableTransitionState(false) }.apply { targetState = openPlaylistVisible }
    val recognizeVisibility = remember { MutableTransitionState(false) }.apply { targetState = isRecognizeMusicOpen }
    val albumVisibility = remember { MutableTransitionState(false) }.apply { targetState = state.selectedAlbum != null }
    val artistVisibility = remember { MutableTransitionState(false) }.apply { targetState = state.selectedArtistProfile != null }
    var isNowPlayingPulled by remember { mutableStateOf(false) }
    val nowPlayingCovers = nowPlayingVisibility.fullyShown() && !isNowPlayingPulled
    val nowPlayingIsOnTop by rememberUpdatedState(nowPlayingCovers)
    val detailCovers = albumVisibility.fullyShown() || artistVisibility.fullyShown() || recognizeVisibility.fullyShown()
    val ambientAllowed = com.shyan.dreamin.ui.components.LocalAmbientMotionEnabled.current
    val playlistAmbient = ambientAllowed && !nowPlayingCovers && !detailCovers
    val tabAmbient = playlistAmbient && !playlistVisibility.fullyShown()
    // One light for Home, Library and Now Playing. It belongs to Now Playing from the tap that opens it
    // until it has left the screen again, and rests when none of them can be seen.
    val isNowPlayingGone = nowPlayingVisibility.isIdle && !nowPlayingVisibility.currentState
    // The playlist page has the light behind its header too.
    val isHeaderUncovered = !detailCovers
    val lightPlace = when {
        isNowPlayingOpen || !isNowPlayingGone -> LightPlace.NowPlaying
        isHeaderUncovered -> LightPlace.Home
        else -> null
    }
    var lastLightPage by remember { mutableStateOf<LightPage?>(null) }
    val lightPage = lastLightPage?.takeIf { openPlaylistVisible && it.key == state.openPlaylistId }
    // The movie or song at the top of a search lights its own page.
    val searchLight = litHeader.page?.takeIf { state.isSearchActive && currentScreen == Screen.Home }
    val light = rememberAppLight(
        isEnabled = state.lightBackgroundEnabled,
        songId = state.currentSong?.id,
        artworkUrl = state.currentSong?.displayArtworkUrl,
        dominantColor = Color(state.dominantColor),
        secondaryColor = Color(state.secondaryColor),
        backgroundColor = colors.background,
        // The next song loading is no pause: the light drifts on through it.
        isMoving = state.playbackState is PlaybackState.Playing || state.playbackState is PlaybackState.Loading,
        place = lightPlace,
        isGrown = isNowPlayingOpen,
        isHomeInView = isHeaderUncovered && !isNowPlayingGone && !nowPlayingCovers,
        page = lightPage ?: searchLight
    )
    // Android paints everything that is on the page, also what nobody can see. Under Now Playing that
    // was the whole home screen with its blurred bar, again in every frame.
    val unlessCovered = Modifier.drawWithContent { if (!nowPlayingIsOnTop) drawContent() }
    val artistSlidePx = with(androidx.compose.ui.platform.LocalDensity.current) {
        designPx(ARTIST_SLIDE_DESIGN_PX).roundToInt()
    }
    val context = androidx.compose.ui.platform.LocalContext.current

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_START) {
        vm.onAppForegrounded()
    }
    // Looked up again each time the app comes back, because it is changed in the phone's settings.
    var isBatteryLimited by remember { mutableStateOf(false) }
    var wasAskedToRun by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        isBatteryLimited = !com.shyan.dreamin.ui.components.isRunningUnrestricted(context)
        wasAskedToRun = com.shyan.dreamin.ui.components.wasAskedForBackgroundPlayback(context)
    }
    val needs = remember(state.updateVersion, isBatteryLimited) { needsOf(state.updateVersion, isBatteryLimited) }
    LaunchedEffect(isYourDreaminOpen, needs) { if (isYourDreaminOpen) vm.saveSeenNeeds(needs) }
    val keyboard = LocalSoftwareKeyboardController.current
    val hazeState = remember { HazeState() }
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    com.shyan.dreamin.ui.components.CollectUiMessages(vm.messages, snackbarHostState)
    val backupActions = com.shyan.dreamin.ui.components.rememberBackupActions(
        hasSomethingToSave = { state.playlists.isNotEmpty() || state.favorites.isNotEmpty() },
        onSaveTo = vm::saveBackup,
        onRestoreFrom = vm::restoreBackup,
        onMessage = { vm.showMessage(com.shyan.dreamin.viewmodel.UiMessage(it)) }
    )
    // One menu for every row and card, drawn above whatever is open.
    val itemMenu = remember(vm) { ItemMenu(loadPicks = vm::playlistPicks) }
    // Now Playing covers the bottom bar with its messages, so the messages move on top of it.
    val messagesOnTop = isNowPlayingOpen
    val navScreens = Screen.entries
    val trendingCharts = state.trendingCharts
    val onHomeSongClick = remember(onOpenNowPlaying) {
        { song: Song -> vm.playSong(song); onOpenNowPlaying() }
    }
    val onSongClickFromList = remember(onOpenNowPlaying) {
        { song: Song, list: List<Song> -> vm.playSongFromList(song, list); onOpenNowPlaying() }
    }
    val onHomeShuffleFab = remember(onOpenNowPlaying) { { vm.shuffleMySongs(onOpenNowPlaying) } }
    val onRandomChartSong = remember(onOpenNowPlaying) { { vm.playRandomChartSong(onOpenNowPlaying) } }
    val hasOwnSongs = state.favorites.isNotEmpty() || state.downloadedSongs.isNotEmpty() || state.playlists.any { it.songCount > 0 }
    var bottomAction by remember { mutableStateOf<BottomAction?>(null) }
    val libraryActions = remember(vm) {
        LibraryActions(
            loadOwnSongs = vm::ownSongs,
            toggleFavourite = vm::toggleFavoriteFor,
            loadDownloadOffer = vm::downloadOffer,
            download = vm::downloadMany,
            downloadAll = { vm.download(SongSource.Many(it)) },
            downloadPlanNow = vm::downloadPlanNow,
            cancelDownloadPlan = vm::cancelDownloadPlan,
            removeDownloads = vm::removeDownloads
        )
    }
    val onLibraryPlayPlaylist = remember(onOpenNowPlaying) {
        { id: Long -> vm.playSongsFromPlaylist(id); onOpenNowPlaying() }
    }
    val searchActions = remember(vm, onOpenNowPlaying) {
        SearchActions(
            pickFilter = vm::setSearchFilter,
            retryFilter = vm::retrySearchFilter,
            playMovie = { album, movie, isShuffled ->
                val songs = movie?.songs.orEmpty()
                vm.play(if (songs.isEmpty()) SongSource.OfAlbum(album) else SongSource.Many(songs), isShuffled, onOpenNowPlaying)
            },
            playInMovie = { song, movie -> vm.playAlbum(movie, song); onOpenNowPlaying() },
            openArtist = vm::openArtist
        )
    }
    val onResumeSession = remember(onOpenNowPlaying) {
        { vm.resumeLastSession(); onOpenNowPlaying() }
    }

    BackHandler(enabled = !isNowPlayingOpen && !isRecognizeMusicOpen && state.openPlaylistId == null && state.selectedAlbum == null && (state.isSearchActive || currentScreen != navScreens.first())) {
        if (state.isSearchActive) {
            vm.clearSearch()
        } else {
            val idx = navScreens.indexOf(currentScreen)
            if (idx > 0) onScreenChange(navScreens[idx - 1])
        }
    }
    val isLibraryOnTop = currentScreen == Screen.Library && !isNowPlayingOpen && !isRecognizeMusicOpen && state.openPlaylistId == null && state.selectedAlbum == null
    BackHandler(enabled = (openLibraryList != null || openNight != null) && isLibraryOnTop) {
        if (openNight != null) openNight = null else openLibraryList = null
    }
    BackHandler(enabled = isYourDreaminOpen && currentScreen == Screen.Home && !isNowPlayingOpen && !isRecognizeMusicOpen && state.openPlaylistId == null && state.selectedAlbum == null) {
        isYourDreaminOpen = false
    }
    BackHandler(enabled = state.selectedAlbum != null && !isNowPlayingOpen && !isRecognizeMusicOpen) {
        vm.closeAlbum()
    }
    BackHandler(enabled = isRecognizeMusicOpen && !isNowPlayingOpen) {
        isRecognizeMusicOpen = false
    }

    androidx.compose.animation.SharedTransitionLayout {
    val openDownloads = {
        if (state.openPlaylistId != null) vm.closePlaylist()
        if (state.selectedAlbum != null) vm.closeAlbum()
        if (state.selectedArtistProfile != null) vm.closeArtistProfile()
        onScreenChange(Screen.Library)
        isYourDreaminOpen = false
        openNight = null
        openLibraryList = LibraryList.Downloads
    }

    CompositionLocalProvider(
        com.shyan.dreamin.ui.components.LocalSharedTransitionScope provides this,
        LocalCreatePlaylistWithSong provides vm::createPlaylistWithSong,
        com.shyan.dreamin.ui.components.LocalBackupActions provides backupActions,
        LocalItemMenu provides itemMenu
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = unlessCovered,
            containerColor = colors.background,
            snackbarHost = {
                if (!messagesOnTop) com.shyan.dreamin.ui.components.DreaminSnackbarHost(snackbarHostState)
            },
            bottomBar = {
                // Home's card already says that there is no internet, with the same way to the downloads.
                val homeSaysIt = isHomeNotLoadedShown && currentScreen == Screen.Home && !isYourDreaminOpen &&
                    state.openPlaylistId == null && state.selectedAlbum == null && state.selectedArtistProfile == null
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // The page fades out toward the bottom edge, so its rows do not show below the bar.
                        .background(Brush.verticalGradient(0f to Color.Transparent, 0.5f to colors.background.copy(alpha = 0.3f), 0.9f to colors.background.copy(alpha = 0.9f)))
                ) {
                    AnimatedVisibility(
                        visible = !isOnline && !isNowPlayingOpen && !isRecognizeMusicOpen && !homeSaysIt,
                        enter = expandVertically(DreaminMotion.standard(), expandFrom = androidx.compose.ui.Alignment.Bottom) +
                            fadeIn(tween(DreaminMotion.DurationMedium)),
                        exit = shrinkVertically(DreaminMotion.standard(), shrinkTowards = androidx.compose.ui.Alignment.Bottom) +
                            fadeOut(tween(DreaminMotion.DurationShort))
                    ) {
                        com.shyan.dreamin.ui.components.OfflineBar(
                            onOpenDownloads = openDownloads
                        )
                    }
                    // The last action stays while it fades out.
                    val shownAction = remember { arrayOfNulls<BottomAction>(1) }
                    bottomAction?.let { shownAction[0] = it }
                    val actionShare = animateFloatAsState(if (bottomAction != null) 1f else 0f, tween(DreaminMotion.DurationShort), label = "bottom_action")
                    Box {
                    // Before anything plays, the bar has the song from last time and goes on where it stopped.
                    val waitingSong = state.lastSession?.takeIf { state.currentSong == null }?.let { BarSong(it.song, 0, 1) }
                    val isSongWaiting = waitingSong != null
                    BottomBar(
                        modifier       = Modifier
                            .graphicsLayer { alpha = 1f - actionShare.value }
                            .then(if (bottomAction != null) Modifier.clearAndSetSemantics { } else Modifier),
                        currentScreen  = currentScreen,
                        onScreenChange = { screen ->
                            isRecognizeMusicOpen = false
                            if (state.openPlaylistId != null) {
                                vm.closePlaylist()
                            }
                            vm.closeAlbum()
                            vm.closeArtistProfile()
                            if (screen == Screen.Home && state.isSearchActive) {
                                keyboard?.hide()
                                vm.clearSearch()
                            }
                            openLibraryList = null
                            openNight = null
                            isYourDreaminOpen = false
                            onScreenChange(screen)
                        },
                        playing        = state.currentSong?.let { BarSong(it, state.currentQueueIndex, state.queue.size) } ?: waitingSong,
                        playbackState  = state.playbackState,
                        progressFlow   = vm.progressFlow,
                        skipEvents     = vm.skipEvents,
                        isSongOpen     = isNowPlayingOpen,
                        onOpenSong     = if (isSongWaiting) onResumeSession else onOpenNowPlaying,
                        onPlayPause    = if (isSongWaiting) vm::resumeLastSession else vm::togglePlayPause,
                        onNext         = if (isSongWaiting) vm::resumeLastSession else vm::playNext,
                        onPrevious     = if (isSongWaiting) vm::resumeLastSession else vm::playPrevious,
                        dominantColor  = Color(state.dominantColor),
                        hazeState      = hazeState
                    )
                    val isActionShown by remember { derivedStateOf { actionShare.value > 0f } }
                    shownAction[0]?.takeIf { isActionShown || bottomAction != null }?.let { action ->
                        BottomActionBar(action, hazeState, Modifier.graphicsLayer { alpha = actionShare.value })
                    }
                    }
                }
            }
        ) { padding ->
            val openPlaylist = state.openPlaylistId?.let { id -> state.playlists.find { it.id == id } }
            val isPlaylistOpen = openPlaylist != null
            // The playlist page has no background with the light behind it, so the page below fades out.
            val playlistCover = animateFloatAsState(if (isPlaylistOpen) 1f else 0f, tween(DreaminMotion.DurationShort), label = "playlist_cover")
            val isHome = currentScreen == Screen.Home
            val isLibrary = currentScreen == Screen.Library
            val isHomeInFront = isHome && !isYourDreaminOpen

            var isLibraryPreWarmed by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                // Pre-warm the library composition tree right after first frame
                isLibraryPreWarmed = true
            }

            val homeAlpha by animateFloatAsState(
                targetValue = if (isHomeInFront) 1f else 0f,
                animationSpec = tween(durationMillis = DreaminMotion.DurationShort),
                label = "home_tab_alpha"
            )
            val libraryAlphaState = animateFloatAsState(
                targetValue = if (isLibrary) 1f else 0f,
                animationSpec = tween(durationMillis = DreaminMotion.DurationShort),
                label = "library_tab_alpha"
            )
            val libraryAlpha by libraryAlphaState
            val isLibraryShowing by remember { derivedStateOf { libraryAlphaState.value > 0f } }

            val homeParallaxX by animateFloatAsState(
                targetValue = if (isPlaylistOpen && isHome) -0.22f else 0f,
                animationSpec = DreaminMotion.standard(),
                label = "home_playlist_parallax"
            )
            val libraryParallaxX by animateFloatAsState(
                targetValue = if (isPlaylistOpen && isLibrary) -0.22f else 0f,
                animationSpec = DreaminMotion.standard(),
                label = "library_playlist_parallax"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = hazeState)
            ) {
                // The light behind the header, which stays where it is when Home and Library change places.
                val headerLight = light?.takeIf { it.isAvailable }
                if (headerLight != null) {
                    HeaderLight(headerLight, (lightPage ?: searchLight)?.dominant ?: Color(state.dominantColor), litHeader, Modifier.zIndex(-1f))
                } else {
                    CompositionLocalProvider(com.shyan.dreamin.ui.components.LocalAmbientMotionEnabled provides tabAmbient) {
                        HeaderMesh(
                            dominantColor = searchLight?.dominant ?: Color(state.dominantColor),
                            secondaryColor = searchLight?.secondary ?: Color(state.secondaryColor),
                            accentColor = Color(state.accentColor),
                            isPlaying = state.playbackState is PlaybackState.Playing,
                            header = litHeader,
                            modifier = Modifier.zIndex(-1f)
                        )
                    }
                }

                // 1. Home Screen (Rendered & Interactive when active)
                if (homeAlpha > 0f || isHome) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = tabAlpha(homeAlpha) * (1f - playlistCover.value)
                                translationX = homeParallaxX * size.width
                            }
                            .zIndex(if (isHomeInFront && !isPlaylistOpen) 1f else 0f)
                    ) {
                        CompositionLocalProvider(com.shyan.dreamin.ui.components.LocalAmbientMotionEnabled provides tabAmbient) {
                        HomeScreen(
                            bottomPadding            = padding.calculateBottomPadding(),
                            trendingCharts           = trendingCharts,
                            recommendations          = state.recommendations,
                            recentlyPlayed           = state.recentlyPlayed,
                            topSongs                 = state.topSongs,
                            currentSong              = state.currentSong,
                            light                    = headerLight,
                            litHeader                = litHeader,
                            isShown                  = isHomeInFront && !isPlaylistOpen,
                            isSearchActive           = state.isSearchActive,
                            searchQuery              = state.searchQuery,
                            searchResults            = state.searchResults,
                            albums                   = state.searchAlbumResults,
                            search                   = SearchPageState(
                                filter = state.searchFilter,
                                top = state.searchTop,
                                movies = state.searchMovies,
                                artists = state.searchArtists
                            ),
                            searchActions            = searchActions,
                            isSearching              = state.isSearching,
                            isLoadingChart           = state.isLoadingChart,
                            isLoadingMoreSearch      = state.isLoadingMoreSearch,
                            hasMoreSearchResults     = state.hasMoreSearchResults,
                            recommendationSeedTitle  = state.recommendationSeedTitle,
                            userName                 = state.userName.orEmpty(),
                            playlists                = state.playlists,
                            recentSearches           = state.recentSearches,
                            onSongClick              = onHomeSongClick,
                            onSongClickFromList      = onSongClickFromList,
                            onAlbumClick             = vm::openAlbum,
                            onShuffleFab             = onHomeShuffleFab,
                            hasOwnSongs              = hasOwnSongs,
                            onRandomChartSong        = onRandomChartSong,
                            onAddToQueue             = vm::addToQueue,
                            onSearchChange           = vm::setSearchQuery,
                            onClearSearch            = vm::clearSearch,
                            onActivateSearch         = vm::activateSearch,
                            onRefresh                = vm::refreshData,
                            onLoadMoreSearch         = vm::loadMoreSearchResults,
                            onOpenPlaylist           = vm::openPlaylist,
                            onPlayPlaylist           = onLibraryPlayPlaylist,
                            onEditName               = vm::saveUserName,
                            onClearRecentSearches    = vm::clearRecentSearches,
                            searchError              = state.searchError,
                            onRetrySearch            = vm::retrySearch,
                            didYouMeanQuery          = state.didYouMeanQuery,
                            onApplyDidYouMean        = vm::setSearchQuery,
                            detectedYouTubeTrack     = state.detectedYouTubeTrack,
                            detectedYouTubeUrl       = state.detectedYouTubeClipboardUrl,
                            onPlayDetectedYouTubeTrack = vm::playDetectedYouTubeTrack,
                            onDismissDetectedYouTubeLink = vm::dismissDetectedYouTubeLink,
                            onCheckClipboard         = { vm.checkClipboard(context) },
                            onOpenRecognizeMusic     = { isRecognizeMusicOpen = true },
                            homeLayout               = state.homeLayout,
                            onHomeLayoutChange       = vm::setHomeLayout,
                            homeLayoutOpen           = homeLayoutOpen,
                            updateVersion            = state.updateVersion,
                            hasNews                  = hasNews(needs, state.seenNeeds, wasAskedToRun),
                            onOpenYourDreamin        = { isYourDreaminOpen = true },
                            isOnline                 = isOnline,
                            downloads                = state.downloadedSongs.size,
                            onOpenDownloads          = openDownloads,
                            onNotLoadedShown         = { isHomeNotLoadedShown = it }
                        )
                        }
                    }
                }

                // The page behind Home's cat. Home stays below it, where the person left it.
                AnimatedVisibility(
                    visible = isYourDreaminOpen && isHome,
                    enter = slideInHorizontally(DreaminMotion.standard()) { it / 4 } + fadeIn(tween(DreaminMotion.DurationMedium)),
                    exit = slideOutHorizontally(DreaminMotion.standard()) { it / 4 } + fadeOut(tween(DreaminMotion.DurationShort)),
                    modifier = Modifier.fillMaxSize().zIndex(if (isPlaylistOpen) 0f else 1f)
                ) {
                    val downloadSizes by vm.downloadSizes.collectAsStateWithLifecycle()
                    YourDreaminScreen(
                        state = YourDreaminState(
                            name = state.userName.orEmpty(),
                            needs = needs,
                            isLightOn = state.lightBackgroundEnabled.takeIf { light?.isAvailable != false },
                            homeLayout = state.homeLayout,
                            downloads = state.downloadedSongs.size,
                            downloadedBytes = state.downloadedSongs.sumOf { downloadSizes[it.id] ?: 0L },
                            lastBackupAt = state.lastBackupAt
                        ),
                        accent = remember(state.dominantColor) { Color(state.dominantColor).readableOnDark() },
                        litHeader = litHeader,
                        isShown = isYourDreaminOpen && isHome,
                        bottomPadding = padding.calculateBottomPadding(),
                        onBack = { isYourDreaminOpen = false },
                        onSaveName = vm::saveUserName,
                        onToggleLight = vm::toggleLightBackground,
                        onEditHome = { homeLayoutOpen.value = true },
                        onOpenDownloads = openDownloads
                    )
                }

                // 2. Library Screen (Pre-warmed on launch, stays warm in memory)
                if (isLibrary || isLibraryPreWarmed) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = tabAlpha(libraryAlpha) * (1f - playlistCover.value)
                                translationX = libraryParallaxX * size.width
                            }
                            .zIndex(if (isLibrary && !isPlaylistOpen) 1f else 0f)
                    ) {
                        CompositionLocalProvider(
                            com.shyan.dreamin.ui.components.LocalAmbientMotionEnabled provides (tabAmbient && (isLibrary || isLibraryShowing))
                        ) {
                        val nights by vm.nights.collectAsStateWithLifecycle()
                        val downloadSizes by vm.downloadSizes.collectAsStateWithLifecycle()
                        val downloadPlan by vm.downloadPlan.collectAsStateWithLifecycle()
                        val isDownloadingPlan by vm.isDownloadingPlan.collectAsStateWithLifecycle()
                        LibraryScreen(
                            bottomPadding            = padding.calculateBottomPadding(),
                            openList                 = openLibraryList,
                            onOpenList               = { openLibraryList = it },
                            rewind                   = remember(nights) { RewindState(nights) },
                            openNight                = openNight,
                            onOpenNight              = { openNight = it },
                            onPlaySongs              = { songs, isShuffled -> vm.play(SongSource.Many(songs), isShuffled) { onOpenNowPlaying() } },
                            litHeader                = litHeader,
                            isShown                  = isLibrary && !isPlaylistOpen,
                            isOnTop                  = isLibraryOnTop,
                            state                    = state,
                            onCreatePlaylist         = { name, coverUri -> vm.createPlaylist(name, coverUri) },
                            onPlayPlaylist           = onLibraryPlayPlaylist,
                            onOpenPlaylist           = vm::openPlaylist,
                            onSongClickInList        = { song, songs -> vm.playSongFromList(song, songs); onOpenNowPlaying() },
                            onDownloadPlaylist       = vm::downloadAllSongsInPlaylist,
                            onImportSpotifyPlaylist  = vm::importSpotifyPlaylist,
                            onResetSpotifyImportState = vm::resetSpotifyImportState,
                            onSearchOnline           = { query ->
                                onScreenChange(Screen.Home)
                                vm.activateSearch()
                                vm.setSearchQuery(query)
                            },
                            onAddSuggestedTrack      = vm::addSuggestedTrackToPlaylist,
                            onFindMissingAgain       = vm::findMissingAgain,
                            onCheckClipboard         = { vm.checkClipboard(context) },
                            onDismissDetectedSpotifyLink = vm::dismissDetectedSpotifyLink,
                            onSyncSpotifyPlaylist    = vm::syncSpotifyPlaylist,
                            onDismissSpotifySyncAlert = vm::dismissSpotifySyncAlert,
                            onUnlinkSpotifyPlaylist  = vm::unlinkSpotifyPlaylist,
                            onAddToQueue             = vm::addToQueue,
                            downloadSizes            = downloadSizes,
                            downloadPlan             = downloadPlan,
                            isDownloadingPlan        = isDownloadingPlan,
                            actions                  = libraryActions,
                            onBottomAction           = { bottomAction = it }
                        )
                        }
                    }
                }

                // 3. Playlist Detail Screen (slides in over the page below, which fades: neither has a background)
                AnimatedVisibility(
                    visibleState = playlistVisibility,
                    enter = slideInHorizontally(
                        initialOffsetX = { it / 4 },
                        animationSpec = DreaminMotion.standard()
                    ) + fadeIn(tween(DreaminMotion.DurationMedium)),
                    exit = slideOutHorizontally(
                        targetOffsetX = { it / 4 },
                        animationSpec = DreaminMotion.standard()
                    ) + fadeOut(tween(DreaminMotion.DurationShort)),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2f)
                ) {
                    // Closing a playlist empties the state at once, but the page is still leaving then.
                    val leaving = remember { LeavingPlaylist() }
                    if (openPlaylist != null) {
                        leaving.playlist = openPlaylist
                        leaving.songs = state.openPlaylistSongs
                    }
                    val shownPlaylist = leaving.playlist
                    val playlistSongs = leaving.songs
                    if (shownPlaylist != null) {
                        CompositionLocalProvider(com.shyan.dreamin.ui.components.LocalAmbientMotionEnabled provides playlistAmbient) {
                        PlaylistDetailScreen(
                            playlist = shownPlaylist,
                            songs = playlistSongs,
                            bottomPadding = padding.calculateBottomPadding(),
                            initialArtworkUrl = shownPlaylist.coverUrl ?: state.playlistArtworks[shownPlaylist.id]?.firstOrNull(),
                            currentSong = state.currentSong,
                            playbackState = state.playbackState,
                            onPlayPause = vm::togglePlayPause,
                            downloadedSongIds = remember(state.downloads, playlistSongs) {
                                playlistSongs.filter(state.downloads::contains).mapTo(HashSet()) { it.id }
                            },
                            downloadingSongIds = state.downloadingSongIds,
                            onBack = vm::closePlaylist,
                            onSongClick = { song, songs -> vm.playSongFromPlaylist(song, songs); onOpenNowPlaying() },
                            onPlaySongs = { songs, isShuffled ->
                                if (isShuffled) vm.shuffleAndPlayPlaylist(songs) else vm.playSongFromPlaylist(songs.first(), songs)
                                onOpenNowPlaying()
                            },
                            onDownloadAll = { vm.downloadAllSongsInPlaylist(playlistSongs) },
                            onDownloadSong = vm::downloadSong,
                            onRemoveSong = { songId -> vm.removeSongFromPlaylist(shownPlaylist.id, songId) },
                            onRemoveSongs = { songIds -> vm.removeSongsFromPlaylist(shownPlaylist.id, songIds) },
                            onReorderSong = { from, to -> vm.reorderPlaylistSongs(shownPlaylist.id, from, to) },
                            onReorderFinished = { vm.commitPlaylistOrder(shownPlaylist.id) },
                            onRename = { newName -> vm.renamePlaylist(shownPlaylist.id, newName) },
                            onUpdateCover = { uri -> vm.updatePlaylistCover(shownPlaylist.id, uri) },
                            onAddSong = { song -> vm.addSongToPlaylist(shownPlaylist.id, song) },
                            onSearchOnline = vm::searchSongsDirect,
                            onAddToQueue = vm::addToQueue,
                            onUpdateSongArtwork = { song, poster -> vm.updateSongArtworkAcrossApp(song.id, poster) },
                            onSyncSpotify = { vm.syncSpotifyPlaylist(shownPlaylist.id) },
                            isSyncingSpotify = state.isSyncingSpotifyPlaylist,
                            spotifySyncResult = state.spotifySyncResult,
                            quickPickSongs = remember(state.favorites, state.trendingCharts, state.recentlyPlayed) {
                                (state.favorites + state.trendingCharts + state.recentlyPlayed).distinctBy { it.id }
                            },
                            ambientDominantColor = Color(state.dominantColor),
                            isShown = isPlaylistOpen,
                            isLit = headerLight != null,
                            litHeader = litHeader,
                            onLight = { lastLightPage = it }
                        )
                        }
                    }
                }

                // 4. Recognize Music Screen (Slides in smoothly, the bottom bar stays visible below)
                AnimatedVisibility(
                    visibleState = recognizeVisibility,
                    enter = slideInHorizontally(
                        initialOffsetX = { it },
                        animationSpec = DreaminMotion.standard()
                    ) + fadeIn(tween(DreaminMotion.DurationMedium)),
                    exit = slideOutHorizontally(
                        targetOffsetX = { it },
                        animationSpec = DreaminMotion.standard()
                    ) + fadeOut(tween(DreaminMotion.DurationMedium)),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.1f)
                ) {
                    RecognizeMusicScreen(
                        state = state,
                        bottomPadding = padding.calculateBottomPadding(),
                        onPlaySong = { song ->
                            vm.playSong(song)
                            onOpenNowPlaying()
                        },
                        onOpenNowPlaying = onOpenNowPlaying,
                        onBack = { isRecognizeMusicOpen = false }
                    )
                }

                // 5. An album, and an artist on top of it. The bar with the playing song stays below them.
                AnimatedVisibility(
                    visibleState = albumVisibility,
                    enter = slideInVertically(
                        animationSpec = DreaminMotion.standard()
                    ) { it } + fadeIn(tween(DreaminMotion.DurationMedium)),
                    exit = slideOutVertically(
                        animationSpec = DreaminMotion.standard()
                    ) { it } + fadeOut(tween(DreaminMotion.DurationMedium)),
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(2.3f)
                ) {
                    val album = state.selectedAlbum
                    if (album != null) {
                        AlbumDetailScreen(
                            album             = album,
                            currentSongId     = state.currentSong?.id,
                            onBack            = vm::closeAlbum,
                            bottomPadding     = padding.calculateBottomPadding(),
                            onSongClick       = { song -> vm.playAlbum(album, song); onOpenNowPlaying() },
                            onPlayAll         = { vm.playAlbum(album); onOpenNowPlaying() },
                            onShuffleAll      = {
                                if (album.songs.isNotEmpty()) {
                                    vm.shuffleAndPlayList(album.songs)
                                    onOpenNowPlaying()
                                }
                            }
                        )
                    }
                }

                AnimatedVisibility(
                    visibleState = artistVisibility,
                    enter = scaleIn(
                        initialScale = 0.93f,
                        animationSpec = DreaminMotion.emphasized()
                    ) + slideInVertically(
                        animationSpec = DreaminMotion.emphasized()
                    ) { artistSlidePx } + fadeIn(tween(DreaminMotion.DurationMedium)),
                    exit = scaleOut(
                        targetScale = 0.93f,
                        animationSpec = DreaminMotion.emphasized()
                    ) + slideOutVertically(
                        animationSpec = DreaminMotion.emphasized()
                    ) { artistSlidePx } + fadeOut(tween(DreaminMotion.DurationMedium)),
                    modifier = Modifier.fillMaxSize().zIndex(2.4f)
                ) {
                    val profile = state.selectedArtistProfile
                    if (profile != null) {
                        ArtistDetailScreen(
                            profile = profile,
                            currentSongId = state.currentSong?.id,
                            onBack = vm::closeArtistProfile,
                            bottomPadding = padding.calculateBottomPadding(),
                            onSongClick = { song -> vm.playSong(song); onOpenNowPlaying() },
                            onShuffleAll = { songs ->
                                if (songs.isNotEmpty()) {
                                    vm.shuffleAndPlayList(songs)
                                    onOpenNowPlaying()
                                }
                            }
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible  = isNowPlayingOpen,
            enter    = fadeIn(tween(DreaminMotion.DurationMedium)),
            exit     = fadeOut(tween(DreaminMotion.DurationShort)),
            modifier = Modifier.fillMaxSize().then(unlessCovered)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onCloseNowPlaying() }
            )
        }

        // NowPlaying full-screen sheet overlay (Topmost in stack)
        AnimatedVisibility(
            visibleState = nowPlayingVisibility,
            enter    = slideInVertically(DreaminMotion.standard()) { it },
            // The fade lasts as long as the visible part of the slide, so the sheet is seen leaving
            // instead of disappearing halfway down.
            exit     = slideOutVertically(DreaminMotion.standard()) { it } + fadeOut(tween(DreaminMotion.DurationLong, easing = FastOutLinearInEasing)),
            modifier = Modifier.fillMaxSize().zIndex(4f)
        ) {
            CompositionLocalProvider(com.shyan.dreamin.ui.components.LocalArtworkVisibilityScope provides this) {
            NowPlayingScreen(
                state              = state,
                progressFlow       = vm.progressFlow,
                onPlayPause        = vm::togglePlayPause,
                onNext             = vm::playNext,
                onPrevious         = vm::playPrevious,
                onSeek             = vm::seekTo,
                onToggleShuffle    = vm::toggleShuffle,
                onToggleRepeat     = vm::toggleRepeat,
                onToggleFavorite   = vm::toggleFavorite,
                onSetSleepTimer    = vm::setSleepTimer,
                onSetSleepTimerEndOfSong = vm::setSleepTimerEndOfSong,
                onCancelSleepTimer = vm::cancelSleepTimer,
                onSongSelect       = { index, song -> vm.playQueueRow(index, song.id) },
                onAddToPlaylist    = { playlistId ->
                    state.currentSong?.let { vm.addSongToPlaylist(playlistId, it) }
                },
                onCreatePlaylist   = { name, coverUri ->
                    vm.createPlaylist(name, coverUri)
                },
                onRemoveFromQueue    = { index, song, wasUserQueued -> vm.removeFromQueue(index, song.id, wasUserQueued) },
                onRestoreToQueue     = vm::restoreToQueue,
                onPlayNextFromQueue  = { song -> vm.playNext(song) },
                onAddSongToPlaylist  = { song, playlistId -> vm.addSongToPlaylist(playlistId, song) },
                onClearQueue         = vm::clearQueue,
                onReorderQueue       = vm::reorderQueue,
                onSaveQueueAsPlaylist = vm::saveQueueAsPlaylist,
                onToggleLyrics       = vm::toggleLyricsView,
                onRetryLyrics        = vm::loadLyricsForCurrentSong,
                onDownload           = vm::downloadSong,
                onDeleteDownload     = vm::deleteDownload,
                onArtistClick        = { artist -> vm.openArtistProfile(artist); onCloseNowPlaying() },
                onUpdateSongArtwork  = { song, poster -> vm.updateSongArtworkAcrossApp(song.id, poster) },
                skipEvents           = vm.skipEvents,
                onShowMessage        = vm::showMessage,
                onSheetPulledChange  = { pulled -> isNowPlayingPulled = pulled },
                onToggleLightBackground = vm::toggleLightBackground,
                light                = light?.takeIf { it.isAvailable },
                isLightAvailable     = light?.isAvailable != false,
                onBack               = onCloseNowPlaying
            )
            }
        }

        if (messagesOnTop) {
            com.shyan.dreamin.ui.components.DreaminSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .zIndex(5f)
                    .navigationBarsPadding()
                    .padding(bottom = if (isNowPlayingOpen) 120.dp else 16.dp)
            )
        }

        ItemMenuHost(itemMenu, state, vm, onOpenNowPlaying, onCloseNowPlaying)
    }
    }
    }
}

private fun MutableTransitionState<Boolean>.fullyShown(): Boolean = isIdle && currentState

/** What the playlist page shows while it slides away. */
private class LeavingPlaylist {
    var playlist: com.shyan.dreamin.data.local.Playlist? = null
    var songs: List<Song> = emptyList()
}

private const val ARTIST_SLIDE_DESIGN_PX = 70f

/** Home and Library have the light behind them and no background, so one is gone before the other turns up. */
private fun tabAlpha(shown: Float): Float = (shown * 2f - 1f).coerceIn(0f, 1f)
