package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.components.LightPace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightPaceTest {

    /** Draws for [seconds] on a phone that needs [frameMs] per frame. Returns frames and busy share. */
    private fun run(frameMs: Long, seconds: Int = 10): Pair<Int, Float> {
        val pace = LightPace()
        val end = seconds * 1000L
        var now = 0L
        var frames = 0
        while (now < end) {
            now += pace.waitMs(now)
            pace.frameDrawn(now, now + frameMs)
            now += frameMs
            frames++
        }
        return frames to frames * frameMs / now.toFloat()
    }

    @Test
    fun theFirstFrameStartsRightAway() {
        assertEquals(0L, LightPace().waitMs(123_456L))
    }

    @Test
    fun aFastPhoneKeepsSixtyFramesASecond() {
        val (frames, _) = run(frameMs = 4L)
        assertTrue("$frames frames in 10 s", frames >= 600)
    }

    @Test
    fun aSlowPhoneKeepsHalfOfTheGraphicsChipForTheApp() {
        for (frameMs in listOf(8L, 16L, 30L, 60L)) {
            val (_, busy) = run(frameMs)
            assertTrue("$frameMs ms frames keep the chip busy ${busy * 100}%", busy <= 0.51f)
        }
    }

    @Test
    fun oneVerySlowFrameDoesNotFreezeTheLight() {
        val pace = LightPace()
        pace.frameDrawn(startMs = 0L, endMs = 2_000L)
        assertEquals(100L, pace.waitMs(2_000L))
    }

    @Test
    fun aSwipeLeavesRoomToFollowTheFingerBetweenTwoFrames() {
        val pace = LightPace()
        pace.frameDrawn(startMs = 0L, endMs = 6L, leavesRoom = true)
        assertEquals(34L, pace.waitMs(6L))
    }
}
