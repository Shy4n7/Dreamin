package com.shyan.dreamin.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class AddedToPlaylistTextTest {

    @Test
    fun `one song is added or was already there`() {
        assertEquals("Added to Gym", addedToPlaylistText("Gym", total = 1, added = 1))
        assertEquals("Already in Gym", addedToPlaylistText("Gym", total = 1, added = 0))
    }

    @Test
    fun `several songs say how many were new`() {
        assertEquals("Added 12 songs to Gym", addedToPlaylistText("Gym", total = 12, added = 12))
        assertEquals("Added 10 songs to Gym, 2 were already there", addedToPlaylistText("Gym", total = 12, added = 10))
        assertEquals("Added 1 song to Gym, 1 was already there", addedToPlaylistText("Gym", total = 2, added = 1))
        assertEquals("All 12 songs are already in Gym", addedToPlaylistText("Gym", total = 12, added = 0))
    }
}
