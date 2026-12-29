package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import java.util.Locale

/** A file's size the way the phone's settings show it, such as 3.9 MB or 178 MB. */
internal fun fileSize(bytes: Long): String {
    val mb = bytes / 1_000_000.0
    return when {
        mb >= 1000 -> String.format(Locale.getDefault(), "%.1f GB", mb / 1000)
        mb >= 100 -> String.format(Locale.getDefault(), "%.0f MB", mb)
        else -> String.format(Locale.getDefault(), "%.1f MB", mb)
    }
}

/** A song that a tap selects or lets go of. */
@Composable
internal fun SelectSongRow(song: Song, isSelected: Boolean, accent: Color, size: String?, onToggle: () -> Unit) {
    val colors = LocalDreaminColors.current
    ToggleRow(song, isSelected, Role.Checkbox, if (isSelected) accent.copy(alpha = 0.34f) else null, onToggle, leading = {
        Box(
            Modifier
                .padding(end = 12.dp)
                .size(24.dp)
                .clip(CircleShape)
                .then(if (isSelected) Modifier.background(accent) else Modifier.border(1.5.dp, colors.onSurfaceVariant.copy(alpha = 0.6f), CircleShape)),
            contentAlignment = Alignment.Center
        ) {
            if (isSelected) Icon(Icons.Filled.Check, contentDescription = null, tint = readableOn(accent), modifier = Modifier.size(16.dp))
        }
    }) {
        if (size != null) SizeText(size)
    }
}

/** A song that a tap puts into favourites or takes out again. */
@Composable
internal fun PickSongRow(song: Song, isFavourite: Boolean, accent: Color, onToggle: () -> Unit) {
    ToggleRow(song, isFavourite, Role.Switch, null, onToggle, leading = {}) {
        Icon(
            if (isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = "Favourite",
            tint = if (isFavourite) accent else LocalDreaminColors.current.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp).size(26.dp)
        )
    }
}

@Composable
internal fun SizeText(size: String) {
    Text(size, color = LocalDreaminColors.current.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1)
}

/** The look of [SongRow], where the whole row is one switch. */
@Composable
private fun ToggleRow(
    song: Song,
    isOn: Boolean,
    role: Role,
    background: Color?,
    onToggle: () -> Unit,
    leading: @Composable RowScope.() -> Unit,
    trailing: @Composable RowScope.() -> Unit
) {
    val colors = LocalDreaminColors.current
    val plain = Brush.verticalGradient(listOf(colors.surfaceHighest.copy(alpha = 0.40f), colors.surfaceHigh.copy(alpha = 0.25f)))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(DreaminShapes.large)
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.Transparent)), DreaminShapes.large)
            .then(if (background != null) Modifier.background(background) else Modifier.background(plain))
            .toggleable(value = isOn, role = role) { onToggle() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(song.displayArtworkUrl).size(coil.size.Size(160, 160)).crossfade(false).build(),
            contentDescription = null,
            modifier = Modifier.size(52.dp).clip(DreaminShapes.medium).border(1.dp, colors.outlineVariant, DreaminShapes.medium),
            contentScale = ContentScale.Crop
        )
        Column(Modifier.weight(1f).padding(start = 14.dp, end = 10.dp)) {
            Text(song.displayTitle, color = colors.onSurface, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(song.artist, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        trailing()
    }
}
