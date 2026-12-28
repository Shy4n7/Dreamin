@file:OptIn(ExperimentalFoundationApi::class)

package com.shyan.dreamin.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.SongFinder
import com.shyan.dreamin.ui.theme.LocalDreaminColors

/** The ways to sort favourites and downloads. The lists come with the newest song first. */
enum class SongSort(val label: String, internal val icon: ImageVector) {
    Newest("Newest first", Icons.Outlined.Schedule),
    Title("Title", Icons.Outlined.SortByAlpha),
    Artist("Artist", Icons.Outlined.Person),
    Size("Largest first", Icons.Outlined.DataUsage);

    internal fun sort(songs: List<Song>, sizes: Map<String, Long>): List<Song> = when (this) {
        Newest -> songs
        Title -> sortByPrecomputedKey(songs, true) { it.displayTitle.lowercase() }
        Artist -> sortByPrecomputedKey(songs, true) { it.artist.lowercase() }
        Size -> songs.sortedByDescending { sizes[it.id] ?: 0L }
    }
}

/** What the bar at the bottom does while songs are selected, in place of its usual buttons. */
class BottomAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * All songs of one part of the Library, with a search and a sort. Shuffle and Play take the songs the
 * search leaves, in the order they are shown. With [onRemove] several can be selected and removed, and
 * with [sizes] each says how large it is. [empty] stands in for the list while there are no songs.
 */
@Composable
internal fun SongsPage(
    title: String,
    searchHint: String,
    line: String,
    songs: List<Song>,
    currentSong: Song?,
    playColor: Color,
    litHeader: LitHeader,
    isShown: Boolean,
    isOnTop: Boolean,
    bottomPadding: Dp,
    sort: SongSort,
    sorts: List<SongSort>,
    onSort: (SongSort) -> Unit,
    onBack: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onPlay: (List<Song>, Boolean) -> Unit,
    onAddToQueue: (Song) -> Unit,
    sizes: Map<String, Long>? = null,
    onRemove: ((List<Song>) -> Unit)? = null,
    onBottomAction: (BottomAction?) -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    empty: @Composable () -> Unit
) {
    val colors = LocalDreaminColors.current
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    val sorted = remember(songs, sort, if (sort == SongSort.Size) sizes else null) { sort.sort(songs, sizes.orEmpty()) }
    val finder = remember(sorted) { SongFinder(sorted) }
    val found = remember(finder, query) { finder.find(query) }
    val isSearching = query.isNotBlank()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var isSelecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val chosen = remember(sorted, selected) { if (selected.isEmpty()) emptyList() else sorted.filter { it.id in selected } }
    val stopSelecting = {
        isSelecting = false
        selected = emptySet()
    }

    LitHeaderPage(litHeader, isShown, isScrolling = { listState.isScrollInProgress }) { listState.headerFold() }
    BackHandler(enabled = isOnTop && (isSelecting || query.isNotEmpty())) {
        focus.clearFocus()
        if (isSelecting) stopSelecting() else query = ""
    }
    // The keyboard covers the lower half of the songs, so it leaves when the list is moved or covered.
    LaunchedEffect(isDragged, isOnTop) { if (isDragged || !isOnTop) focus.clearFocus() }
    // The list would stay with the row it showed first, somewhere in the middle of what was found.
    LaunchedEffect(query, sort) { if (listState.firstVisibleItemIndex > SEARCH_ITEM) listState.scrollToItem(SEARCH_ITEM) }

    if (onRemove != null) {
        val remove by rememberUpdatedState {
            onRemove(chosen)
            stopSelecting()
            query = ""
            focus.clearFocus()
        }
        val count = if (isOnTop) chosen.size else 0
        LaunchedEffect(count) { onBottomAction(if (count == 0) null else BottomAction("Remove $count from this phone", Icons.Outlined.Delete) { remove() }) }
        DisposableEffect(Unit) { onDispose { onBottomAction(null) } }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = PAGE_PADDING)
    ) {
        item(key = "header", contentType = "Header") {
            if (isSelecting) {
                val isAll = found.isNotEmpty() && found.all { it.id in selected }
                SelectionHeader(
                    count = chosen.size,
                    line = sizes?.let { all -> fileSize(chosen.sumOf { all[it.id] ?: 0L }) }.orEmpty(),
                    isAll = isAll,
                    accent = colors.primary,
                    onSelectAll = { selected = if (isAll) emptySet() else selected + found.map { it.id } },
                    onStop = stopSelecting
                )
            } else {
                PageHeader(title, if (isSearching) "Found ${found.size} of ${songCount(songs.size)}" else line, onBack) {
                    if (songs.isNotEmpty() && onRemove != null) HeaderAction(Icons.Outlined.Checklist, "Select songs") { isSelecting = true }
                    actions()
                }
            }
        }
        if (songs.isEmpty()) {
            item(key = "empty", contentType = "Hint") { empty() }
        } else {
            stickyHeader(key = "search", contentType = "Search") {
                SongSearchRow(
                    query = query,
                    onQueryChange = { query = it },
                    hint = searchHint,
                    playColor = playColor,
                    canPlay = found.isNotEmpty(),
                    onPlay = { isShuffled -> onPlay(found, isShuffled) },
                    modifier = Modifier
                        .coversRowsWhen(playColor) { listState.firstVisibleItemIndex >= SEARCH_ITEM }
                        .padding(top = 8.dp, bottom = 10.dp),
                    trailing = { SortButton(sorts.map { SortChoice(it.label, it.icon, it == sort) { onSort(it) } }, colors.primary) }
                )
            }
            if (found.isEmpty()) {
                item(key = "nothing_found", contentType = "Hint") { Hint(Icons.Outlined.Search, "No song found", "Try another word from the title or the artist") }
            }
        }
        if (isSelecting) {
            items(found, key = { "song_${it.id}" }, contentType = { "SelectSongRow" }) { song ->
                val isSelected = song.id in selected
                Box(Modifier.padding(bottom = 8.dp)) {
                    SelectSongRow(song, isSelected, playColor, sizes?.get(song.id)?.let(::fileSize)) { selected = if (isSelected) selected - song.id else selected + song.id }
                }
            }
        } else {
            songRows(found, currentSong, { song -> focus.clearFocus(); onSongClick(song, sorted) }, onAddToQueue, sizes)
        }
        item(key = "bottom", contentType = "Spacer") { Spacer(modifier = Modifier.height(bottomPadding + 16.dp)) }
    }
}

/** Where the search is in the list, right below the header. */
private const val SEARCH_ITEM = 1

internal fun LazyListScope.songRows(
    songs: List<Song>,
    currentSong: Song?,
    onSongClick: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    sizes: Map<String, Long>? = null
) = items(songs, key = { "song_${it.id}" }, contentType = { "SongRow" }) { song ->
    Box(Modifier.padding(bottom = 8.dp)) {
        SongRow(
            song = song,
            isPlaying = currentSong?.id == song.id,
            onClick = { onSongClick(song) },
            onAddToQueue = { onAddToQueue(song) },
            size = sizes?.let { all -> all[song.id]?.let(::fileSize).orEmpty() }
        )
    }
}

/** A button at the right end of a page's name. */
@Composable
internal fun HeaderAction(icon: ImageVector, label: String, tint: Color = LocalDreaminColors.current.onSurface, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** Takes the place of the page's name while songs are selected, and is as high. */
@Composable
private fun SelectionHeader(count: Int, line: String, isAll: Boolean, accent: Color, onSelectAll: () -> Unit, onStop: () -> Unit) {
    val colors = LocalDreaminColors.current
    Row(Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = HEADER_HEIGHT), verticalAlignment = Alignment.Top) {
        IconButton(onClick = onStop, modifier = Modifier.offset(x = (-8).dp).size(44.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Stop selecting", tint = colors.onSurface, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f).heightIn(min = 44.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            Text(if (count == 0) "Select songs" else "$count selected", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface)
            if (count > 0 && line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        TextButton(onClick = onSelectAll, modifier = Modifier.heightIn(min = 44.dp)) {
            Text(if (isAll) "Deselect" else "Select all", color = accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
