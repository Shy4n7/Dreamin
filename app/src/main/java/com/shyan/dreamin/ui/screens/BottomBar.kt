package com.shyan.dreamin.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.data.model.PlaybackProgress
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.queue.SkipDirection
import com.shyan.dreamin.data.queue.SkipEvent
import com.shyan.dreamin.ui.components.CoverDeck
import com.shyan.dreamin.ui.components.LocalArtworkVisibilityScope
import com.shyan.dreamin.ui.components.sharedArtwork
import com.shyan.dreamin.ui.components.swipeResult
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

private val BAR_HEIGHT = 64.dp
private val PILL_HEIGHT = 52.dp
private val BUTTON_WIDTH = 66.dp
/** On a narrow phone the buttons give some of their width to the song. */
private const val BUTTON_SHARE = 0.16f
private val BAR_MARGIN = 10.dp
private val GAP_ABOVE = 6.dp
private val GAP_BELOW = 2.dp
private val RING_SIZE = 44.dp
private val RING_WIDTH = 2.dp
private val COVER_SIZE = 37.dp

private val SKIP_DISTANCE = 56.dp
private val SKIP_VELOCITY = 900.dp
private val SKIP_TRAVEL = 140.dp
private val SOFT_EDGE = 14.dp
/** How long a swiped song waits to the side for the next one before it comes back. */
private const val SKIP_SONG_WAIT_MS = 400L

private const val READABLE_LUMINANCE = 0.26f
private const val LIGHTEN_STEPS = 20
/** A colour darker than this is black to the eye, whatever hue it has. */
private const val NO_HUE_BELOW = 0.1f

/** The song that plays, as the bar needs it. */
class BarSong(val song: Song, val queueIndex: Int, val queueSize: Int)

/**
 * The one bar at the bottom of the app: Home on the left, Library on the right and the playing song
 * between them. Tapping the song opens it, swiping it skips, and holding it opens its menu. Without a
 * song the two buttons share the bar.
 *
 * [onSongPlaced] tells where the song sits, which is where the light on Home rises from.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun BottomBar(
    currentScreen: Screen,
    onScreenChange: (Screen) -> Unit,
    playing: BarSong?,
    playbackState: PlaybackState,
    progressFlow: StateFlow<PlaybackProgress>,
    skipEvents: Flow<SkipEvent>,
    isSongOpen: Boolean,
    onOpenSong: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    dominantColor: Color,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    onSongPlaced: (LayoutCoordinates) -> Unit = {}
) {
    val colors = LocalDreaminColors.current
    val tint by animateColorAsState(dominantColor, DreaminMotion.ambient(), label = "bar_tint")
    val accent by animateColorAsState(remember(dominantColor) { dominantColor.readableOnDark() }, DreaminMotion.ambient(), label = "bar_accent")
    val songShare = animateFloatAsState(if (playing != null) 1f else 0f, DreaminMotion.smooth(), label = "bar_song_share")
    val systemBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val shape = RoundedCornerShape(BAR_HEIGHT / 2)

    Box(
        modifier
            .fillMaxWidth()
            // A tap that just misses the bar should not play the song in the list behind it.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(
                start = BAR_MARGIN,
                end = BAR_MARGIN,
                top = GAP_ABOVE,
                bottom = (systemBar + GAP_BELOW).coerceAtLeast(BAR_MARGIN)
            )
            .clip(shape)
            .hazeEffect(state = hazeState, style = HazeMaterials.ultraThin())
            .background(colors.surfaceContainer.copy(alpha = 0.66f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), shape)
    ) {
        Layout(
            content = {
                PageButton(Screen.Home, Icons.Filled.Home, currentScreen == Screen.Home, accent) { onScreenChange(Screen.Home) }
                Box(Modifier.onGloballyPositioned(onSongPlaced)) {
                    if (playing != null) {
                        SongPill(
                            playing, playbackState, progressFlow, skipEvents, isSongOpen,
                            onOpenSong, onPlayPause, onNext, onPrevious, tint, accent
                        )
                    }
                }
                PageButton(Screen.Library, Icons.Filled.LibraryMusic, currentScreen == Screen.Library, accent) { onScreenChange(Screen.Library) }
            }
        ) { (home, song, library), constraints ->
            val width = constraints.maxWidth
            val side = lerp(width / 2f, minOf(BUTTON_WIDTH.toPx(), width * BUTTON_SHARE), songShare.value).toInt()
            val pillWidth = (width - 2 * side).coerceAtLeast(0)
            val pill = song.measure(Constraints(minWidth = pillWidth, maxWidth = pillWidth, minHeight = PILL_HEIGHT.roundToPx()))
            // Large text makes the song taller, and the bar grows around it.
            val height = pill.height + (BAR_HEIGHT - PILL_HEIGHT).roundToPx()
            val homeButton = home.measure(Constraints.fixed(side, height))
            val libraryButton = library.measure(Constraints.fixed(side, height))
            layout(width, height) {
                homeButton.placeRelative(0, 0)
                pill.placeRelative(side, (height - pill.height) / 2)
                libraryButton.placeRelative(width - side, 0)
            }
        }
    }
}

/** Opens a page of the app. The page on screen has a filled icon in the song's colour and a dot below it. */
@Composable
private fun PageButton(screen: Screen, filledIcon: ImageVector, isSelected: Boolean, accent: Color, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val selection = animateFloatAsState(if (isSelected) 1f else 0f, DreaminMotion.standard(), label = "page_${screen.name}")
    val iconColor by animateColorAsState(if (isSelected) accent else colors.onSurfaceVariant, tween(DreaminMotion.DurationMedium), label = "page_tint_${screen.name}")
    Box(
        modifier = Modifier
            .selectable(
                selected = isSelected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .drawBehind {
                val shown = selection.value.coerceIn(0f, 1f)
                if (shown > 0f) drawCircle(accent, 2.dp.toPx() * shown, center + Offset(0f, 19.dp.toPx()), alpha = shown)
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isSelected) filledIcon else screen.icon,
            contentDescription = screen.title,
            tint = iconColor,
            modifier = Modifier
                .size(25.dp)
                .graphicsLayer {
                    val scale = 1f + 0.08f * selection.value
                    scaleX = scale
                    scaleY = scale
                }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongPill(
    playing: BarSong,
    playbackState: PlaybackState,
    progressFlow: StateFlow<PlaybackProgress>,
    skipEvents: Flow<SkipEvent>,
    isSongOpen: Boolean,
    onOpenSong: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    tint: Color,
    accent: Color
) {
    val song = playing.song
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    val density = LocalDensity.current
    val skipDistancePx = with(density) { SKIP_DISTANCE.toPx() }
    val skipVelocityPx = with(density) { SKIP_VELOCITY.toPx() }
    val travelPx = with(density) { SKIP_TRAVEL.toPx() }

    val deck = remember(travelPx) { CoverDeck(song.id, song.displayArtworkUrl, playing.queueIndex, travelPx) }
    // The song that slides out is no longer the playing one, so its texts are kept until it is gone.
    val texts = remember { HashMap<String?, Song>() }
    val scope = rememberCoroutineScope()
    val settling = remember { arrayOfNulls<Job>(1) }
    val settle: (Long) -> Unit = remember(deck, scope) {
        { waitMs ->
            settling[0]?.cancel()
            settling[0] = scope.launch {
                delay(waitMs)
                deck.settle()
            }
        }
    }
    texts[song.id] = song
    SideEffect {
        deck.show(song.id, song.displayArtworkUrl, playing.queueIndex, playing.queueSize)
        texts.keys.retainAll(deck.visible.mapTo(HashSet()) { it.songId } + song.id)
    }
    LaunchedEffect(skipEvents, deck) {
        skipEvents.collect { event ->
            deck.announce(event)
            settle(if (event.changedTrack) SKIP_SONG_WAIT_MS else 0L)
        }
    }
    val slide = deck.slide
    LaunchedEffect(slide) { if (slide != null) deck.play(slide) }
    // A tick tells the finger from where on letting go skips the song.
    LaunchedEffect(deck, skipDistancePx) {
        var wasFar = false
        snapshotFlow { abs(deck.dragOffset) > skipDistancePx }.collect { isFar ->
            if (isFar && !wasFar) haptic.tick()
            wasFar = isFar
        }
    }

    val skip by rememberUpdatedState { direction: SkipDirection ->
        if (direction == SkipDirection.NEXT) onNext() else onPrevious()
    }
    val interaction = remember { MutableInteractionSource() }
    val isPressed by interaction.collectIsPressedAsState()
    val press = animateFloatAsState(if (isPressed) 0.98f else 1f, DreaminMotion.standard(), label = "pill_press")
    val shape = RoundedCornerShape(PILL_HEIGHT / 2)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = press.value
                scaleY = press.value
            }
            .clip(shape)
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.34f), tint.copy(alpha = 0.16f))))
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .draggable(
                state = rememberDraggableState { deck.dragBy(it, skipDistancePx) },
                orientation = Orientation.Horizontal,
                onDragStarted = {
                    settling[0]?.cancel()
                    deck.grab()
                },
                onDragStopped = { velocity ->
                    println("## stopped at ${deck.dragOffset} v=$velocity need $skipDistancePx $skipVelocityPx")
                    val direction = swipeResult(deck.dragOffset, velocity, skipDistancePx, skipVelocityPx)
                    if (direction != null) skip(direction)
                    settle(if (direction != null) SKIP_SONG_WAIT_MS else 0L)
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = PILL_HEIGHT)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClickLabel = "Open now playing",
                    onLongClickLabel = "More options",
                    onLongClick = {
                        haptic.longPress()
                        menu.openSong(song)
                    },
                    onClick = onOpenSong
                )
                // A swipe can't be seen or done with a screen reader, so it offers the same as actions.
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Next song") { onNext(); true },
                        CustomAccessibilityAction("Previous song") { onPrevious(); true }
                    )
                }
                .softEndWhile { deck.dragOffset != 0f || deck.slide != null },
            contentAlignment = Alignment.CenterStart
        ) {
            SkipHint(deck, SkipDirection.PREVIOUS, skipDistancePx, Modifier.align(Alignment.CenterStart).padding(start = 14.dp))
            SkipHint(deck, SkipDirection.NEXT, skipDistancePx, Modifier.align(Alignment.CenterEnd).padding(end = 14.dp))
            deck.visible.forEach { card ->
                key(card) {
                    println("## compose ${card.songId} of ${deck.visible.map { it.songId }}")
                    val cardSong = texts[card.songId] ?: song
                    val isCurrent = card.songId == song.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                translationX = deck.offsetOf(card)
                                alpha = deck.alphaOf(card)
                                println("## layer ${card.songId} x=$translationX a=$alpha")
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SongCover(card.songId, card.url, isSongOpen, progressFlow.takeIf { isCurrent }, accent)
                        SongText(cardSong, hasError = isCurrent && playbackState is PlaybackState.Error)
                    }
                }
            }
        }
        PlayPauseButton(playbackState, onPlayPause)
    }
}

/** The song's round cover, with a ring around it that shows how much of the song has played. */
@Composable
private fun SongCover(songId: String?, url: String?, isSongOpen: Boolean, progressFlow: StateFlow<PlaybackProgress>?, accent: Color) {
    val progress = progressFlow?.collectAsStateWithLifecycle()
    val track = LocalDreaminColors.current.onSurface.copy(alpha = 0.16f)
    Box(
        modifier = Modifier
            .padding(start = (PILL_HEIGHT - RING_SIZE) / 2)
            .size(RING_SIZE)
            .drawBehind {
                val now = progress?.value ?: return@drawBehind
                val played = if (now.durationMs > 0) (now.currentPositionMs.toFloat() / now.durationMs).coerceIn(0f, 1f) else 0f
                val stroke = Stroke(RING_WIDTH.toPx(), cap = StrokeCap.Round)
                val inset = stroke.width / 2f
                val ring = Size(size.width - stroke.width, size.height - stroke.width)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), ring, style = stroke)
                if (played > 0f) drawArc(accent, -90f, 360f * played, false, Offset(inset, inset), ring, style = stroke)
            },
        contentAlignment = Alignment.Center
    ) {
        // Leaves for Now Playing when the song opens, and comes back when it closes.
        AnimatedVisibility(
            visible = !isSongOpen,
            enter = fadeIn(tween(DreaminMotion.DurationMedium)),
            exit = fadeOut(tween(DreaminMotion.DurationShort))
        ) {
            CompositionLocalProvider(LocalArtworkVisibilityScope provides this) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(url).size(coil.size.Size(160, 160)).crossfade(150).build(),
                    contentDescription = null,
                    modifier = Modifier
                        .sharedArtwork(songId)
                        .size(COVER_SIZE)
                        // The corners of the big cover, which make a full circle at this size.
                        .clip(DreaminShapes.xl),
                    contentScale = ContentScale.Crop
                )
            }
        }
    }
}

@Composable
private fun SongText(song: Song, hasError: Boolean) {
    val colors = LocalDreaminColors.current
    Column(Modifier.fillMaxWidth().padding(start = 9.dp, end = 2.dp)) {
        Text(
            song.displayTitle,
            color = colors.onSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            if (hasError) "Network error • Tap to retry" else song.artist,
            color = if (hasError) colors.error else colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Shows up in the space a swipe opens, and is full once letting go would skip. */
@Composable
private fun SkipHint(deck: CoverDeck, direction: SkipDirection, skipDistancePx: Float, modifier: Modifier) {
    val isNext = direction == SkipDirection.NEXT
    Icon(
        imageVector = if (isNext) Icons.Filled.SkipNext else Icons.Filled.SkipPrevious,
        contentDescription = null,
        tint = LocalDreaminColors.current.onSurface,
        modifier = modifier
            .size(24.dp)
            .graphicsLayer {
                val pulled = if (isNext) -deck.dragOffset else deck.dragOffset
                val amount = if (deck.slide == null) (pulled / skipDistancePx).coerceIn(0f, 1f) else 0f
                alpha = amount * amount
                scaleX = 0.6f + 0.4f * amount
                scaleY = scaleX
            }
    )
}

@Composable
private fun PlayPauseButton(playbackState: PlaybackState, onPlayPause: () -> Unit) {
    val colors = LocalDreaminColors.current
    IconButton(onClick = onPlayPause, modifier = Modifier.size(50.dp)) {
        if (playbackState is PlaybackState.Error) {
            Icon(Icons.Filled.Refresh, contentDescription = "Retry playback", tint = colors.error, modifier = Modifier.size(26.dp))
        } else {
            val showsPause = playbackState == PlaybackState.Playing || playbackState == PlaybackState.Loading
            Box(contentAlignment = Alignment.Center) {
                if (playbackState == PlaybackState.Loading) {
                    CircularProgressIndicator(modifier = Modifier.size(38.dp), color = colors.primary, strokeWidth = 2.dp)
                }
                Icon(
                    imageVector = if (showsPause) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (showsPause) "Pause" else "Play",
                    tint = colors.onSurface,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

/** Lets the content fade out before its end while [isMoving], so nothing is cut off at the play button. */
private fun Modifier.softEndWhile(isMoving: () -> Boolean): Modifier = this
    .graphicsLayer {
        val moving = isMoving()
        clip = moving
        compositingStrategy = if (moving && DEBUG_SOFT) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
    .drawWithContent {
        drawContent()
        println("## draw moving=${isMoving()} size=$size soft=${DEBUG_SOFT}")
        if (isMoving() && DEBUG_SOFT) {
            drawRect(
                Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - SOFT_EDGE.toPx(), endX = size.width),
                blendMode = BlendMode.DstIn
            )
        }
    }

/**
 * The same colour, light enough to be seen on the dark bar. Some covers are nearly black. It is made as
 * bright as its hue allows first and only then mixed with white, so it keeps looking like the cover.
 */
internal fun Color.readableOnDark(): Color {
    if (luminance() >= READABLE_LUMINANCE) return this
    val strongest = maxOf(red, green, blue)
    if (strongest < NO_HUE_BELOW) return Color.White
    val brightest = Color(red / strongest, green / strongest, blue / strongest)
    return lighten(this, brightest) ?: lighten(brightest, Color.White) ?: Color.White
}

private fun lighten(from: Color, to: Color): Color? = (0..LIGHTEN_STEPS).firstNotNullOfOrNull { step ->
    lerp(from, to, step / LIGHTEN_STEPS.toFloat()).takeIf { it.luminance() >= READABLE_LUMINANCE }
}

var DEBUG_SOFT = true
