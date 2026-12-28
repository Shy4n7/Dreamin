package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.components.bufferSize
import com.shyan.dreamin.ui.components.glassForSong
import com.shyan.dreamin.ui.components.nudge
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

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
}
