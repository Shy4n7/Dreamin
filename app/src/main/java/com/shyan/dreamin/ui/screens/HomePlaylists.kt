package com.shyan.dreamin.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.data.local.Playlist
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.queue.QueueSections
import com.shyan.dreamin.ui.components.NowPlayingIndicator
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics

private const val MOST_ON_HOME = 6
private val WIDE_HEIGHT = 84.dp
private val PLAY_SIZE = 44.dp
/** On a wide screen the squares would push everything else off the page. */
private val WIDEST_SQUARES = 480.dp

/** The rows of Home's playlists. With an odd number the first one gets a row of its own, so no row has a hole. */
internal fun <T> playlistRows(playlists: List<T>): List<List<T>> {
    val shown = playlists.take(MOST_ON_HOME)
    val alone = shown.size % 2
    return shown.take(alone).map { listOf(it) } + shown.drop(alone).chunked(2)
}

@Composable
internal fun HomePlaylists(
    playlists: List<Playlist>,
    onOpen: (Long) -> Unit,
    onPlay: (Long) -> Unit,
    modifier: Modifier = Modifier,
    topSongs: List<Song> = emptyList(),
    currentSongId: String? = null,
    onSongClick: (Song) -> Unit = {}
) {
    val isJoined = topSongs.isNotEmpty()
    val rows = remember(playlists, isJoined) { playlistRows(playlists.take(MOST_ON_HOME).drop(if (isJoined) 1 else 0)) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isJoined) {
            val first = playlists.first()
            Row(Modifier.widthIn(max = WIDEST_SQUARES), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigPlaylist(first, { onOpen(first.id) }, { onPlay(first.id) }, Modifier.weight(1f).aspectRatio(1f))
                Column(Modifier.weight(1f).aspectRatio(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    topSongs.chunked(2).forEach { pair ->
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { song -> TopSongCover(song, song.id == currentSongId, Modifier.weight(1f).fillMaxHeight()) { onSongClick(song) } }
                        }
                    }
                }
            }
        }
        rows.forEach { row ->
            if (row.size == 1) {
                WidePlaylist(row.single(), { onOpen(row.single().id) }, { onPlay(row.single().id) })
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { SpotifyPlaylistPill(it, onClick = { onOpen(it.id) }, modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun WidePlaylist(playlist: Playlist, onOpen: () -> Unit, onPlay: () -> Unit) {
    val menu = LocalItemMenu.current
    WideCard(
        title = playlist.name,
        lines = listOf(QueueSections.songCountLabel(playlist.songCount)),
        onClick = onOpen,
        onLongClick = { menu.openPlaylist(playlist) },
        onPlay = onPlay.takeIf { playlist.songCount > 0 },
        cover = { PlaylistCover(playlist, it) }
    ) { MoreOptionsButton(onClick = { menu.openPlaylist(playlist) }, modifier = Modifier.fillMaxHeight(), size = 44.dp) }
}

/** A card as wide as the page: a cover, a name with a line or two, and a white play button. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WideCard(
    title: String,
    lines: List<String>,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlay: (() -> Unit)?,
    cover: @Composable (Dp) -> Unit,
    more: @Composable () -> Unit
) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.98f else 1f, DreaminMotion.standard(), label = "wide_card_scale")
    val height = WIDE_HEIGHT * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(DreaminShapes.medium)
            .background(colors.surfaceContainer)
            .border(0.6.dp, colors.outlineVariant, DreaminShapes.medium)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = colors.primary),
                onLongClickLabel = "More options",
                onLongClick = {
                    haptic.longPress()
                    onLongClick()
                },
                onClick = onClick
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        cover(height)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            lines.forEach {
                Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onPlay != null) {
            Spacer(Modifier.width(8.dp))
            WhitePlayButton("Play $title", onPlay)
        }
        more()
    }
}

@Composable
private fun WhitePlayButton(label: String, onPlay: () -> Unit) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    FilledIconButton(
        onClick = { haptic.confirm(); onPlay() },
        modifier = Modifier.size(PLAY_SIZE),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.onSurface, contentColor = colors.background)
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = label, modifier = Modifier.size(28.dp))
    }
}

/** The first playlist as a large square, with its name on the cover. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BigPlaylist(playlist: Playlist, onOpen: () -> Unit, onPlay: () -> Unit, modifier: Modifier) {
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    BoxWithConstraints(
        modifier
            .clip(DreaminShapes.large)
            .background(LocalDreaminColors.current.surfaceContainer)
            .border(0.6.dp, LocalDreaminColors.current.outlineVariant, DreaminShapes.large)
            .combinedClickable(
                onLongClickLabel = "More options",
                onLongClick = { haptic.longPress(); menu.openPlaylist(playlist) },
                onClick = onOpen
            )
    ) {
        PlaylistCover(playlist, maxWidth)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f))))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                Text(playlist.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(QueueSections.songCountLabel(playlist.songCount), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.75f), maxLines = 1)
            }
            if (playlist.songCount > 0) WhitePlayButton("Play ${playlist.name}", onPlay)
        }
    }
}

/** One of the songs heard most. The cover stands alone, so its name is only read out and in the menu. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TopSongCover(song: Song, isPlaying: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    Box(
        modifier
            .clip(DreaminShapes.medium)
            .background(colors.surfaceHighest)
            .border(if (isPlaying) 1.5.dp else 0.6.dp, if (isPlaying) colors.primary else colors.outlineVariant, DreaminShapes.medium)
            .combinedClickable(
                onLongClickLabel = "More options",
                onLongClick = { haptic.longPress(); menu.openSong(song) },
                onClickLabel = "Play",
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(song.displayArtworkUrl).size(300).crossfade(150).build(),
            contentDescription = "${song.displayTitle} by ${song.artist}, one of your top songs",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        if (isPlaying) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
            NowPlayingIndicator(width = 22.dp, height = 20.dp)
        }
    }
}

/** The top songs on their own, when they don't stand next to a playlist. */
@Composable
internal fun TopSongsRow(songs: List<Song>, currentSongId: String?, onSongClick: (Song) -> Unit) {
    Row(Modifier.widthIn(max = WIDEST_SQUARES).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        songs.forEach { song -> TopSongCover(song, song.id == currentSongId, Modifier.weight(1f).aspectRatio(1f)) { onSongClick(song) } }
    }
}

/** One of the songs heard last: a plain line, unlike the cards around it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LastPlayedRow(song: Song, isPlaying: Boolean, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(DreaminShapes.medium)
            .combinedClickable(onLongClickLabel = "More options", onLongClick = { haptic.longPress(); menu.openSong(song) }, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(song.displayArtworkUrl).size(160).crossfade(false).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp).clip(DreaminShapes.medium).background(colors.surfaceHighest)
        )
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 8.dp)) {
            Text(
                song.displayTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                color = if (isPlaying) colors.primary else colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(song.artist, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (isPlaying) NowPlayingIndicator()
        MoreOptionsButton(onClick = { menu.openSong(song) }, size = 44.dp)
    }
}

/** A square cover, or the playlist sign when there is none. The row it stands in rounds its corners. */
@Composable
internal fun PlaylistCover(playlist: Playlist, size: Dp) {
    val colors = LocalDreaminColors.current
    if (playlist.coverUrl.isNullOrBlank()) {
        Box(
            Modifier.size(size).background(Brush.linearGradient(listOf(colors.primary.copy(alpha = 0.6f), colors.secondary.copy(alpha = 0.4f)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.AutoMirrored.Outlined.QueueMusic, contentDescription = null, tint = colors.onSurface.copy(alpha = 0.85f), modifier = Modifier.size(size * 0.42f))
        }
    } else {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(playlist.coverUrl).size(300).crossfade(150).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size)
        )
    }
}
