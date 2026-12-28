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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.data.local.Playlist
import com.shyan.dreamin.data.queue.QueueSections
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics

private const val MOST_ON_HOME = 6
private val WIDE_HEIGHT = 84.dp
private val PLAY_SIZE = 44.dp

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
    modifier: Modifier = Modifier
) {
    val rows = remember(playlists) { playlistRows(playlists) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WidePlaylist(playlist: Playlist, onOpen: () -> Unit, onPlay: () -> Unit) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.98f else 1f, DreaminMotion.standard(), label = "wide_playlist_scale")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(WIDE_HEIGHT)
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
                    menu.openPlaylist(playlist)
                },
                onClick = onOpen
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PlaylistCover(playlist, WIDE_HEIGHT)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                playlist.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                QueueSections.songCountLabel(playlist.songCount),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1
            )
        }
        if (playlist.songCount > 0) {
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = { haptic.confirm(); onPlay() },
                modifier = Modifier.size(PLAY_SIZE),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.onSurface, contentColor = colors.background)
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Play ${playlist.name}", modifier = Modifier.size(28.dp))
            }
        }
        MoreOptionsButton(onClick = { menu.openPlaylist(playlist) }, modifier = Modifier.fillMaxHeight(), size = 44.dp)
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
