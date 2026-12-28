package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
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
 *
 * With [onOpenSearch] the field only looks like one, and a tap on it opens the search somewhere else.
 * With [isPlaying] the Play button shows a pause, and tells [onPlay] all the same.
 */
@Composable
internal fun SongSearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    hint: String,
    playColor: Color,
    canPlay: Boolean,
    onPlay: (isShuffled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    focusRequester: FocusRequester? = null,
    onOpenSearch: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onOpenSearch != null) SearchFieldButton(hint, onOpenSearch, trailing, Modifier.weight(1f))
        else SearchField(query, onQueryChange, hint, if (focusRequester == null) Modifier.weight(1f) else Modifier.weight(1f).focusRequester(focusRequester), trailing)
        PlayControls(playColor, canPlay, isPlaying, onPlay)
    }
}

/** Shuffle and Play, next to each other. */
@Composable
internal fun PlayControls(playColor: Color, canPlay: Boolean, isPlaying: Boolean, onPlay: (isShuffled: Boolean) -> Unit) {
    val colors = LocalDreaminColors.current
    val focus = LocalFocusManager.current
    val play = { isShuffled: Boolean ->
        focus.clearFocus()
        onPlay(isShuffled)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RoundControl(Icons.Filled.Shuffle, "Shuffle these songs", colors.surfaceHighest, colors.onSurface, 22.dp, canPlay) { play(true) }
        RoundControl(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (isPlaying) "Pause" else "Play these songs", playColor, readableOn(playColor), 28.dp, canPlay) { play(false) }
    }
}

@Composable
internal fun SearchField(query: String, onQueryChange: (String) -> Unit, hint: String, modifier: Modifier, trailing: (@Composable () -> Unit)? = null) {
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
        FieldFrame(isFocused) {
            Box(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(hint, style = style, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = colors.onSurface, modifier = Modifier.size(20.dp))
                }
            } else {
                trailing?.invoke()
            }
        }
    }
}

@Composable
private fun SearchFieldButton(hint: String, onClick: () -> Unit, trailing: (@Composable () -> Unit)?, modifier: Modifier) {
    FieldFrame(isFocused = false, modifier = modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick)) {
        Text(
            hint, style = MaterialTheme.typography.bodyMedium, color = LocalDreaminColors.current.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp, end = 4.dp)
        )
        trailing?.invoke()
    }
}

/** The look of the search field, with its icon. */
@Composable
private fun FieldFrame(isFocused: Boolean, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = LocalDreaminColors.current
    Row(
        modifier
            .heightIn(min = CONTROL_SIZE)
            .clip(CircleShape)
            .background(colors.surfaceContainer.copy(alpha = 0.55f))
            .border(1.2.dp, if (isFocused) colors.primary.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.16f), CircleShape)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = if (isFocused) colors.primary else colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
        content()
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
