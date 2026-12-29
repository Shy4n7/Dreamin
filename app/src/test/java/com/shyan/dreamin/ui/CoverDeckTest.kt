package com.shyan.dreamin.ui

import androidx.compose.runtime.BroadcastFrameClock
import com.shyan.dreamin.data.queue.SkipDirection.NEXT
import com.shyan.dreamin.data.queue.SkipDirection.PREVIOUS
import com.shyan.dreamin.data.queue.SkipEvent
import com.shyan.dreamin.ui.components.CoverDeck
import com.shyan.dreamin.ui.components.directionInQueue
import com.shyan.dreamin.ui.components.swipeResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Follows the covers frame by frame, at 120 frames a second. */
class CoverDeckTest {

    private class Frame(val covers: Map<String?, Pair<Float, Float>>) {
        fun offset(song: String) = covers.getValue(song).first
        fun alpha(song: String) = covers[song]?.second ?: 0f
    }

    private class Screen(start: Int = 5, val size: Int = 10) {
        val deck = CoverDeck("s$start", "u$start", start, TRAVEL)
        private val clock = BroadcastFrameClock()
        private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        private var playing: Job? = null
        private var now = 0L

        fun go(index: Int) {
            deck.show("s$index", "u$index", index, size)
            val slide = deck.slide ?: return
            playing?.cancel()
            playing = scope.launch { deck.play(slide) }
        }

        fun settle() = scope.launch { deck.settle() }

        fun look() = Frame(deck.visible.associate { it.songId to (deck.offsetOf(it) to deck.alphaOf(it)) })

        fun frames(count: Int = 200) = List(count) {
            now += FRAME_NANOS
            clock.sendFrame(now)
            look()
        }
    }

    private fun List<Frame>.assertSlide(old: String, new: String, side: Int, from: Float = 0f) {
        val path = map { it.offset(new) * side }
        assertTrue("starts on its own side: ${path.first()}", path.first() > TRAVEL * 0.7f)
        path.zipWithNext { a, b -> assertTrue("moves on to the middle: $a, $b", b <= a + 0.01f) }
        assertTrue("never on the other side", path.all { it >= -0.01f })
        assertEquals(0f, last().offset(new), 0f)
        assertEquals(1f, last().alpha(new), 0f)
        val leaving = filter { old in it.covers }.map { it.offset(old) * side }
        assertTrue("leaves the other way", leaving.all { it <= from * side + 0.01f })
        leaving.zipWithNext { a, b -> assertTrue("does not turn back: $a, $b", b <= a + 0.01f) }
        assertTrue("old cover is gone", last().covers.keys == setOf<String?>(new))
        assertTrue("always a cover", all { maxOf(it.alpha(old), it.alpha(new)) > 0.45f })
    }

    @Test
    fun `next comes from the right`() {
        val screen = Screen()
        screen.deck.announce(SkipEvent(NEXT, changedTrack = true))
        screen.go(6)
        screen.frames().assertSlide("s5", "s6", side = 1)
    }

    @Test
    fun `previous comes from the left`() {
        val screen = Screen()
        screen.deck.announce(SkipEvent(PREVIOUS, changedTrack = true))
        screen.go(4)
        screen.frames().assertSlide("s5", "s4", side = -1)
    }

    @Test
    fun `a song that ends by itself is followed from the right`() {
        val screen = Screen()
        screen.go(6)
        screen.frames().assertSlide("s5", "s6", side = 1)
    }

    @Test
    fun `an announcement that comes late changes nothing`() {
        val screen = Screen()
        screen.go(6)
        screen.deck.announce(SkipEvent(NEXT, changedTrack = true))
        screen.frames().assertSlide("s5", "s6", side = 1)
        screen.go(5)
        screen.frames().assertSlide("s6", "s5", side = -1)
    }

    @Test
    fun `a swipe hands the old cover over where the finger left it`() {
        val screen = Screen()
        screen.deck.grab()
        repeat(10) { screen.deck.dragBy(-12f, THRESHOLD) }
        val held = screen.look().offset("s5")
        assertTrue(held < -THRESHOLD)
        screen.deck.announce(SkipEvent(NEXT, changedTrack = true))
        screen.go(6)
        assertEquals(held, screen.look().offset("s5"), 0.01f)
        screen.frames().assertSlide("s5", "s6", side = 1, from = held)
    }

    @Test
    fun `a swipe let go halfway brings the same cover back`() {
        val screen = Screen()
        screen.deck.grab()
        repeat(5) { screen.deck.dragBy(-12f, THRESHOLD) }
        assertNull(swipeResult(screen.deck.dragOffset, 0f, THRESHOLD, FLING))
        screen.settle()
        val back = screen.frames().map { it.offset("s5") }
        assertTrue(back.all { it in -60.01f..0.01f })
        back.zipWithNext { a, b -> assertTrue(b >= a - 0.01f) }
        assertEquals(0f, back.last(), 0f)
    }

    @Test
    fun `quick skips keep their side and always show a cover`() {
        val screen = Screen()
        for (song in 6..9) {
            screen.deck.announce(SkipEvent(NEXT, changedTrack = true))
            val before = screen.look().offset("s${song - 1}")
            screen.go(song)
            assertEquals("no jump", before, screen.look().offset("s${song - 1}"), 0.01f)
            val seen = screen.frames(6)
            assertTrue(seen.all { it.offset("s$song") > 0f })
        }
        assertEquals(setOf<String?>("s9"), screen.frames().last().covers.keys)
    }

    @Test
    fun `next and then previous at once each keep their side`() {
        val screen = Screen()
        screen.deck.announce(SkipEvent(NEXT, changedTrack = true))
        screen.go(6)
        screen.frames(6)
        screen.deck.announce(SkipEvent(PREVIOUS, changedTrack = true))
        screen.go(5)
        assertTrue(screen.frames(6).all { it.offset("s5") < 0f })
        assertEquals(0f, screen.frames().last().offset("s5"), 0f)
    }

    @Test
    fun `a finger can move the new cover while it slides in`() {
        val screen = Screen()
        screen.go(6)
        val before = screen.frames(6).last().offset("s6")
        screen.deck.grab()
        screen.deck.dragBy(-10f, THRESHOLD)
        assertEquals(before - 10f, screen.look().offset("s6"), 0.01f)
    }

    @Test
    fun `a song picked from further away has no side`() {
        val screen = Screen()
        screen.go(9)
        assertNull(screen.deck.slide)
        assertEquals("s9", screen.deck.card.songId)
    }

    @Test
    fun `a queue of two follows the skip`() {
        val screen = Screen(start = 1, size = 2)
        screen.deck.announce(SkipEvent(NEXT, changedTrack = true))
        screen.go(0)
        screen.frames().assertSlide("s1", "s0", side = 1)
    }

    @Test
    fun `sides in the queue`() {
        assertEquals(NEXT, directionInQueue(3, 4, 10))
        assertEquals(PREVIOUS, directionInQueue(4, 3, 10))
        assertEquals(NEXT, directionInQueue(9, 0, 10))
        assertNull(directionInQueue(-1, 0, 10))
        assertNull(directionInQueue(4, 4, 10))
        assertNull(directionInQueue(2, 7, 10))
    }

    @Test
    fun `what a released swipe does`() {
        assertEquals(NEXT, swipeResult(-80f, 0f, THRESHOLD, FLING))
        assertEquals(PREVIOUS, swipeResult(80f, 0f, THRESHOLD, FLING))
        assertEquals(NEXT, swipeResult(-20f, -2000f, THRESHOLD, FLING))
        assertNull("reversed at the end", swipeResult(-80f, 2000f, THRESHOLD, FLING))
        assertNull("reversed at the end", swipeResult(40f, -2000f, THRESHOLD, FLING))
    }

    private companion object {
        const val TRAVEL = 160f
        const val THRESHOLD = 72f
        const val FLING = 900f
        const val FRAME_NANOS = 8_333_333L
    }
}
