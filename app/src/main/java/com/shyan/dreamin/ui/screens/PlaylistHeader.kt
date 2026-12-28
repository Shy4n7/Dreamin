package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shyan.dreamin.data.local.Playlist
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val HEADER_COVER = 104.dp
private val BAR_HEIGHT = 52.dp

/** The line at the top of the playlist page. It stays there while the songs scroll. */
@Composable
internal fun PlaylistBar(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = BAR_HEIGHT).padding(start = 6.dp, end = PAGE_PADDING),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
internal fun BarButton(icon: ImageVector, label: String, tint: Color = LocalDreaminColors.current.onSurface, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(44.dp)) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** What is left of the header in the bar once it has scrolled away. */
@Composable
internal fun RowScope.SmallPlaylistTitle(playlist: Playlist, artworkUrls: List<String>, line: String) {
    val colors = LocalDreaminColors.current
    PlaylistCoverArt(artworkUrls = artworkUrls, coverUrl = playlist.coverUrl, size = 40.dp, shape = DreaminShapes.small)
    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
        Text(playlist.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(line, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The playlist's cover with its name next to it, in the style of Home, and one button below the name. */
@Composable
internal fun PlaylistHeader(playlist: Playlist, artworkUrls: List<String>, line: String, button: @Composable () -> Unit) {
    val colors = LocalDreaminColors.current
    Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        PlaylistCoverArt(
            artworkUrls = artworkUrls,
            coverUrl = playlist.coverUrl,
            size = HEADER_COVER,
            shape = DreaminShapes.large
        )
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(playlist.name.uppercase(), style = titleStyle(playlist.name), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
            button()
        }
    }
}

/** The header while the playlist is being edited: a tap on the cover changes it, and the name is a text field. */
@Composable
internal fun PlaylistEditHeader(
    playlist: Playlist,
    artworkUrls: List<String>,
    name: String,
    onNameChange: (String) -> Unit,
    hint: String,
    onPickCover: () -> Unit,
    onRemoveCover: () -> Unit
) {
    val colors = LocalDreaminColors.current
    val focus = LocalFocusManager.current
    Row(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(HEADER_COVER).clip(DreaminShapes.large).clickable(onClickLabel = "Change cover", onClick = onPickCover),
            contentAlignment = Alignment.Center
        ) {
            PlaylistCoverArt(artworkUrls = artworkUrls, coverUrl = playlist.coverUrl, size = HEADER_COVER, shape = DreaminShapes.large)
            Box(Modifier.fillMaxSize().background(colors.background.copy(alpha = 0.5f)))
            Icon(Icons.Outlined.PhotoCamera, contentDescription = "Change cover", tint = colors.onSurface, modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            val underline = colors.onSurface.copy(alpha = 0.35f)
            BasicTextField(
                value = name,
                onValueChange = onNameChange,
                singleLine = true,
                textStyle = titleStyle(name).copy(color = Color.White, letterSpacing = 0.sp),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind { drawLine(underline, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx()) }
                    .padding(bottom = 6.dp)
                    .semantics { contentDescription = "Playlist name" }
            )
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            if (playlist.coverUrl != null) {
                TextButton(onClick = onRemoveCover, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text("Remove cover", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.primary)
                }
            }
        }
    }
}

/** Long names get smaller letters, so that they still fit next to the cover. */
@Composable
private fun titleStyle(name: String): TextStyle {
    val type = MaterialTheme.typography
    val style = when {
        name.length <= 10 -> type.headlineMedium
        name.length <= 22 -> type.titleLarge
        else -> type.titleMedium
    }
    return style.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = if (name.length <= 10) 2.5.sp else 1.sp)
}

/** A small button with a word next to its icon, for the header. */
@Composable
internal fun HeaderChip(icon: ImageVector, label: String, tint: Color = LocalDreaminColors.current.onSurface, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = colors.surfaceContainer.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
    ) {
        Row(Modifier.heightIn(min = 36.dp).padding(start = 10.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
        }
    }
}

@Composable
internal fun DownloadAllChip(isDone: Boolean, onDownload: () -> Unit) {
    val colors = LocalDreaminColors.current
    if (isDone) HeaderChip(Icons.Filled.CheckCircle, "Downloaded", colors.secondary) {}
    else HeaderChip(Icons.Outlined.Download, "Download all", onClick = onDownload)
}

/**
 * A plain handle at the right edge for moving through a long list quickly. While it is held, it says
 * which song is at the top. [songItemsStart] is where the songs begin in the list.
 */
@Composable
internal fun QuickScrollHandle(listState: LazyListState, songs: List<Song>, songItemsStart: Int, modifier: Modifier = Modifier) {
    val colors = LocalDreaminColors.current
    val scope = rememberCoroutineScope()
    val start by rememberUpdatedState(songItemsStart)
    val count by rememberUpdatedState(songs.size)
    var isHeld by remember { mutableStateOf(false) }
    var heldAt by remember { mutableFloatStateOf(0f) }
    var trackPx by remember { mutableFloatStateOf(0f) }

    // How many songs can be above the screen when the list is at its end.
    val hideable by remember { derivedStateOf { (count - listState.layoutInfo.visibleItemsInfo.count { it.index in start until start + count }).coerceAtLeast(1) } }
    val scrolled by remember {
        derivedStateOf {
            val first = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index >= start }
            if (first == null || first.index == start && first.offset > 0) 0f
            else ((first.index - start - first.offset / first.size.toFloat().coerceAtLeast(1f)) / hideable).coerceIn(0f, 1f)
        }
    }
    val isNeeded by remember { derivedStateOf { isHeld || listState.firstVisibleItemIndex >= start } }
    val shown by androidx.compose.animation.core.animateFloatAsState(
        if (isHeld || listState.isScrollInProgress) 0.9f else if (isNeeded) 0.4f else 0f, label = "quick_scroll"
    )
    val place = { if (isHeld) heldAt else scrolled }

    Box(modifier.width(HANDLE_TOUCH).onSizeChanged { trackPx = it.height.toFloat() }) {
        if (isHeld) {
            val index by remember { derivedStateOf { (heldAt * hideable).roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0)) } }
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    // Wider than the strip that the handle moves in, so it reaches out over the songs.
                    .wrapContentWidth(Alignment.End, unbounded = true)
                    .offset { IntOffset(-HANDLE_TOUCH.roundToPx(), (heldAt * (trackPx - HANDLE_HEIGHT.toPx())).roundToInt()) }
                    .clip(DreaminShapes.medium)
                    .background(colors.surfaceHighest)
                    .border(1.dp, Color.White.copy(alpha = 0.14f), DreaminShapes.medium)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("${index + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = colors.onSurface)
                Text(songs.getOrNull(index)?.displayTitle.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp))
            }
        }
        if (isNeeded) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset { IntOffset(0, (place() * (trackPx - HANDLE_HEIGHT.toPx())).roundToInt().coerceAtLeast(0)) }
                    .size(width = HANDLE_TOUCH, height = HANDLE_HEIGHT)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { heldAt = scrolled; isHeld = true },
                            onDragEnd = { isHeld = false },
                            onDragCancel = { isHeld = false },
                            onVerticalDrag = { change, by ->
                                change.consume()
                                val room = (trackPx - size.height).coerceAtLeast(1f)
                                heldAt = (heldAt + by / room).coerceIn(0f, 1f)
                                val target = heldAt * hideable
                                scope.launch { listState.scrollToItem(start + target.toInt(), 0) }
                            }
                        )
                    },
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(Modifier.padding(end = 4.dp).size(width = 5.dp, height = HANDLE_HEIGHT - 12.dp).graphicsLayer { alpha = shown }.clip(CircleShape).background(Color.White))
            }
        }
    }
}

private val HANDLE_TOUCH = 28.dp
private val HANDLE_HEIGHT = 56.dp

/** [text] with the searched [words] in bold white. */
internal fun highlighted(text: String, words: List<String>) = buildAnnotatedString {
    append(text)
    val lower = text.lowercase()
    // A letter that changes its length in lower case would shift every mark after it.
    if (lower.length != text.length) return@buildAnnotatedString
    for (word in words) {
        var at = lower.indexOf(word)
        while (at >= 0) {
            addStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold), at, at + word.length)
            at = lower.indexOf(word, at + word.length)
        }
    }
}
