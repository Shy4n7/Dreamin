@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.shyan.dreamin.ui.components

import com.shyan.dreamin.ui.theme.DreaminMotion

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DoubleState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sign

private const val NANOS_PER_SECOND = 1_000_000_000.0
private const val MIN_FRAME_SECONDS = 0.001
private const val MAX_FRAME_SECONDS = 0.05
private const val SLOW_TICK_MS = 40L
private const val IDLE_POLL_MS = 200L
private const val STOPPED_SPEED = 0.001f
private const val RUBBER_BAND_RESISTANCE = 0.35f
private const val TWO_PI = 2.0 * PI

/**
 * Pixel density the app's remaining raw pixel effect sizes were tuned on (a 440 dpi phone).
 * [designPx] scales those values so the effects keep the same physical size on every screen.
 */
const val DESIGN_DENSITY = 2.75f

fun Density.designPx(px: Float): Float = px * density / DESIGN_DENSITY

/**
 * False while the screen that hosts an ambient animation is fully covered by another screen, or
 * when the system "Remove animations" setting is on. Ambient loops stop their frame callbacks
 * then, so hidden screens cost nothing and reduced motion is respected.
 */
val LocalAmbientMotionEnabled = compositionLocalOf { true }

/** True when the system animator duration scale is 0 ("Remove animations" in accessibility settings). */
val LocalReducedMotion = compositionLocalOf { false }

/**
 * Follows the animator duration scale that Compose itself uses for its animations, so the custom
 * frame loops can honour "Remove animations" the same way the built-in animations do.
 */
@Composable
fun rememberSystemReducedMotion(): State<Boolean> {
    val reduced = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val scale = coroutineContext[MotionDurationScale] ?: return@LaunchedEffect
        snapshotFlow { scale.scaleFactor }.collect { factor -> reduced.value = factor == 0f }
    }
    return reduced
}

/**
 * A pause-aware time source for playback driven motion. Time only advances while music plays (or, with
 * a rest speed, more slowly on pause) and the host screen is visible, and it is kept in double precision
 * so long sessions stay smooth.
 */
@Stable
class PlaybackClock internal constructor(
    private val elapsed: DoubleState,
    private val speed: State<Float>
) {
    /** Seconds of playback motion so far, in double precision. */
    val seconds: Double get() = elapsed.doubleValue
    val intensity: Float get() = speed.value

    /** 0 to 1 position within a cycle of [periodSeconds]. */
    fun cycle(periodSeconds: Float): Float = ((elapsed.doubleValue % periodSeconds) / periodSeconds).toFloat()

    fun wave(periodSeconds: Float): Float = (0.5 - 0.5 * cos(TWO_PI * cycle(periodSeconds))).toFloat()

    fun phase(periodSeconds: Float): Float = (TWO_PI * cycle(periodSeconds)).toFloat()
}

/**
 * Runs at full speed while [isPlaying] and eases to [restSpeed] otherwise, which is a stop unless you
 * give one. At rest speed it ticks only [SLOW_TICK_MS] apart, to be kind to the battery. It stands still
 * while nobody sees what it moves, and goes on at the same speed the moment that [isSeen] is true again.
 */
@Composable
fun rememberPlaybackClock(isPlaying: Boolean, rampMillis: Int = 1200, restSpeed: Float = 0f, isSeen: Boolean = true): PlaybackClock {
    val target = if (!LocalAmbientMotionEnabled.current) 0f else if (isPlaying) 1f else restSpeed
    val currentTarget by rememberUpdatedState(target)
    val isSeenNow by rememberUpdatedState(isSeen)
    val speed = animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = rampMillis, easing = FastOutSlowInEasing),
        label = "playback_clock_speed"
    )
    val elapsed = remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(Unit) {
        var lastFrameNanos = 0L
        while (true) {
            if (!isSeenNow) {
                snapshotFlow { isSeenNow }.first { it }
                lastFrameNanos = 0L
            }
            if (currentTarget <= STOPPED_SPEED && speed.value <= STOPPED_SPEED) {
                delay(IDLE_POLL_MS)
                lastFrameNanos = 0L
                continue
            }
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dt = ((frameNanos - lastFrameNanos) / NANOS_PER_SECOND).coerceIn(MIN_FRAME_SECONDS, MAX_FRAME_SECONDS)
                    elapsed.doubleValue += dt * speed.value
                }
                lastFrameNanos = frameNanos
            }
            if (speed.value < 1f && speed.value == currentTarget) delay(SLOW_TICK_MS)
        }
    }
    return remember(elapsed, speed) { PlaybackClock(elapsed, speed) }
}

/**
 * Seconds of ambient motion that advance at [speed] per real second while [active] is true. The
 * frame loop is not running at all while inactive.
 */
@Composable
fun rememberAmbientTime(active: Boolean, speed: () -> Float): DoubleState {
    val elapsed = remember { mutableDoubleStateOf(0.0) }
    val currentSpeed by rememberUpdatedState(speed)
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dt = ((frameNanos - lastFrameNanos) / NANOS_PER_SECOND).coerceIn(MIN_FRAME_SECONDS, MAX_FRAME_SECONDS)
                    elapsed.doubleValue += dt * currentSpeed()
                }
                lastFrameNanos = frameNanos
            }
        }
    }
    return elapsed
}

/**
 * An offset that follows a finger synchronously and settles with an animation. Drag updates are
 * applied in the same frame as the touch event, so nothing is lost when several events arrive
 * before the next frame, and the settle animation always starts from where the finger left it.
 */
@Stable
class DragOffset(initial: Float = 0f) {
    private val settle = Animatable(initial)
    private var dragValue by mutableFloatStateOf(initial)
    private var dragging by mutableStateOf(false)

    val value: Float get() = if (dragging) dragValue else settle.value

    /** Moves by [delta] right away, clamped to [min]..[max], and returns how much was used. */
    fun dragBy(delta: Float, min: Float = -Float.MAX_VALUE, max: Float = Float.MAX_VALUE): Float {
        beginDrag()
        val old = dragValue
        dragValue = (old + delta).coerceIn(min, max)
        return dragValue - old
    }

    fun dragTo(target: Float) {
        beginDrag()
        dragValue = target
    }

    suspend fun animateTo(target: Float, animationSpec: AnimationSpec<Float>) {
        if (dragging) {
            settle.snapTo(dragValue)
            dragging = false
        }
        settle.animateTo(target, animationSpec)
    }

    suspend fun snapTo(target: Float) {
        settle.snapTo(target)
        dragging = false
    }

    private fun beginDrag() {
        if (!dragging) {
            dragValue = settle.value
            dragging = true
        }
    }
}

@Composable
fun rememberDragOffset(initial: Float = 0f): DragOffset = remember { DragOffset(initial) }

fun rubberBand(raw: Float, limit: Float): Float {
    if (abs(raw) <= limit) return raw
    return sign(raw) * (limit + (abs(raw) - limit) * RUBBER_BAND_RESISTANCE)
}

val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalArtworkVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

@Composable
fun Modifier.sharedArtwork(songId: String?): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val visibility = LocalArtworkVisibilityScope.current ?: return this
    if (songId == null) return this
    return with(shared) {
        this@sharedArtwork.sharedElement(
            state = rememberSharedContentState(key = "artwork-$songId"),
            animatedVisibilityScope = visibility,
            boundsTransform = { _, _ -> DreaminMotion.standard() }
        )
    }
}
