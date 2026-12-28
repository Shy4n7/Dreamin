package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.screens.MINUTE_MS
import com.shyan.dreamin.ui.screens.SCREEN_AFTER_MUSIC_MS
import com.shyan.dreamin.ui.screens.burnInShift
import com.shyan.dreamin.ui.screens.keepsScreenOn
import com.shyan.dreamin.ui.screens.minutesLeft
import com.shyan.dreamin.ui.screens.sharePassed
import com.shyan.dreamin.ui.screens.sleepDots
import com.shyan.dreamin.ui.screens.sleepLight
import com.shyan.dreamin.ui.screens.steppedMinutes
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimeTest {
    @Test
    fun everyStepOfTheOldTimerCanBeReached() {
        val up = generateSequence(5) { steppedMinutes(it, isMore = true) }.take(20).toList()
        assertEquals((5..100 step 5).toList(), up)
        assertEquals(100, steppedMinutes(100, isMore = true))
        val down = generateSequence(100) { steppedMinutes(it, isMore = false) }.take(20).toList()
        assertEquals((100 downTo 5 step 5).toList(), down)
        assertEquals(5, steppedMinutes(5, isMore = false))
    }

    @Test
    fun aRunningTimerMovesToTheNextFullStep() {
        assertEquals(25, steppedMinutes(22, isMore = true))
        assertEquals(20, steppedMinutes(22, isMore = false))
        assertEquals(5, steppedMinutes(7, isMore = false))
        assertEquals("less never adds time", 3, steppedMinutes(3, isMore = false))
    }

    @Test
    fun aStartedMinuteCounts() {
        assertEquals(45, minutesLeft(45 * MINUTE_MS, 0))
        assertEquals(1, minutesLeft(45 * MINUTE_MS, 44 * MINUTE_MS + 1))
        assertEquals(0, minutesLeft(45 * MINUTE_MS, 46 * MINUTE_MS))
    }

    @Test
    fun theTailFollowsTheTimer() {
        assertEquals(0f, sharePassed(0, 45 * MINUTE_MS, 0), 0.001f)
        assertEquals(0.5f, sharePassed(0, 40 * MINUTE_MS, 20 * MINUTE_MS), 0.001f)
        assertEquals(1f, sharePassed(0, 40 * MINUTE_MS, 50 * MINUTE_MS), 0.001f)
        assertEquals(1f, sharePassed(5, 5, 5), 0.001f)
    }

    @Test
    fun oneDotForEveryFiveMinutes() {
        assertEquals(9, sleepDots(45 * MINUTE_MS).size)
        assertEquals(1, sleepDots(5 * MINUTE_MS).size)
        assertEquals(1f, sleepDots(45 * MINUTE_MS).first(), 0.001f)
        assertTrue(sleepDots(0).isEmpty())
    }

    @Test
    fun theLightIsGoneWhenTheMusicStops() {
        assertEquals(0f, sleepLight(1f), 0.001f)
        assertTrue(sleepLight(0f) > sleepLight(0.5f))
    }

    @Test
    fun theScreenIsLetGo() {
        val quarter = SCREEN_AFTER_MUSIC_MS / 2
        assertTrue("timer runs", keepsScreenOn(isTimerSet = true, isPlaying = true, silentSinceMs = null, nowMs = 0))
        assertFalse("no timer", keepsScreenOn(isTimerSet = false, isPlaying = true, silentSinceMs = null, nowMs = 0))
        assertTrue("just stopped", keepsScreenOn(isTimerSet = true, isPlaying = false, silentSinceMs = 0, nowMs = quarter))
        assertFalse("five minutes later", keepsScreenOn(isTimerSet = true, isPlaying = false, silentSinceMs = 0, nowMs = SCREEN_AFTER_MUSIC_MS))
        assertFalse("timer turned off on pause", keepsScreenOn(isTimerSet = false, isPlaying = false, silentSinceMs = 0, nowMs = quarter))
    }

    @Test
    fun nothingStaysOnTheSamePixels() {
        val places = (0L until 200L).map { burnInShift(it * MINUTE_MS) }
        assertTrue(places.zipWithNext().all { (a, b) -> a != b })
        assertTrue(places.all { (x, y) -> abs(x) <= 6 && abs(y) <= 8 })
        assertTrue(places.toSet().size > 100)
    }
}
