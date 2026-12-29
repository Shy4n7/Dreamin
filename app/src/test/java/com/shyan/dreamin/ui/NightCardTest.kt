package com.shyan.dreamin.ui

import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.rewind.Night
import com.shyan.dreamin.data.rewind.Play
import com.shyan.dreamin.ui.screens.nightName
import com.shyan.dreamin.ui.screens.quietLine
import com.shyan.dreamin.ui.screens.nightSong
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class NightCardTest {
    private val minute = 60_000L
    private val date = LocalDate.of(2026, 12, 26)

    @Test
    fun aNightNamesItsSong() {
        fun night(vararg titles: String) = Night(date, titles.mapIndexed { i, title -> Play(Song(id = title, title = title), i * 4 * minute, (i + 1) * 4 * minute) })
        assertEquals("Mostly Thozhi", nightSong(night("Magale", "Thozhi", "Enna Solla", "Thozhi")))
        assertEquals("Started with Magale", nightSong(night("Magale", "Thozhi", "Enna Solla")))
        assertEquals("Started with Magale", nightSong(night("Magale")))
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
