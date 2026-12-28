package com.shyan.dreamin.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.model.OwnSongs
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.SongFinder
import com.shyan.dreamin.data.model.nameKey
import com.shyan.dreamin.ui.theme.LocalDreaminColors

/** Songs the person already has, each with a heart, to fill the favourites quickly. */
@Composable
internal fun PickSongsPage(
    favourites: List<Song>,
    load: suspend () -> OwnSongs,
    playColor: Color,
    litHeader: LitHeader,
    isShown: Boolean,
    isOnTop: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onToggle: (Song) -> Unit
) {
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    var own by remember { mutableStateOf<OwnSongs?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableIntStateOf(0) }
    val before = rememberSaveable { favourites.size }
    val accent = remember(playColor) { playColor.readableOnDark() }
    val isDragged by listState.interactionSource.collectIsDraggedAsState()

    // Read once, so that no song changes its place while the person taps the hearts.
    LaunchedEffect(Unit) { own = load() }
    LaunchedEffect(isDragged, isOnTop) { if (isDragged || !isOnTop) focus.clearFocus() }
    LaunchedEffect(query, source) { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) }
    LitHeaderPage(litHeader, isShown, isScrolling = { listState.isScrollInProgress }) { listState.headerFold() }
    BackHandler(enabled = isOnTop) {
        focus.clearFocus()
        if (query.isNotEmpty()) query = "" else onBack()
    }

    val sources = remember(own) { own?.sources().orEmpty() }
    val finder = remember(own) { SongFinder(own?.all.orEmpty()) }
    val songs = remember(sources, source, finder, query) { if (query.isBlank()) sources.getOrNull(source)?.second.orEmpty() else finder.find(query) }
    val favouriteIds = remember(favourites) { favourites.mapTo(HashSet()) { it.id } }
    val favouriteNames = remember(favourites) { favourites.filter { it.title.isNotBlank() }.mapTo(HashSet()) { it.nameKey() } }
    val picked = favourites.size - before

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = PAGE_PADDING)) {
        item(key = "header", contentType = "Header") {
            PageHeader("PICK FAVOURITES", if (picked > 0) "$picked picked" else "Tap a song to add it", onBack)
        }
        if (own != null && sources.isEmpty()) {
            item(key = "empty", contentType = "Hint") { Hint(Icons.Outlined.FavoriteBorder, "Nothing to pick from yet", "Songs you play or put into a playlist show up here") }
        } else {
            item(key = "search", contentType = "Search") {
                SearchField(query, { query = it }, "Search your songs", Modifier.padding(top = 8.dp, bottom = 10.dp))
            }
            if (query.isBlank()) {
                item(key = "sources", contentType = "Sources") {
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        sources.forEachIndexed { index, (name, _) -> SourceChip(name, index == source, playColor) { source = index } }
                    }
                }
            } else if (songs.isEmpty()) {
                item(key = "nothing_found", contentType = "Hint") { Hint(Icons.Outlined.Search, "No song found", "Only songs you have played or saved are searched here") }
            }
        }
        items(songs, key = { "pick_${it.id}" }, contentType = { "PickSongRow" }) { song ->
            Box(Modifier.padding(bottom = 8.dp)) {
                PickSongRow(song, song.id in favouriteIds || song.nameKey() in favouriteNames, accent) { onToggle(song) }
            }
        }
        item(key = "bottom", contentType = "Spacer") { Spacer(Modifier.height(bottomPadding + 16.dp)) }
    }
}

private fun OwnSongs.sources(): List<Pair<String, List<Song>>> =
    (listOf("Most played" to mostPlayed) + playlists + listOf("Recently played" to recentlyPlayed, "Downloads" to downloads)).filter { it.second.isNotEmpty() }

/** One of several lists to choose from. */
@Composable
internal fun SourceChip(name: String, isChosen: Boolean, accent: Color, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (isChosen) accent else colors.surfaceContainer.copy(alpha = 0.6f),
        border = if (isChosen) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = Modifier.semantics { selected = isChosen; role = Role.Tab }
    ) {
        Box(Modifier.heightIn(min = 44.dp).widthIn(max = 220.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(
                name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = if (isChosen) readableOn(accent) else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
