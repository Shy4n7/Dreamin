package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.shyan.dreamin.data.local.Playlist
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.SpotifySyncAlert
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors

private val NEWS_COVER = 48.dp

/**
 * A card that tells one thing that is new and offers one thing to do about it, in the look of the
 * playlist card on Home. [isFloating] is for a card that lies over the songs, which must not show through.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NewsCard(
    title: String,
    line: String,
    onDismiss: () -> Unit,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    isFloating: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    action: @Composable () -> Unit
) {
    val colors = LocalDreaminColors.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(DreaminShapes.large)
            .background(if (isFloating) colors.surfaceHighest else colors.surfaceHighest.copy(alpha = 0.78f))
            .border(1.dp, Color.White.copy(alpha = 0.09f), DreaminShapes.large)
            .then(if (onClick != null) Modifier.combinedClickable(onLongClickLabel = "More options", onLongClick = onLongClick, onClick = onClick) else Modifier)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        cover()
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        action()
        IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun NewsIcon(icon: ImageVector) {
    val colors = LocalDreaminColors.current
    Box(Modifier.size(NEWS_COVER).clip(DreaminShapes.medium).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
    }
}

/** A linked Spotify playlist has new songs, or can't be opened on Spotify any more. */
@Composable
internal fun SpotifySyncCard(
    alert: SpotifySyncAlert,
    playlist: Playlist?,
    artworkUrls: List<String>,
    isSyncing: Boolean,
    onSync: () -> Unit,
    onUnlink: () -> Unit,
    onDismiss: () -> Unit
) {
    NewsCard(
        title = if (alert.isUnavailable) alert.playlistName else counted(alert.newTrackCount, "new song"),
        line = if (alert.isUnavailable) "No longer public on Spotify" else "In ${alert.playlistName} on Spotify",
        onDismiss = onDismiss,
        modifier = Modifier.padding(vertical = 6.dp),
        cover = {
            if (playlist == null) NewsIcon(if (alert.isUnavailable) Icons.Outlined.LinkOff else Icons.Outlined.MusicNote)
            else PlaylistCoverArt(artworkUrls = artworkUrls, coverUrl = playlist.coverUrl, size = NEWS_COVER, shape = DreaminShapes.medium)
        }
    ) {
        when {
            alert.isUnavailable -> HintButton(null, "Unlink", LocalDreaminColors.current.surfaceContainer, onUnlink)
            isSyncing -> Box(Modifier.size(width = 72.dp, height = 44.dp).semantics { contentDescription = "Adding the songs" }, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            }
            else -> HintButton(null, "Add them", Color.White, onSync)
        }
    }
}

/** A Spotify playlist link is on the clipboard. */
@Composable
internal fun SpotifyLinkCard(onImport: () -> Unit, onDismiss: () -> Unit) {
    NewsCard(
        title = "Spotify link copied",
        line = "Bring the playlist here",
        onDismiss = onDismiss,
        isFloating = true,
        cover = { NewsIcon(Icons.Outlined.Link) }
    ) { HintButton(null, "Import", Color.White, onImport) }
}

/** A YouTube link is on the clipboard. The [song] is there once the link has been looked up. */
@Composable
internal fun YouTubeLinkCard(song: Song?, onPlay: () -> Unit, onDismiss: () -> Unit, onMore: (Song) -> Unit) {
    NewsCard(
        title = song?.displayTitle ?: "YouTube link copied",
        line = if (song != null) "From the link you copied" else "Tap to play it here",
        onDismiss = onDismiss,
        cover = {
            if (song == null) NewsIcon(Icons.Outlined.Link)
            else AsyncImage(
                model = song.displayArtworkUrl, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(NEWS_COVER).clip(DreaminShapes.medium).background(Color.White.copy(alpha = 0.06f))
            )
        },
        onClick = onPlay,
        onLongClick = song?.let { found -> { onMore(found) } }
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = LocalDreaminColors.current.background, modifier = Modifier.size(24.dp))
        }
        if (song != null) MoreOptionsButton(onClick = { onMore(song) }, size = 44.dp)
    }
}

/** The two buttons below the name of an album or an artist. */
@Composable
internal fun PlayAndShuffle(isEnabled: Boolean, onPlay: () -> Unit, onShuffle: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalDreaminColors.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WideButton(Icons.Filled.PlayArrow, "Play", Color.White, colors.background, isEnabled, onPlay, Modifier.weight(1f))
        WideButton(Icons.Filled.Shuffle, "Shuffle", colors.surfaceHighest, colors.onSurface, isEnabled, onShuffle, Modifier.weight(1f))
    }
}

@Composable
internal fun WideButton(icon: ImageVector?, label: String, color: Color, textColor: Color, isEnabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        enabled = isEnabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = color, contentColor = textColor,
            disabledContainerColor = color.copy(alpha = 0.3f), disabledContentColor = textColor.copy(alpha = 0.5f)
        ),
        modifier = modifier.height(48.dp)
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
