@file:OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.shyan.dreamin.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.data.model.AlbumDetail
import com.shyan.dreamin.data.model.AlbumItem
import com.shyan.dreamin.data.model.ArtistItem
import com.shyan.dreamin.data.model.BestResult
import com.shyan.dreamin.data.model.LyricLookup
import com.shyan.dreamin.data.model.SearchFilter
import com.shyan.dreamin.data.model.SearchList
import com.shyan.dreamin.data.model.SearchSections
import com.shyan.dreamin.data.model.SearchTop
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.languageToShow
import com.shyan.dreamin.data.model.sections
import com.shyan.dreamin.data.model.withKnownYear
import com.shyan.dreamin.data.search.SameSongs
import com.shyan.dreamin.data.service.PaletteMemoryCache
import com.shyan.dreamin.data.service.PaletteTriad
import com.shyan.dreamin.ui.components.AppLight
import com.shyan.dreamin.ui.components.LightPage
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics
import kotlinx.coroutines.delay

private val CARD_COVER = 116.dp
private val MOVIE_ROW = 54.dp
private val LIST_ROW = 72.dp
private val FILTER_ROW = 56.dp
/** How far the list moves until the light behind the card is gone. */
private val LIGHT_FOLD = 170.dp
/** The light takes on a new cover's colours after this long without typing. */
private const val LIGHT_PAUSE_MS = 350L
/** How long it then moves before it stands still again under an open keyboard. */
private const val LIGHT_CHANGE_MS = 1_600L
private val GLASS = Color(0xFF0A0A0F).copy(alpha = 0.5f)
private val GLASS_EDGE = Color.White.copy(alpha = 0.12f)

/** What the search page shows besides the songs and albums that were found. */
@Immutable
data class SearchPageState(
    val filter: SearchFilter = SearchFilter.All,
    val top: SearchTop = SearchTop(),
    val movies: SearchList<AlbumItem> = SearchList(),
    val artists: SearchList<ArtistItem> = SearchList()
)

@Immutable
class SearchActions(
    val pickFilter: (SearchFilter) -> Unit = {},
    val retryFilter: () -> Unit = {},
    /** Plays the movie at the top. Its songs are null while they are still loading. */
    val playMovie: (AlbumItem, AlbumDetail?, isShuffled: Boolean) -> Unit = { _, _, _ -> },
    val playInMovie: (Song, AlbumDetail) -> Unit = { _, _ -> },
    val openArtist: (ArtistItem) -> Unit = {}
)

/** The same actions, each of which puts the keyboard away first. */
internal fun SearchActions.hiding(keyboard: SoftwareKeyboardController?) = SearchActions(
    pickFilter = { keyboard?.hide(); pickFilter(it) },
    retryFilter = retryFilter,
    playMovie = { album, movie, isShuffled -> keyboard?.hide(); playMovie(album, movie, isShuffled) },
    playInMovie = { song, movie -> keyboard?.hide(); playInMovie(song, movie) },
    openArtist = { keyboard?.hide(); openArtist(it) }
)

/** How much of the header's light can be seen behind the search page. */
@Stable
internal class SearchLight {
    var shown: () -> Float by mutableStateOf({ 0f })

    /** From 0, the light is there, to 1, there is none. */
    val hidden: Float get() = 1f - shown()
}

@Immutable
private data class SearchContent(val page: SearchPageState, val songs: List<Song>, val albums: List<AlbumItem>)

/**
 * The results of a search. A sure answer opens in place, at the top with its songs, and everything else is a
 * plain list below the filters. Nothing on the page moves by itself: what comes later has its place
 * kept, and new results wait while a finger is on the list.
 */
@Composable
internal fun SearchPage(
    query: String,
    songs: List<Song>,
    albums: List<AlbumItem>,
    page: SearchPageState,
    actions: SearchActions,
    currentSong: Song?,
    onSongClick: (Song) -> Unit,
    onAlbumClick: (AlbumItem) -> Unit,
    onAddToQueue: (Song) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
    isSearching: Boolean = false,
    hasMore: Boolean = false,
    isLoadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    errorMessage: String? = null,
    onRetry: () -> Unit = {},
    didYouMeanQuery: String? = null,
    onApplyDidYouMean: (String) -> Unit = {},
    light: AppLight? = null,
    litHeader: LitHeader = remember { LitHeader() },
    searchLight: SearchLight = remember { SearchLight() }
) {
    val listState = rememberLazyListState()
    var isTouched by remember { mutableStateOf(false) }
    val latest = SearchContent(page, songs, albums)
    val shown = rememberHeld(latest, isHeld = isTouched || listState.isScrollInProgress)
    val filter = shown.page.filter
    val top = shown.page.top
    val sections = remember(shown) { top.sections(shown.songs, shown.albums) }
    val best = top.best

    // Another search or filter starts at the top.
    val start = top.query to filter
    val startBefore = remember { arrayOf(start) }
    if (startBefore[0] != start) {
        startBefore[0] = start
        listState.requestScrollToItem(0)
    }

    val coverUrl = when (best) {
        is BestResult.Movie -> best.album.displayArtworkUrl
        is BestResult.Track -> best.song.displayArtworkUrl
        null -> null
    }
    val coverColors = rememberCoverColors(coverUrl)
    CardLight(
        key = best?.key.takeIf { filter == SearchFilter.All },
        coverUrl = coverUrl,
        colors = coverColors,
        isSearching = isSearching,
        litHeader = litHeader,
        searchLight = searchLight,
        listState = listState
    )

    LoadMoreAtTheEnd(listState, isWanted = filter == SearchFilter.Songs && hasMore && !isLoadingMore, onLoadMore)

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    try {
                        isTouched = true
                        do { val event = awaitPointerEvent(PointerEventPass.Initial) } while (event.changes.any { it.pressed })
                    } finally {
                        isTouched = false
                    }
                }
            }
    ) {
        item(key = "filters", contentType = "Filters") { FilterRow(page.filter, actions.pickFilter) }
        when (filter) {
            SearchFilter.All -> when {
                isSearching && top.query.isEmpty() -> placeholders("SongPlaceholder", 7) { ListPlaceholder(DreaminShapes.medium) }
                best == null && top.lyrics != LyricLookup.Looking && shown.songs.isEmpty() && shown.albums.isEmpty() -> item(key = "nothing") {
                    Message(errorMessage ?: "Nothing found for \"$query\"", onRetry = onRetry.takeIf { errorMessage != null }) {
                        if (!didYouMeanQuery.isNullOrBlank()) DidYouMean(didYouMeanQuery, onApplyDidYouMean)
                    }
                }
                else -> allResults(
                    top = top,
                    sections = sections,
                    hasMoreSongs = sections.hasMoreSongs || hasMore,
                    coverColors = coverColors,
                    currentSongId = currentSong?.id,
                    actions = actions,
                    onSongClick = onSongClick,
                    onAlbumClick = onAlbumClick,
                    onAddToQueue = onAddToQueue,
                    onApplyDidYouMean = onApplyDidYouMean,
                    cardModifier = Modifier.onGloballyPositioned { card ->
                        val width = card.findRootCoordinates().size.width
                        val isAtRest = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
                        if (isAtRest && width > 0) light?.headerEnd = card.boundsInRoot().bottom / width
                    }
                )
            }
            SearchFilter.Songs -> when {
                isSearching && top.query.isEmpty() -> placeholders("SongPlaceholder", 7) { ListPlaceholder(DreaminShapes.medium) }
                shown.songs.isEmpty() -> item(key = "nothing") {
                    Message(errorMessage ?: "No songs found for \"$query\"", onRetry = onRetry.takeIf { errorMessage != null })
                }
                else -> {
                    songRows(shown.songs, currentSong?.id, onSongClick, onAddToQueue)
                    if (isLoadingMore) item(key = "more", contentType = "SongPlaceholder") { ListPlaceholder(DreaminShapes.medium) }
                }
            }
            SearchFilter.Movies -> filterResults(shown.page.movies, "No movies found for", DreaminShapes.medium, actions.retryFilter) { movies ->
                items(movies, key = { "movie_${it.id}" }, contentType = { "Movie" }) { MovieRow(shown.page.top.withKnownYear(it), movies.languageToShow(it)) { onAlbumClick(it) } }
            }
            SearchFilter.Artists -> filterResults(shown.page.artists, "No artist found for", CircleShape, actions.retryFilter) { artists ->
                items(artists, key = { "artist_${it.id}" }, contentType = { "Artist" }) { ArtistRow(it) { actions.openArtist(it) } }
            }
        }
        item(key = "bottom", contentType = "Spacer") { Spacer(Modifier.height(bottomPadding + 16.dp)) }
    }
}

/** The colours of a cover, or null until they are known. */
@Composable
private fun rememberCoverColors(url: String?): PaletteTriad? {
    val context = LocalContext.current
    var found by remember { mutableStateOf<Pair<String, PaletteTriad>?>(null) }
    LaunchedEffect(url) { if (url != null) found = url to PaletteMemoryCache.extractPaletteTriad(context, url) }
    return found?.takeIf { it.first == url }?.second ?: PaletteMemoryCache.getCachedTriad(url)
}

/** The latest content, or the one before while a finger is on the list and the new one would move what is under it. */
@Composable
private fun rememberHeld(latest: SearchContent, isHeld: Boolean): SearchContent {
    val shown = remember { arrayOf(latest) }
    val now = shown[0].page
    val next = latest.page
    // More songs at the end, or the movie's songs in their kept rows, move nothing.
    val movesNothing = now.filter == next.filter && now.top.query == next.top.query && now.top.best == next.top.best &&
        now.movies.query == next.movies.query && now.artists.query == next.artists.query
    if (!isHeld || movesNothing) shown[0] = latest
    return shown[0]
}

/**
 * Gives the light behind the header the colours of the card's cover. The light keeps still while typing,
 * takes on the colours in the first pause, and goes on drifting once the keyboard is closed.
 */
@Composable
private fun CardLight(
    key: String?,
    coverUrl: String?,
    colors: PaletteTriad?,
    isSearching: Boolean,
    litHeader: LitHeader,
    searchLight: SearchLight,
    listState: LazyListState
) {
    val isKeyboardOpen = WindowInsets.isImeVisible
    val page = if (key == null || colors == null) null else LightPage(key, coverUrl, Color(colors.dominant), Color(colors.secondary))
    LaunchedEffect(page, isSearching, isKeyboardOpen) {
        if (isSearching) {
            litHeader.isStill = isKeyboardOpen
            return@LaunchedEffect
        }
        if (isKeyboardOpen) delay(LIGHT_PAUSE_MS)
        litHeader.isStill = false
        if (page != null) litHeader.page = page
        if (isKeyboardOpen) {
            delay(LIGHT_CHANGE_MS)
            litHeader.isStill = true
        }
    }
    val shown = animateFloatAsState(
        targetValue = if (key != null && litHeader.page != null) 1f else 0f,
        animationSpec = tween(DreaminMotion.DurationMedium),
        label = "search_light"
    )
    val density = LocalDensity.current
    val fold = with(density) { LIGHT_FOLD.toPx() }
    val filters = with(density) { FILTER_ROW.toPx() }
    DisposableEffect(searchLight, litHeader, listState) {
        searchLight.shown = { shown.value * (1f - (listState.scrolledPast(filters) / fold).coerceIn(0f, 1f)) }
        onDispose {
            searchLight.shown = { 0f }
            litHeader.page = null
            litHeader.isStill = false
        }
    }
}

/** How far the list has been scrolled. Below the card it no longer matters. */
private fun LazyListState.scrolledPast(firstItemHeight: Float): Float = when (firstVisibleItemIndex) {
    0 -> firstVisibleItemScrollOffset.toFloat()
    1 -> firstItemHeight + firstVisibleItemScrollOffset
    else -> Float.MAX_VALUE
}

@Composable
private fun LoadMoreAtTheEnd(listState: LazyListState, isWanted: Boolean, onLoadMore: () -> Unit) {
    val isAtTheEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 3
        }
    }
    val load by rememberUpdatedState(onLoadMore)
    LaunchedEffect(isAtTheEnd, isWanted) { if (isAtTheEnd && isWanted) load() }
}

private fun LazyListScope.allResults(
    top: SearchTop,
    sections: SearchSections,
    hasMoreSongs: Boolean,
    coverColors: PaletteTriad?,
    currentSongId: String?,
    actions: SearchActions,
    onSongClick: (Song) -> Unit,
    onAlbumClick: (AlbumItem) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onApplyDidYouMean: (String) -> Unit,
    cardModifier: Modifier
) {
    val best = top.best
    val hasCard = best != null || top.lyrics != LyricLookup.None
    // A match by lyrics turns up later than the results. It takes the place that was kept for it.
    if (hasCard) item(key = "card", contentType = "Card") {
        Box(cardModifier.fillMaxWidth().padding(bottom = 14.dp)) {
            when (best) {
                is BestResult.Movie -> MovieCard(
                    album = best.album,
                    year = top.movie?.year.orEmpty(),
                    playColor = coverColors,
                    onOpen = { onAlbumClick(best.album) },
                    onPlay = { isShuffled -> actions.playMovie(best.album, top.movie, isShuffled) }
                )
                is BestResult.Track -> TrackCard(best.song, best.isByLyrics, coverColors) { onSongClick(best.song) }
                null -> LyricPlace(isLooking = top.lyrics == LyricLookup.Looking)
            }
        }
    } else top.didYouMean?.takeIf { it.isNotBlank() }?.let { other ->
        item(key = "did_you_mean", contentType = "DidYouMean") { DidYouMean(other, onApplyDidYouMean, Modifier.padding(bottom = 10.dp)) }
    }

    if (sections.movieRows > 0) {
        item(key = "movie_heading", contentType = "Heading") {
            val album = (best as? BestResult.Movie)?.album ?: top.movie?.toItem()
            val name = (best as? BestResult.Track)?.song?.album?.let(::plainName)
            val count = album?.songCount ?: 0
            Heading(
                text = if (name == null) "Most played" else "More from $name",
                link = if (count > sections.movieRows) "All $count songs" else if (album != null) "Album" else null,
                onLink = { album?.let(onAlbumClick) }
            )
        }
        items(sections.movieRows, key = { "movie_row_$it" }, contentType = { "MovieSong" }) { index ->
            val song = sections.movieSongs.getOrNull(index)
            val movie = top.movie
            if (song == null || movie == null) MovieSongPlaceholder(index + 1)
            else MovieSongRow(index + 1, song, isPlaying = song.id == currentSongId) { actions.playInMovie(song, movie) }
        }
    }

    if (sections.songs.isNotEmpty()) {
        if (hasCard) item(key = "songs_heading", contentType = "Heading") { Heading("Other songs") }
        songRows(sections.songs, currentSongId, onSongClick, onAddToQueue)
        if (hasMoreSongs) item(key = "all_songs", contentType = "Link") {
            Link("More songs", Modifier.padding(start = 4.dp)) { actions.pickFilter(SearchFilter.Songs) }
        }
    }

    if (sections.albums.isNotEmpty()) {
        item(key = "albums_heading", contentType = "Heading") { Heading("Albums") }
        item(key = "albums", contentType = "Albums") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(sections.albums, key = { it.id }, contentType = { "Album" }) { album -> AlbumCard(top.withKnownYear(album), sections.albums.languageToShow(album)) { onAlbumClick(album) } }
            }
        }
    }
}

private fun LazyListScope.songRows(songs: List<Song>, currentSongId: String?, onSongClick: (Song) -> Unit, onAddToQueue: (Song) -> Unit) {
    items(songs, key = { "song_${it.id}" }, contentType = { "Song" }) { song ->
        Box(Modifier.padding(bottom = 8.dp)) {
            SongRow(song = song, isPlaying = song.id == currentSongId, onClick = { onSongClick(song) }, onAddToQueue = { onAddToQueue(song) })
        }
    }
}

private fun <T> LazyListScope.filterResults(
    list: SearchList<T>,
    nothingFound: String,
    placeholder: Shape,
    onRetry: () -> Unit,
    rows: LazyListScope.(List<T>) -> Unit
) {
    when {
        list.hasFailed -> item(key = "failed") { Message("Couldn't reach search. Check your connection.", onRetry) }
        list.items.isNotEmpty() -> rows(list.items)
        list.isLoading || list.query.isEmpty() -> placeholders("Placeholder", 5) { ListPlaceholder(placeholder) }
        else -> item(key = "nothing") { Message("$nothingFound \"${list.query}\"", onRetry = null) }
    }
}

private fun LazyListScope.placeholders(type: String, count: Int, row: @Composable () -> Unit) {
    items(count, key = { "placeholder_$it" }, contentType = { type }) { row() }
}

@Composable
private fun FilterRow(chosen: SearchFilter, onPick: (SearchFilter) -> Unit) {
    val colors = LocalDreaminColors.current
    Row(
        Modifier.fillMaxWidth().height(FILTER_ROW).padding(bottom = 8.dp).horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SearchFilter.entries.forEach { filter ->
            val isChosen = filter == chosen
            Surface(
                selected = isChosen,
                onClick = { onPick(filter) },
                modifier = Modifier.height(34.dp),
                shape = CircleShape,
                color = if (isChosen) Color.White.copy(alpha = 0.96f) else GLASS,
                contentColor = if (isChosen) colors.background else colors.onSurface,
                border = if (isChosen) null else BorderStroke(1.dp, GLASS_EDGE)
            ) {
                Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(filter.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MovieCard(album: AlbumItem, year: String, playColor: PaletteTriad?, onOpen: () -> Unit, onPlay: (isShuffled: Boolean) -> Unit) {
    val menu = LocalItemMenu.current
    val name = remember(album.title) { plainName(album.title) }
    val line = remember(album, year) { movieLine(album, year) }
    ResultCard(album.displayArtworkUrl, name, line, onClick = onOpen, onLongClick = { menu.openAlbum(album) }) {
        PlayPill(playColor) { onPlay(false) }
        RoundButton(Icons.Filled.Shuffle, "Shuffle") { onPlay(true) }
        MoreOptionsButton(onClick = { menu.openAlbum(album) }, size = 40.dp)
    }
}

@Composable
private fun TrackCard(song: Song, isByLyrics: Boolean, playColor: PaletteTriad?, onPlay: () -> Unit) {
    val menu = LocalItemMenu.current
    ResultCard(
        coverUrl = song.displayArtworkUrl,
        name = song.displayTitle,
        line = if (isByLyrics) song.artist else "Song, ${song.artist}",
        onClick = onPlay,
        onLongClick = { menu.openSong(song) },
        tag = if (isByLyrics) "Matched by lyrics" else null
    ) {
        PlayPill(playColor, onPlay)
        RoundButton(Icons.AutoMirrored.Outlined.PlaylistAdd, "Add to playlist") { menu.addToPlaylist(song) }
        MoreOptionsButton(onClick = { menu.openSong(song) }, size = 40.dp)
    }
}

@Composable
private fun ResultCard(
    coverUrl: String,
    name: String,
    line: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    tag: String? = null,
    buttons: @Composable () -> Unit
) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = CARD_COVER)
            .clip(DreaminShapes.large)
            .combinedClickable(onLongClickLabel = "More options", onLongClick = { haptic.longPress(); onLongClick() }, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(coverUrl, CARD_COVER, DreaminShapes.large, pixels = 400)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            if (tag != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Lyrics, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Text(tag, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant, maxLines = 1)
                }
            }
            Text(
                text = name,
                style = nameStyle(name, isShort = tag != null),
                color = Color.White,
                maxLines = if (tag == null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
            Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                // The buttons are 40 dp high in a touch area of 48, so most of the gap is there already.
                Modifier.padding(top = if (tag == null) 4.dp else 1.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) { buttons() }
        }
    }
}

/** A short name is set like the DREAMIN on Home. A long one gets smaller letters, so that it still fits. */
@Composable
private fun nameStyle(name: String, isShort: Boolean): TextStyle {
    val type = MaterialTheme.typography
    return when {
        name.length <= 9 && !isShort -> type.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
        name.length <= 18 -> type.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
        else -> type.titleMedium.copy(fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun PlayPill(cover: PaletteTriad?, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val color by animateColorAsState(cover?.let { Color(it.cover) } ?: colors.surfaceBright, tween(DreaminMotion.DurationMedium), label = "play_color")
    val content = readableOn(color)
    Surface(onClick = onClick, shape = CircleShape, color = color, contentColor = content) {
        Row(
            Modifier.height(40.dp).padding(start = 14.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
            Text("Play", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Surface(onClick = onClick, shape = CircleShape, color = colors.surfaceHighest, contentColor = colors.onSurface) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp)) }
    }
}

/** The place at the top for a song that is looked up by a line of its lyrics. It has the size of its card. */
@Composable
private fun LyricPlace(isLooking: Boolean) {
    val colors = LocalDreaminColors.current
    Row(Modifier.fillMaxWidth().height(CARD_COVER), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(CARD_COVER).clip(DreaminShapes.large).background(colors.surfaceHighest.copy(alpha = 0.5f)).border(1.dp, GLASS_EDGE, DreaminShapes.large),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Lyrics, contentDescription = null, tint = colors.onSurfaceLow, modifier = Modifier.size(32.dp))
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(
                if (isLooking) "Looking in the lyrics" else "Not found in lyrics",
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.onSurface
            )
            Text(
                if (isLooking) "If a song has this line, it shows up here." else "No sure match for this line. The songs below are the closest by name.",
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Heading(text: String, link: String? = null, onLink: () -> Unit = {}) {
    val colors = LocalDreaminColors.current
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.onSurface,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() }
        )
        if (link != null) Link(link, onClick = onLink)
    }
}

@Composable
private fun Link(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Row(
        modifier.clip(DreaminShapes.small).clickable(onClick = onClick).heightIn(min = 44.dp).padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

/** A song of the movie at the top. Its cover would be the movie's again, so it has a number in its place. */
@Composable
private fun MovieSongRow(number: Int, song: Song, isPlaying: Boolean, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    val title = remember(song.title) {
        buildAnnotatedString {
            append(song.displayTitle)
            SameSongs.versionOf(song.title)?.let { withStyle(SpanStyle(color = Color.White.copy(alpha = 0.55f))) { append(", ${it.lowercase()}") } }
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = MOVIE_ROW)
            .clip(DreaminShapes.medium)
            .combinedClickable(onLongClickLabel = "More options", onLongClick = { haptic.longPress(); menu.openSong(song) }, onClick = onClick)
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowNumber(number, if (isPlaying) colors.primary else colors.onSurfaceLow)
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                color = if (isPlaying) colors.primary else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(song.artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { menu.addToPlaylist(song) }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, contentDescription = "Add to playlist", tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
        MoreOptionsButton(onClick = { menu.openSong(song) })
    }
}

@Composable
private fun RowNumber(number: Int, color: Color) {
    Text("%02d".format(number), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = color, modifier = Modifier.width(30.dp))
}

@Composable
private fun MovieSongPlaceholder(number: Int) {
    Row(Modifier.fillMaxWidth().height(MOVIE_ROW).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RowNumber(number, LocalDreaminColors.current.onSurfaceLow.copy(alpha = 0.2f))
        PlaceholderText()
    }
}

@Composable
private fun ListPlaceholder(cover: Shape) {
    Row(Modifier.fillMaxWidth().height(LIST_ROW + 8.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(cover).background(Color.White.copy(alpha = 0.06f)))
        Spacer(Modifier.width(14.dp))
        PlaceholderText()
    }
}

/** Still, unlike the shimmer elsewhere: it is on screen while someone types. */
@Composable
private fun PlaceholderText() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(150.dp, 11.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.10f)))
        Box(Modifier.size(104.dp, 9.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.06f)))
    }
}

@Composable
private fun MovieRow(album: AlbumItem, language: String, onClick: () -> Unit) {
    val menu = LocalItemMenu.current
    PlainRow(
        coverUrl = album.displayArtworkUrl,
        cover = DreaminShapes.medium,
        name = shortTitle(album),
        line = listOf(language, album.year, songCount(album), knownArtist(album)).filter { it.isNotBlank() }.joinToString(", "),
        onClick = onClick,
        onLongClick = { menu.openAlbum(album) }
    ) { MoreOptionsButton(onClick = { menu.openAlbum(album) }) }
}

@Composable
private fun ArtistRow(artist: ArtistItem, onClick: () -> Unit) {
    PlainRow(artist.artworkUrl, CircleShape, artist.name, line = null, onClick = onClick) {
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
            tint = LocalDreaminColors.current.onSurfaceVariant, modifier = Modifier.padding(end = 8.dp).size(22.dp)
        )
    }
}

@Composable
private fun PlainRow(
    coverUrl: String,
    cover: Shape,
    name: String,
    line: String?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    end: @Composable () -> Unit
) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = LIST_ROW)
            .clip(DreaminShapes.large)
            .combinedClickable(
                onLongClickLabel = if (onLongClick != null) "More options" else null,
                onLongClick = onLongClick?.let { open -> { haptic.longPress(); open() } },
                onClick = onClick
            )
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(coverUrl, 56.dp, cover, pixels = 200)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!line.isNullOrBlank()) {
                Text(line, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        end()
    }
}

/** A cover in the row of albums. */
@Composable
private fun AlbumCard(album: AlbumItem, language: String, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    Column(
        Modifier
            .width(135.dp)
            .clip(DreaminShapes.large)
            .combinedClickable(onLongClickLabel = "More options", onLongClick = { haptic.longPress(); menu.openAlbum(album) }, onClick = onClick)
    ) {
        Cover(album.displayArtworkUrl, 135.dp, DreaminShapes.large, pixels = 300)
        Row(Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    shortTitle(album), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(language, album.year, songCount(album)).filter { it.isNotBlank() }.joinToString(", "),
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            MoreOptionsButton(onClick = { menu.openAlbum(album) }, size = 28.dp, iconSize = 18.dp)
        }
    }
}

@Composable
private fun Cover(url: String, size: Dp, shape: Shape, pixels: Int) {
    val colors = LocalDreaminColors.current
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(url).size(coil.size.Size(pixels, pixels)).crossfade(true).build(),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(shape).background(colors.surfaceHighest).border(1.dp, Color.White.copy(alpha = 0.10f), shape)
    )
}

@Composable
private fun DidYouMean(other: String, onApply: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalDreaminColors.current
    Row(
        modifier.clip(DreaminShapes.medium).clickable { onApply(other) }.heightIn(min = 44.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
        Text("Did you mean $other?", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = colors.primary)
    }
}

/** What there is to say when there is nothing to show. */
@Composable
private fun Message(text: String, onRetry: (() -> Unit)?, more: @Composable () -> Unit = {}) {
    val colors = LocalDreaminColors.current
    Column(
        Modifier.fillMaxWidth().padding(top = 96.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        if (onRetry != null) {
            Surface(onClick = onRetry, shape = CircleShape, color = colors.primary.copy(alpha = 0.15f), contentColor = colors.primary) {
                Row(Modifier.height(44.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Retry", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        more()
    }
}

private fun AlbumDetail.toItem() = AlbumItem(id, title, artworkUrl, year, songCount, artist, language)

private val IN_BRACKETS = Regex("""\s*[(\[].*$""")

/** "96" for "96 (Original Motion Picture Soundtrack)". */
internal fun plainName(title: String): String = title.replace(IN_BRACKETS, "").ifBlank { title }

private val SOUNDTRACK = Regex("""(?i)\s*[(\[]original (motion picture )?soundtrack[)\]]""")

/** Without the words that nearly every film has. "(Original Background Score)" stays, for that is another album. */
private fun shortTitle(album: AlbumItem) = album.title.replace(SOUNDTRACK, "").ifBlank { album.title }

private fun songCount(album: AlbumItem) = when (album.songCount) {
    0 -> ""
    1 -> "1 song"
    else -> "${album.songCount} songs"
}

/** The catalog names nobody or "Various Artists" for some films. */
private fun knownArtist(album: AlbumItem) =
    album.artist.split(", ").filterNot { it.equals("Various Artists", ignoreCase = true) || it == "Original Soundtrack" }.joinToString(", ")

private val FILM_LANGUAGES = setOf("tamil", "telugu", "malayalam", "kannada", "hindi", "bengali", "marathi", "odia", "bhojpuri", "gujarati")

/** "Movie, Govind Vasantha, 2018". The year comes with the songs, so it stands last and moves nothing. */
internal fun movieLine(album: AlbumItem, year: String): String {
    val kind = if (album.language in FILM_LANGUAGES) "Movie" else "Album"
    return listOf(kind, knownArtist(album), year).filter { it.isNotBlank() }.joinToString(", ")
}
