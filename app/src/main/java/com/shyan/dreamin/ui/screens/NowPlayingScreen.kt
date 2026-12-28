@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.shyan.dreamin.ui.screens

import com.shyan.dreamin.ui.theme.rememberDreaminHaptics

import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.SonicNocturneTypography

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.components.AudioStreamDetailsSheet
import com.shyan.dreamin.ui.components.SoundSettingsSheet
import com.shyan.dreamin.ui.components.FluidMeshGradientBackground
import com.shyan.dreamin.ui.components.AppLight
import com.shyan.dreamin.ui.components.LightAnchors
import com.shyan.dreamin.ui.components.LightPlace
import com.shyan.dreamin.ui.components.LightView
import com.shyan.dreamin.ui.components.staysOnScreen
import com.shyan.dreamin.ui.components.PosterPickerBottomSheet
import com.shyan.dreamin.ui.components.sharedArtwork
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val SEEK_SETTLE_TOLERANCE_MS = 500L
private const val SLEEP_TIMER_TICK_MS = 30_000L
private val DISMISS_DISTANCE = 56.dp
private val DISMISS_VELOCITY = 900.dp
private val SKIP_DISTANCE = 72.dp
private val SKIP_VELOCITY = 900.dp
private val SKIP_TRAVEL = 160.dp
private val QUEUE_OPEN_DISTANCE = 24.dp
private val AURA_PULL_RANGE = 520.dp
private val AURA_FADE_RANGE = 170.dp
private const val SKIP_SONG_WAIT_MS = 400L
private const val SEEK_SETTLE_TIMEOUT_MS = 2_000L
private const val SHEET_PULLED_THRESHOLD_PX = 0.5f
private const val COVER_WIDTH_FRACTION = 0.92f

/** How much the light quietens behind the line being sung. Behind a whole list of lines it goes to 1. */
private const val LYRICS_DIM = 0.62f
private const val LYRICS_LIGHT_MS = 500
private const val LYRICS_GLIDE_MS = 900
private const val WAVES_SCRIM = 0.55f

/**
 * 🎚️ Harmonic Acoustic Waveform Slider with live dancing ripple animation when playing.
 */
@Composable
fun NowPlayingProgressSlider(
    progressFlow: StateFlow<PlaybackProgress>,
    songId: String = "",
    isPlaying: Boolean = true,
    onSeek: (Long) -> Unit,
    activeColor: Color = LocalDreaminColors.current.primary,
    secondaryColor: Color = LocalDreaminColors.current.secondary
) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    val currentOnSeek by rememberUpdatedState(onSeek)
    val playbackProgress by progressFlow.collectAsStateWithLifecycle()
    val currentPositionMs = playbackProgress.currentPositionMs
    val durationMs = playbackProgress.durationMs
    val progress = if (durationMs > 0) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    var isSeeking by remember { mutableStateOf(false) }
    var seekProgress by remember { mutableFloatStateOf(progress) }
    var pendingSeekMs by remember(songId) { mutableStateOf<Long?>(null) }
    val pendingTarget = pendingSeekMs
    LaunchedEffect(currentPositionMs, pendingTarget) {
        if (pendingTarget != null && kotlin.math.abs(currentPositionMs - pendingTarget) <= SEEK_SETTLE_TOLERANCE_MS) {
            pendingSeekMs = null
        }
    }
    LaunchedEffect(pendingTarget) {
        if (pendingTarget != null) {
            kotlinx.coroutines.delay(SEEK_SETTLE_TIMEOUT_MS)
            pendingSeekMs = null
        }
    }
    val displayProgress = when {
        isSeeking -> seekProgress
        pendingTarget != null && durationMs > 0 -> (pendingTarget.toFloat() / durationMs).coerceIn(0f, 1f)
        else -> progress
    }
    val commitSeek: (Float) -> Unit = { fraction ->
        val target = (fraction * durationMs).toLong()
        pendingSeekMs = target
        currentOnSeek(target)
    }

    val clock = com.shyan.dreamin.ui.components.rememberPlaybackClock(isPlaying)

    // Generate 48 deterministic acoustic amplitude bars tailored to songId
    val barCount = 48
    val waveAmplitudes = remember(songId) {
        val seed = (songId.hashCode() and 0xFFFF).toFloat()
        FloatArray(barCount) { i ->
            val norm = i.toFloat() / barCount
            // Acoustic song envelope: intro buildup, chorus drops at ~35% and ~75%, bridge and outro
            val envelope = (sin(norm * Math.PI.toFloat())).coerceIn(0.25f, 1f)
            val wave1 = sin(i * 0.42f + seed * 0.08f) * 0.38f
            val wave2 = cos(i * 0.88f + seed * 0.19f) * 0.28f
            val wave3 = sin(i * 1.75f + seed * 0.45f) * 0.16f
            val raw = 0.52f + wave1 + wave2 + wave3
            (raw * envelope).coerceIn(0.18f, 1.0f)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        val newProgress = (offset.x / size.width).coerceIn(0f, 1f)
                        seekProgress = newProgress
                        haptic.tick()
                        commitSeek(newProgress)
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isSeeking = true
                            seekProgress = (offset.x / size.width).coerceIn(0f, 1f)
                            haptic.tick()
                        },
                        onDragEnd = {
                            commitSeek(seekProgress)
                            isSeeking = false
                            haptic.tick()
                        },
                        onDragCancel = {
                            isSeeking = false
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            seekProgress = (change.position.x / size.width).coerceIn(0f, 1f)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val canvasWidth = size.width
                val canvasHeight = size.height
                val totalGapSpace = canvasWidth * 0.30f
                val spacing = totalGapSpace / (barCount - 1)
                val barWidth = (canvasWidth - totalGapSpace) / barCount
                val maxBarHeight = canvasHeight * 0.88f
                val minBarHeight = 11.dp.toPx()
                val unplayedHeight = 9.5.dp.toPx()

                val activeX = displayProgress * canvasWidth

                for (i in 0 until barCount) {
                    val barX = i * (barWidth + spacing)
                    val baseAmp = waveAmplitudes[i]

                    // Smooth morph factor: 0.0 (unplayed sleek pill) -> 1.0 (played animated wave)
                    val transitionWidth = (barWidth + spacing) * 1.2f
                    val waveFactor = ((activeX - (barX - transitionWidth * 0.3f)) / transitionWidth).coerceIn(0f, 1f)

                    // Live harmonic audio dancing ripple (animates only the played portion)
                    val intensity = clock.intensity
                    val dynamicAmp = if (intensity > 0f && waveFactor > 0f) {
                        val animPhase = clock.phase(periodSeconds = 3.2f)
                        val distFromHead = kotlin.math.abs(i - (displayProgress * barCount))
                        val headBoost = (1f - (distFromHead / 6f).coerceIn(0f, 1f)) * 0.22f
                        val waveOscillation = (sin(animPhase + i * 0.40f) * 0.16f) + (cos(animPhase * 2f + i * 0.25f) * 0.08f)
                        (baseAmp + (waveOscillation + headBoost) * intensity).coerceIn(0.15f, 1.0f)
                    } else {
                        baseAmp
                    }

                    // Morph height from unplayed sleek vertical pill to sculpted acoustic wave
                    val fullWaveHeight = minBarHeight + (maxBarHeight - minBarHeight) * dynamicAmp
                    val barHeight = unplayedHeight + (fullWaveHeight - unplayedHeight) * waveFactor
                    val barY = (canvasHeight - barHeight) / 2f

                    val barColor = if (waveFactor >= 0.99f) {
                        activeColor
                    } else if (waveFactor <= 0.01f) {
                        Color.White.copy(alpha = 0.22f)
                    } else {
                        androidx.compose.ui.graphics.lerp(
                            Color.White.copy(alpha = 0.22f),
                            activeColor,
                            waveFactor
                        )
                    }

                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(barX, barY),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }

                // Glowing Neon Scrubber Bead at current position
                val minThumbX = 5.dp.toPx()
                val maxThumbX = (canvasWidth - minThumbX).coerceAtLeast(minThumbX)
                val thumbX = activeX.coerceIn(minThumbX, maxThumbX)
                val thumbY = canvasHeight / 2f

                // Outer ambient halo glow (pulsing when playing)
                val haloRadiusPx = (7.5f + 3f * clock.intensity * clock.wave(periodSeconds = 4f)).dp.toPx()
                drawCircle(
                    color = activeColor.copy(alpha = 0.38f),
                    radius = haloRadiusPx,
                    center = Offset(thumbX, thumbY)
                )
                // Inner bright bead
                drawCircle(
                    color = Color.White,
                    radius = 4.5.dp.toPx(),
                    center = Offset(thumbX, thumbY)
                )
            }
        }

        val displayedPositionMs = when {
            isSeeking -> (seekProgress * durationMs).toLong()
            pendingTarget != null -> pendingTarget
            else -> currentPositionMs
        }
        val currentSecondMs = (displayedPositionMs.coerceAtLeast(0L) / 1000L) * 1000L

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RollingTimeText(
                timeMs = currentSecondMs,
                color = Color.White.copy(alpha = 0.70f),
                fontSize = SonicNocturneTypography.bodySmall.fontSize,
                fontWeight = FontWeight.Medium,
                animate = !isSeeking
            )

            RollingTimeText(
                timeMs = durationMs,
                color = Color.White.copy(alpha = 0.70f),
                fontSize = SonicNocturneTypography.bodySmall.fontSize,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * ⏱️ Track position and duration. Each digit rolls up when it changes; while [animate] is false
 * (for example while the user scrubs) the text simply updates.
 */
@Composable
fun RollingTimeText(
    timeMs: Long,
    color: Color,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.sp,
    fontWeight: FontWeight = FontWeight.Medium,
    modifier: Modifier = Modifier,
    animate: Boolean = true
) {
    val text = formatDuration(timeMs)
    val style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
    if (!animate) {
        Text(text = text, color = color, fontSize = fontSize, fontWeight = fontWeight, style = style, modifier = modifier)
        return
    }
    Row(modifier = modifier.clearAndSetSemantics { contentDescription = text }) {
        text.forEachIndexed { index, character ->
            // Slots are keyed from the right, so digits keep their place when 9:59 becomes 10:00.
            key(text.length - index) {
                AnimatedContent(
                    targetState = character,
                    transitionSpec = {
                        if (initialState.isDigit() && targetState.isDigit()) {
                            (slideInVertically(tween(DreaminMotion.DurationShort)) { it / 2 } + fadeIn(tween(DreaminMotion.DurationShort))) togetherWith
                                (slideOutVertically(tween(DreaminMotion.DurationShort)) { -it / 2 } + fadeOut(tween(DreaminMotion.DurationShort)))
                        } else {
                            EnterTransition.None togetherWith ExitTransition.None
                        }
                    },
                    label = "rolling_time_digit"
                ) { shown ->
                    Text(text = shown.toString(), color = color, fontSize = fontSize, fontWeight = fontWeight, style = style)
                }
            }
        }
    }
}

/**
 * 🌌 Redesigned Full-Screen Now Playing Screen.
 *
 * Precisely matches design reference Screenshot 1:
 * - Full-screen fluid animated liquid mesh gradient background across entire display.
 * - Centered "Now playing" and song title header.
 * - Large 1:1 rounded artwork card (~315dp) with ambient dominant glow & horizontal skip gestures.
 * - Bold title, artist, circular 3-dots More and Heart Favorite buttons.
 * - Sleek progress slider with "0:00", dynamic "OPUS • 142 kbps" codec pill, and total duration.
 * - Double-triangle skip controls and solid white circular play/pause button.
 * - Bottom action bar: Queue button (smoothly slides to QueueScreen), Speaker/Timer pill, Lyrics button.
 */
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    progressFlow: StateFlow<PlaybackProgress>,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onSetSleepTimerEndOfSong: () -> Unit = {},
    onCancelSleepTimer: () -> Unit,
    onSongSelect: (Int, Song) -> Unit,
    onAddToPlaylist: (Long) -> Unit = {},
    onCreatePlaylist: (String, android.net.Uri?) -> Unit = { _, _ -> },
    onRemoveFromQueue: (Int, Song, Boolean) -> Unit = { _, _, _ -> },
    onRestoreToQueue: (Song, Int, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onPlayNextFromQueue: (Song) -> Unit = {},
    onAddSongToPlaylist: (Song, Long) -> Unit = { _, _ -> },
    onClearQueue: () -> Unit = {},
    onReorderQueue: (Int, Int) -> Unit = { _, _ -> },
    onSaveQueueAsPlaylist: (String) -> Unit = {},
    onToggleLyrics: () -> Unit = {},
    onRetryLyrics: () -> Unit = {},
    onDownload: (Song) -> Unit = {},
    onDeleteDownload: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onUpdateSongArtwork: ((Song, String) -> Unit)? = null,
    skipEvents: kotlinx.coroutines.flow.Flow<com.shyan.dreamin.data.queue.SkipEvent> = kotlinx.coroutines.flow.emptyFlow(),
    onShowMessage: (com.shyan.dreamin.viewmodel.UiMessage) -> Unit = {},
    onSheetPulledChange: (Boolean) -> Unit = {},
    onToggleLightBackground: () -> Unit = {},
    light: AppLight? = null,
    isLightAvailable: Boolean = true,
    onBack: () -> Unit = {}
) {
    val pagerState = rememberPagerState(pageCount = { 2 })
    val scope = rememberCoroutineScope()
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    var showPosterPicker by remember { mutableStateOf(false) }
    var showAudioStreamDetailsSheet by remember { mutableStateOf(false) }
    var showSoundSettingsSheet by remember { mutableStateOf(false) }

    val song = state.currentSong
    val colors = LocalDreaminColors.current
    // Follows the finger synchronously during pull to dismiss and settles with a spring.
    val swipeOffsetY = com.shyan.dreamin.ui.components.rememberDragOffset()
    val currentOnSheetPulledChange by rememberUpdatedState(onSheetPulledChange)
    LaunchedEffect(swipeOffsetY) {
        snapshotFlow { swipeOffsetY.value > SHEET_PULLED_THRESHOLD_PX }
            .distinctUntilChanged()
            .collect { pulled -> currentOnSheetPulledChange(pulled) }
    }
    DisposableEffect(Unit) {
        onDispose { currentOnSheetPulledChange(false) }
    }

    val motionDensity = LocalDensity.current
    val dismissThresholdPx = with(motionDensity) { DISMISS_DISTANCE.toPx() }
    val dismissVelocityPx = with(motionDensity) { DISMISS_VELOCITY.toPx() }
    val skipThresholdPx = with(motionDensity) { SKIP_DISTANCE.toPx() }
    val skipVelocityPx = with(motionDensity) { SKIP_VELOCITY.toPx() }
    val skipTravelPx = with(motionDensity) { SKIP_TRAVEL.toPx() }
    val queueOpenDistancePx = with(motionDensity) { QUEUE_OPEN_DISTANCE.toPx() }
    val handleDismiss: () -> Unit = remember(onBack) { { onBack() } }

    val sheetTargetState = com.shyan.dreamin.ui.components.LocalArtworkVisibilityScope.current?.transition?.targetState
    LaunchedEffect(sheetTargetState) {
        if (sheetTargetState == androidx.compose.animation.EnterExitState.Visible && swipeOffsetY.value != 0f) {
            swipeOffsetY.snapTo(0f)
        }
    }

    LaunchedEffect(Unit) {
        swipeOffsetY.snapTo(0f)
        if (pagerState.currentPage != 0) {
            pagerState.scrollToPage(0)
        }
    }

    BackHandler(enabled = true) {
        if (pagerState.currentPage > 0) {
            scope.launch {
                pagerState.animateScrollToPage(
                    page = 0,
                    animationSpec = DreaminMotion.standard()
                )
            }
        } else {
            handleDismiss()
        }
    }

    val animatedDominant by animateColorAsState(
        targetValue = Color(state.dominantColor),
        animationSpec = tween(DreaminMotion.DurationAmbient, easing = FastOutSlowInEasing),
        label = "mesh_dominant"
    )
    val animatedSecondary by animateColorAsState(
        targetValue = Color(state.secondaryColor),
        animationSpec = tween(DreaminMotion.DurationAmbient, easing = FastOutSlowInEasing),
        label = "mesh_secondary"
    )

    val artworkScope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    // Every tap on the heart restarts the burst from where it is, instead of being ignored.
    var heartBurstCount by remember { mutableIntStateOf(0) }
    val heartScale = remember { Animatable(0f) }
    val heartVisible by remember { derivedStateOf { heartScale.value > 0f } }
    val haptic = rememberDreaminHaptics()
    val heartPop = com.shyan.dreamin.ui.components.rememberLikePop(haptic)
    val latestIsFavorite by rememberUpdatedState(state.currentSongIsFavorite)

    LaunchedEffect(heartBurstCount) {
        if (heartBurstCount > 0) {
            if (heartScale.value < 0.6f) heartScale.snapTo(0.6f)
            heartScale.animateTo(1.12f, DreaminMotion.standard())
            heartScale.animateTo(0f, tween(DreaminMotion.DurationMedium))
        }
    }

    val triggerFavoriteWithAnim = remember(onToggleFavorite, heartPop) {
        {
            heartPop.play(liked = !latestIsFavorite)
            onToggleFavorite()
        }
    }

    val triggerNextAnimated: () -> Unit = remember(onNext) { { onNext() } }
    val triggerPreviousAnimated: () -> Unit = remember(onPrevious) { { onPrevious() } }

    val covers = remember(skipTravelPx) {
        com.shyan.dreamin.ui.components.CoverDeck(song?.id, song?.displayArtworkUrl, state.currentQueueIndex, skipTravelPx)
    }
    val settleJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val settleCover: (Long) -> Unit = remember(covers, artworkScope) {
        { waitMs ->
            settleJob[0]?.cancel()
            settleJob[0] = artworkScope.launch {
                kotlinx.coroutines.delay(waitMs)
                covers.settle()
            }
        }
    }

    LaunchedEffect(skipEvents, covers) {
        skipEvents.collect { event ->
            covers.announce(event)
            // The new song slides in as soon as it is known. If there is none, the cover goes back.
            settleCover(if (event.changedTrack) SKIP_SONG_WAIT_MS else 0L)
        }
    }

    // Runs with the frame that brings the new song, not one frame later.
    SideEffect { covers.show(song?.id, song?.displayArtworkUrl, state.currentQueueIndex, state.queue.size) }

    val coverSlide = covers.slide
    LaunchedEffect(coverSlide) { if (coverSlide != null) covers.play(coverSlide) }

    val nowPlayingNestedScrollConnection = remember(onBack) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // If user drags upward while already pulled down, consume to restore swipeOffsetY back to 0
                if (available.y < 0f && swipeOffsetY.value > 0f) {
                    val consumedY = swipeOffsetY.dragBy(available.y, min = 0f)
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // When on page 0 and user pulls downward (cannot scroll up further in pager)
                if (source == NestedScrollSource.UserInput && available.y > 0f && pagerState.currentPage == 0) {
                    swipeOffsetY.dragBy(available.y * 0.75f, min = 0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pagerState.currentPage == 0 && (swipeOffsetY.value > dismissThresholdPx || (available.y > dismissVelocityPx && swipeOffsetY.value > dismissThresholdPx / 4f))) {
                    handleDismiss()
                    return available
                } else if (swipeOffsetY.value > 0f) {
                    swipeOffsetY.animateTo(0f, DreaminMotion.standard())
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    // Where the cover and the title are, so the light can start at the cover and stay quiet behind
    // text. Measured only while Now Playing is at rest, not while the queue is being pulled up.
    val lightAnchors = light?.anchors ?: remember { LightAnchors() }
    val screenCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val measureForLight: (LayoutCoordinates, (androidx.compose.ui.geometry.Rect, Float) -> Unit) -> Unit =
        remember(pagerState) {
            { coordinates, onMeasured ->
                val screen = screenCoordinates[0]
                val atRest = pagerState.currentPage == 0 && pagerState.currentPageOffsetFraction == 0f
                if (screen != null && screen.isAttached && coordinates.isAttached && screen.size.width > 0 && atRest) {
                    onMeasured(screen.localBoundingBoxOf(coordinates, clipBounds = false), screen.size.width.toFloat())
                }
            }
        }
    val lyricsBrowsing = remember { LyricsBrowsing() }
    val lyricsShown = animateFloatAsState(
        targetValue = if (state.isLyricsViewOpen) 1f else 0f,
        animationSpec = tween(DreaminMotion.DurationLong),
        label = "lyrics_shown"
    )
    val isPageHidden by remember { derivedStateOf { lyricsShown.value >= 1f } }
    val lyricsPage = remember(state.lyricsState) { state.lyricsState.toPage() }
    val hasWords = state.isLyricsViewOpen && lyricsPage != LyricsPage.Missing
    val lyricsDim = animateFloatAsState(
        targetValue = if (!hasWords) 0f else if (lyricsPage is LyricsPage.Untimed || lyricsBrowsing.isActive) 1f else LYRICS_DIM,
        animationSpec = tween(LYRICS_LIGHT_MS),
        label = "lyrics_light_dim"
    )
    val lyricsReading = animateFloatAsState(if (hasWords) 1f else 0f, tween(LYRICS_LIGHT_MS), label = "lyrics_light_reading")
    val lyricsGlide = animateFloatAsState(
        targetValue = if (state.isLyricsViewOpen) 1f else 0f,
        animationSpec = tween(LYRICS_GLIDE_MS, easing = FastOutSlowInEasing),
        label = "lyrics_light_glide"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = swipeOffsetY.value.coerceAtLeast(0f)
            }
            // Inside the layer that moves the page, so pulling the page down does not move the light in it.
            .onGloballyPositioned { screenCoordinates[0] = it }
            .background(colors.background)
    ) {
        // 🌌 Full-screen animated background spanning both pages: glass light, or the liquid mesh
        if (light != null) {
            val dimLight = remember(pagerState) {
                { maxOf(lyricsDim.value, pagerState.currentPage + pagerState.currentPageOffsetFraction) }
            }
            val readingLight = remember { { lyricsReading.value } }
            val glideLight = remember { { lyricsGlide.value } }
            SideEffect {
                light.dim = dimLight
                light.reading = readingLight
                light.glide = glideLight
            }
            // The light keeps its place on the screen while the page slides over it, so it is the same
            // light that rose from the bottom bar a moment ago.
            Box(Modifier.fillMaxSize().clipToBounds()) {
                LightView(light, LightPlace.NowPlaying, Modifier.staysOnScreen { swipeOffsetY.value.coerceAtLeast(0f) })
            }
        } else {
            FluidMeshGradientBackground(
                dominantColor = Color(state.dominantColor),
                secondaryColor = Color(state.secondaryColor),
                accentColor = Color(state.accentColor),
                backgroundColor = colors.background,
                isPlaying = state.playbackState is PlaybackState.Playing,
                isHeaderMode = false
            )
        }

        // 🌑 Smooth Non-Aggressive Queue Dimming Scrim Layer
        // Gently dims the background brightness as the user navigates towards the Queue screen.
        // Reading pager progress inside graphicsLayer executes entirely in the Draw phase,
        // ensuring zero recompositions and 120 FPS fluid gestures without any harsh visual cuts.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val progress = (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                    // The moving waves are brighter than the glass light, which quietens itself behind lyrics.
                    alpha = maxOf(progress * 0.40f, if (light == null) lyricsShown.value * WAVES_SCRIM else 0f)
                }
                .background(Color.Black)
        )

        // Once the lyrics cover it, the page below is not drawn at all.
        if (!isPageHidden) {
            VerticalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - lyricsShown.value }
                    .nestedScroll(nowPlayingNestedScrollConnection),
                key = { page -> if (page == 0) "now_playing" else "queue" }
            ) { page ->
                if (page == 0) {
                    // Main Now Playing View
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // 1. Header with Collapse Arrow on Top Left + Centered Drag handle & Title
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 4.dp)
                        ) {
                            IconButton(
                                onClick = handleDismiss,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Collapse now playing",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(28.dp)
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 48.dp)
                                    .pointerInput(Unit) {
                                        detectVerticalDragGestures(
                                            onDragEnd = {
                                                if (swipeOffsetY.value > dismissThresholdPx) {
                                                    handleDismiss()
                                                } else {
                                                    scope.launch {
                                                        swipeOffsetY.animateTo(0f, DreaminMotion.smooth())
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                scope.launch {
                                                    swipeOffsetY.animateTo(0f, DreaminMotion.smooth())
                                                }
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                if (dragAmount > 0f || swipeOffsetY.value > 0f) {
                                                    change.consume()
                                                    swipeOffsetY.dragBy(dragAmount, min = 0f)
                                                }
                                            }
                                        )
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(36.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color.White.copy(alpha = 0.35f))
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = song?.album?.takeIf { it.isNotBlank() } ?: "Now playing",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // ⏱️ Sleep Timer in Top Right (clean icon, no pill background)
                            val isTimerActive = state.sleepTimerEndMs != null || state.sleepTimerEndOfSong
                            val timerText by produceState<String?>(initialValue = null, state.sleepTimerEndMs, state.sleepTimerEndOfSong) {
                                if (state.sleepTimerEndOfSong) {
                                    value = "End"
                                    return@produceState
                                }
                                val endMs = state.sleepTimerEndMs
                                while (endMs != null) {
                                    val remainingMins = ((endMs - System.currentTimeMillis() + 59_999L) / 60_000L).coerceAtLeast(0L)
                                    value = "${remainingMins}m"
                                    kotlinx.coroutines.delay(SLEEP_TIMER_TICK_MS)
                                }
                                value = null
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(bounded = false, color = Color.White.copy(alpha = 0.35f), radius = 22.dp)
                                    ) {
                                        showSleepTimerDialog = true
                                    }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Timer,
                                        contentDescription = "Sleep timer",
                                        tint = if (isTimerActive) colors.primary else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(24.dp)
                                    )
                                    timerText?.let { label ->
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.primary
                                        )
                                    }
                                }
                            }
                        }

                        // 2. Center View: 1:1 Large Rounded Artwork (or Synced Lyrics overlay)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .onGloballyPositioned { coordinates ->
                                    measureForLight(coordinates) { bounds, screenWidth ->
                                        lightAnchors.moveCover(bounds.center.x / screenWidth, bounds.center.y / screenWidth)
                                        lightAnchors.coverSize =
                                            minOf(bounds.width * COVER_WIDTH_FRACTION, bounds.height).coerceAtLeast(1f) / screenWidth
                                        lightAnchors.headerY = bounds.top / screenWidth
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            // 3D Floating Artwork with Perspective Tilt, Dynamic Sheen & Breathing Aura
                            val auraClock = com.shyan.dreamin.ui.components.rememberPlaybackClock(
                                isPlaying = state.playbackState is PlaybackState.Playing
                            )
                            val auraPullRangePx = with(motionDensity) { AURA_PULL_RANGE.toPx() }
                            val auraFadeRangePx = with(motionDensity) { AURA_FADE_RANGE.toPx() }

                            Box(
                                modifier = Modifier
                                    .sharedArtwork(song?.id)
                                    .fillMaxWidth(COVER_WIDTH_FRACTION)
                                    .aspectRatio(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                // 🌟 Breathing Ambient Radial Glow Aura (Zero-GPU-Blur Diffused Radial Gradient)
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize(1.08f)
                                        .graphicsLayer {
                                            val pullY = swipeOffsetY.value
                                            val breath = auraClock.wave(periodSeconds = 5.2f)
                                            val auraScale = 1f + 0.06f * auraClock.intensity * breath
                                            val auraAlpha = 0.32f + auraClock.intensity * (0.03f + 0.30f * breath)
                                            val auraPullScale = (1f - (pullY / auraPullRangePx)).coerceIn(0.7f, 1f)
                                            scaleX = auraScale * auraPullScale
                                            scaleY = auraScale * auraPullScale
                                            alpha = (auraAlpha * (1f - (pullY / auraFadeRangePx))).coerceIn(0f, 1f)
                                        }
                                        .background(
                                            Brush.radialGradient(
                                                colorStops = arrayOf(
                                                    0.00f to animatedDominant.copy(alpha = 0.65f),
                                                    0.35f to animatedDominant.copy(alpha = 0.38f),
                                                    0.65f to animatedSecondary.copy(alpha = 0.16f),
                                                    1.00f to Color.Transparent
                                                )
                                            ),
                                            CircleShape
                                        )
                                )

                                val artworkShape = remember { DreaminShapes.xl }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(onNext, onPrevious, onBack, skipThresholdPx) {
                                            var dragMode: Int = 0
                                            var accumulatedX = 0f
                                            var accumulatedY = 0f
                                            val slop = viewConfiguration.touchSlop
                                            val velocityTracker = VelocityTracker()

                                            detectDragGestures(
                                                onDragStart = {
                                                    dragMode = 0
                                                    accumulatedX = 0f
                                                    accumulatedY = 0f
                                                    velocityTracker.resetTracking()
                                                },
                                                onDragEnd = {
                                                    val velocity = velocityTracker.calculateVelocity()
                                                    if (dragMode == 1) {
                                                        val result = com.shyan.dreamin.ui.components.swipeResult(
                                                            offset = covers.dragOffset,
                                                            velocity = velocity.x,
                                                            skipDistance = skipThresholdPx,
                                                            skipVelocity = skipVelocityPx
                                                        )
                                                        when (result) {
                                                            com.shyan.dreamin.data.queue.SkipDirection.NEXT -> triggerNextAnimated()
                                                            com.shyan.dreamin.data.queue.SkipDirection.PREVIOUS -> triggerPreviousAnimated()
                                                            null -> settleCover(0L)
                                                        }
                                                    } else if (dragMode == 2) {
                                                        if (swipeOffsetY.value > dismissThresholdPx || velocity.y > dismissVelocityPx) {
                                                            handleDismiss()
                                                        } else {
                                                            scope.launch {
                                                                swipeOffsetY.animateTo(0f, DreaminMotion.standard())
                                                            }
                                                        }
                                                    } else if (dragMode == 3 && accumulatedY < -queueOpenDistancePx) {
                                                        scope.launch {
                                                            pagerState.animateScrollToPage(
                                                                page = 1,
                                                                animationSpec = DreaminMotion.standard()
                                                            )
                                                        }
                                                    }
                                                    dragMode = 0
                                                },
                                                onDragCancel = {
                                                    settleCover(0L)
                                                    scope.launch {
                                                        swipeOffsetY.animateTo(0f, DreaminMotion.standard())
                                                    }
                                                    dragMode = 0
                                                },
                                                onDrag = { change, dragAmount ->
                                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                                    if (dragMode == 0) {
                                                        accumulatedX += dragAmount.x
                                                        accumulatedY += dragAmount.y
                                                        if (kotlin.math.abs(accumulatedX) > slop || kotlin.math.abs(accumulatedY) > slop) {
                                                            if (kotlin.math.abs(accumulatedX) > kotlin.math.abs(accumulatedY)) {
                                                                dragMode = 1
                                                                settleJob[0]?.cancel()
                                                                covers.grab()
                                                            } else if (accumulatedY > 0f) {
                                                                dragMode = 2
                                                            } else {
                                                                dragMode = 3
                                                            }
                                                        }
                                                    }

                                                    when (dragMode) {
                                                        1 -> {
                                                            change.consume()
                                                            covers.dragBy(dragAmount.x, skipThresholdPx)
                                                        }
                                                        2 -> {
                                                            if (dragAmount.y > 0f || swipeOffsetY.value > 0f) {
                                                                change.consume()
                                                                swipeOffsetY.dragBy(dragAmount.y, min = 0f)
                                                            }
                                                        }
                                                        3 -> {
                                                            change.consume()
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                        .combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = {},
                                            onLongClick = {
                                                showPosterPicker = true
                                            },
                                            onDoubleClick = {
                                                if (!state.currentSongIsFavorite) triggerFavoriteWithAnim()
                                                else haptic.confirm()
                                                heartBurstCount++
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    covers.visible.forEach { cover ->
                                        // The key keeps a cover's loaded image while it turns from the
                                        // one that arrives into the one that leaves.
                                        key(cover) {
                                            val isLeaving = cover !== covers.card
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .graphicsLayer {
                                                        // Tilt and squash are tuned in design pixels, so they feel
                                                        // the same on every screen density.
                                                        val k = this.density / com.shyan.dreamin.ui.components.DESIGN_DENSITY
                                                        val offsetX = covers.offsetOf(cover)
                                                        val dragX = offsetX / k
                                                        val pullY = swipeOffsetY.value / k
                                                        translationX = offsetX
                                                        rotationZ = (dragX / 20f).coerceIn(-10f, 10f)
                                                        rotationY = (-dragX / 8f).coerceIn(-22f, 22f)
                                                        rotationX = (pullY / 12f).coerceIn(0f, 18f)
                                                        val dynamicScale = (1f - (kotlin.math.abs(dragX) / 1100f) - (pullY / 1200f)).coerceIn(0.84f, 1f)
                                                        scaleX = dynamicScale
                                                        scaleY = dynamicScale
                                                        alpha = covers.alphaOf(cover)
                                                        cameraDistance = 16f * density
                                                        transformOrigin = TransformOrigin.Center
                                                        shape = artworkShape
                                                        clip = true
                                                        shadowElevation = 24f * k
                                                        compositingStrategy = CompositingStrategy.Auto
                                                    }
                                                    .drawWithContent {
                                                        drawContent()
                                                        val k = this.density / com.shyan.dreamin.ui.components.DESIGN_DENSITY
                                                        val dragX = covers.offsetOf(cover) / k
                                                        val pullY = swipeOffsetY.value / k
                                                        val sheenOffset = (dragX * 2.2f + pullY * 1.5f).coerceIn(-400f, 400f) * k
                                                        val sheenAlpha = (kotlin.math.abs(dragX) / 100f + (pullY / 300f)).coerceIn(0f, 0.48f)
                                                        val borderAlpha = (0.14f + (kotlin.math.abs(dragX) / 350f) + (pullY / 800f)).coerceIn(0.14f, 0.52f)

                                                        // Draw smooth border in Draw Phase
                                                        drawOutline(
                                                            outline = artworkShape.createOutline(size, layoutDirection, this),
                                                            color = Color.White.copy(alpha = borderAlpha),
                                                            style = Stroke(width = 1.5.dp.toPx())
                                                        )

                                                        // 🎚️ Holographic Vinyl Specular Sheen in Draw Phase
                                                        if (sheenAlpha > 0.005f) {
                                                            drawRect(
                                                                brush = Brush.linearGradient(
                                                                    colors = listOf(
                                                                        Color.Transparent,
                                                                        colors.sheenWarm.copy(alpha = sheenAlpha * 0.32f),
                                                                        Color.White.copy(alpha = sheenAlpha * 0.65f),
                                                                        colors.sheenCool.copy(alpha = sheenAlpha * 0.32f),
                                                                        Color.Transparent
                                                                    ),
                                                                    start = Offset(sheenOffset - 100f * k, -50f * k),
                                                                    end = Offset(sheenOffset + 240f * k, 320f * k)
                                                                )
                                                            )
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AnimatedContent(
                                                    targetState = cover.url,
                                                    transitionSpec = {
                                                        fadeIn(animationSpec = tween(DreaminMotion.DurationMedium)) togetherWith fadeOut(animationSpec = tween(DreaminMotion.DurationShort))
                                                    },
                                                    label = "artwork_cinematic_transition"
                                                ) { url ->
                                                    AsyncImage(
                                                        model = url,
                                                        contentDescription = if (isLeaving) null else song?.displayTitle,
                                                        modifier = Modifier.fillMaxSize(),
                                                        contentScale = ContentScale.Crop
                                                    )
                                                }

                                                if (heartVisible && !isLeaving) {
                                                    Icon(
                                                        imageVector = Icons.Filled.Favorite,
                                                        contentDescription = null,
                                                        tint = Color.White,
                                                        modifier = Modifier
                                                            .size(72.dp)
                                                            .graphicsLayer {
                                                                val heart = heartScale.value
                                                                scaleX = heart
                                                                scaleY = heart
                                                                alpha = heart.coerceIn(0f, 1f)
                                                            }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Track Info Row (Song Title, Artist, 3-dots, Heart)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = (-24).dp)
                                .onGloballyPositioned { coordinates ->
                                    measureForLight(coordinates) { bounds, screenWidth ->
                                        lightAnchors.textY = bounds.top / screenWidth
                                    }
                                }
                                .padding(bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song?.displayTitle ?: "Nothing playing",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = song?.artist ?: "Dreamin",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color.White.copy(alpha = 0.65f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable {
                                        song?.artist?.let { onArtistClick(it) }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            // Three dots circular frosted button
                            var showOptionsMenu by remember { mutableStateOf(false) }
                            Box {
                                IconButton(
                                    onClick = { showOptionsMenu = true },
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.12f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = "More options",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                SongOptionsMenu(
                                    expanded = showOptionsMenu,
                                    onDismiss = { showOptionsMenu = false },
                                    actions = listOfNotNull(
                                        SongMenuActions.addToPlaylist { showPlaylistPicker = true },
                                        if (onUpdateSongArtwork != null && song != null) SongMenuActions.changePoster { showPosterPicker = true } else null,
                                        SongMenuActions.soundSettings { showSoundSettingsSheet = true },
                                        SongMenuActions.streamDetails { showAudioStreamDetailsSheet = true },
                                        if (isLightAvailable) SongMenuActions.lightBackground(state.lightBackgroundEnabled, onToggleLightBackground) else null
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            // Heart Favorite circular frosted button with tactile spring animation
                            val isFav = state.currentSongIsFavorite
                            val favBgColor by animateColorAsState(
                                targetValue = if (isFav) colors.primary.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.12f),
                                animationSpec = DreaminMotion.smooth(),
                                label = "fav_bg_color"
                            )
                            val favIconColor by animateColorAsState(
                                targetValue = if (isFav) colors.primary else Color.White,
                                animationSpec = DreaminMotion.smooth(),
                                label = "fav_icon_color"
                            )

                            IconButton(
                                onClick = triggerFavoriteWithAnim,
                                modifier = Modifier
                                    .size(44.dp)
                                    .graphicsLayer {
                                        scaleX = heartPop.value
                                        scaleY = heartPop.value
                                    }
                                    .clip(CircleShape)
                                    .background(favBgColor)
                            ) {
                                AnimatedContent(
                                    targetState = isFav,
                                    transitionSpec = {
                                        (scaleIn(DreaminMotion.smooth()) + fadeIn(tween(DreaminMotion.DurationShort)))
                                            .togetherWith(scaleOut(tween(DreaminMotion.DurationInstant)) + fadeOut(tween(DreaminMotion.DurationInstant)))
                                    },
                                    label = "fav_icon_morph"
                                ) { fav ->
                                    Icon(
                                        imageVector = if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                        contentDescription = if (fav) "Remove from favorites" else "Add to favorites",
                                        tint = favIconColor,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }

                        // 4. Harmonic Acoustic Waveform Slider with live dancing ripple animation
                        NowPlayingProgressSlider(
                            progressFlow = progressFlow,
                            songId = state.currentSong?.id.orEmpty(),
                            isPlaying = state.playbackState is PlaybackState.Playing,
                            onSeek = onSeek,
                            activeColor = animatedDominant,
                            secondaryColor = animatedSecondary
                        )

                        val isLoading = state.playbackState == PlaybackState.Loading
                        val isPlaying = state.playbackState is PlaybackState.Playing
                        val isError = state.playbackState is PlaybackState.Error

                        // 6. Playback Controls Row (Skip Previous, Dynamic Play/Pause, Skip Next)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            // Skip Previous (Double Triangle)
                            IconButton(
                                onClick = { triggerPreviousAnimated() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipPrevious,
                                    contentDescription = "Previous",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }

                            // Dynamic Color Play / Pause Button with tactile spring & morph animation
                            val playInteraction = remember { MutableInteractionSource() }
                            val isPlayPressed by playInteraction.collectIsPressedAsState()
                            val playScale by animateFloatAsState(
                                targetValue = when {
                                    isPlayPressed -> 0.94f
                                    isLoading -> 0.95f
                                    isPlaying -> 1.02f
                                    else -> 1.0f
                                },
                                animationSpec = DreaminMotion.smooth(),
                                label = "hero_play_scale"
                            )
                            val playShadow by animateDpAsState(
                                targetValue = if (isPlayPressed) 6.dp else 18.dp,
                                animationSpec = DreaminMotion.smooth(),
                                label = "hero_play_shadow"
                            )
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .graphicsLayer {
                                        scaleX = playScale
                                        scaleY = playScale
                                        shadowElevation = playShadow.toPx()
                                        shape = CircleShape
                                        clip = false
                                    }
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(animatedDominant, animatedSecondary)
                                        )
                                    )
                                    .clickable(
                                        interactionSource = playInteraction,
                                        indication = ripple(bounded = false, color = Color.White.copy(alpha = 0.45f), radius = 36.dp),
                                        onClick = onPlayPause
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(64.dp),
                                        color = Color.White.copy(alpha = 0.85f),
                                        strokeWidth = 2.5.dp
                                    )
                                }
                                if (isError) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Retry playback",
                                        tint = Color.White,
                                        modifier = Modifier.size(36.dp)
                                    )
                                } else {
                                    AnimatedContent(
                                        targetState = isPlaying || isLoading,
                                        transitionSpec = {
                                            (scaleIn(DreaminMotion.smooth()) + fadeIn(tween(DreaminMotion.DurationShort)))
                                                .togetherWith(scaleOut(tween(DreaminMotion.DurationInstant)) + fadeOut(tween(DreaminMotion.DurationInstant)))
                                        },
                                        label = "play_pause_morph"
                                    ) { playing ->
                                        Icon(
                                            imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = if (playing) "Pause" else "Play",
                                            tint = Color.White,
                                            modifier = Modifier.size(38.dp)
                                        )
                                    }
                                }
                            }

                            // Skip Next (Double Triangle)
                            IconButton(
                                onClick = { triggerNextAnimated() },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = "Next",
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        // 7. Bottom Action Bar (Queue Icon, Download Icon, Lyrics Icon)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            // Queue Button (Scrolls down to Queue Screen below)
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        pagerState.animateScrollToPage(
                                            page = 1,
                                            animationSpec = DreaminMotion.standard()
                                        )
                                    }
                                },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                                    contentDescription = "Queue",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }

                            DownloadButton(
                                isDownloaded = song != null && state.downloads.contains(song),
                                isDownloading = song != null && song.id in state.downloadingSongIds,
                                enabled = song != null,
                                downloadedTint = colors.primary,
                                onClick = { song?.let(onDownload) }
                            )

                            // Lyrics Button
                            IconButton(
                                onClick = onToggleLyrics,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FormatQuote,
                                    contentDescription = "Lyrics",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                } else {
                    // Queue Screen (Page 1 - visible directly below Now Playing upon scrolling)
                    QueueScreen(
                        state = state,
                        progressFlow = progressFlow,
                        onSongClick = onSongSelect,
                        onTogglePlayPause = onPlayPause,
                        onRemoveFromQueue = onRemoveFromQueue,
                        onRestoreToQueue = onRestoreToQueue,
                        onReorderQueue = onReorderQueue,
                        onClearUpcoming = onClearQueue,
                        onToggleShuffle = onToggleShuffle,
                        onToggleRepeat = onToggleRepeat,
                        onToggleFavorite = onToggleFavorite,
                        onAddToPlaylist = onAddSongToPlaylist,
                        onPlayNext = onPlayNextFromQueue,
                        onSaveQueueAsPlaylist = onSaveQueueAsPlaylist,
                        onShowMessage = onShowMessage,
                        onBack = {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    page = 0,
                                    animationSpec = DreaminMotion.standard()
                                )
                            }
                        },
                        backHandlerEnabled = pagerState.currentPage == 1,
                        modifier = Modifier.fillMaxSize(),
                        backgroundColor = Color.Transparent
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = state.isLyricsViewOpen,
            enter = fadeIn(tween(DreaminMotion.DurationLong)),
            exit = fadeOut(tween(DreaminMotion.DurationMedium))
        ) {
            LyricsScreen(
                song = song,
                lyricsState = state.lyricsState,
                browsing = lyricsBrowsing,
                progressFlow = progressFlow,
                playbackState = state.playbackState,
                dominantColor = animatedDominant,
                secondaryColor = animatedSecondary,
                onSeek = onSeek,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onRetry = onRetryLyrics,
                onClose = onToggleLyrics
            )
            BackHandler { onToggleLyrics() }
        }
    }

    // Sheets & Dialogs
    if (showSoundSettingsSheet) {
        SoundSettingsSheet(onDismiss = { showSoundSettingsSheet = false })
    }

    if (showAudioStreamDetailsSheet) {
        AudioStreamDetailsSheet(
            state = state,
            song = song,
            onDismiss = { showAudioStreamDetailsSheet = false }
        )
    }

    if (showPosterPicker && song != null && onUpdateSongArtwork != null) {
        PosterPickerBottomSheet(
            song = song,
            onDismiss = { showPosterPicker = false },
            onPosterSelected = { poster ->
                onUpdateSongArtwork(song, poster)
                showPosterPicker = false
            }
        )
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            currentEndMs = state.sleepTimerEndMs,
            isEndOfSongActive = state.sleepTimerEndOfSong,
            onSetMinutes = { mins ->
                onSetSleepTimer(mins)
                showSleepTimerDialog = false
            },
            onSetEndOfSong = {
                onSetSleepTimerEndOfSong()
                showSleepTimerDialog = false
            },
            onCancel = {
                onCancelSleepTimer()
                showSleepTimerDialog = false
            },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showPlaylistPicker && song != null) {
        AddToPlaylistSheet(
            song = song,
            playlists = state.playlists,
            onDismiss = { showPlaylistPicker = false },
            onSelect = onAddToPlaylist
        )
    }
}

/**
 * 🎚️ Custom Point/Dot Slider for Sleep Timer with 5-minute interval points.
 * Matches design reference with inactive track, active track, contrasting dots, and vertical thumb bar.
 */
/** Downloads the song that is playing, and shows whether it is on the phone already. */
@Composable
private fun DownloadButton(
    isDownloaded: Boolean,
    isDownloading: Boolean,
    enabled: Boolean,
    downloadedTint: Color,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(44.dp)) {
        when {
            isDownloaded -> Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = "Downloaded",
                tint = downloadedTint,
                modifier = Modifier.size(24.dp)
            )
            isDownloading -> CircularProgressIndicator(
                modifier = Modifier.size(22.dp).semantics { contentDescription = "Downloading" },
                color = Color.White.copy(alpha = 0.85f),
                strokeWidth = 2.dp
            )
            else -> Icon(
                imageVector = Icons.Outlined.Download,
                contentDescription = "Download",
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun SleepTimerPointSlider(
    selectedMinutes: Int,
    onMinutesChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
    pointCount: Int = 20, // 5 min interval per point: 5m, 10m, ..., 100m
    isEndOfSong: Boolean = false
) {
    val haptic = rememberDreaminHaptics()
    val colors = LocalDreaminColors.current
    val accentColor = colors.primary
    val trackColor = colors.surfaceBright
    val activeDotColor = colors.background
    val thumbColor = colors.onSurface
    val density = LocalDensity.current
    var trackWidthPx by remember { mutableFloatStateOf(0f) }

    val startPaddingDp = 14.dp
    val endPaddingDp = 14.dp
    val startPaddingPx = with(density) { startPaddingDp.toPx() }
    val endPaddingPx = with(density) { endPaddingDp.toPx() }

    fun updateFromOffset(x: Float) {
        val usableWidth = (trackWidthPx - startPaddingPx - endPaddingPx).coerceAtLeast(1f)
        val fraction = ((x - startPaddingPx) / usableWidth).coerceIn(0f, 1f)
        val index = (fraction * (pointCount - 1)).roundToInt().coerceIn(0, pointCount - 1)
        val mins = (index + 1) * 5
        if (mins != selectedMinutes) {
            haptic.tick()
            onMinutesChanged(mins)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .onGloballyPositioned { coordinates ->
                trackWidthPx = coordinates.size.width.toFloat()
            }
            .pointerInput(pointCount) {
                detectTapGestures { offset ->
                    updateFromOffset(offset.x)
                }
            }
            .pointerInput(pointCount) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        updateFromOffset(change.position.x)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
        ) {
            val width = size.width
            val height = size.height
            val trackHeight = 20.dp.toPx()
            val trackTop = (height - trackHeight) / 2f
            val cornerRadius = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            val usableWidth = (width - startPaddingPx - endPaddingPx).coerceAtLeast(1f)
            val stepX = usableWidth / (pointCount - 1)
            val selectedIndex = (selectedMinutes / 5 - 1).coerceIn(0, pointCount - 1)
            val thumbX = startPaddingPx + selectedIndex * stepX
            val centerY = height / 2f

            // 1. Inactive dark background track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, trackTop),
                size = Size(width, trackHeight),
                cornerRadius = cornerRadius
            )

            // 2. Inactive dots along the entire track
            for (i in 0 until pointCount) {
                val dotX = startPaddingPx + i * stepX
                drawCircle(
                    color = accentColor.copy(alpha = 0.65f),
                    radius = 2.dp.toPx(),
                    center = Offset(dotX, centerY)
                )
            }

            // 3. Active light blue track & dark dots inside it
            if (!isEndOfSong) {
                val activeWidth = (thumbX + 6.dp.toPx()).coerceAtMost(width)
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(0f, trackTop),
                    size = Size(activeWidth, trackHeight),
                    cornerRadius = cornerRadius
                )

                // Active dark dots inside the active track
                for (i in 0..selectedIndex) {
                    val dotX = startPaddingPx + i * stepX
                    drawCircle(
                        color = activeDotColor,
                        radius = 2.dp.toPx(),
                        center = Offset(dotX, centerY)
                    )
                }

                // 4. Vertical thumb bar indicator
                val thumbWidth = 4.dp.toPx()
                val thumbHeight = 32.dp.toPx()
                val thumbTop = (height - thumbHeight) / 2f
                drawRoundRect(
                    color = thumbColor,
                    topLeft = Offset(thumbX - thumbWidth / 2f, thumbTop),
                    size = Size(thumbWidth, thumbHeight),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }
    }
}

/**
 * ⏱️ Redesigned Sleep Timer Dialog matching the point-slider design reference:
 * - Centered title & dynamic duration subtitle.
 * - 5-minute interval discrete point/dot slider with contrasting active/inactive dots.
 * - Outlined "End of song" button.
 * - "Reset", "Cancel", and "OK" actions.
 */
@Composable
private fun SleepTimerDialog(
    currentEndMs: Long?,
    isEndOfSongActive: Boolean,
    onSetMinutes: (Int) -> Unit,
    onSetEndOfSong: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = rememberDreaminHaptics()
    val colors = LocalDreaminColors.current
    val accentColor = colors.primary

    val initialMins = remember(currentEndMs) {
        if (currentEndMs != null) {
            val remainingMins = ((currentEndMs - System.currentTimeMillis()) / 60000).toInt().coerceAtLeast(1)
            (((remainingMins + 2) / 5) * 5).coerceIn(5, 100)
        } else {
            50
        }
    }

    var selectedMinutes by remember { mutableIntStateOf(initialMins) }
    var isEndOfSong by remember { mutableStateOf(isEndOfSongActive) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = DreaminShapes.xl,
            color = colors.surfaceHighest,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Title
                Text(
                    text = "Sleep timer",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Subtitle / Current duration
                Text(
                    text = if (isEndOfSong) "End of song" else "$selectedMinutes minutes",
                    color = Color.White.copy(alpha = 0.88f),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                // 5-Minute Interval Point Slider
                SleepTimerPointSlider(
                    selectedMinutes = selectedMinutes,
                    onMinutesChanged = { mins ->
                        selectedMinutes = mins
                        isEndOfSong = false
                    },
                    pointCount = 20, // 5 min interval: 5m to 100m
                    isEndOfSong = isEndOfSong,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(20.dp))

                // "End of song" outlined chip button
                Surface(
                    onClick = {
                        isEndOfSong = !isEndOfSong
                        haptic.toggle(isEndOfSong)
                    },
                    shape = DreaminShapes.large,
                    color = if (isEndOfSong) accentColor.copy(alpha = 0.22f) else Color.Transparent,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isEndOfSong) accentColor else Color.White.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.height(42.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "End of song",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isEndOfSong) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isEndOfSong) accentColor else Color.White.copy(alpha = 0.90f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                // Action Buttons: Reset on left, Cancel & OK on right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = {
                            onCancel()
                            onDismiss()
                        }
                    ) {
                        Text(
                            text = "Reset",
                            color = Color.White.copy(alpha = 0.75f),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = "Cancel",
                                color = Color.White.copy(alpha = 0.75f),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        TextButton(
                            onClick = {
                                if (isEndOfSong) {
                                    onSetEndOfSong()
                                } else {
                                    onSetMinutes(selectedMinutes)
                                }
                                onDismiss()
                            }
                        ) {
                            Text(
                                text = "OK",
                                color = accentColor,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
