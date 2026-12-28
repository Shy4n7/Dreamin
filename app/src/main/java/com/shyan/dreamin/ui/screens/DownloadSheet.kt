@file:OptIn(ExperimentalMaterial3Api::class)

package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.local.Playlist
import com.shyan.dreamin.data.model.DownloadOffer
import com.shyan.dreamin.data.model.DownloadPlan
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors

/** Asks which part of a playlist to download, and says what it takes before anything starts. */
@Composable
internal fun DownloadPlaylistSheet(
    playlists: List<Playlist>,
    playlistArtworks: Map<Long, List<String>>,
    playColor: Color,
    load: suspend (Long) -> DownloadOffer,
    onDownload: (songs: List<Song>, onlyOnWifi: Boolean) -> Unit,
    onClosed: () -> Unit
) {
    val colors = LocalDreaminColors.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val run = rememberSheetRunner(sheetState, onClosed)
    ModalBottomSheet(
        onDismissRequest = onClosed,
        sheetState = sheetState,
        containerColor = colors.surfaceHighest,
        contentColor = colors.onSurface,
        shape = DreaminShapes.sheet
    ) {
        DownloadPlaylistChoice(playlists, playlistArtworks, playColor, load) { songs, onlyOnWifi -> run { onDownload(songs, onlyOnWifi) } }
    }
}

@Composable
internal fun DownloadPlaylistChoice(
    playlists: List<Playlist>,
    playlistArtworks: Map<Long, List<String>>,
    playColor: Color,
    load: suspend (Long) -> DownloadOffer,
    onDownload: (songs: List<Song>, onlyOnWifi: Boolean) -> Unit
) {
    val colors = LocalDreaminColors.current
    var playlist by remember { mutableStateOf(playlists.first()) }
    var wantsAll by remember { mutableStateOf(false) }
    val offer by produceState<Pair<Long, DownloadOffer>?>(null, playlist.id) { value = playlist.id to load(playlist.id) }
    // While another playlist is being read, nothing of the one before can be downloaded by mistake.
    val shown = offer?.takeIf { it.first == playlist.id }?.second
    val chosen = shown?.let { if (wantsAll || it.mostPlayed.isEmpty()) it.songs else it.mostPlayed }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Download a playlist", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color.White)
        if (playlists.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                playlists.forEach { SourceChip(it.name, it.id == playlist.id, playColor) { playlist = it } }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            PlaylistCoverArt(artworkUrls = playlistArtworks[playlist.id].orEmpty(), coverUrl = playlist.coverUrl, size = 60.dp, shape = DreaminShapes.medium)
            Column(Modifier.padding(start = 14.dp)) {
                Text(playlist.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(songCount(playlist.songCount), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        if (shown == null || shown.mostPlayed.isNotEmpty() || playlist.songCount > DownloadOffer.MOST_PLAYED) {
            val count = shown?.mostPlayed?.size?.takeIf { it > 0 } ?: DownloadOffer.MOST_PLAYED
            AmountRow(if (shown?.hasPlays == false) "The first $count" else "The $count you play most", shown?.bytes(count), !wantsAll, playColor) { wantsAll = false }
        }
        AmountRow("All ${songCount(shown?.songs?.size ?: playlist.songCount)}", shown?.let { it.bytes(it.songs.size) }, wantsAll || shown?.mostPlayed?.isEmpty() == true, playColor) { wantsAll = true }

        val fits = shown == null || chosen == null || shown.fits(chosen.size)
        Text(shown?.let { connectionLine(it, chosen?.size ?: 0) }.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = if (fits) colors.onSurfaceVariant else colors.error)

        val isReady = !chosen.isNullOrEmpty() && fits
        val isOnWifi = shown?.connection == DownloadOffer.Connection.Wifi
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!isOnWifi) SheetButton("Wait for Wi-Fi", colors.surfaceContainer, isReady, Modifier.weight(1f)) { chosen?.let { onDownload(it, true) } }
            // What starts on Wi-Fi stays on Wi-Fi, also when the person leaves the house halfway.
            SheetButton(if (shown?.connection == DownloadOffer.Connection.Offline) "Once I'm online" else "Download now", playColor, isReady, Modifier.weight(1f)) { chosen?.let { onDownload(it, isOnWifi) } }
        }
    }
}

private fun connectionLine(offer: DownloadOffer, count: Int): String {
    val free = "This phone has ${roughSize(offer.freeBytes)} free."
    if (!offer.fits(count)) return "Not enough room. $free Songs are also saved to your Music folder, so this takes ${roughSize(offer.bytes(count) * 2)}."
    return when (offer.connection) {
        DownloadOffer.Connection.Mobile -> "You're on mobile data. $free"
        DownloadOffer.Connection.Wifi -> "You're on Wi-Fi. $free"
        DownloadOffer.Connection.Offline -> "You're offline. $free"
    }
}

/** For amounts that are only estimated, such as 480 MB, 3 GB or 38 GB. */
internal fun roughSize(bytes: Long): String {
    val mb = bytes / 1_000_000
    return when {
        mb >= 10_000 -> "${mb / 1000} GB"
        mb >= 1000 -> fileSize(bytes)
        mb >= 100 -> "${(mb + 5) / 10 * 10} MB"
        else -> "$mb MB"
    }
}

@Composable
private fun AmountRow(label: String, bytes: Long?, isChosen: Boolean, accent: Color, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Surface(
        onClick = onClick,
        shape = DreaminShapes.large,
        color = if (isChosen) accent.copy(alpha = 0.34f) else colors.surfaceContainer,
        border = if (isChosen) BorderStroke(1.5.dp, accent.readableOnDark()) else null,
        modifier = Modifier.fillMaxWidth().semantics { selected = isChosen; role = Role.RadioButton }
    ) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface, modifier = Modifier.weight(1f))
            Text(if (bytes == null) "" else "about ${roughSize(bytes)}", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun SheetButton(label: String, color: Color, isEnabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = isEnabled, shape = CircleShape, color = color, modifier = modifier.alpha(if (isEnabled) 1f else 0.45f)) {
        Box(Modifier.heightIn(min = 50.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = readableOn(color), textAlign = TextAlign.Center)
        }
    }
}

/** What a long list of downloads is doing, for as long as there is one. */
@Composable
internal fun DownloadPlanCard(plan: DownloadPlan, isDownloading: Boolean, accent: Color, onUseAnyConnection: () -> Unit, onCancel: () -> Unit) {
    val colors = LocalDreaminColors.current
    val left = songCount(plan.songs.size)
    val icon: ImageVector = if (isDownloading || !plan.onlyOnWifi) Icons.Outlined.Download else Icons.Outlined.Wifi
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(DreaminShapes.large).background(colors.surfaceHighest.copy(alpha = 0.35f)).padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(DreaminShapes.medium).background(colors.surfaceHighest.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(
                    when {
                        isDownloading -> "Downloading"
                        plan.onlyOnWifi -> if (plan.songs.size == 1) "1 song waits for Wi-Fi" else "$left wait for Wi-Fi"
                        else -> if (plan.songs.size == 1) "1 song waits for a connection" else "$left wait for a connection"
                    },
                    color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium
                )
                Text(
                    if (plan.done > 0 || isDownloading) "${plan.done} of ${plan.total} done" else "They start by themselves, also when Dreamin is closed",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (isDownloading) {
            LinearProgressIndicator(
                progress = { plan.done / plan.total.coerceAtLeast(1).toFloat() },
                color = accent.readableOnDark(), trackColor = colors.surfaceHighest, drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (plan.onlyOnWifi && !isDownloading) HintButton(Icons.Outlined.Download, "Download now", accent, onUseAnyConnection)
            HintButton(null, if (isDownloading) "Stop" else "Cancel", colors.surfaceHighest, onCancel)
        }
    }
}

/** A round button inside a card of the Library. */
@Composable
internal fun HintButton(icon: ImageVector?, label: String, color: Color, onClick: () -> Unit) {
    val tint = readableOn(color)
    Surface(onClick = onClick, shape = CircleShape, color = color) {
        Row(Modifier.heightIn(min = 44.dp).padding(start = if (icon == null) 18.dp else 14.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
        }
    }
}
