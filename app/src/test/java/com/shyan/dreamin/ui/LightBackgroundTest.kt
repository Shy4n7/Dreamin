package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.components.bufferSize
import com.shyan.dreamin.ui.components.follow
import com.shyan.dreamin.ui.components.glassForSong
import com.shyan.dreamin.ui.components.nudge
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class LightBackgroundTest {

    @Test
    fun aSongAlwaysGetsTheSameGlass() {
        assertArrayEquals(glassForSong("song-1"), glassForSong("song-1"), 0f)
    }

    @Test
    fun differentSongsGetDifferentGlass() {
        assertFalse(glassForSong("song-1").contentEquals(glassForSong("song-2")))
    }

    @Test
    fun glassPhasesStayWithinOneTurn() {
        listOf(null, "", "a", "dQw4w9WgXcQ", "a much longer song id").forEach { id ->
            val glass = glassForSong(id)
            assertEquals(4, glass.size)
            assertTrue(glass.all { it >= 0f && it < (2 * PI).toFloat() })
        }
    }

    @Test
    fun framesAreNudgedEvenlyInEveryDirection() {
        for (base in listOf(2, 3)) {
            val offsets = (1..16).map { nudge(it, base) }
            assertTrue(offsets.all { it >= -0.5f && it < 0.5f })
            assertEquals(16, offsets.toSet().size)
            assertEquals(0f, offsets.average().toFloat(), 0.05f)
        }
    }

    @Test
    fun largeScreensAreDrawnSmallerWithTheSameShape() {
        assertEquals(540 to 1200, bufferSize(1080, 2400))
        assertEquals(540 to 1170, bufferSize(1440, 3120))
    }

    @Test
    fun smallScreensKeepTheirSize() {
        assertEquals(540 to 960, bufferSize(540, 960))
        assertEquals(480 to 800, bufferSize(480, 800))
    }

    @Test
    fun theLightFollowsASwipeWithoutJumping() {
        var shown = 0f
        var biggestStep = 0f
        // The finger pulls the cover to one side, and then the next cover comes in from the other.
        repeat(120) { frame ->
            val next = follow(shown, if (frame < 40) 1f else -1f, 1f / 120f)
            biggestStep = maxOf(biggestStep, abs(next - shown))
            shown = next
        }
        assertTrue("moved $biggestStep in one frame", biggestStep < 0.25f)
        assertEquals(-1f, shown, 0.01f)
    }

    @Test
    fun theLightComesToRestExactly() {
        var shown = 1f
        repeat(120) { shown = follow(shown, 0f, 1f / 120f) }
        assertEquals(0f, shown, 0f)
    }
}
