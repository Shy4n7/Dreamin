package com.shyan.dreamin.ui

import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.rewind.Night
import com.shyan.dreamin.data.rewind.Play
import com.shyan.dreamin.ui.screens.nightName
import com.shyan.dreamin.ui.screens.quietLine
import com.shyan.dreamin.ui.screens.stripBars
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NightStripTest {
    private val minute = 60_000L
    private val date = LocalDate.of(2026, 12, 26)

    private fun night(count: Int, breakAfter: Int? = null): Night {
        var time = 0L
        return Night(date, List(count) { i ->
            if (breakAfter != null && i == breakAfter + 1) time += 35 * minute
            Play(Song(id = "$i"), time, time + 4 * minute).also { time += 4 * minute }
        })
    }

    @Test
    fun aFullStripFillsItsWidth() {
        for (count in listOf(1, 2, 13, 22, 150, 600)) {
            val bars = stripBars(night(count), 1000f, 160f, null, 5f, 25f)
            assertEquals(count, bars.size)
            assertEquals("$count songs", 1000f, bars.last().end, 1f)
            assertTrue("$count songs", bars.all { it.end > it.start })
            assertTrue(bars.zipWithNext().all { (a, b) -> b.start >= a.end })
        }
    }

    @Test
    fun aShortNightStaysShort() {
        val four = stripBars(night(4), 1000f, 160f, 42f, 5f, 25f).last().end
        val ten = stripBars(night(10), 1000f, 160f, 42f, 5f, 25f).last().end
        assertTrue(four < ten && ten < 1000f)
        assertEquals(1000f, stripBars(night(60), 1000f, 160f, 42f, 5f, 25f).last().end, 1f)
        assertEquals(160f, stripBars(night(1), 1000f, 160f, 42f, 5f, 25f).single().end, 0.1f)
    }

    @Test
    fun aBreakLeavesAGap() {
        val bars = stripBars(night(6, breakAfter = 2), 1000f, 160f, null, 5f, 25f)
        assertEquals(30f, bars[3].start - bars[2].end, 0.1f)
        assertEquals(5f, bars[2].start - bars[1].end, 0.1f)
    }

    @Test
    fun nightsHaveNames() {
        val today = LocalDate.of(2026, 12, 28)
        fun name(date: LocalDate) = nightName(date, today, Locale.ENGLISH)
        assertEquals("Tonight", name(today))
        assertEquals("Last night", name(today.minusDays(1)))
        assertEquals("Saturday", name(today.minusDays(2)))
        assertEquals("Tuesday", name(today.minusDays(6)))
        assertEquals("Mon 21 December", name(today.minusDays(7)))
        assertEquals("5 June 2025", name(LocalDate.of(2025, 6, 5)))
    }

    @Test
    fun silenceIsSaidInWords() {
        assertEquals("35 minutes without music", quietLine(35 * minute))
        assertEquals("1 hour without music", quietLine(60 * minute))
        assertEquals("1 hour 20 min without music", quietLine(80 * minute))
        assertEquals("3 hours without music", quietLine(200 * minute))
    }
}
