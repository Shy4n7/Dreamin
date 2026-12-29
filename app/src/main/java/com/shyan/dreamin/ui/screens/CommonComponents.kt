@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.shyan.dreamin.ui.screens

import com.shyan.dreamin.ui.components.shakeOn
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics

import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes

import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import kotlin.math.sin
import kotlin.math.cos
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.lazy.LazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.draw.blur
import dev.chrisbanes.haze.hazeSource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.ui.components.AmbientSoundwaveHeader
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.components.FluidMeshGradientBackground
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import androidx.compose.ui.graphics.StrokeCap

@Composable
fun SectionTitle(title: String) {
    val colors = LocalDreaminColors.current
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = colors.onSurface,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

/** Black or white, whichever can be read on a button in a song's colour. */
internal fun readableOn(button: Color): Color {
    val luminance = 0.2126f * button.red + 0.7152f * button.green + 0.0722f * button.blue
    return if (luminance > 0.45f) Color.Black else Color.White
}

/**
 * Renders an individual song item with album art, title, artist, playback indicator,
 * queue action, and an overflow menu (Add to playlist, Add to queue, Go to album, Download).
 */
@Composable
fun SongRow(
    song: Song,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onAddToQueue: () -> Unit,
    rank: Int? = null
) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val swipeOffset = remember { Animatable(0f) }
    val swipeThreshold = 110f
    val scope = rememberCoroutineScope()
    val haptic = rememberDreaminHaptics()

    val onAddToQueueRef = rememberUpdatedState(onAddToQueue)

    Box(modifier = Modifier.fillMaxWidth()) {
        val swipeVal = swipeOffset.value
        if (swipeVal > 0f) {
            val progress = (swipeVal / swipeThreshold).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(DreaminShapes.large)
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                colors.primary.copy(alpha = 0.9f),
                                colors.secondary.copy(alpha = 0.7f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(start = 18.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.graphicsLayer {
                        scaleX = 0.6f + 0.4f * progress
                        scaleY = 0.6f + 0.4f * progress
                        alpha = progress
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Add to queue",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    if (swipeVal > swipeThreshold * 0.45f) {
                        Text(
                            "ADD TO QUEUE",
                            color = Color.White,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }
                }
            }
        }

        val rowInteraction = remember { MutableInteractionSource() }
        val isPressed by rowInteraction.collectIsPressedAsState()
        val pressScale by animateFloatAsState(
            targetValue = if (isPressed) 0.97f else 1f,
            animationSpec = DreaminMotion.standard(),
            label = "row_press_scale"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val captured = swipeOffset.value
                            scope.launch { swipeOffset.animateTo(0f, DreaminMotion.standard()) }
                            if (captured > swipeThreshold) {
                                haptic.confirm()
                                onAddToQueueRef.value()
                            }
                        },
                        onDragCancel = {
                            scope.launch { swipeOffset.animateTo(0f, DreaminMotion.standard()) }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            if (dragAmount > 0f || swipeOffset.value > 0f) {
                                val next = (swipeOffset.value + dragAmount).coerceIn(0f, 220f)
                                if (next > 0f || swipeOffset.value > 0f) {
                                    change.consume()
                                    scope.launch { swipeOffset.snapTo(next) }
                                }
                            }
                        }
                    )
                }
                .graphicsLayer {
                    translationX = swipeOffset.value
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(DreaminShapes.large)
                .border(
                    width = 1.dp,
                    brush = if (isPlaying) {
                        Brush.horizontalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.35f),
                                colors.primary.copy(alpha = 0.60f),
                                Color.White.copy(alpha = 0.08f)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.08f),
                                Color.Transparent
                            )
                        )
                    },
                    shape = DreaminShapes.large
                )
                .background(
                    if (isPlaying) {
                        Brush.horizontalGradient(
                            listOf(
                                colors.primary.copy(alpha = 0.22f),
                                colors.surfaceHighest.copy(alpha = 0.65f),
                                colors.primary.copy(alpha = 0.08f)
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                colors.surfaceHighest.copy(alpha = 0.40f),
                                colors.surfaceHigh.copy(alpha = 0.25f)
                            )
                        )
                    }
                )
                .combinedClickable(
                    interactionSource = rowInteraction,
                    indication = ripple(bounded = true, color = colors.primary),
                    onClick = onClick,
                    onLongClickLabel = "More options",
                    onLongClick = {
                        haptic.longPress()
                        menu.openSong(song)
                    }
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (rank != null) {
                Text(
                    text = String.format("%02d", rank),
                    color = if (rank <= 3) colors.secondary else colors.onSurfaceVariant.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(28.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(DreaminShapes.medium)
                    .border(1.dp, colors.outlineVariant, DreaminShapes.medium)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(song.displayArtworkUrl)
                        .size(coil.size.Size(160, 160))
                        .crossfade(false)
                        .build(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        com.shyan.dreamin.ui.components.NowPlayingIndicator()
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    song.displayTitle,
                    color = if (isPlaying) colors.primary else colors.onSurface,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    song.artist,
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(onClick = { menu.addToPlaylist(song) }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.AutoMirrored.Outlined.PlaylistAdd,
                        contentDescription = "Add to playlist",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                MoreOptionsButton(onClick = { menu.openSong(song) })
            }
        }
    }
}

@Composable
fun CreatePlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (String, android.net.Uri?) -> Unit,
    spotifyImportState: SpotifyImportState = SpotifyImportState.Idle,
    // Without it the dialog only makes an empty playlist, so the import tab is left out.
    onImportSpotify: ((String) -> Unit)? = null,
    onResetSpotifyImport: () -> Unit = {},
    onSearchOnline: ((String) -> Unit)? = null,
    onAddSuggestedTrack: ((Long, Song, String) -> Unit)? = null,
    onFindMissingAgain: (SpotifyImportState.Success) -> Unit = {},
    onDownloadAllOffline: ((List<Song>) -> Unit)? = null,
    initialSpotifyUrl: String? = null
) {
    val colors = LocalDreaminColors.current
    var selectedTab by remember { mutableIntStateOf(if (initialSpotifyUrl != null) 1 else 0) }
    var name by remember { mutableStateOf("") }
    var spotifyUrl by remember { mutableStateOf(initialSpotifyUrl ?: "") }
    var pickedCoverUri by remember { mutableStateOf<android.net.Uri?>(null) }
    // Set when Import was pressed on text that can't be a playlist link; cleared as soon as it's edited.
    var spotifyLinkError by remember { mutableStateOf<String?>(null) }
    var spotifyShake by remember { mutableIntStateOf(0) }
    val haptic = com.shyan.dreamin.ui.theme.rememberDreaminHaptics()
    LaunchedEffect(spotifyImportState) {
        if (spotifyImportState is SpotifyImportState.Error) {
            haptic.reject()
            spotifyShake++
        }
    }
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri: android.net.Uri? ->
        if (uri != null) pickedCoverUri = uri
    }

    AlertDialog(
        onDismissRequest = {
            onResetSpotifyImport()
            onDismiss()
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "New playlist",
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
                // 2-Tab Switcher
                if (onImportSpotify != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(DreaminShapes.medium)
                            .background(colors.surfaceHighest)
                            .padding(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(DreaminShapes.small)
                                .background(if (selectedTab == 0) colors.primary else Color.Transparent)
                                .clickable { selectedTab = 0 }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Manual",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selectedTab == 0) Color.White else colors.onSurfaceVariant
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(DreaminShapes.small)
                                .background(if (selectedTab == 1) colors.primary else Color.Transparent)
                                .clickable { selectedTab = 1 }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    "Spotify import",
                                    fontWeight = FontWeight.SemiBold,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selectedTab == 1) Color.White else colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (selectedTab == 0) {
                    // Manual playlist form
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(DreaminShapes.medium)
                            .background(colors.surfaceHighest)
                            .clickable {
                                photoPickerLauncher.launch(
                                    androidx.activity.result.PickVisualMediaRequest(
                                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                                    )
                                )
                            }
                            .align(Alignment.CenterHorizontally),
                        contentAlignment = Alignment.Center
                    ) {
                        if (pickedCoverUri != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(pickedCoverUri)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Playlist cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.PhotoCamera,
                                    contentDescription = "Add cover",
                                    tint = colors.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Text("Cover", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Playlist name") },
                        supportingText = missingHint(if (name.isBlank()) "Add a name to create the playlist" else null),
                        singleLine = true,
                        shape = DreaminShapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.primary,
                            unfocusedBorderColor = colors.surfaceHigh,
                            focusedTextColor = colors.onSurface,
                            unfocusedTextColor = colors.onSurface,
                            focusedContainerColor = colors.surfaceHighest,
                            unfocusedContainerColor = colors.surfaceHighest
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    // Spotify Import form
                    OutlinedTextField(
                        value = spotifyUrl,
                        onValueChange = {
                            spotifyUrl = it
                            spotifyLinkError = null
                        },
                        label = { Text("Spotify playlist URL") },
                        isError = spotifyLinkError != null,
                        supportingText = spotifyLinkError?.let { errorHint(it) }
                            ?: missingHint(if (spotifyUrl.isBlank()) "Paste a Spotify playlist link" else null),
                        placeholder = { Text("https://open.spotify.com/playlist/...") },
                        singleLine = true,
                        trailingIcon = {
                            if (spotifyUrl.isEmpty()) {
                                TextButton(
                                    onClick = {
                                        clipboardManager.getText()?.text?.let {
                                            spotifyUrl = it
                                            spotifyLinkError = null
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("Paste", style = MaterialTheme.typography.labelSmall, color = colors.primary, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                IconButton(onClick = {
                                    spotifyUrl = ""
                                    spotifyLinkError = null
                                }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                                }
                            }
                        },
                        shape = DreaminShapes.medium,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.primary,
                            unfocusedBorderColor = colors.surfaceHigh,
                            focusedTextColor = colors.onSurface,
                            unfocusedTextColor = colors.onSurface,
                            focusedContainerColor = colors.surfaceHighest,
                            unfocusedContainerColor = colors.surfaceHighest
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .shakeOn(spotifyShake)
                    )

                    // Import progress & status indicators
                    when (val st = spotifyImportState) {
                        is SpotifyImportState.FetchingMetadata -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(DreaminShapes.medium)
                                    .background(colors.surfaceHighest)
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = colors.primary,
                                    strokeWidth = 2.5.dp
                                )
                                Text("Connecting to Spotify...", color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                        }
                        is SpotifyImportState.MatchingTracks -> {
                            val progress = if (st.totalTracks > 0) st.currentTrackIndex.toFloat() / st.totalTracks.toFloat() else 0f
                            val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                            val pulseAlpha by infiniteTransition.animateFloat(
                                initialValue = 0.4f,
                                targetValue = 0.95f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(800, easing = LinearEasing),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "pulseAlpha"
                            )

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(DreaminShapes.medium)
                                    .background(colors.surfaceHighest)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val displayArt = st.coverUrl.ifBlank { st.currentArtworkUrl }
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(DreaminShapes.small)
                                            .border(2.dp, colors.primary.copy(alpha = pulseAlpha), DreaminShapes.small)
                                    ) {
                                        if (displayArt.isNotBlank()) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(LocalContext.current)
                                                    .data(displayArt)
                                                    .crossfade(true)
                                                    .build(),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier.fillMaxSize().background(colors.primary.copy(alpha = 0.2f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = colors.primary)
                                            }
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                st.playlistTitle,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                "${st.currentTrackIndex}/${st.totalTracks}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.primary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(RoundedCornerShape(3.dp)),
                                            color = colors.primary,
                                            trackColor = colors.surfaceHigh
                                        )
                                        Text(
                                            "Matching: ${st.currentTrackName}",
                                            color = colors.onSurface,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (st.currentTrackArtist.isNotBlank()) {
                                            Text(
                                                st.currentTrackArtist,
                                                color = colors.onSurfaceVariant,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        is SpotifyImportState.Success -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(34.dp))

                                Text("Import Complete!", color = colors.onSurface, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Imported ${st.matchedCount} of ${st.totalTracks} songs",
                                    color = colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center
                                )

                                if (st.unmatchedTracks.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(DreaminShapes.medium)
                                            .background(colors.surfaceHighest)
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                st.secondLook ?: "${com.shyan.dreamin.data.queue.QueueSections.songCountLabel(st.unmatchedTracks.size)} not found",
                                                color = colors.secondary,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { onFindMissingAgain(st) }, enabled = !st.isLookingAgain) {
                                                Text(if (st.isLookingAgain) "Looking" else "Try again", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            }
                                        }

                                        LazyColumn(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 140.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            itemsIndexed(
                                                items = st.unmatchedTracks,
                                                key = { idx, track -> "${track.title}_$idx" },
                                                contentType = { _, _ -> "UnmatchedTrackRow" }
                                            ) { _, track ->
                                                val query = "${track.title} ${track.artist}".trim()
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(DreaminShapes.small)
                                                        .background(colors.surfaceHigh)
                                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                track.title,
                                                                color = colors.onSurface,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                track.artist,
                                                                color = colors.onSurfaceVariant,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }

                                                        if (onSearchOnline != null) {
                                                            IconButton(
                                                                onClick = {
                                                                    onSearchOnline(query)
                                                                    onResetSpotifyImport()
                                                                    onDismiss()
                                                                },
                                                                modifier = Modifier.size(26.dp)
                                                            ) {
                                                                Icon(
                                                                    Icons.Outlined.Search,
                                                                    contentDescription = "Search",
                                                                    tint = colors.primary,
                                                                    modifier = Modifier.size(15.dp)
                                                                )
                                                            }
                                                        }
                                                    }

                                                    // 🧠 Smart Alternative Suggestion Chip
                                                    if (track.suggestedCandidate != null && onAddSuggestedTrack != null) {
                                                        var isAdded by remember { mutableStateOf(false) }
                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clip(DreaminShapes.small)
                                                                .background(colors.surfaceHighest)
                                                                .padding(horizontal = 6.dp, vertical = 3.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Text(
                                                                "Match: ${track.suggestedCandidate.title}",
                                                                color = colors.primary,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Medium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                                modifier = Modifier.weight(1f)
                                                            )
                                                            if (isAdded) {
                                                                Text("Added", color = colors.primary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                                            } else {
                                                                Text(
                                                                    "+ Add",
                                                                    color = colors.primary,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.Bold,
                                                                    modifier = Modifier
                                                                        .clip(RoundedCornerShape(4.dp))
                                                                        .clickable {
                                                                            onAddSuggestedTrack(st.playlistId, track.suggestedCandidate, track.title)
                                                                            isAdded = true
                                                                        }
                                                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        is SpotifyImportState.Error -> {
                            Text(
                                st.message,
                                color = colors.error,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> {}
                    }
                }
            }
        },
        confirmButton = {
            if (selectedTab == 0) {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) onCreate(name, pickedCoverUri)
                    },
                    enabled = name.isNotBlank()
                ) {
                    Text("Create", color = if (name.isNotBlank()) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.5f), fontWeight = FontWeight.Bold)
                }
            } else {
                when (val st = spotifyImportState) {
                    is SpotifyImportState.Idle -> {
                        TextButton(
                            onClick = {
                                val problem = com.shyan.dreamin.data.service.SpotifyImportService.linkProblem(spotifyUrl)
                                if (problem == null) {
                                    onImportSpotify?.invoke(spotifyUrl)
                                } else {
                                    spotifyLinkError = problem
                                    haptic.reject()
                                    spotifyShake++
                                }
                            },
                            enabled = spotifyUrl.isNotBlank()
                        ) {
                            Text("Import", color = if (spotifyUrl.isNotBlank()) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.5f), fontWeight = FontWeight.Bold)
                        }
                    }
                    is SpotifyImportState.Success -> {
                        TextButton(onClick = {
                            if (onDownloadAllOffline != null && st.matchedSongs.isNotEmpty()) {
                                onDownloadAllOffline(st.matchedSongs)
                            }
                            onResetSpotifyImport()
                            onDismiss()
                        }) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(15.dp), tint = colors.primary)
                                Text("Download all offline", color = colors.primary, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    is SpotifyImportState.Error -> {
                        TextButton(onClick = onResetSpotifyImport) {
                            Text("Try again", color = colors.primary, fontWeight = FontWeight.Bold)
                        }
                    }
                    else -> {}
                }
            }
        },
        dismissButton = {
            if (spotifyImportState is SpotifyImportState.Success) {
                TextButton(onClick = {
                    onResetSpotifyImport()
                    onDismiss()
                }) {
                    Text("Done", color = colors.onSurfaceVariant)
                }
            } else if (spotifyImportState !is SpotifyImportState.FetchingMetadata && spotifyImportState !is SpotifyImportState.MatchingTracks) {
                TextButton(onClick = {
                    onResetSpotifyImport()
                    onDismiss()
                }) {
                    Text("Cancel", color = colors.onSurfaceVariant)
                }
            }
        },
        containerColor = colors.surfaceHigh,
        titleContentColor = colors.onSurface
    )
}

@Composable
fun SaveQueueDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val colors = LocalDreaminColors.current
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save Queue as Playlist", color = colors.onSurface, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("Playlist name", color = colors.onSurfaceVariant) },
                supportingText = missingHint(if (name.isBlank()) "Add a name to save the queue" else null),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = colors.onSurfaceVariant.copy(alpha = 0.4f),
                    cursorColor = colors.primary,
                    focusedTextColor = colors.onSurface,
                    unfocusedTextColor = colors.onSurface,
                    focusedContainerColor = colors.surfaceHigh,
                    unfocusedContainerColor = colors.surfaceHigh
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onSave(name) },
                enabled = name.isNotBlank()
            ) {
                Text("Save", color = colors.primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.onSurfaceVariant) }
        },
        containerColor = colors.surfaceHigh,
        titleContentColor = colors.onSurface
    )
}

/** The name in Home's greeting. It is optional, so saving an empty field takes it away again. */
@Composable
fun EditNameDialog(currentName: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val colors = LocalDreaminColors.current
    var name by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (currentName.isBlank()) "Add your name" else "Change name", color = colors.onSurface, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = { Text("Your name", color = colors.onSurfaceVariant) },
                supportingText = missingHint(
                    if (name.isBlank() && currentName.isNotBlank()) "Save it empty to be greeted without a name" else null
                ),
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = colors.onSurfaceVariant.copy(alpha = 0.4f),
                    cursorColor = colors.primary,
                    focusedTextColor = colors.onSurface,
                    unfocusedTextColor = colors.onSurface,
                    focusedContainerColor = colors.surfaceHigh,
                    unfocusedContainerColor = colors.surfaceHigh
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name) },
                enabled = name.trim() != currentName
            ) {
                Text("Save", color = if (name.trim() != currentName) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.5f))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.onSurfaceVariant) }
        },
        containerColor = colors.surfaceHigh,
        titleContentColor = colors.onSurface
    )
}

@Composable
fun DreaminInfoSheet(onDismiss: () -> Unit, onEditHome: (() -> Unit)? = null) {
    val colors = LocalDreaminColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceHigh,
        titleContentColor = colors.onSurface,
        title = {
            Text("Tips & tricks", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                InfoFeatureRow(Icons.Outlined.SwipeRight, "Swipe right on a song", "Adds it to the end of your queue")
                InfoFeatureRow(Icons.Outlined.TouchApp, "Long-press a song", "Quickly add it to a playlist")
                InfoFeatureRow(Icons.Outlined.Person, "Long-press the greeting", "Add a name, or change it")
                InfoFeatureRow(Icons.Outlined.Favorite, "Double-tap artwork", "Instantly favourites the playing song")
                InfoFeatureRow(Icons.Outlined.Timer, "Sleep timer", "In Now Playing — auto-pauses after set time")
                InfoFeatureRow(Icons.Outlined.LockClock, "Auto-resume", "Starts exactly where you left off")
                InfoFeatureRow(Icons.Outlined.KeyboardArrowDown, "Close now playing", "Tap the arrow at the top to go back")
                HorizontalDivider(color = colors.outlineVariant)
                if (onEditHome != null) {
                    Column {
                        InfoFeatureRow(Icons.Outlined.Tune, "Your Home", "Move the parts of Home, or hide some")
                        TextButton(onClick = { onDismiss(); onEditHome() }, modifier = Modifier.padding(start = 18.dp)) {
                            Text("Edit Home", color = colors.primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                BackupRow(onDone = onDismiss)
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "DREAMIN · made by Shyan",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.5f),
                    letterSpacing = 0.5.sp
                )
                TextButton(onClick = onDismiss) {
                    Text("Got it", color = colors.primary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    )
}

/** Saves playlists and favourites to a file, or adds them back from one. */
@Composable
private fun BackupRow(onDone: () -> Unit) {
    val colors = LocalDreaminColors.current
    val backup = com.shyan.dreamin.ui.components.LocalBackupActions.current
    Column {
        InfoFeatureRow(Icons.Outlined.Save, "Backup", "Playlists and favourites in a file, for a new phone or a reinstall")
        Row(modifier = Modifier.padding(start = 18.dp)) {
            TextButton(onClick = { onDone(); backup.save() }) {
                Text("Save to a file", color = colors.primary, fontWeight = FontWeight.SemiBold)
            }
            TextButton(onClick = { onDone(); backup.restore() }) {
                Text("Restore", color = colors.primary, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun InfoFeatureRow(icon: ImageVector, title: String, description: String) {
    val colors = LocalDreaminColors.current
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp).padding(top = 2.dp))
        Column {
            Text(title, color = colors.onSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(description, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * Supporting text that says why a dialog's main button is gray, in the field's own muted color.
 * Returns null when nothing is missing, so the field keeps its normal height.
 */
private fun missingHint(message: String?): (@Composable () -> Unit)? {
    if (message == null) return null
    return { Text(message, color = LocalDreaminColors.current.onSurfaceVariant) }
}

/** Supporting text for input that was refused, in the error color so it reads as the reason. */
private fun errorHint(message: String): @Composable () -> Unit =
    { Text(message, color = LocalDreaminColors.current.error) }
