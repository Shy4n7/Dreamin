package com.shyan.dreamin.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shyan.dreamin.data.queue.SkipDirection
import com.shyan.dreamin.data.queue.SkipEvent
import com.shyan.dreamin.ui.theme.DreaminMotion
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val ARRIVAL_FRACTION = 0.9f

/** One cover on Now Playing: the song it belongs to and its image. */
@Stable
class CoverCard(songId: String?, url: String?) {
    var songId by mutableStateOf(songId)
        internal set
    var url by mutableStateOf(url)
        internal set
}

/**
 * The covers on Now Playing. The next song always comes in from the right and pushes the old cover out
 * to the left, and the previous song does the opposite. Both move at the same time, starting in the
 * frame in which the song changes, so there is never a gap without a cover.
 *
 * [travel] is how far a cover slides, in pixels.
 */
@Stable
class CoverDeck(songId: String?, url: String?, private var queueIndex: Int, private val travel: Float) {
    var card by mutableStateOf(CoverCard(songId, url))
        private set
    var slide by mutableStateOf<CoverSlide?>(null)
        private set

    private val drag = DragOffset()
    private var pulled = 0f
    private var announced: SkipDirection? = null

    /** How far a finger holds the cover to the side. */
    val dragOffset: Float get() = drag.value

    /** The covers to draw, the one that leaves below the one that arrives. */
    val visible: List<CoverCard> get() = listOfNotNull(slide?.leaving, card)

    fun offsetOf(cover: CoverCard): Float {
        val running = slide
        return if (cover === running?.leaving) running.leavingOffset else (running?.arrivingOffset ?: 0f) + drag.value
    }

    fun alphaOf(cover: CoverCard): Float {
        val running = slide
        return when (cover) {
            running?.leaving -> running.leavingAlpha
            card -> running?.arrivingAlpha ?: 1f
            else -> 0f
        }
    }

    /** Remembers which way a skip goes. The song itself changes a moment later. */
    fun announce(event: SkipEvent) {
        if (event.changedTrack) announced = event.direction
    }

    /**
     * Shows the cover of [songId], the song at [index] in a queue of [size]. A song next to the old one
     * comes in from its own side, also when no skip announced it because the old song ended by itself.
     * One picked from further away fades in where it is.
     */
    fun show(songId: String?, url: String?, index: Int, size: Int) {
        val fromQueue = directionInQueue(queueIndex, index, size)
        queueIndex = index
        val old = card
        if (songId == old.songId) {
            old.url = url
            return
        }
        // In a queue of two, the other song is both the next and the previous one.
        val direction = if (size > 2) fromQueue ?: announced else announced ?: fromQueue
        announced = null
        if (direction == null || old.songId == null || songId == null) {
            old.songId = songId
            old.url = url
            return
        }
        val side = if (direction == SkipDirection.NEXT) 1f else -1f
        slide = CoverSlide(old, offsetOf(old), alphaOf(old), side, travel)
        pulled = 0f
        drag.dragTo(0f)
        card = CoverCard(songId, url)
    }

    /** A finger takes the cover from wherever it is. */
    fun grab() {
        pulled = drag.value
    }

    fun dragBy(delta: Float, limit: Float) {
        pulled += delta
        drag.dragTo(rubberBand(pulled, limit))
    }

    /** Brings a cover that was let go back to the middle. */
    suspend fun settle() {
        announced = null
        drag.animateTo(0f, DreaminMotion.quick())
    }

    /** Plays [running] to its end, unless a newer change has taken over by then. */
    suspend fun play(running: CoverSlide) {
        running.play()
        if (slide === running) slide = null
    }
}

/** One change of song: [leaving] slides out while the new cover comes in from [side] (1 is right). */
@Stable
class CoverSlide(
    val leaving: CoverCard,
    private val leavingFrom: Float,
    private val leavingAlphaFrom: Float,
    private val side: Float,
    private val travel: Float
) {
    private val out = Animatable(0f)
    private val arrive = Animatable(0f)
    private val fade = Animatable(0f)

    val leavingOffset: Float get() = leavingFrom + (-side * travel - leavingFrom) * out.value
    val leavingAlpha: Float get() = leavingAlphaFrom * (1f - out.value)
    val arrivingOffset: Float get() = side * travel * ARRIVAL_FRACTION * (1f - arrive.value)
    val arrivingAlpha: Float get() = fade.value

    internal suspend fun play() = coroutineScope {
        launch { out.animateTo(1f, DreaminMotion.exit(DreaminMotion.DurationMedium)) }
        launch { fade.animateTo(1f, tween(DreaminMotion.DurationInstant, easing = LinearEasing)) }
        // Does not swing past the middle, which would look like coming from the other side.
        arrive.animateTo(1f, DreaminMotion.smooth())
    }
}

/** Where the song at [newIndex] sits next to the one at [oldIndex] in a queue of [size] songs. */
internal fun directionInQueue(oldIndex: Int, newIndex: Int, size: Int): SkipDirection? = when {
    oldIndex < 0 || newIndex < 0 || oldIndex == newIndex -> null
    newIndex == oldIndex + 1 -> SkipDirection.NEXT
    // A repeating queue goes from its last song to its first.
    size > 2 && oldIndex == size - 1 && newIndex == 0 -> SkipDirection.NEXT
    newIndex == oldIndex - 1 -> SkipDirection.PREVIOUS
    else -> null
}

/**
 * What letting go of the cover means. Moving it far enough or flicking it skips. A flick back toward
 * the middle takes the swipe back, whichever way it goes.
 */
internal fun swipeResult(offset: Float, velocity: Float, skipDistance: Float, skipVelocity: Float): SkipDirection? {
    val flung = abs(velocity) > skipVelocity
    val isTakenBack = flung && offset * velocity < 0f
    if (isTakenBack || (!flung && abs(offset) <= skipDistance)) return null
    val way = if (flung) velocity else offset
    return if (way < 0f) SkipDirection.NEXT else SkipDirection.PREVIOUS
}
