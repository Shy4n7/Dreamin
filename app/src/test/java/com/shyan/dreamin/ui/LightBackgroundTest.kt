package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.components.bufferSize
import com.shyan.dreamin.ui.components.glassForSong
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
    fun largeScreensAreDrawnSmallerWithTheSameShape() {
        assertEquals(720 to 1600, bufferSize(1080, 2400))
        assertEquals(720 to 1560, bufferSize(1440, 3120))
    }

    @Test
    fun smallScreensKeepTheirSize() {
        assertEquals(720 to 1280, bufferSize(720, 1280))
        assertEquals(480 to 800, bufferSize(480, 800))
    }
}
