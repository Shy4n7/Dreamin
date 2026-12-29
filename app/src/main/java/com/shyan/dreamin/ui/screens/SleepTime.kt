package com.shyan.dreamin.ui.screens

import kotlin.math.pow

internal const val MINUTE_MS = 60_000L
internal const val SLEEP_STEP_MINUTES = 5
internal const val SLEEP_LONGEST_MINUTES = 100
internal const val SLEEP_FIRST_MINUTES = 45
/** How long the screen may stay on once the music has stopped. */
internal const val SCREEN_AFTER_MUSIC_MS = 5 * MINUTE_MS
private const val LIGHT_AT_START = 0.8f
private const val LIGHT_FADE = 1.6f

/** The whole minutes that are left, counting a started one. */
internal fun minutesLeft(endMs: Long, nowMs: Long): Int = ((endMs - nowMs + MINUTE_MS - 1) / MINUTE_MS).toInt().coerceAtLeast(0)

/** The next or previous step of five minutes, as the timer has always had them: 5 to 100. */
internal fun steppedMinutes(minutes: Int, isMore: Boolean): Int {
    val step = SLEEP_STEP_MINUTES
    // Less time must never turn into more, when fewer than five minutes are left.
    if (!isMore && minutes <= step) return minutes
    val next = if (isMore) (minutes / step + 1) * step else ((minutes + step - 1) / step - 1) * step
    return next.coerceIn(step, SLEEP_LONGEST_MINUTES)
}

/** How much of the timer has passed, from 0 to 1. */
internal fun sharePassed(startMs: Long, endMs: Long, nowMs: Long): Float =
    if (endMs <= startMs) 1f else ((nowMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)

/** One dot for every five minutes, counted back from the end, from 0 (the start) to 1 (the end). */
internal fun sleepDots(totalMs: Long): List<Float> {
    if (totalMs <= 0L) return emptyList()
    val step = SLEEP_STEP_MINUTES * MINUTE_MS.toFloat() / totalMs
    return generateSequence(0) { it + 1 }.map { 1f - it * step }.takeWhile { it > step * 0.4f }.toList()
}

/** How strong the light is while the timer runs: it is gone when the music stops. */
internal fun sleepLight(passed: Float): Float = LIGHT_AT_START * (1f - passed.coerceIn(0f, 1f)).pow(LIGHT_FADE)

/**
 * Whether Sleep keeps the screen on: while the timer runs with the music, and for five minutes after the
 * music was last heard. Without a timer the phone does as it always does.
 */
internal fun keepsScreenOn(isTimerSet: Boolean, isPlaying: Boolean, silentSinceMs: Long?, nowMs: Long): Boolean = when {
    isPlaying -> isTimerSet
    silentSinceMs == null -> false
    else -> isTimerSet && nowMs - silentSinceMs < SCREEN_AFTER_MUSIC_MS
}

/** A few steps to the side that differ from one minute to the next, so no line stays on the same pixels. */
internal fun burnInShift(nowMs: Long): Pair<Int, Int> {
    val minute = nowMs / MINUTE_MS
    return ((minute * 5) % 13 - 6).toInt() to ((minute * 7) % 17 - 8).toInt()
}
