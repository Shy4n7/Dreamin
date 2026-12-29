package com.shyan.dreamin.ui.screens

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Each line starts to glide this much after the one above it. */
private const val STAGGER_SECONDS = 0.035f
private const val MOST_STAGGERED = 8
/** A jump over more lines than this fades in instead. */
private const val FARTHEST_GLIDE = 3
private const val GLIDE_SPEED = 8.5f
private const val GLIDE_DAMPING = 0.8f
private const val LOOK_SPEED = 11f

private val NEXT_ALPHA = floatArrayOf(1f, 0.5f, 0.43f, 0.36f, 0.29f, 0.26f)
private val PAST_ALPHA = floatArrayOf(1f, 0.3f)
/** Few different ones, because the phone prepares each of them when it is first drawn. */
internal val NEXT_BLUR = floatArrayOf(0f, 0.55f, 1.4f, 2.25f, 3.1f)
private val PAST_BLUR = floatArrayOf(0f, 1.4f, 2.25f, 3.1f)
private const val RESTING_SCALE = 0.955f

private fun FloatArray.at(distance: Float): Float {
    val below = distance.toInt().coerceAtMost(lastIndex)
    val above = (below + 1).coerceAtMost(lastIndex)
    return this[below] + (this[above] - this[below]) * (distance - below).coerceIn(0f, 1f)
}

/** How a line looks that is [distance] lines after the sung one, or before it when below zero. */
internal fun lineAlpha(distance: Float): Float = (if (distance < 0f) PAST_ALPHA else NEXT_ALPHA).at(abs(distance))
internal fun lineScale(distance: Float): Float = 1f - (1f - RESTING_SCALE) * abs(distance).coerceAtMost(1f)
/**
 * The blur in dp, zero for the sung line. It is costly to redraw and cheap to move, so it changes once on
 * the way to the next line instead of with every picture.
 */
internal fun lineBlur(distance: Float): Float = (if (distance < 0f) PAST_BLUR else NEXT_BLUR).let { b -> if (LyricsTune.mode == 0) 0f else b.at(if (LyricsTune.mode == 2) abs(distance) else abs(distance).roundToInt().toFloat()) }

/** Where one line is on its way: [shift] pixels from its place, and [distance] lines from the sung one. */
@Stable
internal class LineMotion {
    var shift by mutableFloatStateOf(0f)
        private set
    var distance by mutableFloatStateOf(0f)
        private set
    /** From 0 to 1 for lines that show up somewhere else in the song, where nothing can glide. */
    var presence by mutableFloatStateOf(1f)
        private set
    /** The line's place and height in the page, for the fading at its edges. */
    var top by mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)

    private var target = 0f
    private var shiftSpeed = 0f
    private var distanceSpeed = 0f
    private var wait = 0f

    fun rest(at: Float) {
        shift = 0f; shiftSpeed = 0f; wait = 0f
        distance = at; target = at; distanceSpeed = 0f
        presence = 1f
    }

    fun appear(from: Float) { shift = from; presence = 0f }

    /** Its place moved by [change] pixels, and it is now [distance] lines from the sung one. */
    fun glide(change: Float, distance: Float, order: Int) {
        if (shift == 0f && shiftSpeed == 0f) wait = STAGGER_SECONDS * order.coerceIn(0, MOST_STAGGERED)
        shift += change
        target = distance
    }

    /** Moves on by [seconds], and tells whether there is more to come. */
    fun step(seconds: Float): Boolean {
        val gliding = (seconds - wait).coerceAtLeast(0f)
        wait = (wait - seconds).coerceAtLeast(0f)
        if (gliding > 0f && (shift != 0f || shiftSpeed != 0f)) {
            val fall = GLIDE_DAMPING * GLIDE_SPEED
            val swing = GLIDE_SPEED * sqrt(1f - GLIDE_DAMPING * GLIDE_DAMPING)
            val decay = exp(-fall * gliding); val c = cos(swing * gliding); val s = sin(swing * gliding)
            val lead = (shiftSpeed + fall * shift) / swing
            val next = decay * (shift * c + lead * s)
            shiftSpeed = decay * (swing * (lead * c - shift * s)) - fall * next
            shift = next
            if (abs(shift) < 0.3f && abs(shiftSpeed) < 6f) { shift = 0f; shiftSpeed = 0f }
        }
        val off = distance - target
        if (off != 0f || distanceSpeed != 0f) {
            val lead = distanceSpeed + LOOK_SPEED * off
            val decay = exp(-LOOK_SPEED * seconds)
            distance = target + (off + lead * seconds) * decay
            distanceSpeed = (distanceSpeed - LOOK_SPEED * lead * seconds) * decay
            if (abs(distance - target) < 0.004f && abs(distanceSpeed) < 0.05f) { distance = target; distanceSpeed = 0f }
        }
        if (presence < 1f) presence = (presence + seconds / 0.3f).coerceAtMost(1f)
        return shift != 0f || distance != target || presence < 1f
    }
}

/**
 * Keeps the lines moving smoothly from one place to the next while the song goes on. A new sung line may
 * come at any time, also while the lines still glide to the one before.
 */
internal class LinesGlide {
    private val motions = HashMap<Int, LineMotion>()
    private var shown = IntRange.EMPTY
    private var tops = IntArray(0)
    private var sung = Int.MIN_VALUE

    fun motionOf(line: Int): LineMotion = motions.getOrPut(line) { LineMotion() }

    /** Takes the new places of the lines in [range], and tells whether something has to move. */
    fun arrange(range: IntRange, newTops: IntArray, heights: IntArray, newSung: Int, jump: Float): Boolean {
        val oldRange = shown; val oldTops = tops; val oldSung = sung
        shown = range; tops = newTops; sung = newSung
        range.forEach { line -> motionOf(line).let { it.top = newTops[line - range.first].toFloat(); it.height = heights[line - range.first].toFloat() } }
        if (newSung == oldSung) {
            // Another size or new neighbours, but the same line: that needs no movement.
            range.forEach { if (it !in oldRange) motionOf(it).rest((it - newSung).toFloat()) }
            return false
        }
        // Over many lines at once, the page would be empty while they pass by.
        val common = if (abs(newSung.toLong() - oldSung) > FARTHEST_GLIDE) null else range.firstOrNull { it in oldRange }
        if (common == null) {
            range.forEach { line -> motionOf(line).let { it.rest((line - newSung).toFloat()); if (oldSung != Int.MIN_VALUE) it.appear(if (newSung > oldSung) jump else -jump) } }
            return oldSung != Int.MIN_VALUE
        }
        val change = (oldTops[common - oldRange.first] - newTops[common - range.first]).toFloat()
        val moved = if (common in oldRange) motionOf(common).shift else 0f
        range.forEach { line ->
            val motion = motionOf(line)
            // A line that was not there yet comes along with the ones that were.
            if (line !in oldRange) { motion.rest((line - oldSung).toFloat()); if (moved != 0f) motion.glide(moved, (line - oldSung).toFloat(), 0) }
            motion.glide(change, (line - newSung).toFloat(), if (newSung > oldSung) line - newSung + 1 else newSung - line + 1)
        }
        return true
    }

    fun step(seconds: Float): Boolean {
        var isMoving = false
        shown.forEach { if (motionOf(it).step(seconds)) isMoving = true }
        return isMoving
    }

    fun finish() = shown.forEach { motionOf(it).rest((it - sung).toFloat()) }
}

/** Only in this check branch. */
object LyricsTune { @JvmField var mode = 1 }
