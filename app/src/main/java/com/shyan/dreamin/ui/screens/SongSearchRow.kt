package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.ui.theme.LocalDreaminColors

private val CONTROL_SIZE = 48.dp

/**
 * The search field of a list of songs, with Shuffle and Play next to it. The two buttons act on the songs
 * that the search leaves in the list, and rest while it leaves none ([canPlay]).
 */
@Composable
internal fun SongSearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    playColor: Color,
    canPlay: Boolean,
    onPlay: (isShuffled: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalDreaminColors.current
    val focus = LocalFocusManager.current
    val play = { isShuffled: Boolean ->
        focus.clearFocus()
        onPlay(isShuffled)
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchField(query, onQueryChange, hint, Modifier.weight(1f))
        RoundControl(Icons.Filled.Shuffle, "Shuffle these songs", colors.surfaceHighest, colors.onSurface, 22.dp, canPlay) { play(true) }
        RoundControl(Icons.Filled.PlayArrow, "Play these songs", playColor, readableOn(playColor), 28.dp, canPlay) { play(false) }
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, hint: String, modifier: Modifier) {
    val colors = LocalDreaminColors.current
    val focus = LocalFocusManager.current
    val style = MaterialTheme.typography.bodyMedium
    var isFocused by remember { mutableStateOf(false) }
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = style.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        modifier = modifier.onFocusChanged { isFocused = it.isFocused }.semantics { contentDescription = hint }
    ) { field ->
        Row(
            Modifier
                .heightIn(min = CONTROL_SIZE)
                .clip(CircleShape)
                .background(colors.surfaceContainer.copy(alpha = 0.55f))
                .border(1.2.dp, if (isFocused) colors.primary.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.16f), CircleShape)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Search, contentDescription = null, tint = if (isFocused) colors.primary else colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
            Box(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(hint, style = style, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = colors.onSurface, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun RoundControl(icon: ImageVector, label: String, background: Color, tint: Color, iconSize: Dp, isEnabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(CONTROL_SIZE)
            .alpha(if (isEnabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = isEnabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(iconSize))
    }
}
