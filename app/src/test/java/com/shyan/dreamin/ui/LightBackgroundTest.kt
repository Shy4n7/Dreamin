package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.components.LightAnchors
import com.shyan.dreamin.ui.components.bufferSize
import com.shyan.dreamin.ui.components.glassShape
import com.shyan.dreamin.ui.components.homeRise
import com.shyan.dreamin.ui.components.nudge
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

class LightBackgroundTest {

    @Test
    fun aSeedAlwaysGivesTheSameGlass() {
        assertArrayEquals(glassShape(1), glassShape(1), 0f)
        assertFalse(glassShape(1).contentEquals(glassShape(2)))
    }

    @Test
    fun glassPhasesStayWithinOneTurn() {
        listOf(0, 1, -1, 65_535, Int.MAX_VALUE, Int.MIN_VALUE).forEach { seed ->
            val glass = glassShape(seed)
            assertEquals(4, glass.size)
            assertTrue(glass.all { it >= 0f && it < (2 * PI).toFloat() })
        }
    }

    @Test
    fun aTitleThatIsALittleTallerDoesNotMoveTheGlass() {
        val anchors = LightAnchors()
        anchors.moveCover(0.5f, 1.1f)
        anchors.moveCover(0.5f, 1.115f)
        assertEquals(1.1f, anchors.coverY, 0f)
        anchors.moveCover(0.5f, 0.8f)
        assertEquals(0.8f, anchors.coverY, 0f)
    }

    @Test
    fun theLightOnHomeIsGoneBelowTheHeaderAndFullAtTheMiniPlayer() {
        val tall = homeRise(miniPlayerY = 1.87f, aspect = 2.22f)
        assertEquals(0.72f, tall.start, 0.01f)
        assertEquals(1.82f, tall.endInclusive, 0.01f)
        // On a short screen it stops where Home's view of it begins, so there is never a cut edge.
        val short = homeRise(miniPlayerY = 1.4f, aspect = 1.78f)
        assertEquals(1.78f * 0.3f, short.start, 0.01f)
        assertTrue(short.start < short.endInclusive)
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
