@file:OptIn(ExperimentalMaterial3Api::class)

package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.data.local.Playlist
import com.shyan.dreamin.data.local.PlaylistPicks
import com.shyan.dreamin.data.model.AlbumItem
import com.shyan.dreamin.data.model.PlayerUiState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.SongSource
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import com.shyan.dreamin.viewmodel.UiMessage
import com.shyan.dreamin.viewmodel.songsLabel
import kotlinx.coroutines.launch

internal sealed interface ItemMenuTarget {
    class SongOptions(val song: Song, val extras: List<SongMenuAction>, val canSwipe: Boolean) : ItemMenuTarget
    class AlbumOptions(val album: AlbumItem) : ItemMenuTarget
    class PlaylistOptions(val playlist: Playlist) : ItemMenuTarget
    class PickPlaylist(val title: String, val source: SongSource) : ItemMenuTarget
    class NewPlaylist(val source: SongSource) : ItemMenuTarget
    class RenamePlaylist(val playlist: Playlist) : ItemMenuTarget
    class DeletePlaylist(val playlist: Playlist) : ItemMenuTarget
}

/**
 * The one menu behind every row and card in the app. The three dots and a long press open it, and
 * [ItemMenuHost] draws it above whatever screen is showing, so all sections offer the same options.
 */
@Stable
class ItemMenu(internal val loadPicks: suspend (songId: String?) -> PlaylistPicks = { PlaylistPicks() }) {
    internal var target by mutableStateOf<ItemMenuTarget?>(null)
        private set

    /**
     * [extras] are options that only make sense where the row is, such as removing it from a playlist.
     * [canSwipe] is for a row that a swipe to the right adds to the queue.
     */
    fun openSong(song: Song, extras: List<SongMenuAction> = emptyList(), canSwipe: Boolean = false) =
        show(ItemMenuTarget.SongOptions(song, extras, canSwipe))

    fun openAlbum(album: AlbumItem) = show(ItemMenuTarget.AlbumOptions(album))

    fun openPlaylist(playlist: Playlist) = show(ItemMenuTarget.PlaylistOptions(playlist))

    fun addToPlaylist(song: Song) = addToPlaylist(song.displayTitle, SongSource.One(song))

    fun addToPlaylist(title: String, source: SongSource) = show(ItemMenuTarget.PickPlaylist(title, source))

    internal fun show(next: ItemMenuTarget) {
        target = next
    }

    /** Closes [closing] only if it is still the one showing: an option may have opened the next step. */
    internal fun close(closing: ItemMenuTarget) {
        if (target === closing) target = null
    }
}

val LocalItemMenu = staticCompositionLocalOf { ItemMenu() }

@Composable
fun MoreOptionsButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    contentDescription: String = "More options"
) {
    IconButton(onClick = onClick, modifier = modifier.size(size)) {
        Icon(
            imageVector = Icons.Filled.MoreVert,
            contentDescription = contentDescription,
            tint = LocalDreaminColors.current.onSurfaceVariant,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun ItemMenuHost(
    menu: ItemMenu,
    state: PlayerUiState,
    vm: MusicPlayerViewModel,
    onOpenNowPlaying: () -> Unit,
    onCloseNowPlaying: () -> Unit
) {
    val target = menu.target ?: return
    val close = { menu.close(target) }
    key(target) {
        when (target) {
            is ItemMenuTarget.SongOptions -> SongOptionsSheet(target.song, target.extras, target.canSwipe, menu, state, vm, onCloseNowPlaying, close)
            is ItemMenuTarget.AlbumOptions -> AlbumOptionsSheet(target.album, menu, vm, onOpenNowPlaying, close)
            is ItemMenuTarget.PlaylistOptions -> PlaylistOptionsSheet(target.playlist, menu, vm, onOpenNowPlaying, close)
            is ItemMenuTarget.PickPlaylist -> {
                val source = target.source
                PlaylistPickerSheet(
                    title = target.title,
                    songId = (source as? SongSource.One)?.song?.id,
                    playlists = state.playlists.filterNot { it.id == (source as? SongSource.OfPlaylist)?.playlistId },
                    onDismiss = close,
                    onSelect = { vm.addToPlaylist(it, source) },
                    onNewPlaylist = { menu.show(ItemMenuTarget.NewPlaylist(source)) }
                )
            }
            is ItemMenuTarget.NewPlaylist -> CreatePlaylistDialog(
                onDismiss = close,
                onCreate = { name, coverUri ->
                    vm.createPlaylistWith(name, coverUri, target.source)
                    close()
                }
            )
            is ItemMenuTarget.RenamePlaylist -> RenamePlaylistDialog(
                currentName = target.playlist.name,
                onDismiss = close,
                onRename = { name ->
                    vm.renamePlaylist(target.playlist.id, name)
                    close()
                }
            )
            is ItemMenuTarget.DeletePlaylist -> DeletePlaylistDialog(
                name = target.playlist.name,
                onDismiss = close,
                onDelete = {
                    vm.deletePlaylist(target.playlist.id)
                    close()
                }
            )
        }
    }
}

@Composable
private fun SongOptionsSheet(
    song: Song,
    extras: List<SongMenuAction>,
    canSwipe: Boolean,
    menu: ItemMenu,
    state: PlayerUiState,
    vm: MusicPlayerViewModel,
    onCloseNowPlaying: () -> Unit,
    onClosed: () -> Unit
) {
    val isPlayingNow = state.currentSong?.id == song.id
    val isFavorite = vm.isFavorite(state.favorites, song)
    val isDownloaded = state.downloads.contains(song)
    val isDownloading = song.id in state.downloadingSongIds
    val isAlbumOpen = state.selectedAlbum?.songs?.any { it.id == song.id } == true
    val isArtistOpen = state.selectedArtistProfile?.name == song.artist.substringBefore(",").trim()

    OptionsSheet(
        title = song.displayTitle,
        subtitle = song.artist,
        artworkUrl = song.displayArtworkUrl,
        actions = listOfNotNull(
            if (isPlayingNow) null else SongMenuActions.playNext { vm.playNext(song) },
            if (isPlayingNow) null else SongMenuActions.addToQueue { if (canSwipe) vm.addToQueueFromMenu(song) else vm.addToQueue(song) },
            SongMenuActions.favorite(isFavorite) {
                vm.toggleFavoriteFor(song)
                vm.showMessage(UiMessage(if (isFavorite) "Removed from favourites" else "Added to favourites"))
            },
            SongMenuActions.download(isDownloaded, isDownloading) {
                if (isDownloaded) {
                    vm.deleteDownload(song.id)
                    vm.showMessage(UiMessage("Download deleted"))
                } else {
                    vm.download(SongSource.One(song))
                }
            },
            if (isAlbumOpen) null else SongMenuActions.goToAlbum {
                // The artist page lies above the album page, so it has to leave first.
                vm.closeArtistProfile()
                vm.openAlbumForSong(song)
                onCloseNowPlaying()
            },
            if (isArtistOpen || song.artist.isBlank()) null else SongMenuActions.goToArtist {
                vm.openArtistProfile(song.artist)
                onCloseNowPlaying()
            }
        ) + extras,
        onClosed = onClosed
    ) { run ->
        OptionRow(SongMenuActions.addToPlaylist {}) { run { menu.addToPlaylist(song) } }
        QuickPlaylistStrip(
            playlists = state.playlists,
            songId = song.id,
            onSelect = { id -> run { vm.addSongToPlaylist(id, song) } },
            onNewPlaylist = { run { menu.show(ItemMenuTarget.NewPlaylist(SongSource.One(song))) } }
        )
    }
}

@Composable
private fun AlbumOptionsSheet(
    album: AlbumItem,
    menu: ItemMenu,
    vm: MusicPlayerViewModel,
    onOpenNowPlaying: () -> Unit,
    onClosed: () -> Unit
) {
    val source = SongSource.OfAlbum(album)
    OptionsSheet(
        title = album.title,
        subtitle = listOfNotNull(
            album.artist.takeIf { it.isNotBlank() },
            album.songCount.takeIf { it > 0 }?.let(::songsLabel)
        ).joinToString(" • ").ifBlank { "Album" },
        artworkUrl = album.displayArtworkUrl,
        actions = listOfNotNull(
            SongMenuActions.play { vm.play(source, shuffle = false, onStarted = onOpenNowPlaying) },
            SongMenuActions.shuffle { vm.play(source, shuffle = true, onStarted = onOpenNowPlaying) },
            SongMenuActions.addToPlaylist { menu.addToPlaylist(album.title, source) },
            SongMenuActions.addToQueue { vm.addToQueue(source) },
            SongMenuActions.download(isDownloaded = false, isDownloading = false) { vm.download(source) },
            if (album.artist.isBlank()) null else SongMenuActions.goToArtist { vm.openArtistProfile(album.artist) }
        ),
        onClosed = onClosed
    )
}

@Composable
private fun PlaylistOptionsSheet(
    playlist: Playlist,
    menu: ItemMenu,
    vm: MusicPlayerViewModel,
    onOpenNowPlaying: () -> Unit,
    onClosed: () -> Unit
) {
    val source = SongSource.OfPlaylist(playlist.id)
    val songOptions = if (playlist.songCount == 0) emptyList() else listOf(
        SongMenuActions.play { vm.play(source, shuffle = false, onStarted = onOpenNowPlaying) },
        SongMenuActions.shuffle { vm.play(source, shuffle = true, onStarted = onOpenNowPlaying) },
        SongMenuActions.addToQueue { vm.addToQueue(source) },
        SongMenuActions.addToAnotherPlaylist { menu.addToPlaylist(playlist.name, source) },
        SongMenuActions.download(isDownloaded = false, isDownloading = false) { vm.download(source) }
    )
    OptionsSheet(
        title = playlist.name,
        subtitle = songsLabel(playlist.songCount),
        artworkUrl = playlist.coverUrl,
        actions = songOptions +
            SongMenuActions.rename { menu.show(ItemMenuTarget.RenamePlaylist(playlist)) } +
            SongMenuActions.deletePlaylist { menu.show(ItemMenuTarget.DeletePlaylist(playlist)) },
        onClosed = onClosed
    )
}

/** Runs an option once, then slides the sheet away. Taps during the slide do nothing. */
@Composable
internal fun rememberSheetRunner(sheetState: SheetState, onClosed: () -> Unit): (() -> Unit) -> Unit {
    val scope = rememberCoroutineScope()
    val currentOnClosed by rememberUpdatedState(onClosed)
    var isClosing by remember { mutableStateOf(false) }
    return { action ->
        if (!isClosing) {
            isClosing = true
            action()
            scope.launch { sheetState.hide() }.invokeOnCompletion { currentOnClosed() }
        }
    }
}

@Composable
private fun OptionsSheet(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    actions: List<SongMenuAction>,
    onClosed: () -> Unit,
    topContent: @Composable (run: (() -> Unit) -> Unit) -> Unit = {}
) {
    val colors = LocalDreaminColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val run = rememberSheetRunner(sheetState, onClosed)
    val (removals, regular) = actions.partition { it.isRemoval }

    ModalBottomSheet(
        onDismissRequest = onClosed,
        sheetState = sheetState,
        containerColor = colors.surfaceHighest,
        contentColor = colors.onSurface,
        shape = DreaminShapes.sheet,
        modifier = Modifier.border(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.35f), colors.primary.copy(alpha = 0.15f), Color.Transparent)
            ),
            shape = DreaminShapes.sheet
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
            ) {
                SheetArtwork(artworkUrl, size = 52.dp)
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 6.dp))
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                topContent(run)
                regular.forEach { action -> OptionRow(action) { run(action.onClick) } }
                if (removals.isNotEmpty()) {
                    HorizontalDivider(color = colors.outlineVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                    removals.forEach { action -> OptionRow(action) { run(action.onClick) } }
                }
            }
        }
    }
}

@Composable
private fun OptionRow(action: SongMenuAction, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val tint = if (action.isDestructive) colors.error else colors.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !action.isBusy, role = Role.Button, onClick = onClick)
            .height(48.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (action.isBusy) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp).padding(2.dp), color = colors.secondary, strokeWidth = 2.dp)
        } else {
            Icon(action.icon, contentDescription = null, tint = if (action.isDestructive) colors.error else colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
        }
        Text(action.label, color = tint, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The playlists themselves, right in a song's menu: one tap adds it. The one used last comes first. */
@Composable
private fun QuickPlaylistStrip(
    playlists: List<Playlist>,
    songId: String,
    onSelect: (Long) -> Unit,
    onNewPlaylist: () -> Unit
) {
    val colors = LocalDreaminColors.current
    val picks = rememberPlaylistPicks(songId)
    Box(modifier = Modifier.fillMaxWidth().height(52.dp)) {
        // Drawn once the order is known, so no chip moves away under the finger.
        if (picks != null) {
            val sorted = remember(playlists, picks) { picks.sort(playlists) }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "new") {
                    PlaylistChip("New", "New playlist with this song", Icons.Filled.Add, colors.primary, coverUrl = null, onClick = onNewPlaylist)
                }
                items(sorted, key = { it.id }) { playlist ->
                    val hasSong = playlist.id in picks.containing
                    PlaylistChip(
                        label = playlist.name,
                        description = if (hasSong) "Already in ${playlist.name}" else "Add to ${playlist.name}",
                        icon = if (hasSong) Icons.Filled.Check else null,
                        tint = if (hasSong) colors.secondary else colors.onSurface,
                        coverUrl = playlist.coverUrl,
                        onClick = { onSelect(playlist.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistChip(label: String, description: String, icon: ImageVector?, tint: Color, coverUrl: String?, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Row(
        modifier = Modifier
            .height(44.dp)
            .clip(DreaminShapes.medium)
            .background(colors.surfaceBright)
            .border(1.dp, colors.outlineVariant, DreaminShapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when {
            icon != null -> Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            !coverUrl.isNullOrBlank() -> SheetArtwork(coverUrl, size = 26.dp)
        }
        Text(
            label,
            color = tint,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 150.dp)
        )
    }
}

/** Null until the lookup is done, which takes a moment on the first frame of a sheet. */
@Composable
internal fun rememberPlaylistPicks(songId: String?): PlaylistPicks? {
    val menu = LocalItemMenu.current
    val picks by produceState<PlaylistPicks?>(initialValue = null, menu, songId) { value = menu.loadPicks(songId) }
    return picks
}

@Composable
internal fun SheetArtwork(url: String?, size: Dp) {
    val colors = LocalDreaminColors.current
    Box(
        modifier = Modifier.size(size).clip(DreaminShapes.small).background(colors.surfaceBright),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(url)
                    .size(coil.size.Size(160, 160))
                    .crossfade(false)
                    .build(),
                contentDescription = null,
                modifier = Modifier.size(size),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                SongMenuActions.PLAYLIST_ICON,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(size * 0.5f)
            )
        }
    }
}

@Composable
private fun DeletePlaylistDialog(name: String, onDismiss: () -> Unit, onDelete: () -> Unit) {
    val colors = LocalDreaminColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $name?") },
        text = { Text("The playlist can't be brought back. Your downloads and favourites stay.") },
        confirmButton = {
            TextButton(onClick = onDelete) { Text("Delete", color = colors.error, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.onSurfaceVariant) }
        },
        containerColor = colors.surfaceHigh,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurfaceVariant
    )
}
