package com.shyan.dreamin.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarMediaIdsTest {

    @Test
    fun songIdRoundTripsWithItsList() {
        val id = CarMediaIds.song(CarMediaIds.LIKED, "abc123")
        assertEquals(CarMediaIds.LIKED to "abc123", CarMediaIds.parseSong(id))
    }

    @Test
    fun separatorsInsideIdsDoNotBreakParsing() {
        val parent = CarMediaIds.search("AC/DC | live")
        val id = CarMediaIds.song(parent, "yt_a|b/c")
        val (parsedParent, songId) = CarMediaIds.parseSong(id)!!
        assertEquals("yt_a|b/c", songId)
        assertEquals("AC/DC | live", CarMediaIds.searchQueryOf(parsedParent))
    }

    @Test
    fun tamilAndSpacesSurviveSearchIds() {
        val parent = CarMediaIds.search("  நீ கவிதைகளா  ")
        assertEquals("நீ கவிதைகளா", CarMediaIds.searchQueryOf(parent))
    }

    @Test
    fun nonSongIdsAreRejected() {
        assertNull(CarMediaIds.parseSong(CarMediaIds.RECENT))
        assertNull(CarMediaIds.parseSong("song|onlyone"))
        assertNull(CarMediaIds.parseSong("song||abc"))
        assertNull(CarMediaIds.parseSong("song|a|b|c"))
        assertNull(CarMediaIds.parseSong("song|%ZZ|abc"))
    }

    @Test
    fun playlistIdsParse() {
        assertEquals(42L, CarMediaIds.playlistIdOf(CarMediaIds.playlist(42)))
        assertNull(CarMediaIds.playlistIdOf("playlist/abc"))
        assertNull(CarMediaIds.playlistIdOf(CarMediaIds.LIKED))
    }

    @Test
    fun fixedListsStopAndOthersGoOnToRadio() {
        assertTrue(CarMediaIds.isFixedList(CarMediaIds.LIKED))
        assertTrue(CarMediaIds.isFixedList(CarMediaIds.DOWNLOADS))
        assertTrue(CarMediaIds.isFixedList(CarMediaIds.playlist(3)))
        assertFalse(CarMediaIds.isFixedList(CarMediaIds.RECENT))
        assertFalse(CarMediaIds.isFixedList(CarMediaIds.search("x")))
    }

    @Test
    fun pagingSlicesAndHandlesEdges() {
        val items = (1..10).toList()
        assertEquals(listOf(1, 2, 3, 4), CarMediaIds.page(items, 0, 4))
        assertEquals(listOf(9, 10), CarMediaIds.page(items, 2, 4))
        assertEquals(emptyList<Int>(), CarMediaIds.page(items, 3, 4))
        assertEquals(items, CarMediaIds.page(items, 0, Int.MAX_VALUE))
        assertEquals(items, CarMediaIds.page(items, -1, 4))
        assertEquals(items, CarMediaIds.page(items, 0, 0))
        assertEquals(emptyList<Int>(), CarMediaIds.page(items, Int.MAX_VALUE / 2, 4))
    }
}
