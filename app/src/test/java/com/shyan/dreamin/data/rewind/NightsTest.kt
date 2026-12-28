package com.shyan.dreamin.data.rewind

import com.shyan.dreamin.data.model.Song
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val minute = 60_000L
    private fun at(day: Int, hour: Int, min: Int) = LocalDateTime.of(2026, 12, day, hour, min).atZone(zone).toInstant().toEpochMilli()
    private fun song(id: String, minutes: Long = 4) = Song(id = id, title = id, artist = "x", duration = minutes * minute)
    private fun new(id: String, start: Long, heard: Long = 4 * minute) = SavedPlay(song(id), start, heard)
    private fun old(id: String, end: Long, minutes: Long = 4) = SavedPlay(song(id, minutes), end, null)

    @Test
    fun aNightGoesFromSixUntilFive() {
        val nights = nightsIn(
            listOf(new("day", at(26, 15, 0)), new("a", at(26, 18, 0)), new("b", at(26, 23, 58)), new("c", at(27, 0, 40)), new("d", at(27, 4, 59)), new("e", at(27, 5, 0)), new("f", at(27, 21, 0))), zone
        )
        assertEquals(listOf(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 26)), nights.map { it.date })
        assertEquals(listOf("a", "b", "c", "d"), nights[1].plays.map { it.song.id })
        assertEquals(at(27, 5, 3), nights[1].endedAt)
    }

    @Test
    fun aNewPlayKeepsItsRealTimes() {
        val play = nightsIn(listOf(new("a", at(26, 22, 48), heard = 3 * minute)), zone).single().plays.single()
        assertEquals(at(26, 22, 48), play.startedAt)
        assertEquals(at(26, 22, 51), play.endedAt)
    }

    @Test
    fun anOldPlayStartsItsLengthBeforeItWasSaved() {
        val plays = nightsIn(listOf(old("a", at(26, 22, 4)), old("b", at(26, 22, 6)), old("c", at(26, 22, 10))), zone).single().plays
        assertEquals(at(26, 22, 0), plays[0].startedAt)
        // It was skipped after two minutes, so it cannot have started before the song before it ended.
        assertEquals(at(26, 22, 4), plays[1].startedAt)
        assertEquals(at(26, 22, 6), plays[2].startedAt)
    }

    @Test
    fun oldAndNewPlaysGoTogether() {
        val plays = nightsIn(listOf(new("b", at(26, 22, 5)), old("a", at(26, 22, 4)), SavedPlay(Song(id = "z", title = "z"), at(26, 20, 0), null)), zone).single().plays
        assertEquals(listOf("z", "a", "b"), plays.map { it.song.id })
        assertTrue(plays[0].heardMs > 0)
    }

    @Test
    fun aLongSilenceIsABreak() {
        val night = nightsIn(listOf(new("a", at(26, 22, 0)), new("b", at(26, 22, 4)), new("c", at(26, 22, 43)), new("d", at(26, 22, 55))), zone).single()
        assertEquals(listOf(null, null, 35 * minute, null), night.breaks)
    }

    @Test
    fun theSongHeardMostStandsOut() {
        val night = nightsIn(listOf(new("a", at(26, 22, 0)), new("b", at(26, 22, 4)), new("c", at(26, 22, 8)), new("b", at(26, 22, 12))), zone).single()
        assertEquals(1, night.favourite)
        assertEquals(listOf("a", "b", "c"), night.songs.map { it.id })
        assertEquals(0, nightsIn(listOf(new("a", at(26, 22, 0)), new("b", at(26, 22, 4))), zone).single().favourite)
    }

    @Test
    fun nothingHeardAtNightGivesNoNights() {
        assertTrue(nightsIn(emptyList(), zone).isEmpty())
        assertTrue(nightsIn(listOf(new("a", at(26, 12, 0))), zone).isEmpty())
    }

    @Test
    fun afterMidnightItIsStillTheSameNight() {
        val late = LocalDateTime.of(2026, 12, 28, 2, 0).atZone(zone)
        assertEquals(LocalDate.of(2026, 12, 27), nightOf(late))
        assertEquals(LocalDate.of(2026, 12, 27), currentDay(late))
        assertNull(nightOf(late.withHour(12)))
        assertEquals(LocalDate.of(2026, 12, 28), currentDay(late.withHour(12)))
    }
}
