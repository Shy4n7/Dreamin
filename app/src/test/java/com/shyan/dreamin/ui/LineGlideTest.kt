package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.screens.LineMotion
import com.shyan.dreamin.ui.screens.LinesGlide
import com.shyan.dreamin.ui.screens.lineAlpha
import com.shyan.dreamin.ui.screens.lineBlur
import com.shyan.dreamin.ui.screens.lineScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LineGlideTest {
    private val frame = 1f / 60f

    /** Lines of 100 pixels each, with the sung one at 200. */
    private fun LinesGlide.sing(line: Int, last: Int = 40): Boolean {
        val range = (line - 4).coerceAtLeast(0)..(line + 9).coerceAtMost(last)
        return arrange(range, IntArray(range.count()) { 200 + (range.first + it - line) * 100 }, IntArray(range.count()) { 80 }, line, 48f)
    }
    private fun LinesGlide.placeOf(line: Int) = motionOf(line).let { it.top + it.shift }
    private fun LinesGlide.run(frames: Int) { repeat(frames) { step(frame) } }

    @Test
    fun theSungLineIsTheClearestOne() {
        assertEquals(1f, lineAlpha(0f)); assertEquals(1f, lineScale(0f)); assertEquals(0f, lineBlur(0f))
        for (d in 1..8) {
            assertTrue(lineAlpha(d.toFloat()) <= lineAlpha(d - 1f)); assertTrue(lineBlur(d.toFloat()) >= lineBlur(d - 1f))
            assertTrue(lineAlpha(-d.toFloat()) <= lineAlpha(1f - d)); assertTrue(lineBlur(-d.toFloat()) >= lineBlur(1f - d))
        }
        assertTrue(lineBlur(1f) > 0f && lineBlur(-1f) > 0f)
    }

    @Test
    fun theFirstLinesStandStill() {
        val glide = LinesGlide()
        assertFalse(glide.sing(3))
        assertEquals(200f, glide.placeOf(3)); assertEquals(0f, glide.motionOf(3).distance); assertEquals(2f, glide.motionOf(5).distance)
        assertFalse(glide.sing(3)); assertFalse(glide.step(frame))
    }

    @Test
    fun theNextLineStartsWhereItWasAndArrives() {
        val glide = LinesGlide()
        glide.sing(3); val before = (4..8).map { glide.placeOf(it) }
        assertTrue(glide.sing(4))
        assertEquals(before, (4..8).map { glide.placeOf(it) })
        // The line that is new at the end comes along with the others.
        assertEquals(glide.placeOf(12) + 100f, glide.placeOf(13), 0.01f)
        glide.run(8)
        assertTrue("upper lines go first", glide.motionOf(4).shift < glide.motionOf(8).shift)
        glide.run(120)
        assertFalse(glide.step(frame))
        assertEquals(200f, glide.placeOf(4)); assertEquals(100f, glide.placeOf(3)); assertEquals(0f, glide.motionOf(4).distance); assertEquals(-1f, glide.motionOf(3).distance)
    }

    @Test
    fun fastLinesNeverJump() {
        val glide = LinesGlide(); glide.sing(0)
        for (line in 1..30) {
            val before = (line..line + 5).associateWith { glide.placeOf(it) }
            glide.sing(line)
            before.forEach { (l, place) -> if (l < line + 9) assertEquals("line $l at $line", place, glide.placeOf(l), 0.01f) }
            glide.run(6)
        }
        glide.run(150)
        assertEquals(200f, glide.placeOf(30)); assertFalse(glide.step(frame))
    }

    @Test
    fun aJumpFarAwayFadesIn() {
        val glide = LinesGlide(); glide.sing(2)
        assertTrue(glide.sing(30))
        assertEquals(0f, glide.motionOf(30).presence); assertEquals(248f, glide.placeOf(30))
        glide.run(120)
        assertEquals(1f, glide.motionOf(30).presence); assertEquals(200f, glide.placeOf(30))
        assertTrue(glide.sing(1)); assertEquals(152f, glide.placeOf(1))
    }

    @Test
    fun aJumpOverAFewLinesNeverLeavesThePageEmpty() {
        val glide = LinesGlide(); glide.sing(2)
        assertTrue(glide.sing(8))
        assertEquals(248f, glide.placeOf(8)); assertEquals(0f, glide.motionOf(8).presence)
        glide.run(120); assertTrue(glide.sing(11))
        assertEquals(500f, glide.placeOf(11)); assertEquals(1f, glide.motionOf(11).presence)
    }

    @Test
    fun aSlowPhoneEndsInTheSamePlace() {
        val motion = LineMotion(); motion.rest(1f); motion.glide(100f, 0f, 1)
        var steps = 0; while (motion.step(0.1f)) assertTrue(++steps < 40)
        assertEquals(0f, motion.shift); assertEquals(0f, motion.distance)
    }

    @Test
    fun turningThePhoneMovesNothing() {
        val glide = LinesGlide(); glide.sing(3)
        val range = 0..12
        assertFalse(glide.arrange(range, IntArray(13) { 90 + (it - 3) * 60 }, IntArray(13) { 50 }, 3, 48f))
        assertEquals(90f, glide.placeOf(3))
    }
}
