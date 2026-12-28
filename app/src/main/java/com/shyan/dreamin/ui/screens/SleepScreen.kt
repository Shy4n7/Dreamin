package com.shyan.dreamin.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.text.format.DateFormat
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.shyan.dreamin.data.model.PlaybackProgress
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.ui.components.LocalAmbientMotionEnabled
import com.shyan.dreamin.ui.components.SleepCat
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.SonicNocturneTypography
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics
import java.util.Date
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val BUTTONS_REST_MS = 20_000L
private const val TICK_MS = 1_000L
private const val SETTLE_MS = 1_500
private const val SMALL_STEP = 0.01f
private const val HOLD_MS = 450L
private const val REPEAT_MS = 130L
private const val BLINK_EVERY_MS = 6_500L
private const val EYES_AT_START = 0.56f
private const val EYES_AT_END = 0.05f
private val CLOCK = 124.dp
private val CLOCK_SIDEWAYS = 100.dp
private val ButtonGround = Color(0xE61C1C2A)

/** The sleep timer as the player knows it. */
data class SleepTimer(
    val startMs: Long?,
    val endMs: Long?,
    val isEndOfSong: Boolean,
    /** When the timer stopped the music, until it plays again. */
    val doneMs: Long?
) {
    val isSet: Boolean get() = endMs != null || isEndOfSong
}

/**
 * The bedside screen: the time, and the cat of the logo as the sleep timer. The tail grows round the cat
 * while the light behind it fades. Once it closes, the music stops, the cat sleeps, and the screen is let
 * go a little later. [onLightChange] tells how strong the light behind it should be.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepScreen(
    song: Song?,
    timer: SleepTimer,
    playbackState: PlaybackState,
    progressFlow: StateFlow<PlaybackProgress>,
    dominantColor: Color,
    secondaryColor: Color,
    onSetMinutes: (Int) -> Unit,
    onSetEndOfSong: () -> Unit,
    onTimerOff: () -> Unit,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
    onLightChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    clock: () -> Long = System::currentTimeMillis
) {
    val isPlaying = playbackState is PlaybackState.Playing || playbackState == PlaybackState.Loading
    val isDone = timer.doneMs != null && !timer.isSet
    var now by remember { mutableLongStateOf(clock()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, isDone, timer) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = clock()
                // Without a timer only the minutes change, so the phone can rest in between.
                delay(if (timer.isSet) TICK_MS else MINUTE_MS - now % MINUTE_MS)
            }
        }
    }

    // Lets the screen go on its own, also when the music was stopped by hand or by a call.
    var silentSince by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(isPlaying) { silentSince = if (isPlaying) null else timer.doneMs ?: clock() }
    val holdsScreen = keepsScreenOn(timer.isSet || isDone, isPlaying, silentSince, now)
    KeepScreenOn(holdsScreen)
    HideSystemBars()

    var touches by remember { mutableIntStateOf(0) }
    var isResting by remember { mutableStateOf(false) }
    LaunchedEffect(touches, timer.isSet, isPlaying) {
        isResting = false
        delay(BUTTONS_REST_MS)
        isResting = true
    }
    // Someone who has the screen read out needs the buttons to stay where they are.
    val context = LocalContext.current
    val isReadOut = remember { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
    val rests = !isReadOut && (isDone && touches == 0 || isResting && (timer.isSet || isDone))
    LaunchedEffect(isDone) { if (isDone) touches = 0 }
    val awake = animateFloatAsState(if (rests) 0f else 1f, tween(if (rests) SETTLE_MS else DreaminMotion.DurationLong), label = "sleep_awake")

    val songShare = if (timer.isEndOfSong) songShare(progressFlow) else null
    val passed = when {
        isDone -> 1f
        timer.endMs != null -> sharePassed(timer.startMs ?: now, timer.endMs, now)
        else -> songShare?.value ?: 0f
    }
    val tail = rememberSettling(passed)
    val light = rememberSettling(if (isDone) 0f else sleepLight(passed))
    val currentOnLight by rememberUpdatedState(onLightChange)
    LaunchedEffect(Unit) { snapshotFlow { light.value }.collect { currentOnLight(it) } }

    val shift = animateIntOffsetAsState(
        burnInShift(now).let { (x, y) -> if (rests) IntOffset(x, y) else IntOffset.Zero }, tween(SETTLE_MS), label = "sleep_shift"
    )
    val restBrightness = if (isDone) 0.34f else 0.80f - 0.36f * passed
    val eyes = rememberEyes(if (isDone) 0f else EYES_AT_START + (EYES_AT_END - EYES_AT_START) * passed, blinks = !rests && !isDone)
    fun lit(rest: Float, full: Float = 1f) = rest + (full - rest) * awake.value

    val header: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).buttons(awake, rests), contentAlignment = Alignment.Center) {
            IconButton(onClose, Modifier.size(44.dp).align(Alignment.CenterStart), enabled = !rests) {
                Icon(Icons.Filled.KeyboardArrowDown, "Close sleep", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(28.dp))
            }
            Text("Sleep", color = Color.White, style = SonicNocturneTypography.bodyLarge, fontWeight = FontWeight.SemiBold)
        }
    }
    val clockAndMessage: @Composable (Dp) -> Unit = { size ->
        val time = remember(now / MINUTE_MS) { clockText(context, now) }
        // The size of the digits is part of the picture, so large text settings do not push them off the screen.
        val digits = with(LocalDensity.current) { size.toSp() }
        Text(
            time, color = Color.White, maxLines = 1, softWrap = false,
            style = SonicNocturneTypography.displayLarge.copy(fontSize = digits, lineHeight = 1.0.em, letterSpacing = (-0.035).em, fontWeight = FontWeight.Bold),
            modifier = Modifier.graphicsLayer { alpha = lit(if (isDone) 0.36f else 0.78f - 0.32f * passed) }
        )
        val message = when {
            isDone -> "Music stopped"
            timer.isEndOfSong -> "Music stops after this song"
            timer.endMs == null -> "Choose when the music stops"
            rests -> "${minutesLeft(timer.endMs, now)} min left"
            else -> "Music stops at ${clockText(context, timer.endMs)}"
        }
        Text(
            message, color = Color.White, style = SonicNocturneTypography.titleMedium.copy(fontSize = 17.sp), fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp).graphicsLayer { alpha = lit(if (isDone) 0.46f else 0.60f, 0.86f) }
        )
    }
    val cat: @Composable (Modifier) -> Unit = { modifier ->
        val total = if (timer.endMs != null && !isDone) timer.endMs - (timer.startMs ?: now) else 0L
        SleepCat(
            passed = { tail.value }, eyesOpen = { eyes.value }, brightness = { lit(restBrightness) },
            dots = remember(total) { sleepDots(total) },
            modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)
        )
    }
    val timerButtons: @Composable () -> Unit = {
        TimerButtons(timer, now, Modifier.buttons(awake, rests), isEnabled = !rests, onSetMinutes, onSetEndOfSong, onTimerOff)
    }
    val songOrNote: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 22.dp), contentAlignment = Alignment.Center) {
            SongRow(song, playbackState, dominantColor, secondaryColor, !rests, onPlayPause, Modifier.buttons(awake, rests))
            val note = when {
                !isDone -> song?.displayTitle.orEmpty()
                holdsScreen -> "Screen turns off after ${clockText(context, (timer.doneMs ?: now) + SCREEN_AFTER_MUSIC_MS)}"
                else -> ""
            }
            if (rests) {
                Text(
                    note, color = Color.White, style = SonicNocturneTypography.bodyLarge.copy(fontSize = 15.sp), fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer { alpha = (1f - awake.value) * 0.48f; translationX = shift.value.x.dp.toPx(); translationY = shift.value.y.dp.toPx() }
                )
            }
        }
    }
    val moving = Modifier.graphicsLayer { translationX = shift.value.x.dp.toPx(); translationY = shift.value.y.dp.toPx() }

    Box(
        modifier
            .fillMaxSize()
            // Any touch brings the buttons back. The first one only does that, so nobody stops the music in the dark by accident.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val wasDark = awake.value < 0.5f
                    touches++
                    if (wasDark) {
                        down.consume()
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                }
            }
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
        ) {
            if (maxWidth > maxHeight) {
                // A phone that stands sideways next to the bed: the cat on the left, all else beside it.
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        cat(moving.weight(1f))
                        songOrNote()
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(moving, horizontalAlignment = Alignment.CenterHorizontally) { clockAndMessage(CLOCK_SIDEWAYS) }
                        Spacer(Modifier.height(14.dp))
                        timerButtons()
                    }
                }
                header()
            } else {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    header()
                    Column(moving.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        clockAndMessage(minOf(CLOCK, this@BoxWithConstraints.maxWidth * 0.3f))
                        cat(Modifier.weight(1f))
                    }
                    timerButtons()
                    songOrNote()
                }
            }
        }
    }
}

/** Fades with the buttons, and leaves nothing to press or to read out while they are gone. */
private fun Modifier.buttons(awake: State<Float>, isResting: Boolean): Modifier =
    graphicsLayer { alpha = awake.value }.then(if (isResting) Modifier.clearAndSetSemantics { } else Modifier)

@Composable
private fun songShare(progressFlow: StateFlow<PlaybackProgress>): State<Float> {
    val progress = progressFlow.collectAsStateWithLifecycle()
    return remember { derivedStateOf { progress.value.let { if (it.durationMs > 0) (it.currentPositionMs.toFloat() / it.durationMs).coerceIn(0f, 1f) else 0f } } }
}

private fun clockText(context: Context, ms: Long): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    return DateFormat.format(pattern, Date(ms)).toString()
}

/** Follows [target]. Only a leap is animated, so the small steps of a running timer do not keep the phone drawing. */
@Composable
private fun rememberSettling(target: Float): State<Float> {
    val shown = remember { Animatable(target) }
    LaunchedEffect(target) {
        if (abs(target - shown.value) < SMALL_STEP) shown.snapTo(target) else shown.animateTo(target, tween(SETTLE_MS, easing = FastOutSlowInEasing))
    }
    return shown.asState()
}

/** How far the eyes are open, with a blink now and then while someone is looking. */
@Composable
private fun rememberEyes(open: Float, blinks: Boolean): State<Float> {
    val level = rememberSettling(open)
    val lids = remember { Animatable(1f) }
    val isAnimated = LocalAmbientMotionEnabled.current
    LaunchedEffect(blinks, isAnimated) {
        lids.snapTo(1f)
        while (blinks && isAnimated) {
            delay(BLINK_EVERY_MS)
            lids.animateTo(0f, tween(90))
            lids.animateTo(1f, tween(170))
        }
    }
    return remember { derivedStateOf { level.value * lids.value } }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun KeepScreenOn(isOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, isOn) {
        view.keepScreenOn = isOn
        onDispose { view.keepScreenOn = false }
    }
}

/** The clock and battery of the phone would stay bright all night, so they are gone while this is open. */
@Composable
private fun HideSystemBars() {
    val view: View = LocalView.current
    val window = LocalContext.current.findActivity()?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, view)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun TimerButtons(
    timer: SleepTimer, now: Long, modifier: Modifier, isEnabled: Boolean,
    onSetMinutes: (Int) -> Unit, onSetEndOfSong: () -> Unit, onTimerOff: () -> Unit
) {
    val haptic = rememberDreaminHaptics()
    var chosen by rememberSaveable { mutableIntStateOf(SLEEP_FIRST_MINUTES) }
    val minutes = timer.endMs?.let { minutesLeft(it, now) } ?: chosen
    val step: (Boolean) -> Unit = { isMore ->
        val next = steppedMinutes(minutes, isMore)
        if (next != minutes) {
            haptic.tick()
            chosen = next
            // A running timer follows at once. Before that, only the number changes.
            if (timer.endMs != null) onSetMinutes(next)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton(Icons.Filled.Remove, "Five minutes less", isEnabled && minutes > SLEEP_STEP_MINUTES) { step(false) }
            Text(
                "$minutes min", color = Color.White, textAlign = TextAlign.Center, maxLines = 1,
                style = SonicNocturneTypography.headlineSmall.copy(fontSize = 26.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold,
                modifier = Modifier.widthIn(min = 150.dp).graphicsLayer { alpha = if (timer.isEndOfSong) 0.45f else 1f }
            )
            StepButton(Icons.Filled.Add, "Five minutes more", isEnabled && minutes < SLEEP_LONGEST_MINUTES) { step(true) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (timer.endMs == null) Chip("Start", isFilled = true, isEnabled) { haptic.confirm(); onSetMinutes(chosen) }
            Chip("End of song", isFilled = false, isEnabled, isSelected = timer.isEndOfSong) {
                haptic.toggle(!timer.isEndOfSong)
                if (timer.isEndOfSong) onTimerOff() else onSetEndOfSong()
            }
            if (timer.endMs != null) Chip("Timer off", isFilled = false, isEnabled) { haptic.toggle(false); onTimerOff() }
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, isEnabled: Boolean, onStep: () -> Unit) {
    val scope = rememberCoroutineScope()
    val step by rememberUpdatedState(onStep)
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(ButtonGround)
            .semantics { role = Role.Button; if (isEnabled) onClick(label) { step(); true } }
            // Holding it goes on in steps, as dragging the old slider did.
            .pointerInput(isEnabled) {
                if (!isEnabled) return@pointerInput
                awaitEachGesture {
                    awaitFirstDown()
                    step()
                    val repeating = scope.launch { delay(HOLD_MS); while (true) { step(); delay(REPEAT_MS) } }
                    // The gesture also ends when the last step switches the button off under the finger.
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        repeating.cancel()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, tint = Color.White.copy(alpha = if (isEnabled) 1f else 0.35f), modifier = Modifier.size(24.dp)) }
}

@Composable
private fun Chip(text: String, isFilled: Boolean, isEnabled: Boolean, isSelected: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (isFilled) Color.White else if (isSelected) Color.White.copy(alpha = 0.24f) else Color(0xF012121A))
            .border(1.dp, Color.White.copy(alpha = if (isSelected) 0.8f else 0.12f), CircleShape)
            .clickable(enabled = isEnabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = if (isFilled) 26.dp else 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, color = if (isFilled) Color(0xFF07070A) else Color.White, style = SonicNocturneTypography.labelLarge, fontWeight = if (isFilled || isSelected) FontWeight.Bold else FontWeight.SemiBold) }
}

@Composable
private fun SongRow(song: Song?, playbackState: PlaybackState, dominantColor: Color, secondaryColor: Color, isEnabled: Boolean, onPlayPause: () -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(song?.displayArtworkUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp).clip(DreaminShapes.medium).background(ButtonGround))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(song?.displayTitle ?: "Nothing playing", color = Color.White, style = SonicNocturneTypography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song?.artist.orEmpty(), color = Color.White.copy(alpha = 0.75f), style = SonicNocturneTypography.bodyMedium.copy(fontSize = 13.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        PlayCircle(playbackState, dominantColor, secondaryColor, isEnabled, onPlayPause)
    }
}

/** The round play button of the full-screen pages, in the colours of the cover. */
@Composable
internal fun PlayCircle(playbackState: PlaybackState, dominantColor: Color, secondaryColor: Color, isEnabled: Boolean, onPlayPause: () -> Unit) {
    val isWaiting = playbackState == PlaybackState.Loading
    val tint = if (dominantColor.luminance() > 0.55f) Color(0xFF07070A) else Color.White
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(dominantColor, secondaryColor)))
            .clickable(enabled = isEnabled, onClick = onPlayPause),
        contentAlignment = Alignment.Center
    ) {
        if (isWaiting) CircularProgressIndicator(Modifier.size(48.dp), color = tint.copy(alpha = 0.85f), strokeWidth = 2.dp)
        val (icon, label) = when {
            playbackState is PlaybackState.Error -> Icons.Filled.Refresh to "Retry playback"
            isWaiting || playbackState is PlaybackState.Playing -> Icons.Filled.Pause to "Pause"
            else -> Icons.Filled.PlayArrow to "Play"
        }
        Icon(icon, label, tint = tint, modifier = Modifier.size(30.dp))
    }
}
